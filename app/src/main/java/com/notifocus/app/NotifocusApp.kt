package com.notifocus.app

import android.app.Application
import com.notifocus.app.data.NotifocusDatabase
import com.notifocus.app.data.SettingsRepository
import com.notifocus.app.updater.InstantUpdateManager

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

    override fun onCreate() {
        super.onCreate()
        instantUpdateManager.start()
    }
}
