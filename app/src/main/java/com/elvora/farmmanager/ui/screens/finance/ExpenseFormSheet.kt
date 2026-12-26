package com.elvora.farmmanager.ui.screens.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.ui.components.DatePickerField
import com.elvora.farmmanager.ui.components.DropdownSelector
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.theme.ElvoraColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseFormSheet(
    existing: ExpenseEntity?,
    batches: List<ProductionBatchEntity>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (ExpenseEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var date by rememberSaveable { mutableLongStateOf(existing?.expenseDate ?: DateUtils.todayEpochDay()) }
    var category by rememberSaveable {
        mutableStateOf(ExpenseCategory.fromName(existing?.category ?: ExpenseCategory.ELECTRICITY.name))
    }
    var amountStr by rememberSaveable {
        mutableStateOf(existing?.let { MoneyUtils.paiseToInputString(it.amountPaise) } ?: "")
    }
    var method by rememberSaveable {
        mutableStateOf(PaymentMethod.fromName(existing?.paymentMethod ?: PaymentMethod.CASH.name))
    }
    var vendor by rememberSaveable { mutableStateOf(existing?.vendorName ?: "") }
    var selectedBatchId by rememberSaveable { mutableStateOf(existing?.batchId) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
            Text(
                if (existing == null) "Add Expense" else "Edit Expense",
                style = MaterialTheme.typography.headlineSmall,
                color = ElvoraColors.TextPrimary,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerField("Date", date, { date = it }, Modifier.weight(1f))
                ElvoraTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = "Amount",
                    prefix = currencySymbol,
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DropdownSelector(
                    label = "Category",
                    selectedLabel = category.label,
                    items = ExpenseCategory.entries,
                    itemLabel = { it.label },
                    onSelect = { category = it },
                    modifier = Modifier.weight(1f),
                )
                DropdownSelector(
                    label = "Payment Method",
                    selectedLabel = method.label,
                    items = PaymentMethod.entries.filter { it != PaymentMethod.CREDIT },
                    itemLabel = { it.label },
                    onSelect = { method = it },
                    modifier = Modifier.weight(1f),
                )
            }

            ElvoraTextField(vendor, { vendor = it }, "Vendor / Payee (optional)")

            if (batches.isNotEmpty()) {
                val selectedBatch = batches.firstOrNull { it.id == selectedBatchId }
                DropdownSelector(
                    label = "Link to Batch (optional)",
                    selectedLabel = selectedBatch?.batchCode ?: "General farm expense",
                    items = listOf<ProductionBatchEntity?>(null) + batches,
                    itemLabel = { it?.let { b -> "${b.batchCode} (${b.variety})" } ?: "General farm expense" },
                    onSelect = { selectedBatchId = it?.id },
                )
            }

            ElvoraTextField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)

            if (errorMsg != null) {
                Text(errorMsg!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    val amtPaise = MoneyUtils.parseRupeesToPaise(amountStr) ?: 0L
                    if (amtPaise <= 0L) {
                        errorMsg = "Enter a valid expense amount."
                        return@Button
                    }
                    onSave(
                        (existing ?: ExpenseEntity(expenseDate = date, category = category.name, amountPaise = amtPaise)).copy(
                            expenseDate = date,
                            category = category.name,
                            amountPaise = amtPaise,
                            paymentMethod = method.name,
                            vendorName = vendor.trim(),
                            batchId = selectedBatchId,
                            notes = notes.trim(),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary, contentColor = Color.White),
            ) {
                Text("Save Expense")
            }
        }
    }
}
