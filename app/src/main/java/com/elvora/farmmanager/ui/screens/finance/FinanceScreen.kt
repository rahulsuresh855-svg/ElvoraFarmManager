package com.elvora.farmmanager.ui.screens.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.ui.components.ConfirmActionDialog
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraColumnChart
import com.elvora.farmmanager.ui.components.ElvoraSegmentedTabs
import com.elvora.farmmanager.ui.components.EmptyStateCard
import com.elvora.farmmanager.ui.components.KpiCard
import com.elvora.farmmanager.ui.components.MetricRow
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState

@Composable
fun FinanceScreen(
    state: FarmDataState,
    onAddExpense: () -> Unit,
    onEditExpense: (ExpenseEntity) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Analytics, 1 = Expenses
    var periodIdx by rememberSaveable { mutableIntStateOf(1) } // 0 = Today, 1 = This Month, 2 = All Time
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<ExpenseEntity?>(null) }
    val sym = state.settings.currencySymbol

    val today = DateUtils.todayEpochDay()
    val snap = remember(state.sales, state.payments, state.expenses, state.harvests, state.returns, periodIdx) {
        when (periodIdx) {
            0 -> state.financialSnapshotForRange(today, today)
            1 -> state.financialSnapshotForRange(DateUtils.startOfMonthEpochDay(), DateUtils.endOfMonthEpochDay())
            else -> state.allTimeFinancialSnapshot()
        }
    }
    val customerProfits = remember(state.customers, state.sales, state.payments, state.returns, state.expenses) {
        state.customerProfitabilities().take(5)
    }
    val batchPerfs = remember(state.batches, state.harvests, state.expenses) {
        state.batchPerformances()
    }

    val filteredExpenses = remember(state.expenses, selectedCategory) {
        if (selectedCategory == null) state.expenses else state.expenses.filter { it.category == selectedCategory }
    }

    Scaffold(
        containerColor = ElvoraColors.CharcoalBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddExpense,
                containerColor = ElvoraColors.ForestPrimary,
                contentColor = Color.White,
            ) {
                Icon(Icons.Outlined.Add, "Add Expense")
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
                Text("Finance & P&L", style = MaterialTheme.typography.headlineMedium, color = ElvoraColors.TextPrimary)
                Text(
                    "Accrual revenue, strict cash flow, unit economics & expenses",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextSecondary,
                )
            }

            item {
                ElvoraSegmentedTabs(
                    tabs = listOf("Analytics & P&L", "Expenses (${state.expenses.size})"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            if (selectedTab == 0) {
                item {
                    ElvoraSegmentedTabs(
                        tabs = listOf("Today", "This Month", "All Time"),
                        selectedIndex = periodIdx,
                        onSelect = { periodIdx = it },
                    )
                }

                // Revenue vs Cash Flow separation card
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = "Net Revenue",
                            value = MoneyUtils.formatInrCompact(snap.netRevenuePaise, sym),
                            subtitle = "Returns: ${MoneyUtils.formatInrCompact(snap.customerReturnPaise, sym)}",
                            icon = Icons.AutoMirrored.Outlined.TrendingUp,
                            accentColor = ElvoraColors.ForestBright,
                            modifier = Modifier.weight(1f),
                        )
                        KpiCard(
                            label = "Cash Collected",
                            value = MoneyUtils.formatInrCompact(snap.cashCollectedPaise, sym),
                            subtitle = "Excludes credit dues",
                            icon = Icons.Outlined.AccountBalanceWallet,
                            accentColor = ElvoraColors.BlueInfo,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = "Operating Expenses",
                            value = MoneyUtils.formatInrCompact(snap.totalExpensesPaise, sym),
                            subtitle = "${snap.expensesByCategory.size} active categories",
                            icon = Icons.AutoMirrored.Outlined.TrendingDown,
                            accentColor = ElvoraColors.RedAlert,
                            modifier = Modifier.weight(1f),
                        )
                        KpiCard(
                            label = "Net Operating Profit",
                            value = MoneyUtils.formatInrCompact(snap.netOperatingProfitPaise, sym),
                            subtitle = "Net margin: ${snap.netOperatingMarginPercent}%",
                            icon = Icons.Outlined.Insights,
                            accentColor = if (snap.netOperatingProfitPaise >= 0) ElvoraColors.ForestGlow else ElvoraColors.RedAlert,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Cash vs Revenue vs Expense vs Profit Bar Chart
                item {
                    ElvoraCard {
                        Text("Revenue, Cash, Expense & Profit ($sym)", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                        Text(
                            "Credit invoices remain in Receivables — never counted as Cash Collected.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElvoraColors.TextMuted,
                        )
                        Spacer(Modifier.height(10.dp))
                        ElvoraColumnChart(
                            labels = listOf("Rev", "Cash", "Exp", "Profit"),
                            values = listOf(
                                snap.netRevenuePaise / 100.0,
                                snap.cashCollectedPaise / 100.0,
                                snap.totalExpensesPaise / 100.0,
                                (snap.netOperatingProfitPaise.coerceAtLeast(0L)) / 100.0,
                            ),
                            barColor = ElvoraColors.BlueInfo,
                            yUnitPrefix = sym,
                        )
                    }
                }

                // Unit Economics
                item {
                    ElvoraCard {
                        Text("Unit Economics & Break-Even", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        MetricRow("Outstanding Receivables (All)", MoneyUtils.formatInr(snap.outstandingReceivablesPaise, sym), ElvoraColors.AmberWarning, bold = true)
                        HorizontalDivider(color = ElvoraColors.BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
                        MetricRow("Salable Harvested", WeightUtils.formatKg(snap.salableHarvestedGrams))
                        MetricRow("Net Sold (After Returns)", WeightUtils.formatKg(snap.soldNetGrams))
                        MetricRow("Wastage & Contamination", WeightUtils.formatKg(snap.wastageGrams), if (snap.wastageGrams > 0) ElvoraColors.RedAlert else ElvoraColors.TextPrimary)
                        HorizontalDivider(color = ElvoraColors.BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
                        MetricRow("Avg Selling Price / kg", MoneyUtils.formatInr(snap.avgSellingPricePerKgPaise, sym))
                        MetricRow("Production Cost / kg", MoneyUtils.formatInr(snap.costPerKgPaise, sym), ElvoraColors.AmberWarning)
                        MetricRow("Profit / kg", MoneyUtils.formatInr(snap.profitPerKgPaise, sym), if (snap.profitPerKgPaise >= 0) ElvoraColors.ForestGlow else ElvoraColors.RedAlert, bold = true)
                        MetricRow("Gross Margin", "${snap.grossMarginPercent}%")
                        MetricRow("Net Operating Margin", "${snap.netOperatingMarginPercent}%")
                        val breakEvenText = when {
                            snap.breakEvenKg < 0.0 -> "Raise price / cut var. cost"
                            snap.breakEvenKg == 0.0 -> "No fixed cost logged"
                            else -> "${snap.breakEvenKg} kg"
                        }
                        MetricRow("Break-Even Sales Qty", breakEvenText, ElvoraColors.ForestGlow, bold = true)
                    }
                }

                // Expense Breakdown Chart + List
                if (snap.expensesByCategory.isNotEmpty()) {
                    item {
                        ElvoraCard {
                            Text("Expenses by Category ($sym)", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                            Spacer(Modifier.height(10.dp))
                            val sortedCats = snap.expensesByCategory.entries.sortedByDescending { it.value }
                            ElvoraColumnChart(
                                labels = sortedCats.take(6).map { it.key.label.take(4) },
                                values = sortedCats.take(6).map { it.value / 100.0 },
                                barColor = ElvoraColors.AmberWarning,
                                yUnitPrefix = sym,
                            )
                            Spacer(Modifier.height(10.dp))
                            val totalExp = snap.totalExpensesPaise.coerceAtLeast(1L)
                            sortedCats.forEach { (cat, amt) ->
                                val pct = MoneyUtils.percent(amt, totalExp)
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(cat.label, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextPrimary)
                                        Text("${MoneyUtils.formatInr(amt, sym)} ($pct%)", style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(ElvoraColors.SurfaceHigh),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth((amt.toFloat() / totalExp.toFloat()).coerceIn(0f, 1f))
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(ElvoraColors.AmberWarning),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Batch Cost / Performance
                if (batchPerfs.isNotEmpty()) {
                    item {
                        ElvoraCard {
                            Text("Batch Cost & Yield Performance", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                            Spacer(Modifier.height(6.dp))
                            batchPerfs.forEach { bp ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(bp.batch.batchCode, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                                        Text(
                                            "${WeightUtils.formatKg(bp.totalHarvestGrams)} • ${bp.yieldPerBagGrams} g/bag • Contam ${bp.contaminationRatePercent}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElvoraColors.TextSecondary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(MoneyUtils.formatInr(bp.totalCostPaise, sym), style = MaterialTheme.typography.titleSmall, color = ElvoraColors.AmberWarning)
                                        Text(
                                            if (bp.totalHarvestGrams > 0) "${MoneyUtils.formatInr(bp.costPerKgPaise, sym)}/kg" else "No yield",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElvoraColors.TextMuted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Customer profitability ranking
                if (customerProfits.isNotEmpty()) {
                    item {
                        ElvoraCard {
                            Text("Customer-Wise Profitability", style = MaterialTheme.typography.titleMedium, color = ElvoraColors.TextPrimary)
                            Spacer(Modifier.height(6.dp))
                            customerProfits.forEach { cp ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cp.customer.shopName.ifBlank { cp.customer.name }, style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                                        Text("Net Rev: ${MoneyUtils.formatInr(cp.netRevenuePaise, sym)} • ${WeightUtils.formatKg(cp.netWeightGrams)}", style = MaterialTheme.typography.labelSmall, color = ElvoraColors.TextSecondary)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            MoneyUtils.formatInr(cp.estimatedProfitPaise, sym, showPlus = true),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (cp.estimatedProfitPaise >= 0) ElvoraColors.ForestGlow else ElvoraColors.RedAlert,
                                        )
                                        Text("${cp.marginPercent}% margin", style = MaterialTheme.typography.labelSmall, color = ElvoraColors.TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Expenses tab
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ElvoraColors.ForestSoft, selectedLabelColor = ElvoraColors.ForestGlow),
                        )
                        ExpenseCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat.name,
                                onClick = { selectedCategory = if (selectedCategory == cat.name) null else cat.name },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ElvoraColors.ForestSoft, selectedLabelColor = ElvoraColors.ForestGlow),
                            )
                        }
                    }
                }

                if (filteredExpenses.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            title = "No expenses logged",
                            subtitle = "Track electricity, spawn, substrate, packaging, labour, transport, rent & equipment.",
                            actionLabel = "Add Expense",
                            onAction = onAddExpense,
                        )
                    }
                } else {
                    items(filteredExpenses, key = { "e_${it.id}" }) { exp ->
                        ElvoraCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatusChip(ExpenseCategory.fromName(exp.category).label, ElvoraColors.AmberWarning)
                                        Text(DateUtils.formatRelativeOrDate(exp.expenseDate), style = MaterialTheme.typography.labelSmall, color = ElvoraColors.TextMuted)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        exp.vendorName.ifBlank { PaymentMethod.fromName(exp.paymentMethod).label },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ElvoraColors.TextPrimary,
                                    )
                                    if (exp.notes.isNotBlank()) {
                                        Text(exp.notes, style = MaterialTheme.typography.bodySmall, color = ElvoraColors.TextSecondary)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        MoneyUtils.formatInr(exp.amountPaise, sym),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = ElvoraColors.RedAlert,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Row {
                                        IconButton(onClick = { onEditExpense(exp) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Outlined.Edit, "Edit", tint = ElvoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { deleteTarget = exp }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Outlined.DeleteOutline, "Delete", tint = ElvoraColors.TextMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    deleteTarget?.let { exp ->
        ConfirmActionDialog(
            title = "Delete Expense?",
            message = "Remove ${MoneyUtils.formatInr(exp.amountPaise, sym)} (${ExpenseCategory.fromName(exp.category).label})?",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                onDeleteExpense(exp)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}
