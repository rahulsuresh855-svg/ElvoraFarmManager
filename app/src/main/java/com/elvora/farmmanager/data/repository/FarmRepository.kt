package com.elvora.farmmanager.data.repository

import androidx.room.withTransaction
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.local.entity.BatchFlushEntity
import com.elvora.farmmanager.data.local.entity.BatchWithFlushes
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.FarmSettingsEntity
import com.elvora.farmmanager.data.local.entity.HarvestRecordEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemWithTransactions
import com.elvora.farmmanager.data.local.entity.InventoryTransactionEntity
import com.elvora.farmmanager.data.local.entity.PaymentEntity
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.data.local.entity.ProductReturnEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.data.local.entity.SaleEntity
import com.elvora.farmmanager.data.local.entity.SaleItemDraft
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.elvora.farmmanager.data.local.entity.SaleWithDetails
import com.elvora.farmmanager.domain.model.BatchStatus
import com.elvora.farmmanager.domain.model.InventoryCategory
import com.elvora.farmmanager.domain.model.InventoryTxType
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.model.SaleStatus
import com.elvora.farmmanager.domain.model.SaleUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class InsufficientStockException(message: String) : IllegalStateException(message)

class FarmRepository(
    val db: ElvoraDatabase,
) {
    private val settingsDao = db.settingsDao()
    private val productDao = db.productDao()
    private val customerDao = db.customerDao()
    private val batchDao = db.productionBatchDao()
    private val harvestDao = db.harvestDao()
    private val saleDao = db.saleDao()
    private val expenseDao = db.expenseDao()
    private val inventoryDao = db.inventoryDao()
    private val returnDao = db.productReturnDao()

    // region Observable Flows
    fun observeSettings(): Flow<FarmSettingsEntity> =
        settingsDao.observeSettings().map { it ?: FarmSettingsEntity() }

    fun observeProducts(): Flow<List<ProductEntity>> = productDao.observeAll()
    fun observeActiveProducts(): Flow<List<ProductEntity>> = productDao.observeActive()
    fun observeCustomers(): Flow<List<CustomerEntity>> = customerDao.observeActive()
    fun observeCustomer(id: Long): Flow<CustomerEntity?> = customerDao.observeById(id)

    fun observeBatches(): Flow<List<ProductionBatchEntity>> = batchDao.observeAll()
    fun observeBatchesWithFlushes(): Flow<List<BatchWithFlushes>> = batchDao.observeAllWithFlushes()
    fun observeBatchWithFlushes(id: Long): Flow<BatchWithFlushes?> = batchDao.observeWithFlushes(id)

    fun observeHarvests(): Flow<List<HarvestRecordEntity>> = harvestDao.observeAll()
    fun observeSalesWithDetails(): Flow<List<SaleWithDetails>> = saleDao.observeAllWithDetails()
    fun observeSaleWithDetails(id: Long): Flow<SaleWithDetails?> = saleDao.observeWithDetails(id)
    fun observeSalesByCustomer(customerId: Long): Flow<List<SaleWithDetails>> =
        saleDao.observeByCustomerWithDetails(customerId)
    fun observeSales(): Flow<List<SaleEntity>> = saleDao.observeAll()
    fun observeSaleItems(): Flow<List<SaleItemEntity>> = saleDao.observeAllItems()
    fun observePayments(): Flow<List<PaymentEntity>> = saleDao.observeAllPayments()
    fun observePaymentsByCustomer(customerId: Long): Flow<List<PaymentEntity>> =
        saleDao.observePaymentsByCustomer(customerId)

    fun observeExpenses(): Flow<List<ExpenseEntity>> = expenseDao.observeAll()
    fun observeInventoryItems(): Flow<List<InventoryItemEntity>> = inventoryDao.observeAllItems()
    fun observeInventoryWithTransactions(): Flow<List<InventoryItemWithTransactions>> =
        inventoryDao.observeAllWithTransactions()
    fun observeInventoryTransactions(): Flow<List<InventoryTransactionEntity>> =
        inventoryDao.observeAllTransactions()
    fun observeReturns(): Flow<List<ProductReturnEntity>> = returnDao.observeAll()
    // endregion

    // region Settings & Products
    suspend fun ensureMasterData() {
        ElvoraDatabase.seedMasterData(db)
    }

    suspend fun getSettings(): FarmSettingsEntity = settingsDao.getSettings() ?: FarmSettingsEntity()

    suspend fun updateSettings(settings: FarmSettingsEntity) {
        settingsDao.upsert(settings.copy(id = 1, updatedAt = DateUtils.nowMillis()))
    }

    suspend fun saveProduct(product: ProductEntity): Long = db.withTransaction {
        require(product.name.isNotBlank()) { "Product name is required." }
        require(product.packWeightGrams > 0L) { "Pack weight must be greater than zero." }
        require(product.pricePerKgPaise >= 0L && product.pricePerPackPaise >= 0L && product.pricePerGramPaise >= 0L) {
            "Product prices cannot be negative."
        }
        if (product.id == 0L) {
            val id = productDao.insert(product.copy(createdAt = DateUtils.nowMillis(), updatedAt = DateUtils.nowMillis()))
            // Create matching finished mushroom inventory slot
            val sku = "FIN-${id}-${product.name.take(3).uppercase()}"
            if (inventoryDao.getFinishedMushroomItemForProduct(id) == null) {
                inventoryDao.insertItem(
                    InventoryItemEntity(
                        sku = sku,
                        name = "${product.name} Stock",
                        category = InventoryCategory.FINISHED_MUSHROOM.name,
                        productId = id,
                        unit = "GRAM",
                        quantityScaled = 0L,
                        lowStockThresholdScaled = 2000L,
                        unitCostPaise = 12000L,
                    ),
                )
            }
            id
        } else {
            productDao.update(product.copy(updatedAt = DateUtils.nowMillis()))
            product.id
        }
    }
    // endregion

    // region Customers
    suspend fun saveCustomer(customer: CustomerEntity): Long {
        require(customer.name.isNotBlank()) { "Customer name is required." }
        require(customer.creditLimitPaise >= 0L) { "Credit limit cannot be negative." }
        val now = DateUtils.nowMillis()
        return if (customer.id == 0L) {
            customerDao.insert(customer.copy(createdAt = now, updatedAt = now))
        } else {
            customerDao.update(customer.copy(updatedAt = now))
            customer.id
        }
    }

    suspend fun archiveCustomer(customer: CustomerEntity) {
        customerDao.update(customer.copy(isActive = false, updatedAt = DateUtils.nowMillis()))
    }
    // endregion

    // region Production Batches & Flushes
    suspend fun generateNextBatchCode(): String {
        val year = java.time.LocalDate.now().year
        val existing = batchDao.getAll()
        val prefix = "ELV-$year-"
        val maxNum = existing
            .mapNotNull { it.batchCode.removePrefix(prefix).toIntOrNull() }
            .maxOrNull() ?: 0
        return "$prefix${(maxNum + 1).toString().padStart(3, '0')}"
    }

    suspend fun createBatch(
        productId: Long,
        variety: String,
        totalBags: Int,
        spawnSource: String,
        substrateType: String,
        spawnCostPaise: Long,
        substrateCostPaise: Long,
        otherCostPaise: Long,
        inoculationDate: Long,
        expectedHarvestDate: Long,
        notes: String,
        deductEmptyBagsFromInventory: Boolean = false,
    ): Long = db.withTransaction {
        require(totalBags > 0) { "Total bags must be greater than zero." }
        require(spawnCostPaise >= 0L && substrateCostPaise >= 0L && otherCostPaise >= 0L) {
            "Batch costs cannot be negative."
        }
        val code = generateNextBatchCode()
        val qrPayload = buildBatchQrPayload(code, variety, totalBags, inoculationDate)
        val batch = ProductionBatchEntity(
            batchCode = code,
            productId = productId,
            variety = variety,
            totalBags = totalBags,
            activeBags = totalBags,
            spawnSource = spawnSource,
            substrateType = substrateType,
            spawnCostPaise = spawnCostPaise,
            substrateCostPaise = substrateCostPaise,
            otherCostPaise = otherCostPaise,
            inoculationDate = inoculationDate,
            expectedHarvestDate = expectedHarvestDate,
            status = BatchStatus.INCUBATING.name,
            qrPayload = qrPayload,
            notes = notes,
        )
        val batchId = batchDao.insert(batch)

        if (deductEmptyBagsFromInventory) {
            val emptyBagsItem = inventoryDao.getAllItems()
                .firstOrNull { it.category == InventoryCategory.EMPTY_BAGS.name }
            if (emptyBagsItem != null && emptyBagsItem.quantityScaled >= totalBags * WeightUtils.SCALE) {
                applyInventoryDeltaInternal(
                    item = emptyBagsItem,
                    deltaScaled = -(totalBags * WeightUtils.SCALE),
                    type = InventoryTxType.CONSUMPTION_OUT,
                    date = inoculationDate,
                    referenceType = "BATCH",
                    referenceId = batchId,
                    notes = "Bags used for $code",
                    allowNegative = true,
                )
            }
        }
        batchId
    }

    fun buildBatchQrPayload(
        batchCode: String,
        variety: String,
        totalBags: Int,
        inoculationDate: Long,
    ): String = "ELVORA|BATCH:$batchCode|VAR:$variety|BAGS:$totalBags|INOC:${DateUtils.formatIso(inoculationDate)}"

    suspend fun updateBatchStatus(batchId: Long, status: BatchStatus) = db.withTransaction {
        val batch = batchDao.getById(batchId) ?: return@withTransaction
        batchDao.update(batch.copy(status = status.name, updatedAt = DateUtils.nowMillis()))
    }

    suspend fun recordBagContaminationOrDisposal(
        batchId: Long,
        contaminatedCount: Int,
        disposedCount: Int,
        notes: String,
    ) = db.withTransaction {
        require(contaminatedCount >= 0 && disposedCount >= 0) {
            "Bag counts cannot be negative."
        }
        val batch = batchDao.getById(batchId) ?: return@withTransaction
        val newContam = (batch.contaminatedBags + contaminatedCount).coerceAtMost(batch.totalBags)
        val newDisposed = (batch.disposedBags + disposedCount).coerceAtMost(batch.totalBags)
        val newActive = (batch.totalBags - newDisposed).coerceAtLeast(0)
        val newStatus = if (newActive == 0) BatchStatus.DISPOSED.name else batch.status
        val combinedNotes = listOf(batch.notes, notes.takeIf { it.isNotBlank() }?.let { "[${DateUtils.formatDate(DateUtils.todayEpochDay())}] $it" })
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString("\n")
        batchDao.update(
            batch.copy(
                contaminatedBags = newContam,
                disposedBags = newDisposed,
                activeBags = newActive,
                status = newStatus,
                notes = combinedNotes,
                updatedAt = DateUtils.nowMillis(),
            ),
        )
    }

    suspend fun saveBatchFlush(
        batchId: Long,
        flushNumber: Int,
        startDate: Long,
        endDate: Long?,
        yieldGrams: Long,
        bagsHarvested: Int,
        contaminatedBags: Int,
        notes: String,
    ) = db.withTransaction {
        val existing = batchDao.getFlush(batchId, flushNumber)
        if (existing == null) {
            batchDao.upsertFlush(
                BatchFlushEntity(
                    batchId = batchId,
                    flushNumber = flushNumber,
                    startDate = startDate,
                    endDate = endDate,
                    yieldGrams = yieldGrams,
                    bagsHarvested = bagsHarvested,
                    contaminatedBags = contaminatedBags,
                    notes = notes,
                ),
            )
        } else {
            batchDao.updateFlush(
                existing.copy(
                    startDate = startDate,
                    endDate = endDate,
                    yieldGrams = yieldGrams,
                    bagsHarvested = bagsHarvested,
                    contaminatedBags = contaminatedBags,
                    notes = notes,
                ),
            )
        }
    }
    // endregion

    // region Harvest Recording
    suspend fun recordHarvest(
        harvestDate: Long,
        session: String,
        batchId: Long?,
        productId: Long,
        variety: String,
        gradeAGrams: Long,
        gradeBGrams: Long,
        gradeCGrams: Long,
        bagsHarvested: Int,
        contaminatedGrams: Long,
        spoiledGrams: Long,
        flushNumber: Int,
        notes: String,
    ): Long = db.withTransaction {
        require(gradeAGrams >= 0L && gradeBGrams >= 0L && gradeCGrams >= 0L) {
            "Harvest grade weights cannot be negative."
        }
        require(contaminatedGrams >= 0L && spoiledGrams >= 0L) {
            "Contaminated and spoiled weights cannot be negative."
        }
        require(bagsHarvested >= 0) { "Bags harvested cannot be negative." }
        require(flushNumber >= 1) { "Flush number must be at least 1." }
        val totalSalableGrams = gradeAGrams + gradeBGrams + gradeCGrams
        require(totalSalableGrams > 0L || contaminatedGrams > 0L || spoiledGrams > 0L) {
            "Harvest weight must be greater than zero."
        }

        val harvestId = harvestDao.insert(
            HarvestRecordEntity(
                harvestDate = harvestDate,
                session = session,
                batchId = batchId,
                productId = productId,
                variety = variety,
                gradeAGrams = gradeAGrams,
                gradeBGrams = gradeBGrams,
                gradeCGrams = gradeCGrams,
                totalWeightGrams = totalSalableGrams,
                bagsHarvested = bagsHarvested,
                contaminatedGrams = contaminatedGrams,
                spoiledGrams = spoiledGrams,
                flushNumber = flushNumber,
                notes = notes,
            ),
        )

        // Update linked batch & flush totals automatically
        if (batchId != null) {
            val batch = batchDao.getById(batchId)
            if (batch != null) {
                if (batch.status == BatchStatus.INCUBATING.name) {
                    batchDao.update(batch.copy(status = BatchStatus.FRUITING.name, updatedAt = DateUtils.nowMillis()))
                }
                val existingFlush = batchDao.getFlush(batchId, flushNumber)
                if (existingFlush == null) {
                    batchDao.upsertFlush(
                        BatchFlushEntity(
                            batchId = batchId,
                            flushNumber = flushNumber,
                            startDate = harvestDate,
                            endDate = harvestDate,
                            yieldGrams = totalSalableGrams,
                            bagsHarvested = bagsHarvested,
                            contaminatedBags = 0,
                        ),
                    )
                } else {
                    batchDao.updateFlush(
                        existingFlush.copy(
                            endDate = maxOf(existingFlush.endDate ?: harvestDate, harvestDate),
                            yieldGrams = existingFlush.yieldGrams + totalSalableGrams,
                            bagsHarvested = existingFlush.bagsHarvested + bagsHarvested,
                        ),
                    )
                }
            }
        }

        // Add salable mushroom weight to Finished Mushroom inventory
        if (totalSalableGrams > 0L) {
            val stockItem = getOrCreateFinishedStockItem(productId)
            applyInventoryDeltaInternal(
                item = stockItem,
                deltaScaled = totalSalableGrams, // grams stored directly for FINISHED_MUSHROOM
                type = InventoryTxType.HARVEST_IN,
                date = harvestDate,
                referenceType = "HARVEST",
                referenceId = harvestId,
                notes = "Harvest ($session) $variety",
                allowNegative = true,
            )
        }
        harvestId
    }

    suspend fun deleteHarvest(record: HarvestRecordEntity) = db.withTransaction {
        if (record.totalWeightGrams > 0L) {
            val stockItem = inventoryDao.getFinishedMushroomItemForProduct(record.productId)
                ?: inventoryDao.getDefaultFinishedMushroomItem()
            if (stockItem != null) {
                applyInventoryDeltaInternal(
                    item = stockItem,
                    deltaScaled = -record.totalWeightGrams,
                    type = InventoryTxType.ADJUSTMENT,
                    date = DateUtils.todayEpochDay(),
                    referenceType = "HARVEST_DELETE",
                    referenceId = record.id,
                    notes = "Reversed deleted harvest #${record.id}",
                    allowNegative = true,
                )
            }
        }
        if (record.batchId != null) {
            val flush = batchDao.getFlush(record.batchId, record.flushNumber)
            if (flush != null) {
                batchDao.updateFlush(
                    flush.copy(
                        yieldGrams = (flush.yieldGrams - record.totalWeightGrams).coerceAtLeast(0L),
                        bagsHarvested = (flush.bagsHarvested - record.bagsHarvested).coerceAtLeast(0),
                    ),
                )
            }
        }
        harvestDao.delete(record)
    }
    // endregion

    // region Sales & Payments
    suspend fun generateNextInvoiceNumber(): String {
        val year = java.time.LocalDate.now().year
        val prefix = "INV-$year-"
        val maxNum = saleDao.getAll()
            .mapNotNull { it.invoiceNumber.removePrefix(prefix).toIntOrNull() }
            .maxOrNull() ?: 0
        return "$prefix${(maxNum + 1).toString().padStart(4, '0')}"
    }

    /**
     * Creates a sale invoice atomically:
     * - Snapshots product names, unit prices, and pack weights so future pricing edits never alter history.
     * - Enforces negative-inventory check unless Settings.allowNegativeInventory is true.
     * - Records a PaymentEntity ONLY for the actual paid amount (never for credit invoices!).
     */
    suspend fun createSale(
        customerId: Long,
        saleDate: Long,
        deliveryDate: Long,
        draftItems: List<SaleItemDraft>,
        invoiceDiscountPaise: Long,
        paidPaise: Long,
        paymentMethod: PaymentMethod,
        notes: String,
    ): Long = db.withTransaction {
        require(draftItems.isNotEmpty()) { "Add at least one item to create a sale." }
        require(invoiceDiscountPaise >= 0L) { "Invoice discount cannot be negative." }
        require(paidPaise >= 0L) { "Paid amount cannot be negative." }
        val settings = getSettings()

        val computedItems = draftItems.map { draft ->
            require(draft.quantity.isFinite() && draft.quantity > 0.0 && draft.quantity <= 1_000_000.0) {
                "Item quantity must be a valid positive number."
            }
            require(draft.unitPricePaise >= 0L) { "Item unit price cannot be negative." }
            require(draft.packWeightGrams > 0L) { "Item pack weight must be greater than zero." }
            require(draft.lineDiscountPaise >= 0L) { "Item discount cannot be negative." }
            val unit = SaleUnit.fromName(draft.unit)
            val totalWeightGrams = WeightUtils.toGrams(draft.quantity, unit, draft.packWeightGrams)
            val lineSub = MoneyUtils.multiply(draft.unitPricePaise, draft.quantity)
            val lineTotal = (lineSub - draft.lineDiscountPaise).coerceAtLeast(0L)
            Pair(draft, Triple(totalWeightGrams, lineSub, lineTotal))
        }

        // Check stock availability per product if negative stock is disallowed
        if (!settings.allowNegativeInventory) {
            val weightByProduct = computedItems.groupBy { it.first.productId }
                .mapValues { entry -> entry.value.sumOf { it.second.first } }
            for ((prodId, neededGrams) in weightByProduct) {
                val stockItem = getOrCreateFinishedStockItem(prodId)
                if (stockItem.quantityScaled < neededGrams) {
                    val availableKg = WeightUtils.formatKg(stockItem.quantityScaled)
                    val neededKg = WeightUtils.formatKg(neededGrams)
                    throw InsufficientStockException(
                        "Insufficient stock for ${stockItem.name}: available $availableKg, required $neededKg. Enable 'Allow negative inventory' in Settings to override.",
                    )
                }
            }
        }

        val subtotalPaise = computedItems.sumOf { it.second.third }
        val effectiveDiscount = invoiceDiscountPaise.coerceIn(0L, subtotalPaise)
        val totalPaise = (subtotalPaise - effectiveDiscount).coerceAtLeast(0L)
        if (paymentMethod != PaymentMethod.CREDIT) {
            require(paidPaise <= totalPaise) {
                "Paid amount exceeds invoice total (${MoneyUtils.formatInr(totalPaise)})."
            }
        }
        val effectivePaid = if (paymentMethod == PaymentMethod.CREDIT) 0L else paidPaise
        val outstandingPaise = (totalPaise - effectivePaid).coerceAtLeast(0L)
        val status = when {
            outstandingPaise == 0L -> SaleStatus.PAID
            effectivePaid > 0L -> SaleStatus.PARTIAL
            else -> SaleStatus.CREDIT
        }

        val invoiceNo = generateNextInvoiceNumber()
        val saleId = saleDao.insertSale(
            SaleEntity(
                invoiceNumber = invoiceNo,
                customerId = customerId,
                saleDate = saleDate,
                deliveryDate = deliveryDate,
                subtotalPaise = subtotalPaise,
                discountPaise = effectiveDiscount,
                totalPaise = totalPaise,
                paidPaise = effectivePaid,
                outstandingPaise = outstandingPaise,
                paymentMethod = paymentMethod.name,
                status = status.name,
                notes = notes,
            ),
        )

        val saleItems = computedItems.map { (draft, calc) ->
            SaleItemEntity(
                saleId = saleId,
                productId = draft.productId,
                productNameSnapshot = draft.productName,
                unit = draft.unit,
                quantity = draft.quantity,
                packWeightGramsSnapshot = draft.packWeightGrams,
                totalWeightGrams = calc.first,
                unitPricePaiseSnapshot = draft.unitPricePaise,
                lineSubtotalPaise = calc.second,
                lineDiscountPaise = draft.lineDiscountPaise,
                lineTotalPaise = calc.third,
            )
        }
        saleDao.insertItems(saleItems)

        // Deduct sold mushroom stock atomically
        for (item in saleItems) {
            val stockItem = getOrCreateFinishedStockItem(item.productId)
            applyInventoryDeltaInternal(
                item = stockItem,
                deltaScaled = -item.totalWeightGrams,
                type = InventoryTxType.SALE_OUT,
                date = saleDate,
                referenceType = "SALE",
                referenceId = saleId,
                notes = "Invoice $invoiceNo (${WeightUtils.formatSmart(item.totalWeightGrams)})",
                allowNegative = settings.allowNegativeInventory,
            )
        }

        // Strict cash-flow rule: insert Payment ONLY when money was actually received!
        if (effectivePaid > 0L) {
            saleDao.insertPayment(
                PaymentEntity(
                    saleId = saleId,
                    customerId = customerId,
                    paymentDate = saleDate,
                    amountPaise = effectivePaid,
                    paymentMethod = paymentMethod.name,
                    reference = invoiceNo,
                    notes = "Payment at invoice creation",
                ),
            )
        }
        saleId
    }

    suspend fun recordPaymentForSale(
        saleId: Long,
        amountPaise: Long,
        paymentDate: Long,
        paymentMethod: PaymentMethod,
        reference: String,
        notes: String,
    ) = db.withTransaction {
        require(amountPaise > 0L) { "Payment amount must be greater than zero." }
        val sale = saleDao.getById(saleId) ?: throw IllegalArgumentException("Invoice not found.")
        check(sale.status != SaleStatus.CANCELLED.name) {
            "Cannot record a payment for a cancelled invoice."
        }
        check(sale.outstandingPaise > 0L) {
            "This invoice is already fully settled."
        }
        require(amountPaise <= sale.outstandingPaise) {
            "Payment exceeds remaining balance (${MoneyUtils.formatInr(sale.outstandingPaise)})."
        }
        val applied = amountPaise
        saleDao.insertPayment(
            PaymentEntity(
                saleId = saleId,
                customerId = sale.customerId,
                paymentDate = paymentDate,
                amountPaise = applied,
                paymentMethod = paymentMethod.name,
                reference = reference.ifBlank { sale.invoiceNumber },
                notes = notes,
            ),
        )
        val newPaid = sale.paidPaise + applied
        val newOutstanding = (sale.totalPaise - newPaid).coerceAtLeast(0L)
        val newStatus = when {
            newOutstanding == 0L -> SaleStatus.PAID
            newPaid > 0L -> SaleStatus.PARTIAL
            else -> SaleStatus.CREDIT
        }
        saleDao.updateSale(
            sale.copy(
                paidPaise = newPaid,
                outstandingPaise = newOutstanding,
                status = newStatus.name,
                updatedAt = DateUtils.nowMillis(),
            ),
        )
    }

    suspend fun cancelSale(saleId: Long) = db.withTransaction {
        val sale = saleDao.getById(saleId) ?: return@withTransaction
        if (sale.status == SaleStatus.CANCELLED.name) return@withTransaction
        val items = saleDao.getItemsForSale(saleId)
        for (item in items) {
            val remainingToRestock = (item.totalWeightGrams - item.returnedWeightGrams).coerceAtLeast(0L)
            if (remainingToRestock > 0L) {
                val stockItem = getOrCreateFinishedStockItem(item.productId)
                applyInventoryDeltaInternal(
                    item = stockItem,
                    deltaScaled = remainingToRestock,
                    type = InventoryTxType.RETURN_RESTOCK,
                    date = DateUtils.todayEpochDay(),
                    referenceType = "SALE_CANCEL",
                    referenceId = saleId,
                    notes = "Cancelled ${sale.invoiceNumber}",
                    allowNegative = true,
                )
            }
        }
        saleDao.updateSale(
            sale.copy(
                status = SaleStatus.CANCELLED.name,
                outstandingPaise = 0L,
                updatedAt = DateUtils.nowMillis(),
            ),
        )
    }
    // endregion

    // region Expenses
    suspend fun saveExpense(expense: ExpenseEntity): Long {
        require(expense.amountPaise > 0L) { "Expense amount must be greater than zero." }
        val now = DateUtils.nowMillis()
        return if (expense.id == 0L) {
            expenseDao.insert(expense.copy(createdAt = now, updatedAt = now))
        } else {
            expenseDao.update(expense.copy(updatedAt = now))
            expense.id
        }
    }

    suspend fun deleteExpense(expense: ExpenseEntity) {
        expenseDao.delete(expense)
    }
    // endregion

    // region Inventory
    suspend fun saveInventoryItem(item: InventoryItemEntity): Long {
        require(item.lowStockThresholdScaled >= 0L) { "Low stock threshold cannot be negative." }
        require(item.unitCostPaise >= 0L) { "Unit cost cannot be negative." }
        val now = DateUtils.nowMillis()
        return if (item.id == 0L) {
            inventoryDao.insertItem(item.copy(updatedAt = now))
        } else {
            inventoryDao.updateItem(item.copy(updatedAt = now))
            item.id
        }
    }

    suspend fun recordInventoryTransaction(
        itemId: Long,
        type: InventoryTxType,
        quantityDeltaScaled: Long,
        transactionDate: Long,
        unitCostPaise: Long = 0L,
        notes: String = "",
    ) = db.withTransaction {
        require(unitCostPaise >= 0L) { "Unit cost cannot be negative." }
        val item = inventoryDao.getItemById(itemId) ?: return@withTransaction
        val settings = getSettings()
        applyInventoryDeltaInternal(
            item = item,
            deltaScaled = quantityDeltaScaled,
            type = type,
            date = transactionDate,
            referenceType = "MANUAL",
            referenceId = null,
            notes = notes,
            unitCostPaise = if (unitCostPaise > 0L) unitCostPaise else item.unitCostPaise,
            allowNegative = settings.allowNegativeInventory,
        )
    }

    private suspend fun getOrCreateFinishedStockItem(productId: Long): InventoryItemEntity {
        inventoryDao.getFinishedMushroomItemForProduct(productId)?.let { return it }
        inventoryDao.getDefaultFinishedMushroomItem()?.let { return it }
        val product = productDao.getById(productId)
        val sku = "FIN-$productId"
        val created = InventoryItemEntity(
            sku = sku,
            name = "${product?.name ?: "Oyster Mushroom"} Stock",
            category = InventoryCategory.FINISHED_MUSHROOM.name,
            productId = productId,
            unit = "GRAM",
            quantityScaled = 0L,
            lowStockThresholdScaled = 2000L,
            unitCostPaise = 12000L,
        )
        val id = inventoryDao.insertItem(created)
        return created.copy(id = id)
    }

    private suspend fun applyInventoryDeltaInternal(
        item: InventoryItemEntity,
        deltaScaled: Long,
        type: InventoryTxType,
        date: Long,
        referenceType: String,
        referenceId: Long?,
        notes: String,
        unitCostPaise: Long = item.unitCostPaise,
        allowNegative: Boolean = false,
    ) {
        val newBalance = item.quantityScaled + deltaScaled
        if (!allowNegative && newBalance < 0L) {
            throw InsufficientStockException(
                "Cannot reduce ${item.name} below zero. Current balance: ${
                    if (item.category == InventoryCategory.FINISHED_MUSHROOM.name) WeightUtils.formatKg(item.quantityScaled)
                    else WeightUtils.formatQuantity(item.quantityScaled, item.unit)
                }.",
            )
        }
        inventoryDao.updateItem(item.copy(quantityScaled = newBalance, updatedAt = DateUtils.nowMillis()))
        inventoryDao.insertTransaction(
            InventoryTransactionEntity(
                itemId = item.id,
                transactionDate = date,
                type = type.name,
                quantityDeltaScaled = deltaScaled,
                balanceAfterScaled = newBalance,
                unitCostPaise = unitCostPaise,
                referenceType = referenceType,
                referenceId = referenceId,
                notes = notes,
            ),
        )
    }
    // endregion

    // region Returns & Wastage
    suspend fun recordProductReturn(
        returnDate: Long,
        type: ReturnType,
        saleId: Long?,
        saleItemId: Long?,
        customerId: Long?,
        batchId: Long?,
        inventoryItemId: Long?,
        quantityWeightGrams: Long,
        unitCountScaled: Long,
        refundAmountPaise: Long,
        restockToInventory: Boolean,
        reason: String,
        notes: String,
    ): Long = db.withTransaction {
        require(quantityWeightGrams >= 0L && unitCountScaled >= 0L && refundAmountPaise >= 0L) {
            "Return quantities and refund amount cannot be negative."
        }
        require(quantityWeightGrams > 0L || unitCountScaled > 0L) {
            "Enter a positive return weight or unit count."
        }
        val settings = getSettings()

        // Validate linked sale & item invariants before mutating database
        val linkedSale = if (type == ReturnType.CUSTOMER_RETURN && saleId != null) {
            val sale = saleDao.getById(saleId) ?: throw IllegalArgumentException("Linked invoice not found.")
            check(sale.status != SaleStatus.CANCELLED.name) {
                "Cannot record a return for a cancelled invoice."
            }
            if (customerId != null) {
                require(customerId == sale.customerId) {
                    "Selected customer does not match the linked invoice."
                }
            }
            require(refundAmountPaise <= sale.totalPaise) {
                "Refund amount cannot exceed invoice total (${MoneyUtils.formatInr(sale.totalPaise)})."
            }
            sale
        } else {
            null
        }
        val linkedSaleItem = if (type == ReturnType.CUSTOMER_RETURN && saleItemId != null) {
            val item = saleDao.getItemById(saleItemId) ?: throw IllegalArgumentException("Linked invoice item not found.")
            if (linkedSale != null) {
                require(item.saleId == linkedSale.id) {
                    "Selected line item does not belong to the linked invoice."
                }
            }
            require(item.returnedWeightGrams + quantityWeightGrams <= item.totalWeightGrams) {
                "Returned weight exceeds sold item weight."
            }
            item
        } else {
            null
        }

        val effectiveCustomerId = if (type == ReturnType.CUSTOMER_RETURN && linkedSale != null) {
            linkedSale.customerId
        } else {
            customerId
        }

        val returnId = returnDao.insert(
            ProductReturnEntity(
                returnDate = returnDate,
                type = type.name,
                saleId = saleId,
                saleItemId = saleItemId,
                customerId = effectiveCustomerId,
                batchId = batchId,
                inventoryItemId = inventoryItemId,
                quantityWeightGrams = quantityWeightGrams,
                unitCountScaled = unitCountScaled,
                refundAmountPaise = refundAmountPaise,
                restockToInventory = restockToInventory,
                reason = reason,
                notes = notes,
            ),
        )

        // Update linked sale item returned weight and reduce outstanding balance if credit
        if (linkedSaleItem != null) {
            saleDao.updateItem(linkedSaleItem.copy(returnedWeightGrams = linkedSaleItem.returnedWeightGrams + quantityWeightGrams))
        }
        if (linkedSale != null && refundAmountPaise > 0L) {
            val newOutstanding = (linkedSale.outstandingPaise - refundAmountPaise).coerceAtLeast(0L)
            // Never mark a zero-cash-paid credit invoice as PAID solely because of a return.
            val newStatus = when {
                newOutstanding == 0L && linkedSale.paidPaise > 0L -> SaleStatus.PAID.name
                newOutstanding == 0L -> SaleStatus.CREDIT.name
                else -> linkedSale.status
            }
            saleDao.updateSale(
                linkedSale.copy(
                    outstandingPaise = newOutstanding,
                    status = newStatus,
                    updatedAt = DateUtils.nowMillis(),
                ),
            )
        }

        // Reconcile inventory automatically
        when (type) {
            ReturnType.CUSTOMER_RETURN -> {
                if (restockToInventory && quantityWeightGrams > 0L) {
                    val stockItem = inventoryItemId?.let { inventoryDao.getItemById(it) }
                        ?: inventoryDao.getDefaultFinishedMushroomItem()
                    if (stockItem != null) {
                        applyInventoryDeltaInternal(
                            item = stockItem,
                            deltaScaled = quantityWeightGrams,
                            type = InventoryTxType.RETURN_RESTOCK,
                            date = returnDate,
                            referenceType = "RETURN",
                            referenceId = returnId,
                            notes = "Customer return restock: $reason",
                            allowNegative = true,
                        )
                    }
                }
            }
            ReturnType.UNSOLD_MUSHROOM, ReturnType.SPOILED -> {
                if (quantityWeightGrams > 0L) {
                    val stockItem = inventoryItemId?.let { inventoryDao.getItemById(it) }
                        ?: inventoryDao.getDefaultFinishedMushroomItem()
                    if (stockItem != null) {
                        val txType = if (type == ReturnType.SPOILED) InventoryTxType.SPOILAGE_OUT else InventoryTxType.WASTAGE_OUT
                        applyInventoryDeltaInternal(
                            item = stockItem,
                            deltaScaled = -quantityWeightGrams,
                            type = txType,
                            date = returnDate,
                            referenceType = "RETURN",
                            referenceId = returnId,
                            notes = "${type.label}: $reason",
                            allowNegative = settings.allowNegativeInventory || true, // wastage physically occurred
                        )
                    }
                }
            }
            ReturnType.DAMAGED_PACKAGING -> {
                if (inventoryItemId != null && unitCountScaled > 0L) {
                    inventoryDao.getItemById(inventoryItemId)?.let { pkg ->
                        applyInventoryDeltaInternal(
                            item = pkg,
                            deltaScaled = -unitCountScaled,
                            type = InventoryTxType.WASTAGE_OUT,
                            date = returnDate,
                            referenceType = "RETURN",
                            referenceId = returnId,
                            notes = "Damaged packaging: $reason",
                            allowNegative = true,
                        )
                    }
                }
            }
            ReturnType.CONTAMINATED_PRODUCTION -> {
                if (quantityWeightGrams > 0L && inventoryItemId != null) {
                    inventoryDao.getItemById(inventoryItemId)?.let { item ->
                        applyInventoryDeltaInternal(
                            item = item,
                            deltaScaled = -quantityWeightGrams,
                            type = InventoryTxType.CONTAMINATION_OUT,
                            date = returnDate,
                            referenceType = "RETURN",
                            referenceId = returnId,
                            notes = "Contaminated production: $reason",
                            allowNegative = true,
                        )
                    }
                }
            }
        }
        returnId
    }
    // endregion

    // region Sample Data & Reset
    suspend fun loadSampleDemoData() {
        SampleDataSeeder.seedDemoData(this)
    }

    suspend fun clearAllTransactionalData() = db.withTransaction {
        returnDao.deleteAll()
        inventoryDao.deleteAllTransactions()
        saleDao.deleteAllPayments()
        saleDao.deleteAllItems()
        saleDao.deleteAllSales()
        harvestDao.deleteAll()
        batchDao.deleteAllFlushes()
        expenseDao.deleteAll()
        batchDao.deleteAll()
        customerDao.deleteAll()
        // Reset stock counts to 0 but preserve master catalog items & settings
        inventoryDao.getAllItems().forEach {
            inventoryDao.updateItem(it.copy(quantityScaled = 0L, updatedAt = DateUtils.nowMillis()))
        }
        ElvoraDatabase.seedMasterData(db)
    }
    // endregion
}
