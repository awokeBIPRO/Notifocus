package com.notifocus.app

import android.app.Application
import com.notifocus.app.data.NotifocusDatabase
import com.notifocus.app.data.SettingsRepository
import com.notifocus.app.updater.InstantUpdateManager
import com.notifocus.app.usage.ChatUsageTracker

class NotifocusApp : Application() {

    val database: NotifocusDatabase by lazy {
        NotifocusDatabase.getInstance(this)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(this)
    }

    val instantUpdateManager: InstantUpdateManager by lazy {
        InstantUpdateManager(this, settingsRepository)
    }

    val chatUsageTracker: ChatUsageTracker by lazy {
        ChatUsageTracker(database.chatUsageDao())
    }

    override fun onCreate() {
        super.onCreate()
        instantUpdateManager.start()
    }
}
