package com.elvora.farmmanager.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.elvora.farmmanager.data.local.dao.CustomerDao
import com.elvora.farmmanager.data.local.dao.ExpenseDao
import com.elvora.farmmanager.data.local.dao.HarvestDao
import com.elvora.farmmanager.data.local.dao.InventoryDao
import com.elvora.farmmanager.data.local.dao.ProductDao
import com.elvora.farmmanager.data.local.dao.ProductReturnDao
import com.elvora.farmmanager.data.local.dao.ProductionBatchDao
import com.elvora.farmmanager.data.local.dao.SaleDao
import com.elvora.farmmanager.data.local.dao.SettingsDao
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        FarmSettingsEntity::class,
        ProductEntity::class,
        CustomerEntity::class,
        ProductionBatchEntity::class,
        BatchFlushEntity::class,
        HarvestRecordEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PaymentEntity::class,
        ExpenseEntity::class,
        InventoryItemEntity::class,
        InventoryTransactionEntity::class,
        ProductReturnEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ElvoraDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun productionBatchDao(): ProductionBatchDao
    abstract fun harvestDao(): HarvestDao
    abstract fun saleDao(): SaleDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun productReturnDao(): ProductReturnDao

    companion object {
        const val DB_NAME = "elvora_farm_manager.db"

        @Volatile
        private var instance: ElvoraDatabase? = null

        fun getInstance(context: Context): ElvoraDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { instance = it }
            }
        }

        private fun buildDatabase(context: Context): ElvoraDatabase {
            return Room.databaseBuilder(
                context,
                ElvoraDatabase::class.java,
                DB_NAME,
            )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedMasterData(getInstance(context))
                        }
                    }
                })
                .build()
        }

        /**
         * Seeds ONLY structural master data (settings, default White Oyster Mushroom product,
         * and master inventory slots with 0 quantity). Never seeds fabricated financial transactions.
         */
        suspend fun seedMasterData(db: ElvoraDatabase) {
            if (db.settingsDao().getSettings() == null) {
                db.settingsDao().upsert(FarmSettingsEntity())
            }
            val insertedId = db.productDao().insertIgnore(
                ProductEntity(
                    name = "White Oyster Mushroom",
                    variety = "Pleurotus florida",
                    defaultUnit = "PACK",
                    packWeightGrams = 100L,
                    pricePerKgPaise = 30000L, // ₹300/kg
                    pricePerPackPaise = 4000L, // ₹40 / 100g pack
                    pricePerGramPaise = 35L,   // ₹0.35/g
                ),
            )
            val defaultProductId = if (insertedId > 0L) {
                insertedId
            } else {
                db.productDao().getByName("White Oyster Mushroom")?.id ?: return
            }

            val masterItems = listOf(
                InventoryItemEntity(
                    sku = "FIN-WOM",
                    name = "White Oyster Mushroom Stock",
                    category = "FINISHED_MUSHROOM",
                    productId = defaultProductId,
                    unit = "GRAM",
                    quantityScaled = 0L, // stored in exact grams for FINISHED_MUSHROOM
                    lowStockThresholdScaled = 2000L, // 2 kg
                    unitCostPaise = 12000L,
                    notes = "Auto-updated by harvests, sales, and returns.",
                ),
                InventoryItemEntity(
                    sku = "RAW-SPN-01",
                    name = "Oyster Mushroom Spawn",
                    category = "SPAWN",
                    unit = "KG",
                    quantityScaled = 0L,
                    lowStockThresholdScaled = 10_000L, // 10 kg
                    unitCostPaise = 14000L,
                    notes = "Grain spawn used during bag inoculation.",
                ),
                InventoryItemEntity(
                    sku = "RAW-SUB-01",
                    name = "Wheat/Paddy Straw Substrate",
                    category = "SUBSTRATE",
                    unit = "KG",
                    quantityScaled = 0L,
                    lowStockThresholdScaled = 50_000L, // 50 kg
                    unitCostPaise = 1200L,
                    notes = "Dry straw substrate for grow bags.",
                ),
                InventoryItemEntity(
                    sku = "PKG-100G",
                    name = "100g Retail Packs (Tray/Pouch)",
                    category = "PACKAGING",
                    unit = "PIECE",
                    quantityScaled = 0L,
                    lowStockThresholdScaled = 100_000L, // 100 pcs
                    unitCostPaise = 350L,
                    notes = "Default 100g retail packaging.",
                ),
                InventoryItemEntity(
                    sku = "BAG-PP-01",
                    name = "Empty PP Grow Bags",
                    category = "EMPTY_BAGS",
                    unit = "BAG",
                    quantityScaled = 0L,
                    lowStockThresholdScaled = 100_000L, // 100 bags
                    unitCostPaise = 600L,
                    notes = "Autoclavable polypropylene cultivation bags.",
                ),
            )
            masterItems.forEach { item ->
                db.inventoryDao().insertItemIgnore(item)
            }
        }
    }
}
