package com.notifocus.app.updater

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

class NotifocusAutoInstallService : AccessibilityService() {

    private val lastClickMs = AtomicLong(0L)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!AutoInstallCoordinator.isArmed()) return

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

    override fun onInterrupt() {
        // Nothing to clean up
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        instanceRef = WeakReference(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isConnected.value = false
        instanceRef = WeakReference(null)
        super.onDestroy()
    }

    companion object {
        private const val CLICK_DEBOUNCE_MS = 650L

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
