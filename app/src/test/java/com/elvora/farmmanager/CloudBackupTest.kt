package com.elvora.farmmanager

import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.cloud.BackupRunStatus
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.DriveBackupFile
import com.elvora.farmmanager.data.cloud.DriveUnauthorizedException
import com.elvora.farmmanager.data.cloud.GoogleAuthManager
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import com.elvora.farmmanager.data.cloud.PlayServicesUnavailableException
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.ui.screens.more.formatDriveTimestamp
import com.elvora.farmmanager.worker.CloudBackupWorker
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CloudBackupTest {

    @Test
    fun cloudBackupPreferences_persistsConnectedAccountAndBackupMetadata() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = CloudBackupPreferences(context)
        prefs.clearAccount()

        assertFalse(prefs.state.value.isSignedIn)
        prefs.saveConnectedAccount("farmer@example.com", "Rahul Elvora")
        assertTrue(prefs.state.value.isSignedIn)
        assertEquals("farmer@example.com", prefs.state.value.signedInEmail)
        assertEquals("Rahul Elvora", prefs.state.value.displayName)

        prefs.setAutoBackupEnabled(true)
        assertTrue(prefs.state.value.autoBackupEnabled)

        prefs.recordBackupSuccess("elvora_backup_test.json", 4096L, timestampMillis = 123456789L)
        assertEquals("elvora_backup_test.json", prefs.state.value.lastBackupFileName)
        assertEquals(4096L, prefs.state.value.lastBackupSizeBytes)
        assertEquals(123456789L, prefs.state.value.lastBackupMillis)

        // Switching A -> B isolates metadata completely (B sees blank metadata and auto-backup off).
        prefs.saveConnectedAccount("other@example.com", "Other Farm")
        assertEquals("other@example.com", prefs.state.value.signedInEmail)
        assertFalse(prefs.state.value.autoBackupEnabled)
        assertEquals(0L, prefs.state.value.lastBackupMillis)
        assertEquals("", prefs.state.value.lastBackupFileName)
        assertEquals(0L, prefs.state.value.lastBackupSizeBytes)
        assertEquals(BackupRunStatus.IDLE, prefs.state.value.backupStatus)

        // Switching back B -> A preserves A's own metadata without leaking B's.
        prefs.recordBackupSuccess("elvora_backup_other.json", 2048L, timestampMillis = 999999L)
        prefs.saveConnectedAccount("farmer@example.com", "Rahul Elvora")
        assertEquals("elvora_backup_test.json", prefs.state.value.lastBackupFileName)
        assertEquals(4096L, prefs.state.value.lastBackupSizeBytes)
        assertEquals(123456789L, prefs.state.value.lastBackupMillis)
        assertTrue(prefs.state.value.autoBackupEnabled)

        prefs.clearAccount()
        assertFalse(prefs.state.value.isSignedIn)
        assertFalse(prefs.state.value.autoBackupEnabled)
        assertEquals(0L, prefs.state.value.lastBackupMillis)
        assertEquals("", prefs.state.value.lastBackupFileName)
        assertEquals(0L, prefs.state.value.lastBackupSizeBytes)
    }

    @Test
    fun cloudBackupPreferences_syncsAcrossSeparateInstances() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uiPrefs = CloudBackupPreferences(context)
        val workerPrefs = CloudBackupPreferences(context)
        uiPrefs.clearAccount()

        workerPrefs.saveConnectedAccount("sync@example.com", "Sync Owner")
        assertEquals("sync@example.com", uiPrefs.state.value.signedInEmail)

        workerPrefs.setBackupStatus(BackupRunStatus.RUNNING)
        assertEquals(BackupRunStatus.RUNNING, uiPrefs.state.value.backupStatus)

        workerPrefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, "Consent required")
        assertEquals(BackupRunStatus.NEEDS_REAUTH, uiPrefs.state.value.backupStatus)
        assertEquals("Consent required", uiPrefs.state.value.lastBackupError)

        workerPrefs.recordBackupSuccess("elvora_backup_auto_1.json", 1024L, timestampMillis = 55555L)
        assertEquals(55555L, uiPrefs.state.value.lastBackupMillis)
        assertEquals("elvora_backup_auto_1.json", uiPrefs.state.value.lastBackupFileName)
        assertEquals(BackupRunStatus.SUCCEEDED, uiPrefs.state.value.backupStatus)
        assertEquals("", uiPrefs.state.value.lastBackupError)

        workerPrefs.setRetentionCount(10)
        assertEquals(10, uiPrefs.state.value.retentionCount)
    }

    @Test
    fun driveMultipartBody_targetsAppDataFolderWithJsonPayload() {
        val bodyBytes = GoogleDriveBackupClient.buildMultipartBody(
            boundary = "TestBoundary",
            fileName = "elvora_backup_20261226.json",
            jsonContent = """{"formatVersion":1}""",
        )
        val text = bodyBytes.toString(Charsets.UTF_8)
        assertTrue(text.contains("--TestBoundary"))
        assertTrue(text.contains(""""name":"elvora_backup_20261226.json""""))
        assertTrue(text.contains(""""parents":["appDataFolder"]"""))
        assertTrue(text.contains("""{"formatVersion":1}"""))
        assertTrue(text.contains("--TestBoundary--"))
    }

    @Test
    fun googleAuthManager_accountPickerIntentAndResultExtraction() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = GoogleAuthManager(context)
        assertEquals("https://www.googleapis.com/auth/drive.appdata", GoogleAuthManager.DRIVE_APP_DATA_SCOPE)

        val intent = manager.createAccountPickerIntent("farm@example.com")
        val types = intent.getStringArrayExtra("allowableAccountTypes")
        assertTrue(types?.contains(GoogleAuthManager.GOOGLE_ACCOUNT_TYPE) == true)

        assertNull(manager.extractChosenAccountEmail(null))
        assertNull(manager.extractChosenAccountEmail(Intent().putExtra(AccountManager.KEY_ACCOUNT_NAME, "   ")))
        assertEquals(
            "owner@example.com",
            manager.extractChosenAccountEmail(Intent().putExtra(AccountManager.KEY_ACCOUNT_NAME, "  owner@example.com  ")),
        )

        val cancelled = manager.extractSessionFromConsentResult(null, "owner@example.com")
        assertTrue(cancelled.isFailure)
        assertTrue(cancelled.exceptionOrNull()?.message.orEmpty().contains("cancelled", ignoreCase = true))
    }

    @Test
    fun formatDriveTimestamp_convertsUtcToLocalZoneAndHandlesEdgeCases() {
        val formatted = formatDriveTimestamp("2026-12-26T10:30:00.000Z", ZoneId.of("Asia/Kolkata"))
        assertEquals("26 Dec 2026, 16:00", formatted)
        assertEquals("Unknown date", formatDriveTimestamp(""))
        assertEquals("2026-12-26 10:30", formatDriveTimestamp("2026-12-26T10:30:invalid"))
    }

    @Test
    fun driveBackupClient_fullRestLifecycleAndUnauthorizedHandling() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var lastAuthHeader = ""
        var lastUploadBody = ""

        server.createContext("/drive/v3/files") { exchange ->
            lastAuthHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            when {
                lastAuthHeader == "Bearer expired" -> {
                    val body = """{"error":"invalid_token"}""".toByteArray(Charsets.UTF_8)
                    exchange.sendResponseHeaders(401, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
                exchange.requestMethod == "DELETE" -> {
                    exchange.sendResponseHeaders(204, -1)
                    exchange.close()
                }
                exchange.requestURI.rawQuery.orEmpty().contains("alt=media") -> {
                    val body = """{"formatVersion":1,"products":[]}""".toByteArray(Charsets.UTF_8)
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
                else -> {
                    val body = """{"files":[{"id":"file-1","name":"elvora_backup_1.json","modifiedTime":"2026-12-26T10:00:00.000Z","size":"2048"}]}"""
                        .toByteArray(Charsets.UTF_8)
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
            }
        }
        server.createContext("/upload/drive/v3/files") { exchange ->
            lastAuthHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            lastUploadBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val body = """{"id":"file-2","name":"elvora_backup_2.json","modifiedTime":"2026-12-26T11:00:00.000Z","size":"512"}"""
                .toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        val previousBaseUrl = GoogleDriveBackupClient.apiBaseUrl
        try {
            GoogleDriveBackupClient.apiBaseUrl = "http://127.0.0.1:${server.address.port}"

            val uploaded = GoogleDriveBackupClient.uploadBackup(
                accessToken = "tok-1",
                fileName = "elvora_backup_2.json",
                jsonContent = """{"formatVersion":1}""",
            ).getOrThrow()
            assertEquals("Bearer tok-1", lastAuthHeader)
            assertEquals("file-2", uploaded.id)
            assertEquals(512L, uploaded.sizeBytes)
            assertTrue(lastUploadBody.contains(""""parents":["appDataFolder"]"""))

            val list = GoogleDriveBackupClient.listBackups("tok-1").getOrThrow()
            assertEquals(1, list.size)
            assertEquals("file-1", list.first().id)
            assertEquals(2048L, list.first().sizeBytes)

            val downloaded = GoogleDriveBackupClient.downloadBackupJson("tok-1", "file-1").getOrThrow()
            assertEquals("""{"formatVersion":1,"products":[]}""", downloaded)

            val deleted = GoogleDriveBackupClient.deleteBackup("tok-1", "file-1")
            assertTrue(deleted.isSuccess)

            val unauthorized = GoogleDriveBackupClient.listBackups("expired")
            assertTrue(unauthorized.isFailure)
            assertTrue(unauthorized.exceptionOrNull() is DriveUnauthorizedException)
            assertTrue(unauthorized.exceptionOrNull()?.message.orEmpty().contains("expired", ignoreCase = true))
        } finally {
            GoogleDriveBackupClient.apiBaseUrl = previousBaseUrl
            server.stop(0)
        }
    }

    @Test
    fun backupUploadDownloadRestore_roundTripsRoomDatabaseViaDriveApi() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ElvoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        var storedJson = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/upload/drive/v3/files") { exchange ->
            val raw = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            // Extract second MIME part body (JSON backup payload)
            val marker = "\r\n\r\n"
            val firstPartEnd = raw.indexOf(marker)
            val secondHeader = raw.indexOf("--ElvoraBoundary_", firstPartEnd)
            val jsonStart = raw.indexOf(marker, secondHeader) + marker.length
            val jsonEnd = raw.lastIndexOf("\r\n--ElvoraBoundary_")
            storedJson = raw.substring(jsonStart, jsonEnd)
            val resp = """{"id":"snap-1","name":"elvora_backup_rt.json","modifiedTime":"2026-12-26T12:00:00.000Z","size":"${storedJson.toByteArray().size}"}"""
                .toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.createContext("/drive/v3/files") { exchange ->
            val resp = storedJson.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.start()

        val previousBaseUrl = GoogleDriveBackupClient.apiBaseUrl
        try {
            GoogleDriveBackupClient.apiBaseUrl = "http://127.0.0.1:${server.address.port}"

            db.productDao().insert(
                ProductEntity(
                    name = "Grey Oyster Mushroom",
                    defaultUnit = "KG",
                    packWeightGrams = 200,
                    pricePerKgPaise = 24000L,
                    pricePerPackPaise = 5000L,
                ),
            )
            val exported = BackupManager.exportJson(db)
            val uploaded = GoogleDriveBackupClient.uploadBackup("tok-rt", "elvora_backup_rt.json", exported).getOrThrow()
            assertEquals("snap-1", uploaded.id)

            // Wipe local DB and restore from Drive
            db.productDao().deleteAll()
            assertTrue(db.productDao().getAll().isEmpty())

            val downloaded = GoogleDriveBackupClient.downloadBackupJson("tok-rt", uploaded.id).getOrThrow()
            val restoredCount = BackupManager.importJson(db, downloaded)
            assertTrue(restoredCount >= 1)
            val products = db.productDao().getAll()
            assertEquals(1, products.size)
            assertEquals("Grey Oyster Mushroom", products.first().name)
            assertEquals(24000L, products.first().pricePerKgPaise)
        } finally {
            GoogleDriveBackupClient.apiBaseUrl = previousBaseUrl
            server.stop(0)
            db.close()
        }
    }

    @Test
    fun backupManager_rejectsInvalidPayloadsWithoutWipingDatabase() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ElvoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.productDao().insert(
                ProductEntity(
                    name = "Keep Safe Product",
                    defaultUnit = "KG",
                    packWeightGrams = 200,
                    pricePerKgPaise = 30000L,
                    pricePerPackPaise = 6000L,
                ),
            )
            val invalidPayloads = listOf(
                "",
                "{}",
                "not-json",
                "[]",
                """{"formatVersion":99,"products":[]}""",
                """{"formatVersion":"1","products":[]}""",
                """{"formatVersion":1}""",
                """{"formatVersion":1,"products":{}}""",
                """{"formatVersion":1,"settings":"bad"}""",
            )
            for (bad in invalidPayloads) {
                val res = runCatching { BackupManager.importJson(db, bad) }
                assertTrue("Expected rejection for: $bad", res.isFailure)
            }
            val remaining = db.productDao().getAll()
            assertEquals(1, remaining.size)
            assertEquals("Keep Safe Product", remaining.first().name)
        } finally {
            db.close()
        }
    }

    @Test
    fun backupManager_rollsBackTransactionWhenRestoreFailsMidImport() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ElvoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.productDao().insert(
                ProductEntity(
                    name = "Original Local Record",
                    defaultUnit = "KG",
                    packWeightGrams = 200,
                    pricePerKgPaise = 28000L,
                    pricePerPackPaise = 5600L,
                ),
            )
            // Valid structure & formatVersion, but saleItems references a non-existent saleId/productId (FK failure).
            val failingPayload = """
                {
                  "formatVersion": 1,
                  "products": [],
                  "saleItems": [
                    {
                      "id": 1,
                      "saleId": 9999,
                      "productId": 9999,
                      "productNameSnapshot": "Orphan",
                      "unit": "KG",
                      "quantityScaled": 1000,
                      "weightGrams": 1000,
                      "unitPricePaise": 10000,
                      "lineTotalPaise": 10000
                    }
                  ]
                }
            """.trimIndent()
            val res = runCatching { BackupManager.importJson(db, failingPayload) }
            assertTrue("Expected foreign key failure to abort restore", res.isFailure)

            // Verify transaction rolled back and original local product was preserved.
            val remaining = db.productDao().getAll()
            assertEquals(1, remaining.size)
            assertEquals("Original Local Record", remaining.first().name)
        } finally {
            db.close()
        }
    }

    @Test
    fun driveBackupClient_handlesPaginationAndNullFiles() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/drive/v3/files") { exchange ->
            val query = exchange.requestURI.rawQuery.orEmpty()
            val body = when {
                exchange.requestHeaders.getFirst("Authorization") == "Bearer null-files" ->
                    """{"files":null}"""
                query.contains("pageToken=page2") ->
                    """{"files":[{"id":"id-2","name":"elvora_backup_2.json","modifiedTime":"2026-12-25T10:00:00.000Z","size":"200"}]}"""
                else ->
                    """{"nextPageToken":"page2","files":[{"id":"id-1","name":"elvora_backup_1.json","modifiedTime":"2026-12-26T10:00:00.000Z","size":"100"}]}"""
            }.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        val previousBaseUrl = GoogleDriveBackupClient.apiBaseUrl
        try {
            GoogleDriveBackupClient.apiBaseUrl = "http://127.0.0.1:${server.address.port}"

            val paged = GoogleDriveBackupClient.listBackups("tok-paged").getOrThrow()
            assertEquals(listOf("id-1", "id-2"), paged.map { it.id })

            val nullFiles = GoogleDriveBackupClient.listBackups("null-files").getOrThrow()
            assertTrue(nullFiles.isEmpty())
        } finally {
            GoogleDriveBackupClient.apiBaseUrl = previousBaseUrl
            server.stop(0)
        }
    }

    @Test
    fun cloudBackupWorker_prunesOnlyOldAutoBackupsAndClassifiesAuthErrors() {
        val manual = DriveBackupFile(id = "m-1", name = "elvora_backup_20250101_000000.json", modifiedTime = "2025-01-01T00:00:00Z")
        val autos = (1..35).map { idx ->
            val day = idx.toString().padStart(2, '0')
            DriveBackupFile(
                id = "a-$idx",
                name = "elvora_backup_auto_202612$day.json",
                modifiedTime = "2026-12-${day}T00:00:00Z",
            )
        }
        val toPrune = CloudBackupWorker.selectAutoBackupsToPrune(autos + manual, keepCount = 30)
        assertEquals(5, toPrune.size)
        assertTrue(toPrune.none { it.id == "m-1" })
        assertTrue(toPrune.all { it.id in setOf("a-1", "a-2", "a-3", "a-4", "a-5") })

        // Even with keepCount=0, latest valid auto-backup is never pruned.
        val singleAuto = listOf(DriveBackupFile(id = "only", name = "elvora_backup_auto_20261226_100000.json", modifiedTime = "2026-12-26T10:00:00Z"))
        assertTrue(CloudBackupWorker.selectAutoBackupsToPrune(singleAuto, keepCount = 0).isEmpty())

        assertTrue(CloudBackupWorker.isNonRetryableAuthError(ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR))))
        assertTrue(CloudBackupWorker.isNonRetryableAuthError(ApiException(Status(CommonStatusCodes.SIGN_IN_REQUIRED))))
        assertFalse(CloudBackupWorker.isNonRetryableAuthError(ApiException(Status(CommonStatusCodes.NETWORK_ERROR))))
        assertFalse(CloudBackupWorker.isNonRetryableAuthError(RuntimeException("timeout")))
    }

    @Test
    fun googleAuthManager_formatsActionablePlayServicesErrors() {
        val devErr = GoogleAuthManager.formatAuthError(ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR)))
        assertTrue(devErr.contains("com.elvora.farmmanager"))
        assertTrue(devErr.contains("SHA-1"))

        val netErr = GoogleAuthManager.formatAuthError(ApiException(Status(CommonStatusCodes.NETWORK_ERROR)))
        assertTrue(netErr.contains("Network", ignoreCase = true))

        val invalidAcct = GoogleAuthManager.formatAuthError(ApiException(Status(CommonStatusCodes.INVALID_ACCOUNT)))
        assertTrue(invalidAcct.contains("account", ignoreCase = true))

        val generic = GoogleAuthManager.formatAuthError(IllegalStateException("Custom Drive error"))
        assertEquals("Custom Drive error", generic)

        assertNull(GoogleAuthManager.formatPlayServicesAvailabilityError(ConnectionResult.SUCCESS))
        assertTrue(
            GoogleAuthManager.formatPlayServicesAvailabilityError(ConnectionResult.SERVICE_MISSING)
                .orEmpty().contains("not installed", ignoreCase = true),
        )
        assertTrue(
            GoogleAuthManager.formatPlayServicesAvailabilityError(ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED)
                .orEmpty().contains("updated", ignoreCase = true),
        )
        assertTrue(
            GoogleAuthManager.formatPlayServicesAvailabilityError(ConnectionResult.SERVICE_DISABLED)
                .orEmpty().contains("disabled", ignoreCase = true),
        )
        assertTrue(
            CloudBackupWorker.isNonRetryableAuthError(
                PlayServicesUnavailableException(ConnectionResult.SERVICE_MISSING, "Missing"),
            ),
        )
        assertFalse(
            CloudBackupWorker.isNonRetryableAuthError(
                PlayServicesUnavailableException(ConnectionResult.SERVICE_UPDATING, "Updating"),
            ),
        )
    }
}
