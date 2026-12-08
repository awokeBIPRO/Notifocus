package com.notifocus.app.wellbeing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WellbeingLogicTest {

    @Test
    fun ignoresKeyboardsAndSystemUiButTracksRegularApps() {
        assertTrue(AppWellbeingTracker.isIgnoredSystemOverlay("com.android.systemui"))
        assertTrue(AppWellbeingTracker.isIgnoredSystemOverlay("com.google.android.inputmethod.latin"))
        assertTrue(AppWellbeingTracker.isIgnoredSystemOverlay("com.samsung.android.honeyboard"))

        assertFalse(AppWellbeingTracker.isIgnoredSystemOverlay("com.whatsapp"))
        assertFalse(AppWellbeingTracker.isIgnoredSystemOverlay("com.instagram.android"))
        assertFalse(AppWellbeingTracker.isIgnoredSystemOverlay("com.google.android.youtube"))
    }
}
