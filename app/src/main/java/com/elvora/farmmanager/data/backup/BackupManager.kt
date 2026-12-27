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
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
    const val SUPPORTED_FORMAT_VERSION = 1
    private val KNOWN_ARRAY_KEYS = listOf(
        "products",
        "customers",
        "productionBatches",
        "batchFlushes",
        "harvests",
        "sales",
        "saleItems",
        "payments",
        "expenses",
        "inventoryItems",
        "inventoryTransactions",
        "productReturns",
    )
    private val SENSITIVE_CREDENTIAL_KEYS = setOf(
        "aiApiKey",
        "apiKey",
        "accessToken",
        "refreshToken",
        "idToken",
        "oauthToken",
        "clientSecret",
        "password",
        "secret",
    )
    private val gson = GsonBuilder().setPrettyPrinting().create()

    internal fun stripSensitiveFields(element: JsonElement) {
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
                val keysToRemove = obj.keySet().filter { key ->
                    SENSITIVE_CREDENTIAL_KEYS.any { it.equals(key, ignoreCase = true) }
                }
                keysToRemove.forEach { obj.remove(it) }
                obj.keySet().forEach { key -> obj.get(key)?.let(::stripSensitiveFields) }
            }
            element.isJsonArray -> {
                element.asJsonArray.forEach(::stripSensitiveFields)
            }
        }
    }

    suspend fun exportJson(db: ElvoraDatabase): String {
        val payload = FarmBackupPayload(
            // Strip device-local API secrets so portable/cloud backups never leak plaintext keys.
            settings = db.settingsDao().getSettings()?.copy(aiApiKey = ""),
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
        val tree = gson.toJsonTree(payload)
        stripSensitiveFields(tree)
        return gson.toJson(tree)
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

    internal fun validateBackupJson(json: String) {
        if (json.isBlank()) {
            throw IllegalArgumentException("Backup file is empty.")
        }
        val element = try {
            JsonParser.parseString(json)
        } catch (e: Exception) {
            throw IllegalArgumentException("Backup file is not valid JSON.", e)
        }
        if (!element.isJsonObject) {
            throw IllegalArgumentException("Backup file must be a JSON object.")
        }
        val obj = element.asJsonObject
        val versionEl = obj.get("formatVersion")
            ?: throw IllegalArgumentException("Invalid backup file: missing formatVersion.")
        val version = runCatching {
            if (versionEl.isJsonPrimitive && versionEl.asJsonPrimitive.isNumber) versionEl.asInt else null
        }.getOrNull()
            ?: throw IllegalArgumentException("Invalid backup file: formatVersion must be a number.")
        if (version != SUPPORTED_FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported backup format version: $version.")
        }
        val settingsEl = obj.get("settings")
        if (settingsEl != null && !settingsEl.isJsonNull && !settingsEl.isJsonObject) {
            throw IllegalArgumentException("Invalid backup file: settings must be a JSON object.")
        }
        var foundKnownTable = settingsEl != null && settingsEl.isJsonObject
        for (key in KNOWN_ARRAY_KEYS) {
            val tableEl = obj.get(key) ?: continue
            if (tableEl.isJsonNull) continue
            if (!tableEl.isJsonArray) {
                throw IllegalArgumentException("Invalid backup file: '$key' must be a JSON array.")
            }
            foundKnownTable = true
        }
        if (!foundKnownTable) {
            throw IllegalArgumentException("Invalid backup file: no recognizable farm data tables found.")
        }
    }

    suspend fun importJson(db: ElvoraDatabase, json: String): Int {
        validateBackupJson(json)
        val sanitizedTree = JsonParser.parseString(json)
        // Never allow untrusted or legacy backup JSON files to inject/overwrite credentials.
        stripSensitiveFields(sanitizedTree)
        val payload = gson.fromJson(sanitizedTree, FarmBackupPayload::class.java)
            ?: throw IllegalArgumentException("Invalid backup file.")
        val products = payload.products.orEmpty()
        val customers = payload.customers.orEmpty()
        val productionBatches = payload.productionBatches.orEmpty()
        val batchFlushes = payload.batchFlushes.orEmpty()
        val harvests = payload.harvests.orEmpty()
        val sales = payload.sales.orEmpty()
        val saleItems = payload.saleItems.orEmpty()
        val payments = payload.payments.orEmpty()
        val expenses = payload.expenses.orEmpty()
        val inventoryItems = payload.inventoryItems.orEmpty()
        val inventoryTransactions = payload.inventoryTransactions.orEmpty()
        val productReturns = payload.productReturns.orEmpty()

        var count = 0
        db.withTransaction {
            val existingAiApiKey = db.settingsDao().getSettings()?.aiApiKey.orEmpty()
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

            payload.settings?.let { restored ->
                val merged = restored.copy(aiApiKey = existingAiApiKey)
                db.settingsDao().upsert(merged)
            }
            products.forEach { db.productDao().insert(it); count++ }
            customers.forEach { db.customerDao().insert(it); count++ }
            productionBatches.forEach { db.productionBatchDao().insert(it); count++ }
            if (batchFlushes.isNotEmpty()) {
                db.productionBatchDao().insertFlushes(batchFlushes)
                count += batchFlushes.size
            }
            harvests.forEach { db.harvestDao().insert(it); count++ }
            sales.forEach { db.saleDao().insertSale(it); count++ }
            if (saleItems.isNotEmpty()) {
                db.saleDao().insertItems(saleItems)
                count += saleItems.size
            }
            payments.forEach { db.saleDao().insertPayment(it); count++ }
            expenses.forEach { db.expenseDao().insert(it); count++ }
            inventoryItems.forEach { db.inventoryDao().insertItem(it); count++ }
            inventoryTransactions.forEach { db.inventoryDao().insertTransaction(it); count++ }
            productReturns.forEach { db.productReturnDao().insert(it); count++ }
        }
        return count
    }
}
