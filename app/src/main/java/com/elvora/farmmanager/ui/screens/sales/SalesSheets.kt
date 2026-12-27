package com.elvora.farmmanager.ui.screens.sales

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.data.local.entity.SaleItemDraft
import com.elvora.farmmanager.domain.model.CustomerType
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.SaleUnit
import com.elvora.farmmanager.ui.components.DatePickerField
import com.elvora.farmmanager.ui.components.DropdownSelector
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraTextField
import com.elvora.farmmanager.ui.components.MetricRow
import com.elvora.farmmanager.ui.theme.ElvoraColors

private data class LineDraftUi(
    val productId: Long,
    val unit: SaleUnit,
    val qtyStr: String,
    val priceStr: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSaleSheet(
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    currencySymbol: String,
    availableStockGrams: Long,
    onDismiss: () -> Unit,
    onQuickAddCustomer: (CustomerEntity) -> Unit,
    onSave: (
        customerId: Long,
        saleDate: Long,
        deliveryDate: Long,
        items: List<SaleItemDraft>,
        invoiceDiscountPaise: Long,
        paidPaise: Long,
        paymentMethod: PaymentMethod,
        notes: String,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultProduct = products.firstOrNull()
    var selectedCustomerId by rememberSaveable { mutableStateOf(customers.firstOrNull()?.id ?: 0L) }
    var showAddCustomer by remember { mutableStateOf(false) }

    var saleDate by rememberSaveable { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var deliveryDate by rememberSaveable { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var discountStr by rememberSaveable { mutableStateOf("") }
    var paymentMethod by rememberSaveable { mutableStateOf(PaymentMethod.CASH) }
    var paidStr by rememberSaveable { mutableStateOf("") }
    var customPaidEdited by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val lineItems = remember {
        mutableStateListOf(
            LineDraftUi(
                productId = defaultProduct?.id ?: 1L,
                unit = defaultProduct?.let { SaleUnit.fromName(it.defaultUnit) } ?: SaleUnit.PACK,
                qtyStr = "10",
                priceStr = defaultProduct?.let {
                    when (SaleUnit.fromName(it.defaultUnit)) {
                        SaleUnit.KG -> MoneyUtils.paiseToInputString(it.pricePerKgPaise)
                        SaleUnit.PACK -> MoneyUtils.paiseToInputString(it.pricePerPackPaise)
                        SaleUnit.GRAM -> MoneyUtils.paiseToInputString(it.pricePerGramPaise)
                    }
                } ?: "40",
            ),
        )
    }

    val computedDrafts = lineItems.mapNotNull { line ->
        val prod = products.firstOrNull { it.id == line.productId } ?: defaultProduct ?: return@mapNotNull null
        val qty = MoneyUtils.parsePositiveDecimal(line.qtyStr) ?: return@mapNotNull null
        val price = MoneyUtils.parseRupeesToPaise(line.priceStr) ?: return@mapNotNull null
        if (prod.packWeightGrams <= 0L) return@mapNotNull null
        val weightOk = runCatching { WeightUtils.toGrams(qty, line.unit, prod.packWeightGrams) }.isSuccess
        val totalOk = runCatching { MoneyUtils.multiply(price, qty) }.isSuccess
        if (!weightOk || !totalOk) return@mapNotNull null
        SaleItemDraft(
            productId = prod.id,
            productName = prod.name,
            unit = line.unit.name,
            quantity = qty,
            packWeightGrams = prod.packWeightGrams,
            unitPricePaise = price,
        )
    }

    val subtotalPaise = computedDrafts.sumOf {
        runCatching { MoneyUtils.multiply(it.unitPricePaise, it.quantity) }.getOrDefault(0L)
    }
    val discountPaise = (MoneyUtils.parseRupeesToPaise(discountStr) ?: 0L).coerceAtMost(subtotalPaise)
    val totalPaise = (subtotalPaise - discountPaise).coerceAtLeast(0L)
    val totalWeightGrams = computedDrafts.sumOf {
        runCatching { WeightUtils.toGrams(it.quantity, SaleUnit.fromName(it.unit), it.packWeightGrams) }.getOrDefault(0L)
    }
    val parsedPaidInputPaise = if (customPaidEdited) MoneyUtils.parseRupeesToPaise(paidStr) else null
    val isPaidOverTotal = paymentMethod != PaymentMethod.CREDIT &&
        customPaidEdited &&
        parsedPaidInputPaise != null &&
        parsedPaidInputPaise > totalPaise
    val effectivePaidPaise = when {
        paymentMethod == PaymentMethod.CREDIT -> 0L
        customPaidEdited -> (parsedPaidInputPaise ?: 0L).coerceAtMost(totalPaise)
        else -> totalPaise
    }
    val outstandingPaise = (totalPaise - effectivePaidPaise).coerceAtLeast(0L)

    if (showAddCustomer) {
        CustomerFormDialog(
            existing = null,
            currencySymbol = currencySymbol,
            onDismiss = { showAddCustomer = false },
            onSave = {
                onQuickAddCustomer(it)
                showAddCustomer = false
            },
        )
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("New Sales Invoice", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)
                Text(
                    "Stock: ${WeightUtils.formatKg(availableStockGrams)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElvoraColors.ForestGlow,
                )
            }

            if (customers.isEmpty()) {
                OutlinedButton(onClick = { showAddCustomer = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Your First Customer", color = ElvoraColors.ForestGlow)
                }
            } else {
                val selectedCust = customers.firstOrNull { it.id == selectedCustomerId } ?: customers.first()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownSelector(
                        label = "Customer / Shop",
                        selectedLabel = selectedCust.shopName.ifBlank { selectedCust.name },
                        items = customers,
                        itemLabel = { if (it.shopName.isNotBlank()) "${it.shopName} (${it.name})" else it.name },
                        onSelect = { selectedCustomerId = it.id },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { showAddCustomer = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add Customer", tint = ElvoraColors.ForestBright)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerField("Invoice Date", saleDate, { saleDate = it }, Modifier.weight(1f))
                DatePickerField("Delivery Date", deliveryDate, { deliveryDate = it }, Modifier.weight(1f))
            }

            // Line items
            Text("Products", style = MaterialTheme.typography.labelLarge, color = ElvoraColors.TextSecondary)
            lineItems.forEachIndexed { idx, line ->
                val prod = products.firstOrNull { it.id == line.productId } ?: defaultProduct
                ElvoraCard(containerColor = ElvoraColors.SurfaceElevated) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DropdownSelector(
                            label = "Product",
                            selectedLabel = prod?.name ?: "Product",
                            items = products,
                            itemLabel = { it.name },
                            onSelect = { newProd ->
                                val newPrice = when (line.unit) {
                                    SaleUnit.KG -> newProd.pricePerKgPaise
                                    SaleUnit.PACK -> newProd.pricePerPackPaise
                                    SaleUnit.GRAM -> newProd.pricePerGramPaise
                                }
                                lineItems[idx] = line.copy(
                                    productId = newProd.id,
                                    priceStr = MoneyUtils.paiseToInputString(newPrice),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (lineItems.size > 1) {
                            IconButton(onClick = { lineItems.removeAt(idx) }) {
                                Icon(Icons.Outlined.DeleteOutline, "Remove", tint = ElvoraColors.RedAlert)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownSelector(
                            label = "Unit",
                            selectedLabel = line.unit.shortLabel,
                            items = SaleUnit.entries,
                            itemLabel = { it.label },
                            onSelect = { newUnit ->
                                val p = products.firstOrNull { it.id == line.productId }
                                val newPrice = p?.let {
                                    when (newUnit) {
                                        SaleUnit.KG -> it.pricePerKgPaise
                                        SaleUnit.PACK -> it.pricePerPackPaise
                                        SaleUnit.GRAM -> it.pricePerGramPaise
                                    }
                                }
                                lineItems[idx] = line.copy(
                                    unit = newUnit,
                                    priceStr = newPrice?.let { MoneyUtils.paiseToInputString(it) } ?: line.priceStr,
                                )
                            },
                            modifier = Modifier.weight(0.95f),
                        )
                        ElvoraTextField(
                            value = line.qtyStr,
                            onValueChange = { lineItems[idx] = line.copy(qtyStr = it) },
                            label = "Qty",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(0.85f),
                        )
                        ElvoraTextField(
                            value = line.priceStr,
                            onValueChange = { lineItems[idx] = line.copy(priceStr = it) },
                            label = "Rate",
                            prefix = currencySymbol,
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (products.size > 1 || lineItems.size < 4) {
                OutlinedButton(
                    onClick = {
                        defaultProduct?.let { p ->
                            lineItems.add(
                                LineDraftUi(
                                    productId = p.id,
                                    unit = SaleUnit.KG,
                                    qtyStr = "1",
                                    priceStr = MoneyUtils.paiseToInputString(p.pricePerKgPaise),
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Add, null, tint = ElvoraColors.ForestBright)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Another Line Item", color = ElvoraColors.ForestBright)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ElvoraTextField(discountStr, { discountStr = it }, "Discount", prefix = currencySymbol, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                DropdownSelector(
                    label = "Payment Method",
                    selectedLabel = paymentMethod.label,
                    items = PaymentMethod.entries,
                    itemLabel = { it.label },
                    onSelect = {
                        paymentMethod = it
                        if (it == PaymentMethod.CREDIT) {
                            customPaidEdited = true
                            paidStr = "0"
                        } else if (paidStr == "0") {
                            customPaidEdited = false
                            paidStr = ""
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (paymentMethod != PaymentMethod.CREDIT) {
                ElvoraTextField(
                    value = if (customPaidEdited) paidStr else MoneyUtils.paiseToInputString(totalPaise),
                    onValueChange = {
                        customPaidEdited = true
                        paidStr = it
                    },
                    label = "Amount Paid Now (edit for partial)",
                    prefix = currencySymbol,
                    keyboardType = KeyboardType.Decimal,
                )
            }

            // Live invoice calculation card
            ElvoraCard(containerColor = ElvoraColors.ForestSoft.copy(alpha = 0.45f), borderColor = ElvoraColors.ForestPrimary) {
                MetricRow("Total Weight", WeightUtils.formatKg(totalWeightGrams))
                MetricRow("Subtotal", MoneyUtils.formatInr(subtotalPaise, currencySymbol))
                if (discountPaise > 0L) MetricRow("Discount", "-${MoneyUtils.formatInr(discountPaise, currencySymbol)}", ElvoraColors.AmberWarning)
                MetricRow("Invoice Total", MoneyUtils.formatInr(totalPaise, currencySymbol), ElvoraColors.ForestGlow, bold = true)
                MetricRow("Cash Received Now", MoneyUtils.formatInr(effectivePaidPaise, currencySymbol), ElvoraColors.BlueInfo)
                if (outstandingPaise > 0L) {
                    MetricRow("Outstanding Credit", MoneyUtils.formatInr(outstandingPaise, currencySymbol), ElvoraColors.AmberWarning, bold = true)
                }
            }

            ElvoraTextField(notes, { notes = it }, "Invoice Notes", singleLine = false, minLines = 2)

            if (errorMsg != null) {
                Text(errorMsg!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    val custId = customers.firstOrNull { it.id == selectedCustomerId }?.id
                        ?: customers.firstOrNull()?.id
                    if (custId == null) {
                        errorMsg = "Please add/select a customer first."
                        return@Button
                    }
                    if (computedDrafts.isEmpty()) {
                        errorMsg = "Add at least one valid product line item."
                        return@Button
                    }
                    if (isPaidOverTotal) {
                        errorMsg = "Paid amount cannot exceed invoice total (${MoneyUtils.formatInr(totalPaise, currencySymbol)})."
                        return@Button
                    }
                    if (paymentMethod != PaymentMethod.CREDIT && customPaidEdited && paidStr.isNotBlank() && parsedPaidInputPaise == null) {
                        errorMsg = "Enter a valid paid amount."
                        return@Button
                    }
                    errorMsg = null
                    onSave(
                        custId, saleDate, deliveryDate, computedDrafts,
                        discountPaise, effectivePaidPaise, paymentMethod, notes.trim(),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary, contentColor = Color.White),
            ) {
                Text("Create Invoice (${MoneyUtils.formatInr(totalPaise, currencySymbol)})")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerFormDialog(
    existing: CustomerEntity?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (CustomerEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var shopName by rememberSaveable { mutableStateOf(existing?.shopName ?: "") }
    var phone by rememberSaveable { mutableStateOf(existing?.phone ?: "") }
    var address by rememberSaveable { mutableStateOf(existing?.address ?: "") }
    var type by rememberSaveable { mutableStateOf(CustomerType.fromName(existing?.customerType ?: "RETAIL")) }
    var creditLimit by rememberSaveable {
        mutableStateOf(existing?.let { if (it.creditLimitPaise > 0) MoneyUtils.paiseToInputString(it.creditLimitPaise) else "" } ?: "")
    }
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
                if (existing == null) "Add Customer" else "Edit Customer",
                style = MaterialTheme.typography.headlineSmall,
                color = ElvoraColors.TextPrimary,
            )
            ElvoraTextField(name, { name = it }, "Contact Name *")
            ElvoraTextField(shopName, { shopName = it }, "Shop / Business Name")
            ElvoraTextField(phone, { phone = it }, "Phone Number", keyboardType = KeyboardType.Phone)
            ElvoraTextField(address, { address = it }, "Shop Address", singleLine = false, minLines = 2)
            DropdownSelector(
                label = "Customer Type",
                selectedLabel = type.label,
                items = CustomerType.entries,
                itemLabel = { it.label },
                onSelect = { type = it },
            )
            ElvoraTextField(creditLimit, { creditLimit = it }, "Credit Limit", prefix = currencySymbol, keyboardType = KeyboardType.Decimal)
            ElvoraTextField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)

            if (errorMsg != null) {
                Text(errorMsg!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    if (name.isBlank()) {
                        errorMsg = "Contact name is required."
                        return@Button
                    }
                    onSave(
                        (existing ?: CustomerEntity(name = name.trim())).copy(
                            name = name.trim(),
                            shopName = shopName.trim(),
                            phone = phone.trim(),
                            address = address.trim(),
                            customerType = type.name,
                            creditLimitPaise = MoneyUtils.parseRupeesToPaise(creditLimit) ?: 0L,
                            notes = notes.trim(),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary, contentColor = Color.White),
            ) {
                Text("Save Customer")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordPaymentSheet(
    invoiceNumber: String,
    outstandingPaise: Long,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (amountPaise: Long, date: Long, method: PaymentMethod, ref: String, notes: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amountStr by rememberSaveable { mutableStateOf(MoneyUtils.paiseToInputString(outstandingPaise)) }
    var date by rememberSaveable { mutableLongStateOf(DateUtils.todayEpochDay()) }
    var method by rememberSaveable { mutableStateOf(PaymentMethod.UPI) }
    var ref by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Record Payment", style = MaterialTheme.typography.headlineSmall, color = ElvoraColors.TextPrimary)
            Text(
                "$invoiceNumber  •  Due: ${MoneyUtils.formatInr(outstandingPaise, currencySymbol)}",
                style = MaterialTheme.typography.bodyMedium,
                color = ElvoraColors.AmberWarning,
            )
            ElvoraTextField(amountStr, { amountStr = it }, "Amount Received", prefix = currencySymbol, keyboardType = KeyboardType.Decimal)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerField("Payment Date", date, { date = it }, Modifier.weight(1f))
                DropdownSelector(
                    label = "Method",
                    selectedLabel = method.label,
                    items = PaymentMethod.entries.filter { it != PaymentMethod.CREDIT },
                    itemLabel = { it.label },
                    onSelect = { method = it },
                    modifier = Modifier.weight(1f),
                )
            }
            ElvoraTextField(ref, { ref = it }, "Reference / UTR (optional)")
            ElvoraTextField(notes, { notes = it }, "Notes")
            if (errorMsg != null) {
                Text(errorMsg!!, color = ElvoraColors.RedAlert, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    val amt = MoneyUtils.parseRupeesToPaise(amountStr) ?: 0L
                    if (amt <= 0L) {
                        errorMsg = "Enter a valid positive amount."
                        return@Button
                    }
                    if (amt > outstandingPaise) {
                        errorMsg = "Amount cannot exceed due balance (${MoneyUtils.formatInr(outstandingPaise, currencySymbol)})."
                        return@Button
                    }
                    onSave(amt, date, method, ref.trim(), notes.trim())
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary, contentColor = Color.White),
            ) {
                Text("Confirm Payment")
            }
        }
    }
}
