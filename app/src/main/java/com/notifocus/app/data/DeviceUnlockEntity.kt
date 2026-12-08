package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object DeviceEventType {
    const val UNLOCK = "UNLOCK"
    const val SCREEN_ON = "SCREEN_ON"
    const val SCREEN_OFF = "SCREEN_OFF"
}

@Entity(
    tableName = "device_unlock_events",
    indices = [
        Index(value = ["dateKey"]),
        Index(value = ["timestamp"]),
        Index(value = ["eventType"])
    ]
)
data class DeviceUnlockEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dateKey: String,
    val timestamp: Long,
    val eventType: String,
    val screenDurationMs: Long = 0L
)
