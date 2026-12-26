package com.elvora.farmmanager.data.backup

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.local.entity.BatchFlushEntity
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.FarmSettingsEntity
import com.elvora.farmmanager.data.local.entity.HarvestRecordEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemEntity
import com.elvora.farmmanager.data.local.entity.InventoryTransactionEntity
import com.elvora.farmmanager.data.local.entity.PaymentEntity
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.data.local.entity.ProductReturnEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.data.local.entity.SaleEntity
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.google.gson.GsonBuilder
import java.io.File

data class FarmBackupPayload(
    val formatVersion: Int = 1,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: FarmSettingsEntity? = null,
    val products: List<ProductEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val productionBatches: List<ProductionBatchEntity> = emptyList(),
    val batchFlushes: List<BatchFlushEntity> = emptyList(),
    val harvests: List<HarvestRecordEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val inventoryItems: List<InventoryItemEntity> = emptyList(),
    val inventoryTransactions: List<InventoryTransactionEntity> = emptyList(),
    val productReturns: List<ProductReturnEntity> = emptyList(),
)

object BackupManager {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    suspend fun exportJson(db: ElvoraDatabase): String {
        val payload = FarmBackupPayload(
            settings = db.settingsDao().getSettings(),
            products = db.productDao().getAll(),
            customers = db.customerDao().getAll(),
            productionBatches = db.productionBatchDao().getAll(),
            batchFlushes = db.productionBatchDao().getAllFlushes(),
            harvests = db.harvestDao().getAll(),
            sales = db.saleDao().getAll(),
            saleItems = db.saleDao().getAllItems(),
            payments = db.saleDao().getAllPayments(),
            expenses = db.expenseDao().getAll(),
            inventoryItems = db.inventoryDao().getAllItems(),
            inventoryTransactions = db.inventoryDao().getAllTransactions(),
            productReturns = db.productReturnDao().getAll(),
        )
        return gson.toJson(payload)
    }

    suspend fun exportAndShare(context: Context, db: ElvoraDatabase): File {
        val json = exportJson(db)
        val dir = File(context.cacheDir, "backups").apply { mkdirs() }
        val file = File(dir, "elvora_backup_${DateUtils.timestampForFile()}.json")
        file.writeText(json, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Elvora Farm Manager Backup")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Farm Backup (.json)"))
        return file
    }

    suspend fun importJson(db: ElvoraDatabase, json: String): Int {
        val payload = gson.fromJson(json, FarmBackupPayload::class.java)
            ?: throw IllegalArgumentException("Invalid backup file.")
        var count = 0
        db.withTransaction {
            db.productReturnDao().deleteAll()
            db.inventoryDao().deleteAllTransactions()
            db.saleDao().deleteAllPayments()
            db.saleDao().deleteAllItems()
            db.saleDao().deleteAllSales()
            db.harvestDao().deleteAll()
            db.productionBatchDao().deleteAllFlushes()
            db.expenseDao().deleteAll()
            db.productionBatchDao().deleteAll()
            db.inventoryDao().deleteAllItems()
            db.customerDao().deleteAll()
            db.productDao().deleteAll()

            payload.settings?.let { db.settingsDao().upsert(it) }
            payload.products.forEach {
                db.productDao().insert(it)
                count++
            }
            payload.customers.forEach { db.customerDao().insert(it); count++ }
            payload.productionBatches.forEach { db.productionBatchDao().insert(it); count++ }
            if (payload.batchFlushes.isNotEmpty()) {
                db.productionBatchDao().insertFlushes(payload.batchFlushes)
                count += payload.batchFlushes.size
            }
            payload.harvests.forEach { db.harvestDao().insert(it); count++ }
            payload.sales.forEach { db.saleDao().insertSale(it); count++ }
            if (payload.saleItems.isNotEmpty()) {
                db.saleDao().insertItems(payload.saleItems)
                count += payload.saleItems.size
            }
            payload.payments.forEach { db.saleDao().insertPayment(it); count++ }
            payload.expenses.forEach { db.expenseDao().insert(it); count++ }
            payload.inventoryItems.forEach { db.inventoryDao().insertItem(it); count++ }
            payload.inventoryTransactions.forEach { db.inventoryDao().insertTransaction(it); count++ }
            payload.productReturns.forEach { db.productReturnDao().insert(it); count++ }
        }
        return count
    }
}
