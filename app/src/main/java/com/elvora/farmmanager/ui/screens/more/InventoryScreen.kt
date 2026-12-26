package com.elvora.farmmanager.ui.screens.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.InventoryItemEntity
import com.elvora.farmmanager.domain.model.InventoryCategory
import com.elvora.farmmanager.domain.model.InventoryTxType
import com.elvora.farmmanager.domain.model.InventoryUnit
import com.elvora.farmmanager.ui.components.DatePickerField
import com.elvora.farmmanager.ui.components.DropdownSelector
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraSegmentedTabs
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.KpiCard
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState

@Composable
fun InventoryScreen(
    state: FarmDataState,
    onBack: () -> Unit,
    onSaveItem: (InventoryItemEntity) -> Unit,
    onAdjustStock: (Long, InventoryTxType, Long, Long, Long, String) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = Stock Items, 1 = History
    var adjustTarget by remember { mutableStateOf<InventoryItemEntity?>(null) }
    var showNewItem by remember { mutableStateOf(false) }
    val sym = state.settings.currencySymbol
    val itemNameMap = remember(state.inventoryItems) { state.inventoryItems.associate { it.id to it.name } }

    Scaffold(
        containerColor = ElvoraColors.CharcoalBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewItem = true },
                containerColor = ElvoraColors.ForestPrimary,
                contentColor = Color.White,
            ) {
                Icon(Icons.Outlined.Add, "Add Inventory Item")
            }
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
                Text("Inventory", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                Text("Spawn, substrate, packaging, bags & finished mushroom stock", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        label = "Stock SKUs",
                        value = "${state.inventoryItems.size}",
                        subtitle = "${state.inventoryTransactions.size} movements",
                        icon = Icons.Outlined.Inventory2,
                        accentColor = ElvoraColors.ForestBright,
                        modifier = Modifier.weight(1f),
                    )
                    KpiCard(
                        label = "Low Stock Alerts",
                        value = "${state.lowStockItems.size}",
                        subtitle = if (state.lowStockItems.isEmpty()) "All stocked" else "Reorder soon",
                        icon = Icons.Outlined.WarningAmber,
                        accentColor = if (state.lowStockItems.isNotEmpty()) ElvoraColors.AmberWarning else ElvoraColors.ForestGlow,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                ElvoraSegmentedTabs(
                    tabs = listOf("Current Stock", "Movements (${state.inventoryTransactions.size})"),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                )
            }

            if (tab == 0) {
                items(state.inventoryItems, key = { "inv_${it.id}" }) { item ->
                    val isMushroom = item.category == InventoryCategory.FINISHED_MUSHROOM.name
                    val isLow = item.lowStockThresholdScaled > 0L && item.quantityScaled <= item.lowStockThresholdScaled
                    val qtyText = if (isMushroom) WeightUtils.formatKg(item.quantityScaled)
                    else WeightUtils.formatQuantity(item.quantityScaled, InventoryUnit.fromName(item.unit).label)
                    val thresholdText = if (isMushroom) WeightUtils.formatKg(item.lowStockThresholdScaled)
                    else WeightUtils.formatQuantity(item.lowStockThresholdScaled, InventoryUnit.fromName(item.unit).label)

                    ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                                }
                                Text(
                                    "${InventoryCategory.fromName(item.category).label} • Alert ≤ $thresholdText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.TextSecondary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    qtyText,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    color = if (isLow) ElvoraColors.AmberWarning else ElvoraColors.ForestGlow,
                                )
                                if (isLow) StatusChip("LOW STOCK", ElvoraColors.AmberWarning)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { adjustTarget = item },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Adjust / Restock / Consume", color = ElvoraColors.ForestGlow)
                            }
                        }
                    }
                }
            } else {
                items(state.inventoryTransactions.take(80), key = { "tx_${it.id}" }) { tx ->
                    val type = InventoryTxType.fromName(tx.type)
                    val itemName = itemNameMap[tx.itemId] ?: "Item #${tx.itemId}"
                    val item = state.inventoryItems.firstOrNull { it.id == tx.itemId }
                    val isMushroom = item?.category == InventoryCategory.FINISHED_MUSHROOM.name
                    val deltaText = (if (tx.quantityDeltaScaled >= 0) "+" else "") + (
                        if (isMushroom) WeightUtils.formatSmart(tx.quantityDeltaScaled)
                        else WeightUtils.formatQuantity(tx.quantityDeltaScaled, item?.unit?.lowercase() ?: "")
                    )

                    ElvoraCard(contentPadding = PaddingValues(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(itemName, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                                Text(
                                    "${type.label} • ${DateUtils.formatRelativeOrDate(tx.transactionDate)}" +
                                        (if (tx.notes.isNotBlank()) " • ${tx.notes}" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.TextSecondary,
                                )
                            }
                            Text(
                                deltaText,
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                color = if (tx.quantityDeltaScaled >= 0) ElvoraColors.ForestBright else ElvoraColors.RedAlert,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    adjustTarget?.let { item ->
        StockAdjustSheet(
            item = item,
            currencySymbol = sym,
            onDismiss = { adjustTarget = null },
            onSubmit = { type, deltaScaled, date, cost, notes ->
                onAdjustStock(item.id, type, deltaScaled, date, cost, notes)
                adjustTarget = null
            },
        )
    }

    if (showNewItem) {
        NewInventoryItemSheet(
            currencySymbol = sym,
            onDismiss = { showNewItem = false },
            onSave = {
                onSaveItem(it)
                showNewItem = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StockAdjustSheet(
    item: InventoryItemEntity,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSubmit: (InventoryTxType, Long, Long, Long, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isMushroom = item.category == InventoryCategory.FINISHED_MUSHROOM.name
    var txType by remember { mutableStateOf(InventoryTxType.PURCHASE_IN) }
    var qtyStr by remember { mutableStateOf("") }
    var costStr by remember { mutableStateOf(MoneyUtils.paiseToInputString(item.unitCostPaise)) }
    var date by remember { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var notes by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = ElvoraColors.SurfaceCard) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Update Stock • ${item.name}", style = MaterialTheme.typography.titleLarge, color = ElvoraColors.TextPrimary)
            DropdownSelector(
                label = "Action",
                selectedLabel = txType.label,
                items = listOf(
                    InventoryTxType.PURCHASE_IN,
                    InventoryTxType.CONSUMPTION_OUT,
                    InventoryTxType.WASTAGE_OUT,
                    InventoryTxType.SPOILAGE_OUT,
                    InventoryTxType.ADJUSTMENT,
                ),
                itemLabel = { it.label },
                onSelect = { txType = it },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ElvoraTextField(
                    value = qtyStr,
                    onValueChange = { qtyStr = it },
                    label = if (isMushroom) "Weight (kg)" else "Qty (${InventoryUnit.fromName(item.unit).label})",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f),
                )
                ElvoraTextField(
                    value = costStr,
                    onValueChange = { costStr = it },
                    label = "Unit Cost",
                    prefix = currencySymbol,
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f),
                )
            }
            DatePickerField("Date", date, { date = it })
            ElvoraTextField(notes, { notes = it }, "Notes")
            if (err != null) Text(err!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    val mag = if (isMushroom) WeightUtils.parseKgToGrams(qtyStr) else WeightUtils.parseToScaled(qtyStr)
                    if (mag == null || mag <= 0L) {
                        err = "Enter a positive quantity."
                        return@Button
                    }
                    val signed = if (txType.isAddition) mag else -mag
                    onSubmit(txType, signed, date, MoneyUtils.parseRupeesToPaise(costStr) ?: 0L, notes.trim())
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
            ) { Text("Confirm Update") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewInventoryItemSheet(
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (InventoryItemEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(InventoryCategory.PACKAGING) }
    var unit by remember { mutableStateOf(InventoryUnit.PIECE) }
    var thresholdStr by remember { mutableStateOf("50") }
    var costStr by remember { mutableStateOf("") }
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
            Text("New Inventory Item", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)
            ElvoraTextField(name, { name = it }, "Item Name *")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DropdownSelector("Category", category.label, InventoryCategory.entries.filter { it != InventoryCategory.FINISHED_MUSHROOM }, { it.label }, { category = it }, Modifier.weight(1f))
                DropdownSelector("Unit", unit.label, InventoryUnit.entries, { it.label }, { unit = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ElvoraTextField(thresholdStr, { thresholdStr = it }, "Low Stock Alert At", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ElvoraTextField(costStr, { costStr = it }, "Unit Cost", prefix = currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            if (err != null) Text(err!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    if (name.isBlank()) {
                        err = "Name is required."
                        return@Button
                    }
                    val sku = "ITM-${System.currentTimeMillis() % 100000}"
                    onSave(
                        InventoryItemEntity(
                            sku = sku,
                            name = name.trim(),
                            category = category.name,
                            unit = unit.name,
                            quantityScaled = 0L,
                            lowStockThresholdScaled = WeightUtils.parseToScaled(thresholdStr) ?: 0L,
                            unitCostPaise = MoneyUtils.parseRupeesToPaise(costStr) ?: 0L,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
            ) { Text("Create Item") }
        }
    }
}
