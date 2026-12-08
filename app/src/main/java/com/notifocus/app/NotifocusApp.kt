package com.notifocus.app

import android.app.Application
import com.notifocus.app.calls.CallTrackerManager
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
        ChatUsageTracker(
            chatUsageDao = database.chatUsageDao(),
            chatSessionDao = database.chatSessionDao(),
            chatActivityEventDao = database.chatActivityEventDao()
        )
    }

    val callTrackerManager: CallTrackerManager by lazy {
        CallTrackerManager(
            context = this,
            callRecordDao = database.callRecordDao(),
            settings = settingsRepository
        )
    }

    override fun onCreate() {
        super.onCreate()
        instantUpdateManager.start()
        // Initialize call tracker so settings flow is warm
        callTrackerManager
    }
}
