package com.elvora.farmmanager

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.repository.FarmRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ElvoraApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: ElvoraDatabase by lazy { ElvoraDatabase.getInstance(this) }
    val repository: FarmRepository by lazy { FarmRepository(database) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        applicationScope.launch {
            repository.ensureMasterData()
            val settings = repository.getSettings()
            if (settings.lowStockNotificationsEnabled || settings.harvestReminderEnabled) {
                runCatching {
                    com.elvora.farmmanager.worker.FarmReminderWorker.schedule(this@ElvoraApplication)
                }
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val farmAlerts = NotificationChannel(
                CHANNEL_FARM_ALERTS,
                "Farm Alerts & Reminders",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Daily harvest reminders and low-stock notifications for Elvora Farm Manager."
            }
            manager.createNotificationChannel(farmAlerts)
        }
    }

    companion object {
        const val CHANNEL_FARM_ALERTS = "elvora_farm_alerts"
    }
}
