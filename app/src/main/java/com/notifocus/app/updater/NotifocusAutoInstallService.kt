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
import com.notifocus.app.wellbeing.AppWellbeingTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class InstallerInspectorSnapshot(
    val timestampMs: Long,
    val packageName: String,
    val nodeSummary: String
)

class NotifocusAutoInstallService : AccessibilityService() {

    private val lastClickMs = AtomicLong(0L)
    private val lastChatInspectMs = AtomicLong(0L)
    private val screenReceiverRegistered = AtomicBoolean(false)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    chatTracker()?.stopAndFlush()
                    wellbeingTracker()?.onScreenOff()
                }
                Intent.ACTION_SCREEN_ON -> {
                    wellbeingTracker()?.onScreenOn()
                }
                Intent.ACTION_USER_PRESENT -> {
                    wellbeingTracker()?.onDeviceUnlocked()
                }
            }
        }
    }

    private fun appOrNull(): NotifocusApp? = application as? NotifocusApp
    private fun chatTracker(): ChatUsageTracker? = appOrNull()?.chatUsageTracker
    private fun wellbeingTracker(): AppWellbeingTracker? = appOrNull()?.appWellbeingTracker

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        registerScreenReceiver()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        appOrNull()?.powerStatsMonitor?.recordAccessibilityEvent()

        val eventPkg = event.packageName?.toString().orEmpty()

        // 1) Scoped auto-tapper + diagnostic snapshot for Notifocus self-updates (active 45s only)
        if (AutoInstallCoordinator.isArmed() && eventPkg != packageName && eventPkg.isNotEmpty()) {
            handleAutoInstallEvent(eventPkg)
        }

        // 2) Full Digital Wellbeing: track foreground app changes on window state change
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val activePkg = rootInActiveWindow?.packageName?.toString().orEmpty().ifBlank { eventPkg }
            if (activePkg.isNotEmpty()) {
                wellbeingTracker()?.onForegroundAppChanged(activePkg)
            }
        }

        // 3) Per-chat usage & sent-message tracking for WhatsApp & Instagram
        handleChatUsageEvent(event, eventPkg)
    }

    private fun handleAutoInstallEvent(eventPkg: String) {
        val roots = collectCandidateRoots()
        if (roots.isEmpty()) return

        // Always capture a lightweight diagnostic snapshot while armed so the user can copy it if OEM blocks tap
        val isInstallerLike = isLikelyInstallerPackage(eventPkg) ||
            roots.any { isLikelyInstallerPackage(it.packageName?.toString().orEmpty()) } ||
            roots.any { containsNotifocusText(it) }

        if (!isInstallerLike) return

        captureInstallerSnapshot(eventPkg, roots)

        val now = System.currentTimeMillis()
        if (now - lastClickMs.get() < CLICK_DEBOUNCE_MS) return

        for (root in roots) {
            if (tryClickMatchingButton(root, INSTALL_LABELS)) {
                lastClickMs.set(now)
                AutoInstallCoordinator.setStatus("Auto-tapped Update/Install")
                return
            }
            if (containsNotifocusText(root) && tryClickByViewId(root, INSTALL_BUTTON_IDS)) {
                lastClickMs.set(now)
                AutoInstallCoordinator.setStatus("Auto-tapped Installer Button")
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

    private fun isLikelyInstallerPackage(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        val lower = pkg.lowercase()
        return lower in PACKAGE_INSTALLER_PACKAGES ||
            lower.contains("packageinstaller") ||
            lower.contains("appinstaller") ||
            lower.contains("appdetail") ||
            lower.contains("securitycenter")
    }

    private fun containsNotifocusText(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 80) {
            val node = queue.removeFirst()
            visited++
            val t = node.text?.toString().orEmpty()
            val d = node.contentDescription?.toString().orEmpty()
            if (t.contains("notifocus", ignoreCase = true) || d.contains("notifocus", ignoreCase = true)) {
                return true
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }

    private fun captureInstallerSnapshot(eventPkg: String, roots: List<AccessibilityNodeInfo>) {
        val lines = ArrayList<String>(28)
        for (root in roots) {
            val rootPkg = root.packageName?.toString().orEmpty()
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < 120 && lines.size < 26) {
                val node = queue.removeFirst()
                visited++
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val id = node.viewIdResourceName.orEmpty().substringAfter(":id/", "")
                val cls = node.className?.toString()?.substringAfterLast('.').orEmpty()
                if (text.isNotEmpty() || desc.isNotEmpty() || node.isClickable) {
                    lines.add(
                        "[$rootPkg] $cls id=$id click=${node.isClickable} text=\"${text.take(36)}\" desc=\"${desc.take(30)}\""
                    )
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            }
        }
        if (lines.isNotEmpty()) {
            _lastInstallerSnapshot.value = InstallerInspectorSnapshot(
                timestampMs = System.currentTimeMillis(),
                packageName = eventPkg,
                nodeSummary = lines.joinToString("\n")
            )
        }
    }

    private fun tryClickByViewId(root: AccessibilityNodeInfo, ids: Set<String>): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 120) {
            val node = queue.removeFirst()
            visited++
            val resId = node.viewIdResourceName.orEmpty()
            val shortId = resId.substringAfter(":id/", "")
            if (resId in ids || shortId in ids) {
                val clickable = findClickableSelfOrParent(node)
                if (clickable != null && clickable.isEnabled) {
                    if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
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
        var visited = 0

        while (queue.isNotEmpty() && visited < 150) {
            val node = queue.removeFirst()
            visited++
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
        while (current != null && depth < 5) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun registerScreenReceiver() {
        if (!screenReceiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
        }
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered.compareAndSet(true, false)) return
        runCatching { unregisterReceiver(screenReceiver) }
    }

    override fun onInterrupt() {
        chatTracker()?.stopAndFlush()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        chatTracker()?.stopAndFlush()
        unregisterScreenReceiver()
        _isConnected.value = false
        instanceRef = WeakReference(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        chatTracker()?.stopAndFlush()
        unregisterScreenReceiver()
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
            "com.miui.securitycenter",
            "com.samsung.android.packageinstaller",
            "com.oplus.appdetail",
            "com.oplus.packageinstaller",
            "com.coloros.appdetail",
            "com.vivo.appinstaller",
            "com.huawei.appmarket"
        )

        private val INSTALL_LABELS = setOf(
            "Update",
            "Install",
            "Install anyway",
            "Continue",
            "Continue installing",
            "Update anyway",
            "Allow"
        )

        private val INSTALL_BUTTON_IDS = setOf(
            "android:id/button1",
            "button1",
            "ok_button",
            "install_button",
            "btn_install"
        )

        private val DONE_LABELS = setOf(
            "Done"
        )

        @Volatile
        private var instanceRef: WeakReference<NotifocusAutoInstallService?> = WeakReference(null)

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _lastInstallerSnapshot = MutableStateFlow<InstallerInspectorSnapshot?>(null)
        val lastInstallerSnapshot: StateFlow<InstallerInspectorSnapshot?> = _lastInstallerSnapshot.asStateFlow()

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
