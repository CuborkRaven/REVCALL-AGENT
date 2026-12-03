package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppSettings
import com.example.model.DeviceIdGenerator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.revCallDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "revcall_agent_settings"
)

class RevCallPreferences(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val SERVER_URL = stringPreferencesKey("server_url")
        val API_KEY = stringPreferencesKey("api_key")
        val COMPANY_NAME = stringPreferencesKey("company_name")
        val MANAGER_NAME = stringPreferencesKey("manager_name")
        val EXCLUDED_CONTACTS = stringPreferencesKey("excluded_contacts")
        val IGNORE_STARRED_CONTACTS = booleanPreferencesKey("ignore_starred_contacts")
        val LOG_RETENTION_DAYS = intPreferencesKey("log_retention_days")
        val MONITORED_FOLDER_PATH = stringPreferencesKey("monitored_folder_path")
        val MONITORED_TREE_URI = stringPreferencesKey("monitored_tree_uri")
        val MONITORED_FOLDER_DISPLAY = stringPreferencesKey("monitored_folder_display")
        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
        val MONITORING_STARTED_AT = longPreferencesKey("monitoring_started_at")
    }

    val settingsFlow: Flow<AppSettings> = context.revCallDataStore.data.map { prefs ->
        AppSettings(
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            serverUrl = prefs[Keys.SERVER_URL] ?: AppSettings.DEFAULT_SERVER_URL,
            apiKey = prefs[Keys.API_KEY] ?: AppSettings.DEFAULT_API_KEY,
            companyName = prefs[Keys.COMPANY_NAME] ?: AppSettings.DEFAULT_COMPANY_NAME,
            managerName = prefs[Keys.MANAGER_NAME] ?: AppSettings.DEFAULT_MANAGER_NAME,
            excludedContacts = prefs[Keys.EXCLUDED_CONTACTS] ?: AppSettings.DEFAULT_EXCLUDED_CONTACTS,
            ignoreStarredContacts = prefs[Keys.IGNORE_STARRED_CONTACTS]
                ?: AppSettings.DEFAULT_IGNORE_STARRED_CONTACTS,
            logRetentionDays = prefs[Keys.LOG_RETENTION_DAYS]
                ?: AppSettings.DEFAULT_LOG_RETENTION_DAYS,
            monitoredFolderPath = prefs[Keys.MONITORED_FOLDER_PATH]
                ?: AppSettings.DEFAULT_SAMSUNG_CALL_FOLDER,
            monitoredTreeUri = prefs[Keys.MONITORED_TREE_URI],
            monitoredFolderDisplay = prefs[Keys.MONITORED_FOLDER_DISPLAY]
                ?: AppSettings.DEFAULT_FOLDER_DISPLAY,
            isMonitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: false,
            monitoringStartedAt = prefs[Keys.MONITORING_STARTED_AT] ?: 0L
        )
    }

    suspend fun ensureDeviceId(): String {
        var resolved = ""
        context.revCallDataStore.edit { prefs ->
            val current = prefs[Keys.DEVICE_ID].orEmpty().trim()
            if (current.isEmpty()) {
                resolved = DeviceIdGenerator.generate()
                prefs[Keys.DEVICE_ID] = resolved
            } else {
                resolved = current
            }
        }
        return resolved
    }

    suspend fun saveConnectionConfig(
        apiKey: String,
        companyName: String,
        managerName: String,
        excludedContacts: String,
        ignoreStarredContacts: Boolean,
        logRetentionDays: Int,
        serverUrl: String = AppSettings.DEFAULT_SERVER_URL
    ) {
        context.revCallDataStore.edit { prefs ->
            prefs[Keys.API_KEY] = apiKey.trim()
            prefs[Keys.COMPANY_NAME] = companyName.trim()
            prefs[Keys.MANAGER_NAME] = managerName.trim()
            prefs[Keys.EXCLUDED_CONTACTS] = excludedContacts.trim()
            prefs[Keys.IGNORE_STARRED_CONTACTS] = ignoreStarredContacts
            prefs[Keys.LOG_RETENTION_DAYS] = logRetentionDays.coerceIn(1, 365)
            prefs[Keys.SERVER_URL] = serverUrl.trim().ifEmpty { AppSettings.DEFAULT_SERVER_URL }
        }
    }

    suspend fun saveSafFolder(treeUri: String, displayName: String) {
        context.revCallDataStore.edit { prefs ->
            prefs[Keys.MONITORED_TREE_URI] = treeUri
            prefs[Keys.MONITORED_FOLDER_DISPLAY] = displayName
        }
    }

    suspend fun resetToDefaultFolder() {
        context.revCallDataStore.edit { prefs ->
            prefs.remove(Keys.MONITORED_TREE_URI)
            prefs[Keys.MONITORED_FOLDER_PATH] = AppSettings.DEFAULT_SAMSUNG_CALL_FOLDER
            prefs[Keys.MONITORED_FOLDER_DISPLAY] = AppSettings.DEFAULT_FOLDER_DISPLAY
        }
    }

    suspend fun setMonitoringEnabled(enabled: Boolean, startedAtMillis: Long? = null) {
        context.revCallDataStore.edit { prefs ->
            prefs[Keys.MONITORING_ENABLED] = enabled
            if (enabled) {
                prefs[Keys.MONITORING_STARTED_AT] = startedAtMillis ?: System.currentTimeMillis()
            }
        }
    }

    suspend fun ensureMonitoringStartedTimestamp(): Long {
        var resolved = 0L
        context.revCallDataStore.edit { prefs ->
            val current = prefs[Keys.MONITORING_STARTED_AT] ?: 0L
            if (current <= 0L) {
                resolved = System.currentTimeMillis()
                prefs[Keys.MONITORING_STARTED_AT] = resolved
            } else {
                resolved = current
            }
        }
        return resolved
    }
}
