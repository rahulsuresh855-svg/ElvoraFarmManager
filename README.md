# Elvora Farm Manager

A production-ready, offline-first native Android ERP application built for specialized **Oyster Mushroom Farm** operations. Designed around fast daily data entry, exact decimal-safe accounting (INR `₹`), batch traceability with QR labels, automated inventory reconciliation, multi-format report exports, and an optional AI business advisor.

## Tech Stack

- **Language & UI**: Kotlin, Jetpack Compose, Material Design 3
- **Visual Theme**: Dark charcoal canvas (`#101312`), deep forest green accents (`#1F6E43` / `#35B870`), tabular numerals (`tnum`), subtle state transitions
- **Architecture**: MVVM + Clean Repository & Domain Calculators (`StateFlow` / Kotlin Coroutines)
- **Database**: Room SQLite (`exportSchema = true`) with 13 normalized entities, foreign keys, unique indices & atomic transactions
- **Charts**: Vico 3.4.0 Compose Material 3 (`CartesianChartHost`)
- **QR Codes**: ZXing Core (`BarcodeFormat.QR_CODE`) with PNG export & sharing via `FileProvider`
- **Background Jobs**: AndroidX WorkManager (periodic low-stock & daily harvest reminders)
- **Exports & Backup**:
  - Genuine **PDF** invoices, customer ledgers & paginated table reports (`PdfDocument`)
  - Genuine **Excel (`.xlsx`)** OpenXML workbooks (pure Kotlin OOXML `ZipOutputStream` writer — zero Apache POI bloat)
  - **CSV** exports with RFC-4180 escaping
  - Full-database **JSON Backup & Restore** across all 13 tables
- **Responsive & Edge-to-Edge**: `enableEdgeToEdge()`, `adjustResize`, `WindowInsets.safeDrawing`, adaptive `NavigationBar` (`< 600dp`) / `NavigationRail` (`>= 600dp`)

## Core Modules

1. **Home (Dashboard)**
   - Net Operating Profit hero card (today + monthly margin + cash collected + credit pending)
   - KPI cards for Today's Sales, Today's Harvest, Today's Expenses & Available Mushroom Stock
   - 1-tap quick entry sheets: **Harvest**, **New Sale**, **Expense**, **New Batch**
   - Weekly & Monthly Vico revenue column chart and yield trend line chart
   - Low-stock warning banner, AI Advisor shortcut & recent invoices
   - Clean honest empty state on fresh install (zero fabricated financial data) with an optional 1-tap **Load Sample Data** action

2. **Production**
   - **Daily Yield Management**: Morning/evening harvest logging, Grade A/B/C weights, bags harvested, flush number, contamination/spoilage weights, automatic yield-per-bag (`g/bag`) & automatic inventory stock credit
   - **Production Batch Management**: Unique batch codes (`ELV-YYYY-NNN`), spawn source, substrate type, direct costs, inoculation & expected harvest dates, flush-wise totals, contamination & bag disposal tracking, status transitions (`INCUBATING` → `FRUITING` → `COMPLETED` / `DISPOSED`)
   - **QR Tracking**: Auto-generated QR code labels per batch with PNG sharing

3. **Sales & Customers**
   - Multi-item invoices supporting **kg**, **gram**, and configurable **pack** (default `100g` pack)
   - Historical price & pack-weight snapshotting inside `sale_items` (editing current pricing never alters past invoices)
   - Cash, UPI, Bank Transfer & Credit methods, discounts, partial payments & negative-inventory guard
   - Invoice PDF export & share
   - **Customer Management**: Profiles, shop details, transaction history, total purchases, total payments, outstanding balances, customer-wise profitability & Customer Ledger PDF export

4. **Finance & P&L**
   - Strict accounting separation between **Net Revenue**, **Actual Cash Collected**, **Operating Expenses**, **Outstanding Receivables**, and **Net Operating Profit** (credit invoices are **never** counted as cash received)
   - Unit economics: Avg Selling Price/kg, Cost/kg, Profit/kg, Gross Margin %, Net Operating Margin %, Break-Even Sales Qty (kg)
   - Expense breakdown chart, batch cost/yield comparison, customer profitability ranking
   - Categorized Expense CRUD (`Electricity`, `Spawn`, `Substrate`, `Packaging`, `Labour`, `Transportation`, `Maintenance`, `Rent`, `Equipment`, `Other`)

5. **More**
   - **Inventory Management**: Spawn, substrate, packaging, empty bags & finished mushroom stock, low-stock alerts, purchase/consume/wastage/adjustment history ledger
   - **Returns & Wastage**: Customer returns, unsold mushroom, spoiled products, damaged packaging & contaminated production with automatic stock reconciliation summary
   - **Reports & Exports**: PDF, CSV & Excel (`.xlsx`) for Daily Production, Daily Sales, Monthly P&L, Customer Ledger, Expense Report, Batch Performance & Inventory Report
   - **AI Business Advisor**: 100% offline deterministic analysis detecting declining production, electricity cost spikes, high contamination rates, low-profit customers, overdue credit, unsold stock, abnormal wastage & cash collection health. Optional OpenAI-compatible API commentary when user configures a key in Settings.
   - **Products & Pricing**: Multiple mushroom products & customizable pack weights/prices
   - **Google Drive Backup**: No app login or registration required. Tap **Connect Google Drive** under More → Google Account & Backup to launch Android's native Google account picker and `AuthorizationClient` consent flow with least-privilege `drive.appdata` scope only (no Web Client ID required in-app). Includes **Backup Now**, **Restore Backup**, snapshot management, last backup timestamp, **Switch Account**, **Disconnect Google Drive**, expired-token reauthorization, and optional daily `WorkManager` auto-backup. Works 100% offline without Google Drive connected.
   - **Settings & Backup**: Farm profile, INR defaults, negative inventory override, WorkManager reminder toggles, local JSON backup export/restore, Load Sample Data & Clear All Data

## Database Design (13 Room Entities)

All monetary amounts are stored as exact integer **paise** (`Long`, `₹1.00 = 100L`). Mushroom weights are stored as exact integer **grams** (`Long`, `1 kg = 1000L g`), and non-mushroom inventory quantities are scaled integers (`1.000 = 1000L`) — eliminating floating-point rounding drift.

Tables: `settings`, `products`, `customers`, `production_batches`, `batch_flushes`, `harvest_records`, `sales`, `sale_items`, `payments`, `expenses`, `inventory_items`, `inventory_transactions`, `product_returns`.

## Project Structure

```text
app/src/main/java/com/elvora/farmmanager/
├── core/util/               # MoneyUtils, WeightUtils, DateUtils
├── data/
│   ├── ai/                  # AiAdvisorEngine (offline + optional cloud API)
│   ├── backup/              # BackupManager (full JSON export/restore)
│   ├── export/              # XlsxWriter (OOXML), ReportExporter (PDF/CSV/XLSX)
│   ├── local/
│   │   ├── dao/             # Room DAOs
│   │   ├── entity/          # 13 Entities + Relation POJOs
│   │   └── ElvoraDatabase.kt
│   └── repository/          # FarmRepository, SampleDataSeeder
├── domain/
│   ├── model/               # Strongly typed domain enums
│   └── usecase/             # FarmAnalyticsCalculator (P&L, unit econ, reconciliation)
├── ui/
│   ├── components/          # Reusable M3 cards, inputs, charts, dialogs
│   ├── navigation/          # ElvoraApp (5-tab adaptive NavBar / NavRail + routes)
│   ├── screens/             # dashboard, production, sales, finance, more
│   ├── theme/               # Dark charcoal + deep forest green theme
│   └── viewmodel/           # FarmViewModel
├── worker/                  # FarmReminderWorker (WorkManager)
├── ElvoraApplication.kt
└── MainActivity.kt
```

## Documentation

- [Structured App Development Blueprint](docs/DEVELOPMENT_BLUEPRINT.md) — Architecture, navigation map, Room ER diagram, transaction sequence flows, design tokens, and v1.1+ roadmap.

## Build & Run Tests

Requirements:
- JDK 17+
- Android SDK (compileSdk 37, build-tools 36.0.0, targetSdk 36, minSdk 26)
- Gradle 9.3.1 (via included `./gradlew`)

```bash
# Run unit, Room DB (Robolectric), XLSX & AI advisor tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`

## Completed Phases

- **Phase 1**: Project setup, Gradle Kotlin DSL, Room database (13 entities, foreign keys, indices), MVVM repository & adaptive 5-tab navigation shell
- **Phase 2**: Dashboard with quick actions, Daily Yield entry, Sales invoicing with partial/credit payments, Expenses & Customer profiles
- **Phase 3**: Production Batches with flush tracking & QR labels, Inventory Management & Returns/Wastage with automatic stock reconciliation
- **Phase 4**: Strict Financial Analytics, unit economics, break-even calculations & Vico Compose M3 charts
- **Phase 5**: PDF/CSV/Excel (`.xlsx`) reports, Invoice & Ledger PDFs, JSON Backup/Restore, WorkManager reminders & offline-first AI Business Advisor
