package com.elvora.farmmanager.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.DriveAuthOutcome
import com.elvora.farmmanager.data.cloud.GoogleAuthManager
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import com.elvora.farmmanager.data.local.ElvoraDatabase
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager task that automatically backs up ElvoraDatabase to the user's
 * hidden Google Drive appDataFolder once per day when signed in and connected.
 */
class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = CloudBackupPreferences(applicationContext)
        val cloudState = prefs.state.value
        if (!cloudState.isSignedIn || !cloudState.autoBackupEnabled) {
            return Result.success()
        }

        val authManager = GoogleAuthManager(applicationContext)
        val authOutcome = authManager.authorizeDriveAppData().getOrElse {
            return Result.retry()
        }
        val accessToken = when (authOutcome) {
            is DriveAuthOutcome.Token -> authOutcome.accessToken
            // Needs interactive user consent; skip silently until next manual backup
            is DriveAuthOutcome.NeedsConsent -> return Result.success()
        }

        val db = ElvoraDatabase.getInstance(applicationContext)
        val json = BackupManager.exportJson(db)
        val fileName = "elvora_backup_auto_${DateUtils.timestampForFile()}.json"

        return GoogleDriveBackupClient.uploadBackup(accessToken, fileName, json)
            .fold(
                onSuccess = { uploaded ->
                    prefs.recordBackupSuccess(uploaded.name, uploaded.sizeBytes)
                    Result.success()
                },
                onFailure = {
                    Result.retry()
                },
            )
    }

    companion object {
        private const val WORK_NAME = "elvora_google_drive_auto_backup"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CloudBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
