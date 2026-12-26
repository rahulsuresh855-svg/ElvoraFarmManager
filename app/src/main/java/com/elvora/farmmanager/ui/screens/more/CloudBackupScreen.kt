package com.elvora.farmmanager.ui.screens.more

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.DriveAuthOutcome
import com.elvora.farmmanager.data.cloud.DriveBackupFile
import com.elvora.farmmanager.data.cloud.GoogleAuthManager
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.ui.components.ConfirmActionDialog
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.worker.CloudBackupWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PendingDriveAction { LIST, UPLOAD, RESTORE, DELETE }

@Composable
fun CloudBackupScreen(
    database: ElvoraDatabase,
    cloudPrefs: CloudBackupPreferences,
    onBack: () -> Unit,
    onMessage: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val authManager = remember(context) { GoogleAuthManager(context) }
    val scope = rememberCoroutineScope()
    val cloudState by cloudPrefs.state.collectAsState()

    var clientIdInput by remember(cloudState.webClientIdOverride) {
        mutableStateOf(cloudState.webClientIdOverride)
    }
    var showSetup by remember { mutableStateOf(cloudPrefs.effectiveWebClientId().isBlank()) }
    var isBusy by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<DriveBackupFile>>(emptyList()) }
    var restoreTarget by remember { mutableStateOf<DriveBackupFile?>(null) }
    var deleteTarget by remember { mutableStateOf<DriveBackupFile?>(null) }
    var pendingAction by remember { mutableStateOf<Pair<PendingDriveAction, DriveBackupFile?>?>(null) }

    suspend fun runDriveAction(token: String, action: PendingDriveAction, file: DriveBackupFile?) {
        isBusy = true
        try {
            when (action) {
                PendingDriveAction.LIST -> {
                    GoogleDriveBackupClient.listBackups(token)
                        .onSuccess { backups = it }
                        .onFailure { onMessage(it.message ?: "Failed to list Drive backups", true) }
                }
                PendingDriveAction.UPLOAD -> {
                    val json = BackupManager.exportJson(database)
                    val fileName = "elvora_backup_${DateUtils.timestampForFile()}.json"
                    GoogleDriveBackupClient.uploadBackup(token, fileName, json)
                        .onSuccess { uploaded ->
                            cloudPrefs.recordBackupSuccess(uploaded.name, uploaded.sizeBytes)
                            onMessage("Backed up to Google Drive (${formatBytes(uploaded.sizeBytes)})", false)
                            GoogleDriveBackupClient.listBackups(token).onSuccess { backups = it }
                        }
                        .onFailure { onMessage(it.message ?: "Drive backup failed", true) }
                }
                PendingDriveAction.RESTORE -> {
                    val target = file ?: return
                    GoogleDriveBackupClient.downloadBackupJson(token, target.id)
                        .onSuccess { json ->
                            try {
                                val count = BackupManager.importJson(database, json)
                                onMessage("Restored $count records from Google Drive", false)
                            } catch (e: Exception) {
                                onMessage("Invalid backup file: ${e.message}", true)
                            }
                        }
                        .onFailure { onMessage(it.message ?: "Drive restore failed", true) }
                }
                PendingDriveAction.DELETE -> {
                    val target = file ?: return
                    GoogleDriveBackupClient.deleteBackup(token, target.id)
                        .onSuccess {
                            backups = backups.filterNot { it.id == target.id }
                            onMessage("Deleted cloud backup", false)
                        }
                        .onFailure { onMessage(it.message ?: "Delete failed", true) }
                }
            }
        } finally {
            isBusy = false
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val pending = pendingAction
        pendingAction = null
        if (pending == null) return@rememberLauncherForActivityResult
        authManager.extractTokenFromConsentResult(result.data)
            .onSuccess { token ->
                scope.launch { runDriveAction(token, pending.first, pending.second) }
            }
            .onFailure {
                onMessage(it.message ?: "Drive permission denied", true)
            }
    }

    fun triggerDriveAction(action: PendingDriveAction, file: DriveBackupFile? = null) {
        if (!cloudState.isSignedIn) {
            onMessage("Sign in with Google first.", true)
            return
        }
        scope.launch {
            isBusy = true
            val authRes = authManager.authorizeDriveAppData()
            isBusy = false
            authRes.onSuccess { outcome ->
                when (outcome) {
                    is DriveAuthOutcome.Token -> runDriveAction(outcome.accessToken, action, file)
                    is DriveAuthOutcome.NeedsConsent -> {
                        pendingAction = action to file
                        consentLauncher.launch(IntentSenderRequest.Builder(outcome.pendingIntent).build())
                    }
                }
            }.onFailure {
                onMessage(it.message ?: "Could not authorize Google Drive", true)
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
                "Sign in with Google to back up your farm data privately in Drive appDataFolder.",
                style = MaterialTheme.typography.bodySmall,
                color = ElvoraColors.TextSecondary,
            )
        }

        // Google Account Card
        item {
            ElvoraCard(borderColor = if (cloudState.isSignedIn) ElvoraColors.ForestBright.copy(alpha = 0.45f) else ElvoraColors.BorderSubtle) {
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
                                if (cloudState.isSignedIn) cloudState.displayName.ifBlank { "Google Account" } else "Not signed in",
                                style = MaterialTheme.typography.titleMedium,
                                color = ElvoraColors.TextPrimary,
                            )
                            Text(
                                if (cloudState.isSignedIn) cloudState.signedInEmail else "Core app works 100% offline without sign-in",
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
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                authManager.signOut()
                                cloudPrefs.clearAccount()
                                CloudBackupWorker.cancel(context)
                                backups = emptyList()
                                onMessage("Signed out of Google", false)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Sign Out", color = ElvoraColors.RedAlert)
                    }
                } else {
                    Button(
                        onClick = {
                            val act = activity
                            if (act == null) {
                                onMessage("Activity unavailable for Google Sign-In.", true)
                                return@Button
                            }
                            scope.launch {
                                isBusy = true
                                val res = authManager.signIn(act, cloudPrefs.effectiveWebClientId())
                                isBusy = false
                                res.onSuccess { account ->
                                    cloudPrefs.saveSignedInAccount(account.email, account.displayName)
                                    onMessage("Signed in as ${account.email}", false)
                                    triggerDriveAction(PendingDriveAction.LIST)
                                }.onFailure { err ->
                                    onMessage(err.message ?: "Google Sign-In failed", true)
                                    if (cloudPrefs.effectiveWebClientId().isBlank()) showSetup = true
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                    ) {
                        if (isBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("Sign in with Google")
                    }
                }
            }
        }

        // Cloud Backup Controls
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
                        }
                        if (cloudState.lastBackupMillis > 0L) {
                            Icon(Icons.Outlined.CloudDone, null, tint = ElvoraColors.ForestBright)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { triggerDriveAction(PendingDriveAction.UPLOAD) },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.CloudUpload, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back Up Now")
                        }
                        OutlinedButton(
                            onClick = { triggerDriveAction(PendingDriveAction.LIST) },
                            enabled = !isBusy,
                        ) {
                            Icon(Icons.Outlined.Refresh, "Refresh", tint = ElvoraColors.ForestGlow, modifier = Modifier.size(18.dp))
                        }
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
                            "No Drive backups found yet. Tap \"Back Up Now\" to save an encrypted-in-transit JSON snapshot to your private Drive appDataFolder.",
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
                                    "${file.modifiedTime.replace('T', ' ').take(16)}  •  ${formatBytes(file.sizeBytes)}",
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

        // Google Cloud Console Setup Card (No hardcoded secrets!)
        item {
            ElvoraCard(containerColor = ElvoraColors.SurfaceElevated) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("OAuth 2.0 Setup (Web Client ID)", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                    IconButton(onClick = { showSetup = !showSetup }) {
                        Icon(if (showSetup) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = ElvoraColors.TextSecondary)
                    }
                }
                AnimatedVisibility(visible = showSetup) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "For security, no OAuth Client ID is hardcoded. To enable Google Sign-In & Drive backup:\n" +
                                "1. Create a project in Google Cloud Console & enable Google Drive API.\n" +
                                "2. Add an Android OAuth client for package com.elvora.farmmanager with your APK SHA-1.\n" +
                                "3. Add a Web application OAuth client and paste its Client ID below (or in strings.xml → google_web_client_id).\n" +
                                "4. Add scope .../auth/drive.appdata on the OAuth consent screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElvoraColors.TextSecondary,
                        )
                        ElvoraTextField(
                            value = clientIdInput,
                            onValueChange = { clientIdInput = it },
                            label = "OAuth 2.0 Web Client ID",
                            placeholder = "123456-abcdef.apps.googleusercontent.com",
                        )
                        Button(
                            onClick = {
                                cloudPrefs.saveWebClientId(clientIdInput)
                                onMessage("Google Web Client ID saved", false)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                        ) { Text("Save Client ID") }
                    }
                }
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
                triggerDriveAction(PendingDriveAction.RESTORE, target)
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
                triggerDriveAction(PendingDriveAction.DELETE, target)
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
