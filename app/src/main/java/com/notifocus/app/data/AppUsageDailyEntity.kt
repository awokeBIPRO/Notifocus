package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "app_usage_daily",
    indices = [
        Index(value = ["dateKey", "packageName"], unique = true),
        Index(value = ["dateKey"])
    ]
)
data class AppUsageDailyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val durationMs: Long = 0L,
    val launchCount: Int = 0,
    val lastUsedAt: Long = System.currentTimeMillis()
)

data class AppUsageSummary(
    val packageName: String,
    val appName: String,
    val totalDurationMs: Long,
    val totalLaunches: Int,
    val lastUsedAt: Long
)
