package com.elvora.farmmanager.ui.screens.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.ui.components.ElvoraCard
import com.elvora.farmmanager.ui.components.ElvoraColumnChart
import com.elvora.farmmanager.ui.components.ElvoraLineChart
import com.elvora.farmmanager.ui.components.ElvoraSegmentedTabs
import com.elvora.farmmanager.ui.components.KpiCard
import com.elvora.farmmanager.ui.components.QuickActionButton
import com.elvora.farmmanager.ui.components.SectionHeader
import com.elvora.farmmanager.ui.components.StatusChip
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmDataState

@Composable
fun DashboardScreen(
    state: FarmDataState,
    onQuickHarvest: () -> Unit,
    onQuickSale: () -> Unit,
    onQuickExpense: () -> Unit,
    onQuickBatch: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenAiAdvisor: () -> Unit,
    onOpenSaleDetail: (Long) -> Unit,
    onLoadSampleData: () -> Unit,
) {
    val dash = state.dashboard
    val sym = state.settings.currencySymbol
    val today = DateUtils.todayEpochDay()
    var chartPeriod by rememberSaveable { mutableIntStateOf(0) } // 0 = Weekly (7d), 1 = Monthly (30d)

    val monthSnap = remember(state.sales, state.payments, state.expenses, state.harvests, state.returns) {
        state.financialSnapshotForRange(
            DateUtils.startOfMonthEpochDay(),
            DateUtils.endOfMonthEpochDay(),
        )
    }

    val (salesLabels, salesValues, prodLabels, prodValues) = remember(state.sales, state.harvests, chartPeriod) {
        if (chartPeriod == 0) {
            val days = (6L downTo 0L).map { today - it }
            val lbls = days.map { DateUtils.formatDayOfWeekShort(it) }
            val sVals = days.map { d ->
                state.sales.filter { it.saleDate == d && it.status != "CANCELLED" }.sumOf { it.totalPaise } / 100.0
            }
            val pVals = days.map { d ->
                state.harvests.filter { it.harvestDate == d }.sumOf { it.totalWeightGrams } / 1000.0
            }
            ChartBundle(lbls, sVals, lbls, pVals)
        } else {
            // 6 five-day buckets across last 30 days for clean readable labels
            val buckets = (5 downTo 0).map { i ->
                val end = today - (i * 5L)
                val start = end - 4L
                start to end
            }
            val lbls = buckets.map { (_, end) -> DateUtils.formatShort(end) }
            val sVals = buckets.map { (start, end) ->
                state.sales.filter { it.saleDate in start..end && it.status != "CANCELLED" }.sumOf { it.totalPaise } / 100.0
            }
            val pVals = buckets.map { (start, end) ->
                state.harvests.filter { it.harvestDate in start..end }.sumOf { it.totalWeightGrams } / 1000.0
            }
            ChartBundle(lbls, sVals, lbls, pVals)
        }
    }

    val recentSales = remember(state.salesWithDetails) { state.salesWithDetails.take(4) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.settings.farmName.ifBlank { "Elvora Farm Manager" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElvoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${DateUtils.formatDate(today)}  •  ${dash.activeBatchesCount} active batches",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElvoraColors.TextSecondary,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (dash.lowStockCount > 0) ElvoraColors.AmberContainer else ElvoraColors.SurfaceCard)
                        .border(
                            1.dp,
                            if (dash.lowStockCount > 0) ElvoraColors.AmberWarning.copy(alpha = 0.5f) else ElvoraColors.BorderSubtle,
                            CircleShape,
                        )
                        .clickable { onOpenInventory() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (dash.lowStockCount > 0) Icons.Outlined.NotificationsActive else Icons.Outlined.Inventory2,
                        contentDescription = "Stock Alerts",
                        tint = if (dash.lowStockCount > 0) ElvoraColors.AmberWarning else ElvoraColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Hero Operating Profit Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF15452B), Color(0xFF102B1D), Color(0xFF17201C)),
                        ),
                    )
                    .border(1.dp, ElvoraColors.ForestPrimary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                    .clickable { onOpenFinance() }
                    .padding(18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "NET OPERATING PROFIT (TODAY)",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElvoraColors.ForestGlow.copy(alpha = 0.9f),
                        )
                        StatusChip(
                            label = "Month: ${MoneyUtils.formatInrCompact(monthSnap.netOperatingProfitPaise, sym)}",
                            color = if (monthSnap.netOperatingProfitPaise >= 0) ElvoraColors.ForestGlow else ElvoraColors.RedAlert,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = MoneyUtils.formatInr(dash.todayProfitPaise, sym, showPlus = true),
                        style = MaterialTheme.typography.displaySmall,
                        color = if (dash.todayProfitPaise >= 0L) Color.White else ElvoraColors.RedAlert,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MiniHeroStat(
                            label = "Today's Cash In",
                            value = MoneyUtils.formatInr(dash.todayCashCollectedPaise, sym),
                            color = ElvoraColors.BlueInfo,
                            modifier = Modifier.weight(1f),
                        )
                        MiniHeroStat(
                            label = "Credit Pending",
                            value = MoneyUtils.formatInr(dash.outstandingPaymentsPaise, sym),
                            color = ElvoraColors.AmberWarning,
                            modifier = Modifier.weight(1f),
                        )
                        MiniHeroStat(
                            label = "Month Margin",
                            value = "${monthSnap.netOperatingMarginPercent}%",
                            color = ElvoraColors.ForestGlow,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Quick Actions (1-tap data entry)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickActionButton(Icons.Outlined.Eco, "Harvest", ElvoraColors.ForestBright, onQuickHarvest, Modifier.weight(1f))
                QuickActionButton(Icons.Outlined.PointOfSale, "New Sale", ElvoraColors.BlueInfo, onQuickSale, Modifier.weight(1f))
                QuickActionButton(Icons.Outlined.AccountBalanceWallet, "Expense", ElvoraColors.AmberWarning, onQuickExpense, Modifier.weight(1f))
                QuickActionButton(Icons.Outlined.AddBox, "New Batch", ElvoraColors.ForestGlow, onQuickBatch, Modifier.weight(1f))
            }
        }

        // KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        label = "Today's Sales",
                        value = MoneyUtils.formatInr(dash.todaySalesPaise, sym),
                        subtitle = "Month: ${MoneyUtils.formatInrCompact(monthSnap.netRevenuePaise, sym)}",
                        icon = Icons.AutoMirrored.Outlined.TrendingUp,
                        accentColor = ElvoraColors.ForestBright,
                        onClick = onOpenFinance,
                        modifier = Modifier.weight(1f),
                    )
                    KpiCard(
                        label = "Today's Harvest",
                        value = WeightUtils.formatKg(dash.todayHarvestGrams),
                        subtitle = "Month: ${WeightUtils.formatKg(monthSnap.salableHarvestedGrams)}",
                        icon = Icons.Outlined.Eco,
                        accentColor = ElvoraColors.ForestGlow,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        label = "Today's Expenses",
                        value = MoneyUtils.formatInr(dash.todayExpensesPaise, sym),
                        subtitle = "Month: ${MoneyUtils.formatInrCompact(monthSnap.totalExpensesPaise, sym)}",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        accentColor = ElvoraColors.RedAlert,
                        onClick = onOpenFinance,
                        modifier = Modifier.weight(1f),
                    )
                    KpiCard(
                        label = "Available Stock",
                        value = WeightUtils.formatKg(dash.availableMushroomStockGrams),
                        subtitle = "${(dash.availableMushroomStockGrams / state.settings.defaultPackWeightGrams.coerceAtLeast(1L))} packs (${state.settings.defaultPackWeightGrams}g)",
                        icon = Icons.Outlined.Inventory2,
                        accentColor = ElvoraColors.BlueInfo,
                        onClick = onOpenInventory,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Empty-state honest onboarding prompt (when no transactions exist yet)
        if (!dash.hasAnyActivity) {
            item {
                ElvoraCard(
                    containerColor = ElvoraColors.SurfaceElevated,
                    borderColor = ElvoraColors.ForestPrimary.copy(alpha = 0.5f),
                ) {
                    Text(
                        "Welcome to Elvora Farm Manager",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElvoraColors.TextPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Your database is clean with zero fabricated records. Start by recording your first batch or harvest, or load an optional sample dataset to explore charts, QR codes, reports, and AI insights.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElvoraColors.TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onQuickHarvest,
                            colors = ButtonDefaults.buttonColors(containerColor = ElvoraColors.ForestPrimary),
                        ) {
                            Text("Record Harvest")
                        }
                        OutlinedButton(onClick = onLoadSampleData) {
                            Text("Load Sample Data", color = ElvoraColors.ForestGlow)
                        }
                    }
                }
            }
        }

        // Low stock / AI banner
        if (dash.lowStockCount > 0 && dash.hasAnyActivity) {
            item {
                ElvoraCard(
                    containerColor = ElvoraColors.AmberContainer.copy(alpha = 0.55f),
                    borderColor = ElvoraColors.AmberWarning.copy(alpha = 0.45f),
                    onClick = onOpenInventory,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ElvoraColors.AmberWarning)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${dash.lowStockCount} inventory item${if (dash.lowStockCount > 1) "s" else ""} at or below threshold",
                                style = MaterialTheme.typography.titleSmall,
                                color = ElvoraColors.TextPrimary,
                            )
                            Text(
                                state.lowStockItems.take(2).joinToString(", ") { it.name },
                                style = MaterialTheme.typography.bodySmall,
                                color = ElvoraColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text("View", style = MaterialTheme.typography.labelLarge, color = ElvoraColors.AmberWarning)
                    }
                }
            }
        }

        // Charts section
        item {
            SectionHeader(title = "Sales & Production Trends")
            Spacer(Modifier.height(8.dp))
            ElvoraSegmentedTabs(
                tabs = listOf("Last 7 Days", "Last 30 Days"),
                selectedIndex = chartPeriod,
                onSelect = { chartPeriod = it },
            )
        }

        item {
            ElvoraCard {
                Text("Sales Revenue ($sym)", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (chartPeriod == 0) "Daily invoiced revenue" else "5-day rolling revenue buckets",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextMuted,
                )
                Spacer(Modifier.height(10.dp))
                ElvoraColumnChart(
                    labels = salesLabels,
                    values = salesValues,
                    barColor = ElvoraColors.ForestBright,
                    yUnitPrefix = sym,
                )
            }
        }

        item {
            ElvoraCard {
                Text("Harvest Yield Trend (kg)", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Salable Grade A + B + C output",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElvoraColors.TextMuted,
                )
                Spacer(Modifier.height(10.dp))
                ElvoraLineChart(
                    labels = prodLabels,
                    values = prodValues,
                    lineColor = ElvoraColors.ForestGlow,
                    yUnitSuffix = " kg",
                )
            }
        }

        // AI Advisor Entry Banner
        item {
            ElvoraCard(
                containerColor = ElvoraColors.SurfaceElevated,
                borderColor = ElvoraColors.ForestBright.copy(alpha = 0.35f),
                onClick = onOpenAiAdvisor,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ElvoraColors.ForestSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ElvoraColors.ForestGlow)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Business Advisor", style = MaterialTheme.typography.titleSmall, color = ElvoraColors.TextPrimary)
                        Text(
                            "Offline analytics on yield, contamination, electricity, wastage & margins.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElvoraColors.TextSecondary,
                        )
                    }
                }
            }
        }

        // Recent Sales
        if (recentSales.isNotEmpty()) {
            item {
                SectionHeader(title = "Recent Invoices", actionLabel = "Finance", onActionClick = onOpenFinance)
            }
            items(recentSales, key = { it.sale.id }) { sw ->
                ElvoraCard(
                    onClick = { onOpenSaleDetail(sw.sale.id) },
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                sw.customer.shopName.ifBlank { sw.customer.name },
                                style = MaterialTheme.typography.titleSmall,
                                color = ElvoraColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Schedule, null, tint = ElvoraColors.TextMuted, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "${sw.sale.invoiceNumber} • ${DateUtils.formatRelativeOrDate(sw.sale.saleDate)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElvoraColors.TextMuted,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                MoneyUtils.formatInr(sw.sale.totalPaise, sym),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                color = ElvoraColors.TextPrimary,
                            )
                            val statusColor = when (sw.sale.status) {
                                "PAID" -> ElvoraColors.ForestBright
                                "PARTIAL" -> ElvoraColors.AmberWarning
                                "CREDIT" -> ElvoraColors.RedAlert
                                else -> ElvoraColors.TextMuted
                            }
                            StatusChip(label = sw.sale.status, color = statusColor)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MiniHeroStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ElvoraColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class ChartBundle(
    val salesLabels: List<String>,
    val salesValues: List<Double>,
    val prodLabels: List<String>,
    val prodValues: List<Double>,
)
