package com.elvora.farmmanager.domain.usecase

import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.HarvestRecordEntity
import com.elvora.farmmanager.data.local.entity.PaymentEntity
import com.elvora.farmmanager.data.local.entity.ProductReturnEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.data.local.entity.SaleEntity
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.model.SaleStatus
import kotlin.math.ceil

data class FinancialSnapshot(
    val grossSalesPaise: Long,
    val customerReturnPaise: Long,
    val netRevenuePaise: Long,
    val cashCollectedPaise: Long,
    val totalExpensesPaise: Long,
    val netOperatingProfitPaise: Long,
    val outstandingReceivablesPaise: Long,
    val totalHarvestedGrams: Long,
    val salableHarvestedGrams: Long,
    val soldNetGrams: Long,
    val wastageGrams: Long,
    val costPerKgPaise: Long,
    val profitPerKgPaise: Long,
    val avgSellingPricePerKgPaise: Long,
    val grossMarginPercent: Double,
    val netOperatingMarginPercent: Double,
    val breakEvenKg: Double,
    val expensesByCategory: Map<ExpenseCategory, Long>,
)

data class CustomerProfitability(
    val customer: CustomerEntity,
    val invoiceCount: Int,
    val grossPurchasesPaise: Long,
    val returnsPaise: Long,
    val netRevenuePaise: Long,
    val totalPaidPaise: Long,
    val outstandingPaise: Long,
    val netWeightGrams: Long,
    val estimatedCostPaise: Long,
    val estimatedProfitPaise: Long,
    val marginPercent: Double,
)

data class BatchPerformance(
    val batch: ProductionBatchEntity,
    val totalHarvestGrams: Long,
    val gradeAGrams: Long,
    val gradeBGrams: Long,
    val gradeCGrams: Long,
    val contaminatedGrams: Long,
    val spoiledGrams: Long,
    val totalCostPaise: Long,
    val costPerKgPaise: Long,
    val yieldPerBagGrams: Long,
    val contaminationRatePercent: Double,
    val estimatedValuePaise: Long,
)

data class StockReconciliationSummary(
    val harvestedGrams: Long,
    val soldGrossGrams: Long,
    val customerReturnedGrams: Long,
    val restockedReturnedGrams: Long,
    val wastageAndSpoilageGrams: Long,
    val unsoldRecordedGrams: Long,
    val netSoldGrams: Long,
    val expectedRemainingGrams: Long,
    val actualStockGrams: Long,
    val varianceGrams: Long,
)

object FarmAnalyticsCalculator {

    private val variableCategories = setOf(
        ExpenseCategory.SPAWN,
        ExpenseCategory.SUBSTRATE,
        ExpenseCategory.PACKAGING,
        ExpenseCategory.TRANSPORTATION,
    )

    /**
     * Strictly separates:
     * - Revenue (invoiced sales minus customer returns, excluding cancelled invoices)
     * - Cash Collected (ONLY actual PaymentEntity records in the period — never credit invoices!)
     * - Operating Expenses (all ExpenseEntity records in the period)
     * - Operating Profit (Net Revenue - Total Operating Expenses)
     */
    fun computeFinancialSnapshot(
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        payments: List<PaymentEntity>,
        expenses: List<ExpenseEntity>,
        harvests: List<HarvestRecordEntity>,
        returns: List<ProductReturnEntity>,
        allActiveReceivablesSales: List<SaleEntity> = sales,
    ): FinancialSnapshot {
        val activeSales = sales.filter { it.status != SaleStatus.CANCELLED.name }
        val activeSaleIds = activeSales.map { it.id }.toSet()
        val cancelledSaleIds = allActiveReceivablesSales
            .filter { it.status == SaleStatus.CANCELLED.name }
            .map { it.id }
            .toSet()

        val grossSalesPaise = activeSales.sumOf { it.totalPaise }
        val customerReturnPaise = returns
            .filter {
                it.type == ReturnType.CUSTOMER_RETURN.name &&
                    (it.saleId == null || it.saleId !in cancelledSaleIds)
            }
            .sumOf { it.refundAmountPaise }
        val netRevenuePaise = (grossSalesPaise - customerReturnPaise).coerceAtLeast(0L)

        // Strict cash-flow accounting: sum only actual Payment records for non-cancelled sales.
        val cashCollectedPaise = payments
            .filter { it.saleId == null || it.saleId !in cancelledSaleIds }
            .sumOf { it.amountPaise }

        val totalExpensesPaise = expenses.sumOf { it.amountPaise }
        val netOperatingProfitPaise = netRevenuePaise - totalExpensesPaise

        val outstandingReceivablesPaise = allActiveReceivablesSales
            .filter { it.status != SaleStatus.CANCELLED.name && it.outstandingPaise > 0L }
            .sumOf { it.outstandingPaise }

        val salableHarvestedGrams = harvests.sumOf { it.totalWeightGrams }
        val harvestContamSpoilGrams = harvests.sumOf { it.contaminatedGrams + it.spoiledGrams }

        val activeItems = saleItems.filter { it.saleId in activeSaleIds }
        val grossSoldGrams = activeItems.sumOf { it.totalWeightGrams }
        val returnedWeightGrams = returns
            .filter {
                it.type == ReturnType.CUSTOMER_RETURN.name &&
                    (it.saleId == null || it.saleId !in cancelledSaleIds)
            }
            .sumOf { it.quantityWeightGrams }
        val soldNetGrams = (grossSoldGrams - returnedWeightGrams).coerceAtLeast(0L)

        val returnWastageGrams = returns
            .filter {
                it.type == ReturnType.SPOILED.name ||
                    it.type == ReturnType.CONTAMINATED_PRODUCTION.name ||
                    it.type == ReturnType.UNSOLD_MUSHROOM.name
            }
            .sumOf { it.quantityWeightGrams }
        val totalWastageGrams = harvestContamSpoilGrams + returnWastageGrams

        // Cost per kg based on harvested salable output (or net sold weight if no harvest logged in window).
        val costDenominatorGrams = if (salableHarvestedGrams > 0L) salableHarvestedGrams else soldNetGrams
        val costPerKgPaise = MoneyUtils.costPerKgPaise(totalExpensesPaise, costDenominatorGrams)
        val avgSellingPricePerKgPaise = MoneyUtils.costPerKgPaise(netRevenuePaise, soldNetGrams)
        val profitPerKgPaise = if (soldNetGrams > 0L) {
            MoneyUtils.costPerKgPaise(netOperatingProfitPaise, soldNetGrams)
        } else {
            0L
        }

        val expensesByCategory = ExpenseCategory.entries.associateWith { cat ->
            expenses.filter { it.category == cat.name }.sumOf { it.amountPaise }
        }.filterValues { it > 0L }

        val variableExpensePaise = expenses
            .filter { ExpenseCategory.fromName(it.category) in variableCategories }
            .sumOf { it.amountPaise }
        val fixedExpensePaise = (totalExpensesPaise - variableExpensePaise).coerceAtLeast(0L)

        val grossProfitPaise = netRevenuePaise - variableExpensePaise
        val grossMarginPercent = MoneyUtils.percent(grossProfitPaise, netRevenuePaise)
        val netOperatingMarginPercent = MoneyUtils.percent(netOperatingProfitPaise, netRevenuePaise)

        // Break-even kg = Fixed Costs / (Avg Selling Price per kg - Variable Cost per kg)
        val variableCostPerKgPaise = MoneyUtils.costPerKgPaise(variableExpensePaise, costDenominatorGrams)
        val contributionMarginPerKg = avgSellingPricePerKgPaise - variableCostPerKgPaise
        val breakEvenKg = when {
            fixedExpensePaise <= 0L -> 0.0
            contributionMarginPerKg <= 0L -> -1.0 // Not achievable at current unit economics
            else -> ceil((fixedExpensePaise.toDouble() / contributionMarginPerKg.toDouble()) * 10.0) / 10.0
        }

        return FinancialSnapshot(
            grossSalesPaise = grossSalesPaise,
            customerReturnPaise = customerReturnPaise,
            netRevenuePaise = netRevenuePaise,
            cashCollectedPaise = cashCollectedPaise,
            totalExpensesPaise = totalExpensesPaise,
            netOperatingProfitPaise = netOperatingProfitPaise,
            outstandingReceivablesPaise = outstandingReceivablesPaise,
            totalHarvestedGrams = salableHarvestedGrams + harvestContamSpoilGrams,
            salableHarvestedGrams = salableHarvestedGrams,
            soldNetGrams = soldNetGrams,
            wastageGrams = totalWastageGrams,
            costPerKgPaise = costPerKgPaise,
            profitPerKgPaise = profitPerKgPaise,
            avgSellingPricePerKgPaise = avgSellingPricePerKgPaise,
            grossMarginPercent = grossMarginPercent,
            netOperatingMarginPercent = netOperatingMarginPercent,
            breakEvenKg = breakEvenKg,
            expensesByCategory = expensesByCategory,
        )
    }

    fun computeCustomerProfitability(
        customers: List<CustomerEntity>,
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        payments: List<PaymentEntity>,
        returns: List<ProductReturnEntity>,
        farmCostPerKgPaise: Long,
    ): List<CustomerProfitability> {
        val activeSales = sales.filter { it.status != SaleStatus.CANCELLED.name }
        val activeSaleIds = activeSales.map { it.id }.toSet()
        val itemsBySale = saleItems.groupBy { it.saleId }
        return customers.map { customer ->
            val custSales = activeSales.filter { it.customerId == customer.id }
            val custReturns = returns.filter {
                it.customerId == customer.id &&
                    it.type == ReturnType.CUSTOMER_RETURN.name &&
                    (it.saleId == null || it.saleId in activeSaleIds)
            }
            val custPayments = payments.filter {
                it.customerId == customer.id &&
                    (it.saleId == null || it.saleId in activeSaleIds)
            }

            val grossPurchases = custSales.sumOf { it.totalPaise }
            val returnAmount = custReturns.sumOf { it.refundAmountPaise }
            val netRevenue = (grossPurchases - returnAmount).coerceAtLeast(0L)
            val totalPaid = custPayments.sumOf { it.amountPaise }
            val outstanding = custSales.sumOf { it.outstandingPaise }

            val grossWeightGrams = custSales.flatMap { itemsBySale[it.id].orEmpty() }.sumOf { it.totalWeightGrams }
            val returnedWeightGrams = custReturns.sumOf { it.quantityWeightGrams }
            val netWeightGrams = (grossWeightGrams - returnedWeightGrams).coerceAtLeast(0L)

            val estimatedCost = (netWeightGrams * farmCostPerKgPaise) / 1000L
            val estimatedProfit = netRevenue - estimatedCost
            val margin = MoneyUtils.percent(estimatedProfit, netRevenue)

            CustomerProfitability(
                customer = customer,
                invoiceCount = custSales.size,
                grossPurchasesPaise = grossPurchases,
                returnsPaise = returnAmount,
                netRevenuePaise = netRevenue,
                totalPaidPaise = totalPaid,
                outstandingPaise = outstanding,
                netWeightGrams = netWeightGrams,
                estimatedCostPaise = estimatedCost,
                estimatedProfitPaise = estimatedProfit,
                marginPercent = margin,
            )
        }.sortedByDescending { it.netRevenuePaise }
    }

    fun computeBatchPerformance(
        batches: List<ProductionBatchEntity>,
        harvests: List<HarvestRecordEntity>,
        linkedExpenses: List<ExpenseEntity>,
        defaultPricePerKgPaise: Long,
    ): List<BatchPerformance> {
        return batches.map { batch ->
            val bHarvests = harvests.filter { it.batchId == batch.id }
            val gradeA = bHarvests.sumOf { it.gradeAGrams }
            val gradeB = bHarvests.sumOf { it.gradeBGrams }
            val gradeC = bHarvests.sumOf { it.gradeCGrams }
            val totalHarvest = bHarvests.sumOf { it.totalWeightGrams }
            val contamGrams = bHarvests.sumOf { it.contaminatedGrams }
            val spoiledGrams = bHarvests.sumOf { it.spoiledGrams }

            val directLinkedExp = linkedExpenses.filter { it.batchId == batch.id }.sumOf { it.amountPaise }
            val totalCost = batch.spawnCostPaise + batch.substrateCostPaise + batch.otherCostPaise + directLinkedExp
            val costPerKg = MoneyUtils.costPerKgPaise(totalCost, totalHarvest)
            val yieldPerBag = if (batch.totalBags > 0) totalHarvest / batch.totalBags else 0L
            val contaminationRate = MoneyUtils.percent(batch.contaminatedBags.toLong(), batch.totalBags.toLong())
            val estValue = (totalHarvest * defaultPricePerKgPaise) / 1000L

            BatchPerformance(
                batch = batch,
                totalHarvestGrams = totalHarvest,
                gradeAGrams = gradeA,
                gradeBGrams = gradeB,
                gradeCGrams = gradeC,
                contaminatedGrams = contamGrams,
                spoiledGrams = spoiledGrams,
                totalCostPaise = totalCost,
                costPerKgPaise = costPerKg,
                yieldPerBagGrams = yieldPerBag,
                contaminationRatePercent = contaminationRate,
                estimatedValuePaise = estValue,
            )
        }
    }

    fun reconcileMushroomStock(
        harvests: List<HarvestRecordEntity>,
        saleItems: List<SaleItemEntity>,
        activeSaleIds: Set<Long>,
        returns: List<ProductReturnEntity>,
        actualStockGrams: Long,
    ): StockReconciliationSummary {
        val harvested = harvests.sumOf { it.totalWeightGrams }
        val soldGross = saleItems.filter { it.saleId in activeSaleIds }.sumOf { it.totalWeightGrams }
        val activeCustomerReturns = returns.filter {
            it.type == ReturnType.CUSTOMER_RETURN.name &&
                (it.saleId == null || it.saleId in activeSaleIds)
        }
        val customerReturned = activeCustomerReturns.sumOf { it.quantityWeightGrams }
        val restockedReturned = activeCustomerReturns.filter { it.restockToInventory }.sumOf { it.quantityWeightGrams }
        val wastage = returns.filter {
            it.type == ReturnType.SPOILED.name || it.type == ReturnType.CONTAMINATED_PRODUCTION.name
        }.sumOf { it.quantityWeightGrams }
        val unsold = returns.filter { it.type == ReturnType.UNSOLD_MUSHROOM.name }.sumOf { it.quantityWeightGrams }

        val netSold = (soldGross - customerReturned).coerceAtLeast(0L)
        val expectedRemaining = harvested - soldGross + restockedReturned - wastage - unsold
        return StockReconciliationSummary(
            harvestedGrams = harvested,
            soldGrossGrams = soldGross,
            customerReturnedGrams = customerReturned,
            restockedReturnedGrams = restockedReturned,
            wastageAndSpoilageGrams = wastage,
            unsoldRecordedGrams = unsold,
            netSoldGrams = netSold,
            expectedRemainingGrams = expectedRemaining,
            actualStockGrams = actualStockGrams,
            varianceGrams = actualStockGrams - expectedRemaining,
        )
    }
}
