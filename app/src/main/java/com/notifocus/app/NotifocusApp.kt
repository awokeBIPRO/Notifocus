package com.notifocus.app

import android.app.Application
import com.notifocus.app.data.NotifocusDatabase
import com.notifocus.app.data.SettingsRepository

class NotifocusApp : Application() {

    val database: NotifocusDatabase by lazy {
        NotifocusDatabase.getInstance(this)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(this)
    }
}
