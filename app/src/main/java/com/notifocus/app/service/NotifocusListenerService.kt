package com.notifocus.app.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.notifocus.app.NotifocusApp
import com.notifocus.app.calls.VoipCallNotificationClassifier
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.ClearedLogEntity
import com.notifocus.app.data.FilterRuleEntity
import com.notifocus.app.engine.ExtractedNotification
import com.notifocus.app.engine.NotificationContentExtractor
import com.notifocus.app.engine.NotificationMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class NotifocusListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cachedRules = AtomicReference<List<FilterRuleEntity>>(emptyList())
    private val masterEnabled = AtomicBoolean(true)
    private val recentLogTimestamps = ConcurrentHashMap<String, Long>()
    private val recentlyClearedGroups = ConcurrentHashMap<String, Long>()
    private val recentlyCancelledChildKeys = ConcurrentHashMap<String, Long>()
    private val recentCountedNotifications = ConcurrentHashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        val app = application as NotifocusApp

        serviceScope.launch {
            app.database.filterRuleDao().observeEnabled().collect { rules ->
                cachedRules.set(rules)
            }
        }

        serviceScope.launch {
            app.settingsRepository.masterEnabled.collect { enabled ->
                masterEnabled.set(enabled)
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return

        val app = application as NotifocusApp
        app.powerStatsMonitor.recordNotificationEvent()

        // Detect WhatsApp / Instagram incoming & ongoing calls independently of master filter toggle
        inspectVoipCallNotification(sbn)

        val startNanos = System.nanoTime()
        val now = System.currentTimeMillis()
        val extracted = NotificationContentExtractor.extract(sbn)

        val isOngoing = (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val rules = if (masterEnabled.get()) cachedRules.get() else emptyList()

        // Handle app-posted group summaries (e.g., WhatsApp "X new messages" shell)
        if (extracted.isGroupSummary) {
            if (rules.isNotEmpty()) {
                handleGroupSummary(sbn, extracted, rules, now)
            }
            return
        }

        val matchedRule = if (rules.isNotEmpty()) {
            NotificationMatcher.findMatchingRule(extracted, rules)
        } else {
            null
        }

        // Track every non-ongoing notification in Digital Wellbeing stats (deduped by key+postTime)
        if (!isOngoing) {
            val countKey = "${sbn.key}|${sbn.postTime}"
            val prevCounted = recentCountedNotifications[countKey]
            if (prevCounted == null) {
                recentCountedNotifications[countKey] = now
                val pkg = sbn.packageName
                serviceScope.launch {
                    val appName = resolveAppName(pkg)
                    app.appWellbeingTracker.onNotificationReceived(
                        packageName = pkg,
                        appName = appName,
                        wasCleared = matchedRule != null
                    )
                }
            }
        }

        if (matchedRule == null) {
            pruneCaches(now)
            return
        }

        // Cancel immediately on the fast path before doing any I/O
        runCatching { cancelNotification(sbn.key) }

        val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
        recentlyCancelledChildKeys[sbn.key] = now
        val groupKey = sbn.groupKey
        if (!groupKey.isNullOrEmpty()) {
            recentlyClearedGroups[groupKey] = now
            cancelOrphanedGroupSummary(sbn.packageName, groupKey, rules, now)
        }

        val dedupKey = "${sbn.key}|${extracted.displaySender}|${extracted.displayContent}"

        val lastLogged = recentLogTimestamps[dedupKey]
        if (lastLogged != null && (now - lastLogged) < DEDUP_WINDOW_MS) {
            return
        }
        recentLogTimestamps[dedupKey] = now
        pruneCaches(now)

        val pkg = extracted.packageName
        serviceScope.launch {
            val appName = resolveAppName(pkg)
            app.database.clearedLogDao().insert(
                ClearedLogEntity(
                    ruleId = matchedRule.id,
                    ruleName = matchedRule.name,
                    packageName = pkg,
                    appName = appName,
                    senderTitle = extracted.displaySender,
                    messageContent = extracted.displayContent,
                    clearedAt = now,
                    latencyMs = latencyMs
                )
            )
            app.database.filterRuleDao().incrementClearedCount(matchedRule.id)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == AppPresets.WHATSAPP ||
            pkg == AppPresets.WHATSAPP_BUSINESS ||
            pkg == AppPresets.INSTAGRAM
        ) {
            val app = application as? NotifocusApp ?: return
            app.callTrackerManager.onVoipNotificationRemoved(sbn.key, pkg)
        }
    }

    private fun inspectVoipCallNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg != AppPresets.WHATSAPP &&
            pkg != AppPresets.WHATSAPP_BUSINESS &&
            pkg != AppPresets.INSTAGRAM
        ) return

        val extras = sbn.notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val category = sbn.notification.category
        val isOngoing = (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

        val signal = VoipCallNotificationClassifier.classify(
            packageName = pkg,
            title = title,
            text = text,
            category = category,
            isOngoing = isOngoing
        ) ?: return

        val app = application as? NotifocusApp ?: return
        app.callTrackerManager.onVoipNotificationPosted(sbn.key, signal)
    }

    private fun handleGroupSummary(
        summarySbn: StatusBarNotification,
        extracted: ExtractedNotification,
        rules: List<FilterRuleEntity>,
        now: Long
    ) {
        val groupKey = summarySbn.groupKey ?: return
        val wasGroupRecentlyCleared = recentlyClearedGroups[groupKey]?.let {
            (now - it) < GROUP_CLEAR_WINDOW_MS
        } ?: false
        val summaryMatchesRule = NotificationMatcher.findMatchingRule(
            notification = extracted,
            rules = rules,
            allowGroupSummary = true
        ) != null

        if (!wasGroupRecentlyCleared && !summaryMatchesRule) return

        if (!hasOtherNonMatchingChildren(summarySbn.packageName, groupKey, rules, now)) {
            runCatching { cancelNotification(summarySbn.key) }
        }
    }

    private fun cancelOrphanedGroupSummary(
        pkg: String,
        groupKey: String,
        rules: List<FilterRuleEntity>,
        now: Long
    ) {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        if (hasOtherNonMatchingChildren(pkg, groupKey, rules, now, active)) return

        for (candidate in active) {
            if (candidate.packageName == pkg &&
                candidate.groupKey == groupKey &&
                (candidate.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            ) {
                runCatching { cancelNotification(candidate.key) }
            }
        }
    }

    private fun hasOtherNonMatchingChildren(
        pkg: String,
        groupKey: String,
        rules: List<FilterRuleEntity>,
        now: Long,
        activeList: Array<StatusBarNotification>? = null
    ): Boolean {
        val active = activeList ?: runCatching { activeNotifications }.getOrNull() ?: return false
        for (other in active) {
            if (other.packageName != pkg) continue
            if (other.groupKey != groupKey) continue
            if ((other.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue

            // Ignore child notifications we just cancelled (cancelNotification is async IPC)
            val cancelledAt = recentlyCancelledChildKeys[other.key]
            if (cancelledAt != null && (now - cancelledAt) < CHILD_CANCEL_GRACE_MS) {
                continue
            }

            val otherExtracted = NotificationContentExtractor.extract(other)
            if (NotificationMatcher.findMatchingRule(otherExtracted, rules) == null) {
                return true
            }
        }
        return false
    }

    private fun resolveAppName(pkg: String): String {
        AppPresets.knownLabel(pkg)?.let { return it }
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
    }

    private fun pruneCaches(now: Long) {
        if (recentLogTimestamps.size > 64) {
            recentLogTimestamps.entries.removeIf { (_, ts) -> now - ts > DEDUP_WINDOW_MS * 4 }
        }
        if (recentlyClearedGroups.size > 32) {
            recentlyClearedGroups.entries.removeIf { (_, ts) -> now - ts > GROUP_CLEAR_WINDOW_MS * 2 }
        }
        if (recentlyCancelledChildKeys.size > 64) {
            recentlyCancelledChildKeys.entries.removeIf { (_, ts) -> now - ts > CHILD_CANCEL_GRACE_MS * 2 }
        }
        if (recentCountedNotifications.size > 128) {
            recentCountedNotifications.entries.removeIf { (_, ts) -> now - ts > 60_000L }
        }
    }

    override fun onDestroy() {
        _isConnected.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 1_500L
        private const val GROUP_CLEAR_WINDOW_MS = 5_000L
        private const val CHILD_CANCEL_GRACE_MS = 3_000L

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isPermissionGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val component = ComponentName(context, NotifocusListenerService::class.java)
            return enabledListeners.split(":").any { entry ->
                ComponentName.unflattenFromString(entry) == component
            }
        }

        fun requestRebindService(context: Context) {
            runCatching {
                requestRebind(ComponentName(context, NotifocusListenerService::class.java))
            }
        }
    }
}
