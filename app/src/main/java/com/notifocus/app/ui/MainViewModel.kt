package com.notifocus.app.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.notifocus.app.NotifocusApp
import com.notifocus.app.calls.ActiveCallInfo
import com.notifocus.app.data.AppSessionEntity
import com.notifocus.app.data.AppUsageSummary
import com.notifocus.app.data.CallRecordEntity
import com.notifocus.app.data.ChatActivityEventEntity
import com.notifocus.app.data.ChatSessionEntity
import com.notifocus.app.data.ChatUsageSummary
import com.notifocus.app.data.ClearedLogEntity
import com.notifocus.app.data.DeviceUnlockEntity
import com.notifocus.app.data.FilterRuleEntity
import com.notifocus.app.data.HourlyUsageBucket
import com.notifocus.app.data.NotificationAppSummary
import com.notifocus.app.data.SettingsRepository
import com.notifocus.app.service.NotifocusListenerService
import com.notifocus.app.updater.AutoInstallCoordinator
import com.notifocus.app.updater.InstallerInspectorSnapshot
import com.notifocus.app.updater.NotifocusAutoInstallService
import com.notifocus.app.usage.ChatInspectorSnapshot
import com.notifocus.app.usage.ChatUsageTracker
import com.notifocus.app.wellbeing.PowerSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class UsageTimeRange(val label: String) {
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days"),
    ALL_TIME("All Time")
}

data class InstalledAppInfo(
    val appName: String,
    val packageName: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NotifocusApp
    private val ruleDao = app.database.filterRuleDao()
    private val logDao = app.database.clearedLogDao()
    private val chatUsageDao = app.database.chatUsageDao()
    private val chatSessionDao = app.database.chatSessionDao()
    private val chatActivityEventDao = app.database.chatActivityEventDao()
    private val callRecordDao = app.database.callRecordDao()
    private val wellbeingDao = app.database.wellbeingDao()
    private val settings = app.settingsRepository

    val rules: StateFlow<List<FilterRuleEntity>> = ruleDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val logs: StateFlow<List<ClearedLogEntity>> = logDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalCleared: StateFlow<Int> = logDao.observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val masterEnabled: StateFlow<Boolean> = settings.masterEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val autoUpdateEnabled: StateFlow<Boolean> = settings.autoUpdateEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val callRecordingEnabled: StateFlow<Boolean> = settings.callRecordingEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val deviceAlias: StateFlow<String> = settings.deviceAlias
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            SettingsRepository.defaultDeviceAlias()
        )

    val isServiceConnected: StateFlow<Boolean> = NotifocusListenerService.isConnected
    val isAccessibilityConnected: StateFlow<Boolean> = NotifocusAutoInstallService.isConnected
    val isPushConnected: StateFlow<Boolean> = AutoInstallCoordinator.pushConnected
    val updateStatus: StateFlow<String> = AutoInstallCoordinator.statusMessage
    val lastChatSnapshot: StateFlow<ChatInspectorSnapshot?> = app.chatUsageTracker.lastSnapshot
    val lastInstallerSnapshot: StateFlow<InstallerInspectorSnapshot?> = NotifocusAutoInstallService.lastInstallerSnapshot
    val activeCall: StateFlow<ActiveCallInfo?> = app.callTrackerManager.activeCall

    private val _selectedUsageRange = MutableStateFlow(UsageTimeRange.TODAY)
    val selectedUsageRange: StateFlow<UsageTimeRange> = _selectedUsageRange.asStateFlow()

    private fun startKeyForRange(range: UsageTimeRange): String? = when (range) {
        UsageTimeRange.TODAY -> ChatUsageTracker.formatDateKey(System.currentTimeMillis())
        UsageTimeRange.LAST_7_DAYS -> {
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -6) }
            ChatUsageTracker.formatDateKey(cal.timeInMillis)
        }
        UsageTimeRange.ALL_TIME -> null
    }

    val appUsageItems: StateFlow<List<AppUsageSummary>> = _selectedUsageRange
        .flatMapLatest { range ->
            val key = startKeyForRange(range)
            if (key != null) wellbeingDao.observeAppUsageSince(key) else wellbeingDao.observeAllAppUsage()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val appSessions: StateFlow<List<AppSessionEntity>> = wellbeingDao.observeRecentAppSessions(300)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hourlyUsage: StateFlow<List<HourlyUsageBucket>> = _selectedUsageRange
        .flatMapLatest { range ->
            val key = startKeyForRange(range)
            if (key != null) wellbeingDao.observeHourlyUsageSince(key) else wellbeingDao.observeAllHourlyUsage()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val unlockCount: StateFlow<Int> = _selectedUsageRange
        .flatMapLatest { range ->
            val key = startKeyForRange(range)
            if (key != null) wellbeingDao.observeUnlockCountSince(key) else wellbeingDao.observeTotalUnlockCount()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val deviceEvents: StateFlow<List<DeviceUnlockEntity>> = wellbeingDao.observeRecentDeviceEvents(200)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notificationStats: StateFlow<List<NotificationAppSummary>> = _selectedUsageRange
        .flatMapLatest { range ->
            val key = startKeyForRange(range)
            if (key != null) wellbeingDao.observeNotificationStatsSince(key) else wellbeingDao.observeAllNotificationStats()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val chatUsageItems: StateFlow<List<ChatUsageSummary>> = _selectedUsageRange
        .flatMapLatest { range ->
            when (range) {
                UsageTimeRange.TODAY -> {
                    val todayKey = ChatUsageTracker.formatDateKey(System.currentTimeMillis())
                    chatUsageDao.observeUsageSince(todayKey)
                }
                UsageTimeRange.LAST_7_DAYS -> {
                    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -6) }
                    val startKey = ChatUsageTracker.formatDateKey(cal.timeInMillis)
                    chatUsageDao.observeUsageSince(startKey)
                }
                UsageTimeRange.ALL_TIME -> chatUsageDao.observeAllUsage()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val chatSessions: StateFlow<List<ChatSessionEntity>> = chatSessionDao.observeRecentSessions(250)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val chatActivityEvents: StateFlow<List<ChatActivityEventEntity>> = chatActivityEventDao.observeRecentEvents(300)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val callRecords: StateFlow<List<CallRecordEntity>> = callRecordDao.observeAll(300)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    fun saveRule(rule: FilterRuleEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            if (rule.id == 0L) {
                ruleDao.insert(rule)
            } else {
                ruleDao.update(rule)
            }
        }
    }

    fun deleteRule(rule: FilterRuleEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            ruleDao.delete(rule)
        }
    }

    fun toggleRule(ruleId: Long, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            ruleDao.setEnabled(ruleId, enabled)
        }
    }

    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settings.setMasterEnabled(enabled)
        }
    }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settings.setAutoUpdateEnabled(enabled)
        }
    }

    fun setCallRecordingEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settings.setCallRecordingEnabled(enabled)
        }
    }

    fun setDeviceAlias(alias: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settings.setDeviceAlias(alias)
        }
    }

    fun checkForUpdatesNow() {
        app.instantUpdateManager.checkMissedPushesAndRefresh(force = true)
    }

    fun deleteLog(log: ClearedLogEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            logDao.delete(log)
        }
    }

    fun clearAllLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            logDao.deleteAll()
        }
    }

    fun selectUsageRange(range: UsageTimeRange) {
        _selectedUsageRange.value = range
    }

    fun deleteChatUsage(packageName: String, chatName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            chatUsageDao.deleteChat(packageName, chatName)
            chatSessionDao.deleteForChat(packageName, chatName)
            chatActivityEventDao.deleteForChat(packageName, chatName)
        }
    }

    fun deleteChatSession(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            chatSessionDao.deleteById(id)
        }
    }

    fun deleteChatActivityEvent(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            chatActivityEventDao.deleteById(id)
        }
    }

    fun clearAllUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            chatUsageDao.deleteAll()
            chatSessionDao.deleteAll()
            chatActivityEventDao.deleteAll()
            wellbeingDao.clearAllWellbeingData()
        }
    }

    fun capturePowerSnapshot(): PowerSnapshot = app.powerStatsMonitor.captureSnapshot()

    fun deleteCallRecord(record: CallRecordEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            record.recordingPath?.let { path ->
                runCatching { File(path).delete() }
            }
            callRecordDao.deleteById(record.id)
        }
    }

    fun clearAllCallRecords() {
        viewModelScope.launch(Dispatchers.IO) {
            val current = callRecords.value
            current.forEach { rec ->
                rec.recordingPath?.let { path ->
                    runCatching { File(path).delete() }
                }
            }
            callRecordDao.deleteAll()
        }
    }

    fun loadInstalledApps() {
        if (_installedApps.value.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val pm = app.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            val apps = resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == app.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    InstalledAppInfo(appName = label, packageName = pkg)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.appName.lowercase(Locale.getDefault()) }

            _installedApps.value = apps
        }
    }

    fun formatLogsForExport(entries: List<ClearedLogEntity>): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return buildString {
            appendLine("Notifocus Cleared Notification Logs (${entries.size} entries)")
            appendLine("=".repeat(52))
            for (entry in entries) {
                appendLine("[${formatter.format(Date(entry.clearedAt))}] ${entry.appName} (${entry.packageName})")
                appendLine("  Rule: ${entry.ruleName} | Cleared in ${entry.latencyMs} ms")
                appendLine("  Sender/Title: ${entry.senderTitle}")
                appendLine("  Content: ${entry.messageContent}")
                appendLine("-".repeat(52))
            }
        }
    }
}
