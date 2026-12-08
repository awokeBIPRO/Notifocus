package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cleared_logs")
data class ClearedLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val ruleId: Long?,
    val ruleName: String,
    val packageName: String,
    val appName: String,
    val senderTitle: String,
    val messageContent: String,
    val clearedAt: Long = System.currentTimeMillis(),
    val latencyMs: Long = 0L
)
