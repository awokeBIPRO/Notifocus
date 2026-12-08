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

class InstantUpdateManager(
    private val context: Context,
    private val settings: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val downloading = AtomicBoolean(false)
    private val unlockReceiverRegistered = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)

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
            unregisterUnlockReceiver()
            val pendingPath = AutoInstallCoordinator.consumePendingApkPath() ?: return
            val apkFile = File(pendingPath)
            if (apkFile.exists()) {
                AutoInstallCoordinator.setStatus("Screen unlocked — launching installer...")
                launchInstaller(apkFile)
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
                } else {
                    disconnectSse()
                    AutoInstallCoordinator.setStatus("Auto-update disabled")
                }
            }
        }

        registerNetworkCallback(topic)
    }

    private fun registerNetworkCallback(topic: String) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (autoUpdateEnabledCached && !AutoInstallCoordinator.pushConnected.value) {
                        reconnectAttempts.set(0)
                        scope.launch { connectSse(topic) }
                    }
                }
            })
        }
    }

    private suspend fun connectSse(topic: String) {
        disconnectSse()
        if (!autoUpdateEnabledCached) return

        val lastTs = settings.lastPushTimestampSec.first()
        val sinceParam = if (lastTs > 0L) lastTs.toString() else "10m"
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
            if (eventTimeSec > 0L) {
                settings.setLastPushTimestampSec(eventTimeSec + 1L)
            }
            if (!autoUpdateEnabledCached) return@launch

            val payload = UpdatePushPayload.parse(rawMessage) ?: return@launch
            if (!payload.matchesDevice(deviceAliasCached)) {
                AutoInstallCoordinator.setStatus(
                    "Ignored v${payload.versionName} (targeted: ${payload.targets.joinToString()})"
                )
                return@launch
            }

            if (!payload.force && payload.versionCode <= BuildConfig.VERSION_CODE) {
                AutoInstallCoordinator.setStatus("Already on v${BuildConfig.VERSION_NAME}")
                return@launch
            }

            downloadAndInstall(payload)
        }
    }

    private fun downloadAndInstall(payload: UpdatePushPayload) {
        if (!downloading.compareAndSet(false, true)) return
        try {
            val url = payload.resolveApkUrl(BuildConfig.DEBUG)
            AutoInstallCoordinator.setStatus("Downloading v${payload.versionName}...")

            val request = Request.Builder().url(url).build()
            val response = downloadClient.newCall(request).execute()
            if (!response.isSuccessful) {
                AutoInstallCoordinator.setStatus("Download failed (HTTP ${response.code})")
                response.close()
                return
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
                return
            }

            if (!context.packageManager.canRequestPackageInstalls()) {
                AutoInstallCoordinator.setStatus(
                    "Downloaded v${payload.versionName} — enable 'Install unknown apps' in Settings"
                )
                return
            }

            if (isDeviceUnlocked()) {
                AutoInstallCoordinator.setStatus("Installing v${payload.versionName}...")
                launchInstaller(apkFile)
            } else {
                AutoInstallCoordinator.setPendingApkPath(apkFile.absolutePath)
                AutoInstallCoordinator.setStatus("v${payload.versionName} ready — will auto-install on unlock")
                registerUnlockReceiver()
            }
        } catch (e: Exception) {
            AutoInstallCoordinator.setStatus("Update error: ${e.message ?: "unknown"}")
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

    private fun unregisterUnlockReceiver() {
        if (!unlockReceiverRegistered.compareAndSet(true, false)) return
        runCatching { context.unregisterReceiver(unlockReceiver) }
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
}
