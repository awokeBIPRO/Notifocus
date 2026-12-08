package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object ChatEventType {
    const val CHAT_OPENED = "CHAT_OPENED"
    const val MESSAGE_SENT = "MESSAGE_SENT"
}

@Entity(
    tableName = "chat_activity_events",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["packageName", "chatName"]),
        Index(value = ["eventType"])
    ]
)
data class ChatActivityEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val chatName: String,
    val eventType: String
)
