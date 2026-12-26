# Elvora Farm Manager — Structured App Development Blueprint

A complete engineering, architecture, database, UI/UX, and roadmap overview for **Elvora Farm Manager** — an offline-first native Android Oyster Mushroom Farm ERP.

---

## 1. System Architecture (MVVM + Clean Layers)

```mermaid
flowchart TD
    subgraph UI["Presentation Layer (Jetpack Compose + Material 3)"]
        NAV["ElvoraApp (Adaptive NavBar / NavRail)"]
        DASH["DashboardScreen"]
        PROD["ProductionScreen + BatchDetailScreen"]
        SALE["SalesScreen + SaleDetail + CustomerDetail"]
        FIN["FinanceScreen + ExpenseFormSheet"]
        MORE["More Modules: Inventory, Returns, Reports, AI, Products, Settings"]
        CHARTS["Vico 3.4.0 Charts & Reusable M3 Components"]
    end

    subgraph VM["State & ViewModel Layer"]
        FVM["FarmViewModel (StateFlow + SharedFlow UiEvent)"]
        STATE["FarmDataState (Reactive Combined Snapshot)"]
    end

    subgraph DOMAIN["Domain Layer (Pure Kotlin Business Rules)"]
        ENUMS["Enums (Units, Statuses, Categories, Severity)"]
        CALC["FarmAnalyticsCalculator (P&L, Unit Econ, Break-Even, Reconciliation)"]
        UTIL["MoneyUtils (Paise) • WeightUtils (Grams) • DateUtils"]
    end

    subgraph DATA["Data & Platform Services Layer"]
        REPO["FarmRepository (Atomic Room Transactions)"]
        DB["ElvoraDatabase (Room SQLite, 13 Entities, v1)"]
        SEED["SampleDataSeeder (Optional Demo Data)"]
        EXP["ReportExporter + XlsxWriter (PDF / CSV / XLSX)"]
        BKP["BackupManager (JSON Export & Restore)"]
        AI["AiAdvisorEngine (Offline Rules + Optional Cloud API)"]
        QR["ZXing Core (Batch QR Generation & Share)"]
        WM["FarmReminderWorker (WorkManager Alerts)"]
    end

    NAV --> DASH & PROD & SALE & FIN & MORE
    DASH & PROD & SALE & FIN & MORE --> CHARTS
    NAV --> FVM
    FVM --> STATE
    FVM --> REPO
    STATE --> CALC
    REPO --> DB
    REPO --> SEED
    REPO --> UTIL
    CALC --> UTIL
    CALC --> ENUMS
    MORE --> EXP & BKP & AI
    PROD --> QR
    DB --> WM
```

---

## 2. Application Navigation & Screen Map

```mermaid
flowchart LR
    ROOT["MainActivity (enableEdgeToEdge)"] --> APP["ElvoraApp"]
    APP --> T1["1. Home (Dashboard)"]
    APP --> T2["2. Production"]
    APP --> T3["3. Sales"]
    APP --> T4["4. Finance"]
    APP --> T5["5. More"]

    T1 --> Q1["Sheet: Record Harvest"]
    T1 --> Q2["Sheet: New Sale"]
    T1 --> Q3["Sheet: Add Expense"]
    T1 --> Q4["Sheet: New Batch"]

    T2 --> P1["Tab: Daily Harvests"]
    T2 --> P2["Tab: Batches"]
    P2 --> BD["Batch Detail + Flushes + QR Label"]

    T3 --> S1["Tab: Invoices"]
    T3 --> S2["Tab: Customers"]
    S1 --> SD["Sale Detail + Payments + PDF Invoice"]
    S2 --> CD["Customer Detail + Ledger PDF"]

    T4 --> F1["Tab: Analytics & P&L"]
    T4 --> F2["Tab: Expenses"]

    T5 --> M1["Inventory Management"]
    T5 --> M2["Returns & Wastage + Reconciliation"]
    T5 --> M3["Reports & Exports (PDF / CSV / XLSX)"]
    T5 --> M4["AI Business Advisor"]
    T5 --> M5["Products & Pricing"]
    T5 --> M6["Settings, Reminders & JSON Backup"]
```

| Screen Width | Navigation Chrome | Layout Strategy |
| :--- | :--- | :--- |
| `< 600 dp` (Phones) | Bottom `NavigationBar` | Single-column scrollable cards, 2×2 KPI grid |
| `>= 600 dp` (Tablets / Foldables) | Side `NavigationRail` | Edge-to-edge full canvas preserving scroll & form state |

---

## 3. Room SQLite Database Schema (13 Entities)

```mermaid
erDiagram
    PRODUCTS ||--o{ PRODUCTION_BATCHES : "grown as"
    PRODUCTS ||--o{ HARVEST_RECORDS : "harvested as"
    PRODUCTS ||--o{ SALE_ITEMS : "sold as"
    PRODUCTS ||--o{ INVENTORY_ITEMS : "tracked stock"

    PRODUCTION_BATCHES ||--o{ BATCH_FLUSHES : "has flushes"
    PRODUCTION_BATCHES ||--o{ HARVEST_RECORDS : "produces"
    PRODUCTION_BATCHES ||--o{ EXPENSES : "incurs direct"
    PRODUCTION_BATCHES ||--o{ PRODUCT_RETURNS : "contamination loss"

    CUSTOMERS ||--o{ SALES : "places"
    CUSTOMERS ||--o{ PAYMENTS : "pays"
    CUSTOMERS ||--o{ PRODUCT_RETURNS : "returns"

    SALES ||--|{ SALE_ITEMS : "contains"
    SALES ||--o{ PAYMENTS : "settled by"
    SALES ||--o{ PRODUCT_RETURNS : "adjusted by"

    SALE_ITEMS ||--o{ PRODUCT_RETURNS : "item return"
    INVENTORY_ITEMS ||--o{ INVENTORY_TRANSACTIONS : "ledger"
    INVENTORY_ITEMS ||--o{ PRODUCT_RETURNS : "packaging loss"
```

| Table | Purpose | Key Integrity Rules |
| :--- | :--- | :--- |
| `settings` | Single-row farm config, INR defaults, alerts, optional AI key | PK `id = 1` |
| `products` | Multi-product catalog & pack weights (`100g` default) | Unique index on `name` |
| `customers` | Shops, restaurants, wholesalers, direct buyers | Indexed on `name`, `shopName`, `phone` |
| `production_batches` | Batch lifecycle, bag counts, costs, QR payload | Unique `batchCode`, FK `productId` |
| `batch_flushes` | Flush-wise yield & bag counts per batch | Unique `(batchId, flushNumber)`, CASCADE |
| `harvest_records` | Morning/evening picks, Grade A/B/C, losses | FK `batchId` (`SET_NULL`), `productId` |
| `sales` | Invoices, totals, paid, due, status | Unique `invoiceNumber`, FK `customerId` |
| `sale_items` | Line items with **historical price/pack snapshots** | FK `saleId` (CASCADE), `productId` |
| `payments` | **Actual cash received** (strict cash-flow ledger) | FK `saleId` (`SET_NULL`), `customerId` |
| `expenses` | 10 categorized operating costs, optional batch link | Indexed on `expenseDate`, `category` |
| `inventory_items` | Spawn, substrate, packaging, empty bags, finished stock | Unique `sku`, FK `productId` |
| `inventory_transactions` | Signed stock movement audit ledger | FK `itemId` (CASCADE) |
| `product_returns` | Returns, unsold, spoiled, damaged packaging, contamination | Linked to sale/item/customer/batch/inventory |

---

## 4. Critical Transaction Flows

```mermaid
sequenceDiagram
    actor Farmer
    participant UI as Compose Sheet
    participant Repo as FarmRepository (DB Tx)
    participant DB as Room SQLite

    Farmer->>UI: Record Harvest (Grade A/B/C, Bags, Batch)
    UI->>Repo: recordHarvest(...)
    Repo->>DB: INSERT harvest_records
    Repo->>DB: UPSERT batch_flushes & INCUBATING → FRUITING
    Repo->>DB: UPDATE inventory_items (+salable grams)
    Repo->>DB: INSERT inventory_transactions (HARVEST_IN)
    DB-->>UI: Reactive Flow updates Dashboard & Production

    Farmer->>UI: Create Sale (kg/g/pack, Discount, Paid/Credit)
    UI->>Repo: createSale(...)
    Repo->>DB: Check stock (throw if negative disallowed)
    Repo->>DB: INSERT sales + sale_items (price snapshot)
    Repo->>DB: UPDATE inventory_items (-sold grams)
    Repo->>DB: INSERT inventory_transactions (SALE_OUT)
    alt Paid > 0 (Never for pure CREDIT)
        Repo->>DB: INSERT payments (actual cash received)
    end
    DB-->>UI: Reactive Flow updates Cash, Revenue & Receivables
```

---

## 5. Financial & Data Integrity Rules

| Rule | Implementation |
| :--- | :--- |
| **No floating-point money drift** | All currency stored as `Long` **paise** (`₹1.00 = 100L`), `BigDecimal` `HALF_UP` multiplication |
| **Exact weight & stock math** | Mushrooms stored as `Long` **grams** (`1 kg = 1000L`); raw materials scaled `×1000` |
| **Strict cash-flow separation** | `cashCollectedPaise` sums **only `payments`** — credit invoices stay in Receivables |
| **Immutable invoice history** | `sale_items` snapshots `productNameSnapshot`, `unitPricePaiseSnapshot`, `packWeightGramsSnapshot` |
| **Negative inventory guard** | Blocks sales/consumption below zero unless explicitly enabled in Settings |
| **Return & wastage reconciliation** | `Expected = Harvested - GrossSold + RestockedReturns - Wastage - Unsold` |
| **No fabricated data** | Fresh installs seed only catalog/settings/0-qty inventory slots; sample data is opt-in |
| **Offline-first AI** | `AiAdvisorEngine` analyzes real Room records locally; external API key is 100% optional |

---

## 6. UI/UX Design System

| Token | Hex | Usage |
| :--- | :--- | :--- |
| `CharcoalBg` | `#101312` | App canvas background |
| `SurfaceCard` | `#181D1B` | Primary cards, bottom nav bar |
| `SurfaceElevated` | `#202623` | Inputs, secondary cards |
| `BorderSubtle` | `#2B3430` | Hairline 1dp card outlines |
| `ForestPrimary` | `#1F6E43` | Primary buttons, active tab pill |
| `ForestBright` | `#35B870` | Positive KPIs, paid badges, chart bars |
| `ForestGlow` | `#9EE8BF` | Active icons, highlights, profit accents |
| `AmberWarning` | `#E3A63B` | Partial payments, low stock, credit alerts |
| `RedAlert` | `#E05D5A` | Expenses, contamination, wastage, overdue |
| `BlueInfo` | `#59A8EB` | Cash collected, UPI/bank flow, tips |

Typography uses tabular numerals (`fontFeatureSettings = "tnum"`) across KPI displays, ledgers, and invoices so columns align cleanly.

---

## 7. Project Folder Structure

```text
ElvoraFarmManager/
├── app/
│   ├── schemas/.../ElvoraDatabase/1.json   # Exported Room schema
│   ├── src/main/java/com/elvora/farmmanager/
│   │   ├── core/util/                      # MoneyUtils, WeightUtils, DateUtils
│   │   ├── data/
│   │   │   ├── ai/                         # AiAdvisorEngine
│   │   │   ├── backup/                     # BackupManager (JSON)
│   │   │   ├── export/                     # ReportExporter, XlsxWriter
│   │   │   ├── local/                      # ElvoraDatabase, Daos, Entities, Relations
│   │   │   └── repository/                 # FarmRepository, SampleDataSeeder
│   │   ├── domain/
│   │   │   ├── model/                      # Domain enums
│   │   │   └── usecase/                    # FarmAnalyticsCalculator
│   │   ├── ui/
│   │   │   ├── components/                 # CommonComponents, ElvoraCharts
│   │   │   ├── navigation/                 # ElvoraApp (NavBar/NavRail + Routes)
│   │   │   ├── screens/                    # dashboard, production, sales, finance, more
│   │   │   ├── theme/                      # Theme.kt
│   │   │   └── viewmodel/                  # FarmViewModel
│   │   ├── worker/                         # FarmReminderWorker (WorkManager)
│   │   ├── ElvoraApplication.kt
│   │   └── MainActivity.kt
│   └── src/test/java/com/elvora/farmmanager/
│       ├── FarmBusinessLogicTest.kt        # 5 pure domain/math tests
│       └── DatabaseAndExportTest.kt        # 3 Robolectric DB + XLSX + AI tests
├── docs/DEVELOPMENT_BLUEPRINT.md
├── gradle/libs.versions.toml
└── README.md
```

---

## 8. Development Phases & Roadmap

| Phase | Scope | Status |
| :--- | :--- | :--- |
| **Phase 1** | Gradle Kotlin DSL setup, theme, Room DB (13 entities), MVVM repository, adaptive 5-tab navigation | Completed |
| **Phase 2** | Dashboard, 1-tap quick entry, Daily Yield, Sales invoicing, Customers & Expenses | Completed |
| **Phase 3** | Production Batches, flush tracking, ZXing QR labels, Inventory & Returns reconciliation | Completed |
| **Phase 4** | Financial Analytics, strict cash vs accrual P&L, unit economics, break-even & Vico 3.4.0 charts | Completed |
| **Phase 5** | PDF/CSV/Excel (`.xlsx`) reports, Invoice & Ledger PDFs, JSON Backup/Restore, WorkManager & AI Advisor | Completed |
| **Release v1.0.0** | Automated tests (8/8 passed), verified APK (`21 MB`), public GitHub repo & release backup | Completed |
| **v1.1.0 (Cloud)** | Google Account Sign-In (`Credential Manager`), private Google Drive `appDataFolder` backup/restore & daily `WorkManager` auto-backup (`10/10` tests passed, `23 MB` APK) | Completed |

### Recommended Next Iterations (v1.1+)
- **Camera QR Scanner** (CameraX + ML Kit / ZXing) to scan batch labels directly inside the grow room
- **Signed Release Build & Play Store Bundle (`.aab`)** with R8/ProGuard verification
- **Multi-user / Cloud Sync** (optional Supabase or Firebase backup sync behind repository interface)
- **Print Thermal Receipt Support** (58mm/80mm Bluetooth ESC/POS for wholesale market deliveries)
- **Environmental Sensor Logs** (temperature, humidity, CO₂ per fruiting room tied to flush yield)
- **Compose UI & Screenshot Tests** across phone, foldable, and tablet form factors
- **Migrate Vico deprecated DSL** (`columnSeries`/`lineSeries` → `columnModel`/`lineModel`)
