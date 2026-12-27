package com.elvora.farmmanager.data.cloud

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.Locale

enum class BackupRunStatus {
    IDLE,
    RUNNING,
    SUCCEEDED,
    FAILED,
    NEEDS_REAUTH,
}

data class CloudBackupState(
    val signedInEmail: String = "",
    val displayName: String = "",
    val autoBackupEnabled: Boolean = false,
    val lastBackupMillis: Long = 0L,
    val lastBackupFileName: String = "",
    val lastBackupSizeBytes: Long = 0L,
    val backupStatus: BackupRunStatus = BackupRunStatus.IDLE,
    val lastBackupError: String = "",
    val retentionCount: Int = DEFAULT_RETENTION_COUNT,
) {
    val isSignedIn: Boolean get() = signedInEmail.isNotBlank()

    companion object {
        const val DEFAULT_RETENTION_COUNT = 30
    }
}

/**
 * Stores non-secret connected Google account metadata and per-account backup preferences
 * in private SharedPreferences. Metadata is isolated per Google account email so switching
 * accounts never leaks another account's backup timestamps, status, or auto-backup toggle.
 * OAuth access tokens are never written to disk, and ElvoraDatabase schema v1 stays untouched.
 */
class CloudBackupPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<CloudBackupState> = _state.asStateFlow()

    // Keep strong reference so SharedPreferences does not GC the listener.
    private val prefChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _state.value = readState()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefChangeListener)
    }

    private fun readState(): CloudBackupState {
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        if (email.isBlank()) {
            return CloudBackupState()
        }
        val statusName = prefs.getString(accountKey(email, FIELD_STATUS), BackupRunStatus.IDLE.name).orEmpty()
        val status = runCatching { BackupRunStatus.valueOf(statusName) }.getOrDefault(BackupRunStatus.IDLE)
        return CloudBackupState(
            signedInEmail = email,
            displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty(),
            autoBackupEnabled = prefs.getBoolean(accountKey(email, FIELD_AUTO_BACKUP), false),
            lastBackupMillis = prefs.getLong(accountKey(email, FIELD_LAST_BACKUP_MS), 0L),
            lastBackupFileName = prefs.getString(accountKey(email, FIELD_LAST_BACKUP_NAME), "").orEmpty(),
            lastBackupSizeBytes = prefs.getLong(accountKey(email, FIELD_LAST_BACKUP_SIZE), 0L),
            backupStatus = status,
            lastBackupError = prefs.getString(accountKey(email, FIELD_LAST_ERROR), "").orEmpty(),
            retentionCount = prefs.getInt(
                accountKey(email, FIELD_RETENTION_COUNT),
                CloudBackupState.DEFAULT_RETENTION_COUNT,
            ).coerceAtLeast(1),
        )
    }

    fun saveConnectedAccount(email: String, displayName: String) {
        val cleanEmail = email.trim()
        val cleanName = displayName.trim().ifBlank { cleanEmail.substringBefore('@') }
        prefs.edit()
            .putString(KEY_EMAIL, cleanEmail)
            .putString(KEY_DISPLAY_NAME, cleanName)
            .apply()
        _state.value = readState()
    }

    fun clearAccount() {
        val currentEmail = prefs.getString(KEY_EMAIL, "").orEmpty()
        prefs.edit().apply {
            remove(KEY_EMAIL)
            remove(KEY_DISPLAY_NAME)
            if (currentEmail.isNotBlank()) {
                putBoolean(accountKey(currentEmail, FIELD_AUTO_BACKUP), false)
                remove(accountKey(currentEmail, FIELD_LAST_BACKUP_MS))
                remove(accountKey(currentEmail, FIELD_LAST_BACKUP_NAME))
                remove(accountKey(currentEmail, FIELD_LAST_BACKUP_SIZE))
                remove(accountKey(currentEmail, FIELD_STATUS))
                remove(accountKey(currentEmail, FIELD_LAST_ERROR))
                remove(accountKey(currentEmail, FIELD_RETENTION_COUNT))
            }
        }.apply()
        _state.value = readState()
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        if (email.isBlank()) return
        prefs.edit().putBoolean(accountKey(email, FIELD_AUTO_BACKUP), enabled).apply()
        _state.value = readState()
    }

    fun setRetentionCount(count: Int) {
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        if (email.isBlank()) return
        prefs.edit().putInt(accountKey(email, FIELD_RETENTION_COUNT), count.coerceAtLeast(1)).apply()
        _state.value = readState()
    }

    fun setBackupStatus(status: BackupRunStatus, errorMessage: String = "") {
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        if (email.isBlank()) return
        prefs.edit()
            .putString(accountKey(email, FIELD_STATUS), status.name)
            .putString(accountKey(email, FIELD_LAST_ERROR), errorMessage.take(200))
            .apply()
        _state.value = readState()
    }

    fun recordBackupSuccess(
        fileName: String,
        sizeBytes: Long,
        timestampMillis: Long = System.currentTimeMillis(),
    ) {
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        if (email.isBlank()) return
        prefs.edit()
            .putLong(accountKey(email, FIELD_LAST_BACKUP_MS), timestampMillis)
            .putString(accountKey(email, FIELD_LAST_BACKUP_NAME), fileName)
            .putLong(accountKey(email, FIELD_LAST_BACKUP_SIZE), sizeBytes)
            .putString(accountKey(email, FIELD_STATUS), BackupRunStatus.SUCCEEDED.name)
            .remove(accountKey(email, FIELD_LAST_ERROR))
            .apply()
        _state.value = readState()
    }

    private fun accountKey(email: String, field: String): String {
        val normalized = email.trim().lowercase(Locale.ROOT)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
        return "acct_${digest}_$field"
    }

    companion object {
        private const val PREFS_NAME = "elvora_cloud_backup_prefs"
        private const val KEY_EMAIL = "signed_in_email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val FIELD_AUTO_BACKUP = "auto_backup_enabled"
        private const val FIELD_LAST_BACKUP_MS = "last_backup_ms"
        private const val FIELD_LAST_BACKUP_NAME = "last_backup_name"
        private const val FIELD_LAST_BACKUP_SIZE = "last_backup_size"
        private const val FIELD_STATUS = "backup_status"
        private const val FIELD_LAST_ERROR = "last_backup_error"
        private const val FIELD_RETENTION_COUNT = "retention_count"
    }
}
