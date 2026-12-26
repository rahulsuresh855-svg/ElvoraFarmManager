package com.elvora.farmmanager.worker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.elvora.farmmanager.ElvoraApplication
import com.elvora.farmmanager.R
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.local.ElvoraDatabase
import java.util.concurrent.TimeUnit

class FarmReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = ElvoraDatabase.getInstance(applicationContext)
        val settings = db.settingsDao().getSettings() ?: return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val notifManager = NotificationManagerCompat.from(applicationContext)

        if (settings.lowStockNotificationsEnabled) {
            val lowItems = db.inventoryDao().getAllItems().filter {
                it.lowStockThresholdScaled > 0L && it.quantityScaled <= it.lowStockThresholdScaled
            }
            if (lowItems.isNotEmpty()) {
                val summary = lowItems.take(3).joinToString(", ") { it.name }
                val notification = NotificationCompat.Builder(applicationContext, ElvoraApplication.CHANNEL_FARM_ALERTS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Low Stock Alert (${lowItems.size} items)")
                    .setContentText("Reorder soon: $summary")
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .build()
                notifManager.notify(NOTIF_LOW_STOCK, notification)
            }
        }

        if (settings.harvestReminderEnabled) {
            val today = DateUtils.todayEpochDay()
            val todayHarvests = db.harvestDao().getInRange(today, today)
            val activeFruiting = db.productionBatchDao().getAll().count { it.status == "FRUITING" }
            if (activeFruiting > 0 && todayHarvests.isEmpty()) {
                val notification = NotificationCompat.Builder(applicationContext, ElvoraApplication.CHANNEL_FARM_ALERTS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Daily Harvest Check")
                    .setContentText("$activeFruiting fruiting batch(es) active — remember to log today's harvest.")
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .build()
                notifManager.notify(NOTIF_HARVEST, notification)
            }
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "elvora_farm_periodic_reminders"
        private const val NOTIF_LOW_STOCK = 1001
        private const val NOTIF_HARVEST = 1002

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<FarmReminderWorker>(12, TimeUnit.HOURS)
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
