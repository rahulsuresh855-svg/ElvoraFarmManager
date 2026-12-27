package com.elvora.farmmanager.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.elvora.farmmanager.core.util.DateUtils
import com.elvora.farmmanager.core.util.MoneyUtils
import com.elvora.farmmanager.core.util.WeightUtils
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.SaleWithDetails
import com.elvora.farmmanager.domain.model.ExpenseCategory
import com.elvora.farmmanager.domain.model.ExportFormat
import com.elvora.farmmanager.domain.model.InventoryCategory
import com.elvora.farmmanager.domain.model.PaymentMethod
import com.elvora.farmmanager.domain.model.ReportType
import com.elvora.farmmanager.domain.model.SaleStatus
import com.elvora.farmmanager.ui.viewmodel.FarmDataState
import java.io.File
import java.io.FileOutputStream

object ReportExporter {

    private const val PAGE_WIDTH = 595 // A4 points (72 dpi)
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f

    fun exportAndShareReport(
        context: Context,
        state: FarmDataState,
        reportType: ReportType,
        format: ExportFormat,
        customerForLedger: CustomerEntity? = null,
    ): File {
        val sheet = buildReportSheet(state, reportType, customerForLedger)
        val fileBase = "${reportType.name.lowercase()}_${DateUtils.timestampForFile()}"
        val file = createExportFile(context, "$fileBase.${format.extension}")

        when (format) {
            ExportFormat.CSV -> writeCsv(sheet, file)
            ExportFormat.EXCEL -> FileOutputStream(file).use { out ->
                XlsxWriter.writeWorkbook(listOf(sheet), out)
            }
            ExportFormat.PDF -> writeTablePdf(
                title = reportType.title,
                subtitle = "${state.settings.farmName}  •  Generated ${DateUtils.formatDate(DateUtils.todayEpochDay())}",
                sheet = sheet,
                outputFile = file,
            )
        }
        shareFile(context, file, format.mimeType, reportType.title)
        return file
    }

    fun exportAndShareInvoicePdf(
        context: Context,
        state: FarmDataState,
        saleWithDetails: SaleWithDetails,
    ): File {
        val sale = saleWithDetails.sale
        val customer = saleWithDetails.customer
        val sym = state.settings.currencySymbol
        val file = createExportFile(context, "${sale.invoiceNumber}.pdf")

        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = pdf.startPage(pageInfo)
        val c = page.canvas

        val headerPaint = Paint().apply { color = Color.parseColor("#14452B") }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5EFE0")
            textSize = 10f
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E2421")
            textSize = 10.5f
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#101312")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C6862")
            textSize = 9.5f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#D0DAD4")
            strokeWidth = 1f
        }

        // Top banner
        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 96f, headerPaint)
        c.drawText(state.settings.farmName.ifBlank { "Elvora Oyster Mushroom Farm" }, MARGIN, 42f, titlePaint)
        val farmContact = listOf(state.settings.phone, state.settings.address, state.settings.gstNumber.takeIf { it.isNotBlank() }?.let { "GST: $it" })
            .filterNotNull().filter { it.isNotBlank() }.joinToString("  •  ")
        c.drawText(farmContact.ifBlank { "Fresh Oyster Mushroom Produce" }, MARGIN, 64f, subPaint)
        titlePaint.textSize = 15f
        c.drawText("INVOICE", PAGE_WIDTH - MARGIN - 75f, 42f, titlePaint)
        c.drawText(sale.invoiceNumber, PAGE_WIDTH - MARGIN - 105f, 64f, subPaint)

        var y = 128f
        c.drawText("BILL TO", MARGIN, y, mutedPaint); y += 15f
        c.drawText(customer.shopName.ifBlank { customer.name }, MARGIN, y, boldPaint); y += 14f
        c.drawText(customer.name, MARGIN, y, bodyPaint); y += 13f
        if (customer.phone.isNotBlank()) { c.drawText("Phone: ${customer.phone}", MARGIN, y, bodyPaint); y += 13f }
        if (customer.address.isNotBlank()) { c.drawText(customer.address.take(65), MARGIN, y, bodyPaint); y += 13f }

        var ry = 128f
        val rx = PAGE_WIDTH - MARGIN - 180f
        c.drawText("Invoice Date: ${DateUtils.formatDate(sale.saleDate)}", rx, ry, bodyPaint); ry += 14f
        c.drawText("Delivery Date: ${DateUtils.formatDate(sale.deliveryDate)}", rx, ry, bodyPaint); ry += 14f
        c.drawText("Method: ${PaymentMethod.fromName(sale.paymentMethod).label}", rx, ry, bodyPaint); ry += 14f
        c.drawText("Status: ${SaleStatus.fromName(sale.status).label}", rx, ry, boldPaint)

        y = maxOf(y, ry) + 26f
        // Table header
        c.drawRect(MARGIN, y - 14f, PAGE_WIDTH - MARGIN, y + 10f, Paint().apply { color = Color.parseColor("#E9F3EC") })
        c.drawText("Product", MARGIN + 6f, y + 2f, boldPaint)
        c.drawText("Qty", 275f, y + 2f, boldPaint)
        c.drawText("Weight", 345f, y + 2f, boldPaint)
        c.drawText("Rate", 420f, y + 2f, boldPaint)
        c.drawText("Total", 495f, y + 2f, boldPaint)
        y += 28f

        saleWithDetails.items.forEach { item ->
            c.drawText(item.productNameSnapshot.take(32), MARGIN + 6f, y, bodyPaint)
            c.drawText("${WeightUtils.formatRawNumber(item.quantity)} ${item.unit.lowercase()}", 275f, y, bodyPaint)
            c.drawText(WeightUtils.formatSmart(item.totalWeightGrams), 345f, y, bodyPaint)
            c.drawText(MoneyUtils.formatInr(item.unitPricePaiseSnapshot, sym), 420f, y, bodyPaint)
            c.drawText(MoneyUtils.formatInr(item.lineTotalPaise, sym), 495f, y, bodyPaint)
            y += 18f
            c.drawLine(MARGIN, y - 6f, PAGE_WIDTH - MARGIN, y - 6f, linePaint)
        }

        y += 18f
        val tx = 365f
        val vx = 485f
        c.drawText("Subtotal:", tx, y, bodyPaint)
        c.drawText(MoneyUtils.formatInr(sale.subtotalPaise, sym), vx, y, bodyPaint); y += 16f
        if (sale.discountPaise > 0L) {
            c.drawText("Discount:", tx, y, bodyPaint)
            c.drawText("-${MoneyUtils.formatInr(sale.discountPaise, sym)}", vx, y, bodyPaint); y += 16f
        }
        c.drawLine(tx, y - 4f, PAGE_WIDTH - MARGIN, y - 4f, linePaint); y += 10f
        boldPaint.textSize = 12f
        c.drawText("Total:", tx, y, boldPaint)
        c.drawText(MoneyUtils.formatInr(sale.totalPaise, sym), vx, y, boldPaint); y += 18f
        bodyPaint.color = Color.parseColor("#14452B")
        c.drawText("Paid Received:", tx, y, bodyPaint)
        c.drawText(MoneyUtils.formatInr(sale.paidPaise, sym), vx, y, bodyPaint); y += 16f
        bodyPaint.color = if (sale.outstandingPaise > 0) Color.parseColor("#B45309") else Color.parseColor("#14452B")
        c.drawText("Balance Due:", tx, y, bodyPaint)
        c.drawText(MoneyUtils.formatInr(sale.outstandingPaise, sym), vx, y, boldPaint)

        if (sale.notes.isNotBlank()) {
            y += 38f
            c.drawText("Notes: ${sale.notes.take(100)}", MARGIN, y, mutedPaint)
        }

        c.drawText("Thank you for supporting local fresh mushrooms — Elvora Farm Manager", MARGIN, PAGE_HEIGHT - 36f, mutedPaint)

        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()

        shareFile(context, file, "application/pdf", "Invoice ${sale.invoiceNumber}")
        return file
    }

    fun buildReportSheet(
        state: FarmDataState,
        reportType: ReportType,
        customerForLedger: CustomerEntity? = null,
    ): ExcelSheetData {
        return when (reportType) {
            ReportType.DAILY_PRODUCTION -> ExcelSheetData(
                name = "Daily Production",
                headers = listOf("Date", "Session", "Variety", "Flush", "Grade A (kg)", "Grade B (kg)", "Grade C (kg)", "Total (kg)", "Bags", "Yield/Bag (g)", "Contam (g)", "Spoiled (g)"),
                rows = state.harvests.map {
                    listOf(
                        DateUtils.formatIso(it.harvestDate),
                        it.session,
                        it.variety,
                        it.flushNumber,
                        WeightUtils.gramsToKgDouble(it.gradeAGrams),
                        WeightUtils.gramsToKgDouble(it.gradeBGrams),
                        WeightUtils.gramsToKgDouble(it.gradeCGrams),
                        WeightUtils.gramsToKgDouble(it.totalWeightGrams),
                        it.bagsHarvested,
                        WeightUtils.yieldPerBagGrams(it.totalWeightGrams, it.bagsHarvested),
                        it.contaminatedGrams,
                        it.spoiledGrams,
                    )
                },
            )

            ReportType.DAILY_SALES -> ExcelSheetData(
                name = "Daily Sales",
                headers = listOf("Date", "Invoice", "Customer", "Weight (kg)", "Subtotal (INR)", "Discount (INR)", "Total (INR)", "Paid (INR)", "Due (INR)", "Method", "Status"),
                rows = state.salesWithDetails.map { sw ->
                    listOf(
                        DateUtils.formatIso(sw.sale.saleDate),
                        sw.sale.invoiceNumber,
                        sw.customer.shopName.ifBlank { sw.customer.name },
                        WeightUtils.gramsToKgDouble(sw.items.sumOf { it.totalWeightGrams }),
                        MoneyUtils.paiseToRupeesDouble(sw.sale.subtotalPaise),
                        MoneyUtils.paiseToRupeesDouble(sw.sale.discountPaise),
                        MoneyUtils.paiseToRupeesDouble(sw.sale.totalPaise),
                        MoneyUtils.paiseToRupeesDouble(sw.sale.paidPaise),
                        MoneyUtils.paiseToRupeesDouble(sw.sale.outstandingPaise),
                        sw.sale.paymentMethod,
                        sw.sale.status,
                    )
                },
            )

            ReportType.MONTHLY_PL -> {
                val snap = state.financialSnapshotForRange(
                    DateUtils.startOfMonthEpochDay(),
                    DateUtils.endOfMonthEpochDay(),
                )
                val rows = mutableListOf<List<Any?>>(
                    listOf("Gross Sales Invoiced", MoneyUtils.paiseToRupeesDouble(snap.grossSalesPaise)),
                    listOf("Less: Customer Returns", -MoneyUtils.paiseToRupeesDouble(snap.customerReturnPaise)),
                    listOf("Net Revenue", MoneyUtils.paiseToRupeesDouble(snap.netRevenuePaise)),
                    listOf("Actual Cash Collected (Cash Flow)", MoneyUtils.paiseToRupeesDouble(snap.cashCollectedPaise)),
                    listOf("Outstanding Receivables (Credit)", MoneyUtils.paiseToRupeesDouble(snap.outstandingReceivablesPaise)),
                    listOf("Total Operating Expenses", MoneyUtils.paiseToRupeesDouble(snap.totalExpensesPaise)),
                    listOf("Net Operating Profit", MoneyUtils.paiseToRupeesDouble(snap.netOperatingProfitPaise)),
                    listOf("Gross Margin (%)", snap.grossMarginPercent),
                    listOf("Net Operating Margin (%)", snap.netOperatingMarginPercent),
                    listOf("Cost per kg (INR)", MoneyUtils.paiseToRupeesDouble(snap.costPerKgPaise)),
                    listOf("Profit per kg (INR)", MoneyUtils.paiseToRupeesDouble(snap.profitPerKgPaise)),
                    listOf("Break-Even Qty (kg)", snap.breakEvenKg),
                    listOf("— Expenses Breakdown —", ""),
                )
                snap.expensesByCategory.forEach { (cat, amt) ->
                    rows.add(listOf(cat.label, MoneyUtils.paiseToRupeesDouble(amt)))
                }
                ExcelSheetData("Monthly P&L", listOf("Metric", "Amount / Value"), rows)
            }

            ReportType.CUSTOMER_LEDGER -> {
                val rows = if (customerForLedger != null) {
                    val sales = state.sales.filter { it.customerId == customerForLedger.id && it.status != "CANCELLED" }
                    val pays = state.payments.filter { it.customerId == customerForLedger.id }
                    val entries = mutableListOf<Triple<Long, String, Pair<Double, Double>>>()
                    sales.forEach {
                        entries.add(Triple(it.saleDate, "Invoice ${it.invoiceNumber}", Pair(MoneyUtils.paiseToRupeesDouble(it.totalPaise), 0.0)))
                    }
                    pays.forEach {
                        entries.add(Triple(it.paymentDate, "Payment (${it.paymentMethod}) ${it.reference}", Pair(0.0, MoneyUtils.paiseToRupeesDouble(it.amountPaise))))
                    }
                    var running = 0.0
                    entries.sortedBy { it.first }.map { (d, desc, debitCredit) ->
                        running += debitCredit.first - debitCredit.second
                        listOf(DateUtils.formatIso(d), desc, debitCredit.first, debitCredit.second, String.format("%.2f", running))
                    }
                } else {
                    state.customerProfitabilities().map { cp ->
                        listOf(
                            cp.customer.shopName.ifBlank { cp.customer.name },
                            cp.customer.phone,
                            cp.invoiceCount,
                            MoneyUtils.paiseToRupeesDouble(cp.netRevenuePaise),
                            MoneyUtils.paiseToRupeesDouble(cp.totalPaidPaise),
                            MoneyUtils.paiseToRupeesDouble(cp.outstandingPaise),
                            "${cp.marginPercent}%",
                        )
                    }
                }
                val headers = if (customerForLedger != null) {
                    listOf("Date", "Particulars", "Debit / Sale (INR)", "Credit / Paid (INR)", "Balance (INR)")
                } else {
                    listOf("Customer", "Phone", "Invoices", "Net Purchases (INR)", "Total Paid (INR)", "Outstanding (INR)", "Margin")
                }
                ExcelSheetData("Customer Ledger", headers, rows)
            }

            ReportType.EXPENSE_REPORT -> ExcelSheetData(
                name = "Expenses",
                headers = listOf("Date", "Category", "Vendor", "Method", "Amount (INR)", "Notes"),
                rows = state.expenses.map {
                    listOf(
                        DateUtils.formatIso(it.expenseDate),
                        ExpenseCategory.fromName(it.category).label,
                        it.vendorName,
                        PaymentMethod.fromName(it.paymentMethod).label,
                        MoneyUtils.paiseToRupeesDouble(it.amountPaise),
                        it.notes,
                    )
                },
            )

            ReportType.BATCH_PERFORMANCE -> ExcelSheetData(
                name = "Batch Performance",
                headers = listOf("Batch Code", "Variety", "Status", "Total Bags", "Active", "Contam Bags", "Contam %", "Yield (kg)", "Yield/Bag (g)", "Cost (INR)", "Cost/kg (INR)"),
                rows = state.batchPerformances().map { bp ->
                    listOf(
                        bp.batch.batchCode,
                        bp.batch.variety,
                        bp.batch.status,
                        bp.batch.totalBags,
                        bp.batch.activeBags,
                        bp.batch.contaminatedBags,
                        bp.contaminationRatePercent,
                        WeightUtils.gramsToKgDouble(bp.totalHarvestGrams),
                        bp.yieldPerBagGrams,
                        MoneyUtils.paiseToRupeesDouble(bp.totalCostPaise),
                        MoneyUtils.paiseToRupeesDouble(bp.costPerKgPaise),
                    )
                },
            )

            ReportType.INVENTORY_REPORT -> ExcelSheetData(
                name = "Inventory",
                headers = listOf("SKU", "Item Name", "Category", "Current Qty", "Unit", "Threshold", "Unit Cost (INR)", "Updated"),
                rows = state.inventoryItems.map { item ->
                    val isMushroom = item.category == InventoryCategory.FINISHED_MUSHROOM.name
                    listOf(
                        item.sku,
                        item.name,
                        InventoryCategory.fromName(item.category).label,
                        if (isMushroom) WeightUtils.gramsToKgDouble(item.quantityScaled) else WeightUtils.scaledToDouble(item.quantityScaled),
                        if (isMushroom) "kg" else item.unit.lowercase(),
                        if (isMushroom) WeightUtils.gramsToKgDouble(item.lowStockThresholdScaled) else WeightUtils.scaledToDouble(item.lowStockThresholdScaled),
                        MoneyUtils.paiseToRupeesDouble(item.unitCostPaise),
                        DateUtils.formatIso(DateUtils.millisToDate(item.updatedAt)),
                    )
                },
            )
        }
    }

    private val dangerousCsvPrefixChars = setOf('=', '+', '-', '@', '\t', '\r')
    private val safeCsvNumberPattern = Regex("^-?\\d+(\\.\\d+)?$")

    private fun writeCsv(sheet: ExcelSheetData, file: File) {
        val sb = StringBuilder()
        sb.appendLine(sheet.headers.joinToString(",") { csvEscape(it, preserveNumeric = false) })
        sheet.rows.forEach { row ->
            sb.appendLine(
                row.joinToString(",") { cell ->
                    csvEscape(cell?.toString().orEmpty(), preserveNumeric = cell is Number)
                },
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
    }

    internal fun csvEscape(value: String, preserveNumeric: Boolean = false): String {
        val firstNonSpace = value.trimStart().firstOrNull()
        val startsDangerous = value.isNotEmpty() && (
            value[0] in dangerousCsvPrefixChars ||
                firstNonSpace in dangerousCsvPrefixChars
            )
        val neutralized = if (startsDangerous && !(preserveNumeric && safeCsvNumberPattern.matches(value))) {
            "'$value"
        } else {
            value
        }
        return if (
            neutralized.contains(',') ||
            neutralized.contains('"') ||
            neutralized.contains('\n') ||
            neutralized.contains('\r')
        ) {
            "\"${neutralized.replace("\"", "\"\"")}\""
        } else {
            neutralized
        }
    }

    private fun writeTablePdf(
        title: String,
        subtitle: String,
        sheet: ExcelSheetData,
        outputFile: File,
    ) {
        val pdf = PdfDocument()
        val cols = sheet.headers.size.coerceAtLeast(1)
        val usableWidth = PAGE_WIDTH - (MARGIN * 2)
        val colWidth = usableWidth / cols

        val headerBg = Paint().apply { color = Color.parseColor("#14452B") }
        val stripeBg = Paint().apply { color = Color.parseColor("#F3F7F4") }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5EFE0")
            textSize = 9.5f
        }
        val cellSize = when {
            cols >= 9 -> 6.5f
            cols >= 6 -> 7.5f
            else -> 9f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#14452B")
            textSize = cellSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C221F")
            textSize = cellSize
        }

        val rowsPerPage = 32
        val pages = if (sheet.rows.isEmpty()) listOf(emptyList()) else sheet.rows.chunked(rowsPerPage)

        pages.forEachIndexed { pageIndex, pageRows ->
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
            val page = pdf.startPage(pageInfo)
            val c: Canvas = page.canvas

            // Top banner
            c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 66f, headerBg)
            c.drawText(title, MARGIN, 30f, titlePaint)
            c.drawText("$subtitle   •   Page ${pageIndex + 1}/${pages.size}", MARGIN, 49f, subPaint)

            var y = 92f
            c.drawRect(MARGIN, y - 12f, PAGE_WIDTH - MARGIN, y + 8f, Paint().apply { color = Color.parseColor("#DCECE2") })
            sheet.headers.forEachIndexed { idx, h ->
                c.drawText(h.take(14), MARGIN + idx * colWidth + 2f, y + 1f, headerPaint)
            }
            y += 22f

            if (pageRows.isEmpty()) {
                c.drawText("No records found for this report.", MARGIN, y, bodyPaint)
            } else {
                pageRows.forEachIndexed { rIdx, row ->
                    if (rIdx % 2 == 1) {
                        c.drawRect(MARGIN, y - 11f, PAGE_WIDTH - MARGIN, y + 7f, stripeBg)
                    }
                    row.forEachIndexed { cIdx, v ->
                        c.drawText(v?.toString().orEmpty().take(16), MARGIN + cIdx * colWidth + 2f, y, bodyPaint)
                    }
                    y += 20f
                }
            }
            pdf.finishPage(page)
        }

        FileOutputStream(outputFile).use { pdf.writeTo(it) }
        pdf.close()
    }

    private fun createExportFile(context: Context, name: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(dir, name)
    }

    private fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title"))
    }
}
