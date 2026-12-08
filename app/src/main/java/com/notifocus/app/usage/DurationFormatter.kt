package com.notifocus.app.usage

object DurationFormatter {
    fun format(durationMs: Long): String {
        val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return when {
            hours > 0L -> if (minutes > 0L) "${hours}h ${minutes}m" else "${hours}h"
            minutes > 0L -> if (seconds > 0L && minutes < 10L) "${minutes}m ${seconds}s" else "${minutes}m"
            else -> "${seconds}s"
        }
    }
}
