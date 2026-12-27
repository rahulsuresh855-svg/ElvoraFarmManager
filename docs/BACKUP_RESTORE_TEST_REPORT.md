# Elvora Farm Manager — Backup, Restore & Isolation Test Report

**Generated:** `2026-12-27T10:01Z`  
**Build Under Test:** `dist/elvora-farm-manager-release.apk` (`v1.2.0`, `SHA-256: 891e2cda4c2209361d36fcdc9751a5065719a29469bdc73607788c4f1bdb2766`)

---

## 1. Automated Verification Results (All Passed on JVM / Robolectric)

| Test | File | Result | What Was Verified |
|---|---|---|---|
| `securityAudit_backupExportMustNotLeakAiApiKey` | `ProductionReadinessQaTest` | **PASS** | `BackupManager.exportJson()` never contains plaintext `aiApiKey` |
| `regression_backupStripsAllSensitiveKeysAndPreservesLocalKeyOnRestore` | `ProductionReadinessQaTest` | **PASS** | Export omits `aiApiKey` key completely; importing a legacy JSON containing `aiApiKey`, `accessToken`, `refreshToken`, `password` strips them and preserves the receiving device's local key while restoring farm settings & sales |
| `regression_secureCredentialStoreEncryptsAtRestAndMigratesLegacyKey` | `ProductionReadinessQaTest` | **PASS** | AES-256-GCM encryption at rest; zero plaintext in `SharedPreferences`; one-time legacy key migration; corrupt ciphertext fails closed to `""` |
| `securityAudit_cloudPrefsStoresNoOAuthTokensOnDisk` | `ProductionReadinessQaTest` | **PASS** | `elvora_cloud_backup_prefs` stores zero tokens or secrets |
| `backupRestore_isIdempotentAndRejectsTruncatedOrFutureVersionPayloads` | `ProductionReadinessQaTest` | **PASS** | Repeated restore produces identical counts & stock; truncated JSON and `formatVersion: 2` rejected without touching local data |
| `backupUploadDownloadRestore_roundTripsRoomDatabaseViaDriveApi` | `CloudBackupTest` | **PASS** | Full multipart upload/download/restore round-trip against mock Drive v3 `appDataFolder` HTTP server |
| `backupManager_rollsBackTransactionWhenRestoreFailsMidImport` | `CloudBackupTest` | **PASS** | Atomic Room transaction rollback leaves existing records untouched on mid-import failure |
| `backupManager_rejectsInvalidPayloadsWithoutWipingDatabase` | `CloudBackupTest` | **PASS** | Rejects blank, malformed, wrong-type, and missing-table JSON safely |
| `driveBackupClient_fullRestLifecycleAndUnauthorizedHandling` | `CloudBackupTest` | **PASS** | Handles `401` unauthorized, pagination, delete, and metadata listing |
| `cloudBackupClient_handles403And500AndMalformedJsonGracefully` | `ProductionReadinessQaTest` | **PASS** | Handles `403`, `500`, and malformed JSON cleanly |
| `cloudBackupWorker_tieBreaksPruneAndClassifiesStatusCodes` | `ProductionReadinessQaTest` | **PASS** | Deterministic auto-backup pruning and non-retryable auth error classification |
| `regression_fileProviderAndBackupRulesRestrictSensitiveExposure` | `ProductionReadinessQaTest` | **PASS** | `FileProvider` private + `backup_rules.xml` & `data_extraction_rules.xml` exclude cloud prefs and encrypted credentials |

---

## 2. Live Multi-Device & Multi-Account Checks (NOT RUN — Environment Limitation)

| Scenario | Status | Why |
|---|---|---|
| Export on Device A → restore on Device B (cross-device) | **BLOCKED / NOT RUN** | No physical or emulated Android devices available in this VM |
| Farmer Account 1 & Farmer Account 2 with independent Google Drive `appDataFolder` | **BLOCKED / NOT RUN** | Requires two real Google accounts, registered release OAuth SHA-1, and internet-connected Android devices |
| Live credential isolation when restoring Farmer A's backup onto Farmer B's device | **LOGIC VERIFIED / LIVE DEVICE NOT RUN** | Code & unit tests verify backup JSON never contains credentials and restore never overwrites local credentials; physical Keystore + Drive verification pending |

---

## 3. Manual Cross-Device & Dual-Account Test Checklist

1. **Setup:** Install `elvora-farm-manager-release.apk` on **Device A** and **Device B** (after registering release SHA-1 `85:BF:CB:DF:AE:B4:04:6B:2A:61:DC:2E:87:90:F3:69:64:32:0C:5A` in Google Cloud Console).
2. **Farmer 1 (Device A):** Connect Google Account 1 → add unique farm name `"Farmer One Mushrooms"`, sample harvest/sale/expense, and a distinct test AI API key (`key-farmer-1`). Tap **Backup Now** (and also export local JSON).
   - Inspect exported JSON: confirm `aiApiKey`, OAuth tokens, and passwords are **absent**.
3. **Farmer 2 (Device B):** Connect Google Account 2 → add unique farm name `"Farmer Two Mushrooms"`, distinct records, and a distinct test AI API key (`key-farmer-2`). Tap **Backup Now**.
   - Verify Account 2's Drive backup list does **not** show Account 1's snapshot.
4. **Cross-device restore (Device B):**
   - Import Farmer 1's local JSON backup onto Device B.
   - Verify Farmer 1's farm records restore accurately **AND** Device B's `key-farmer-2` remains intact (not overwritten or erased) and `key-farmer-1` is not present.
5. **Switch account test (Device A):** Disconnect Account 1, connect Account 2, verify snapshot list switches exclusively to Account 2's `appDataFolder`.
