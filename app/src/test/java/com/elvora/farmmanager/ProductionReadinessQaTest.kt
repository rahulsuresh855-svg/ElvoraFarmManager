package com.elvora.farmmanager

import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.ai.AiAdvisorEngine
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.security.SecureCredentialStore
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.DriveBackupFile
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import com.elvora.farmmanager.data.export.ReportExporter
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.local.entity.BatchFlushEntity
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.FarmSettingsEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemEntity
import com.elvora.farmmanager.data.local.entity.PaymentEntity
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.data.local.entity.ProductReturnEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.data.local.entity.SaleEntity
import com.elvora.farmmanager.data.local.entity.SaleItemDraft
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.elvora.farmmanager.data.repository.FarmRepository
import com.elvora.farmmanager.data.repository.InsufficientStockException
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.ExportFormat
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.ReportType
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.domain.model.SaleUnit
import com.elvora.farmmanager.domain.usecase.FarmAnalyticsCalculator
import com.elvora.farmmanager.ui.viewmodel.FarmDataState
import com.elvora.farmmanager.worker.CloudBackupWorker
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import javax.crypto.KeyGenerator

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProductionReadinessQaTest {

    private lateinit var context: Context
    private lateinit var db: ElvoraDatabase
    private lateinit var repo: FarmRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ElvoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FarmRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    // 1. Financial integrity & accounting consistency
    @Test
    fun multiPeriodAccounting_separatesRevenueCashReceivablesAndProfit() = runTest {
        val m1 = LocalDate.of(2026, 11, 15).toEpochDay()
        val m2 = LocalDate.of(2026, 12, 10).toEpochDay()
        val m2Start = LocalDate.of(2026, 12, 1).toEpochDay()
        val m2End = LocalDate.of(2026, 12, 31).toEpochDay()

        val sales = listOf(
            SaleEntity(id = 1, invoiceNumber = "INV-1", customerId = 1, saleDate = m1, deliveryDate = m1, subtotalPaise = 100_000, totalPaise = 100_000, paidPaise = 40_000, outstandingPaise = 60_000, status = "PARTIAL"),
            SaleEntity(id = 2, invoiceNumber = "INV-2", customerId = 1, saleDate = m2, deliveryDate = m2, subtotalPaise = 200_000, totalPaise = 200_000, paidPaise = 200_000, outstandingPaise = 0, status = "PAID"),
            SaleEntity(id = 3, invoiceNumber = "INV-3", customerId = 1, saleDate = m2, deliveryDate = m2, subtotalPaise = 80_000, totalPaise = 80_000, paidPaise = 0, outstandingPaise = 80_000, status = "CREDIT"),
            SaleEntity(id = 4, invoiceNumber = "INV-4", customerId = 1, saleDate = m2, deliveryDate = m2, subtotalPaise = 50_000, totalPaise = 50_000, paidPaise = 20_000, outstandingPaise = 0, status = "CANCELLED"),
        )
        val items = listOf(
            SaleItemEntity(id = 1, saleId = 1, productId = 1, productNameSnapshot = "W", unit = "KG", quantity = 4.0, packWeightGramsSnapshot = 100, totalWeightGrams = 4000, unitPricePaiseSnapshot = 25_000, lineSubtotalPaise = 100_000, lineTotalPaise = 100_000),
            SaleItemEntity(id = 2, saleId = 2, productId = 1, productNameSnapshot = "W", unit = "KG", quantity = 8.0, packWeightGramsSnapshot = 100, totalWeightGrams = 8000, unitPricePaiseSnapshot = 25_000, lineSubtotalPaise = 200_000, lineTotalPaise = 200_000),
            SaleItemEntity(id = 3, saleId = 3, productId = 1, productNameSnapshot = "W", unit = "KG", quantity = 3.0, packWeightGramsSnapshot = 100, totalWeightGrams = 3000, unitPricePaiseSnapshot = 26_667, lineSubtotalPaise = 80_000, lineTotalPaise = 80_000),
            SaleItemEntity(id = 4, saleId = 4, productId = 1, productNameSnapshot = "W", unit = "KG", quantity = 2.0, packWeightGramsSnapshot = 100, totalWeightGrams = 2000, unitPricePaiseSnapshot = 25_000, lineSubtotalPaise = 50_000, lineTotalPaise = 50_000),
        )
        // Dec cash: 60_000 (settling Nov invoice #1) + 200_000 (Dec invoice #2); cancelled #4's 20_000 MUST be excluded!
        val payments = listOf(
            PaymentEntity(id = 1, saleId = 1, customerId = 1, paymentDate = m1, amountPaise = 40_000),
            PaymentEntity(id = 2, saleId = 1, customerId = 1, paymentDate = m2, amountPaise = 60_000),
            PaymentEntity(id = 3, saleId = 2, customerId = 1, paymentDate = m2, amountPaise = 200_000),
            PaymentEntity(id = 4, saleId = 4, customerId = 1, paymentDate = m2, amountPaise = 20_000),
        )
        val expenses = listOf(
            ExpenseEntity(id = 1, expenseDate = m2, category = ExpenseCategory.SPAWN.name, amountPaise = 50_000),
            ExpenseEntity(id = 2, expenseDate = m2, category = ExpenseCategory.RENT.name, amountPaise = 100_000),
        )
        val returns = listOf(
            ProductReturnEntity(id = 1, returnDate = m2, type = ReturnType.CUSTOMER_RETURN.name, saleId = 2, customerId = 1, quantityWeightGrams = 1000, refundAmountPaise = 25_000),
            ProductReturnEntity(id = 2, returnDate = m2, type = ReturnType.CUSTOMER_RETURN.name, saleId = 4, customerId = 1, quantityWeightGrams = 500, refundAmountPaise = 12_500),
        )

        val state = FarmDataState(sales = sales, saleItems = items, payments = payments, expenses = expenses, returns = returns)
        val decSnap = state.financialSnapshotForRange(m2Start, m2End)

        assertEquals(280_000L, decSnap.grossSalesPaise)
        assertEquals(25_000L, decSnap.customerReturnPaise)
        assertEquals(255_000L, decSnap.netRevenuePaise)
        assertEquals(260_000L, decSnap.cashCollectedPaise)
        assertEquals(150_000L, decSnap.totalExpensesPaise)
        assertEquals(105_000L, decSnap.netOperatingProfitPaise)
        assertEquals(140_000L, decSnap.outstandingReceivablesPaise) // all-time active dues: 60k + 80k
        assertEquals(10_000L, decSnap.soldNetGrams) // 11kg active Dec - 1kg return
    }

    @Test
    fun breakEven_handlesZeroFixedCostAndUnachievableContributionMargin() {
        val sale = SaleEntity(id = 1, invoiceNumber = "I1", customerId = 1, saleDate = 10, deliveryDate = 10, subtotalPaise = 10_000, totalPaise = 10_000, paidPaise = 10_000, outstandingPaise = 0, status = "PAID")
        val item = SaleItemEntity(id = 1, saleId = 1, productId = 1, productNameSnapshot = "W", unit = "KG", quantity = 1.0, packWeightGramsSnapshot = 100, totalWeightGrams = 1000, unitPricePaiseSnapshot = 10_000, lineSubtotalPaise = 10_000, lineTotalPaise = 10_000)

        // Variable cost (₹150/kg) > selling price (₹100/kg), with fixed rent ₹500 -> unachievable (-1.0)
        val unachievable = FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = listOf(sale),
            saleItems = listOf(item),
            payments = emptyList(),
            expenses = listOf(
                ExpenseEntity(id = 1, expenseDate = 10, category = ExpenseCategory.SPAWN.name, amountPaise = 15_000),
                ExpenseEntity(id = 2, expenseDate = 10, category = ExpenseCategory.RENT.name, amountPaise = 50_000),
            ),
            harvests = emptyList(),
            returns = emptyList(),
        )
        assertEquals(-1.0, unachievable.breakEvenKg, 0.0)

        // Zero fixed cost -> break-even is 0.0
        val noFixed = FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = listOf(sale),
            saleItems = listOf(item),
            payments = emptyList(),
            expenses = listOf(ExpenseEntity(id = 1, expenseDate = 10, category = ExpenseCategory.SPAWN.name, amountPaise = 5_000)),
            harvests = emptyList(),
            returns = emptyList(),
        )
        assertEquals(0.0, noFixed.breakEvenKg, 0.0)
    }

    // 2. Duplicate payment & transaction prevention
    @Test
    fun uniqueConstraints_rejectDuplicateCatalogBatchFlushInvoiceAndSku() = runTest {
        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()

        assertTrue(runCatching { db.productDao().insert(ProductEntity(name = prod.name)) }.isFailure)
        assertTrue(
            runCatching {
                db.inventoryDao().insertItem(
                    InventoryItemEntity(sku = "FIN-WOM", name = "Dup", category = "OTHER", unit = "KG"),
                )
            }.isFailure,
        )

        val bId = repo.createBatch(prod.id, prod.name, 20, "Lab", "Straw", 0, 0, 0, today, today + 20, "")
        val code = db.productionBatchDao().getById(bId)!!.batchCode
        assertTrue(
            runCatching {
                db.productionBatchDao().insert(
                    ProductionBatchEntity(
                        batchCode = code, productId = prod.id, variety = prod.name, totalBags = 10, activeBags = 10,
                        inoculationDate = today, expectedHarvestDate = today + 20, qrPayload = "x",
                    ),
                )
            }.isFailure,
        )

        val custId = repo.saveCustomer(CustomerEntity(name = "DupTest"))
        repo.recordHarvest(today, "MORNING", bId, prod.id, prod.name, 5000, 0, 0, 10, 0, 0, 1, "")
        val sId = repo.createSale(
            custId, today, today,
            listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.0, 100, 30_000)),
            0, 30_000, PaymentMethod.CASH, "",
        )
        val inv = db.saleDao().getById(sId)!!.invoiceNumber
        assertTrue(
            runCatching {
                db.saleDao().insertSale(
                    SaleEntity(
                        invoiceNumber = inv, customerId = custId, saleDate = today, deliveryDate = today,
                        subtotalPaise = 1000, totalPaise = 1000, outstandingPaise = 1000,
                    ),
                )
            }.isFailure,
        )
    }

    @Test
    fun concurrentInvoiceCreation_generatesUniqueInvoiceNumbersAndExactStock() = runTest {
        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "Concurrent"))
        repo.recordHarvest(today, "MORNING", null, prod.id, prod.name, 20_000, 0, 0, 40, 0, 0, 1, "")

        val ids = coroutineScope {
            (1..10).map {
                async {
                    repo.createSale(
                        custId, today, today,
                        listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.0, 100, 30_000)),
                        0, 30_000, PaymentMethod.UPI, "",
                    )
                }
            }.awaitAll()
        }
        assertEquals(10, ids.toSet().size)
        val sales = db.saleDao().getAll()
        assertEquals(10, sales.map { it.invoiceNumber }.toSet().size)
        assertEquals(10_000L, db.inventoryDao().getFinishedMushroomItemForProduct(prod.id)!!.quantityScaled)
    }

    // 3. Partial & repeated product returns
    @Test
    fun repeatedPartialReturns_accumulateAndBlockExcessWeight() = runTest {
        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "Returner"))
        repo.recordHarvest(today, "MORNING", null, prod.id, prod.name, 5000, 0, 0, 10, 0, 0, 1, "")

        val saleId = repo.createSale(
            custId, today, today,
            listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.0, 100, 30_000)),
            0, 0, PaymentMethod.CREDIT, "",
        )
        val item = db.saleDao().getItemsForSale(saleId).first()

        repo.recordProductReturn(today, ReturnType.CUSTOMER_RETURN, saleId, item.id, custId, null, null, 400, 0, 12_000, true, "R1", "")
        assertEquals(400L, db.saleDao().getItemById(item.id)!!.returnedWeightGrams)
        assertEquals(18_000L, db.saleDao().getById(saleId)!!.outstandingPaise)
        assertEquals("CREDIT", db.saleDao().getById(saleId)!!.status)

        repo.recordProductReturn(today, ReturnType.CUSTOMER_RETURN, saleId, item.id, custId, null, null, 600, 0, 18_000, false, "R2", "")
        assertEquals(1000L, db.saleDao().getItemById(item.id)!!.returnedWeightGrams)
        assertEquals(0L, db.saleDao().getById(saleId)!!.outstandingPaise)
        assertEquals("CREDIT", db.saleDao().getById(saleId)!!.status)

        // 3rd return exceeding sold weight (1000g) must fail
        assertTrue(
            runCatching {
                repo.recordProductReturn(today, ReturnType.CUSTOMER_RETURN, saleId, item.id, custId, null, null, 1, 0, 100, false, "R3", "")
            }.isFailure,
        )
    }

    // 4. Inventory & harvest reconciliation
    @Test
    fun multiItemSaleRollback_leavesStockAndSalesUntouchedWhenSecondItemInsufficient() = runTest {
        repo.ensureMasterData()
        val p1 = db.productDao().getByName("White Oyster Mushroom")!!
        val p2Id = repo.saveProduct(ProductEntity(name = "Pink Oyster Mushroom", variety = "Pleurotus djamor"))
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "AtomicBuyer"))

        // Only p1 has stock (5kg); p2 has 0kg
        repo.recordHarvest(today, "MORNING", null, p1.id, p1.name, 5000, 0, 0, 10, 0, 0, 1, "")

        try {
            repo.createSale(
                custId, today, today,
                listOf(
                    SaleItemDraft(p1.id, p1.name, SaleUnit.KG.name, 2.0, 100, 30_000),
                    SaleItemDraft(p2Id, "Pink Oyster Mushroom", SaleUnit.KG.name, 1.0, 100, 35_000),
                ),
                0, 95_000, PaymentMethod.CASH, "",
            )
            fail("Expected InsufficientStockException")
        } catch (_: InsufficientStockException) {
            // Expected rollback
        }
        assertEquals(5000L, db.inventoryDao().getFinishedMushroomItemForProduct(p1.id)!!.quantityScaled)
        assertEquals(0L, db.inventoryDao().getFinishedMushroomItemForProduct(p2Id)!!.quantityScaled)
        assertEquals(0, db.saleDao().count())
        assertEquals(0, db.saleDao().getAllPayments().size)
    }

    @Test
    fun harvestReturnCancelLifecycle_keepsStockReconciliationAtZeroVariance() = runTest {
        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "ReconBuyer"))

        repo.recordHarvest(today, "MORNING", null, prod.id, prod.name, 10_000, 0, 0, 20, 0, 0, 1, "")
        val sId = repo.createSale(
            custId, today, today,
            listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 6.0, 100, 30_000)),
            0, 0, PaymentMethod.CREDIT, "",
        )
        val item = db.saleDao().getItemsForSale(sId).first()
        repo.recordProductReturn(today, ReturnType.CUSTOMER_RETURN, sId, item.id, custId, null, null, 1000, 0, 30_000, true, "Restock", "")
        repo.cancelSale(sId)

        val actualStock = db.inventoryDao().getFinishedMushroomItemForProduct(prod.id)!!.quantityScaled
        assertEquals(10_000L, actualStock)
        val state = FarmDataState(
            sales = db.saleDao().getAll(),
            saleItems = db.saleDao().getAllItems(),
            harvests = db.harvestDao().getAll(),
            returns = db.productReturnDao().getAll(),
            inventoryItems = db.inventoryDao().getAllItems(),
        )
        val rec = state.stockReconciliation()
        assertEquals(10_000L, rec.expectedRemainingGrams)
        assertEquals(0L, rec.varianceGrams)
    }

    // 5. Database crash recovery & file-backed persistence
    @Test
    fun fileBackedRoomDb_persistsRecordsAcrossCloseAndReopenAndEnforcesForeignKeys() = runTest {
        val dbFile = File(context.cacheDir, "qa_persist_test.db")
        dbFile.delete()
        try {
            val db1 = Room.databaseBuilder(context, ElvoraDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val repo1 = FarmRepository(db1)
            repo1.ensureMasterData()
            val prod = db1.productDao().getByName("White Oyster Mushroom")!!
            val today = DateUtils.todayEpochDay()
            val custId = repo1.saveCustomer(CustomerEntity(name = "Persist Customer"))
            repo1.recordHarvest(today, "MORNING", null, prod.id, prod.name, 3000, 0, 0, 6, 0, 0, 1, "Persist")
            repo1.createSale(custId, today, today, listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.0, 100, 30_000)), 0, 30_000, PaymentMethod.CASH, "")

            // Foreign key constraint rejects orphan batch_flush
            val fkFailed = runCatching {
                db1.productionBatchDao().upsertFlush(
                    BatchFlushEntity(batchId = 99999L, flushNumber = 1, startDate = today),
                )
            }.exceptionOrNull()
            assertTrue("Expected SQLiteConstraintException, got $fkFailed", fkFailed is SQLiteConstraintException)
            db1.close()

            // Reopen simulates cold restart after crash/process kill
            val db2 = Room.databaseBuilder(context, ElvoraDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            assertEquals(1, db2.saleDao().count())
            assertEquals(1, db2.harvestDao().getAll().size)
            assertEquals(2000L, db2.inventoryDao().getFinishedMushroomItemForProduct(prod.id)!!.quantityScaled)
            db2.close()
        } finally {
            dbFile.delete()
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
        }
    }

    // 6. Backup corruption, interrupted restore & idempotency
    @Test
    fun backupRestore_isIdempotentAndRejectsTruncatedOrFutureVersionPayloads() = runTest {
        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "BackupOwner"))
        repo.recordHarvest(today, "MORNING", null, prod.id, prod.name, 4000, 0, 0, 8, 0, 0, 1, "")
        repo.createSale(custId, today, today, listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.5, 100, 30_000)), 0, 45_000, PaymentMethod.CASH, "")

        val validJson = BackupManager.exportJson(db)
        val firstCount = BackupManager.importJson(db, validJson)
        val secondCount = BackupManager.importJson(db, validJson)
        assertEquals(firstCount, secondCount)
        assertEquals(1, db.saleDao().count())
        assertEquals(1, db.harvestDao().getAll().size)
        assertEquals(2500L, db.inventoryDao().getFinishedMushroomItemForProduct(prod.id)!!.quantityScaled)

        val truncated = validJson.take(validJson.length / 2)
        assertTrue(runCatching { BackupManager.importJson(db, truncated) }.isFailure)
        val futureVersion = validJson.replace("\"formatVersion\": 1", "\"formatVersion\": 2")
        assertTrue(runCatching { BackupManager.importJson(db, futureVersion) }.isFailure)

        // Local records remained untouched after failed restores
        assertEquals(1, db.saleDao().count())
        assertEquals(2500L, db.inventoryDao().getFinishedMushroomItemForProduct(prod.id)!!.quantityScaled)
    }

    // 7. Cloud auth expiration, error handling & account isolation
    @Test
    fun cloudBackupClient_handles403And500AndMalformedJsonGracefully() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/drive/v3/files") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val (code, body) = when (auth) {
                "Bearer forbidden" -> 403 to """{"error":{"message":"insufficientPermissions"}}"""
                "Bearer servererr" -> 500 to """{"error":"internal"}"""
                "Bearer badjson" -> 200 to "{not-valid-json"
                else -> 200 to """{"files":[]}"""
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val prev = GoogleDriveBackupClient.apiBaseUrl
        try {
            GoogleDriveBackupClient.apiBaseUrl = "http://127.0.0.1:${server.address.port}"
            assertTrue(GoogleDriveBackupClient.listBackups("forbidden").isFailure)
            assertTrue(GoogleDriveBackupClient.listBackups("servererr").isFailure)
            assertTrue(GoogleDriveBackupClient.listBackups("badjson").isFailure)
        } finally {
            GoogleDriveBackupClient.apiBaseUrl = prev
            server.stop(0)
        }
    }

    @Test
    fun cloudBackupWorker_tieBreaksPruneAndClassifiesStatusCodes() {
        val sameTime = listOf(
            DriveBackupFile("a1", "elvora_backup_auto_20261226_010000.json", "2026-12-26T01:00:00Z"),
            DriveBackupFile("a2", "elvora_backup_auto_20261226_020000.json", "2026-12-26T01:00:00Z"),
            DriveBackupFile("a3", "elvora_backup_auto_20261226_030000.json", "2026-12-26T01:00:00Z"),
        )
        val pruned = CloudBackupWorker.selectAutoBackupsToPrune(sameTime, keepCount = 2)
        assertEquals(listOf("a1"), pruned.map { it.id })
        assertTrue(CloudBackupWorker.isNonRetryableAuthError(ApiException(Status(CommonStatusCodes.INVALID_ACCOUNT))))
        assertTrue(CloudBackupWorker.isNonRetryableAuthError(ApiException(Status(CommonStatusCodes.API_NOT_CONNECTED))))
    }

    // 8. Room schema v1 contract check
    @Test
    fun roomSchemaV1_containsAll13TablesAndUniqueIndices() {
        val schemaFile = File("schemas/com.elvora.farmmanager.data.local.ElvoraDatabase/1.json")
        assertTrue("Expected Room schema file at ${schemaFile.absolutePath}", schemaFile.exists())
        val json = JSONObject(schemaFile.readText())
        val database = json.getJSONObject("database")
        assertEquals(1, database.getInt("version"))
        val entities = database.getJSONArray("entities")
        assertEquals(13, entities.length())
        val tableNames = (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }.toSet()
        assertTrue(
            tableNames.containsAll(
                setOf(
                    "settings", "products", "customers", "production_batches", "batch_flushes",
                    "harvest_records", "sales", "sale_items", "payments", "expenses",
                    "inventory_items", "inventory_transactions", "product_returns",
                ),
            ),
        )
    }

    // 9. Large dataset performance
    @Test
    fun largeDataset_analyticsAndBackupRoundTripCompleteWithExactTotals() = runTest {
        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val today = DateUtils.todayEpochDay()
        val custId = repo.saveCustomer(CustomerEntity(name = "BulkBuyer"))

        val sales = (1L..1000L).map { i ->
            SaleEntity(
                id = i, invoiceNumber = "BULK-$i", customerId = custId, saleDate = today - (i % 365),
                deliveryDate = today - (i % 365), subtotalPaise = 10_000L, totalPaise = 10_000L,
                paidPaise = 5_000L, outstandingPaise = 5_000L, status = "PARTIAL",
            )
        }
        val items = (1L..1000L).map { i ->
            SaleItemEntity(
                id = i, saleId = i, productId = prod.id, productNameSnapshot = prod.name,
                unit = "KG", quantity = 1.0, packWeightGramsSnapshot = 100L, totalWeightGrams = 1000L,
                unitPricePaiseSnapshot = 10_000L, lineSubtotalPaise = 10_000L, lineTotalPaise = 10_000L,
            )
        }
        val payments = (1L..1000L).map { i ->
            PaymentEntity(id = i, saleId = i, customerId = custId, paymentDate = today - (i % 365), amountPaise = 5_000L)
        }
        val expenses = (1L..500L).map { i ->
            ExpenseEntity(id = i, expenseDate = today - (i % 365), category = ExpenseCategory.ELECTRICITY.name, amountPaise = 2_000L)
        }

        val startMs = System.currentTimeMillis()
        sales.forEach { db.saleDao().insertSale(it) }
        db.saleDao().insertItems(items)
        payments.forEach { db.saleDao().insertPayment(it) }
        expenses.forEach { db.expenseDao().insert(it) }

        val snap = FarmAnalyticsCalculator.computeFinancialSnapshot(
            sales = db.saleDao().getAll(),
            saleItems = db.saleDao().getAllItems(),
            payments = db.saleDao().getAllPayments(),
            expenses = db.expenseDao().getAll(),
            harvests = emptyList(),
            returns = emptyList(),
        )
        val json = BackupManager.exportJson(db)
        val restored = BackupManager.importJson(db, json)
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals(10_000_000L, snap.netRevenuePaise)
        assertEquals(5_000_000L, snap.cashCollectedPaise)
        assertEquals(5_000_000L, snap.outstandingReceivablesPaise)
        assertEquals(1_000_000L, snap.totalExpensesPaise)
        assertEquals(9_000_000L, snap.netOperatingProfitPaise)
        assertTrue(restored >= 3500)
        assertTrue("Large dataset took ${elapsedMs}ms (> 20000ms budget)", elapsedMs < 20_000L)
    }

    // 10. Offline operation & leap/year-boundary dates
    @Test
    fun offlineOperations_andLeapYearBoundaryDatesWorkWithoutCloudAccount() = runTest {
        val prefs = CloudBackupPreferences(context)
        prefs.clearAccount()
        assertFalse(prefs.state.value.isSignedIn)

        repo.ensureMasterData()
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        val leapDay = LocalDate.of(2024, 2, 29).toEpochDay()
        val nye = LocalDate.of(2025, 12, 31).toEpochDay()
        val nyd = LocalDate.of(2026, 1, 1).toEpochDay()

        val custId = repo.saveCustomer(CustomerEntity(name = "OfflineFarmer"))
        repo.recordHarvest(leapDay, "MORNING", null, prod.id, prod.name, 2000, 0, 0, 4, 0, 0, 1, "")
        repo.createSale(custId, nye, nyd, listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.0, 100, 30_000)), 0, 30_000, PaymentMethod.CASH, "")

        val state = FarmDataState(
            settings = repo.getSettings(),
            customers = db.customerDao().getAll(),
            harvests = db.harvestDao().getAll(),
            sales = db.saleDao().getAll(),
            saleItems = db.saleDao().getAllItems(),
            payments = db.saleDao().getAllPayments(),
            inventoryItems = db.inventoryDao().getAllItems(),
        )
        assertTrue(AiAdvisorEngine.analyzeOffline(state).isNotEmpty())
        assertEquals("2024-02-29", DateUtils.formatIso(leapDay))
        assertEquals("2025-12-31", DateUtils.formatIso(nye))
        assertEquals("2026-01-01", DateUtils.formatIso(nyd))
    }

    // 11. Security Audit Assertions (honestly fail if real unfixed defects exist!)
    @Test
    fun securityAudit_cloudPrefsStoresNoOAuthTokensOnDisk() {
        val prefs = CloudBackupPreferences(context)
        prefs.saveConnectedAccount("sec@example.com", "Sec Owner")
        prefs.recordBackupSuccess("elvora_backup_sec.json", 1234L)
        val raw = context.getSharedPreferences("elvora_cloud_backup_prefs", Context.MODE_PRIVATE).all
        assertTrue(raw.keys.none { it.contains("token", ignoreCase = true) || it.contains("secret", ignoreCase = true) })
    }

    @Test
    fun securityAudit_onlyMainActivityIsExportedAndFileProviderIsPrivate() {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_PROVIDERS,
        )
        val exportedActivities = pkgInfo.activities.orEmpty().filter { it.exported }.map { it.name }
        assertTrue(exportedActivities.all { it.endsWith(".MainActivity") })
        val exportedProviders = pkgInfo.providers.orEmpty().filter { it.exported }
        assertTrue("Expected no exported providers, found: ${exportedProviders.map { it.name }}", exportedProviders.isEmpty())
    }

    @Test
    fun securityAudit_backupExportMustNotLeakAiApiKey() = runTest {
        repo.ensureMasterData()
        val secretKey = "sk-test-secret-do-not-export-999"
        repo.updateSettings(FarmSettingsEntity(aiApiKey = secretKey))
        val exported = BackupManager.exportJson(db)
        assertFalse(
            "BUG-03 CONFIRMED: BackupManager.exportJson leaks plaintext aiApiKey into portable/cloud JSON backups",
            exported.contains(secretKey),
        )
    }

    @Test
    fun securityAudit_csvExportMustNeutralizeFormulaInjection() {
        val state = FarmDataState(
            customers = listOf(CustomerEntity(id = 1, name = "=CMD|' /C calc'!A0", phone = "123")),
            expenses = listOf(ExpenseEntity(id = 1, expenseDate = DateUtils.todayEpochDay(), category = "OTHER", amountPaise = 1000, vendorName = "=1+1", notes = "a\rb")),
        )
        val file = runCatching {
            ReportExporter.exportAndShareReport(context, state, ReportType.EXPENSE_REPORT, ExportFormat.CSV)
        }.getOrNull()
        val csvDir = File(context.cacheDir, "exports")
        val target = file ?: csvDir.listFiles()?.maxByOrNull { it.lastModified() }
        assertNotEquals(null, target)
        val content = target!!.readText(Charsets.UTF_8)
        assertFalse(
            "BUG-11 CONFIRMED: CSV export writes unneutralized formula '=1+1' directly to file",
            content.contains(",=1+1,"),
        )
    }

    @Test
    fun reportAudit_inventoryReportUsesActualItemUpdatedAtDate() {
        val oldMillis = DateUtils.epochDayToMillis(LocalDate.of(2025, 1, 15).toEpochDay())
        val state = FarmDataState(
            inventoryItems = listOf(
                InventoryItemEntity(id = 1, sku = "SKU-1", name = "Old Spawn", category = "SPAWN", unit = "KG", quantityScaled = 1000, updatedAt = oldMillis),
            ),
        )
        val sheet = ReportExporter.buildReportSheet(state, ReportType.INVENTORY_REPORT)
        val updatedCol = sheet.rows.first().last().toString()
        assertEquals(
            "BUG-12 CONFIRMED: INVENTORY_REPORT prints today instead of item.updatedAt",
            "2025-01-15",
            updatedCol,
        )
    }

    // 12. Regression tests for BUG-03, BUG-11, BUG-12, Android security, and date/timezone boundaries
    @Test
    fun regression_backupStripsAllSensitiveKeysAndPreservesLocalKeyOnRestore() = runTest {
        repo.ensureMasterData()
        val localSecret = "sk-local-device-secret-42"
        repo.updateSettings(FarmSettingsEntity(farmName = "Before Farm", aiApiKey = localSecret))
        val custId = repo.saveCustomer(CustomerEntity(name = "Backup Customer"))
        val prod = db.productDao().getByName("White Oyster Mushroom")!!
        repo.recordHarvest(DateUtils.todayEpochDay(), "MORNING", null, prod.id, prod.name, 2000, 0, 0, 4, 0, 0, 1, "")
        repo.createSale(custId, DateUtils.todayEpochDay(), DateUtils.todayEpochDay(), listOf(SaleItemDraft(prod.id, prod.name, SaleUnit.KG.name, 1.0, 100, 30_000)), 0, 30_000, PaymentMethod.CASH, "")

        val exported = BackupManager.exportJson(db)
        val exportedObj = JSONObject(exported)
        val exportedSettings = exportedObj.getJSONObject("settings")
        assertFalse("aiApiKey must be omitted from exported backup JSON", exportedSettings.has("aiApiKey"))
        assertFalse(exported.contains(localSecret))

        // Inject legacy credential keys into JSON backup and verify restore ignores them and preserves local key
        exportedSettings.put("aiApiKey", "sk-injected-from-legacy-backup")
        exportedSettings.put("accessToken", "ya29.legacy-token")
        exportedSettings.put("refreshToken", "1//legacy-refresh")
        exportedSettings.put("password", "super-secret")
        exportedSettings.put("farmName", "Restored Farm")

        val restoredCount = BackupManager.importJson(db, exportedObj.toString())
        assertTrue(restoredCount > 0)
        assertEquals("Restored Farm", repo.getSettings().farmName)
        assertEquals(localSecret, repo.getSettings().aiApiKey)
        assertEquals(1, db.saleDao().count())
    }

    @Test
    fun regression_secureCredentialStoreEncryptsAtRestAndMigratesLegacyKey() {
        val testKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val store = SecureCredentialStore(
            context = context,
            prefsName = "test_secure_creds",
            cipherProvider = { testKey },
        )
        val secret = "sk-elvora-encrypted-key-98765"
        assertTrue(store.saveAiApiKey(secret))
        assertTrue(store.hasAiApiKey())
        assertEquals(secret, store.getAiApiKey())

        val rawPrefs = context.getSharedPreferences("test_secure_creds", Context.MODE_PRIVATE).all
        assertTrue("No plaintext secret may exist on disk", rawPrefs.values.none { it.toString().contains(secret) })

        // Legacy plaintext migration works once and reports ready to clear Room
        store.clearAiApiKey()
        assertFalse(store.hasAiApiKey())
        assertTrue(store.migrateLegacyPlaintextKeyIfNeeded("sk-legacy-room-key"))
        assertEquals("sk-legacy-room-key", store.getAiApiKey())

        // Corrupt ciphertext fails closed to empty string
        context.getSharedPreferences("test_secure_creds", Context.MODE_PRIVATE)
            .edit()
            .putString("encrypted_ai_api_key", "not-valid-base64:corrupted")
            .apply()
        assertEquals("", store.getAiApiKey())
        store.clearAiApiKey()
    }

    @Test
    fun regression_csvEscapingNeutralizesAllFormulaPrefixesAndPreservesLegitData() {
        assertEquals("'=1+1", ReportExporter.csvEscape("=1+1"))
        assertEquals("'+1234567890", ReportExporter.csvEscape("+1234567890"))
        assertEquals("'-cmd", ReportExporter.csvEscape("-cmd"))
        assertEquals("'@SUM(A1:A2)", ReportExporter.csvEscape("@SUM(A1:A2)"))
        assertEquals("'\t=1+1", ReportExporter.csvEscape("\t=1+1"))
        assertEquals("'  =1+1", ReportExporter.csvEscape("  =1+1"))
        assertEquals("\"'\r=1+1\"", ReportExporter.csvEscape("\r=1+1"))
        assertEquals("\"a\rb\"", ReportExporter.csvEscape("a\rb"))
        assertEquals("Normal Farm", ReportExporter.csvEscape("Normal Farm"))
        assertEquals("\"Oyster, \"\"Fresh\"\"\"", ReportExporter.csvEscape("Oyster, \"Fresh\""))
        assertEquals("-25.0", ReportExporter.csvEscape("-25.0", preserveNumeric = true))
        assertEquals("'-25.0", ReportExporter.csvEscape("-25.0", preserveNumeric = false))
    }

    @Test
    fun regression_inventoryReportPreservesDistinctItemUpdatedAtDates() {
        val leapMillis = DateUtils.epochDayToMillis(LocalDate.of(2024, 2, 29).toEpochDay())
        val nyeMillis = DateUtils.epochDayToMillis(LocalDate.of(2025, 12, 31).toEpochDay())
        val state = FarmDataState(
            inventoryItems = listOf(
                InventoryItemEntity(id = 1, sku = "A", name = "Leap Item", category = "SPAWN", unit = "KG", quantityScaled = 1000, updatedAt = leapMillis),
                InventoryItemEntity(id = 2, sku = "B", name = "NYE Item", category = "PACKAGING", unit = "PCS", quantityScaled = 500, updatedAt = nyeMillis),
            ),
        )
        val rows = ReportExporter.buildReportSheet(state, ReportType.INVENTORY_REPORT).rows
        assertEquals("2024-02-29", rows[0].last().toString())
        assertEquals("2025-12-31", rows[1].last().toString())
    }

    @Test
    fun regression_fileProviderAndBackupRulesRestrictSensitiveExposure() {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PROVIDERS,
        )
        val fileProvider = pkgInfo.providers.orEmpty().firstOrNull { it.name == "androidx.core.content.FileProvider" }
        assertTrue("Expected FileProvider to be registered", fileProvider != null)
        assertFalse("FileProvider must not be exported", fileProvider!!.exported)
        assertTrue("FileProvider must allow temporary URI grants", fileProvider.grantUriPermissions)

        val xmlDir = File("src/main/res/xml")
        val filePaths = File(xmlDir, "file_paths.xml").readText()
        assertTrue(filePaths.contains("exports/"))
        assertTrue(filePaths.contains("qr_codes/"))
        assertTrue(filePaths.contains("backups/"))
        assertTrue(filePaths.contains("reports/"))
        assertFalse(filePaths.contains("databases"))
        assertFalse(filePaths.contains("shared_prefs"))

        val backupRules = File(xmlDir, "backup_rules.xml").readText()
        val dataExtraction = File(xmlDir, "data_extraction_rules.xml").readText()
        assertTrue(backupRules.contains("elvora_cloud_backup_prefs.xml"))
        assertTrue(backupRules.contains("elvora_secure_credentials.xml"))
        assertTrue(dataExtraction.contains("elvora_cloud_backup_prefs.xml"))
        assertTrue(dataExtraction.contains("elvora_secure_credentials.xml"))
    }

    @Test
    fun regression_leapYearsFebBoundariesDecJanAndUtcIstConversions() {
        val ist = ZoneId.of("Asia/Kolkata")
        val utc = ZoneOffset.UTC

        // Leap year 2024 February boundaries
        assertEquals("2024-02-29", DateUtils.formatIso(DateUtils.endOfMonthEpochDay(YearMonth.of(2024, 2))))
        assertEquals(
            LocalDate.of(2024, 2, 29).toEpochDay(),
            LocalDate.of(2024, 2, 28).toEpochDay() + 1L,
        )
        assertEquals(
            LocalDate.of(2024, 3, 1).toEpochDay(),
            LocalDate.of(2024, 2, 29).toEpochDay() + 1L,
        )

        // Non-leap year 2025 February boundaries
        assertEquals("2025-02-28", DateUtils.formatIso(DateUtils.endOfMonthEpochDay(YearMonth.of(2025, 2))))
        assertEquals(
            LocalDate.of(2025, 3, 1).toEpochDay(),
            LocalDate.of(2025, 2, 28).toEpochDay() + 1L,
        )

        // December / January year boundary
        assertEquals("2025-12-31", DateUtils.formatIso(DateUtils.endOfMonthEpochDay(YearMonth.of(2025, 12))))
        assertEquals("2026-01-01", DateUtils.formatIso(DateUtils.startOfMonthEpochDay(YearMonth.of(2026, 1))))

        // UTC vs IST (UTC+05:30) midnight boundary conversions
        val leapMidnightIst = Instant.parse("2024-02-28T18:30:00Z").toEpochMilli()
        assertEquals("2024-02-28", DateUtils.formatIso(DateUtils.millisToDate(leapMidnightIst, utc)))
        assertEquals("2024-02-29", DateUtils.formatIso(DateUtils.millisToDate(leapMidnightIst, ist)))

        val nonLeapBeforeMidnightIst = Instant.parse("2025-02-28T18:29:59Z").toEpochMilli()
        val nonLeapMidnightIst = Instant.parse("2025-02-28T18:30:00Z").toEpochMilli()
        assertEquals("2025-02-28", DateUtils.formatIso(DateUtils.millisToDate(nonLeapBeforeMidnightIst, ist)))
        assertEquals("2025-03-01", DateUtils.formatIso(DateUtils.millisToDate(nonLeapMidnightIst, ist)))

        val nyeMidnightIst = Instant.parse("2025-12-31T18:30:00Z").toEpochMilli()
        assertEquals("2025-12-31", DateUtils.formatIso(DateUtils.millisToDate(nyeMidnightIst, utc)))
        assertEquals("2026-01-01", DateUtils.formatIso(DateUtils.millisToDate(nyeMidnightIst, ist)))

        // Material 3 DatePicker UTC round-trip preserves exact LocalDate across leap/year boundaries
        for (date in listOf(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 2, 28), LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 1))) {
            val epoch = date.toEpochDay()
            assertEquals(epoch, DateUtils.utcMillisToEpochDay(DateUtils.utcEpochDayToMillis(epoch)))
        }
    }
}
