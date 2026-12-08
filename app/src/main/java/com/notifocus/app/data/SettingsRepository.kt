package com.notifocus.app.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "notifocus_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MASTER_ENABLED = booleanPreferencesKey("master_enabled")
        val AUTO_UPDATE_ENABLED = booleanPreferencesKey("auto_update_enabled")
        val CALL_RECORDING_ENABLED = booleanPreferencesKey("call_recording_enabled")
        val DEVICE_ALIAS = stringPreferencesKey("device_alias")
        val LAST_PUSH_TIMESTAMP_SEC = longPreferencesKey("last_push_timestamp_sec")
    }

    val masterEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.MASTER_ENABLED] ?: true
    }

    val autoUpdateEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_UPDATE_ENABLED] ?: true
    }

    val callRecordingEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.CALL_RECORDING_ENABLED] ?: true
    }

    val deviceAlias: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEVICE_ALIAS]?.takeIf { it.isNotBlank() } ?: defaultDeviceAlias()
    }

    val lastPushTimestampSec: Flow<Long> = context.dataStore.data.map { prefs ->
        prefs[Keys.LAST_PUSH_TIMESTAMP_SEC] ?: 0L
    }

    suspend fun setMasterEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MASTER_ENABLED] = enabled
        }
    }

    suspend fun setAutoUpdateEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_UPDATE_ENABLED] = enabled
        }
    }

    suspend fun setCallRecordingEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CALL_RECORDING_ENABLED] = enabled
        }
    }

    suspend fun setDeviceAlias(alias: String) {
        val cleaned = alias.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9._-]"), "-")
        context.dataStore.edit { prefs ->
            prefs[Keys.DEVICE_ALIAS] = cleaned.ifBlank { defaultDeviceAlias() }
        }
    }

    suspend fun setLastPushTimestampSec(epochSec: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_PUSH_TIMESTAMP_SEC] = epochSec
        }
    }

    companion object {
        fun defaultDeviceAlias(): String {
            val raw = Build.MODEL.orEmpty().ifBlank { "android-device" }
            return raw.trim()
                .lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .ifBlank { "android-device" }
        }
    }
}
