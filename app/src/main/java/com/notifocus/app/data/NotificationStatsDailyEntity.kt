package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_stats_daily",
    indices = [
        Index(value = ["dateKey", "packageName"], unique = true),
        Index(value = ["dateKey"])
    ]
)
data class NotificationStatsDailyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val receivedCount: Int = 0,
    val clearedCount: Int = 0,
    val lastReceivedAt: Long = System.currentTimeMillis()
)

data class NotificationAppSummary(
    val packageName: String,
    val appName: String,
    val totalReceived: Int,
    val totalCleared: Int,
    val lastReceivedAt: Long
)
