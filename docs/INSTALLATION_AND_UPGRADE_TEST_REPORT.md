# Elvora Farm Manager — Installation & Upgrade Test Report

**Generated:** `2026-12-27T10:01Z`  
**Artifact Under Test:** `dist/elvora-farm-manager-release.apk`  
**Package:** `com.elvora.farmmanager` (`versionCode = 2`, `versionName = "1.2.0"`)  
**SHA-256:** `891e2cda4c2209361d36fcdc9751a5065719a29469bdc73607788c4f1bdb2766`  
**Signer SHA-1:** `85:BF:CB:DF:AE:B4:04:6B:2A:61:DC:2E:87:90:F3:69:64:32:0C:5A`

---

## Environment Limitation

This build environment is a headless Linux cloud VM with:
- `/data/home/Android/Sdk/platform-tools/adb` present, **no attached devices**
- **No Android Emulator** (`/data/home/Android/Sdk/emulator` absent)
- **No KVM hardware virtualization** (`/dev/kvm` absent)
- **No AVDs** (`/data/home/.android/avd` absent)

Accordingly, **no live device installation, upgrade, or uninstall/reinstall tests were executed or claimed as passed.**

---

## Verification Matrix

| Scenario | Automated / Host Status | Physical Device Status | Notes |
|---|---|---|---|
| APK installability (manifest, SDK targets, v2/v3 sig) | **PASS** | **NOT RUN** | `apksigner verify` passes v2 & v3; `minSdk=26`, `targetSdk=36` |
| Fresh install on Android 12–16 | **N/A** | **BLOCKED** | Requires physical device or emulator |
| In-place upgrade over previous `v1.0.0` / `v1.1.0` | **FLAGGED** | **BLOCKED** | **Two blockers:** (1) `versionCode` is still `1` (must be bumped before upgrade testing); (2) signing key changed from debug/prior key to the new release key (Android blocks in-place upgrade across different signing certs) |
| Uninstall & clean reinstall | **N/A** | **BLOCKED** | Verify Keystore key deletion behavior, empty state, and Auto Backup exclusion of `elvora_cloud_backup_prefs.xml` & `elvora_secure_credentials.xml` |
| Cold-start persistence after process kill | **PASS (Robolectric)** | **NOT RUN** | `fileBackedRoomDb_persistsRecordsAcrossCloseAndReopenAndEnforcesForeignKeys` passed |
| R8-minified runtime launch & navigation | **PASS (R8 build + mapping)** | **NOT RUN** | Requires physical device launch test |

---

## Operator Test Procedure (Run on Two Physical Android Devices)

1. Verify checksum before sideloading:
   ```bash
   sha256sum elvora-farm-manager-release.apk
   # Expected: 891e2cda4c2209361d36fcdc9751a5065719a29469bdc73607788c4f1bdb2766
   ```
2. **Fresh install (Device A):**
   ```bash
   adb install elvora-farm-manager-release.apk
   adb shell am start -n com.elvora.farmmanager/.MainActivity
   ```
   Confirm honest empty state, load sample data or enter 1 harvest + 1 sale + 1 expense + 1 API key in Settings, force-stop and relaunch, confirm persistence.
3. **Upgrade test (Device A):**
   Build next `versionCode = 2` signed with the **same** keystore (`/data/home/.elvora-signing/elvora-release.jks`), run `adb install -r`, confirm all Room records and encrypted Keystore API key survive.
4. **Uninstall / reinstall test (Device A):**
   Run `adb uninstall com.elvora.farmmanager && adb install elvora-farm-manager-release.apk`. Confirm fresh empty state, no stale cloud account metadata, and no stale API key.
5. **Share & Export smoke test:**
   Export PDF Invoice, CSV, XLSX, JSON backup, and Batch QR PNG; confirm `FileProvider` chooser launches and recipient apps can read the shared file.
6. **Live Google Drive OAuth test:**
   Register SHA-1 `85:BF:CB:DF:AE:B4:04:6B:2A:61:DC:2E:87:90:F3:69:64:32:0C:5A` for `com.elvora.farmmanager` in Google Cloud Console before testing Drive Sign-In.
