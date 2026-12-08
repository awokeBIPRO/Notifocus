package com.notifocus.app.updater

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.notifocus.app.NotifocusApp
import com.notifocus.app.usage.ChatScreenDetector
import com.notifocus.app.usage.ChatUsageTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class NotifocusAutoInstallService : AccessibilityService() {

    private val lastClickMs = AtomicLong(0L)
    private val lastChatInspectMs = AtomicLong(0L)
    private val screenReceiverRegistered = AtomicBoolean(false)

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                chatTracker()?.stopAndFlush()
            }
        }
    }

    private fun chatTracker(): ChatUsageTracker? {
        return (application as? NotifocusApp)?.chatUsageTracker
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        registerScreenOffReceiver()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val eventPkg = event.packageName?.toString().orEmpty()

        // 1) Scoped auto-tapper for Notifocus self-updates
        if (AutoInstallCoordinator.isArmed() && eventPkg in PACKAGE_INSTALLER_PACKAGES) {
            handleAutoInstallEvent()
            return
        }

        // 2) Per-chat usage tracking for WhatsApp & Instagram
        handleChatUsageEvent(event, eventPkg)
    }

    private fun handleAutoInstallEvent() {
        val now = System.currentTimeMillis()
        if (now - lastClickMs.get() < CLICK_DEBOUNCE_MS) return

        val roots = collectCandidateRoots()
        for (root in roots) {
            if (tryClickMatchingButton(root, INSTALL_LABELS)) {
                lastClickMs.set(now)
                AutoInstallCoordinator.setStatus("Auto-tapped Update/Install")
                return
            }
            if (tryClickMatchingButton(root, DONE_LABELS)) {
                lastClickMs.set(now)
                AutoInstallCoordinator.disarm()
                AutoInstallCoordinator.setStatus("Update completed")
                return
            }
        }
    }

    private fun handleChatUsageEvent(event: AccessibilityEvent, eventPkg: String) {
        val tracker = chatTracker() ?: return
        if (isKeyboardPackage(eventPkg)) return

        // Detect Send button clicks inside WhatsApp / Instagram chats
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
            eventPkg in ChatScreenDetector.TRACKED_PACKAGES
        ) {
            if (ChatScreenDetector.isSendButtonClick(
                    packageName = eventPkg,
                    sourceNode = event.source,
                    eventText = event.text,
                    contentDescription = event.contentDescription
                )
            ) {
                tracker.onSendButtonClicked(eventPkg)
            }
            return
        }

        val root = rootInActiveWindow
        val activePkg = root?.packageName?.toString().orEmpty().ifBlank { eventPkg }
        if (isKeyboardPackage(activePkg)) return

        if (activePkg in ChatScreenDetector.TRACKED_PACKAGES) {
            if (root == null) return
            val now = System.currentTimeMillis()
            val isWindowStateChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            if (!isWindowStateChange && (now - lastChatInspectMs.get()) < CHAT_INSPECT_THROTTLE_MS) {
                return
            }
            lastChatInspectMs.set(now)

            val (detectedChat, snapshot) = ChatScreenDetector.detect(activePkg, root)
            tracker.updateInspectorSnapshot(snapshot)
            if (detectedChat != null) {
                tracker.onChatDetected(detectedChat)
            } else {
                tracker.onNotInChat()
            }
        } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && activePkg.isNotEmpty()) {
            tracker.onLeftChatApps()
        }
    }

    private fun isKeyboardPackage(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        val lower = pkg.lowercase()
        return lower.contains("inputmethod") ||
            lower.contains("keyboard") ||
            lower.contains("gboard") ||
            lower.contains("swiftkey") ||
            lower.contains("honeyboard")
    }

    private fun collectCandidateRoots(): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { list.add(it) }
        runCatching {
            windows?.forEach { window ->
                window.root?.let { root ->
                    if (root !in list) list.add(root)
                }
            }
        }
        return list
    }

    private fun tryClickMatchingButton(
        root: AccessibilityNodeInfo,
        labels: Set<String>
    ): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()

            val matches = labels.any { target ->
                text.equals(target, ignoreCase = true) || desc.equals(target, ignoreCase = true)
            }

            if (matches) {
                val clickableTarget = findClickableSelfOrParent(node)
                if (clickableTarget != null && clickableTarget.isEnabled) {
                    if (clickableTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true
                    }
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }

    private fun findClickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 4) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun registerScreenOffReceiver() {
        if (!screenReceiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenOffReceiver, filter)
            }
        }
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenReceiverRegistered.compareAndSet(true, false)) return
        runCatching { unregisterReceiver(screenOffReceiver) }
    }

    override fun onInterrupt() {
        chatTracker()?.stopAndFlush()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        chatTracker()?.stopAndFlush()
        unregisterScreenOffReceiver()
        _isConnected.value = false
        instanceRef = WeakReference(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        chatTracker()?.stopAndFlush()
        unregisterScreenOffReceiver()
        _isConnected.value = false
        instanceRef = WeakReference(null)
        super.onDestroy()
    }

    companion object {
        private const val CLICK_DEBOUNCE_MS = 650L
        private const val CHAT_INSPECT_THROTTLE_MS = 350L

        private val PACKAGE_INSTALLER_PACKAGES = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.oplus.appdetail",
            "com.coloros.appdetail"
        )

        private val INSTALL_LABELS = setOf(
            "Update",
            "Install",
            "Install anyway",
            "Continue"
        )

        private val DONE_LABELS = setOf(
            "Done"
        )

        @Volatile
        private var instanceRef: WeakReference<NotifocusAutoInstallService?> = WeakReference(null)

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        /**
         * Launches the PackageInstaller intent from the AccessibilityService context when bound,
         * which is exempt from Android 10+ Background Activity Launch restrictions.
         */
        fun launchInstallIntent(intent: Intent): Boolean {
            val service = instanceRef.get() ?: return false
            return runCatching {
                service.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = ComponentName(context, NotifocusAutoInstallService::class.java)
            return enabled.split(":").any { entry ->
                ComponentName.unflattenFromString(entry) == expected
            }
        }
    }
}
