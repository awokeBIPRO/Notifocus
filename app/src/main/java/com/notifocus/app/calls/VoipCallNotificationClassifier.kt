package com.notifocus.app.calls

import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.CallDirection
import com.notifocus.app.data.CallSource

enum class VoipCallNotificationState {
    NONE,
    RINGING_INCOMING,
    DIALING_OUTGOING,
    ONGOING_ACTIVE
}

data class VoipCallSignal(
    val source: String,
    val direction: String,
    val callerName: String,
    val state: VoipCallNotificationState
)

object VoipCallNotificationClassifier {

    private val VOIP_PACKAGES = setOf(
        AppPresets.WHATSAPP,
        AppPresets.WHATSAPP_BUSINESS,
        AppPresets.INSTAGRAM
    )

    fun classify(
        packageName: String,
        title: String,
        text: String,
        category: String?,
        isOngoing: Boolean
    ): VoipCallSignal? {
        if (packageName !in VOIP_PACKAGES) return null

        val source = when (packageName) {
            AppPresets.WHATSAPP -> CallSource.WHATSAPP
            AppPresets.WHATSAPP_BUSINESS -> CallSource.WHATSAPP_BUSINESS
            AppPresets.INSTAGRAM -> CallSource.INSTAGRAM
            else -> return null
        }

        val lowerText = text.trim().lowercase()
        val lowerTitle = title.trim().lowercase()
        val combined = "$lowerTitle $lowerText"

        // Ignore missed call notifications
        if (combined.contains("missed")) return null

        val isCallCategory = category == "call"

        val state = when {
            lowerText.contains("ongoing") ||
                lowerText.contains("in progress") ||
                lowerText.contains("tap to return to call") ||
                lowerText.contains("return to call") ||
                (isOngoing && (lowerText.contains("voice call") || lowerText.contains("video call") || lowerText.contains("audio call"))) -> {
                if (lowerText.contains("incoming")) VoipCallNotificationState.RINGING_INCOMING
                else VoipCallNotificationState.ONGOING_ACTIVE
            }

            lowerText.contains("incoming") && (lowerText.contains("call") || isCallCategory) -> {
                VoipCallNotificationState.RINGING_INCOMING
            }

            lowerText.contains("is calling") || lowerText.contains("calling you") -> {
                VoipCallNotificationState.RINGING_INCOMING
            }

            lowerText.startsWith("calling") || lowerText.contains("ringing") || lowerText.contains("dialing") -> {
                VoipCallNotificationState.DIALING_OUTGOING
            }

            isCallCategory && isOngoing -> {
                VoipCallNotificationState.ONGOING_ACTIVE
            }

            else -> VoipCallNotificationState.NONE
        }

        if (state == VoipCallNotificationState.NONE) return null

        val direction = when (state) {
            VoipCallNotificationState.RINGING_INCOMING -> CallDirection.INCOMING
            VoipCallNotificationState.DIALING_OUTGOING -> CallDirection.OUTGOING
            else -> CallDirection.UNKNOWN
        }

        val callerName = title.trim()
            .takeIf { it.isNotEmpty() && !it.equals(source, ignoreCase = true) }
            ?: "Unknown"

        return VoipCallSignal(
            source = source,
            direction = direction,
            callerName = callerName,
            state = state
        )
    }
}
