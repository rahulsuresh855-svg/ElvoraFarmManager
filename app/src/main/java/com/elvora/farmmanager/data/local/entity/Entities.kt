package com.elvora.farmmanager.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "settings")
data class FarmSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val farmName: String = "Elvora Oyster Mushroom Farm",
    val ownerName: String = "",
    val phone: String = "",
    val address: String = "",
    val gstNumber: String = "",
    val currencySymbol: String = "₹",
    val defaultProductName: String = "White Oyster Mushroom",
    val defaultPackWeightGrams: Long = 100L,
    val defaultPricePerKgPaise: Long = 30000L,
    val defaultPricePerPackPaise: Long = 4000L,
    val allowNegativeInventory: Boolean = false,
    val lowStockNotificationsEnabled: Boolean = true,
    val harvestReminderEnabled: Boolean = true,
    val harvestReminderHour: Int = 7,
    val aiApiKey: String = "",
    val aiEndpoint: String = "",
    val aiModel: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "products",
    indices = [Index(value = ["name"], unique = true)],
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val variety: String = "White Oyster",
    val defaultUnit: String = "PACK",
    val packWeightGrams: Long = 100L,
    val pricePerKgPaise: Long = 30000L,
    val pricePerPackPaise: Long = 4000L,
    val pricePerGramPaise: Long = 35L,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["name"]),
        Index(value = ["shopName"]),
        Index(value = ["phone"]),
    ],
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val shopName: String = "",
    val phone: String = "",
    val address: String = "",
    val customerType: String = "RETAIL",
    val creditLimitPaise: Long = 0L,
    val notes: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "production_batches",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["batchCode"], unique = true),
        Index(value = ["productId"]),
        Index(value = ["status"]),
        Index(value = ["inoculationDate"]),
    ],
)
data class ProductionBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val batchCode: String,
    val productId: Long,
    val variety: String,
    val totalBags: Int,
    val activeBags: Int,
    val contaminatedBags: Int = 0,
    val disposedBags: Int = 0,
    val spawnSource: String = "",
    val substrateType: String = "Wheat/Paddy Straw",
    val spawnCostPaise: Long = 0L,
    val substrateCostPaise: Long = 0L,
    val otherCostPaise: Long = 0L,
    val inoculationDate: Long,
    val expectedHarvestDate: Long,
    val status: String = "INCUBATING",
    val qrPayload: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "batch_flushes",
    foreignKeys = [
        ForeignKey(
            entity = ProductionBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["batchId", "flushNumber"], unique = true),
        Index(value = ["batchId"]),
    ],
)
data class BatchFlushEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val batchId: Long,
    val flushNumber: Int,
    val startDate: Long,
    val endDate: Long? = null,
    val yieldGrams: Long = 0L,
    val bagsHarvested: Int = 0,
    val contaminatedBags: Int = 0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "harvest_records",
    foreignKeys = [
        ForeignKey(
            entity = ProductionBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["harvestDate"]),
        Index(value = ["batchId"]),
        Index(value = ["productId"]),
    ],
)
data class HarvestRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val harvestDate: Long,
    val session: String = "MORNING",
    val batchId: Long? = null,
    val productId: Long,
    val variety: String,
    val gradeAGrams: Long = 0L,
    val gradeBGrams: Long = 0L,
    val gradeCGrams: Long = 0L,
    val totalWeightGrams: Long,
    val bagsHarvested: Int = 0,
    val contaminatedGrams: Long = 0L,
    val spoiledGrams: Long = 0L,
    val flushNumber: Int = 1,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "sales",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["invoiceNumber"], unique = true),
        Index(value = ["customerId"]),
        Index(value = ["saleDate"]),
        Index(value = ["status"]),
    ],
)
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val invoiceNumber: String,
    val customerId: Long,
    val saleDate: Long,
    val deliveryDate: Long,
    val subtotalPaise: Long,
    val discountPaise: Long = 0L,
    val totalPaise: Long,
    val paidPaise: Long = 0L,
    val outstandingPaise: Long,
    val paymentMethod: String = "CASH",
    val status: String = "PAID",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["saleId"]),
        Index(value = ["productId"]),
    ],
)
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val saleId: Long,
    val productId: Long,
    val productNameSnapshot: String,
    val unit: String,
    val quantity: Double,
    val packWeightGramsSnapshot: Long,
    val totalWeightGrams: Long,
    val unitPricePaiseSnapshot: Long,
    val lineSubtotalPaise: Long,
    val lineDiscountPaise: Long = 0L,
    val lineTotalPaise: Long,
    val returnedWeightGrams: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "payments",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["saleId"]),
        Index(value = ["customerId"]),
        Index(value = ["paymentDate"]),
    ],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val saleId: Long? = null,
    val customerId: Long,
    val paymentDate: Long,
    val amountPaise: Long,
    val paymentMethod: String = "CASH",
    val reference: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = ProductionBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["expenseDate"]),
        Index(value = ["category"]),
        Index(value = ["batchId"]),
    ],
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val expenseDate: Long,
    val category: String,
    val amountPaise: Long,
    val paymentMethod: String = "CASH",
    val vendorName: String = "",
    val batchId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "inventory_items",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["sku"], unique = true),
        Index(value = ["category"]),
        Index(value = ["productId"]),
    ],
)
data class InventoryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sku: String,
    val name: String,
    val category: String,
    val productId: Long? = null,
    val unit: String,
    val quantityScaled: Long = 0L,
    val lowStockThresholdScaled: Long = 0L,
    val unitCostPaise: Long = 0L,
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "inventory_transactions",
    foreignKeys = [
        ForeignKey(
            entity = InventoryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["itemId"]),
        Index(value = ["transactionDate"]),
        Index(value = ["type"]),
    ],
)
data class InventoryTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val itemId: Long,
    val transactionDate: Long,
    val type: String,
    val quantityDeltaScaled: Long,
    val balanceAfterScaled: Long,
    val unitCostPaise: Long = 0L,
    val referenceType: String = "MANUAL",
    val referenceId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "product_returns",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = SaleItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ProductionBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = InventoryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["inventoryItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["returnDate"]),
        Index(value = ["type"]),
        Index(value = ["saleId"]),
        Index(value = ["saleItemId"]),
        Index(value = ["customerId"]),
        Index(value = ["batchId"]),
        Index(value = ["inventoryItemId"]),
    ],
)
data class ProductReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val returnDate: Long,
    val type: String,
    val saleId: Long? = null,
    val saleItemId: Long? = null,
    val customerId: Long? = null,
    val batchId: Long? = null,
    val inventoryItemId: Long? = null,
    val quantityWeightGrams: Long = 0L,
    val unitCountScaled: Long = 0L,
    val refundAmountPaise: Long = 0L,
    val restockToInventory: Boolean = false,
    val reason: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)
