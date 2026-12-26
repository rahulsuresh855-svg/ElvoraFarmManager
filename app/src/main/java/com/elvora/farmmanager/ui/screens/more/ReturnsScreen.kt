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
import androidx.compose.material.icons.automirrored.outlined.AssignmentReturn
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.data.local.entity.SaleWithDetails
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.ui.components.DatePickerField
import com.elvora.farmmanager.ui.components.DropdownSelector
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.EmptyStateCard
import com.elvora.farmmanager.ui.components.MetricRow
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState

@Composable
fun ReturnsScreen(
    state: FarmDataState,
    onBack: () -> Unit,
    onRecordReturn: (
        returnDate: Long,
        type: ReturnType,
        saleId: Long?,
        saleItemId: Long?,
        customerId: Long?,
        batchId: Long?,
        inventoryItemId: Long?,
        quantityWeightGrams: Long,
        unitCountScaled: Long,
        refundAmountPaise: Long,
        restock: Boolean,
        reason: String,
        notes: String,
    ) -> Unit,
) {
    var showForm by remember { mutableStateOf(false) }
    val sym = state.settings.currencySymbol
    val rec = remember(state.harvests, state.saleItems, state.sales, state.returns, state.inventoryItems) {
        state.stockReconciliation()
    }

    Scaffold(
        containerColor = ElvoraColors.CharcoalBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showForm = true },
                containerColor = ElvoraColors.ForestPrimary,
                contentColor = Color.White,
            ) { Icon(Icons.Outlined.Add, "Record Return or Wastage") }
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
                Text("Returns & Wastage", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                Text("Automatic reconciliation of harvested, sold, returned & wasted stock", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
            }

            item {
                ElvoraCard(containerColor = ElvoraColors.SurfaceElevated, borderColor = ElvoraColors.ForestPrimary.copy(alpha = 0.5f)) {
                    Text("Mushroom Stock Reconciliation", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    MetricRow("Total Harvested (Salable)", WeightUtils.formatKg(rec.harvestedGrams), ElvoraColors.ForestGlow)
                    MetricRow("Gross Sold", "-${WeightUtils.formatKg(rec.soldGrossGrams)}")
                    MetricRow("Customer Returns (Restocked)", "+${WeightUtils.formatKg(rec.restockedReturnedGrams)}", ElvoraColors.BlueInfo)
                    MetricRow("Unsold Mushroom", "-${WeightUtils.formatKg(rec.unsoldRecordedGrams)}", ElvoraColors.AmberWarning)
                    MetricRow("Spoiled / Contaminated", "-${WeightUtils.formatKg(rec.wastageAndSpoilageGrams)}", ElvoraColors.RedAlert)
                    HorizontalDivider(color = ElvoraColors.BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
                    MetricRow("Net Successful Sales", WeightUtils.formatKg(rec.netSoldGrams), ElvoraColors.ForestBright, bold = true)
                    MetricRow("Expected Remaining Stock", WeightUtils.formatKg(rec.expectedRemainingGrams))
                    MetricRow("Actual Recorded Stock", WeightUtils.formatKg(rec.actualStockGrams), bold = true)
                    MetricRow(
                        "Reconciliation Variance",
                        WeightUtils.formatKg(rec.varianceGrams),
                        if (rec.varianceGrams == 0L) ElvoraColors.ForestBright else ElvoraColors.AmberWarning,
                    )
                }
            }

            item { Text("Recorded Entries (${state.returns.size})", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary) }

            if (state.returns.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Outlined.AssignmentReturn,
                        title = "No returns or wastage logged",
                        subtitle = "Log customer returns, unsold stock, spoilage, damaged packaging or contaminated production.",
                        actionLabel = "Record Entry",
                        onAction = { showForm = true },
                    )
                }
            } else {
                items(state.returns, key = { it.id }) { entry ->
                    val type = ReturnType.fromName(entry.type)
                    ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatusChip(
                                type.label,
                                if (type == ReturnType.CUSTOMER_RETURN) ElvoraColors.AmberWarning else ElvoraColors.RedAlert,
                            )
                            Text(DateUtils.formatRelativeOrDate(entry.returnDate), style = MaterialTheme.typography.labelSmall, color = ElvoraColors.TextMuted)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val qtyLabel = if (entry.quantityWeightGrams > 0L) WeightUtils.formatSmart(entry.quantityWeightGrams)
                            else WeightUtils.formatQuantity(entry.unitCountScaled, "units")
                            Text(qtyLabel, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                            if (entry.refundAmountPaise > 0L) {
                                Text("Refund: ${MoneyUtils.formatInr(entry.refundAmountPaise, sym)}", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.RedAlert)
                            }
                        }
                        if (entry.reason.isNotBlank()) {
                            Text(entry.reason, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showForm) {
        RecordReturnSheet(
            customers = state.customers,
            sales = state.salesWithDetails.filter { it.sale.status != "CANCELLED" },
            batches = state.batches,
            inventoryItems = state.inventoryItems,
            currencySymbol = sym,
            onDismiss = { showForm = false },
            onSave = { d, t, sId, siId, cId, bId, invId, wG, uS, ref, restock, reason, notes ->
                onRecordReturn(d, t, sId, siId, cId, bId, invId, wG, uS, ref, restock, reason, notes)
                showForm = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordReturnSheet(
    customers: List<CustomerEntity>,
    sales: List<SaleWithDetails>,
    batches: List<ProductionBatchEntity>,
    inventoryItems: List<InventoryItemEntity>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (Long, ReturnType, Long?, Long?, Long?, Long?, Long?, Long, Long, Long, Boolean, String, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var type by remember { mutableStateOf(ReturnType.CUSTOMER_RETURN) }
    var date by remember { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var weightKgStr by remember { mutableStateOf("") }
    var unitCountStr by remember { mutableStateOf("") }
    var refundStr by remember { mutableStateOf("") }
    var restock by remember { mutableStateOf(false) }
    var customerId by remember { mutableStateOf<Long?>(customers.firstOrNull()?.id) }
    var selectedSaleId by remember { mutableStateOf<Long?>(null) }
    var batchId by remember { mutableStateOf<Long?>(batches.firstOrNull()?.id) }
    var invItemId by remember { mutableStateOf<Long?>(inventoryItems.firstOrNull()?.id) }
    var reason by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    val customerSales = remember(sales, customerId) {
        if (customerId == null) sales else sales.filter { it.sale.customerId == customerId }
    }
    val selectedSale = customerSales.firstOrNull { it.sale.id == selectedSaleId }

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
            Text("Log Return / Wastage", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)
            DropdownSelector("Entry Type", type.label, ReturnType.entries, { it.label }, { type = it })
            DatePickerField("Date", date, { date = it })

            if (type == ReturnType.DAMAGED_PACKAGING) {
                DropdownSelector(
                    label = "Packaging Item",
                    selectedLabel = inventoryItems.firstOrNull { it.id == invItemId }?.name ?: "Select item",
                    items = inventoryItems,
                    itemLabel = { it.name },
                    onSelect = { invItemId = it.id },
                )
                ElvoraTextField(unitCountStr, { unitCountStr = it }, "Damaged Units", keyboardType = KeyboardType.Decimal)
            } else {
                ElvoraTextField(weightKgStr, { weightKgStr = it }, "Weight (kg)", keyboardType = KeyboardType.Decimal, suffix = "kg")
            }

            if (type == ReturnType.CUSTOMER_RETURN) {
                if (customers.isNotEmpty()) {
                    DropdownSelector(
                        label = "Customer",
                        selectedLabel = customers.firstOrNull { it.id == customerId }?.let { it.shopName.ifBlank { it.name } } ?: "Select customer",
                        items = customers,
                        itemLabel = { it.shopName.ifBlank { it.name } },
                        onSelect = {
                            customerId = it.id
                            selectedSaleId = null
                        },
                    )
                }
                if (customerSales.isNotEmpty()) {
                    DropdownSelector(
                        label = "Linked Invoice (optional)",
                        selectedLabel = selectedSale?.let { "${it.sale.invoiceNumber} (${MoneyUtils.formatInr(it.sale.totalPaise, currencySymbol)})" } ?: "None (general return)",
                        items = listOf<SaleWithDetails?>(null) + customerSales,
                        itemLabel = { it?.let { s -> "${s.sale.invoiceNumber} • ${DateUtils.formatShort(s.sale.saleDate)} • ${MoneyUtils.formatInr(s.sale.totalPaise, currencySymbol)}" } ?: "None (general return)" },
                        onSelect = { selectedSaleId = it?.sale?.id },
                    )
                }
                ElvoraTextField(refundStr, { refundStr = it }, "Refund / Credit Adjusted", prefix = currencySymbol, keyboardType = KeyboardType.Decimal)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = restock, onCheckedChange = { restock = it })
                    Text("Resalable condition — restock to inventory", style = MaterialTheme.typography.bodyMedium, color = ElvoraColors.TextPrimary)
                }
            } else if (type == ReturnType.CONTAMINATED_PRODUCTION && batches.isNotEmpty()) {
                DropdownSelector(
                    label = "Batch (optional)",
                    selectedLabel = batches.firstOrNull { it.id == batchId }?.batchCode ?: "None",
                    items = listOf<ProductionBatchEntity?>(null) + batches,
                    itemLabel = { it?.batchCode ?: "None" },
                    onSelect = { batchId = it?.id },
                )
            }

            ElvoraTextField(reason, { reason = it }, "Reason")
            ElvoraTextField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            if (err != null) Text(err!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)

            Button(
                onClick = {
                    val wG = if (type == ReturnType.DAMAGED_PACKAGING) 0L else WeightUtils.parseKgToGrams(weightKgStr) ?: 0L
                    val uS = if (type == ReturnType.DAMAGED_PACKAGING) WeightUtils.parseToScaled(unitCountStr) ?: 0L else 0L
                    if (wG <= 0L && uS <= 0L) {
                        err = "Enter a positive weight or unit count."
                        return@Button
                    }
                    onSave(
                        date,
                        type,
                        if (type == ReturnType.CUSTOMER_RETURN) selectedSale?.sale?.id else null,
                        if (type == ReturnType.CUSTOMER_RETURN) selectedSale?.items?.firstOrNull()?.id else null,
                        if (type == ReturnType.CUSTOMER_RETURN) customerId else null,
                        if (type == ReturnType.CONTAMINATED_PRODUCTION) batchId else null,
                        if (type == ReturnType.DAMAGED_PACKAGING) invItemId else null,
                        wG, uS,
                        MoneyUtils.parseRupeesToPaise(refundStr) ?: 0L,
                        restock, reason.trim(), notes.trim(),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
            ) { Text("Save & Reconcile Stock") }
        }
    }
}
