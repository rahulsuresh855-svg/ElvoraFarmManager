package com.elvora.farmmanager.data.repository

import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.SaleItemDraft
import com.elvora.farmmanager.domain.model.CustomerType
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.HarvestSession
import com.elvora.farmmanager.domain.model.InventoryCategory
import com.elvora.farmmanager.domain.model.InventoryTxType
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.model.SaleUnit

/**
 * Optional, user-triggered realistic sample dataset for exploring Elvora Farm Manager.
 * NEVER auto-loaded on fresh install — users explicitly tap "Load Sample Data" in Settings or Dashboard.
 */
object SampleDataSeeder {

    suspend fun seedDemoData(repo: FarmRepository) {
        if (repo.db.productionBatchDao().count() > 0 || repo.db.saleDao().count() > 0) return
        repo.ensureMasterData()

        val today = DateUtils.todayEpochDay()
        val product = repo.db.productDao().getByName("White Oyster Mushroom") ?: return
        val invItems = repo.db.inventoryDao().getAllItems()

        // Seed opening raw material inventory
        invItems.firstOrNull { it.category == InventoryCategory.SPAWN.name }?.let {
            repo.recordInventoryTransaction(it.id, InventoryTxType.PURCHASE_IN, 25_000L, today - 28, 14000L, "Opening spawn stock")
        }
        invItems.firstOrNull { it.category == InventoryCategory.SUBSTRATE.name }?.let {
            repo.recordInventoryTransaction(it.id, InventoryTxType.PURCHASE_IN, 220_000L, today - 28, 1200L, "Wheat straw bales")
        }
        invItems.firstOrNull { it.category == InventoryCategory.PACKAGING.name }?.let {
            repo.recordInventoryTransaction(it.id, InventoryTxType.PURCHASE_IN, 500_000L, today - 28, 350L, "100g retail trays")
        }
        invItems.firstOrNull { it.category == InventoryCategory.EMPTY_BAGS.name }?.let {
            repo.recordInventoryTransaction(it.id, InventoryTxType.PURCHASE_IN, 350_000L, today - 28, 600L, "PP grow bags")
        }

        // Customers
        val c1 = repo.saveCustomer(
            CustomerEntity(
                name = "Ramesh Nair",
                shopName = "GreenLeaf Fresh Mart",
                phone = "9845012345",
                address = "MG Road Market, Shop 14",
                customerType = CustomerType.RETAIL.name,
                creditLimitPaise = 1_500_000L,
            ),
        )
        val c2 = repo.saveCustomer(
            CustomerEntity(
                name = "Priya Deshmukh",
                shopName = "Spice Route Bistro",
                phone = "9765432109",
                address = "FC Road, Lane 3",
                customerType = CustomerType.RESTAURANT.name,
                creditLimitPaise = 2_000_000L,
            ),
        )
        val c3 = repo.saveCustomer(
            CustomerEntity(
                name = "Suresh Patel",
                shopName = "City Wholesale Veg",
                phone = "9822098765",
                address = "APMC Yard, Gate 2",
                customerType = CustomerType.WHOLESALE.name,
                creditLimitPaise = 3_000_000L,
            ),
        )
        val c4 = repo.saveCustomer(
            CustomerEntity(
                name = "Anjali Verma",
                shopName = "HealthyBasket Organics",
                phone = "9911223344",
                address = "Indiranagar 12th Main",
                customerType = CustomerType.RETAIL.name,
                creditLimitPaise = 1_000_000L,
            ),
        )

        // Production batches
        val b1 = repo.createBatch(
            productId = product.id,
            variety = "White Oyster Mushroom",
            totalBags = 120,
            spawnSource = "AgriBio Spawn Lab",
            substrateType = "Pasteurized Wheat Straw",
            spawnCostPaise = 240_000L,
            substrateCostPaise = 180_000L,
            otherCostPaise = 72_000L,
            inoculationDate = today - 42,
            expectedHarvestDate = today - 22,
            notes = "Rack A — consistent fruiting.",
            deductEmptyBagsFromInventory = true,
        )
        val b2 = repo.createBatch(
            productId = product.id,
            variety = "White Oyster Mushroom",
            totalBags = 100,
            spawnSource = "Local Co-op Spawn",
            substrateType = "Paddy Straw + 5% Bran",
            spawnCostPaise = 200_000L,
            substrateCostPaise = 150_000L,
            otherCostPaise = 60_000L,
            inoculationDate = today - 29,
            expectedHarvestDate = today - 10,
            notes = "Rack B — higher humidity test.",
            deductEmptyBagsFromInventory = true,
        )
        val b3 = repo.createBatch(
            productId = product.id,
            variety = "White Oyster Mushroom",
            totalBags = 80,
            spawnSource = "AgriBio Spawn Lab",
            substrateType = "Pasteurized Wheat Straw",
            spawnCostPaise = 160_000L,
            substrateCostPaise = 120_000L,
            otherCostPaise = 48_000L,
            inoculationDate = today - 12,
            expectedHarvestDate = today + 8,
            notes = "Dark room incubation ongoing.",
            deductEmptyBagsFromInventory = true,
        )

        // Simulate realistic contamination on B2 (triggers AI advisory!)
        repo.recordBagContaminationOrDisposal(b1, contaminatedCount = 4, disposedCount = 4, notes = "Minor green mold on corner bags")
        repo.recordBagContaminationOrDisposal(b2, contaminatedCount = 12, disposedCount = 10, notes = "Trichoderma outbreak near humidifiers")

        // Harvest records across the last 20 days
        val harvestDays = listOf(
            Triple(20L, 4800L, b1),
            Triple(18L, 5200L, b1),
            Triple(16L, 4600L, b1),
            Triple(14L, 5400L, b1),
            Triple(12L, 4200L, b1),
            Triple(10L, 5600L, b2),
            Triple(8L, 5000L, b2),
            Triple(6L, 4400L, b2),
            Triple(5L, 3800L, b2),
            Triple(4L, 3500L, b2),
            Triple(3L, 3200L, b1),
            Triple(2L, 3400L, b2),
            Triple(1L, 3600L, b2),
            Triple(0L, 4100L, b2),
        )
        harvestDays.forEachIndexed { idx, (daysAgo, totalGrams, batchId) ->
            val gA = (totalGrams * 70) / 100
            val gB = (totalGrams * 22) / 100
            val gC = totalGrams - gA - gB
            val flush = if (daysAgo > 12) 1 else if (daysAgo > 5) 2 else 3
            repo.recordHarvest(
                harvestDate = today - daysAgo,
                session = if (idx % 2 == 0) HarvestSession.MORNING.name else HarvestSession.EVENING.name,
                batchId = batchId,
                productId = product.id,
                variety = product.name,
                gradeAGrams = gA,
                gradeBGrams = gB,
                gradeCGrams = gC,
                bagsHarvested = (totalGrams / 220L).toInt().coerceAtLeast(8),
                contaminatedGrams = if (daysAgo in listOf(6L, 4L, 2L)) 450L else 100L,
                spoiledGrams = if (daysAgo in listOf(5L, 1L)) 300L else 50L,
                flushNumber = flush,
                notes = if (daysAgo == 0L) "Fresh morning pick, crisp caps." else "",
            )
        }

        // Sales transactions across last 20 days (mix of Paid, Partial, Credit)
        val salesPlan = listOf(
            listOf(18L, c1, 30.0, SaleUnit.PACK, 4000L, 120_000L, PaymentMethod.UPI),
            listOf(17L, c2, 4.0, SaleUnit.KG, 30000L, 120_000L, PaymentMethod.BANK_TRANSFER),
            listOf(15L, c3, 6.0, SaleUnit.KG, 24000L, 80_000L, PaymentMethod.CASH), // Partial!
            listOf(13L, c4, 25.0, SaleUnit.PACK, 4200L, 105_000L, PaymentMethod.UPI),
            listOf(11L, c1, 35.0, SaleUnit.PACK, 4000L, 100_000L, PaymentMethod.CASH), // Partial
            listOf(9L, c2, 5.0, SaleUnit.KG, 30000L, 0L, PaymentMethod.CREDIT), // Credit!
            listOf(7L, c3, 5.0, SaleUnit.KG, 23000L, 115_000L, PaymentMethod.CASH),
            listOf(5L, c4, 22.0, SaleUnit.PACK, 4200L, 92_400L, PaymentMethod.UPI),
            listOf(3L, c1, 28.0, SaleUnit.PACK, 4000L, 60_000L, PaymentMethod.UPI), // Partial
            listOf(2L, c2, 3.0, SaleUnit.KG, 31000L, 93_000L, PaymentMethod.BANK_TRANSFER),
            listOf(1L, c3, 4.0, SaleUnit.KG, 25000L, 50_000L, PaymentMethod.CASH), // Partial
            listOf(0L, c4, 25.0, SaleUnit.PACK, 4200L, 105_000L, PaymentMethod.UPI),
            listOf(0L, c1, 1.5, SaleUnit.KG, 30000L, 25_000L, PaymentMethod.CASH), // Partial
        )
        var lastSaleId = 0L
        for (entry in salesPlan) {
            val daysAgo = entry[0] as Long
            val custId = entry[1] as Long
            val qty = entry[2] as Double
            val unit = entry[3] as SaleUnit
            val price = entry[4] as Long
            val paid = entry[5] as Long
            val method = entry[6] as PaymentMethod
            lastSaleId = repo.createSale(
                customerId = custId,
                saleDate = today - daysAgo,
                deliveryDate = today - daysAgo,
                draftItems = listOf(
                    SaleItemDraft(
                        productId = product.id,
                        productName = product.name,
                        unit = unit.name,
                        quantity = qty,
                        packWeightGrams = product.packWeightGrams,
                        unitPricePaise = price,
                    ),
                ),
                invoiceDiscountPaise = 0L,
                paidPaise = paid,
                paymentMethod = method,
                notes = if (method == PaymentMethod.CREDIT) "Net 7 days credit" else "",
            )
        }

        // Returns & wastage entries
        repo.recordProductReturn(
            returnDate = today - 3,
            type = ReturnType.CUSTOMER_RETURN,
            saleId = lastSaleId,
            saleItemId = null,
            customerId = c3,
            batchId = b2,
            inventoryItemId = null,
            quantityWeightGrams = 400L,
            unitCountScaled = 0L,
            refundAmountPaise = 10_000L,
            restockToInventory = false,
            reason = "Slight bruising during transport",
            notes = "Credit adjusted",
        )
        repo.recordProductReturn(
            returnDate = today - 1,
            type = ReturnType.SPOILED,
            saleId = null,
            saleItemId = null,
            customerId = null,
            batchId = b2,
            inventoryItemId = null,
            quantityWeightGrams = 650L,
            unitCountScaled = 0L,
            refundAmountPaise = 0L,
            restockToInventory = false,
            reason = "High moisture overnight",
            notes = "Composted",
        )

        // Operating expenses (including rising electricity for AI advisor demo)
        val expenses = listOf(
            ExpenseEntity(expenseDate = today - 28, category = ExpenseCategory.ELECTRICITY.name, amountPaise = 180_000L, paymentMethod = PaymentMethod.UPI.name, vendorName = "State DISCOM", notes = "Previous month cooling & humidifier"),
            ExpenseEntity(expenseDate = today - 25, category = ExpenseCategory.RENT.name, amountPaise = 400_000L, paymentMethod = PaymentMethod.BANK_TRANSFER.name, vendorName = "Farm Shed Owner", notes = "Monthly shed rent"),
            ExpenseEntity(expenseDate = today - 22, category = ExpenseCategory.SPAWN.name, amountPaise = 210_000L, paymentMethod = PaymentMethod.UPI.name, vendorName = "AgriBio Labs", batchId = b1, notes = "15 kg oyster spawn"),
            ExpenseEntity(expenseDate = today - 18, category = ExpenseCategory.SUBSTRATE.name, amountPaise = 150_000L, paymentMethod = PaymentMethod.CASH.name, vendorName = "Local Straw Depot", batchId = b2, notes = "Wheat straw load"),
            ExpenseEntity(expenseDate = today - 15, category = ExpenseCategory.PACKAGING.name, amountPaise = 95_000L, paymentMethod = PaymentMethod.UPI.name, vendorName = "PackPlus", notes = "500 x 100g trays & labels"),
            ExpenseEntity(expenseDate = today - 12, category = ExpenseCategory.LABOUR.name, amountPaise = 250_000L, paymentMethod = PaymentMethod.CASH.name, vendorName = "Farm Helper Wages", notes = "Fortnight labour"),
            ExpenseEntity(expenseDate = today - 6, category = ExpenseCategory.ELECTRICITY.name, amountPaise = 265_000L, paymentMethod = PaymentMethod.UPI.name, vendorName = "State DISCOM", notes = "Mid-month billing spike (humidifier AC)"),
            ExpenseEntity(expenseDate = today - 4, category = ExpenseCategory.TRANSPORTATION.name, amountPaise = 65_000L, paymentMethod = PaymentMethod.CASH.name, vendorName = "Local Delivery Van", notes = "Fuel & delivery rounds"),
            ExpenseEntity(expenseDate = today - 2, category = ExpenseCategory.MAINTENANCE.name, amountPaise = 45_000L, paymentMethod = PaymentMethod.UPI.name, vendorName = "CoolTech Services", notes = "Nozzle replacement"),
            ExpenseEntity(expenseDate = today, category = ExpenseCategory.PACKAGING.name, amountPaise = 38_000L, paymentMethod = PaymentMethod.CASH.name, vendorName = "PackPlus", notes = "Stretch film & stickers"),
        )
        expenses.forEach { repo.saveExpense(it) }

        // Keep unused warning quiet for b3
        b3.let { }
    }
}
