package com.notifocus.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "notifocus_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MASTER_ENABLED = booleanPreferencesKey("master_enabled")
    }

    val masterEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.MASTER_ENABLED] ?: true
    }

    suspend fun setMasterEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MASTER_ENABLED] = enabled
        }
    }
}
