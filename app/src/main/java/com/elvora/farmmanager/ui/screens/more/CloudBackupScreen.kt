package com.elvora.farmmanager.ui.screens.more

import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.cloud.AuthorizedDriveSession
import com.elvora.farmmanager.data.cloud.BackupRunStatus
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.DriveAuthOutcome
import com.elvora.farmmanager.data.cloud.DriveBackupFile
import com.elvora.farmmanager.data.cloud.DriveUnauthorizedException
import com.elvora.farmmanager.data.cloud.GoogleAuthManager
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.ui.components.ConfirmActionDialog
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.worker.CloudBackupWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private enum class PendingDriveAction { CONNECT, LIST, UPLOAD, RESTORE, RESTORE_LATEST, DELETE }

@Composable
fun CloudBackupScreen(
    database: ElvoraDatabase,
    cloudPrefs: CloudBackupPreferences,
    onBack: () -> Unit,
    onMessage: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val authManager = remember(context) { GoogleAuthManager(context) }
    val scope = rememberCoroutineScope()
    val cloudState by cloudPrefs.state.collectAsState()

    var isBusy by remember { mutableStateOf(false) }
    var lastErrorBanner by rememberSaveable { mutableStateOf<String?>(null) }
    var backups by remember { mutableStateOf<List<DriveBackupFile>>(emptyList()) }
    var restoreTarget by remember { mutableStateOf<DriveBackupFile?>(null) }
    var deleteTarget by remember { mutableStateOf<DriveBackupFile?>(null) }
    var pendingAccountEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingActionName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingFileId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingFileName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingFileModifiedTime by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingFileSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var lastLoadedEmail by rememberSaveable { mutableStateOf<String?>(null) }

    fun reportError(message: String) {
        lastErrorBanner = message
        onMessage(message, true)
    }

    fun reportSuccess(message: String) {
        lastErrorBanner = null
        onMessage(message, false)
    }

    fun clearPendingConsentState() {
        pendingAccountEmail = null
        pendingActionName = null
        pendingFileId = null
        pendingFileName = null
        pendingFileModifiedTime = null
        pendingFileSizeBytes = 0L
    }

    fun readPendingAction(): Pair<PendingDriveAction, DriveBackupFile?>? {
        val action = pendingActionName?.let { name -> runCatching { PendingDriveAction.valueOf(name) }.getOrNull() }
            ?: return null
        val file = pendingFileId?.takeIf { it.isNotBlank() }?.let { id ->
            DriveBackupFile(
                id = id,
                name = pendingFileName.orEmpty(),
                modifiedTime = pendingFileModifiedTime.orEmpty(),
                sizeBytes = pendingFileSizeBytes,
            )
        }
        return action to file
    }

    var launchConsentRequest by remember { mutableStateOf<((PendingDriveAction, DriveBackupFile?, String?, android.app.PendingIntent) -> Unit)?>(null) }

    suspend fun runDriveAction(
        session: AuthorizedDriveSession,
        action: PendingDriveAction,
        file: DriveBackupFile?,
        allowReauthRetry: Boolean = true,
    ) {
        val targetEmail = session.email?.takeIf { it.isNotBlank() }
            ?: pendingAccountEmail?.takeIf { it.isNotBlank() }
            ?: cloudState.signedInEmail.takeIf { it.isNotBlank() }

        suspend fun handleUnauthorized(error: Throwable): Boolean {
            if (error !is DriveUnauthorizedException || !allowReauthRetry) return false
            authManager.invalidateToken(session.accessToken)
            val reauthRes = authManager.authorizeDriveAppData(targetEmail)
            val outcome = reauthRes.getOrElse {
                reportError(GoogleAuthManager.formatAuthError(it))
                return true
            }
            when (outcome) {
                is DriveAuthOutcome.Ready -> runDriveAction(outcome.session, action, file, allowReauthRetry = false)
                is DriveAuthOutcome.NeedsConsent -> {
                    cloudPrefs.setBackupStatus(BackupRunStatus.NEEDS_REAUTH, "Google Drive reauthorization required.")
                    launchConsentRequest?.invoke(action, file, targetEmail, outcome.pendingIntent)
                }
            }
            return true
        }

        isBusy = true
        try {
            when (action) {
                PendingDriveAction.CONNECT -> {
                    val resolvedEmail = targetEmail.orEmpty()
                    val resolvedName = session.displayName?.takeIf { it.isNotBlank() }
                        ?: resolvedEmail.substringBefore('@')
                    val previousEmail = cloudState.signedInEmail
                    if (previousEmail != resolvedEmail) {
                        backups = emptyList()
                    }
                    if (resolvedEmail.isNotBlank()) {
                        lastLoadedEmail = resolvedEmail
                        cloudPrefs.saveConnectedAccount(resolvedEmail, resolvedName)
                        reportSuccess("Connected to $resolvedEmail")
                    } else {
                        reportSuccess("Google Drive connected")
                    }
                    pendingAccountEmail = null
                    GoogleDriveBackupClient.listBackups(session.accessToken)
                        .onSuccess { backups = it }
                        .onFailure { err ->
                            if (!handleUnauthorized(err)) {
                                reportError(err.message ?: "Connected, could not list backups yet")
                            }
                        }
                }
                PendingDriveAction.LIST -> {
                    GoogleDriveBackupClient.listBackups(session.accessToken)
                        .onSuccess {
                            lastErrorBanner = null
                            backups = it
                        }
                        .onFailure { err ->
                            if (!handleUnauthorized(err)) {
                                reportError(err.message ?: "Failed to list Drive backups")
                            }
                        }
                }
                PendingDriveAction.UPLOAD -> {
                    val json = BackupManager.exportJson(database)
                    val fileName = "elvora_backup_${DateUtils.timestampForFile()}.json"
                    cloudPrefs.setBackupStatus(BackupRunStatus.RUNNING)
                    GoogleDriveBackupClient.uploadBackup(session.accessToken, fileName, json)
                        .onSuccess { uploaded ->
                            cloudPrefs.recordBackupSuccess(uploaded.name, uploaded.sizeBytes)
                            reportSuccess("Backed up to Google Drive (${formatBytes(uploaded.sizeBytes)})")
                            GoogleDriveBackupClient.listBackups(session.accessToken).onSuccess { backups = it }
                        }
                        .onFailure { err ->
                            if (!handleUnauthorized(err)) {
                                val msg = err.message ?: "Drive backup failed"
                                cloudPrefs.setBackupStatus(BackupRunStatus.FAILED, msg)
                                reportError(msg)
                            }
                        }
                }
                PendingDriveAction.RESTORE_LATEST -> {
                    GoogleDriveBackupClient.listBackups(session.accessToken)
                        .onSuccess { list ->
                            backups = list
                            val latest = list.firstOrNull()
                            if (latest != null) {
                                lastErrorBanner = null
                                restoreTarget = latest
                            } else {
                                reportError("No Google Drive backup found yet.")
                            }
                        }
                        .onFailure { err ->
                            if (!handleUnauthorized(err)) {
                                reportError(err.message ?: "Failed to check Drive backups")
                            }
                        }
                }
                PendingDriveAction.RESTORE -> {
                    val target = file ?: return
                    GoogleDriveBackupClient.downloadBackupJson(session.accessToken, target.id)
                        .onSuccess { json ->
                            try {
                                val count = BackupManager.importJson(database, json)
                                reportSuccess("Restored $count records from Google Drive")
                            } catch (e: Exception) {
                                reportError("Invalid backup file: ${e.message}")
                            }
                        }
                        .onFailure { err ->
                            if (!handleUnauthorized(err)) {
                                reportError(err.message ?: "Drive restore failed")
                            }
                        }
                }
                PendingDriveAction.DELETE -> {
                    val target = file ?: return
                    GoogleDriveBackupClient.deleteBackup(session.accessToken, target.id)
                        .onSuccess {
                            backups = backups.filterNot { it.id == target.id }
                            reportSuccess("Deleted cloud backup")
                        }
                        .onFailure { err ->
                            if (!handleUnauthorized(err)) {
                                reportError(err.message ?: "Delete failed")
                            }
                        }
                }
            }
        } finally {
            isBusy = false
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val pending = readPendingAction()
        val fallbackEmail = pendingAccountEmail ?: cloudState.signedInEmail.takeIf { it.isNotBlank() }
        clearPendingConsentState()
        if (pending == null) return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_CANCELED && result.data == null) {
            reportError("Google Drive connection cancelled.")
            return@rememberLauncherForActivityResult
        }
        authManager.extractSessionFromConsentResult(result.data, fallbackEmail)
            .onSuccess { session ->
                scope.launch { runDriveAction(session, pending.first, pending.second, allowReauthRetry = false) }
            }
            .onFailure {
                reportError(GoogleAuthManager.formatAuthError(it))
            }
    }

    launchConsentRequest = { action, file, accountEmail, pendingIntent ->
        pendingAccountEmail = accountEmail
        pendingActionName = action.name
        pendingFileId = file?.id
        pendingFileName = file?.name
        pendingFileModifiedTime = file?.modifiedTime
        pendingFileSizeBytes = file?.sizeBytes ?: 0L
        try {
            consentLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
        } catch (_: Exception) {
            clearPendingConsentState()
            onMessage("Could not open Google Drive permission screen.", true)
        }
    }

    fun triggerDriveAction(
        action: PendingDriveAction,
        accountEmail: String? = cloudState.signedInEmail.takeIf { it.isNotBlank() },
        file: DriveBackupFile? = null,
    ) {
        if (action != PendingDriveAction.CONNECT && accountEmail.isNullOrBlank()) {
            onMessage("Connect a Google account first.", true)
            return
        }
        scope.launch {
            isBusy = true
            val authRes = try {
                authManager.authorizeDriveAppData(accountEmail)
            } finally {
                isBusy = false
            }
            authRes.onSuccess { outcome ->
                when (outcome) {
                    is DriveAuthOutcome.Ready -> runDriveAction(outcome.session, action, file)
                    is DriveAuthOutcome.NeedsConsent -> {
                        launchConsentRequest?.invoke(action, file, accountEmail, outcome.pendingIntent)
                    }
                }
            }.onFailure {
                reportError(GoogleAuthManager.formatAuthError(it))
            }
        }
    }

    val accountPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val chosenEmail = authManager.extractChosenAccountEmail(result.data)
        if (chosenEmail == null) {
            onMessage("No Google account selected.", true)
            return@rememberLauncherForActivityResult
        }
        pendingAccountEmail = chosenEmail
        triggerDriveAction(PendingDriveAction.CONNECT, accountEmail = chosenEmail)
    }

    fun launchAccountPicker(currentEmail: String? = null) {
        try {
            accountPickerLauncher.launch(authManager.createAccountPickerIntent(currentEmail))
        } catch (_: ActivityNotFoundException) {
            onMessage("No Google account picker found on this device. Install or enable Google Play Services.", true)
        }
    }

    LaunchedEffect(cloudState.signedInEmail) {
        val email = cloudState.signedInEmail
        if (email.isBlank() || email == lastLoadedEmail) return@LaunchedEffect
        lastLoadedEmail = email
        val outcome = authManager.authorizeDriveAppData(email).getOrNull()
        if (outcome is DriveAuthOutcome.Ready) {
            isBusy = true
            try {
                GoogleDriveBackupClient.listBackups(outcome.session.accessToken)
                    .onSuccess { backups = it }
            } finally {
                isBusy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                Text("← Back to More", color = ElvoraColors.ForestGlow)
            }
            Text("Google Account & Backup", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
            Text(
                "Connect your Google account to save and restore backups privately in Google Drive.",
                style = MaterialTheme.typography.bodySmall,
                color = ElvoraColors.TextSecondary,
            )
        }

        lastErrorBanner?.let { errorText ->
            item {
                ElvoraCard(
                    borderColor = ElvoraColors.RedAlert.copy(alpha = 0.6f),
                    containerColor = ElvoraColors.RedAlert.copy(alpha = 0.1f),
                ) {
                    Text("Last Drive Error", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.RedAlert)
                    Spacer(Modifier.height(4.dp))
                    Text(errorText, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = { lastErrorBanner = null },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text("Dismiss", color = ElvoraColors.ForestGlow)
                    }
                }
            }
        }

        // Google Account Connection Card
        item {
            ElvoraCard(
                borderColor = if (cloudState.isSignedIn) ElvoraColors.ForestBright.copy(alpha = 0.45f) else ElvoraColors.BorderSubtle,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (cloudState.isSignedIn) ElvoraColors.ForestSoft else ElvoraColors.SurfaceElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (cloudState.isSignedIn) {
                                Text(
                                    cloudState.displayName.firstOrNull()?.uppercase() ?: "G",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = ElvoraColors.ForestGlow,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Icon(Icons.Outlined.AccountCircle, null, tint = ElvoraColors.TextSecondary, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                if (cloudState.isSignedIn) cloudState.displayName.ifBlank { "Google Account" } else "Not connected",
                                style = MaterialTheme.typography.titleMedium,
                                color = ElvoraColors.TextPrimary,
                            )
                            Text(
                                if (cloudState.isSignedIn) cloudState.signedInEmail else "Tap below to choose a Google account",
                                style = MaterialTheme.typography.bodySmall,
                                color = ElvoraColors.TextSecondary,
                            )
                        }
                    }
                    StatusChip(
                        if (cloudState.isSignedIn) "Connected" else "Offline",
                        if (cloudState.isSignedIn) ElvoraColors.ForestBright else ElvoraColors.BlueInfo,
                    )
                }

                Spacer(Modifier.height(14.dp))
                if (cloudState.isSignedIn) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { launchAccountPicker(cloudState.signedInEmail) },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Switch Account", color = ElvoraColors.ForestGlow)
                        }
                        OutlinedButton(
                            onClick = {
                                val disconnectedEmail = cloudState.signedInEmail
                                clearPendingConsentState()
                                lastLoadedEmail = null
                                cloudPrefs.clearAccount()
                                CloudBackupWorker.cancel(context)
                                backups = emptyList()
                                scope.launch {
                                    isBusy = true
                                    try {
                                        val revokeRes = authManager.revokeDriveAccess(disconnectedEmail)
                                        if (revokeRes.isSuccess) {
                                            onMessage("Google Drive disconnected and access revoked", false)
                                        } else {
                                            onMessage("Google Drive disconnected locally (revoke online if needed)", false)
                                        }
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Disconnect Google Drive", color = ElvoraColors.RedAlert)
                        }
                    }
                } else {
                    Button(
                        onClick = { launchAccountPicker() },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                    ) {
                        if (isBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("Connect Google Drive")
                    }
                }
            }
        }

        // Drive Backup Controls
        if (cloudState.isSignedIn) {
            item {
                ElvoraCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Google Drive Backup", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                            Text(
                                if (cloudState.lastBackupMillis > 0L) {
                                    "Last backup: ${formatMillis(cloudState.lastBackupMillis)} (${formatBytes(cloudState.lastBackupSizeBytes)})"
                                } else {
                                    "No cloud backup uploaded yet"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ElvoraColors.TextSecondary,
                            )
                            when (cloudState.backupStatus) {
                                BackupRunStatus.RUNNING -> Text(
                                    "Backup in progress...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.ForestGlow,
                                )
                                BackupRunStatus.NEEDS_REAUTH -> Text(
                                    "Reauthorization needed — tap Backup Now to reconnect.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.AmberWarning,
                                )
                                BackupRunStatus.FAILED -> Text(
                                    cloudState.lastBackupError.ifBlank { "Last backup attempt failed." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.RedAlert,
                                )
                                BackupRunStatus.IDLE, BackupRunStatus.SUCCEEDED -> Unit
                            }
                        }
                        if (cloudState.lastBackupMillis > 0L) {
                            Icon(Icons.Outlined.CloudDone, null, tint = ElvoraColors.ForestBright)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { triggerDriveAction(PendingDriveAction.UPLOAD) },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.CloudUpload, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup Now")
                        }
                        OutlinedButton(
                            onClick = { triggerDriveAction(PendingDriveAction.LIST) },
                            enabled = !isBusy,
                        ) {
                            Icon(Icons.Outlined.Refresh, "Refresh", tint = ElvoraColors.ForestGlow, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val latest = backups.firstOrNull()
                            if (latest != null) {
                                restoreTarget = latest
                            } else {
                                triggerDriveAction(PendingDriveAction.RESTORE_LATEST)
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Restore, null, tint = ElvoraColors.ForestGlow, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore Backup", color = ElvoraColors.ForestGlow)
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Auto-Backup", style = MaterialTheme.typography.bodyLarge, color = ElvoraColors.TextPrimary)
                            Text("Runs once per day when connected to internet", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                        }
                        Switch(
                            checked = cloudState.autoBackupEnabled,
                            onCheckedChange = { enabled ->
                                cloudPrefs.setAutoBackupEnabled(enabled)
                                if (enabled) {
                                    CloudBackupWorker.schedule(context)
                                    onMessage("Daily Google Drive auto-backup enabled", false)
                                } else {
                                    CloudBackupWorker.cancel(context)
                                    onMessage("Auto-backup turned off", false)
                                }
                            },
                        )
                    }
                    if (cloudState.autoBackupEnabled) {
                        Spacer(Modifier.height(8.dp))
                        Text("Auto-backup retention", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(10, 30, 60).forEach { count ->
                                FilterChip(
                                    selected = cloudState.retentionCount == count,
                                    onClick = { cloudPrefs.setRetentionCount(count) },
                                    label = { Text("Keep $count") },
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "Cloud Snapshots (${backups.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElvoraColors.TextPrimary,
                )
            }

            if (isBusy && backups.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElvoraColors.ForestBright)
                    }
                }
            } else if (backups.isEmpty()) {
                item {
                    ElvoraCard {
                        Text(
                            "No Drive backups found yet. Tap \"Backup Now\" to store your farm data in your private Google Drive appDataFolder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElvoraColors.TextSecondary,
                        )
                    }
                }
            } else {
                items(backups, key = { it.id }) { file ->
                    ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                                Text(
                                    "${formatDriveTimestamp(file.modifiedTime)}  •  ${formatBytes(file.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.TextSecondary,
                                )
                            }
                            Row {
                                IconButton(onClick = { restoreTarget = file }, enabled = !isBusy) {
                                    Icon(Icons.Outlined.Restore, "Restore", tint = ElvoraColors.ForestGlow)
                                }
                                IconButton(onClick = { deleteTarget = file }, enabled = !isBusy) {
                                    Icon(Icons.Outlined.DeleteOutline, "Delete", tint = ElvoraColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Privacy info card (replaces confusing Web Client ID gate)
        item {
            ElvoraCard(containerColor = ElvoraColors.SurfaceElevated) {
                Text("Privacy & Storage", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Backups are stored only in Elvora's hidden Google Drive appDataFolder — this app cannot view or modify your personal Drive files. Core features and local JSON backup work 100% offline without connecting Google.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextSecondary,
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    restoreTarget?.let { target ->
        ConfirmActionDialog(
            title = "Restore from Google Drive?",
            message = "This will replace current local farm records with ${target.name}. Export a local JSON backup first if unsure.",
            confirmLabel = "Restore",
            destructive = true,
            onConfirm = {
                restoreTarget = null
                triggerDriveAction(PendingDriveAction.RESTORE, file = target)
            },
            onDismiss = { restoreTarget = null },
        )
    }

    deleteTarget?.let { target ->
        ConfirmActionDialog(
            title = "Delete Drive Backup?",
            message = "Permanently remove ${target.name} from Google Drive?",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                deleteTarget = null
                triggerDriveAction(PendingDriveAction.DELETE, file = target)
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.ENGLISH, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.ENGLISH, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatMillis(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.ENGLISH).format(Date(millis))

internal fun formatDriveTimestamp(
    isoTimestamp: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (isoTimestamp.isBlank()) return "Unknown date"
    return runCatching {
        val instant = Instant.parse(isoTimestamp.trim())
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH)
            .withZone(zoneId)
            .format(instant)
    }.getOrElse {
        isoTimestamp.replace('T', ' ').take(16)
    }
}
