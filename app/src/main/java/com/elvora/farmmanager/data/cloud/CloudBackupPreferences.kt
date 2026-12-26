package com.elvora.farmmanager.data.cloud

import android.content.Context
import com.elvora.farmmanager.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CloudBackupState(
    val signedInEmail: String = "",
    val displayName: String = "",
    val webClientIdOverride: String = "",
    val autoBackupEnabled: Boolean = false,
    val lastBackupMillis: Long = 0L,
    val lastBackupFileName: String = "",
    val lastBackupSizeBytes: Long = 0L,
) {
    val isSignedIn: Boolean get() = signedInEmail.isNotBlank()
}

/**
 * Stores non-secret Google account metadata and cloud backup preferences in private SharedPreferences.
 * Keeps OAuth access tokens out of persistent storage and keeps ElvoraDatabase schema v1 untouched.
 */
class CloudBackupPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<CloudBackupState> = _state.asStateFlow()

    private fun readState(): CloudBackupState = CloudBackupState(
        signedInEmail = prefs.getString(KEY_EMAIL, "").orEmpty(),
        displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty(),
        webClientIdOverride = prefs.getString(KEY_WEB_CLIENT_ID, "").orEmpty(),
        autoBackupEnabled = prefs.getBoolean(KEY_AUTO_BACKUP, false),
        lastBackupMillis = prefs.getLong(KEY_LAST_BACKUP_MS, 0L),
        lastBackupFileName = prefs.getString(KEY_LAST_BACKUP_NAME, "").orEmpty(),
        lastBackupSizeBytes = prefs.getLong(KEY_LAST_BACKUP_SIZE, 0L),
    )

    fun effectiveWebClientId(): String {
        val override = _state.value.webClientIdOverride.trim()
        if (override.isNotBlank()) return override
        return runCatching { appContext.getString(R.string.google_web_client_id).trim() }.getOrDefault("")
    }

    fun saveSignedInAccount(email: String, displayName: String) {
        prefs.edit()
            .putString(KEY_EMAIL, email.trim())
            .putString(KEY_DISPLAY_NAME, displayName.trim())
            .apply()
        _state.value = readState()
    }

    fun clearAccount() {
        prefs.edit()
            .remove(KEY_EMAIL)
            .remove(KEY_DISPLAY_NAME)
            .putBoolean(KEY_AUTO_BACKUP, false)
            .apply()
        _state.value = readState()
    }

    fun saveWebClientId(clientId: String) {
        prefs.edit().putString(KEY_WEB_CLIENT_ID, clientId.trim()).apply()
        _state.value = readState()
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BACKUP, enabled).apply()
        _state.value = readState()
    }

    fun recordBackupSuccess(fileName: String, sizeBytes: Long, timestampMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_MS, timestampMillis)
            .putString(KEY_LAST_BACKUP_NAME, fileName)
            .putLong(KEY_LAST_BACKUP_SIZE, sizeBytes)
            .apply()
        _state.value = readState()
    }

    companion object {
        private const val PREFS_NAME = "elvora_cloud_backup_prefs"
        private const val KEY_EMAIL = "signed_in_email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_WEB_CLIENT_ID = "web_client_id_override"
        private const val KEY_AUTO_BACKUP = "auto_backup_enabled"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_LAST_BACKUP_NAME = "last_backup_name"
        private const val KEY_LAST_BACKUP_SIZE = "last_backup_size"
    }
}
