package com.notifocus.app.calls

import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.CallDirection
import com.notifocus.app.data.CallSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VoipCallClassifierTest {

    @Test
    fun detectsWhatsAppIncomingAndOngoingCalls() {
        val incoming = VoipCallNotificationClassifier.classify(
            packageName = AppPresets.WHATSAPP,
            title = "Didi",
            text = "Incoming voice call",
            category = "call",
            isOngoing = true
        )
        assertNotNull(incoming)
        assertEquals(CallSource.WHATSAPP, incoming?.source)
        assertEquals(CallDirection.INCOMING, incoming?.direction)
        assertEquals("Didi", incoming?.callerName)
        assertEquals(VoipCallNotificationState.RINGING_INCOMING, incoming?.state)

        val ongoing = VoipCallNotificationClassifier.classify(
            packageName = AppPresets.WHATSAPP,
            title = "Didi",
            text = "Ongoing voice call",
            category = "call",
            isOngoing = true
        )
        assertNotNull(ongoing)
        assertEquals(VoipCallNotificationState.ONGOING_ACTIVE, ongoing?.state)
    }

    @Test
    fun detectsInstagramCallsAndIgnoresMissedOrRegularMessages() {
        val igCall = VoipCallNotificationClassifier.classify(
            packageName = AppPresets.INSTAGRAM,
            title = "Rahul",
            text = "Tap to return to call",
            category = "call",
            isOngoing = true
        )
        assertNotNull(igCall)
        assertEquals(CallSource.INSTAGRAM, igCall?.source)
        assertEquals(VoipCallNotificationState.ONGOING_ACTIVE, igCall?.state)

        val missed = VoipCallNotificationClassifier.classify(
            packageName = AppPresets.WHATSAPP,
            title = "Rahul",
            text = "Missed voice call",
            category = "call",
            isOngoing = false
        )
        assertNull(missed)

        val regularMessage = VoipCallNotificationClassifier.classify(
            packageName = AppPresets.WHATSAPP,
            title = "Rahul",
            text = "Call me later!",
            category = "msg",
            isOngoing = false
        )
        assertNull(regularMessage)
    }
}
