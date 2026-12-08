package com.notifocus.app.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.notifocus.app.NotifocusApp
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.ClearedLogEntity
import com.notifocus.app.data.FilterRuleEntity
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
        if (!masterEnabled.get()) return
        if (sbn.packageName == packageName) return

        val rules = cachedRules.get()
        if (rules.isEmpty()) return

        val startNanos = System.nanoTime()
        val extracted = NotificationContentExtractor.extract(sbn)
        val matchedRule = NotificationMatcher.findMatchingRule(extracted, rules) ?: return

        // Cancel immediately on the fast path before doing any I/O
        runCatching { cancelNotification(sbn.key) }

        val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
        val now = System.currentTimeMillis()
        val dedupKey = "${sbn.key}|${extracted.displaySender}|${extracted.displayContent}"

        val lastLogged = recentLogTimestamps[dedupKey]
        if (lastLogged != null && (now - lastLogged) < DEDUP_WINDOW_MS) {
            return
        }
        recentLogTimestamps[dedupKey] = now
        pruneDedupCache(now)

        val pkg = extracted.packageName
        val app = application as NotifocusApp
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

    private fun pruneDedupCache(now: Long) {
        if (recentLogTimestamps.size > 64) {
            recentLogTimestamps.entries.removeIf { (_, ts) -> now - ts > DEDUP_WINDOW_MS * 4 }
        }
    }

    override fun onDestroy() {
        _isConnected.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 1_500L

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
