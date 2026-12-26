package com.elvora.farmmanager.ui.screens.production

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.domain.model.HarvestSession
import com.elvora.farmmanager.ui.components.DatePickerField
import com.elvora.farmmanager.ui.components.DropdownSelector
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraSegmentedTabs
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.MetricRow
import com.elvora.farmmanager.ui.theme.ElvoraColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordHarvestSheet(
    products: List<ProductEntity>,
    batches: List<ProductionBatchEntity>,
    onDismiss: () -> Unit,
    onSave: (
        harvestDate: Long,
        session: String,
        batchId: Long?,
        productId: Long,
        variety: String,
        gradeAGrams: Long,
        gradeBGrams: Long,
        gradeCGrams: Long,
        bagsHarvested: Int,
        contaminatedGrams: Long,
        spoiledGrams: Long,
        flushNumber: Int,
        notes: String,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var harvestDate by rememberSaveable { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var sessionIdx by rememberSaveable { mutableIntStateOf(0) }
    val activeBatches = remember(batches) { batches.filter { it.status != "DISPOSED" } }
    var selectedBatchId by rememberSaveable { mutableStateOf<Long?>(activeBatches.firstOrNull()?.id) }
    var selectedProductId by rememberSaveable { mutableStateOf(products.firstOrNull()?.id ?: 1L) }
    var gradeAKg by rememberSaveable { mutableStateOf("") }
    var gradeBKg by rememberSaveable { mutableStateOf("") }
    var gradeCKg by rememberSaveable { mutableStateOf("") }
    var bagsStr by rememberSaveable { mutableStateOf("") }
    var flushStr by rememberSaveable { mutableStateOf("1") }
    var contamGramsStr by rememberSaveable { mutableStateOf("") }
    var spoiledGramsStr by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val gA = WeightUtils.parseKgToGrams(gradeAKg) ?: 0L
    val gB = WeightUtils.parseKgToGrams(gradeBKg) ?: 0L
    val gC = WeightUtils.parseKgToGrams(gradeCKg) ?: 0L
    val totalSalable = gA + gB + gC
    val bagsInt = bagsStr.toIntOrNull() ?: 0
    val yieldPerBag = WeightUtils.yieldPerBagGrams(totalSalable, bagsInt)

    val selectedProduct = products.firstOrNull { it.id == selectedProductId } ?: products.firstOrNull()
    val selectedBatch = activeBatches.firstOrNull { it.id == selectedBatchId }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ElvoraColors.SurfaceCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Record Daily Harvest", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)

            ElvoraSegmentedTabs(
                tabs = HarvestSession.entries.map { it.label },
                selectedIndex = sessionIdx,
                onSelect = { sessionIdx = it },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerField(
                    label = "Harvest Date",
                    epochDay = harvestDate,
                    onDateSelected = { harvestDate = it },
                    modifier = Modifier.weight(1f),
                )
                ElvoraTextField(
                    value = flushStr,
                    onValueChange = { flushStr = it.filter(Char::isDigit) },
                    label = "Flush #",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(0.55f),
                )
            }

            if (products.isNotEmpty()) {
                DropdownSelector(
                    label = "Mushroom Variety / Product",
                    selectedLabel = selectedProduct?.name ?: "Select product",
                    items = products,
                    itemLabel = { it.name },
                    onSelect = { selectedProductId = it.id },
                )
            }

            if (activeBatches.isNotEmpty()) {
                DropdownSelector(
                    label = "Production Batch (optional)",
                    selectedLabel = selectedBatch?.let { "${it.batchCode} (${it.activeBags} bags)" } ?: "Unlinked harvest",
                    items = listOf<ProductionBatchEntity?>(null) + activeBatches,
                    itemLabel = { it?.let { b -> "${b.batchCode} • ${b.activeBags} active bags (${b.status})" } ?: "Unlinked harvest" },
                    onSelect = { selectedBatchId = it?.id },
                )
            }

            Text("Salable Yield by Grade (kg)", style = MaterialTheme.typography.labelLarge, color = ElvoraColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ElvoraTextField(gradeAKg, { gradeAKg = it }, "Grade A", keyboardType = KeyboardType.Decimal, suffix = "kg", modifier = Modifier.weight(1f))
                ElvoraTextField(gradeBKg, { gradeBKg = it }, "Grade B", keyboardType = KeyboardType.Decimal, suffix = "kg", modifier = Modifier.weight(1f))
                ElvoraTextField(gradeCKg, { gradeCKg = it }, "Grade C", keyboardType = KeyboardType.Decimal, suffix = "kg", modifier = Modifier.weight(1f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ElvoraTextField(bagsStr, { bagsStr = it.filter(Char::isDigit) }, "Bags Harvested", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                ElvoraTextField(contamGramsStr, { contamGramsStr = it }, "Contam.", keyboardType = KeyboardType.Number, suffix = "g", modifier = Modifier.weight(1f))
                ElvoraTextField(spoiledGramsStr, { spoiledGramsStr = it }, "Spoiled", keyboardType = KeyboardType.Number, suffix = "g", modifier = Modifier.weight(1f))
            }

            // Live Yield Summary
            ElvoraCard(containerColor = ElvoraColors.ForestSoft.copy(alpha = 0.5f), borderColor = ElvoraColors.ForestPrimary) {
                MetricRow("Total Salable Yield", WeightUtils.formatKg(totalSalable), ElvoraColors.ForestGlow, bold = true)
                MetricRow("Yield per Bag", if (bagsInt > 0) "$yieldPerBag g/bag" else "Enter bag count", ElvoraColors.TextPrimary)
            }

            ElvoraTextField(notes, { notes = it }, "Harvest Notes", singleLine = false, minLines = 2)

            if (errorMsg != null) {
                Text(errorMsg!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    val cG = WeightUtils.parseGrams(contamGramsStr) ?: 0L
                    val sG = WeightUtils.parseGrams(spoiledGramsStr) ?: 0L
                    if (totalSalable <= 0L && cG <= 0L && sG <= 0L) {
                        errorMsg = "Enter at least one harvest weight."
                        return@Button
                    }
                    errorMsg = null
                    onSave(
                        harvestDate,
                        HarvestSession.entries[sessionIdx].name,
                        selectedBatchId,
                        selectedProduct?.id ?: 1L,
                        selectedProduct?.name ?: "White Oyster Mushroom",
                        gA, gB, gC,
                        bagsInt,
                        cG, sG,
                        (flushStr.toIntOrNull() ?: 1).coerceAtLeast(1),
                        notes.trim(),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary, contentColor = Color.White),
            ) {
                Text("Save Harvest & Update Stock")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateBatchSheet(
    products: List<ProductEntity>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (
        productId: Long,
        variety: String,
        totalBags: Int,
        spawnSource: String,
        substrateType: String,
        spawnCostPaise: Long,
        substrateCostPaise: Long,
        otherCostPaise: Long,
        inoculationDate: Long,
        expectedHarvestDate: Long,
        notes: String,
        deductEmptyBags: Boolean,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedProductId by rememberSaveable { mutableStateOf(products.firstOrNull()?.id ?: 1L) }
    var bagsStr by rememberSaveable { mutableStateOf("100") }
    var spawnSource by rememberSaveable { mutableStateOf("") }
    var substrateType by rememberSaveable { mutableStateOf("Pasteurized Wheat Straw") }
    var spawnCost by rememberSaveable { mutableStateOf("") }
    var substrateCost by rememberSaveable { mutableStateOf("") }
    var otherCost by rememberSaveable { mutableStateOf("") }
    var inocDate by rememberSaveable { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var expectedDate by rememberSaveable { mutableLongStateOf(DateUtils.todayEpochDay() + 20L) }
    var deductBags by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val selectedProduct = products.firstOrNull { it.id == selectedProductId } ?: products.firstOrNull()
    val totalCostPaise = (MoneyUtils.parseRupeesToPaise(spawnCost) ?: 0L) +
        (MoneyUtils.parseRupeesToPaise(substrateCost) ?: 0L) +
        (MoneyUtils.parseRupeesToPaise(otherCost) ?: 0L)
    val bagCount = bagsStr.toIntOrNull() ?: 0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ElvoraColors.SurfaceCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("New Production Batch", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)
            Text("A unique Batch ID and QR code will be generated automatically.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)

            if (products.isNotEmpty()) {
                DropdownSelector(
                    label = "Variety / Product",
                    selectedLabel = selectedProduct?.name ?: "White Oyster Mushroom",
                    items = products,
                    itemLabel = { it.name },
                    onSelect = { selectedProductId = it.id },
                )
            }

            ElvoraTextField(bagsStr, { bagsStr = it.filter(Char::isDigit) }, "Number of Grow Bags", keyboardType = KeyboardType.Number)
            ElvoraTextField(spawnSource, { spawnSource = it }, "Spawn Source / Supplier", placeholder = "e.g. AgriBio Spawn Lab")
            ElvoraTextField(substrateType, { substrateType = it }, "Substrate Type", placeholder = "e.g. Wheat Straw + Bran")

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerField("Inoculation Date", inocDate, {
                    inocDate = it
                    if (expectedDate <= it) expectedDate = it + 20L
                }, Modifier.weight(1f))
                DatePickerField("Expected Harvest", expectedDate, { expectedDate = it }, Modifier.weight(1f))
            }

            Text("Batch Direct Costs ($currencySymbol)", style = MaterialTheme.typography.labelLarge, color = ElvoraColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ElvoraTextField(spawnCost, { spawnCost = it }, "Spawn", keyboardType = KeyboardType.Decimal, prefix = currencySymbol, modifier = Modifier.weight(1f))
                ElvoraTextField(substrateCost, { substrateCost = it }, "Substrate", keyboardType = KeyboardType.Decimal, prefix = currencySymbol, modifier = Modifier.weight(1f))
                ElvoraTextField(otherCost, { otherCost = it }, "Other", keyboardType = KeyboardType.Decimal, prefix = currencySymbol, modifier = Modifier.weight(1f))
            }

            if (totalCostPaise > 0L && bagCount > 0) {
                ElvoraCard(containerColor = ElvoraColors.SurfaceElevated) {
                    MetricRow("Total Batch Cost", MoneyUtils.formatInr(totalCostPaise, currencySymbol), ElvoraColors.ForestGlow, bold = true)
                    MetricRow("Cost per Bag", MoneyUtils.formatInr(totalCostPaise / bagCount, currencySymbol))
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = deductBags, onCheckedChange = { deductBags = it })
                Text("Deduct empty grow bags from inventory", style = MaterialTheme.typography.bodyMedium, color = ElvoraColors.TextPrimary)
            }

            ElvoraTextField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)

            if (errorMsg != null) {
                Text(errorMsg!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    if (bagCount <= 0) {
                        errorMsg = "Enter a valid number of bags."
                        return@Button
                    }
                    errorMsg = null
                    onSave(
                        selectedProduct?.id ?: 1L,
                        selectedProduct?.name ?: "White Oyster Mushroom",
                        bagCount,
                        spawnSource.trim(),
                        substrateType.trim(),
                        MoneyUtils.parseRupeesToPaise(spawnCost) ?: 0L,
                        MoneyUtils.parseRupeesToPaise(substrateCost) ?: 0L,
                        MoneyUtils.parseRupeesToPaise(otherCost) ?: 0L,
                        inocDate,
                        expectedDate,
                        notes.trim(),
                        deductBags,
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary, contentColor = Color.White),
            ) {
                Text("Create Batch & Generate QR")
            }
        }
    }
}
