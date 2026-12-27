package com.elvora.farmmanager

import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.HarvestRecordEntity
import com.elvora.farmmanager.data.local.entity.PaymentEntity
import com.elvora.farmmanager.data.local.entity.ProductReturnEntity
import com.elvora.farmmanager.data.local.entity.SaleEntity
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.model.SaleUnit
import com.elvora.farmmanager.domain.usecase.FarmAnalyticsCalculator
import com.elvora.farmmanager.ui.components.formatAxisLabel
import com.elvora.farmmanager.ui.components.formatYAxisValue
import com.elvora.farmmanager.ui.components.sanitizeChartSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmBusinessLogicTest {

    @Test
    fun moneyUtils_formatsIndianRupeesCorrectly() {
        assertEquals("₹0", MoneyUtils.formatInr(0L))
        assertEquals("₹950", MoneyUtils.formatInr(95000L))
        assertEquals("₹12,500", MoneyUtils.formatInr(1_250_000L))
        assertEquals("₹1,24,500.50", MoneyUtils.formatInr(12_450_050L))
        assertEquals("-₹450", MoneyUtils.formatInr(-45_000L))
        assertEquals("₹1.2L", MoneyUtils.formatInrCompact(12_000_000L))
        assertEquals(30050L, MoneyUtils.parseRupeesToPaise("300.50"))
        assertEquals(12000L, MoneyUtils.multiply(4000L, 3.0))
    }

    @Test
    fun weightUtils_convertsUnitsAccurately() {
        assertEquals(1000L, WeightUtils.toGrams(1.0, SaleUnit.KG, 100L))
        assertEquals(500L, WeightUtils.toGrams(500.0, SaleUnit.GRAM, 100L))
        assertEquals(300L, WeightUtils.toGrams(3.0, SaleUnit.PACK, 100L))
        assertEquals(200L, WeightUtils.yieldPerBagGrams(2000L, 10))
        assertEquals("2.5 kg", WeightUtils.formatKg(2500L))
        assertEquals("450 g", WeightUtils.formatSmart(450L))
    }

    @Test
    fun financialSnapshot_neverCountsCreditInvoicesAsCashReceived() {
        val sales = listOf(
            SaleEntity(
                id = 1L, invoiceNumber = "INV-1", customerId = 1L, saleDate = 100L, deliveryDate = 100L,
                subtotalPaise = 100_000L, totalPaise = 100_000L, paidPaise = 100_000L,
                outstandingPaise = 0L, paymentMethod = "CASH", status = "PAID",
            ),
            SaleEntity(
                id = 2L, invoiceNumber = "INV-2", customerId = 1L, saleDate = 100L, deliveryDate = 100L,
                subtotalPaise = 150_000L, totalPaise = 150_000L, paidPaise = 0L,
                outstandingPaise = 150_000L, paymentMethod = "CREDIT", status = "CREDIT",
            ),
            SaleEntity(
                id = 3L, invoiceNumber = "INV-3", customerId = 1L, saleDate = 100L, deliveryDate = 100L,
                subtotalPaise = 80_000L, totalPaise = 80_000L, paidPaise = 30_000L,
                outstandingPaise = 50_000L, paymentMethod = "UPI", status = "PARTIAL",
            ),
        )
        val items = listOf(
            SaleItemEntity(
                id = 1L, saleId = 1L, productId = 1L, productNameSnapshot = "White Oyster",
                unit = "KG", quantity = 3.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 3000L,
                unitPricePaiseSnapshot = 33333L, lineSubtotalPaise = 100_000L, lineTotalPaise = 100_000L,
            ),
            SaleItemEntity(
                id = 2L, saleId = 2L, productId = 1L, productNameSnapshot = "White Oyster",
                unit = "KG", quantity = 5.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 5000L,
                unitPricePaiseSnapshot = 30000L, lineSubtotalPaise = 150_000L, lineTotalPaise = 150_000L,
            ),
            SaleItemEntity(
                id = 3L, saleId = 3L, productId = 1L, productNameSnapshot = "White Oyster",
                unit = "KG", quantity = 2.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 2000L,
                unitPricePaiseSnapshot = 40000L, lineSubtotalPaise = 80_000L, lineTotalPaise = 80_000L,
            ),
        )
        // ONLY actual cash collected = 100,000 + 30,000 = 130,000 (NOT 330,000!)
        val payments = listOf(
            PaymentEntity(id = 1L, saleId = 1L, customerId = 1L, paymentDate = 100L, amountPaise = 100_000L),
            PaymentEntity(id = 2L, saleId = 3L, customerId = 1L, paymentDate = 100L, amountPaise = 30_000L),
        )
        val expenses = listOf(
            ExpenseEntity(id = 1L, expenseDate = 100L, category = ExpenseCategory.SPAWN.name, amountPaise = 60_000L),
            ExpenseEntity(id = 2L, expenseDate = 100L, category = ExpenseCategory.RENT.name, amountPaise = 90_000L),
        )
        val harvests = listOf(
            HarvestRecordEntity(id = 1L, harvestDate = 100L, productId = 1L, variety = "White", gradeAGrams = 8000L, gradeBGrams = 2000L, totalWeightGrams = 10_000L, bagsHarvested = 40),
        )
        val returns = listOf(
            ProductReturnEntity(id = 1L, returnDate = 100L, type = ReturnType.CUSTOMER_RETURN.name, customerId = 1L, quantityWeightGrams = 1000L, refundAmountPaise = 30_000L),
        )

        val snap = FarmAnalyticsCalculator.computeFinancialSnapshot(sales, items, payments, expenses, harvests, returns)

        assertEquals(330_000L, snap.grossSalesPaise)
        assertEquals(30_000L, snap.customerReturnPaise)
        assertEquals(300_000L, snap.netRevenuePaise)
        assertEquals(130_000L, snap.cashCollectedPaise) // STRICT check!
        assertEquals(200_000L, snap.outstandingReceivablesPaise)
        assertEquals(150_000L, snap.netOperatingProfitPaise)
        assertEquals(9_000L, snap.soldNetGrams) // 10kg sold - 1kg returned
        assertEquals(15_000L, snap.costPerKgPaise) // ₹1,500 / 10kg = ₹150/kg
        assertTrue(snap.breakEvenKg > 0.0)
    }

    @Test
    fun customerProfitability_subtractsReturnsFromRevenueAndWeight() {
        val c = CustomerEntity(id = 1L, name = "Asha", shopName = "Fresh Shop")
        val s = listOf(
            SaleEntity(id = 1L, invoiceNumber = "I1", customerId = 1L, saleDate = 100L, deliveryDate = 100L, subtotalPaise = 100_000L, totalPaise = 100_000L, paidPaise = 60_000L, outstandingPaise = 40_000L, status = "PARTIAL"),
        )
        val items = listOf(
            SaleItemEntity(id = 1L, saleId = 1L, productId = 1L, productNameSnapshot = "White", unit = "KG", quantity = 4.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 4000L, unitPricePaiseSnapshot = 25000L, lineSubtotalPaise = 100_000L, lineTotalPaise = 100_000L),
        )
        val p = listOf(PaymentEntity(id = 1L, saleId = 1L, customerId = 1L, paymentDate = 100L, amountPaise = 60_000L))
        val r = listOf(ProductReturnEntity(id = 1L, returnDate = 100L, type = ReturnType.CUSTOMER_RETURN.name, customerId = 1L, quantityWeightGrams = 1000L, refundAmountPaise = 25_000L))

        val result = FarmAnalyticsCalculator.computeCustomerProfitability(listOf(c), s, items, p, r, farmCostPerKgPaise = 15_000L).first()
        assertEquals(75_000L, result.netRevenuePaise)
        assertEquals(3000L, result.netWeightGrams)
        assertEquals(45_000L, result.estimatedCostPaise)
        assertEquals(30_000L, result.estimatedProfitPaise)
        assertEquals(40.0, result.marginPercent, 0.1)
    }

    @Test
    fun stockReconciliation_tracksHarvestSalesReturnsWastage() {
        val harvests = listOf(HarvestRecordEntity(id = 1L, harvestDate = 1L, productId = 1L, variety = "W", totalWeightGrams = 10_000L, bagsHarvested = 20))
        val items = listOf(SaleItemEntity(id = 1L, saleId = 1L, productId = 1L, productNameSnapshot = "W", unit = "KG", quantity = 6.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 6000L, unitPricePaiseSnapshot = 30000L, lineSubtotalPaise = 180_000L, lineTotalPaise = 180_000L))
        val returns = listOf(
            ProductReturnEntity(id = 1L, returnDate = 1L, type = ReturnType.CUSTOMER_RETURN.name, quantityWeightGrams = 500L, restockToInventory = true),
            ProductReturnEntity(id = 2L, returnDate = 1L, type = ReturnType.SPOILED.name, quantityWeightGrams = 400L),
            ProductReturnEntity(id = 3L, returnDate = 1L, type = ReturnType.UNSOLD_MUSHROOM.name, quantityWeightGrams = 600L),
        )
        val rec = FarmAnalyticsCalculator.reconcileMushroomStock(harvests, items, setOf(1L), returns, actualStockGrams = 3500L)
        assertEquals(5500L, rec.netSoldGrams)
        assertEquals(3500L, rec.expectedRemainingGrams) // 10000 - 6000 + 500 - 400 - 600 = 3500
        assertEquals(0L, rec.varianceGrams)
    }

    @Test
    fun chartFormatters_neverReturnBlankOrNonFiniteOnPeriodSwitch() {
        val sixLabels = listOf("01 Dec", "06 Dec", "11 Dec", "16 Dec", "21 Dec", "26 Dec")
        assertEquals("01 Dec", formatAxisLabel(sixLabels, 0.0))
        assertEquals("26 Dec", formatAxisLabel(sixLabels, 5.0))
        // Exact crash case from switching 7-day -> 30-day (index 6 requested against 6 labels)
        val outOfBounds = formatAxisLabel(sixLabels, 6.0)
        assertFalse(outOfBounds.isBlank())
        assertEquals("-", outOfBounds)

        assertFalse(formatAxisLabel(listOf(" ", ""), 0.0).isBlank())
        assertFalse(formatAxisLabel(null, 0.0).isBlank())
        assertFalse(formatAxisLabel(sixLabels, Double.NaN).isBlank())
        assertFalse(formatAxisLabel(sixLabels, -1.0).isBlank())

        assertEquals("₹1.5k", formatYAxisValue(1500.0, "₹", ""))
        assertEquals("0 kg", formatYAxisValue(Double.NaN, "", " kg"))
        assertEquals(listOf(0.0, 0.0), sanitizeChartSeries(listOf(Double.NaN), minPoints = 2))
        assertEquals(listOf(0.0), sanitizeChartSeries(emptyList(), minPoints = 1))
    }

    @Test
    fun numericUtils_rejectNonFiniteInputsAndInvalidPackWeight() {
        val badValues = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        for (bad in badValues) {
            assertTrue(runCatching { MoneyUtils.toPaise(bad) }.isFailure)
            assertTrue(runCatching { MoneyUtils.multiply(30000L, bad) }.isFailure)
            assertTrue(runCatching { WeightUtils.kgToGrams(bad) }.isFailure)
            assertTrue(runCatching { WeightUtils.toGrams(bad, SaleUnit.KG, 100L) }.isFailure)
        }
        assertTrue(runCatching { WeightUtils.toGrams(2.0, SaleUnit.PACK, 0L) }.isFailure)

        // Safe BigDecimal boundary parsing
        assertNull(MoneyUtils.parsePositiveDecimal(""))
        assertNull(MoneyUtils.parsePositiveDecimal("0"))
        assertNull(MoneyUtils.parsePositiveDecimal("-5"))
        assertNull(MoneyUtils.parsePositiveDecimal("Infinity"))
        assertNull(MoneyUtils.parsePositiveDecimal("NaN"))
        assertNull(MoneyUtils.parsePositiveDecimal("1e309"))
        assertNull(MoneyUtils.parsePositiveDecimal("999999999999999999999999"))
        assertNull(MoneyUtils.parsePositiveDecimal("1000000.01"))
        assertEquals(0.001, MoneyUtils.parsePositiveDecimal("0.001")!!, 0.0)
        assertEquals(1250.5, MoneyUtils.parsePositiveDecimal("1,250.5")!!, 0.0)
        assertEquals(1_000_000.0, MoneyUtils.parsePositiveDecimal("1000000")!!, 0.0)

        assertEquals(1L, MoneyUtils.parseRupeesToPaise("0.01"))
        assertEquals(999_999_999L, MoneyUtils.parseRupeesToPaise("9999999.99"))
        assertNull(MoneyUtils.parseRupeesToPaise("99999999999999999999.99"))
        assertNull(MoneyUtils.parseRupeesToPaise("1e50"))
        assertNull(MoneyUtils.parseRupeesToPaise("NaN"))
        assertNull(MoneyUtils.parseRupeesToPaise("-1.00"))
    }

    @Test
    fun dateUtils_utcRoundTripIsStableAcrossTimezones() {
        val originalTz = java.util.TimeZone.getDefault()
        val epochDay = java.time.LocalDate.of(2026, 12, 26).toEpochDay()
        try {
            for (zoneId in listOf("Asia/Kolkata", "UTC", "America/New_York", "Pacific/Auckland")) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zoneId))
                val utcMillis = DateUtils.utcEpochDayToMillis(epochDay)
                val roundTripped = DateUtils.utcMillisToEpochDay(utcMillis)
                assertEquals("Failed in timezone $zoneId", epochDay, roundTripped)
            }
        } finally {
            java.util.TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun analytics_excludeCancelledSalePaymentsAndReturns() {
        val c = CustomerEntity(id = 1L, name = "Asha", shopName = "Fresh Shop")
        val sales = listOf(
            SaleEntity(id = 1L, invoiceNumber = "I1", customerId = 1L, saleDate = 100L, deliveryDate = 100L, subtotalPaise = 100_000L, totalPaise = 100_000L, paidPaise = 100_000L, outstandingPaise = 0L, status = "PAID"),
            SaleEntity(id = 2L, invoiceNumber = "I2", customerId = 1L, saleDate = 100L, deliveryDate = 100L, subtotalPaise = 50_000L, totalPaise = 50_000L, paidPaise = 20_000L, outstandingPaise = 0L, status = "CANCELLED"),
        )
        val items = listOf(
            SaleItemEntity(id = 1L, saleId = 1L, productId = 1L, productNameSnapshot = "W", unit = "KG", quantity = 4.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 4000L, unitPricePaiseSnapshot = 25000L, lineSubtotalPaise = 100_000L, lineTotalPaise = 100_000L),
            SaleItemEntity(id = 2L, saleId = 2L, productId = 1L, productNameSnapshot = "W", unit = "KG", quantity = 2.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 2000L, unitPricePaiseSnapshot = 25000L, lineSubtotalPaise = 50_000L, lineTotalPaise = 50_000L),
        )
        val payments = listOf(
            PaymentEntity(id = 1L, saleId = 1L, customerId = 1L, paymentDate = 100L, amountPaise = 100_000L),
            PaymentEntity(id = 2L, saleId = 2L, customerId = 1L, paymentDate = 100L, amountPaise = 20_000L),
        )
        val returns = listOf(
            ProductReturnEntity(id = 1L, returnDate = 100L, type = ReturnType.CUSTOMER_RETURN.name, saleId = 2L, customerId = 1L, quantityWeightGrams = 500L, refundAmountPaise = 12_500L, restockToInventory = true),
        )
        val harvests = listOf(
            HarvestRecordEntity(id = 1L, harvestDate = 100L, productId = 1L, variety = "W", totalWeightGrams = 10_000L, bagsHarvested = 20),
        )

        val cp = FarmAnalyticsCalculator.computeCustomerProfitability(listOf(c), sales, items, payments, returns, 15_000L).first()
        assertEquals(100_000L, cp.totalPaidPaise)
        assertEquals(0L, cp.returnsPaise)
        assertEquals(100_000L, cp.netRevenuePaise)

        val rec = FarmAnalyticsCalculator.reconcileMushroomStock(harvests, items, setOf(1L), returns, actualStockGrams = 6000L)
        assertEquals(0L, rec.restockedReturnedGrams)
        assertEquals(6000L, rec.expectedRemainingGrams)
        assertEquals(0L, rec.varianceGrams)

        // Cancelled-sale payment must NOT inflate cashCollectedPaise in computeFinancialSnapshot,
        // while cross-range payments/returns for active invoices remain included.
        val rangeSnap = FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = listOf(sales[0]),
            saleItems = items,
            payments = payments,
            expenses = emptyList(),
            harvests = harvests,
            returns = returns,
            allActiveReceivablesSales = sales,
        )
        assertEquals(100_000L, rangeSnap.cashCollectedPaise)
        assertEquals(0L, rangeSnap.customerReturnPaise)
        assertEquals(100_000L, rangeSnap.netRevenuePaise)

        // Cross-month active invoice (id=3) return & payment ARE preserved in range snapshot
        val activePriorSale = SaleEntity(id = 3L, invoiceNumber = "I3", customerId = 1L, saleDate = 50L, deliveryDate = 50L, subtotalPaise = 40_000L, totalPaise = 40_000L, paidPaise = 20_000L, outstandingPaise = 20_000L, status = "PARTIAL")
        val crossMonthSnap = FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = listOf(sales[0]),
            saleItems = items,
            payments = listOf(PaymentEntity(id = 9L, saleId = 3L, customerId = 1L, paymentDate = 100L, amountPaise = 20_000L)),
            expenses = emptyList(),
            harvests = harvests,
            returns = listOf(ProductReturnEntity(id = 9L, returnDate = 100L, type = ReturnType.CUSTOMER_RETURN.name, saleId = 3L, customerId = 1L, quantityWeightGrams = 500L, refundAmountPaise = 10_000L)),
            allActiveReceivablesSales = sales + activePriorSale,
        )
        assertEquals(20_000L, crossMonthSnap.cashCollectedPaise)
        assertEquals(10_000L, crossMonthSnap.customerReturnPaise)
        assertEquals(90_000L, crossMonthSnap.netRevenuePaise)
    }
}
