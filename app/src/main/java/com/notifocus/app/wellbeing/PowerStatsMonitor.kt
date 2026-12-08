package com.notifocus.app.wellbeing

import android.content.Context
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

data class PowerSnapshot(
    val uptimeMs: Long,
    val appCpuMs: Long,
    val cpuUsagePercent: Double,
    val estimatedDrainMah: Double,
    val estimatedPercentPerHour: Double,
    val accessibilityEvents: Long,
    val notificationEvents: Long,
    val dbWrites: Long,
    val batteryLevelPercent: Int,
    val deviceCurrentMa: Double?
)

class PowerStatsMonitor(private val context: Context) {

    private val processStartElapsedMs = SystemClock.elapsedRealtime()
    private val accessibilityEventCount = AtomicLong(0L)
    private val notificationEventCount = AtomicLong(0L)
    private val dbWriteCount = AtomicLong(0L)

    fun recordAccessibilityEvent() {
        accessibilityEventCount.incrementAndGet()
    }

    fun recordNotificationEvent() {
        notificationEventCount.incrementAndGet()
    }

    fun recordDbWrite() {
        dbWriteCount.incrementAndGet()
    }

    fun captureSnapshot(): PowerSnapshot {
        val uptimeMs = (SystemClock.elapsedRealtime() - processStartElapsedMs).coerceAtLeast(1_000L)
        val cpuMs = Process.getElapsedCpuTime().coerceAtLeast(0L)
        val cpuPercent = (cpuMs.toDouble() / uptimeMs.toDouble()) * 100.0

        // Conservative smartphone power model for Notifocus:
        // ~180 mA active single-core CPU draw + ~0.6 mA idle SSE keep-alive radio overhead
        val cpuHours = cpuMs.toDouble() / 3_600_000.0
        val uptimeHours = uptimeMs.toDouble() / 3_600_000.0
        val estimatedMah = (cpuHours * 180.0) + (uptimeHours * 0.6)
        // Relative to a typical 4500 mAh battery
        val estimatedPctPerHour = if (uptimeHours > 0.001) {
            ((estimatedMah / 4500.0) * 100.0) / uptimeHours
        } else {
            0.0
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: -1
        val rawCurrentUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = if (rawCurrentUa != null && rawCurrentUa != Int.MIN_VALUE && rawCurrentUa != 0) {
            rawCurrentUa / 1000.0
        } else {
            null
        }

        return PowerSnapshot(
            uptimeMs = uptimeMs,
            appCpuMs = cpuMs,
            cpuUsagePercent = cpuPercent,
            estimatedDrainMah = estimatedMah,
            estimatedPercentPerHour = estimatedPctPerHour,
            accessibilityEvents = accessibilityEventCount.get(),
            notificationEvents = notificationEventCount.get(),
            dbWrites = dbWriteCount.get(),
            batteryLevelPercent = level,
            deviceCurrentMa = currentMa
        )
    }
}
