package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object CallSource {
    const val PHONE = "Phone"
    const val WHATSAPP = "WhatsApp"
    const val WHATSAPP_BUSINESS = "WhatsApp Business"
    const val INSTAGRAM = "Instagram"
}

object CallDirection {
    const val INCOMING = "Incoming"
    const val OUTGOING = "Outgoing"
    const val UNKNOWN = "Call"
}

@Entity(
    tableName = "call_records",
    indices = [
        Index(value = ["startedAt"]),
        Index(value = ["source"])
    ]
)
data class CallRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val source: String,
    val direction: String,
    val contactName: String,
    val phoneNumber: String = "",
    val startedAt: Long,
    val answeredAt: Long = 0L,
    val endedAt: Long,
    val durationMs: Long,
    val recordingPath: String? = null,
    val recordingSource: String = ""
)
