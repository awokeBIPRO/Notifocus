package com.notifocus.app.updater

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.PowerManager
import androidx.core.content.FileProvider
import com.notifocus.app.BuildConfig
import com.notifocus.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class InstantUpdateManager(
    private val context: Context,
    private val settings: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val downloading = AtomicBoolean(false)
    private val unlockReceiverRegistered = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)
    private val lastCatchUpMs = AtomicLong(0L)

    @Volatile
    private var currentEventSource: EventSource? = null

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var autoUpdateEnabledCached: Boolean = true

    @Volatile
    private var deviceAliasCached: String = SettingsRepository.defaultDeviceAlias()

    private val sseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // Infinite timeout for persistent SSE stream
            .pingInterval(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_USER_PRESENT) return
            val pendingPath = AutoInstallCoordinator.consumePendingApkPath()
            if (pendingPath != null) {
                val apkFile = File(pendingPath)
                if (apkFile.exists()) {
                    AutoInstallCoordinator.setStatus("Screen unlocked — launching installer...")
                    launchInstaller(apkFile)
                    return
                }
            }
            if (autoUpdateEnabledCached) {
                checkMissedPushesAndRefresh(force = false)
            }
        }
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return

        val topic = BuildConfig.NTFY_TOPIC.trim()
        if (topic.isEmpty()) {
            AutoInstallCoordinator.setStatus("Push topic not configured in this build")
            return
        }

        registerUnlockReceiver()

        scope.launch {
            settings.deviceAlias.collect { alias ->
                deviceAliasCached = alias
            }
        }

        scope.launch {
            settings.autoUpdateEnabled.collect { enabled ->
                autoUpdateEnabledCached = enabled
                if (enabled) {
                    connectSse(topic)
                    checkMissedPushesAndRefresh(force = true)
                } else {
                    disconnectSse()
                    AutoInstallCoordinator.setStatus("Auto-update disabled")
                }
            }
        }

        registerNetworkCallback(topic)
    }

    /**
     * Checks ntfy's recent cache (since=24h) for any update pushed while the phone was
     * locked/asleep/offline, and refreshes the SSE connection if needed.
     */
    fun checkMissedPushesAndRefresh(force: Boolean = true) {
        val topic = BuildConfig.NTFY_TOPIC.trim()
        if (topic.isEmpty()) return

        val now = System.currentTimeMillis()
        if (!force && (now - lastCatchUpMs.get()) < UNLOCK_CATCHUP_COOLDOWN_MS) {
            return
        }
        lastCatchUpMs.set(now)

        scope.launch {
            if (!autoUpdateEnabledCached && !force) return@launch
            if (force) {
                AutoInstallCoordinator.setStatus("Checking for missed updates...")
            }

            var foundNewer = false
            runCatching {
                val url = "https://ntfy.sh/$topic/json?poll=1&since=24h"
                val req = Request.Builder().url(url).build()
                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    val payloads = body.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .mapNotNull { line ->
                            val env = runCatching { JSONObject(line) }.getOrNull() ?: return@mapNotNull null
                            if (env.optString("event") != "message") return@mapNotNull null
                            val msg = env.optString("message").trim()
                            UpdatePushPayload.parse(msg)
                        }
                        .filter { it.matchesDevice(deviceAliasCached) }
                        .filter { it.force || it.versionCode > BuildConfig.VERSION_CODE }
                        .toList()

                    val latest = payloads.maxByOrNull { it.versionCode }
                    if (latest != null) {
                        foundNewer = true
                        downloadAndInstall(latest)
                    }
                }
            }

            if (!foundNewer && force) {
                AutoInstallCoordinator.setStatus("Up to date (v${BuildConfig.VERSION_NAME})")
            }

            if (autoUpdateEnabledCached && (!AutoInstallCoordinator.pushConnected.value || force)) {
                reconnectAttempts.set(0)
                connectSse(topic)
            }
        }
    }

    private fun registerNetworkCallback(topic: String) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (autoUpdateEnabledCached) {
                        reconnectAttempts.set(0)
                        checkMissedPushesAndRefresh(force = false)
                        if (!AutoInstallCoordinator.pushConnected.value) {
                            scope.launch { connectSse(topic) }
                        }
                    }
                }
            })
        }
    }

    private suspend fun connectSse(topic: String) {
        disconnectSse()
        if (!autoUpdateEnabledCached) return

        val lastTs = settings.lastPushTimestampSec.first()
        val sinceParam = if (lastTs > 0L) lastTs.toString() else "24h"
        val url = "https://ntfy.sh/$topic/sse?since=$sinceParam"

        AutoInstallCoordinator.setStatus("Connecting instant push...")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/event-stream")
            .build()

        val factory = EventSources.createFactory(sseClient)
        currentEventSource = factory.newEventSource(request, object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                reconnectAttempts.set(0)
                AutoInstallCoordinator.setPushConnected(true)
                AutoInstallCoordinator.setStatus("Connected (instant push active)")
            }

            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                handleSseData(data)
            }

            override fun onClosed(eventSource: EventSource) {
                AutoInstallCoordinator.setPushConnected(false)
                scheduleReconnect(topic)
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                AutoInstallCoordinator.setPushConnected(false)
                AutoInstallCoordinator.setStatus("Reconnecting push...")
                scheduleReconnect(topic)
            }
        })
    }

    private fun disconnectSse() {
        reconnectJob?.cancel()
        reconnectJob = null
        currentEventSource?.cancel()
        currentEventSource = null
        AutoInstallCoordinator.setPushConnected(false)
    }

    private fun scheduleReconnect(topic: String) {
        if (!autoUpdateEnabledCached) return
        if (reconnectJob?.isActive == true) return
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffMs = (3_000L * (1L shl (attempt - 1).coerceAtMost(4))).coerceAtMost(60_000L)
        reconnectJob = scope.launch {
            delay(backoffMs)
            if (autoUpdateEnabledCached) {
                connectSse(topic)
            }
        }
    }

    private fun handleSseData(data: String) {
        val envelope = runCatching { JSONObject(data) }.getOrNull() ?: return
        val event = envelope.optString("event", "")
        if (event != "message") return

        val eventTimeSec = envelope.optLong("time", 0L)
        val rawMessage = envelope.optString("message", "").trim()
        if (rawMessage.isEmpty()) return

        scope.launch {
            if (!autoUpdateEnabledCached) return@launch

            val payload = UpdatePushPayload.parse(rawMessage) ?: return@launch
            if (!payload.matchesDevice(deviceAliasCached)) {
                if (eventTimeSec > 0L) settings.setLastPushTimestampSec(eventTimeSec + 1L)
                AutoInstallCoordinator.setStatus(
                    "Ignored v${payload.versionName} (targeted: ${payload.targets.joinToString()})"
                )
                return@launch
            }

            if (!payload.force && payload.versionCode <= BuildConfig.VERSION_CODE) {
                if (eventTimeSec > 0L) settings.setLastPushTimestampSec(eventTimeSec + 1L)
                AutoInstallCoordinator.setStatus("Already on v${BuildConfig.VERSION_NAME}")
                return@launch
            }

            val ok = downloadAndInstall(payload)
            if (ok && eventTimeSec > 0L) {
                settings.setLastPushTimestampSec(eventTimeSec + 1L)
            }
        }
    }

    private fun downloadAndInstall(payload: UpdatePushPayload): Boolean {
        if (!downloading.compareAndSet(false, true)) return false
        try {
            val url = payload.resolveApkUrl(BuildConfig.DEBUG)
            AutoInstallCoordinator.setStatus("Downloading v${payload.versionName}...")

            val request = Request.Builder().url(url).build()
            val response = downloadClient.newCall(request).execute()
            if (!response.isSuccessful) {
                AutoInstallCoordinator.setStatus("Download failed (HTTP ${response.code})")
                response.close()
                return false
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "notifocus-update.apk")
            response.body?.byteStream()?.use { input ->
                apkFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            response.close()

            if (!apkFile.exists() || apkFile.length() < 100_000L) {
                AutoInstallCoordinator.setStatus("Downloaded APK appears invalid")
                return false
            }

            if (!context.packageManager.canRequestPackageInstalls()) {
                AutoInstallCoordinator.setStatus(
                    "Downloaded v${payload.versionName} — enable 'Install unknown apps' in Settings"
                )
                return false
            }

            if (isDeviceUnlocked()) {
                AutoInstallCoordinator.setStatus("Installing v${payload.versionName}...")
                launchInstaller(apkFile)
            } else {
                AutoInstallCoordinator.setPendingApkPath(apkFile.absolutePath)
                AutoInstallCoordinator.setStatus("v${payload.versionName} ready — will auto-install on unlock")
                registerUnlockReceiver()
            }
            return true
        } catch (e: Exception) {
            AutoInstallCoordinator.setStatus("Update error: ${e.message ?: "unknown"}")
            return false
        } finally {
            downloading.set(false)
        }
    }

    private fun isDeviceUnlocked(): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val unlocked = km?.isKeyguardLocked == false
        val interactive = pm?.isInteractive == true
        return unlocked && interactive
    }

    private fun registerUnlockReceiver() {
        if (!unlockReceiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(unlockReceiver, filter)
            }
        }
    }

    private fun launchInstaller(apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        }

        // Arm the scoped AccessibilityService for 45s to auto-tap "Update" / "Install"
        AutoInstallCoordinator.arm(45_000L)

        // Prefer launching from AccessibilityService context (exempt from Android 10+ BAL limits)
        val launchedViaAccessibility = NotifocusAutoInstallService.launchInstallIntent(installIntent)
        if (!launchedViaAccessibility) {
            runCatching {
                context.startActivity(installIntent)
            }.onFailure {
                AutoInstallCoordinator.setStatus("Enable Accessibility Service to auto-launch installer")
            }
        }
    }

    companion object {
        private const val UNLOCK_CATCHUP_COOLDOWN_MS = 20_000L
    }
}
