package com.elvora.farmmanager.domain.model

enum class SaleUnit(val label: String, val shortLabel: String) {
    KG("Kilogram (kg)", "kg"),
    GRAM("Gram (g)", "g"),
    PACK("Pack", "pack");

    companion object {
        fun fromName(value: String): SaleUnit = entries.firstOrNull { it.name == value } ?: PACK
    }
}

enum class HarvestSession(val label: String) {
    MORNING("Morning"),
    EVENING("Evening");

    companion object {
        fun fromName(value: String): HarvestSession = entries.firstOrNull { it.name == value } ?: MORNING
    }
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    BANK_TRANSFER("Bank Transfer"),
    CREDIT("Credit");

    companion object {
        fun fromName(value: String): PaymentMethod = entries.firstOrNull { it.name == value } ?: CASH
    }
}

enum class SaleStatus(val label: String) {
    PAID("Paid"),
    PARTIAL("Partial"),
    CREDIT("Credit"),
    CANCELLED("Cancelled");

    companion object {
        fun fromName(value: String): SaleStatus = entries.firstOrNull { it.name == value } ?: CREDIT
    }
}

enum class CustomerType(val label: String) {
    RETAIL("Retail Shop"),
    WHOLESALE("Wholesale"),
    RESTAURANT("Restaurant / Hotel"),
    DIRECT("Direct Consumer");

    companion object {
        fun fromName(value: String): CustomerType = entries.firstOrNull { it.name == value } ?: RETAIL
    }
}

enum class ExpenseCategory(val label: String) {
    ELECTRICITY("Electricity"),
    SPAWN("Spawn"),
    SUBSTRATE("Substrate"),
    PACKAGING("Packaging"),
    LABOUR("Labour"),
    TRANSPORTATION("Transportation"),
    MAINTENANCE("Maintenance"),
    RENT("Rent"),
    EQUIPMENT("Equipment"),
    OTHER("Other");

    companion object {
        fun fromName(value: String): ExpenseCategory = entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class BatchStatus(val label: String) {
    INCUBATING("Incubating"),
    FRUITING("Fruiting"),
    COMPLETED("Completed"),
    DISPOSED("Disposed");

    companion object {
        fun fromName(value: String): BatchStatus = entries.firstOrNull { it.name == value } ?: INCUBATING
    }
}

enum class InventoryCategory(val label: String) {
    FINISHED_MUSHROOM("Mushroom Stock"),
    SPAWN("Spawn"),
    SUBSTRATE("Substrate"),
    PACKAGING("Packaging"),
    EMPTY_BAGS("Empty Bags"),
    OTHER("Other");

    companion object {
        fun fromName(value: String): InventoryCategory = entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class InventoryUnit(val label: String) {
    GRAM("g"),
    KG("kg"),
    PACK("pack"),
    BAG("bag"),
    PIECE("pcs");

    companion object {
        fun fromName(value: String): InventoryUnit = entries.firstOrNull { it.name == value } ?: KG
    }
}

enum class InventoryTxType(val label: String, val isAddition: Boolean) {
    PURCHASE_IN("Purchase In", true),
    HARVEST_IN("Harvest In", true),
    RETURN_RESTOCK("Return Restock", true),
    SALE_OUT("Sale Out", false),
    CONSUMPTION_OUT("Used in Production", false),
    WASTAGE_OUT("Wastage", false),
    SPOILAGE_OUT("Spoilage", false),
    CONTAMINATION_OUT("Contamination", false),
    ADJUSTMENT("Adjustment", true);

    companion object {
        fun fromName(value: String): InventoryTxType = entries.firstOrNull { it.name == value } ?: ADJUSTMENT
    }
}

enum class ReturnType(val label: String, val reducesSales: Boolean) {
    CUSTOMER_RETURN("Customer Return", true),
    UNSOLD_MUSHROOM("Unsold Mushroom", false),
    SPOILED("Spoiled Product", false),
    DAMAGED_PACKAGING("Damaged Packaging", false),
    CONTAMINATED_PRODUCTION("Contaminated Production", false);

    companion object {
        fun fromName(value: String): ReturnType = entries.firstOrNull { it.name == value } ?: CUSTOMER_RETURN
    }
}

enum class InsightSeverity(val label: String) {
    CRITICAL("Action Needed"),
    WARNING("Watch"),
    POSITIVE("Strong"),
    INFO("Tip")
}

enum class InsightCategory(val label: String) {
    PRODUCTION("Production"),
    EXPENSES("Expenses"),
    CONTAMINATION("Contamination"),
    CUSTOMERS("Customers"),
    INVENTORY("Inventory"),
    WASTAGE("Wastage"),
    SALES("Sales")
}

enum class ReportType(val title: String, val description: String) {
    DAILY_PRODUCTION("Daily Production Report", "Harvest weights, grades A/B/C, yield per bag, contamination & spoilage."),
    DAILY_SALES("Daily Sales Report", "Invoices, units sold, discounts, cash collected & credit dues."),
    MONTHLY_PL("Monthly Profit & Loss", "Revenue, operating expenses by category, net operating profit & cash flow."),
    CUSTOMER_LEDGER("Customer Ledger", "Complete invoice & payment statement with running balances."),
    EXPENSE_REPORT("Expense Report", "Categorized operating expenditures with payment method & notes."),
    BATCH_PERFORMANCE("Batch Performance Report", "Bag counts, flush yields, contamination rate, cost & revenue per batch."),
    INVENTORY_REPORT("Inventory Report", "Current stock levels, thresholds, valuation & recent stock movements.")
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF", "pdf", "application/pdf"),
    CSV("CSV", "csv", "text/csv"),
    EXCEL("Excel (.xlsx)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
}
