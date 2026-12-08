package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chat_usage_daily",
    indices = [
        Index(value = ["dateKey", "packageName", "chatName"], unique = true),
        Index(value = ["dateKey"])
    ]
)
data class ChatUsageDailyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** Local date key in yyyy-MM-dd format */
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val chatName: String,
    val durationMs: Long = 0L,
    val sessionCount: Int = 0,
    val lastActiveAt: Long = System.currentTimeMillis()
)

data class ChatUsageSummary(
    val packageName: String,
    val appName: String,
    val chatName: String,
    val totalDurationMs: Long,
    val totalSessions: Int,
    val lastActiveAt: Long
)
