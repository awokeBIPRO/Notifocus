package com.notifocus.app.data

data class AppPreset(
    val displayName: String,
    val packageName: String
)

object AppPresets {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    const val INSTAGRAM = "com.instagram.android"
    const val TELEGRAM = "org.telegram.messenger"
    const val MESSENGER = "com.facebook.orca"
    const val SNAPCHAT = "com.snapchat.android"
    const val DISCORD = "com.discord"
    const val MESSAGES = "com.google.android.apps.messaging"

    val quickPresets: List<AppPreset> = listOf(
        AppPreset("WhatsApp", WHATSAPP),
        AppPreset("Instagram", INSTAGRAM),
        AppPreset("WhatsApp Business", WHATSAPP_BUSINESS),
        AppPreset("Telegram", TELEGRAM),
        AppPreset("Messenger", MESSENGER),
        AppPreset("Snapchat", SNAPCHAT),
        AppPreset("Discord", DISCORD),
        AppPreset("Messages", MESSAGES)
    )

    private val byPackage: Map<String, String> = quickPresets.associate { it.packageName to it.displayName }

    fun knownLabel(packageName: String): String? = byPackage[packageName]
}
