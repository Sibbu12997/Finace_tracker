package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.FirestoreProvider
import com.example.core.ReminderScheduler
import com.example.core.configureAppCheck
import com.example.data.FinanceRepository
import com.example.data.StatementImportRepository
import com.example.data.WorkspaceRepository
import com.example.domain.TransactionType
import com.example.ui.LedgerViewModel
import com.example.ui.UiState
import com.example.ui.components.AddAccountDialog
import com.example.ui.components.QuickTransactionDialog
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BudgetsScreen
import com.example.ui.screens.CashWalletScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.FamilyAccessScreen
import com.example.ui.screens.IncomeSalaryScreen
import com.example.ui.screens.LoansScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.RecurringPaymentsScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SavingsGoalsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatementImportScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.signOutUser
import com.example.ui.theme.ShivamLedgerTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

object LedgerRoutes {
    const val DASHBOARD = "dashboard"
    const val TRANSACTIONS = "transactions"
    const val INCOME = "income"
    const val EXPENSES = "expenses"
    const val ACCOUNTS = "accounts"
    const val CASH = "cash"
    const val LOANS = "loans"
    const val BUDGETS = "budgets"
    const val RECURRING = "recurring"
    const val STATEMENTS = "statements"
    const val SAVINGS = "savings"
    const val REPORTS = "reports"
    const val NOTIFICATIONS = "notifications"
    const val FAMILY = "family"
    const val SETTINGS = "settings"
}

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val ALL_DESTINATIONS = listOf(
    NavDestinationItem(LedgerRoutes.DASHBOARD, "Dashboard", Icons.Default.Dashboard),
    NavDestinationItem(LedgerRoutes.TRANSACTIONS, "Transactions", Icons.AutoMirrored.Filled.ReceiptLong),
    NavDestinationItem(LedgerRoutes.INCOME, "Income & Salary", Icons.AutoMirrored.Filled.TrendingUp),
    NavDestinationItem(LedgerRoutes.EXPENSES, "Expenses", Icons.AutoMirrored.Filled.TrendingDown),
    NavDestinationItem(LedgerRoutes.ACCOUNTS, "Bank Accounts", Icons.Default.AccountBalance),
    NavDestinationItem(LedgerRoutes.CASH, "Cash Wallet", Icons.Default.AccountBalanceWallet),
    NavDestinationItem(LedgerRoutes.LOANS, "Loans & EMIs", Icons.Default.Payments),
    NavDestinationItem(LedgerRoutes.BUDGETS, "Budgets", Icons.Default.PieChart),
    NavDestinationItem(LedgerRoutes.RECURRING, "Recurring Bills", Icons.Default.EventRepeat),
    NavDestinationItem(LedgerRoutes.STATEMENTS, "Statement Import", Icons.Default.Description),
    NavDestinationItem(LedgerRoutes.SAVINGS, "Savings Goals", Icons.Default.Savings),
    NavDestinationItem(LedgerRoutes.REPORTS, "Reports", Icons.Default.Assessment),
    NavDestinationItem(LedgerRoutes.NOTIFICATIONS, "Notifications", Icons.Default.Notifications),
    NavDestinationItem(LedgerRoutes.FAMILY, "Family Access", Icons.Default.Group),
    NavDestinationItem(LedgerRoutes.SETTINGS, "Settings", Icons.Default.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must execute before any Firebase service call (Firestore, Auth, AI Logic)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            ShivamLedgerTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onSignedIn = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            SignedInLedgerApp(uid = user.uid)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedInLedgerApp(uid: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: LedgerViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val db = FirestoreProvider.getDatabase(context)
                val wsRepo = WorkspaceRepository(db)
                val finRepo = FinanceRepository(db)
                val stmtRepo = StatementImportRepository(db, finRepo)
                LedgerViewModel(wsRepo, finRepo, stmtRepo, uid)
            }
        }
    )

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val activeWorkspace by viewModel.activeWorkspace.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val loans by viewModel.loans.collectAsStateWithLifecycle()
    val installments by viewModel.loanInstallments.collectAsStateWithLifecycle()
    val budgets by viewModel.budgets.collectAsStateWithLifecycle()
    val recurringRules by viewModel.recurringRules.collectAsStateWithLifecycle()
    val savingsGoals by viewModel.savingsGoals.collectAsStateWithLifecycle()
    val statementImports by viewModel.statementImports.collectAsStateWithLifecycle()
    val selectedImportId by viewModel.selectedImportId.collectAsStateWithLifecycle()
    val reviewRows by viewModel.selectedReviewRows.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val unreadCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val reconciliationRuns by viewModel.reconciliationRuns.collectAsStateWithLifecycle()
    val emailQueue by viewModel.emailQueue.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val dashboardSummary by viewModel.dashboardSummary.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val errorMsg by viewModel.errorMessage.collectAsStateWithLifecycle()

    LaunchedEffect(uid) {
        ReminderScheduler.schedulePeriodic(context)
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: LedgerRoutes.DASHBOARD
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    var showQuickTx by remember { mutableStateOf<TransactionType?>(null) }
    var showAddAccount by remember { mutableStateOf(false) }

    LaunchedEffect(statusMsg, errorMsg) {
        val msg = errorMsg ?: statusMsg
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
            restoreState = true
        }
    }

    val currentProfile = (profileState as? UiState.Success)?.data
    val currentTitle = ALL_DESTINATIONS.firstOrNull { it.route == currentRoute }?.label ?: "Shivam Ledger"

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Text(
                        text = activeWorkspace?.name ?: "Shivam Ledger",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                    ALL_DESTINATIONS.forEach { dest ->
                        NavigationDrawerItem(
                            label = { Text(dest.label) },
                            selected = currentRoute == dest.route,
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateTo(dest.route)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = { Text(currentTitle) },
                        navigationIcon = {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("drawer_menu_button")
                            ) {
                                Icon(Icons.Default.Menu, contentDescription = "Open Menu")
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { navigateTo(LedgerRoutes.NOTIFICATIONS) },
                                modifier = Modifier.testTag("notifications_bell_button")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (unreadCount > 0) {
                                            Badge { Text("$unreadCount") }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Notifications, contentDescription = "Notifications")
                                }
                            }
                            IconButton(
                                onClick = { navigateTo(LedgerRoutes.SETTINGS) },
                                modifier = Modifier.testTag("settings_top_button")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = "Settings")
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!isWide) {
                        NavigationBar {
                            listOf(
                                ALL_DESTINATIONS[0],
                                ALL_DESTINATIONS[1],
                                ALL_DESTINATIONS[4],
                                ALL_DESTINATIONS[9],
                                ALL_DESTINATIONS[11]
                            ).forEach { item ->
                                NavigationBarItem(
                                    selected = currentRoute == item.route,
                                    onClick = { navigateTo(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label.substringBefore(' ')) }
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (accounts.isNotEmpty()) {
                        FloatingActionButton(
                            onClick = { showQuickTx = TransactionType.EXPENSE },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_quick_entry")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Quick Entry")
                        }
                    }
                }
            ) { innerPadding ->
                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (isWide) {
                        NavigationRail {
                            listOf(
                                ALL_DESTINATIONS[0],
                                ALL_DESTINATIONS[1],
                                ALL_DESTINATIONS[4],
                                ALL_DESTINATIONS[6],
                                ALL_DESTINATIONS[9],
                                ALL_DESTINATIONS[11],
                                ALL_DESTINATIONS[13]
                            ).forEach { item ->
                                NavigationRailItem(
                                    selected = currentRoute == item.route,
                                    onClick = { navigateTo(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label.substringBefore(' ')) }
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        if (busy) {
                            LinearProgressIndicator(modifier = Modifier.padding(bottom = 2.dp))
                        }

                        NavHost(navController = navController, startDestination = LedgerRoutes.DASHBOARD) {
                            composable(LedgerRoutes.DASHBOARD) {
                                DashboardScreen(
                                    summary = dashboardSummary,
                                    filterState = filterState,
                                    accounts = accounts,
                                    allTransactions = transactions,
                                    loans = loans,
                                    budgets = budgets,
                                    recurringRules = recurringRules,
                                    onUpdateFilter = viewModel::updateFilter,
                                    onNavigate = ::navigateTo,
                                    onQuickAction = { type ->
                                        if (accounts.isEmpty()) showAddAccount = true else showQuickTx = type
                                    },
                                    onAddAccount = { showAddAccount = true }
                                )
                            }
                            composable(LedgerRoutes.TRANSACTIONS) {
                                TransactionsScreen(
                                    transactions = transactions,
                                    accounts = accounts,
                                    onReverse = viewModel::reverseTransaction,
                                    onSplit = viewModel::splitTransaction,
                                    onRecategorize = viewModel::recategorizeTransaction,
                                    onBulkRecategorize = viewModel::bulkRecategorizeTransactions,
                                    onDeleteDraft = viewModel::deleteDraft,
                                    onConfirmDraft = { draft ->
                                        viewModel.postManualTransaction(
                                            rupeesInput = String.format(java.util.Locale.ENGLISH, "%.2f", draft.amountPaise / 100.0),
                                            type = TransactionType.EXPENSE,
                                            category = draft.mainCategory,
                                            subcategory = draft.subcategory,
                                            paymentMethod = com.example.core.MoneyUtils.safeEnum(draft.paymentMethod, com.example.domain.PaymentMethod.UPI),
                                            upiApp = com.example.domain.UpiApp.NONE,
                                            sourceAccountId = draft.sourceAccountId,
                                            destinationAccountId = draft.destinationAccountId,
                                            merchant = draft.merchant,
                                            description = draft.description.removePrefix("Draft bill: "),
                                            notes = "Confirmed from recurring draft",
                                            referenceNumber = draft.referenceNumber,
                                            replaceDraftId = draft.id
                                        )
                                    },
                                    onExport = { uri, fmt, title -> viewModel.exportReport(context, uri, fmt, title) },
                                    onOpenQuickAdd = { if (accounts.isEmpty()) showAddAccount = true else showQuickTx = TransactionType.EXPENSE }
                                )
                            }
                            composable(LedgerRoutes.INCOME) {
                                IncomeSalaryScreen(
                                    transactions = transactions,
                                    accounts = accounts,
                                    onAddIncome = { if (accounts.isEmpty()) showAddAccount = true else showQuickTx = TransactionType.INCOME }
                                )
                            }
                            composable(LedgerRoutes.EXPENSES) {
                                ExpensesScreen(
                                    transactions = transactions,
                                    accounts = accounts,
                                    onAddExpense = { if (accounts.isEmpty()) showAddAccount = true else showQuickTx = TransactionType.EXPENSE }
                                )
                            }
                            composable(LedgerRoutes.ACCOUNTS) {
                                AccountsScreen(
                                    accounts = accounts,
                                    reconciliationRuns = reconciliationRuns,
                                    onAddAccount = { showAddAccount = true },
                                    onAdjustBalance = viewModel::adjustAccountBalance,
                                    onRunReconciliation = viewModel::runReconciliation
                                )
                            }
                            composable(LedgerRoutes.CASH) {
                                CashWalletScreen(
                                    accounts = accounts,
                                    transactions = transactions,
                                    onAtmWithdraw = { showQuickTx = TransactionType.CASH_TRANSFER },
                                    onCashSpend = { showQuickTx = TransactionType.EXPENSE },
                                    onCreateCashWallet = { showAddAccount = true }
                                )
                            }
                            composable(LedgerRoutes.LOANS) {
                                LoansScreen(
                                    loans = loans,
                                    installments = installments,
                                    accounts = accounts,
                                    onCreateLoan = viewModel::createLoan,
                                    onPayInstallment = viewModel::payLoanInstallment
                                )
                            }
                            composable(LedgerRoutes.BUDGETS) {
                                BudgetsScreen(
                                    budgets = budgets,
                                    transactions = transactions,
                                    onSaveBudget = viewModel::saveBudget
                                )
                            }
                            composable(LedgerRoutes.RECURRING) {
                                RecurringPaymentsScreen(
                                    rules = recurringRules,
                                    transactions = transactions,
                                    accounts = accounts,
                                    onSaveRule = viewModel::saveRecurringRule,
                                    onToggleActive = viewModel::toggleRecurringRuleActive,
                                    onDeleteRule = viewModel::deleteRecurringRule,
                                    onCheckDueDrafts = viewModel::generateDueDrafts,
                                    onConfirmDraft = { draft ->
                                        viewModel.postManualTransaction(
                                            rupeesInput = String.format(java.util.Locale.ENGLISH, "%.2f", draft.amountPaise / 100.0),
                                            type = TransactionType.EXPENSE,
                                            category = draft.mainCategory,
                                            subcategory = draft.subcategory,
                                            paymentMethod = com.example.core.MoneyUtils.safeEnum(draft.paymentMethod, com.example.domain.PaymentMethod.UPI),
                                            upiApp = com.example.domain.UpiApp.NONE,
                                            sourceAccountId = draft.sourceAccountId,
                                            destinationAccountId = draft.destinationAccountId,
                                            merchant = draft.merchant,
                                            description = draft.description.removePrefix("Draft bill: "),
                                            notes = "Confirmed recurring payment",
                                            referenceNumber = draft.referenceNumber,
                                            replaceDraftId = draft.id
                                        )
                                    }
                                )
                            }
                            composable(LedgerRoutes.STATEMENTS) {
                                StatementImportScreen(
                                    accounts = accounts,
                                    batches = statementImports,
                                    selectedImportId = selectedImportId,
                                    reviewRows = reviewRows,
                                    aiConsentDefault = currentProfile?.aiConsentGranted ?: false,
                                    onSelectBatch = viewModel::selectImportBatch,
                                    onUploadStatement = { uri, fileName, template, accId, period, pwd, useAi ->
                                        viewModel.importStatementFromUri(context, uri, fileName, template, accId, period, pwd, useAi)
                                    },
                                    onApproveRow = viewModel::approveStatementRow,
                                    onSetRowStatus = viewModel::setStatementRowStatus
                                )
                            }
                            composable(LedgerRoutes.SAVINGS) {
                                SavingsGoalsScreen(
                                    goals = savingsGoals,
                                    accounts = accounts,
                                    onCreateGoal = viewModel::createSavingsGoal,
                                    onAllocateToGoal = { if (accounts.isEmpty()) showAddAccount = true else showQuickTx = TransactionType.SAVINGS_ALLOCATION }
                                )
                            }
                            composable(LedgerRoutes.REPORTS) {
                                ReportsScreen(
                                    summary = dashboardSummary,
                                    accounts = accounts,
                                    allTransactions = transactions,
                                    loans = loans,
                                    goals = savingsGoals,
                                    batches = statementImports,
                                    onExport = { uri, fmt, title -> viewModel.exportReport(context, uri, fmt, title) }
                                )
                            }
                            composable(LedgerRoutes.NOTIFICATIONS) {
                                NotificationsScreen(
                                    notifications = notifications,
                                    emailQueueCount = emailQueue.size,
                                    onMarkRead = viewModel::markNotificationRead,
                                    onTriggerReminderCheck = { viewModel.triggerReminderSync(context) },
                                    onNavigate = ::navigateTo
                                )
                            }
                            composable(LedgerRoutes.FAMILY) {
                                FamilyAccessScreen(
                                    workspace = activeWorkspace,
                                    members = members,
                                    auditLogs = auditLogs,
                                    onInviteMember = viewModel::inviteFamilyMember,
                                    onUpdateMember = viewModel::updateFamilyMember,
                                    onRemoveMember = viewModel::removeFamilyMember
                                )
                            }
                            composable(LedgerRoutes.SETTINGS) {
                                SettingsScreen(
                                    profile = currentProfile,
                                    workspace = activeWorkspace,
                                    categories = categories,
                                    reconciliationRuns = reconciliationRuns,
                                    emailQueueCount = emailQueue.size,
                                    onSaveSettings = viewModel::updateSettings,
                                    onAddCategoryRule = viewModel::saveCustomCategoryRule,
                                    onExportAll = { uri, fmt, title -> viewModel.exportReport(context, uri, fmt, title) },
                                    onDeleteAccountData = {
                                        ReminderScheduler.cancel(context)
                                        viewModel.deleteAccountData {
                                            signOutUser(credentialManager, scope)
                                        }
                                    },
                                    onSignOut = {
                                        ReminderScheduler.cancel(context)
                                        signOutUser(credentialManager, scope)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddAccount) {
        AddAccountDialog(
            onDismiss = { showAddAccount = false },
            onCreate = viewModel::createAccount
        )
    }

    showQuickTx?.let { initType ->
        QuickTransactionDialog(
            initialType = initType,
            accounts = accounts,
            customCategories = categories,
            goals = savingsGoals,
            onDismiss = { showQuickTx = null },
            onSubmit = { rupees, type, cat, sub, method, upi, srcId, dstId, merchant, desc, notes, ref, goalId, basic, allow, deduct ->
                viewModel.postManualTransaction(
                    rupeesInput = rupees,
                    type = type,
                    category = cat,
                    subcategory = sub,
                    paymentMethod = method,
                    upiApp = upi,
                    sourceAccountId = srcId,
                    destinationAccountId = dstId,
                    merchant = merchant,
                    description = desc,
                    notes = notes,
                    referenceNumber = ref,
                    linkedGoalId = goalId,
                    salaryBasicRupees = basic,
                    salaryAllowancesRupees = allow,
                    salaryDeductionsRupees = deduct
                )
            }
        )
    }
}
