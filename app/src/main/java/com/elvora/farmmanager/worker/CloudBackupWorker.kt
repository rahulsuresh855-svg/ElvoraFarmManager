package com.elvora.farmmanager.worker

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.elvora.farmmanager.ElvoraApplication
import com.elvora.farmmanager.MainActivity
import com.elvora.farmmanager.R
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.cloud.BackupRunStatus
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.CloudBackupState
import com.elvora.farmmanager.data.cloud.DriveAuthOutcome
import com.elvora.farmmanager.data.cloud.DriveBackupFile
import com.elvora.farmmanager.data.cloud.DriveUnauthorizedException
import com.elvora.farmmanager.data.cloud.GoogleAuthManager
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import com.elvora.farmmanager.data.cloud.PlayServicesUnavailableException
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager task that automatically backs up ElvoraDatabase to the connected
 * Google account's hidden Drive appDataFolder once per day when online.
 */
class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = (applicationContext as? ElvoraApplication)?.cloudBackupPreferences
            ?: CloudBackupPreferences(applicationContext)
        val cloudState = prefs.state.value
        if (!cloudState.isSignedIn || !cloudState.autoBackupEnabled) {
            return Result.success()
        }

        prefs.setBackupStatus(BackupRunStatus.RUNNING)

        val authManager = GoogleAuthManager(applicationContext)
        val authOutcome = authManager.authorizeDriveAppData(cloudState.signedInEmail).getOrElse { err ->
            return if (isNonRetryableAuthError(err)) {
                val msg = GoogleAuthManager.formatAuthError(err)
                prefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, msg)
                notifyBackupNeedsAttention("Open More → Google Account & Backup to reconnect Google Drive.")
                Result.failure()
            } else {
                prefs.setBackupStatus(BackupRunStatus.FAILED, GoogleAuthManager.formatAuthError(err))
                Result.retry()
            }
        }
        val accessToken = when (authOutcome) {
            is DriveAuthOutcome.Ready -> authOutcome.session.accessToken
            is DriveAuthOutcome.NeedsConsent -> {
                val msg = "Google Drive consent required."
                prefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, msg)
                notifyBackupNeedsAttention("Auto-backup paused — tap More → Google Account & Backup to reauthorize Drive.")
                return Result.success()
            }
        }

        val db = ElvoraDatabase.getInstance(applicationContext)
        val json = BackupManager.exportJson(db)
        val fileName = "${AUTO_BACKUP_PREFIX}${DateUtils.timestampForFile()}.json"

        var activeToken = accessToken
        val uploadResult = GoogleDriveBackupClient.uploadBackup(activeToken, fileName, json)
        val finalResult = if (uploadResult.exceptionOrNull() is DriveUnauthorizedException) {
            authManager.invalidateToken(activeToken)
            val reauth = authManager.authorizeDriveAppData(cloudState.signedInEmail).getOrElse { err ->
                return if (isNonRetryableAuthError(err)) {
                    val msg = GoogleAuthManager.formatAuthError(err)
                    prefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, msg)
                    notifyBackupNeedsAttention("Open More → Google Account & Backup to reconnect Google Drive.")
                    Result.failure()
                } else {
                    prefs.setBackupStatus(BackupRunStatus.FAILED, GoogleAuthManager.formatAuthError(err))
                    Result.retry()
                }
            }
            when (reauth) {
                is DriveAuthOutcome.Ready -> {
                    activeToken = reauth.session.accessToken
                    GoogleDriveBackupClient.uploadBackup(activeToken, fileName, json)
                }
                is DriveAuthOutcome.NeedsConsent -> {
                    prefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, "Google Drive consent required.")
                    notifyBackupNeedsAttention("Auto-backup paused — tap More → Google Account & Backup to reauthorize Drive.")
                    return Result.success()
                }
            }
        } else {
            uploadResult
        }

        return finalResult.fold(
            onSuccess = { uploaded ->
                prefs.recordBackupSuccess(uploaded.name, uploaded.sizeBytes)
                // Best-effort pruning of older automatic snapshots (manual & latest valid backup are never removed).
                runCatching {
                    val existing = GoogleDriveBackupClient.listBackups(activeToken).getOrNull().orEmpty()
                    selectAutoBackupsToPrune(existing, cloudState.retentionCount).forEach { stale ->
                        GoogleDriveBackupClient.deleteBackup(activeToken, stale.id)
                    }
                }
                Result.success()
            },
            onFailure = { err ->
                if (err is DriveUnauthorizedException) {
                    prefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, err.message.orEmpty())
                    notifyBackupNeedsAttention("Auto-backup paused — tap More → Google Account & Backup to reconnect Drive.")
                    Result.success()
                } else {
                    val msg = err.message ?: "Drive upload failed"
                    prefs.setBackupStatus(BackupRunStatus.FAILED, msg)
                    notifyBackupNeedsAttention("Background Google Drive backup failed. Will retry when online.")
                    Result.retry()
                }
            },
        )
    }

    private fun notifyBackupNeedsAttention(message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openAppIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIF_BACKUP_PAUSED,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, ElvoraApplication.CHANNEL_FARM_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Google Drive Backup Alert")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(NOTIF_BACKUP_PAUSED, notification)
    }

    companion object {
        private const val WORK_NAME = "elvora_google_drive_auto_backup"
        private const val NOTIF_BACKUP_PAUSED = 1003
        internal const val AUTO_BACKUP_PREFIX = "elvora_backup_auto_"
        internal const val MAX_AUTO_BACKUPS = CloudBackupState.DEFAULT_RETENTION_COUNT

        internal fun selectAutoBackupsToPrune(
            files: List<DriveBackupFile>,
            keepCount: Int = MAX_AUTO_BACKUPS,
        ): List<DriveBackupFile> {
            val safeKeep = keepCount.coerceAtLeast(1)
            val autoOnly = files
                .filter { it.name.startsWith(AUTO_BACKUP_PREFIX) }
                .sortedWith(compareByDescending<DriveBackupFile> { it.modifiedTime }.thenByDescending { it.name })
            val latestOverallId = files
                .sortedWith(compareByDescending<DriveBackupFile> { it.modifiedTime }.thenByDescending { it.name })
                .firstOrNull()
                ?.id
            return if (autoOnly.size > safeKeep) {
                autoOnly.drop(safeKeep).filterNot { it.id == latestOverallId }
            } else {
                emptyList()
            }
        }

        internal fun isNonRetryableAuthError(error: Throwable): Boolean {
            if (error is PlayServicesUnavailableException) {
                return error.statusCode != ConnectionResult.SERVICE_UPDATING
            }
            if (error !is ApiException) return false
            return when (error.statusCode) {
                CommonStatusCodes.DEVELOPER_ERROR,
                CommonStatusCodes.SIGN_IN_REQUIRED,
                CommonStatusCodes.API_NOT_CONNECTED,
                CommonStatusCodes.INVALID_ACCOUNT,
                -> true
                else -> false
            }
        }

        fun schedule(context: Context, replaceExisting: Boolean = true) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CloudBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            val policy = if (replaceExisting) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                policy,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
