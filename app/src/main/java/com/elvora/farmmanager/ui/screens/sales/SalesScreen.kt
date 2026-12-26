package com.elvora.farmmanager.ui.screens.sales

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.SaleWithDetails
import com.elvora.farmmanager.domain.model.CustomerType
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.SaleStatus
import com.elvora.farmmanager.ui.components.ConfirmActionDialog
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraSegmentedTabs
import com.elvora.farmmanager.ui.components.EmptyStateCard
import com.elvora.farmmanager.ui.components.KpiCard
import com.elvora.farmmanager.ui.components.MetricRow
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState

@Composable
fun SalesScreen(
    state: FarmDataState,
    onCreateSale: () -> Unit,
    onSaveCustomer: (CustomerEntity) -> Unit,
    onOpenSaleDetail: (Long) -> Unit,
    onOpenCustomerDetail: (Long) -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Invoices, 1 = Customers
    var showCustomerForm by remember { mutableStateOf(false) }
    val sym = state.settings.currencySymbol

    val activeSales = remember(state.sales) { state.sales.filter { it.status != SaleStatus.CANCELLED.name } }
    val totalInvoiced = remember(activeSales) { activeSales.sumOf { it.totalPaise } }
    val totalOutstanding = remember(activeSales) { activeSales.sumOf { it.outstandingPaise } }
    val customerProfits = remember(state.customers, state.sales, state.payments, state.returns, state.expenses) {
        state.customerProfitabilities()
    }

    Scaffold(
        containerColor = ElvoraColors.CharcoalBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = if (selectedTab == 0) onCreateSale else ({ showCustomerForm = true }),
                containerColor = ElvoraColors.ForestPrimary,
                contentColor = Color.White,
            ) {
                Icon(Icons.Outlined.Add, if (selectedTab == 0) "New Sale" else "Add Customer")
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
                Text("Sales & Customers", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                Text(
                    "Invoices, partial payments, credit dues & shop ledgers",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextSecondary,
                )
            }

            item {
                ElvoraSegmentedTabs(
                    tabs = listOf("Invoices (${state.sales.size})", "Customers (${state.customers.size})"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        label = "Total Invoiced",
                        value = MoneyUtils.formatInrCompact(totalInvoiced, sym),
                        subtitle = "${activeSales.size} active invoices",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        accentColor = ElvoraColors.ForestBright,
                        modifier = Modifier.weight(1f),
                    )
                    KpiCard(
                        label = "Outstanding Dues",
                        value = MoneyUtils.formatInrCompact(totalOutstanding, sym),
                        subtitle = "${activeSales.count { it.outstandingPaise > 0 }} unpaid/partial",
                        icon = Icons.Outlined.PeopleOutline,
                        accentColor = if (totalOutstanding > 0) ElvoraColors.AmberWarning else ElvoraColors.ForestGlow,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (selectedTab == 0) {
                if (state.salesWithDetails.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                            title = "No sales invoices yet",
                            subtitle = "Create invoices in kg, grams, or 100g packs with cash, UPI, partial or credit tracking.",
                            actionLabel = "New Sale",
                            onAction = onCreateSale,
                        )
                    }
                } else {
                    items(state.salesWithDetails, key = { "s_${it.sale.id}" }) { sw ->
                        val statusColor = when (sw.sale.status) {
                            SaleStatus.PAID.name -> ElvoraColors.ForestBright
                            SaleStatus.PARTIAL.name -> ElvoraColors.AmberWarning
                            SaleStatus.CREDIT.name -> ElvoraColors.RedAlert
                            else -> ElvoraColors.TextMuted
                        }
                        val weightGrams = sw.items.sumOf { it.totalWeightGrams }
                        ElvoraCard(
                            onClick = { onOpenSaleDetail(sw.sale.id) },
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        sw.customer.shopName.ifBlank { sw.customer.name },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ElvoraColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${sw.sale.invoiceNumber} • ${DateUtils.formatDate(sw.sale.saleDate)} • ${WeightUtils.formatKg(weightGrams)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ElvoraColors.TextSecondary,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        MoneyUtils.formatInr(sw.sale.totalPaise, sym),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = ElvoraColors.TextPrimary,
                                    )
                                    StatusChip(SaleStatus.fromName(sw.sale.status).label, statusColor)
                                }
                            }
                            if (sw.sale.outstandingPaise > 0L) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Paid ${MoneyUtils.formatInr(sw.sale.paidPaise, sym)} • Due ${MoneyUtils.formatInr(sw.sale.outstandingPaise, sym)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElvoraColors.AmberWarning,
                                )
                            }
                        }
                    }
                }
            } else {
                if (customerProfits.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.PeopleOutline,
                            title = "No customers yet",
                            subtitle = "Add shops, restaurants, wholesalers or direct buyers to track balances and profitability.",
                            actionLabel = "Add Customer",
                            onAction = { showCustomerForm = true },
                        )
                    }
                } else {
                    items(customerProfits, key = { "c_${it.customer.id}" }) { cp ->
                        ElvoraCard(
                            onClick = { onOpenCustomerDetail(cp.customer.id) },
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        cp.customer.shopName.ifBlank { cp.customer.name },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ElvoraColors.TextPrimary,
                                    )
                                    Text(
                                        "${cp.customer.name} • ${CustomerType.fromName(cp.customer.customerType).label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ElvoraColors.TextSecondary,
                                    )
                                    if (cp.customer.phone.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Outlined.Call, null, tint = ElvoraColors.TextMuted, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(cp.customer.phone, style = MaterialTheme.typography.labelSmall, color = ElvoraColors.TextMuted)
                                        }
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        MoneyUtils.formatInr(cp.netRevenuePaise, sym),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = ElvoraColors.ForestGlow,
                                    )
                                    if (cp.outstandingPaise > 0L) {
                                        StatusChip("Due ${MoneyUtils.formatInrCompact(cp.outstandingPaise, sym)}", ElvoraColors.AmberWarning)
                                    } else {
                                        StatusChip("Settled", ElvoraColors.ForestBright)
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "${cp.invoiceCount} invoices • ${WeightUtils.formatKg(cp.netWeightGrams)} • Est. margin ${cp.marginPercent}%",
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

    if (showCustomerForm) {
        CustomerFormDialog(
            existing = null,
            currencySymbol = sym,
            onDismiss = { showCustomerForm = false },
            onSave = {
                onSaveCustomer(it)
                showCustomerForm = false
            },
        )
    }
}

@Composable
fun SaleDetailScreen(
    saleWithDetails: SaleWithDetails?,
    currencySymbol: String,
    onBack: () -> Unit,
    onRecordPayment: (Long, Long, Long, PaymentMethod, String, String) -> Unit,
    onCancelSale: (Long) -> Unit,
    onExportInvoicePdf: (SaleWithDetails) -> Unit,
) {
    if (saleWithDetails == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Invoice not found", color = ElvoraColors.TextSecondary)
        }
        return
    }
    val sale = saleWithDetails.sale
    var showPaymentSheet by remember { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                Text("← Back to Sales", color = ElvoraColors.ForestGlow)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(sale.invoiceNumber, style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                    Text(
                        saleWithDetails.customer.shopName.ifBlank { saleWithDetails.customer.name },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElvoraColors.TextSecondary,
                    )
                }
                OutlinedButton(onClick = { onExportInvoicePdf(saleWithDetails) }) {
                    Icon(Icons.Outlined.PictureAsPdf, null, tint = ElvoraColors.ForestGlow, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF", color = ElvoraColors.ForestGlow)
                }
            }
        }

        item {
            ElvoraCard {
                MetricRow("Invoice Date", DateUtils.formatDate(sale.saleDate))
                MetricRow("Delivery Date", DateUtils.formatDate(sale.deliveryDate))
                MetricRow("Payment Method", PaymentMethod.fromName(sale.paymentMethod).label)
                MetricRow(
                    "Status",
                    SaleStatus.fromName(sale.status).label,
                    when (sale.status) {
                        SaleStatus.PAID.name -> ElvoraColors.ForestBright
                        SaleStatus.PARTIAL.name -> ElvoraColors.AmberWarning
                        SaleStatus.CREDIT.name -> ElvoraColors.RedAlert
                        else -> ElvoraColors.TextMuted
                    },
                    bold = true,
                )
                HorizontalDivider(color = ElvoraColors.BorderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                MetricRow("Subtotal", MoneyUtils.formatInr(sale.subtotalPaise, currencySymbol))
                if (sale.discountPaise > 0L) MetricRow("Discount", "-${MoneyUtils.formatInr(sale.discountPaise, currencySymbol)}", ElvoraColors.AmberWarning)
                MetricRow("Invoice Total", MoneyUtils.formatInr(sale.totalPaise, currencySymbol), ElvoraColors.TextPrimary, bold = true)
                MetricRow("Paid Received", MoneyUtils.formatInr(sale.paidPaise, currencySymbol), ElvoraColors.BlueInfo)
                MetricRow("Outstanding Due", MoneyUtils.formatInr(sale.outstandingPaise, currencySymbol), if (sale.outstandingPaise > 0) ElvoraColors.AmberWarning else ElvoraColors.ForestBright, bold = true)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sale.outstandingPaise > 0L && sale.status != SaleStatus.CANCELLED.name) {
                    Button(
                        onClick = { showPaymentSheet = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                        modifier = Modifier.weight(1f),
                    ) { Text("Record Payment") }
                }
                if (sale.status != SaleStatus.CANCELLED.name) {
                    OutlinedButton(onClick = { showCancelConfirm = true }, modifier = Modifier.weight(1f)) {
                        Text("Cancel Invoice", color = ElvoraColors.RedAlert)
                    }
                }
            }
        }

        item { Text("Line Items", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary) }
        items(saleWithDetails.items, key = { it.id }) { item ->
            ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.productNameSnapshot, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                        Text(
                            "${WeightUtils.formatRawNumber(item.quantity)} ${item.unit.lowercase()} (${WeightUtils.formatSmart(item.totalWeightGrams)}) @ ${MoneyUtils.formatInr(item.unitPricePaiseSnapshot, currencySymbol)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElvoraColors.TextSecondary,
                        )
                    }
                    Text(MoneyUtils.formatInr(item.lineTotalPaise, currencySymbol), style = MaterialTheme.typography.titleSmall, color = ElvoraColors.ForestGlow)
                }
                if (item.returnedWeightGrams > 0L) {
                    Text(
                        "Returned: ${WeightUtils.formatSmart(item.returnedWeightGrams)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElvoraColors.RedAlert,
                    )
                }
            }
        }

        item { Text("Payment History (Cash Flow)", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary) }
        if (saleWithDetails.payments.isEmpty()) {
            item {
                ElvoraCard {
                    Text("No payments received yet — credit invoice is NOT counted as cash flow.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                }
            }
        } else {
            items(saleWithDetails.payments.sortedByDescending { it.paymentDate }, key = { "p_${it.id}" }) { p ->
                ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(PaymentMethod.fromName(p.paymentMethod).label, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                            Text(DateUtils.formatDate(p.paymentDate) + (if (p.reference.isNotBlank()) " • ${p.reference}" else ""), style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                        }
                        Text(MoneyUtils.formatInr(p.amountPaise, currencySymbol), style = MaterialTheme.typography.titleSmall, color = ElvoraColors.BlueInfo, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showPaymentSheet) {
        RecordPaymentSheet(
            invoiceNumber = sale.invoiceNumber,
            outstandingPaise = sale.outstandingPaise,
            currencySymbol = currencySymbol,
            onDismiss = { showPaymentSheet = false },
            onSave = { amt, dt, meth, ref, notes ->
                onRecordPayment(sale.id, amt, dt, meth, ref, notes)
                showPaymentSheet = false
            },
        )
    }

    if (showCancelConfirm) {
        ConfirmActionDialog(
            title = "Cancel ${sale.invoiceNumber}?",
            message = "This will mark the invoice cancelled and restock unsold weight back to inventory.",
            confirmLabel = "Cancel Invoice",
            destructive = true,
            onConfirm = {
                onCancelSale(sale.id)
                showCancelConfirm = false
            },
            onDismiss = { showCancelConfirm = false },
        )
    }
}

@Composable
fun CustomerDetailScreen(
    state: FarmDataState,
    customerId: Long,
    onBack: () -> Unit,
    onEditCustomer: (CustomerEntity) -> Unit,
    onOpenSaleDetail: (Long) -> Unit,
    onExportLedgerPdf: (CustomerEntity) -> Unit,
) {
    val customer = state.customers.firstOrNull { it.id == customerId }
    if (customer == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Customer not found", color = ElvoraColors.TextSecondary)
        }
        return
    }
    val sym = state.settings.currencySymbol
    val profit = state.customerProfitabilities().firstOrNull { it.customer.id == customerId }
    val customerSales = state.salesWithDetails.filter { it.sale.customerId == customerId }
    var showEdit by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
                Text("← Back to Customers", color = ElvoraColors.ForestGlow)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(customer.shopName.ifBlank { customer.name }, style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                    Text("${customer.name} • ${customer.phone.ifBlank { "No phone" }}", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                }
                OutlinedButton(onClick = { onExportLedgerPdf(customer) }) {
                    Icon(Icons.Outlined.PictureAsPdf, null, tint = ElvoraColors.ForestGlow, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ledger", color = ElvoraColors.ForestGlow)
                }
            }
        }

        if (profit != null) {
            item {
                ElvoraCard {
                    MetricRow("Customer Type", CustomerType.fromName(customer.customerType).label)
                    if (customer.address.isNotBlank()) MetricRow("Address", customer.address)
                    HorizontalDivider(color = ElvoraColors.BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
                    MetricRow("Total Purchases", MoneyUtils.formatInr(profit.grossPurchasesPaise, sym))
                    if (profit.returnsPaise > 0) MetricRow("Returns Adjusted", "-${MoneyUtils.formatInr(profit.returnsPaise, sym)}", ElvoraColors.RedAlert)
                    MetricRow("Total Paid", MoneyUtils.formatInr(profit.totalPaidPaise, sym), ElvoraColors.BlueInfo)
                    MetricRow("Outstanding Balance", MoneyUtils.formatInr(profit.outstandingPaise, sym), if (profit.outstandingPaise > 0) ElvoraColors.AmberWarning else ElvoraColors.ForestBright, bold = true)
                    HorizontalDivider(color = ElvoraColors.BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
                    MetricRow("Net Weight Sold", WeightUtils.formatKg(profit.netWeightGrams))
                    MetricRow("Est. Operating Profit", MoneyUtils.formatInr(profit.estimatedProfitPaise, sym), if (profit.estimatedProfitPaise >= 0) ElvoraColors.ForestGlow else ElvoraColors.RedAlert, bold = true)
                    MetricRow("Profit Margin", "${profit.marginPercent}%")
                }
            }
        }

        item {
            OutlinedButton(onClick = { showEdit = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Edit Customer Profile", color = ElvoraColors.TextPrimary)
            }
        }

        item { Text("Transaction History", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary) }
        if (customerSales.isEmpty()) {
            item { ElvoraCard { Text("No invoices for this customer yet.", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary) } }
        } else {
            items(customerSales, key = { it.sale.id }) { sw ->
                ElvoraCard(onClick = { onOpenSaleDetail(sw.sale.id) }, contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(sw.sale.invoiceNumber, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                            Text(DateUtils.formatDate(sw.sale.saleDate), style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(MoneyUtils.formatInr(sw.sale.totalPaise, sym), style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                            Text(
                                if (sw.sale.outstandingPaise > 0) "Due ${MoneyUtils.formatInr(sw.sale.outstandingPaise, sym)}" else "Paid",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sw.sale.outstandingPaise > 0) ElvoraColors.AmberWarning else ElvoraColors.ForestBright,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEdit) {
        CustomerFormDialog(
            existing = customer,
            currencySymbol = sym,
            onDismiss = { showEdit = false },
            onSave = {
                onEditCustomer(it)
                showEdit = false
            },
        )
    }
}
