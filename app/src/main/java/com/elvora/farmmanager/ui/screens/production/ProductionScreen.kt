package com.elvora.farmmanager.ui.screens.production

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.BatchWithFlushes
import com.elvora.farmmanager.data.local.entity.HarvestRecordEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.domain.model.BatchStatus
import com.elvora.farmmanager.domain.model.HarvestSession
import com.elvora.farmmanager.ui.components.ConfirmActionDialog
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraSegmentedTabs
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.EmptyStateCard
import com.elvora.farmmanager.ui.components.KpiCard
import com.elvora.farmmanager.ui.components.MetricRow
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream

@Composable
fun ProductionScreen(
    state: FarmDataState,
    onRecordHarvest: () -> Unit,
    onCreateBatch: () -> Unit,
    onDeleteHarvest: (HarvestRecordEntity) -> Unit,
    onOpenBatchDetail: (Long) -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Harvests, 1 = Batches
    var qrBatch by remember { mutableStateOf<ProductionBatchEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<HarvestRecordEntity?>(null) }
    val today = DateUtils.todayEpochDay()
    val batchCodeMap = remember(state.batches) { state.batches.associate { it.id to it.batchCode } }

    val todayHarvestGrams = remember(state.harvests, today) {
        state.harvests.filter { it.harvestDate == today }.sumOf { it.totalWeightGrams }
    }
    val todayBags = remember(state.harvests, today) {
        state.harvests.filter { it.harvestDate == today }.sumOf { it.bagsHarvested }
    }
    val totalHarvestGrams = remember(state.harvests) { state.harvests.sumOf { it.totalWeightGrams } }
    val totalActiveBags = remember(state.batches) {
        state.batches.filter { it.status == BatchStatus.INCUBATING.name || it.status == BatchStatus.FRUITING.name }
            .sumOf { it.activeBags }
    }

    Scaffold(
        containerColor = ElvoraColors.CharcoalBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = if (selectedTab == 0) onRecordHarvest else onCreateBatch,
                containerColor = ElvoraColors.ForestPrimary,
                contentColor = Color.White,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = if (selectedTab == 0) "Record Harvest" else "New Batch")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Production", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                Text(
                    "Daily yields, grow batches, flushes & QR labels",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextSecondary,
                )
            }

            item {
                ElvoraSegmentedTabs(
                    tabs = listOf("Daily Harvests", "Batches (${state.batches.size})"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            if (selectedTab == 0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = "Today's Yield",
                            value = WeightUtils.formatKg(todayHarvestGrams),
                            subtitle = if (todayBags > 0) "${WeightUtils.yieldPerBagGrams(todayHarvestGrams, todayBags)} g/bag" else "No bags logged",
                            icon = Icons.Outlined.Eco,
                            accentColor = ElvoraColors.ForestBright,
                            modifier = Modifier.weight(1f),
                        )
                        KpiCard(
                            label = "Total Recorded",
                            value = WeightUtils.formatKg(totalHarvestGrams),
                            subtitle = "${state.harvests.size} harvest entries",
                            icon = Icons.Outlined.Inventory,
                            accentColor = ElvoraColors.ForestGlow,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (state.harvests.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.Eco,
                            title = "No harvests logged yet",
                            subtitle = "Tap + to record morning or evening oyster mushroom picks with Grade A/B/C weights.",
                            actionLabel = "Record Harvest",
                            onAction = onRecordHarvest,
                        )
                    }
                } else {
                    items(state.harvests, key = { "h_${it.id}" }) { record ->
                        val isMorning = record.session == HarvestSession.MORNING.name
                        ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isMorning) ElvoraColors.AmberContainer else ElvoraColors.BlueContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (isMorning) Icons.Outlined.WbSunny else Icons.Outlined.WbTwilight,
                                            contentDescription = record.session,
                                            tint = if (isMorning) ElvoraColors.AmberWarning else ElvoraColors.BlueInfo,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            "${WeightUtils.formatKg(record.totalWeightGrams)}  •  ${record.session.lowercase().replaceFirstChar(Char::uppercase)}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            color = ElvoraColors.TextPrimary,
                                        )
                                        Text(
                                            "${DateUtils.formatRelativeOrDate(record.harvestDate)} • Flush ${record.flushNumber}" +
                                                (record.batchId?.let { batchCodeMap[it] }?.let { " • $it" } ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ElvoraColors.TextSecondary,
                                        )
                                    }
                                }
                                IconButton(onClick = { deleteTarget = record }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Outlined.DeleteOutline, "Delete", tint = ElvoraColors.TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusChip("A: ${WeightUtils.formatSmart(record.gradeAGrams)}", ElvoraColors.ForestBright)
                                if (record.gradeBGrams > 0L) StatusChip("B: ${WeightUtils.formatSmart(record.gradeBGrams)}", ElvoraColors.BlueInfo)
                                if (record.gradeCGrams > 0L) StatusChip("C: ${WeightUtils.formatSmart(record.gradeCGrams)}", ElvoraColors.AmberWarning)
                                if (record.bagsHarvested > 0) {
                                    StatusChip("${WeightUtils.yieldPerBagGrams(record.totalWeightGrams, record.bagsHarvested)} g/bag", ElvoraColors.ForestGlow)
                                }
                            }
                            if (record.contaminatedGrams > 0L || record.spoiledGrams > 0L) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Loss: Contam ${record.contaminatedGrams}g • Spoiled ${record.spoiledGrams}g",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.RedAlert,
                                )
                            }
                            if (record.notes.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(record.notes, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextMuted)
                            }
                        }
                    }
                }
            } else {
                // Batches tab
                val perfs = state.batchPerformances().associateBy { it.batch.id }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = "Active Grow Bags",
                            value = "$totalActiveBags",
                            subtitle = "${state.dashboard.activeBatchesCount} active batches",
                            icon = Icons.Outlined.Inventory,
                            accentColor = ElvoraColors.ForestBright,
                            modifier = Modifier.weight(1f),
                        )
                        val totalContam = state.batches.sumOf { it.contaminatedBags }
                        val totalBags = state.batches.sumOf { it.totalBags }
                        val rate = MoneyUtils.percent(totalContam.toLong(), totalBags.toLong())
                        KpiCard(
                            label = "Contamination",
                            value = "$rate%",
                            subtitle = "$totalContam / $totalBags bags",
                            icon = Icons.Outlined.QrCode2,
                            accentColor = if (rate > 8.0) ElvoraColors.RedAlert else ElvoraColors.AmberWarning,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (state.batches.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.QrCode2,
                            title = "No production batches yet",
                            subtitle = "Track bags, spawn source, substrate, flush yields, contamination & auto-generated QR codes.",
                            actionLabel = "Create Batch",
                            onAction = onCreateBatch,
                        )
                    }
                } else {
                    items(state.batches, key = { "b_${it.id}" }) { batch ->
                        val perf = perfs[batch.id]
                        val statusColor = when (batch.status) {
                            BatchStatus.FRUITING.name -> ElvoraColors.ForestBright
                            BatchStatus.INCUBATING.name -> ElvoraColors.BlueInfo
                            BatchStatus.COMPLETED.name -> ElvoraColors.ForestGlow
                            else -> ElvoraColors.RedAlert
                        }
                        ElvoraCard(
                            onClick = { onOpenBatchDetail(batch.id) },
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(batch.batchCode, style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                                        StatusChip(BatchStatus.fromName(batch.status).label, statusColor)
                                    }
                                    Text(
                                        "${batch.variety} • ${batch.substrateType}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ElvoraColors.TextSecondary,
                                    )
                                }
                                IconButton(onClick = { qrBatch = batch }) {
                                    Icon(Icons.Outlined.QrCode2, "QR Code", tint = ElvoraColors.ForestGlow)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Active: ${batch.activeBags}/${batch.totalBags} bags", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextPrimary)
                                Text(
                                    "Yield: ${WeightUtils.formatKg(perf?.totalHarvestGrams ?: 0L)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = ElvoraColors.ForestGlow,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Contam: ${perf?.contaminationRatePercent ?: 0.0}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if ((perf?.contaminationRatePercent ?: 0.0) >= 8.0) ElvoraColors.RedAlert else ElvoraColors.TextMuted,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Inoculated ${DateUtils.formatDate(batch.inoculationDate)} • Exp. Harvest ${DateUtils.formatDate(batch.expectedHarvestDate)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElvoraColors.TextMuted,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    qrBatch?.let { batch ->
        BatchQrDialog(batch = batch, onDismiss = { qrBatch = null })
    }

    deleteTarget?.let { rec ->
        ConfirmActionDialog(
            title = "Delete Harvest Record?",
            message = "This will remove ${WeightUtils.formatKg(rec.totalWeightGrams)} and reverse the corresponding stock entry.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                onDeleteHarvest(rec)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
fun BatchDetailScreen(
    batchWithFlushes: BatchWithFlushes?,
    currencySymbol: String,
    defaultPricePerKgPaise: Long,
    onBack: () -> Unit,
    onUpdateStatus: (Long, BatchStatus) -> Unit,
    onRecordBagLoss: (Long, Int, Int, String) -> Unit,
) {
    if (batchWithFlushes == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Batch not found", color = ElvoraColors.TextSecondary)
        }
        return
    }
    val batch = batchWithFlushes.batch
    var showQr by remember { mutableStateOf(false) }
    var showLossDialog by remember { mutableStateOf(false) }

    val totalHarvest = batchWithFlushes.harvests.sumOf { it.totalWeightGrams }
    val totalCost = batch.spawnCostPaise + batch.substrateCostPaise + batch.otherCostPaise
    val costPerKg = MoneyUtils.costPerKgPaise(totalCost, totalHarvest)
    val contamPct = MoneyUtils.percent(batch.contaminatedBags.toLong(), batch.totalBags.toLong())
    val estValue = (totalHarvest * defaultPricePerKgPaise) / 1000L

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                        Text("← Back to Batches", color = ElvoraColors.ForestGlow)
                    }
                    Text(batch.batchCode, style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                    Text("${batch.variety} • ${batch.substrateType}", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                }
                OutlinedButton(onClick = { showQr = true }) {
                    Icon(Icons.Outlined.QrCode2, null, tint = ElvoraColors.ForestGlow, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("QR Label", color = ElvoraColors.ForestGlow)
                }
            }
        }

        item {
            ElvoraCard {
                MetricRow("Status", BatchStatus.fromName(batch.status).label, ElvoraColors.ForestBright, bold = true)
                MetricRow("Total Bags", "${batch.totalBags}")
                MetricRow("Active Bags", "${batch.activeBags}")
                MetricRow("Contaminated Bags", "${batch.contaminatedBags} ($contamPct%)", if (contamPct >= 8.0) ElvoraColors.RedAlert else ElvoraColors.TextPrimary)
                MetricRow("Disposed Bags", "${batch.disposedBags}")
                MetricRow("Spawn Source", batch.spawnSource.ifBlank { "—" })
                MetricRow("Inoculation Date", DateUtils.formatDate(batch.inoculationDate))
                MetricRow("Expected Harvest", DateUtils.formatDate(batch.expectedHarvestDate))
                Spacer(Modifier.height(6.dp))
                MetricRow("Total Yield", WeightUtils.formatKg(totalHarvest), ElvoraColors.ForestGlow, bold = true)
                MetricRow("Yield / Bag", if (batch.totalBags > 0) "${totalHarvest / batch.totalBags} g" else "—")
                MetricRow("Direct Batch Cost", MoneyUtils.formatInr(totalCost, currencySymbol))
                MetricRow("Cost per kg", if (totalHarvest > 0) MoneyUtils.formatInr(costPerKg, currencySymbol) else "—")
                MetricRow("Est. Harvest Value", MoneyUtils.formatInr(estValue, currencySymbol), ElvoraColors.BlueInfo)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showLossDialog = true }, modifier = Modifier.weight(1f)) {
                    Text("Log Contam / Disposal", color = ElvoraColors.RedAlert, style = MaterialTheme.typography.labelMedium)
                }
                val nextStatus = when (BatchStatus.fromName(batch.status)) {
                    BatchStatus.INCUBATING -> BatchStatus.FRUITING
                    BatchStatus.FRUITING -> BatchStatus.COMPLETED
                    else -> BatchStatus.FRUITING
                }
                Button(
                    onClick = { onUpdateStatus(batch.id, nextStatus) },
                    colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Mark ${nextStatus.label}", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        item {
            Text("Flush-wise Production", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
        }

        if (batchWithFlushes.flushes.isEmpty()) {
            item {
                ElvoraCard {
                    Text("No flushes recorded yet. Recording a harvest linked to this batch automatically updates flush totals.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                }
            }
        } else {
            items(batchWithFlushes.flushes.sortedBy { it.flushNumber }, key = { it.id }) { flush ->
                ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Flush #${flush.flushNumber}", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                        Text(WeightUtils.formatKg(flush.yieldGrams), style = MaterialTheme.typography.titleSmall, color = ElvoraColors.ForestGlow)
                    }
                    Text(
                        "${DateUtils.formatDate(flush.startDate)} – ${flush.endDate?.let { DateUtils.formatDate(it) } ?: "Active"} • ${flush.bagsHarvested} bags picked",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElvoraColors.TextSecondary,
                    )
                }
            }
        }

        if (batch.notes.isNotBlank()) {
            item {
                ElvoraCard {
                    Text("Notes", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(batch.notes, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                }
            }
        }
    }

    if (showQr) BatchQrDialog(batch = batch, onDismiss = { showQr = false })

    if (showLossDialog) {
        var contamStr by remember { mutableStateOf("0") }
        var dispStr by remember { mutableStateOf("0") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showLossDialog = false },
            containerColor = ElvoraColors.SurfaceHigh,
            title = { Text("Contamination / Bag Disposal", color = ElvoraColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ElvoraTextField(contamStr, { contamStr = it.filter(Char::isDigit) }, "Contaminated Bags", keyboardType = KeyboardType.Number)
                    ElvoraTextField(dispStr, { dispStr = it.filter(Char::isDigit) }, "Disposed Bags (reduces active)", keyboardType = KeyboardType.Number)
                    ElvoraTextField(reason, { reason = it }, "Reason / Notes")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRecordBagLoss(batch.id, contamStr.toIntOrNull() ?: 0, dispStr.toIntOrNull() ?: 0, reason.trim())
                        showLossDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.RedAlert),
                ) { Text("Update") }
            },
            dismissButton = {
                TextButton(onClick = { showLossDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun BatchQrDialog(
    batch: ProductionBatchEntity,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val qrBitmap = remember(batch.qrPayload) { generateQrBitmap(batch.qrPayload, 512) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElvoraColors.SurfaceHigh,
        title = { Text("Batch QR • ${batch.batchCode}", color = ElvoraColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(10.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR code for ${batch.batchCode}",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Text(batch.variety, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                Text(
                    "${batch.totalBags} bags • Inoc. ${DateUtils.formatDate(batch.inoculationDate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextSecondary,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { qrBitmap?.let { shareQrBitmap(context, batch.batchCode, it) } },
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
            ) {
                Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share QR")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
    return try {
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bitmap.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
        bitmap
    } catch (_: Exception) {
        null
    }
}

private fun shareQrBitmap(context: Context, batchCode: String, bitmap: Bitmap) {
    val dir = File(context.cacheDir, "qr_codes").apply { mkdirs() }
    val file = File(dir, "$batchCode.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "Elvora Batch QR Label: $batchCode")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share Batch QR Label"))
}
