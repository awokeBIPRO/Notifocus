package com.notifocus.app.wellbeing

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.AppSessionEntity
import com.notifocus.app.data.DeviceEventType
import com.notifocus.app.data.DeviceUnlockEntity
import com.notifocus.app.data.WellbeingDao
import com.notifocus.app.usage.ChatUsageTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

class AppWellbeingTracker(
    private val context: Context,
    private val wellbeingDao: WellbeingDao,
    private val powerMonitor: PowerStatsMonitor
) {
    private data class ActiveAppSession(
        val packageName: String,
        val appName: String,
        val openedAtWallMs: Long,
        val openedAtElapsedMs: Long,
        var segmentStartElapsedMs: Long,
        var launchCounted: Boolean = false,
        @Volatile var dbSessionId: Long = -1L
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val appNameCache = ConcurrentHashMap<String, String>()

    private var activeApp: ActiveAppSession? = null
    private var checkpointJob: Job? = null
    private var lastScreenOnElapsedMs: Long = SystemClock.elapsedRealtime()

    fun onForegroundAppChanged(packageName: String) {
        if (packageName.isBlank()) return
        if (isIgnoredSystemOverlay(packageName)) return

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        synchronized(lock) {
            val current = activeApp
            if (current != null && current.packageName == packageName) {
                return
            }

            if (current != null) {
                flushAppLocked(current, nowElapsed, nowWall, isClosing = true)
            }

            val appName = resolveAppName(packageName)
            val newSession = ActiveAppSession(
                packageName = packageName,
                appName = appName,
                openedAtWallMs = nowWall,
                openedAtElapsedMs = nowElapsed,
                segmentStartElapsedMs = nowElapsed
            )
            activeApp = newSession
            startCheckpointLoopLocked()

            val dateKey = ChatUsageTracker.formatDateKey(nowWall)
            val hour = Calendar.getInstance().apply { timeInMillis = nowWall }.get(Calendar.HOUR_OF_DAY)
            scope.launch {
                val id = wellbeingDao.insertAppSession(
                    AppSessionEntity(
                        dateKey = dateKey,
                        packageName = packageName,
                        appName = appName,
                        openedAt = nowWall,
                        closedAt = nowWall,
                        durationMs = 0L,
                        hourOfDay = hour
                    )
                )
                newSession.dbSessionId = id
                powerMonitor.recordDbWrite()
            }
        }
    }

    fun onScreenOn() {
        val nowWall = System.currentTimeMillis()
        lastScreenOnElapsedMs = SystemClock.elapsedRealtime()
        val dateKey = ChatUsageTracker.formatDateKey(nowWall)
        scope.launch {
            wellbeingDao.insertDeviceEvent(
                DeviceUnlockEntity(
                    dateKey = dateKey,
                    timestamp = nowWall,
                    eventType = DeviceEventType.SCREEN_ON
                )
            )
            powerMonitor.recordDbWrite()
        }
    }

    fun onDeviceUnlocked() {
        val nowWall = System.currentTimeMillis()
        val dateKey = ChatUsageTracker.formatDateKey(nowWall)
        scope.launch {
            wellbeingDao.insertDeviceEvent(
                DeviceUnlockEntity(
                    dateKey = dateKey,
                    timestamp = nowWall,
                    eventType = DeviceEventType.UNLOCK
                )
            )
            powerMonitor.recordDbWrite()
        }
    }

    fun onScreenOff() {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val screenDuration = (nowElapsed - lastScreenOnElapsedMs).coerceAtLeast(0L)

        synchronized(lock) {
            val current = activeApp
            if (current != null) {
                flushAppLocked(current, nowElapsed, nowWall, isClosing = true)
                activeApp = null
            }
            checkpointJob?.cancel()
            checkpointJob = null
        }

        val dateKey = ChatUsageTracker.formatDateKey(nowWall)
        scope.launch {
            wellbeingDao.insertDeviceEvent(
                DeviceUnlockEntity(
                    dateKey = dateKey,
                    timestamp = nowWall,
                    eventType = DeviceEventType.SCREEN_OFF,
                    screenDurationMs = screenDuration
                )
            )
            powerMonitor.recordDbWrite()
        }
    }

    fun onNotificationReceived(packageName: String, appName: String, wasCleared: Boolean) {
        val nowWall = System.currentTimeMillis()
        val dateKey = ChatUsageTracker.formatDateKey(nowWall)
        scope.launch {
            wellbeingDao.recordNotification(
                dateKey = dateKey,
                packageName = packageName,
                appName = appName,
                wasCleared = wasCleared,
                now = nowWall
            )
            powerMonitor.recordDbWrite()
        }
    }

    private fun startCheckpointLoopLocked() {
        if (checkpointJob?.isActive == true) return
        checkpointJob = scope.launch {
            while (isActive) {
                delay(CHECKPOINT_INTERVAL_MS)
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                synchronized(lock) {
                    val current = activeApp ?: return@launch
                    flushAppLocked(current, nowElapsed, nowWall, isClosing = false)
                    current.segmentStartElapsedMs = nowElapsed
                }
            }
        }
    }

    private fun flushAppLocked(
        session: ActiveAppSession,
        nowElapsed: Long,
        nowWall: Long,
        isClosing: Boolean
    ) {
        val deltaMs = (nowElapsed - session.segmentStartElapsedMs).coerceAtLeast(0L)
        val totalDurationMs = (nowElapsed - session.openedAtElapsedMs).coerceAtLeast(0L)

        val sessionId = session.dbSessionId
        if (sessionId > 0L) {
            scope.launch {
                wellbeingDao.updateAppSessionEnd(sessionId, nowWall, totalDurationMs)
                powerMonitor.recordDbWrite()
            }
        } else if (isClosing && totalDurationMs >= MIN_COMMIT_MS) {
            scope.launch {
                delay(150L)
                val resolvedId = session.dbSessionId
                if (resolvedId > 0L) {
                    wellbeingDao.updateAppSessionEnd(resolvedId, nowWall, totalDurationMs)
                    powerMonitor.recordDbWrite()
                }
            }
        }

        if (deltaMs < MIN_COMMIT_MS) return

        val isNewLaunch = !session.launchCounted
        session.launchCounted = true

        val dateKey = ChatUsageTracker.formatDateKey(nowWall)
        scope.launch {
            wellbeingDao.recordAppUsage(
                dateKey = dateKey,
                packageName = session.packageName,
                appName = session.appName,
                deltaMs = deltaMs,
                isNewLaunch = isNewLaunch,
                now = nowWall
            )
            powerMonitor.recordDbWrite()
        }
    }

    private fun resolveAppName(pkg: String): String {
        appNameCache[pkg]?.let { return it }
        AppPresets.knownLabel(pkg)?.let {
            appNameCache[pkg] = it
            return it
        }
        val resolved = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
        appNameCache[pkg] = resolved
        return resolved
    }

    companion object {
        private const val CHECKPOINT_INTERVAL_MS = 30_000L
        private const val MIN_COMMIT_MS = 1_000L

        internal fun isIgnoredSystemOverlay(pkg: String): Boolean {
            val lower = pkg.lowercase()
            return lower == "com.android.systemui" ||
                lower == "android" ||
                lower.contains("inputmethod") ||
                lower.contains("keyboard") ||
                lower.contains("gboard") ||
                lower.contains("swiftkey") ||
                lower.contains("honeyboard")
        }
    }
}
