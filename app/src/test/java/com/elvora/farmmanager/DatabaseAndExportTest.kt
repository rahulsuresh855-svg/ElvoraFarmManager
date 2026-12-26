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
}
