package com.elvora.farmmanager.data.local.entity

import androidx.room.Embedded
import androidx.room.Relation

data class SaleWithDetails(
    @Embedded val sale: SaleEntity,
    @Relation(parentColumn = "customerId", entityColumn = "id")
    val customer: CustomerEntity,
    @Relation(parentColumn = "id", entityColumn = "saleId")
    val items: List<SaleItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "saleId")
    val payments: List<PaymentEntity>,
)

data class BatchWithFlushes(
    @Embedded val batch: ProductionBatchEntity,
    @Relation(parentColumn = "id", entityColumn = "batchId")
    val flushes: List<BatchFlushEntity>,
    @Relation(parentColumn = "id", entityColumn = "batchId")
    val harvests: List<HarvestRecordEntity>,
)

data class InventoryItemWithTransactions(
    @Embedded val item: InventoryItemEntity,
    @Relation(parentColumn = "id", entityColumn = "itemId")
    val transactions: List<InventoryTransactionEntity>,
)

data class SaleItemDraft(
    val productId: Long,
    val productName: String,
    val unit: String,
    val quantity: Double,
    val packWeightGrams: Long,
    val unitPricePaise: Long,
    val lineDiscountPaise: Long = 0L,
)
