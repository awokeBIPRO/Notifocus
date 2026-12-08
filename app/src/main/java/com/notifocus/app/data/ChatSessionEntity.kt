package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chat_sessions",
    indices = [
        Index(value = ["dateKey"]),
        Index(value = ["packageName", "chatName"]),
        Index(value = ["openedAt"])
    ]
)
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val chatName: String,
    val openedAt: Long,
    val closedAt: Long,
    val durationMs: Long
)
