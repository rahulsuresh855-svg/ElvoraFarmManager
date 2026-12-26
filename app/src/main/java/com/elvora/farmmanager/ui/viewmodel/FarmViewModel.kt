package com.elvora.farmmanager.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.local.entity.BatchWithFlushes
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
import com.elvora.farmmanager.data.local.entity.SaleItemDraft
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.elvora.farmmanager.data.local.entity.SaleWithDetails
import com.elvora.farmmanager.data.repository.FarmRepository
import com.elvora.farmmanager.domain.model.BatchStatus
import com.elvora.farmmanager.domain.model.InventoryCategory
import com.elvora.farmmanager.domain.model.InventoryTxType
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.usecase.BatchPerformance
import com.elvora.farmmanager.domain.usecase.CustomerProfitability
import com.elvora.farmmanager.domain.usecase.FarmAnalyticsCalculator
import com.elvora.farmmanager.domain.usecase.FinancialSnapshot
import com.elvora.farmmanager.domain.usecase.StockReconciliationSummary
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardSummary(
    val todaySalesPaise: Long = 0L,
    val todayCashCollectedPaise: Long = 0L,
    val todayHarvestGrams: Long = 0L,
    val todayExpensesPaise: Long = 0L,
    val todayProfitPaise: Long = 0L,
    val outstandingPaymentsPaise: Long = 0L,
    val availableMushroomStockGrams: Long = 0L,
    val activeBatchesCount: Int = 0,
    val lowStockCount: Int = 0,
    val hasAnyActivity: Boolean = false,
)

data class FarmDataState(
    val settings: FarmSettingsEntity = FarmSettingsEntity(),
    val products: List<ProductEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val batches: List<ProductionBatchEntity> = emptyList(),
    val batchesWithFlushes: List<BatchWithFlushes> = emptyList(),
    val harvests: List<HarvestRecordEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val salesWithDetails: List<SaleWithDetails> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val inventoryItems: List<InventoryItemEntity> = emptyList(),
    val inventoryTransactions: List<InventoryTransactionEntity> = emptyList(),
    val returns: List<ProductReturnEntity> = emptyList(),
) {
    val dashboard: DashboardSummary
        get() {
            val today = DateUtils.todayEpochDay()
            val todaySales = sales.filter { it.saleDate == today && it.status != "CANCELLED" }.sumOf { it.totalPaise }
            val todayCash = payments.filter { it.paymentDate == today }.sumOf { it.amountPaise }
            val todayHarvest = harvests.filter { it.harvestDate == today }.sumOf { it.totalWeightGrams }
            val todayExpenses = expenses.filter { it.expenseDate == today }.sumOf { it.amountPaise }
            val todayReturns = returns.filter { it.returnDate == today && it.type == ReturnType.CUSTOMER_RETURN.name }.sumOf { it.refundAmountPaise }
            val outstanding = sales.filter { it.status != "CANCELLED" }.sumOf { it.outstandingPaise }
            val availableStock = inventoryItems
                .filter { it.category == InventoryCategory.FINISHED_MUSHROOM.name }
                .sumOf { it.quantityScaled }
            val activeBatches = batches.count {
                it.status == BatchStatus.INCUBATING.name || it.status == BatchStatus.FRUITING.name
            }
            val lowStock = inventoryItems.count {
                it.lowStockThresholdScaled > 0L && it.quantityScaled <= it.lowStockThresholdScaled
            }
            return DashboardSummary(
                todaySalesPaise = todaySales,
                todayCashCollectedPaise = todayCash,
                todayHarvestGrams = todayHarvest,
                todayExpensesPaise = todayExpenses,
                todayProfitPaise = (todaySales - todayReturns) - todayExpenses,
                outstandingPaymentsPaise = outstanding,
                availableMushroomStockGrams = availableStock,
                activeBatchesCount = activeBatches,
                lowStockCount = lowStock,
                hasAnyActivity = sales.isNotEmpty() || harvests.isNotEmpty() || expenses.isNotEmpty() || batches.isNotEmpty(),
            )
        }

    fun financialSnapshotForRange(startDay: Long, endDay: Long): FinancialSnapshot =
        FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = sales.filter { it.saleDate in startDay..endDay },
            saleItems = saleItems,
            payments = payments.filter { it.paymentDate in startDay..endDay },
            expenses = expenses.filter { it.expenseDate in startDay..endDay },
            harvests = harvests.filter { it.harvestDate in startDay..endDay },
            returns = returns.filter { it.returnDate in startDay..endDay },
            allActiveReceivablesSales = sales,
        )

    fun allTimeFinancialSnapshot(): FinancialSnapshot =
        FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = sales,
            saleItems = saleItems,
            payments = payments,
            expenses = expenses,
            harvests = harvests,
            returns = returns,
            allActiveReceivablesSales = sales,
        )

    fun customerProfitabilities(): List<CustomerProfitability> {
        val snap = allTimeFinancialSnapshot()
        return FarmAnalyticsCalculator.computeCustomerProfitability(
            customers = customers,
            sales = sales,
            saleItems = saleItems,
            payments = payments,
            returns = returns,
            farmCostPerKgPaise = snap.costPerKgPaise,
        )
    }

    fun batchPerformances(): List<BatchPerformance> =
        FarmAnalyticsCalculator.computeBatchPerformance(
            batches = batches,
            harvests = harvests,
            linkedExpenses = expenses,
            defaultPricePerKgPaise = settings.defaultPricePerKgPaise,
        )

    fun stockReconciliation(): StockReconciliationSummary {
        val activeSaleIds = sales.filter { it.status != "CANCELLED" }.map { it.id }.toSet()
        val actual = inventoryItems
            .filter { it.category == InventoryCategory.FINISHED_MUSHROOM.name }
            .sumOf { it.quantityScaled }
        return FarmAnalyticsCalculator.reconcileMushroomStock(
            harvests = harvests,
            saleItems = saleItems,
            activeSaleIds = activeSaleIds,
            returns = returns,
            actualStockGrams = actual,
        )
    }

    val lowStockItems: List<InventoryItemEntity>
        get() = inventoryItems.filter {
            it.lowStockThresholdScaled > 0L && it.quantityScaled <= it.lowStockThresholdScaled
        }
}

sealed interface UiEvent {
    data class Message(val text: String, val isError: Boolean = false) : UiEvent
}

class FarmViewModel(
    val repository: FarmRepository,
) : ViewModel() {

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    // Combine streams cleanly in two stages (Kotlin combine limit is 5 typed params)
    private val catalogFlow = combine(
        repository.observeSettings(),
        repository.observeProducts(),
        repository.observeCustomers(),
        repository.observeBatches(),
        repository.observeBatchesWithFlushes(),
    ) { settings, products, customers, batches, batchesWithFlushes ->
        CatalogBundle(settings, products, customers, batches, batchesWithFlushes)
    }

    private val salesFlow = combine(
        repository.observeSales(),
        repository.observeSalesWithDetails(),
        repository.observeSaleItems(),
        repository.observePayments(),
        repository.observeHarvests(),
    ) { sales, salesWithDetails, saleItems, payments, harvests ->
        SalesBundle(sales, salesWithDetails, saleItems, payments, harvests)
    }

    private val opsFlow = combine(
        repository.observeExpenses(),
        repository.observeInventoryItems(),
        repository.observeInventoryTransactions(),
        repository.observeReturns(),
    ) { expenses, invItems, invTx, returns ->
        OpsBundle(expenses, invItems, invTx, returns)
    }

    val state: StateFlow<FarmDataState> = combine(catalogFlow, salesFlow, opsFlow) { c, s, o ->
        FarmDataState(
            settings = c.settings,
            products = c.products,
            customers = c.customers,
            batches = c.batches,
            batchesWithFlushes = c.batchesWithFlushes,
            harvests = s.harvests,
            sales = s.sales,
            salesWithDetails = s.salesWithDetails,
            saleItems = s.saleItems,
            payments = s.payments,
            expenses = o.expenses,
            inventoryItems = o.inventoryItems,
            inventoryTransactions = o.inventoryTransactions,
            returns = o.returns,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FarmDataState(),
    )

    private fun runSafe(successMessage: String? = null, onSuccess: (() -> Unit)? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                if (!successMessage.isNullOrBlank()) {
                    _events.emit(UiEvent.Message(successMessage))
                }
                onSuccess?.invoke()
            } catch (e: Exception) {
                _events.emit(UiEvent.Message(e.message ?: "Operation failed", isError = true))
            }
        }
    }

    fun emitMessage(text: String, isError: Boolean = false) {
        viewModelScope.launch { _events.emit(UiEvent.Message(text, isError)) }
    }

    fun recordHarvest(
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
        onDone: () -> Unit = {},
    ) = runSafe("Harvest recorded & stock updated", onDone) {
        repository.recordHarvest(
            harvestDate, session, batchId, productId, variety,
            gradeAGrams, gradeBGrams, gradeCGrams, bagsHarvested,
            contaminatedGrams, spoiledGrams, flushNumber, notes,
        )
    }

    fun deleteHarvest(record: HarvestRecordEntity) = runSafe("Harvest record removed") {
        repository.deleteHarvest(record)
    }

    fun createSale(
        customerId: Long,
        saleDate: Long,
        deliveryDate: Long,
        items: List<SaleItemDraft>,
        invoiceDiscountPaise: Long,
        paidPaise: Long,
        paymentMethod: PaymentMethod,
        notes: String,
        onDone: (Long) -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                val id = repository.createSale(
                    customerId, saleDate, deliveryDate, items,
                    invoiceDiscountPaise, paidPaise, paymentMethod, notes,
                )
                _events.emit(UiEvent.Message("Invoice created successfully"))
                onDone(id)
            } catch (e: Exception) {
                _events.emit(UiEvent.Message(e.message ?: "Failed to create invoice", isError = true))
            }
        }
    }

    fun recordPayment(
        saleId: Long,
        amountPaise: Long,
        paymentDate: Long,
        paymentMethod: PaymentMethod,
        reference: String,
        notes: String,
        onDone: () -> Unit = {},
    ) = runSafe("Payment recorded", onDone) {
        repository.recordPaymentForSale(saleId, amountPaise, paymentDate, paymentMethod, reference, notes)
    }

    fun cancelSale(saleId: Long) = runSafe("Invoice cancelled & stock restocked") {
        repository.cancelSale(saleId)
    }

    fun saveCustomer(customer: CustomerEntity, onDone: () -> Unit = {}) = runSafe("Customer saved", onDone) {
        repository.saveCustomer(customer)
    }

    fun archiveCustomer(customer: CustomerEntity) = runSafe("Customer archived") {
        repository.archiveCustomer(customer)
    }

    fun saveExpense(expense: ExpenseEntity, onDone: () -> Unit = {}) = runSafe("Expense saved", onDone) {
        repository.saveExpense(expense)
    }

    fun deleteExpense(expense: ExpenseEntity) = runSafe("Expense deleted") {
        repository.deleteExpense(expense)
    }

    fun createBatch(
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
        deductEmptyBags: Boolean,
        onDone: () -> Unit = {},
    ) = runSafe("Production batch created with QR code", onDone) {
        repository.createBatch(
            productId, variety, totalBags, spawnSource, substrateType,
            spawnCostPaise, substrateCostPaise, otherCostPaise,
            inoculationDate, expectedHarvestDate, notes, deductEmptyBags,
        )
    }

    fun updateBatchStatus(batchId: Long, status: BatchStatus) = runSafe("Batch marked ${status.label}") {
        repository.updateBatchStatus(batchId, status)
    }

    fun recordBagLoss(batchId: Long, contaminated: Int, disposed: Int, notes: String, onDone: () -> Unit = {}) =
        runSafe("Bag status updated", onDone) {
            repository.recordBagContaminationOrDisposal(batchId, contaminated, disposed, notes)
        }

    fun saveInventoryItem(item: InventoryItemEntity, onDone: () -> Unit = {}) =
        runSafe("Inventory item saved", onDone) {
            repository.saveInventoryItem(item)
        }

    fun adjustInventory(
        itemId: Long,
        type: InventoryTxType,
        deltaScaled: Long,
        date: Long,
        unitCostPaise: Long,
        notes: String,
        onDone: () -> Unit = {},
    ) = runSafe("Stock updated", onDone) {
        repository.recordInventoryTransaction(itemId, type, deltaScaled, date, unitCostPaise, notes)
    }

    fun recordReturn(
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
        restock: Boolean,
        reason: String,
        notes: String,
        onDone: () -> Unit = {},
    ) = runSafe("Return / wastage recorded & reconciled", onDone) {
        repository.recordProductReturn(
            returnDate, type, saleId, saleItemId, customerId, batchId, inventoryItemId,
            quantityWeightGrams, unitCountScaled, refundAmountPaise, restock, reason, notes,
        )
    }

    fun saveProduct(product: ProductEntity, onDone: () -> Unit = {}) = runSafe("Product saved", onDone) {
        repository.saveProduct(product)
    }

    fun saveSettings(settings: FarmSettingsEntity) = runSafe("Settings saved") {
        repository.updateSettings(settings)
    }

    fun loadSampleData() = runSafe("Sample farm data loaded — explore all modules!") {
        repository.loadSampleDemoData()
    }

    fun clearAllData() = runSafe("All farm records cleared") {
        repository.clearAllTransactionalData()
    }

    private data class CatalogBundle(
        val settings: FarmSettingsEntity,
        val products: List<ProductEntity>,
        val customers: List<CustomerEntity>,
        val batches: List<ProductionBatchEntity>,
        val batchesWithFlushes: List<BatchWithFlushes>,
    )

    private data class SalesBundle(
        val sales: List<SaleEntity>,
        val salesWithDetails: List<SaleWithDetails>,
        val saleItems: List<SaleItemEntity>,
        val payments: List<PaymentEntity>,
        val harvests: List<HarvestRecordEntity>,
    )

    private data class OpsBundle(
        val expenses: List<ExpenseEntity>,
        val inventoryItems: List<InventoryItemEntity>,
        val inventoryTransactions: List<InventoryTransactionEntity>,
        val returns: List<ProductReturnEntity>,
    )

    class Factory(private val repository: FarmRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FarmViewModel(repository) as T
        }
    }
}
