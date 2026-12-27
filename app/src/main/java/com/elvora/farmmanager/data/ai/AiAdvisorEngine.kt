package com.elvora.farmmanager.data.ai

import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.InsightCategory
import com.elvora.farmmanager.domain.model.InsightSeverity
import com.elvora.farmmanager.domain.model.InventoryCategory
import com.elvora.farmmanager.domain.model.ReturnType
import com.elvora.farmmanager.ui.viewmodel.FarmDataState
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class FarmInsight(
    val id: String,
    val title: String,
    val category: InsightCategory,
    val severity: InsightSeverity,
    val evidence: String,
    val recommendation: String,
)

/**
 * 100% honest, database-driven AI Business Advisor.
 * Core analysis runs completely offline using stored Room records — never fabricates financial figures.
 * Optionally calls a user-configured OpenAI-compatible chat endpoint if an API key is provided.
 */
object AiAdvisorEngine {

    fun analyzeOffline(state: FarmDataState): List<FarmInsight> {
        val insights = mutableListOf<FarmInsight>()
        val sym = state.settings.currencySymbol
        val today = DateUtils.todayEpochDay()

        if (!state.dashboard.hasAnyActivity) {
            return listOf(
                FarmInsight(
                    id = "no_data",
                    title = "Add farm records to unlock insights",
                    category = InsightCategory.PRODUCTION,
                    severity = InsightSeverity.INFO,
                    evidence = "No harvests, sales, expenses, or batches are stored yet.",
                    recommendation = "Record your daily harvests, sales, and expenses (or load sample data from Settings) so the advisor can analyze real trends without guessing.",
                ),
            )
        }

        // 1. Declining production trend (last 7 days vs prior 7 days)
        val last7Yield = state.harvests.filter { it.harvestDate in (today - 6)..today }.sumOf { it.totalWeightGrams }
        val prev7Yield = state.harvests.filter { it.harvestDate in (today - 13)..(today - 7) }.sumOf { it.totalWeightGrams }
        if (prev7Yield > 0L && last7Yield > 0L) {
            val changePct = MoneyUtils.percent(last7Yield - prev7Yield, prev7Yield)
            if (changePct <= -15.0) {
                insights.add(
                    FarmInsight(
                        id = "prod_decline",
                        title = "Production dropped ${kotlin.math.abs(changePct)}% this week",
                        category = InsightCategory.PRODUCTION,
                        severity = InsightSeverity.WARNING,
                        evidence = "Last 7 days: ${WeightUtils.formatKg(last7Yield)} vs previous 7 days: ${WeightUtils.formatKg(prev7Yield)}.",
                        recommendation = "Check fruiting room humidity (85–90%), fresh air exchange, and whether active bags are entering late flushes that need a new batch rotated in.",
                    ),
                )
            } else if (changePct >= 15.0) {
                insights.add(
                    FarmInsight(
                        id = "prod_up",
                        title = "Production grew +$changePct% week-over-week",
                        category = InsightCategory.PRODUCTION,
                        severity = InsightSeverity.POSITIVE,
                        evidence = "Last 7 days: ${WeightUtils.formatKg(last7Yield)} vs previous 7 days: ${WeightUtils.formatKg(prev7Yield)}.",
                        recommendation = "Align retail packaging stock (100g packs) and notify wholesale customers early to prevent unsold surplus.",
                    ),
                )
            }
        }

        // 2. Increasing electricity expenses
        val elecExpenses = state.expenses
            .filter { it.category == ExpenseCategory.ELECTRICITY.name }
            .sortedBy { it.expenseDate }
        if (elecExpenses.size >= 2) {
            val latest = elecExpenses.last().amountPaise
            val previousAvg = elecExpenses.dropLast(1).map { it.amountPaise }.average().toLong()
            if (previousAvg > 0L) {
                val spikePct = MoneyUtils.percent(latest - previousAvg, previousAvg)
                if (spikePct >= 20.0) {
                    insights.add(
                        FarmInsight(
                            id = "elec_spike",
                            title = "Electricity cost jumped +$spikePct%",
                            category = InsightCategory.EXPENSES,
                            severity = InsightSeverity.CRITICAL,
                            evidence = "Latest bill: ${MoneyUtils.formatInr(latest, sym)} vs prior average: ${MoneyUtils.formatInr(previousAvg, sym)}.",
                            recommendation = "Audit humidifier/cooling timers, seal room insulation gaps, and run pasteurization/autoclaving in larger consolidated batches.",
                        ),
                    )
                }
            }
        }

        // 3. High contamination rates per batch
        state.batches.filter { it.totalBags > 0 }.forEach { batch ->
            val contamPct = MoneyUtils.percent(batch.contaminatedBags.toLong(), batch.totalBags.toLong())
            if (contamPct >= 8.0) {
                insights.add(
                    FarmInsight(
                        id = "contam_${batch.id}",
                        title = "High contamination in ${batch.batchCode} ($contamPct%)",
                        category = InsightCategory.CONTAMINATION,
                        severity = InsightSeverity.CRITICAL,
                        evidence = "${batch.contaminatedBags} of ${batch.totalBags} bags affected (Spawn: ${batch.spawnSource.ifBlank { "unspecified" }}).",
                        recommendation = "Isolate affected bags immediately, review substrate pasteurization temperature/duration, and compare contamination rates across spawn suppliers.",
                    ),
                )
            }
        }

        // 4. Low-profit or negative-margin customers
        val custProfits = state.customerProfitabilities().filter { it.netRevenuePaise > 0L }
        custProfits.filter { it.marginPercent < 20.0 }.forEach { cp ->
            insights.add(
                FarmInsight(
                    id = "cust_margin_${cp.customer.id}",
                    title = "Low margin on ${cp.customer.shopName.ifBlank { cp.customer.name }} (${cp.marginPercent}%)",
                    category = InsightCategory.CUSTOMERS,
                    severity = if (cp.estimatedProfitPaise < 0) InsightSeverity.CRITICAL else InsightSeverity.WARNING,
                    evidence = "Net revenue ${MoneyUtils.formatInr(cp.netRevenuePaise, sym)} for ${WeightUtils.formatKg(cp.netWeightGrams)} (Est. profit ${MoneyUtils.formatInr(cp.estimatedProfitPaise, sym)}).",
                    recommendation = "Review wholesale discounts, pack sizes, or transport frequency for this buyer to raise margin above 25%.",
                ),
            )
        }

        // 5. Overdue / high credit receivables
        val overdueCustomers = custProfits.filter { it.outstandingPaise >= 100_000L } // >= ₹1,000
        if (overdueCustomers.isNotEmpty()) {
            val top = overdueCustomers.maxByOrNull { it.outstandingPaise }!!
            insights.add(
                FarmInsight(
                    id = "receivables",
                    title = "${MoneyUtils.formatInr(overdueCustomers.sumOf { it.outstandingPaise }, sym)} pending in customer credit",
                    category = InsightCategory.SALES,
                    severity = InsightSeverity.WARNING,
                    evidence = "Highest due: ${top.customer.shopName.ifBlank { top.customer.name }} (${MoneyUtils.formatInr(top.outstandingPaise, sym)}).",
                    recommendation = "Send payment reminders before supplying the next credit delivery. Remember credit invoices are not cash in hand.",
                ),
            )
        }

        // 6. Unsold / excess mushroom stock
        val mushroomStock = state.inventoryItems
            .filter { it.category == InventoryCategory.FINISHED_MUSHROOM.name }
            .sumOf { it.quantityScaled }
        if (mushroomStock >= 5000L) {
            insights.add(
                FarmInsight(
                    id = "unsold_stock",
                    title = "High fresh stock on hand (${WeightUtils.formatKg(mushroomStock)})",
                    category = InsightCategory.INVENTORY,
                    severity = InsightSeverity.WARNING,
                    evidence = "Fresh oyster mushrooms have a short chilled shelf life.",
                    recommendation = "Push retail 100g pack promos, contact restaurants for bulk pickup, or dehydrate surplus into Dried Oyster Mushroom stock.",
                ),
            )
        }

        // 7. Abnormal wastage
        val rec = state.stockReconciliation()
        val totalLoss = rec.wastageAndSpoilageGrams + rec.unsoldRecordedGrams
        if (rec.harvestedGrams > 0L) {
            val wastePct = MoneyUtils.percent(totalLoss, rec.harvestedGrams)
            if (wastePct >= 5.0) {
                insights.add(
                    FarmInsight(
                        id = "wastage",
                        title = "Wastage reached $wastePct% of harvested output",
                        category = InsightCategory.WASTAGE,
                        severity = InsightSeverity.CRITICAL,
                        evidence = "${WeightUtils.formatKg(totalLoss)} lost out of ${WeightUtils.formatKg(rec.harvestedGrams)} harvested.",
                        recommendation = "Pre-chill mushrooms promptly after harvest, check moisture levels in storage bags, and tighten order-to-harvest planning.",
                    ),
                )
            }
        }

        // 8. Sales trend summary
        val monthSnap = state.financialSnapshotForRange(DateUtils.startOfMonthEpochDay(), DateUtils.endOfMonthEpochDay())
        if (monthSnap.netRevenuePaise > 0L) {
            val collectionRate = MoneyUtils.percent(monthSnap.cashCollectedPaise, monthSnap.netRevenuePaise)
            insights.add(
                FarmInsight(
                    id = "sales_cash_health",
                    title = "Monthly cash collection rate is $collectionRate%",
                    category = InsightCategory.SALES,
                    severity = if (collectionRate >= 80.0) InsightSeverity.POSITIVE else InsightSeverity.WARNING,
                    evidence = "Collected ${MoneyUtils.formatInr(monthSnap.cashCollectedPaise, sym)} against ${MoneyUtils.formatInr(monthSnap.netRevenuePaise, sym)} net revenue. Profit/kg: ${MoneyUtils.formatInr(monthSnap.profitPerKgPaise, sym)}.",
                    recommendation = if (collectionRate >= 80.0) "Healthy cash cycle. Reinvest surplus into scheduled spawn & straw procurement." else "Tighten credit terms to protect working capital for electricity and substrate costs.",
                ),
            )
        }

        if (insights.isEmpty()) {
            val allTime = state.allTimeFinancialSnapshot()
            insights.add(
                FarmInsight(
                    id = "all_time_summary",
                    title = "Farm operations are steady with no active alerts",
                    category = InsightCategory.PRODUCTION,
                    severity = InsightSeverity.INFO,
                    evidence = "All-time net revenue: ${MoneyUtils.formatInr(allTime.netRevenuePaise, sym)}, cash collected: ${MoneyUtils.formatInr(allTime.cashCollectedPaise, sym)}, harvested: ${WeightUtils.formatKg(allTime.salableHarvestedGrams)}.",
                    recommendation = "Continue logging daily harvests, sales, and expenses to unlock weekly yield trends and monthly cash-collection alerts.",
                ),
            )
        }

        return insights
    }

    /**
     * Optional online LLM narrative summary using user-supplied OpenAI-compatible API key & endpoint.
     * Sends only aggregated farm metrics (never fabricates data). Fails gracefully if offline or misconfigured.
     */
    suspend fun generateOptionalAiNarrative(
        state: FarmDataState,
        apiKeyOverride: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = (apiKeyOverride ?: state.settings.aiApiKey).trim()
        val endpoint = state.settings.aiEndpoint.trim().ifBlank { "https://api.openai.com/v1/chat/completions" }
        val model = state.settings.aiModel.trim().ifBlank { "gpt-4o-mini" }
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Add an optional API key in Settings to use cloud AI commentary."))
        }

        val snap = state.allTimeFinancialSnapshot()
        val offlineFacts = analyzeOffline(state).joinToString("\n") { "- ${it.title}: ${it.evidence}" }
        val prompt = """
            You are an agricultural business advisor for an Oyster Mushroom Farm (currency INR ₹).
            Give 3 concise, practical recommendations based ONLY on these verified database metrics (never invent numbers):
            - Net Revenue: ${MoneyUtils.formatInr(snap.netRevenuePaise)}
            - Cash Collected: ${MoneyUtils.formatInr(snap.cashCollectedPaise)}
            - Operating Expenses: ${MoneyUtils.formatInr(snap.totalExpensesPaise)}
            - Net Operating Profit: ${MoneyUtils.formatInr(snap.netOperatingProfitPaise)}
            - Cost/kg: ${MoneyUtils.formatInr(snap.costPerKgPaise)}, Avg Price/kg: ${MoneyUtils.formatInr(snap.avgSellingPricePerKgPaise)}
            - Harvested: ${WeightUtils.formatKg(snap.salableHarvestedGrams)}, Wastage: ${WeightUtils.formatKg(snap.wastageGrams)}
            Signals detected:
            $offlineFacts
        """.trimIndent()

        try {
            val gson = Gson()
            val body = gson.toJson(
                mapOf(
                    "model" to model,
                    "messages" to listOf(mapOf("role" to "user", "content" to prompt)),
                    "temperature" to 0.3,
                    "max_tokens" to 300,
                ),
            )
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("AI API returned HTTP $code"))
            }
            @Suppress("UNCHECKED_CAST")
            val parsed = gson.fromJson(responseText, Map::class.java) as? Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val choices = parsed?.get("choices") as? List<Map<String, Any?>>
            @Suppress("UNCHECKED_CAST")
            val msg = choices?.firstOrNull()?.get("message") as? Map<String, Any?>
            val content = msg?.get("content")?.toString()?.trim()
                ?: return@withContext Result.failure(IllegalStateException("Unexpected AI response format."))
            Result.success(content)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
