package com.elvora.farmmanager.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.elvora.farmmanager.ElvoraApplication
import com.elvora.farmmanager.data.export.ReportExporter
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.domain.model.ExportFormat
import com.elvora.farmmanager.domain.model.ReportType
import com.elvora.farmmanager.ui.screens.dashboard.DashboardScreen
import com.elvora.farmmanager.ui.screens.finance.ExpenseFormSheet
import com.elvora.farmmanager.ui.screens.finance.FinanceScreen
import com.elvora.farmmanager.ui.screens.more.AiAdvisorScreen
import com.elvora.farmmanager.ui.screens.more.CloudBackupScreen
import com.elvora.farmmanager.ui.screens.more.InventoryScreen
import com.elvora.farmmanager.ui.screens.more.MoreScreen
import com.elvora.farmmanager.ui.screens.more.ProductsScreen
import com.elvora.farmmanager.ui.screens.more.ReportsScreen
import com.elvora.farmmanager.ui.screens.more.ReturnsScreen
import com.elvora.farmmanager.ui.screens.more.SettingsScreen
import com.elvora.farmmanager.ui.screens.production.BatchDetailScreen
import com.elvora.farmmanager.ui.screens.production.CreateBatchSheet
import com.elvora.farmmanager.ui.screens.production.ProductionScreen
import com.elvora.farmmanager.ui.screens.production.RecordHarvestSheet
import com.elvora.farmmanager.ui.screens.sales.CreateSaleSheet
import com.elvora.farmmanager.ui.screens.sales.CustomerDetailScreen
import com.elvora.farmmanager.ui.screens.sales.SaleDetailScreen
import com.elvora.farmmanager.ui.screens.sales.SalesScreen
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.viewmodel.FarmViewModel
import com.elvora.farmmanager.ui.viewmodel.UiEvent

enum class TopTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("home", "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    PRODUCTION("production", "Production", Icons.Filled.Spa, Icons.Outlined.Spa),
    SALES("sales", "Sales", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    FINANCE("finance", "Finance", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    MORE("more", "More", Icons.Filled.GridView, Icons.Outlined.GridView),
}

object Routes {
    const val INVENTORY = "inventory"
    const val RETURNS = "returns"
    const val REPORTS = "reports"
    const val AI_ADVISOR = "ai_advisor"
    const val PRODUCTS = "products"
    const val CLOUD_BACKUP = "cloud_backup"
    const val SETTINGS = "settings"
    const val BATCH_DETAIL = "batch_detail/{batchId}"
    const val CUSTOMER_DETAIL = "customer_detail/{customerId}"
    const val SALE_DETAIL = "sale_detail/{saleId}"

    fun batchDetail(id: Long) = "batch_detail/$id"
    fun customerDetail(id: Long) = "customer_detail/$id"
    fun saleDetail(id: Long) = "sale_detail/$id"
}

@Composable
fun ElvoraApp(viewModel: FarmViewModel) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val cloudPrefs = remember(context) { (context.applicationContext as ElvoraApplication).cloudBackupPreferences }
    val cloudState by cloudPrefs.state.collectAsState()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Global 1-tap quick-entry modal sheets accessible from anywhere
    var showHarvestSheet by remember { mutableStateOf(false) }
    var showSaleSheet by remember { mutableStateOf(false) }
    var showBatchSheet by remember { mutableStateOf(false) }
    var expenseSheetTarget by remember { mutableStateOf<Pair<Boolean, ExpenseEntity?>>(false to null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Message -> snackbarHostState.showSnackbar(
                    message = event.text,
                    duration = if (event.isError) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isTopLevel = TopTab.entries.any { it.route == currentRoute }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ElvoraColors.CharcoalBg),
    ) {
        val useRail = maxWidth >= 600.dp

        val navigateTop: (TopTab) -> Unit = { tab ->
            navController.navigate(tab.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        Scaffold(
            containerColor = ElvoraColors.CharcoalBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && isTopLevel) {
                    NavigationBar(
                        containerColor = ElvoraColors.SurfaceCard,
                        tonalElevation = 0.dp,
                    ) {
                        TopTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTop(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElvoraColors.ForestGlow,
                                    selectedTextColor = ElvoraColors.ForestGlow,
                                    indicatorColor = ElvoraColors.ForestSoft,
                                    unselectedIconColor = ElvoraColors.TextSecondary,
                                    unselectedTextColor = ElvoraColors.TextSecondary,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                if (useRail && isTopLevel) {
                    NavigationRail(
                        containerColor = ElvoraColors.SurfaceCard,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        TopTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElvoraColors.ForestGlow,
                                    selectedTextColor = ElvoraColors.ForestGlow,
                                    indicatorColor = ElvoraColors.ForestSoft,
                                    unselectedIconColor = ElvoraColors.TextSecondary,
                                    unselectedTextColor = ElvoraColors.TextSecondary,
                                ),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = TopTab.HOME.route,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(TopTab.HOME.route) {
                        DashboardScreen(
                            state = state,
                            onQuickHarvest = { showHarvestSheet = true },
                            onQuickSale = { showSaleSheet = true },
                            onQuickExpense = { expenseSheetTarget = true to null },
                            onQuickBatch = { showBatchSheet = true },
                            onOpenInventory = { navController.navigate(Routes.INVENTORY) },
                            onOpenFinance = { navigateTop(TopTab.FINANCE) },
                            onOpenAiAdvisor = { navController.navigate(Routes.AI_ADVISOR) },
                            onOpenSaleDetail = { navController.navigate(Routes.saleDetail(it)) },
                            onLoadSampleData = { viewModel.loadSampleData() },
                        )
                    }

                    composable(TopTab.PRODUCTION.route) {
                        ProductionScreen(
                            state = state,
                            onRecordHarvest = { showHarvestSheet = true },
                            onCreateBatch = { showBatchSheet = true },
                            onDeleteHarvest = { viewModel.deleteHarvest(it) },
                            onOpenBatchDetail = { navController.navigate(Routes.batchDetail(it)) },
                        )
                    }

                    composable(TopTab.SALES.route) {
                        SalesScreen(
                            state = state,
                            onCreateSale = { showSaleSheet = true },
                            onSaveCustomer = { viewModel.saveCustomer(it) },
                            onOpenSaleDetail = { navController.navigate(Routes.saleDetail(it)) },
                            onOpenCustomerDetail = { navController.navigate(Routes.customerDetail(it)) },
                        )
                    }

                    composable(TopTab.FINANCE.route) {
                        FinanceScreen(
                            state = state,
                            onAddExpense = { expenseSheetTarget = true to null },
                            onEditExpense = { expenseSheetTarget = true to it },
                            onDeleteExpense = { viewModel.deleteExpense(it) },
                        )
                    }

                    composable(TopTab.MORE.route) {
                        MoreScreen(
                            state = state,
                            signedInEmail = cloudState.signedInEmail,
                            onOpenInventory = { navController.navigate(Routes.INVENTORY) },
                            onOpenReturns = { navController.navigate(Routes.RETURNS) },
                            onOpenReports = { navController.navigate(Routes.REPORTS) },
                            onOpenAiAdvisor = { navController.navigate(Routes.AI_ADVISOR) },
                            onOpenProducts = { navController.navigate(Routes.PRODUCTS) },
                            onOpenCloudBackup = { navController.navigate(Routes.CLOUD_BACKUP) },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        )
                    }

                    composable(Routes.INVENTORY) {
                        InventoryScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onSaveItem = { viewModel.saveInventoryItem(it) },
                            onAdjustStock = { id, type, delta, dt, cost, notes ->
                                viewModel.adjustInventory(id, type, delta, dt, cost, notes)
                            },
                        )
                    }

                    composable(Routes.RETURNS) {
                        ReturnsScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onRecordReturn = { d, t, sId, siId, cId, bId, invId, wG, uS, ref, restock, reason, notes ->
                                viewModel.recordReturn(d, t, sId, siId, cId, bId, invId, wG, uS, ref, restock, reason, notes)
                            },
                        )
                    }

                    composable(Routes.REPORTS) {
                        ReportsScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onMessage = { msg, err -> viewModel.emitMessage(msg, err) },
                        )
                    }

                    composable(Routes.AI_ADVISOR) {
                        AiAdvisorScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        )
                    }

                    composable(Routes.PRODUCTS) {
                        ProductsScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onSaveProduct = { viewModel.saveProduct(it) },
                        )
                    }

                    composable(Routes.CLOUD_BACKUP) {
                        CloudBackupScreen(
                            database = viewModel.repository.db,
                            cloudPrefs = cloudPrefs,
                            onBack = { navController.popBackStack() },
                            onMessage = { msg, err -> viewModel.emitMessage(msg, err) },
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            state = state,
                            database = viewModel.repository.db,
                            onBack = { navController.popBackStack() },
                            onSaveSettings = { viewModel.saveSettings(it) },
                            onLoadSampleData = { viewModel.loadSampleData() },
                            onClearAllData = { viewModel.clearAllData() },
                            onMessage = { msg, err -> viewModel.emitMessage(msg, err) },
                        )
                    }

                    composable(
                        route = Routes.BATCH_DETAIL,
                        arguments = listOf(navArgument("batchId") { type = NavType.LongType }),
                    ) { backStack ->
                        val batchId = backStack.arguments?.getLong("batchId") ?: return@composable
                        val bwf = state.batchesWithFlushes.firstOrNull { it.batch.id == batchId }
                        BatchDetailScreen(
                            batchWithFlushes = bwf,
                            currencySymbol = state.settings.currencySymbol,
                            defaultPricePerKgPaise = state.settings.defaultPricePerKgPaise,
                            onBack = { navController.popBackStack() },
                            onUpdateStatus = { id, status -> viewModel.updateBatchStatus(id, status) },
                            onRecordBagLoss = { id, contam, disp, notes -> viewModel.recordBagLoss(id, contam, disp, notes) },
                        )
                    }

                    composable(
                        route = Routes.SALE_DETAIL,
                        arguments = listOf(navArgument("saleId") { type = NavType.LongType }),
                    ) { backStack ->
                        val saleId = backStack.arguments?.getLong("saleId") ?: return@composable
                        val swd = state.salesWithDetails.firstOrNull { it.sale.id == saleId }
                        SaleDetailScreen(
                            saleWithDetails = swd,
                            currencySymbol = state.settings.currencySymbol,
                            onBack = { navController.popBackStack() },
                            onRecordPayment = { id, amt, dt, meth, ref, notes ->
                                viewModel.recordPayment(id, amt, dt, meth, ref, notes)
                            },
                            onCancelSale = { viewModel.cancelSale(it) },
                            onExportInvoicePdf = {
                                try {
                                    ReportExporter.exportAndShareInvoicePdf(context, state, it)
                                } catch (e: Exception) {
                                    viewModel.emitMessage("PDF export failed: ${e.message}", true)
                                }
                            },
                        )
                    }

                    composable(
                        route = Routes.CUSTOMER_DETAIL,
                        arguments = listOf(navArgument("customerId") { type = NavType.LongType }),
                    ) { backStack ->
                        val custId = backStack.arguments?.getLong("customerId") ?: return@composable
                        CustomerDetailScreen(
                            state = state,
                            customerId = custId,
                            onBack = { navController.popBackStack() },
                            onEditCustomer = { viewModel.saveCustomer(it) },
                            onOpenSaleDetail = { navController.navigate(Routes.saleDetail(it)) },
                            onExportLedgerPdf = { cust ->
                                try {
                                    ReportExporter.exportAndShareReport(context, state, ReportType.CUSTOMER_LEDGER, ExportFormat.PDF, cust)
                                } catch (e: Exception) {
                                    viewModel.emitMessage("Ledger PDF failed: ${e.message}", true)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // Global Quick-Entry Sheets
    if (showHarvestSheet) {
        RecordHarvestSheet(
            products = state.products,
            batches = state.batches,
            onDismiss = { showHarvestSheet = false },
            onSave = { d, sess, bId, pId, varName, gA, gB, gC, bags, cG, sG, flush, notes ->
                viewModel.recordHarvest(d, sess, bId, pId, varName, gA, gB, gC, bags, cG, sG, flush, notes) {
                    showHarvestSheet = false
                }
            },
        )
    }

    if (showBatchSheet) {
        CreateBatchSheet(
            products = state.products,
            currencySymbol = state.settings.currencySymbol,
            onDismiss = { showBatchSheet = false },
            onSave = { pId, varName, bags, spSrc, subType, spC, subC, othC, inocD, expD, notes, deduct ->
                viewModel.createBatch(pId, varName, bags, spSrc, subType, spC, subC, othC, inocD, expD, notes, deduct) {
                    showBatchSheet = false
                }
            },
        )
    }

    if (showSaleSheet) {
        CreateSaleSheet(
            customers = state.customers,
            products = state.products,
            currencySymbol = state.settings.currencySymbol,
            availableStockGrams = state.dashboard.availableMushroomStockGrams,
            onDismiss = { showSaleSheet = false },
            onQuickAddCustomer = { viewModel.saveCustomer(it) },
            onSave = { cId, sD, dD, items, disc, paid, meth, notes ->
                viewModel.createSale(cId, sD, dD, items, disc, paid, meth, notes) {
                    showSaleSheet = false
                }
            },
        )
    }

    if (expenseSheetTarget.first) {
        ExpenseFormSheet(
            existing = expenseSheetTarget.second,
            batches = state.batches,
            currencySymbol = state.settings.currencySymbol,
            onDismiss = { expenseSheetTarget = false to null },
            onSave = {
                viewModel.saveExpense(it) {
                    expenseSheetTarget = false to null
                }
            },
        )
    }
}
