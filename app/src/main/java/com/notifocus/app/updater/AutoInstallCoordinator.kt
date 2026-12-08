package com.notifocus.app.updater

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object AutoInstallCoordinator {

    private val armedUntilEpochMs = AtomicLong(0L)
    private val pendingApkPathRef = AtomicReference<String?>(null)

    private val _pushConnected = MutableStateFlow(false)
    val pushConnected: StateFlow<Boolean> = _pushConnected.asStateFlow()

    private val _statusMessage = MutableStateFlow("Idle")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    fun arm(durationMs: Long = 45_000L) {
        armedUntilEpochMs.set(System.currentTimeMillis() + durationMs)
    }

    fun disarm() {
        armedUntilEpochMs.set(0L)
    }

    fun isArmed(): Boolean = System.currentTimeMillis() < armedUntilEpochMs.get()

    fun setPendingApkPath(path: String?) {
        pendingApkPathRef.set(path)
    }

    fun consumePendingApkPath(): String? = pendingApkPathRef.getAndSet(null)

    fun setPushConnected(connected: Boolean) {
        _pushConnected.value = connected
    }

    fun setStatus(message: String) {
        _statusMessage.value = message
    }
}
