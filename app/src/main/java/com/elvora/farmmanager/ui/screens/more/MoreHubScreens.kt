package com.elvora.farmmanager.ui.screens.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AssignmentReturn
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.ElvoraApplication
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.data.ai.AiAdvisorEngine
import com.elvora.farmmanager.data.backup.BackupManager
import com.elvora.farmmanager.data.export.ReportExporter
import com.elvora.farmmanager.data.local.ElvoraDatabase
import com.elvora.farmmanager.data.local.entity.FarmSettingsEntity
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.domain.model.ExportFormat
import com.elvora.farmmanager.domain.model.InsightSeverity
import com.elvora.farmmanager.domain.model.ReportType
import com.elvora.farmmanager.domain.model.SaleUnit
import com.elvora.farmmanager.ui.components.ConfirmActionDialog
import com.elvora.farmmanager.ui.components.DropdownSelector
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState
import com.elvora.farmmanager.worker.FarmReminderWorker
import kotlinx.coroutines.launch

@Composable
fun MoreScreen(
    state: FarmDataState,
    signedInEmail: String = "",
    onOpenInventory: () -> Unit,
    onOpenReturns: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenAiAdvisor: () -> Unit,
    onOpenProducts: () -> Unit,
    onOpenCloudBackup: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("More Modules", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
            Text("Inventory, wastage, exports, AI advisor & farm settings", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
        }
        item {
            MoreMenuRow(
                icon = Icons.Outlined.Inventory2,
                title = "Inventory Management",
                subtitle = "${state.inventoryItems.size} items • ${state.lowStockItems.size} low stock alert(s)",
                accent = ElvoraColors.ForestBright,
                onClick = onOpenInventory,
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.AutoMirrored.Outlined.AssignmentReturn,
                title = "Returns & Wastage",
                subtitle = "${state.returns.size} logged • Auto stock reconciliation",
                accent = ElvoraColors.AmberWarning,
                onClick = onOpenReturns,
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.Outlined.Assessment,
                title = "Reports & Exports",
                subtitle = "PDF, CSV & Excel (.xlsx) statements",
                accent = ElvoraColors.BlueInfo,
                onClick = onOpenReports,
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "AI Business Advisor",
                subtitle = "Offline analytics on yield, costs & margins",
                accent = ElvoraColors.ForestGlow,
                onClick = onOpenAiAdvisor,
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.Outlined.LocalOffer,
                title = "Products & Pricing",
                subtitle = "${state.products.size} mushroom products & pack sizes",
                accent = ElvoraColors.ForestBright,
                onClick = onOpenProducts,
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.Outlined.CloudUpload,
                title = "Google Account & Backup",
                subtitle = if (signedInEmail.isNotBlank()) "Connected: $signedInEmail" else "Connect Google account for Drive backup",
                accent = ElvoraColors.BlueInfo,
                onClick = onOpenCloudBackup,
            )
        }
        item {
            MoreMenuRow(
                icon = Icons.Outlined.Settings,
                title = "Settings, Reminders & Backup",
                subtitle = "Farm profile, INR defaults, JSON backup, sample data",
                accent = ElvoraColors.TextSecondary,
                onClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun MoreMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
) {
    ElvoraCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = ElvoraColors.TextMuted)
        }
    }
}

@Composable
fun ReportsScreen(
    state: FarmDataState,
    onBack: () -> Unit,
    onMessage: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                Text("← Back to More", color = ElvoraColors.ForestGlow)
            }
            Text("Reports & Exports", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
            Text("Export genuine PDF, CSV, and Excel (.xlsx) files offline", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
        }
        items(ReportType.entries) { reportType ->
            ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                Text(reportType.title, style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(3.dp))
                Text(reportType.description, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        OutlinedButton(
                            onClick = {
                                try {
                                    ReportExporter.exportAndShareReport(context, state, reportType, fmt)
                                    onMessage("Exported ${reportType.title} (${fmt.label})", false)
                                } catch (e: Exception) {
                                    onMessage("Export failed: ${e.message}", true)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        ) {
                            Text(
                                when (fmt) {
                                    ExportFormat.PDF -> "PDF"
                                    ExportFormat.CSV -> "CSV"
                                    ExportFormat.EXCEL -> "Excel"
                                },
                                color = ElvoraColors.ForestGlow,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiAdvisorScreen(
    state: FarmDataState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val insights = remember(state.harvests, state.sales, state.payments, state.expenses, state.batches, state.returns, state.inventoryItems) {
        AiAdvisorEngine.analyzeOffline(state)
    }
    var aiNarrative by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var isLoadingAi by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secureStore = remember(context) {
        (context.applicationContext as? ElvoraApplication)?.secureCredentialStore
    }
    val effectiveApiKey = remember(state.settings.aiApiKey, state.settings.updatedAt) {
        secureStore?.getAiApiKey().orEmpty().ifBlank { state.settings.aiApiKey }
    }
    val hasApiKey = effectiveApiKey.isNotBlank()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                Text("← Back to More", color = ElvoraColors.ForestGlow)
            }
            Text("AI Business Advisor", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
            Text("All insights are computed strictly from your real Room database records.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
        }

        // Optional Cloud AI Summary card
        item {
            ElvoraCard(containerColor = ElvoraColors.SurfaceElevated, borderColor = ElvoraColors.ForestPrimary.copy(alpha = 0.45f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Optional Cloud AI Summary", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                    StatusChip(
                        if (hasApiKey) "Key Configured" else "Offline Mode",
                        if (hasApiKey) ElvoraColors.ForestBright else ElvoraColors.BlueInfo,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Core analytics below work 100% offline with zero API key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (!hasApiKey) {
                                onOpenSettings()
                            } else {
                                scope.launch {
                                    isLoadingAi = true
                                    aiError = null
                                    val res = AiAdvisorEngine.generateOptionalAiNarrative(state, apiKeyOverride = effectiveApiKey)
                                    res.onSuccess { aiNarrative = it }.onFailure { aiError = it.message }
                                    isLoadingAi = false
                                }
                            }
                        },
                        enabled = !isLoadingAi,
                        colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                    ) {
                        if (isLoadingAi) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text(if (hasApiKey) "Generate AI Summary" else "Configure API Key")
                    }
                }
                if (aiError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(aiError!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
                }
                if (aiNarrative != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(aiNarrative!!, color = ElvoraColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        items(insights, key = { it.id }) { insight ->
            val color = when (insight.severity) {
                InsightSeverity.CRITICAL -> ElvoraColors.RedAlert
                InsightSeverity.WARNING -> ElvoraColors.AmberWarning
                InsightSeverity.POSITIVE -> ElvoraColors.ForestBright
                InsightSeverity.INFO -> ElvoraColors.BlueInfo
            }
            ElvoraCard(contentPadding = PaddingValues(14.dp), borderColor = color.copy(alpha = 0.4f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(insight.category.label, color)
                    Text(insight.severity.label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(insight.title, style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(insight.evidence, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                Text("Action: ${insight.recommendation}", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.ForestGlow)
            }
        }
    }
}

@Composable
fun ProductsScreen(
    state: FarmDataState,
    onBack: () -> Unit,
    onSaveProduct: (ProductEntity) -> Unit,
) {
    var editing by remember { mutableStateOf<ProductEntity?>(null) }
    var showNew by remember { mutableStateOf(false) }
    val sym = state.settings.currencySymbol

    Scaffold(
        containerColor = ElvoraColors.CharcoalBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNew = true },
                containerColor = ElvoraColors.ForestPrimary,
                contentColor = Color.White,
            ) { Icon(Icons.Outlined.Add, "Add Product") }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                    Text("← Back to More", color = ElvoraColors.ForestGlow)
                }
                Text("Products & Pricing", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                Text("Updating prices never overwrites historical invoices.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
            }
            items(state.products, key = { it.id }) { prod ->
                ElvoraCard(onClick = { editing = prod }, contentPadding = PaddingValues(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(prod.name, style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                            Text("${prod.variety} • Default pack: ${prod.packWeightGrams}g", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                        }
                        StatusChip(prod.defaultUnit, ElvoraColors.ForestGlow)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${MoneyUtils.formatInr(prod.pricePerKgPaise, sym)}/kg", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextPrimary)
                        Text("${MoneyUtils.formatInr(prod.pricePerPackPaise, sym)}/pack", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextPrimary)
                        Text("${MoneyUtils.formatInr(prod.pricePerGramPaise, sym)}/g", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                    }
                }
            }
        }
    }

    if (showNew || editing != null) {
        ProductFormSheet(
            existing = editing,
            currencySymbol = sym,
            onDismiss = { showNew = false; editing = null },
            onSave = {
                onSaveProduct(it)
                showNew = false
                editing = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductFormSheet(
    existing: ProductEntity?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (ProductEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var variety by remember { mutableStateOf(existing?.variety ?: "Pleurotus") }
    var unit by remember { mutableStateOf(SaleUnit.fromName(existing?.defaultUnit ?: "PACK")) }
    var packGrams by remember { mutableStateOf((existing?.packWeightGrams ?: 100L).toString()) }
    var priceKg by remember { mutableStateOf(MoneyUtils.paiseToInputString(existing?.pricePerKgPaise ?: 30000L)) }
    var pricePack by remember { mutableStateOf(MoneyUtils.paiseToInputString(existing?.pricePerPackPaise ?: 4000L)) }
    var priceGram by remember { mutableStateOf(MoneyUtils.paiseToInputString(existing?.pricePerGramPaise ?: 35L)) }
    var err by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = ElvoraColors.SurfaceCard) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (existing == null) "Add Product" else "Edit Product Pricing", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)
            ElvoraTextField(name, { name = it }, "Product Name *")
            ElvoraTextField(variety, { variety = it }, "Variety / Species")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DropdownSelector("Default Unit", unit.label, SaleUnit.entries, { it.label }, { unit = it }, Modifier.weight(1f))
                ElvoraTextField(packGrams, { packGrams = it.filter(Char::isDigit) }, "Pack Weight (g)", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ElvoraTextField(priceKg, { priceKg = it }, "Per kg", prefix = currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ElvoraTextField(pricePack, { pricePack = it }, "Per pack", prefix = currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ElvoraTextField(priceGram, { priceGram = it }, "Per g", prefix = currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            if (err != null) Text(err!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    if (name.isBlank()) {
                        err = "Product name is required."
                        return@Button
                    }
                    onSave(
                        (existing ?: ProductEntity(name = name.trim())).copy(
                            name = name.trim(),
                            variety = variety.trim(),
                            defaultUnit = unit.name,
                            packWeightGrams = (packGrams.toLongOrNull() ?: 100L).coerceAtLeast(10L),
                            pricePerKgPaise = MoneyUtils.parseRupeesToPaise(priceKg) ?: 30000L,
                            pricePerPackPaise = MoneyUtils.parseRupeesToPaise(pricePack) ?: 4000L,
                            pricePerGramPaise = MoneyUtils.parseRupeesToPaise(priceGram) ?: 35L,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
            ) { Text("Save Product") }
        }
    }
}

@Composable
fun SettingsScreen(
    state: FarmDataState,
    database: ElvoraDatabase,
    onBack: () -> Unit,
    onSaveSettings: (FarmSettingsEntity) -> Unit,
    onLoadSampleData: () -> Unit,
    onClearAllData: () -> Unit,
    onMessage: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secureStore = remember(context) {
        (context.applicationContext as? ElvoraApplication)?.secureCredentialStore
    }
    val s = state.settings

    var farmName by remember(s.updatedAt) { mutableStateOf(s.farmName) }
    var ownerName by remember(s.updatedAt) { mutableStateOf(s.ownerName) }
    var phone by remember(s.updatedAt) { mutableStateOf(s.phone) }
    var address by remember(s.updatedAt) { mutableStateOf(s.address) }
    var gst by remember(s.updatedAt) { mutableStateOf(s.gstNumber) }
    var defaultPackGrams by remember(s.updatedAt) { mutableStateOf(s.defaultPackWeightGrams.toString()) }
    var defaultPriceKg by remember(s.updatedAt) { mutableStateOf(MoneyUtils.paiseToInputString(s.defaultPricePerKgPaise)) }
    var defaultPricePack by remember(s.updatedAt) { mutableStateOf(MoneyUtils.paiseToInputString(s.defaultPricePerPackPaise)) }
    var allowNegative by remember(s.updatedAt) { mutableStateOf(s.allowNegativeInventory) }
    var lowStockAlerts by remember(s.updatedAt) { mutableStateOf(s.lowStockNotificationsEnabled) }
    var harvestReminder by remember(s.updatedAt) { mutableStateOf(s.harvestReminderEnabled) }
    var aiKey by remember(s.updatedAt) {
        mutableStateOf(secureStore?.getAiApiKey().orEmpty().ifBlank { s.aiApiKey })
    }
    var showAiKey by remember { mutableStateOf(false) }
    var aiEndpoint by remember(s.updatedAt) { mutableStateOf(s.aiEndpoint) }
    var aiModel by remember(s.updatedAt) { mutableStateOf(s.aiModel) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                        ?: throw IllegalArgumentException("Could not read file")
                    val restored = BackupManager.importJson(database, json)
                    onMessage("Restored $restored records from backup", false)
                } catch (e: Exception) {
                    onMessage("Restore failed: ${e.message}", true)
                }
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
            Text("Settings & Backup", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
        }

        item {
            ElvoraCard {
                Text("Farm Profile (INR ₹)", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(farmName, { farmName = it }, "Farm Name")
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(ownerName, { ownerName = it }, "Owner Name")
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(phone, { phone = it }, "Phone", keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(address, { address = it }, "Address")
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(gst, { gst = it }, "GST Number (optional)")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ElvoraTextField(defaultPackGrams, { defaultPackGrams = it.filter(Char::isDigit) }, "Pack (g)", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    ElvoraTextField(defaultPriceKg, { defaultPriceKg = it }, "Rate/kg", prefix = s.currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ElvoraTextField(defaultPricePack, { defaultPricePack = it }, "Rate/pack", prefix = s.currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
            }
        }

        item {
            ElvoraCard {
                Text("Inventory & Notifications", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                ToggleRow("Allow negative inventory", "Override stock guard during sales", allowNegative) { allowNegative = it }
                ToggleRow("Low-stock notifications", "Periodic WorkManager alerts", lowStockAlerts) { lowStockAlerts = it }
                ToggleRow("Daily harvest reminder", "Notify when fruiting batches have no harvest", harvestReminder) { harvestReminder = it }
            }
        }

        item {
            ElvoraCard {
                Text("Optional AI Advisor API", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Text("Leave blank to keep 100% offline local analytics. Stored encrypted on this device and never exported in backups.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(
                    value = aiKey,
                    onValueChange = { aiKey = it },
                    label = "API Key (optional)",
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (showAiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showAiKey = !showAiKey }) {
                            Icon(
                                imageVector = if (showAiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showAiKey) "Hide API key" else "Show API key",
                                tint = ElvoraColors.TextSecondary,
                            )
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(aiEndpoint, { aiEndpoint = it }, "Endpoint URL (default OpenAI-compatible)")
                Spacer(Modifier.height(8.dp))
                ElvoraTextField(aiModel, { aiModel = it }, "Model (default gpt-4o-mini)")
            }
        }

        item {
            Button(
                onClick = {
                    val trimmedKey = aiKey.trim()
                    if (secureStore != null) {
                        val saved = secureStore.saveAiApiKey(trimmedKey)
                        if (!saved && trimmedKey.isNotEmpty()) {
                            onMessage("Could not store API key securely in Android Keystore.", true)
                        }
                    }
                    val updated = s.copy(
                        farmName = farmName.trim().ifBlank { "Elvora Oyster Mushroom Farm" },
                        ownerName = ownerName.trim(),
                        phone = phone.trim(),
                        address = address.trim(),
                        gstNumber = gst.trim(),
                        defaultPackWeightGrams = (defaultPackGrams.toLongOrNull() ?: 100L).coerceAtLeast(10L),
                        defaultPricePerKgPaise = MoneyUtils.parseRupeesToPaise(defaultPriceKg) ?: s.defaultPricePerKgPaise,
                        defaultPricePerPackPaise = MoneyUtils.parseRupeesToPaise(defaultPricePack) ?: s.defaultPricePerPackPaise,
                        allowNegativeInventory = allowNegative,
                        lowStockNotificationsEnabled = lowStockAlerts,
                        harvestReminderEnabled = harvestReminder,
                        // Never persist plaintext API keys into Room or portable backups.
                        aiApiKey = "",
                        aiEndpoint = aiEndpoint.trim(),
                        aiModel = aiModel.trim(),
                    )
                    onSaveSettings(updated)
                    if (lowStockAlerts || harvestReminder) FarmReminderWorker.schedule(context)
                    else FarmReminderWorker.cancel(context)
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
            ) { Text("Save Settings") }
        }

        item {
            ElvoraCard {
                Text("Backup & Restore (JSON)", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    BackupManager.exportAndShare(context, database)
                                    onMessage("Backup exported", false)
                                } catch (e: Exception) {
                                    onMessage("Backup failed: ${e.message}", true)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Export Backup", color = ElvoraColors.ForestGlow) }
                    OutlinedButton(
                        onClick = { importBackupLauncher.launch("application/json") },
                        modifier = Modifier.weight(1f),
                    ) { Text("Restore JSON", color = ElvoraColors.BlueInfo) }
                }
            }
        }

        item {
            ElvoraCard {
                Text("Data Management", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onLoadSampleData, modifier = Modifier.weight(1f)) {
                        Text("Load Sample Data", color = ElvoraColors.ForestGlow)
                    }
                    OutlinedButton(onClick = { showClearConfirm = true }, modifier = Modifier.weight(1f)) {
                        Text("Clear All Data", color = ElvoraColors.RedAlert)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showClearConfirm) {
        ConfirmActionDialog(
            title = "Clear All Farm Records?",
            message = "This permanently deletes all customers, sales, payments, harvests, batches, expenses, returns and resets stock to 0. Export a JSON backup first!",
            confirmLabel = "Clear Everything",
            destructive = true,
            onConfirm = {
                onClearAllData()
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = ElvoraColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
