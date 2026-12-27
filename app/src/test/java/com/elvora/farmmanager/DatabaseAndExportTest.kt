package com.elvora.farmmanager

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.ai.AiAdvisorEngine
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.export.ExcelSheetData
import com.elvora.farmmanager.data.export.XlsxWriter
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.SaleItemDraft
import com.elvora.farmmanager.data.repository.FarmRepository
import com.elvora.farmmanager.data.repository.InsufficientStockException
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.model.SaleUnit
import com.elvora.farmmanager.ui.viewmodel.FarmDataState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DatabaseAndExportTest {

    private lateinit var db: ElvoraDatabase
    private lateinit var repo: FarmRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ElvoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FarmRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun fullFarmWorkflow_persistsAndReconcilesCorrectly() = runTest {
        repo.ensureMasterData()
        val product = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()

        // 1. Create batch & customer
        val batchId = repo.createBatch(
            productId = product.id,
            variety = product.name,
            totalBags = 50,
            spawnSource = "AgriBio",
            substrateType = "Wheat Straw",
            spawnCostPaise = 100_000L,
            substrateCostPaise = 75_000L,
            otherCostPaise = 25_000L,
            inoculationDate = today - 20,
            expectedHarvestDate = today,
            notes = "Test batch",
        )
        val customerId = repo.saveCustomer(CustomerEntity(name = "Kiran", shopName = "Kiran Veg", phone = "9999999999"))

        // 2. Selling without stock must fail when negative inventory is false
        try {
            repo.createSale(
                customerId = customerId,
                saleDate = today,
                deliveryDate = today,
                draftItems = listOf(SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 2.0, 100L, 30000L)),
                invoiceDiscountPaise = 0L,
                paidPaise = 60_000L,
                paymentMethod = PaymentMethod.CASH,
                notes = "",
            )
            fail("Expected InsufficientStockException when selling with 0 stock")
        } catch (_: InsufficientStockException) {
            // Expected!
        }

        // 3. Record harvest (5 kg total -> auto-adds to stock & flush)
        repo.recordHarvest(
            harvestDate = today,
            session = "MORNING",
            batchId = batchId,
            productId = product.id,
            variety = product.name,
            gradeAGrams = 4000L,
            gradeBGrams = 1000L,
            gradeCGrams = 0L,
            bagsHarvested = 25,
            contaminatedGrams = 200L,
            spoiledGrams = 0L,
            flushNumber = 1,
            notes = "",
        )
        val stockAfterHarvest = db.inventoryDao().getFinishedMushroomItemForProduct(product.id)!!.quantityScaled
        assertEquals(5000L, stockAfterHarvest)

        val flush1 = db.productionBatchDao().getFlush(batchId, 1)!!
        assertEquals(5000L, flush1.yieldGrams)

        // 4. Create partial payment sale (3 kg @ ₹300 = ₹900, paid ₹400, credit due ₹500)
        val saleId = repo.createSale(
            customerId = customerId,
            saleDate = today,
            deliveryDate = today,
            draftItems = listOf(SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 3.0, 100L, 30000L)),
            invoiceDiscountPaise = 0L,
            paidPaise = 40_000L,
            paymentMethod = PaymentMethod.UPI,
            notes = "Partial",
        )
        val sale = db.saleDao().getById(saleId)!!
        assertEquals(90_000L, sale.totalPaise)
        assertEquals(40_000L, sale.paidPaise)
        assertEquals(50_000L, sale.outstandingPaise)
        assertEquals("PARTIAL", sale.status)

        // Stock must now be 2 kg
        assertEquals(2000L, db.inventoryDao().getFinishedMushroomItemForProduct(product.id)!!.quantityScaled)

        // 5. Updating product price MUST NOT alter historical invoice item price!
        repo.saveProduct(product.copy(pricePerKgPaise = 45000L))
        val oldItem = db.saleDao().getItemsForSale(saleId).first()
        assertEquals(30000L, oldItem.unitPricePaiseSnapshot)

        // 6. Record subsequent payment
        repo.recordPaymentForSale(saleId, 50_000L, today, PaymentMethod.CASH, "REF1", "Settled")
        assertEquals("PAID", db.saleDao().getById(saleId)!!.status)
        assertEquals(90_000L, db.saleDao().getAllPayments().sumOf { it.amountPaise })

        // 7. Record customer return (500g restocked)
        repo.recordProductReturn(
            returnDate = today,
            type = ReturnType.CUSTOMER_RETURN,
            saleId = saleId,
            saleItemId = oldItem.id,
            customerId = customerId,
            batchId = null,
            inventoryItemId = null,
            quantityWeightGrams = 500L,
            unitCountScaled = 0L,
            refundAmountPaise = 15_000L,
            restockToInventory = true,
            reason = "Excess",
            notes = "",
        )
        assertEquals(2500L, db.inventoryDao().getFinishedMushroomItemForProduct(product.id)!!.quantityScaled)

        // 8. Backup JSON export -> clear -> restore round-trip
        val json = BackupManager.exportJson(db)
        repo.clearAllTransactionalData()
        assertEquals(0, db.saleDao().count())
        val restoredCount = BackupManager.importJson(db, json)
        assertTrue(restoredCount > 0)
        assertEquals(1, db.saleDao().count())
        assertEquals(1, db.harvestDao().getAll().size)
        assertEquals(2, db.saleDao().getAllPayments().size)
    }

    @Test
    fun xlsxWriter_createsValidOpenXmlZip() {
        val bos = ByteArrayOutputStream()
        XlsxWriter.writeWorkbook(
            listOf(
                ExcelSheetData(
                    name = "Sales Report",
                    headers = listOf("Date", "Customer & Shop", "Amount (INR)"),
                    rows = listOf(listOf("2026-12-26", "GreenLeaf <Fresh>", 1250.5)),
                ),
            ),
            bos,
        )
        val entries = mutableSetOf<String>()
        var sheetXml = ""
        ZipInputStream(ByteArrayInputStream(bos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries.add(entry.name)
                if (entry.name == "xl/worksheets/sheet1.xml") {
                    sheetXml = zis.bufferedReader().readText()
                }
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.contains("[Content_Types].xml"))
        assertTrue(entries.contains("xl/workbook.xml"))
        assertTrue(entries.contains("xl/styles.xml"))
        assertTrue(entries.contains("xl/worksheets/sheet1.xml"))
        assertTrue(sheetXml.contains("GreenLeaf &lt;Fresh&gt;"))
        assertTrue(sheetXml.contains("<v>1250.5</v>"))
    }

    @Test
    fun aiAdvisor_returnsHonestSignalsWithoutFabricating() {
        // Empty database -> honest info card only
        val emptyInsights = AiAdvisorEngine.analyzeOffline(FarmDataState())
        assertEquals(1, emptyInsights.size)
        assertEquals("no_data", emptyInsights.first().id)

        // With electricity spike -> flags critical insight
        val today = DateUtils.todayEpochDay()
        val withSpike = FarmDataState(
            expenses = listOf(
                ExpenseEntity(id = 1, expenseDate = today - 30, category = ExpenseCategory.ELECTRICITY.name, amountPaise = 100_000L),
                ExpenseEntity(id = 2, expenseDate = today, category = ExpenseCategory.ELECTRICITY.name, amountPaise = 180_000L),
            ),
        )
        val spikeInsights = AiAdvisorEngine.analyzeOffline(withSpike)
        assertTrue(spikeInsights.any { it.id == "elec_spike" })
    }

    @Test
    fun paymentAndReturnInvariants_rejectInvalidStatesAndPreventZeroCashPaidStatus() = runTest {
        repo.ensureMasterData()
        val product = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "Buyer A", phone = "9876543210"))
        val otherCustId = repo.saveCustomer(CustomerEntity(name = "Buyer B", phone = "9876543211"))

        repo.recordHarvest(
            harvestDate = today, session = "MORNING", batchId = null,
            productId = product.id, variety = product.name,
            gradeAGrams = 10_000L, gradeBGrams = 0L, gradeCGrams = 0L,
            bagsHarvested = 20, contaminatedGrams = 0L, spoiledGrams = 0L,
            flushNumber = 1, notes = "",
        )

        // Create an unpaid CREDIT invoice (2 kg @ ₹300 = ₹600)
        val creditSaleId = repo.createSale(
            customerId = custId, saleDate = today, deliveryDate = today,
            draftItems = listOf(SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 2.0, 100L, 30000L)),
            invoiceDiscountPaise = 0L, paidPaise = 0L, paymentMethod = PaymentMethod.CREDIT, notes = "",
        )
        val creditItem = db.saleDao().getItemsForSale(creditSaleId).first()

        // Overpayment must fail without modifying payments
        assertTrue(runCatching { repo.recordPaymentForSale(creditSaleId, 70_000L, today, PaymentMethod.CASH, "", "") }.isFailure)
        assertEquals(0, db.saleDao().getAllPayments().size)

        // Mismatched customer return must fail
        assertTrue(
            runCatching {
                repo.recordProductReturn(
                    today, ReturnType.CUSTOMER_RETURN, creditSaleId, creditItem.id, otherCustId,
                    null, null, 500L, 0L, 15_000L, false, "Wrong buyer", "",
                )
            }.isFailure,
        )

        // Returning more weight than sold must fail
        assertTrue(
            runCatching {
                repo.recordProductReturn(
                    today, ReturnType.CUSTOMER_RETURN, creditSaleId, creditItem.id, custId,
                    null, null, 3000L, 0L, 15_000L, false, "Too much", "",
                )
            }.isFailure,
        )

        // Full return on unpaid CREDIT invoice zeroes due WITHOUT falsely setting status = PAID
        repo.recordProductReturn(
            today, ReturnType.CUSTOMER_RETURN, creditSaleId, creditItem.id, custId,
            null, null, 2000L, 0L, 60_000L, false, "Full return", "",
        )
        val updatedCredit = db.saleDao().getById(creditSaleId)!!
        assertEquals(0L, updatedCredit.outstandingPaise)
        assertEquals(0L, updatedCredit.paidPaise)
        assertEquals("CREDIT", updatedCredit.status)

        // Payment on settled invoice must fail without inserting ₹0 row
        assertTrue(runCatching { repo.recordPaymentForSale(creditSaleId, 100L, today, PaymentMethod.CASH, "", "") }.isFailure)
        assertEquals(0, db.saleDao().getAllPayments().size)

        // Cancelling invoice rejects subsequent payment and return
        repo.cancelSale(creditSaleId)
        assertTrue(runCatching { repo.recordPaymentForSale(creditSaleId, 100L, today, PaymentMethod.CASH, "", "") }.isFailure)
        assertTrue(
            runCatching {
                repo.recordProductReturn(
                    today, ReturnType.CUSTOMER_RETURN, creditSaleId, null, custId,
                    null, null, 100L, 0L, 1000L, false, "After cancel", "",
                )
            }.isFailure,
        )
    }

    @Test
    fun repositoryValidation_rejectsNegativeValuesAndClampsBagContamination() = runTest {
        repo.ensureMasterData()
        val product = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "Valid Buyer"))

        // Negative balanced harvest weights must fail
        assertTrue(
            runCatching {
                repo.recordHarvest(
                    today, "MORNING", null, product.id, product.name,
                    -500L, 1000L, 0L, 5, 0L, 0L, 1, "",
                )
            }.isFailure,
        )

        // Flush < 1 must fail
        assertTrue(
            runCatching {
                repo.recordHarvest(
                    today, "MORNING", null, product.id, product.name,
                    500L, 0L, 0L, 5, 0L, 0L, 0, "",
                )
            }.isFailure,
        )

        // Invalid sale drafts must fail
        val badDrafts = listOf(
            SaleItemDraft(product.id, product.name, SaleUnit.KG.name, Double.POSITIVE_INFINITY, 100L, 30000L),
            SaleItemDraft(product.id, product.name, SaleUnit.KG.name, -1.0, 100L, 30000L),
            SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 1.0, 100L, -100L),
            SaleItemDraft(product.id, product.name, SaleUnit.PACK.name, 1.0, 0L, 4000L),
        )
        for (draft in badDrafts) {
            assertTrue(
                runCatching {
                    repo.createSale(custId, today, today, listOf(draft), 0L, 0L, PaymentMethod.CREDIT, "")
                }.isFailure,
            )
        }

        // Bag contamination cannot exceed totalBags
        val batchId = repo.createBatch(
            product.id, product.name, 10, "Lab", "Straw", 1000L, 1000L, 0L, today, today + 20, "",
        )
        repo.recordBagContaminationOrDisposal(batchId, contaminatedCount = 25, disposedCount = 15, notes = "Spike")
        val batch = db.productionBatchDao().getById(batchId)!!
        assertEquals(10, batch.contaminatedBags)
        assertEquals(10, batch.disposedBags)
        assertEquals(0, batch.activeBags)
        assertEquals("DISPOSED", batch.status)
    }

    @Test
    fun paymentStateTransitions_coverAllInvoiceStatesAndRejectOverpaymentAtCreation() = runTest {
        repo.ensureMasterData()
        val product = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "Transition Buyer"))

        repo.recordHarvest(
            today, "MORNING", null, product.id, product.name,
            10_000L, 0L, 0L, 20, 0L, 0L, 1, "",
        )

        // Overpayment at invoice creation must fail (no silent truncation)
        assertTrue(
            runCatching {
                repo.createSale(
                    custId, today, today,
                    listOf(SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 1.0, 100L, 30_000L)),
                    0L, 50_000L, PaymentMethod.CASH, "",
                )
            }.isFailure,
        )

        // CREDIT -> PARTIAL -> PAID
        val sale1 = repo.createSale(
            custId, today, today,
            listOf(SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 2.0, 100L, 30_000L)),
            0L, 0L, PaymentMethod.CREDIT, "",
        )
        assertEquals("CREDIT", db.saleDao().getById(sale1)!!.status)
        repo.recordPaymentForSale(sale1, 25_000L, today, PaymentMethod.UPI, "", "")
        assertEquals("PARTIAL", db.saleDao().getById(sale1)!!.status)
        assertEquals(35_000L, db.saleDao().getById(sale1)!!.outstandingPaise)
        repo.recordPaymentForSale(sale1, 35_000L, today, PaymentMethod.CASH, "", "")
        assertEquals("PAID", db.saleDao().getById(sale1)!!.status)
        assertEquals(0L, db.saleDao().getById(sale1)!!.outstandingPaise)

        // PARTIAL + remaining return -> PAID (cash was actually received)
        val sale2 = repo.createSale(
            custId, today, today,
            listOf(SaleItemDraft(product.id, product.name, SaleUnit.KG.name, 2.0, 100L, 30_000L)),
            0L, 20_000L, PaymentMethod.CASH, "",
        )
        val sale2Item = db.saleDao().getItemsForSale(sale2).first()
        assertEquals("PARTIAL", db.saleDao().getById(sale2)!!.status)
        repo.recordProductReturn(
            today, ReturnType.CUSTOMER_RETURN, sale2, sale2Item.id, custId,
            null, null, 1000L, 0L, 40_000L, true, "Half returned", "",
        )
        val afterReturn = db.saleDao().getById(sale2)!!
        assertEquals("PAID", afterReturn.status)
        assertEquals(0L, afterReturn.outstandingPaise)
        assertEquals(20_000L, afterReturn.paidPaise)

        // Negative monetary inputs on customer / inventory / expense must fail
        assertTrue(runCatching { repo.saveCustomer(CustomerEntity(name = "Bad", creditLimitPaise = -100L)) }.isFailure)
        assertTrue(
            runCatching {
                repo.saveInventoryItem(
                    com.elvora.farmmanager.data.local.entity.InventoryItemEntity(
                        sku = "BAD-1", name = "Bad", category = "OTHER", unit = "KG", unitCostPaise = -1L,
                    ),
                )
            }.isFailure,
        )
        assertTrue(runCatching { repo.saveExpense(ExpenseEntity(expenseDate = today, category = "OTHER", amountPaise = 0L)) }.isFailure)
    }

    @Test
    fun sampleDataSeeder_succeedsUnderStrictFinancialInvariants() = runTest {
        repo.loadSampleDemoData()
        assertTrue(db.productionBatchDao().count() == 3)
        assertTrue(db.saleDao().count() == 13)
        assertEquals(2, db.productReturnDao().getAll().size)
    }
}
