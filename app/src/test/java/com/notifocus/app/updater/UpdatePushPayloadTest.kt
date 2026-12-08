package com.notifocus.app.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePushPayloadTest {

    @Test
    fun parsesValidJsonAndMatchesAllDevices() {
        val json = """
            {
              "versionCode": 5,
              "versionName": "1.2.0",
              "apkUrl": "https://github.com/awokeBIPRO/Notifocus/releases/download/v1.2.0/Notifocus-v1.2.0-release.apk",
              "debugApkUrl": "https://github.com/awokeBIPRO/Notifocus/releases/download/v1.2.0/Notifocus-v1.2.0-debug.apk",
              "targets": ["all"]
            }
        """.trimIndent()

        val payload = UpdatePushPayload.parse(json)
        assertNotNull(payload)
        assertEquals(5, payload!!.versionCode)
        assertEquals("1.2.0", payload.versionName)
        assertTrue(payload.matchesDevice("bipro-phone"))
        assertTrue(payload.matchesDevice("anything"))
        assertEquals(payload.apkUrl, payload.resolveApkUrl(isDebugBuild = false))
        assertEquals(payload.debugApkUrl, payload.resolveApkUrl(isDebugBuild = true))
    }

    @Test
    fun matchesTargetedDevicesOnly() {
        val json = """
            {
              "versionCode": 6,
              "versionName": "1.2.1",
              "apkUrl": "https://example.com/app.apk",
              "targets": ["bipro-main", "pixel-8"]
            }
        """.trimIndent()

        val payload = UpdatePushPayload.parse(json)!!
        assertTrue(payload.matchesDevice("bipro-main"))
        assertTrue(payload.matchesDevice("BIPRO-MAIN"))
        assertTrue(payload.matchesDevice("pixel-8"))
        assertFalse(payload.matchesDevice("other-phone"))
    }

    @Test
    fun rejectsMalformedOrIncompletePayload() {
        assertNull(UpdatePushPayload.parse("not json"))
        assertNull(UpdatePushPayload.parse("""{"versionCode": 0, "apkUrl": "https://example.com/a.apk"}"""))
        assertNull(UpdatePushPayload.parse("""{"versionCode": 4}"""))
    }
}
