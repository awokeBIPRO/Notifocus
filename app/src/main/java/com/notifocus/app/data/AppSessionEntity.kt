package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "app_sessions",
    indices = [
        Index(value = ["dateKey"]),
        Index(value = ["openedAt"]),
        Index(value = ["packageName"])
    ]
)
data class AppSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val openedAt: Long,
    val closedAt: Long,
    val durationMs: Long,
    val hourOfDay: Int
)

data class HourlyUsageBucket(
    val hourOfDay: Int,
    val totalDurationMs: Long
)
