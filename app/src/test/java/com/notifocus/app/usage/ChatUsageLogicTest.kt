package com.notifocus.app.usage

import com.notifocus.app.data.AppPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatUsageLogicTest {

    @Test
    fun formatsDurationsReadably() {
        assertEquals("0s", DurationFormatter.format(0L))
        assertEquals("45s", DurationFormatter.format(45_000L))
        assertEquals("3m 12s", DurationFormatter.format(192_000L))
        assertEquals("14m", DurationFormatter.format(14 * 60_000L + 22_000L))
        assertEquals("2h", DurationFormatter.format(2 * 3_600_000L))
        assertEquals("2h 15m", DurationFormatter.format(2 * 3_600_000L + 15 * 60_000L))
    }

    @Test
    fun filtersOutNonChatLabelsAndAcceptsPersonNames() {
        assertTrue(ChatScreenDetector.isValidChatNameCandidate("Didi"))
        assertTrue(ChatScreenDetector.isValidChatNameCandidate("didiiii 🫶💖"))
        assertTrue(ChatScreenDetector.isValidChatNameCandidate("Rahul Sharma"))
        assertTrue(ChatScreenDetector.isValidChatNameCandidate("alex_99"))

        assertFalse(ChatScreenDetector.isValidChatNameCandidate("WhatsApp"))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("Instagram"))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("online"))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("typing..."))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("last seen today at 2:10 PM"))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("Active 5m ago"))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("12:45 PM"))
        assertFalse(ChatScreenDetector.isValidChatNameCandidate("99+"))
    }

    @Test
    fun detectsSendButtonClicksAndRealDraftText() {
        assertTrue(
            ChatScreenDetector.isSendButtonMatch(
                packageName = AppPresets.WHATSAPP,
                resIdShort = "send",
                text = "",
                contentDescription = "Send"
            )
        )
        assertTrue(
            ChatScreenDetector.isSendButtonMatch(
                packageName = AppPresets.INSTAGRAM,
                resIdShort = "row_thread_composer_button_send",
                text = "Send",
                contentDescription = ""
            )
        )
        assertFalse(
            ChatScreenDetector.isSendButtonMatch(
                packageName = AppPresets.INSTAGRAM,
                resIdShort = "row_thread_composer_button_camera",
                text = "",
                contentDescription = "Camera"
            )
        )

        assertFalse(ChatScreenDetector.isRealDraftText("Message…", "Message…"))
        assertFalse(ChatScreenDetector.isRealDraftText("Message...", ""))
        assertFalse(ChatScreenDetector.isRealDraftText("", "Message…"))
        assertTrue(ChatScreenDetector.isRealDraftText("hey on my way!", "Message…"))
    }
}
