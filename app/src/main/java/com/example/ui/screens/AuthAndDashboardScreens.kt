package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.core.MoneyUtils
import com.example.domain.AccountType
import com.example.domain.AccountingEngine
import com.example.domain.FinancialAccount
import com.example.domain.LedgerTransaction
import com.example.domain.LoanAccount
import com.example.domain.LoanDirection
import com.example.domain.MonthlyBudget
import com.example.domain.RecurringRule
import com.example.domain.TransactionType
import com.example.ui.DashboardFilterState
import com.example.ui.DashboardSummary
import com.example.ui.PeriodFilter
import com.example.ui.attemptAutoSignIn
import com.example.ui.components.BreakdownSlice
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.DualBarChart
import com.example.ui.components.DualBarPoint
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InrAmountText
import com.example.ui.components.KpiCard
import com.example.ui.components.ProgressMeterCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TrendLineChart
import com.example.ui.components.TrendPoint
import com.example.ui.onGoogleSignInClicked
import com.example.ui.theme.LocalFinancialColors

@Composable
fun AuthScreen(
    onSignedIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onSignedIn,
            onUnauthenticated = {},
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, LocalFinancialColors.current.border)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_ledger_emblem_1796905160831),
                    contentDescription = "Shivam Ledger Emblem",
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
                Text(
                    text = "Shivam Ledger",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Personal & Family Double-Entry Finance Manager in INR (₹) with Bank Statement Audit & Family Access Control.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Zero-trust Workspace",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Every rupee is stored in exact integer paise inside your encrypted private Cloud Firestore ledger.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    onClick = {
                        loading = true
                        errorMessage = null
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                loading = false
                                onSignedIn()
                            },
                            onAuthError = { msg ->
                                loading = false
                                errorMessage = msg
                            },
                            onAuthCancelled = { reason ->
                                loading = false
                                errorMessage = reason
                            },
                            scope = scope
                        )
                    },
                    enabled = !loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("google_signin_button")
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Continue with Google", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    summary: DashboardSummary,
    filterState: DashboardFilterState,
    accounts: List<FinancialAccount>,
    allTransactions: List<LedgerTransaction>,
    loans: List<LoanAccount>,
    budgets: List<MonthlyBudget>,
    recurringRules: List<RecurringRule>,
    onUpdateFilter: ((DashboardFilterState) -> DashboardFilterState) -> Unit,
    onNavigate: (String) -> Unit,
    onQuickAction: (TransactionType) -> Unit,
    onAddAccount: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    var accountMenuOpen by remember { mutableStateOf(false) }

    val selectedAccountLabel = remember(accounts, filterState.selectedAccountId) {
        accounts.firstOrNull { it.id == filterState.selectedAccountId }?.accountName ?: "All Accounts"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Filter Bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PeriodFilter.entries.filter { it != PeriodFilter.CUSTOM_RANGE && it != PeriodFilter.SELECT_MONTH }.forEach { period ->
                        FilterChip(
                            selected = filterState.periodFilter == period,
                            onClick = { onUpdateFilter { it.copy(periodFilter = period) } },
                            label = { Text(period.label) },
                            modifier = Modifier.testTag("filter_${period.name.lowercase()}")
                        )
                    }
                }
                if (accounts.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = accountMenuOpen,
                        onExpandedChange = { accountMenuOpen = it }
                    ) {
                        OutlinedTextField(
                            value = selectedAccountLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Account Scope") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(accountMenuOpen) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = accountMenuOpen,
                            onDismissRequest = { accountMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All Accounts") },
                                onClick = {
                                    onUpdateFilter { it.copy(selectedAccountId = null) }
                                    accountMenuOpen = false
                                }
                            )
                            accounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = { Text("${acc.accountName} (${acc.bankName})") },
                                    onClick = {
                                        onUpdateFilter { it.copy(selectedAccountId = acc.id) }
                                        accountMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Empty onboarding state when fresh user has zero accounts and zero transactions
        if (accounts.isEmpty() && allTransactions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.AccountBalance,
                    title = "Welcome to Shivam Ledger",
                    description = "Start by adding your bank account, cash wallet, or credit card — or import a bank statement (PDF/CSV/XLSX) to begin tracking in ₹ INR.",
                    actionLabel = "Add First Account",
                    actionTag = "empty_add_account_button",
                    onAction = onAddAccount
                )
            }
        }

        // Quick Action Bar
        item {
            SectionHeader(title = "Quick Actions", subtitle = MoneyUtils.financialYearLabel())
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionChip("Expense", Icons.AutoMirrored.Filled.TrendingDown, "qa_expense") {
                    onQuickAction(TransactionType.EXPENSE)
                }
                QuickActionChip("Income / Salary", Icons.AutoMirrored.Filled.TrendingUp, "qa_income") {
                    onQuickAction(TransactionType.INCOME)
                }
                QuickActionChip("Transfer", Icons.Default.SwapHoriz, "qa_transfer") {
                    onQuickAction(TransactionType.BANK_TRANSFER)
                }
                QuickActionChip("ATM Cash", Icons.Default.AccountBalanceWallet, "qa_cash") {
                    onQuickAction(TransactionType.CASH_TRANSFER)
                }
                QuickActionChip("Pay EMI", Icons.Default.Payments, "qa_emi") {
                    onNavigate("loans")
                }
                QuickActionChip("Import Statement", Icons.Default.Description, "qa_import") {
                    onNavigate("statements")
                }
            }
        }

        // All 11 KPI Cards (2-up adaptive grid)
        item {
            SectionHeader(title = "Financial Overview", subtitle = "Tap any metric to drill down")
            Spacer(modifier = Modifier.height(6.dp))
            val kpiModifier = Modifier.widthIn(min = 156.dp, max = 280.dp)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = 3,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiCard(
                    title = "Total Income",
                    valuePaise = summary.totalIncomePaise,
                    subtitle = filterState.periodFilter.label,
                    icon = Icons.AutoMirrored.Filled.TrendingUp,
                    accentColor = finColors.inflow,
                    testTag = "kpi_income",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("income") }
                )
                KpiCard(
                    title = "Total Expenses",
                    valuePaise = summary.totalExpensePaise,
                    subtitle = "Excludes transfers",
                    icon = Icons.AutoMirrored.Filled.TrendingDown,
                    accentColor = finColors.outflow,
                    testTag = "kpi_expense",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("expenses") }
                )
                KpiCard(
                    title = "Net Cash Flow",
                    valuePaise = summary.netCashFlowPaise,
                    subtitle = "Income minus Expenses",
                    icon = Icons.Default.SwapHoriz,
                    accentColor = if (summary.netCashFlowPaise >= 0) finColors.inflow else finColors.outflow,
                    testTag = "kpi_net_cashflow",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("reports") }
                )
                KpiCard(
                    title = "Monthly Savings",
                    valuePaise = summary.monthlySavingsPaise,
                    subtitle = "Retained & Goal Alloc.",
                    icon = Icons.Default.Savings,
                    accentColor = MaterialTheme.colorScheme.primary,
                    testTag = "kpi_savings",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("savings") }
                )
                KpiCard(
                    title = "Bank Balances",
                    valuePaise = summary.totalBankBalancePaise,
                    subtitle = "${accounts.count { it.accountType != AccountType.CASH_WALLET.name && it.accountType != AccountType.CREDIT_CARD.name }} active",
                    icon = Icons.Default.AccountBalance,
                    accentColor = finColors.transfer,
                    testTag = "kpi_bank_balance",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("accounts") }
                )
                KpiCard(
                    title = "Cash Wallet",
                    valuePaise = summary.totalCashBalancePaise,
                    subtitle = "Cash in hand",
                    icon = Icons.Default.AccountBalanceWallet,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    testTag = "kpi_cash_wallet",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("cash") }
                )
                KpiCard(
                    title = "Outstanding Debt",
                    valuePaise = summary.totalOutstandingDebtPaise,
                    subtitle = "Loans + Card dues",
                    icon = Icons.Default.Payments,
                    accentColor = finColors.outflow,
                    testTag = "kpi_debt",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("loans") }
                )
                KpiCard(
                    title = "Available CC Limit",
                    valuePaise = summary.availableCreditCardPaise,
                    subtitle = "Across credit cards",
                    icon = Icons.Default.CreditCard,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    testTag = "kpi_cc_limit",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("accounts") }
                )
                KpiCard(
                    title = "Remaining Budget",
                    valuePaise = summary.remainingBudgetPaise ?: 0L,
                    valueOverride = if (summary.remainingBudgetPaise == null) "Not Set" else null,
                    subtitle = "Overall month cap",
                    icon = Icons.Default.PieChart,
                    accentColor = if ((summary.remainingBudgetPaise ?: 0L) < 0L) finColors.outflow else MaterialTheme.colorScheme.primary,
                    testTag = "kpi_budget",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("budgets") }
                )
                KpiCard(
                    title = "Upcoming EMIs",
                    valuePaise = null,
                    valueOverride = "${summary.upcomingEmisCount} due (7d)",
                    subtitle = "Active loan schedules",
                    icon = Icons.Default.EventRepeat,
                    accentColor = finColors.warning,
                    testTag = "kpi_emis",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("loans") }
                )
                KpiCard(
                    title = "Upcoming Bills",
                    valuePaise = null,
                    valueOverride = "${summary.upcomingBillsCount} due (7d)",
                    subtitle = "Recurring schedules",
                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                    accentColor = finColors.warning,
                    testTag = "kpi_bills",
                    modifier = kpiModifier.weight(1f),
                    onClick = { onNavigate("recurring") }
                )
            }
        }

        // Charts: Income vs Expense & Daily Spend Trend
        item {
            val monthlyBars = remember(allTransactions) {
                val months = allTransactions.map { it.monthKey }.distinct().sorted().takeLast(6)
                    .ifEmpty { listOf(MoneyUtils.currentMonthKey()) }
                months.map { mk ->
                    val rows = allTransactions.filter { it.monthKey == mk }
                    DualBarPoint(
                        label = MoneyUtils.formatMonthDisplay(mk).take(3),
                        primaryValue = rows.sumOf { AccountingEngine.incomeImpactPaise(it) },
                        secondaryValue = rows.sumOf { AccountingEngine.expenseImpactPaise(it) }
                    )
                }
            }
            DualBarChart(
                title = "Monthly Income vs Expense",
                primaryLabel = "Income",
                secondaryLabel = "Expense",
                points = monthlyBars
            )
        }

        item {
            val dailyTrend = remember(summary.filteredTransactions) {
                summary.filteredTransactions
                    .groupBy { it.dateLabel }
                    .entries
                    .sortedBy { it.value.firstOrNull()?.transactionEpochMs ?: 0L }
                    .takeLast(10)
                    .map { (dateLabel, txs) ->
                        TrendPoint(
                            label = dateLabel.take(6),
                            valuePaise = txs.sumOf { AccountingEngine.expenseImpactPaise(it) }
                        )
                    }
            }
            TrendLineChart(
                title = "Daily Expense Trend",
                points = dailyTrend,
                lineColor = finColors.outflow
            )
        }

        // Category Breakdown & Payment Method Comparison
        item {
            val categorySlices = remember(summary.filteredTransactions) {
                summary.filteredTransactions
                    .mapNotNull { tx ->
                        val amt = AccountingEngine.expenseImpactPaise(tx)
                        if (amt > 0L) tx.mainCategory.ifBlank { "Other" } to amt else null
                    }
                    .groupBy { it.first }
                    .map { (cat, pairs) -> BreakdownSlice(cat, pairs.sumOf { it.second }) }
                    .sortedByDescending { it.amountPaise }
            }
            CategoryDonutChart(
                title = "Category Spend Distribution",
                slices = categorySlices
            )
        }

        item {
            val methodSlices = remember(summary.filteredTransactions) {
                summary.filteredTransactions
                    .mapNotNull { tx ->
                        val amt = AccountingEngine.expenseImpactPaise(tx)
                        if (amt > 0L) tx.paymentMethod to amt else null
                    }
                    .groupBy { it.first }
                    .map { (pm, pairs) -> BreakdownSlice(pm.replace('_', ' '), pairs.sumOf { it.second }) }
                    .sortedByDescending { it.amountPaise }
            }
            CategoryDonutChart(
                title = "Cash vs UPI vs Card Spend",
                slices = methodSlices
            )
        }

        // Loan Repayment Progress & Budget Utilisation Snapshot
        val activeLoans = loans.filter { it.status == "ACTIVE" && it.direction == LoanDirection.BORROWED.name }
        if (activeLoans.isNotEmpty()) {
            item {
                val totalPrincipal = activeLoans.sumOf { it.principalPaise }
                val totalPaid = activeLoans.sumOf { it.principalPaidPaise }
                ProgressMeterCard(
                    title = "Loan Principal Paydown",
                    subtitle = "${activeLoans.size} active borrowed loan(s)",
                    currentPaise = totalPaid,
                    targetPaise = totalPrincipal,
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }
        }

        val currMonthBudgets = budgets.filter { it.monthKey == MoneyUtils.currentMonthKey() && !it.overall }
        if (currMonthBudgets.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Budget Utilisation",
                    actionLabel = "All Budgets",
                    onAction = { onNavigate("budgets") }
                )
            }
            items(currMonthBudgets.take(3), key = { it.id }) { budget ->
                val spent = allTransactions
                    .filter { it.monthKey == budget.monthKey && it.mainCategory.equals(budget.category, ignoreCase = true) }
                    .sumOf { AccountingEngine.expenseImpactPaise(it) }
                val limit = budget.limitPaise + budget.rolloverAmountPaise
                ProgressMeterCard(
                    title = budget.category,
                    subtitle = MoneyUtils.formatMonthDisplay(budget.monthKey),
                    currentPaise = spent,
                    targetPaise = limit,
                    accentColor = if (spent > limit) finColors.outflow else MaterialTheme.colorScheme.primary
                )
            }
        }

        // Bank Account Comparison
        if (accounts.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Account Balances",
                    actionLabel = "Manage",
                    onAction = { onNavigate("accounts") }
                )
            }
            items(accounts.take(4), key = { it.id }) { acc ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth().clickable { onNavigate("accounts") }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(acc.accountName, style = MaterialTheme.typography.titleMedium)
                            val mask = if (acc.lastFourDigits.isNotBlank()) " •••• ${acc.lastFourDigits}" else ""
                            Text(
                                "${acc.bankName}$mask • ${acc.accountType.replace('_', ' ')}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        InrAmountText(
                            paise = acc.currentBalancePaise,
                            color = if (acc.currentBalancePaise < 0) finColors.outflow else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }

        // Recent Transactions
        item {
            SectionHeader(
                title = "Recent Transactions",
                actionLabel = "View All",
                onAction = { onNavigate("transactions") }
            )
        }
        if (summary.filteredTransactions.isEmpty()) {
            item {
                Text(
                    "No transactions recorded for this period yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(summary.filteredTransactions.take(6), key = { it.id }) { tx ->
                TransactionRowCard(tx = tx, accounts = accounts, onClick = { onNavigate("transactions") })
            }
        }

        // Upcoming Reminders Preview
        val dueRules = recurringRules.filter { it.active }.sortedBy { it.nextDueEpochMs }.take(3)
        if (dueRules.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Upcoming Recurring Bills",
                    actionLabel = "View Schedule",
                    onAction = { onNavigate("recurring") }
                )
            }
            items(dueRules, key = { it.id }) { rule ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(rule.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Due ${MoneyUtils.formatDateDdMmmYyyy(rule.nextDueEpochMs)} • ${rule.frequency}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        InrAmountText(paise = rule.amountPaise, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .testTag(tag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun TransactionRowCard(
    tx: LedgerTransaction,
    accounts: List<FinancialAccount>,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val accName = accounts.firstOrNull { it.id == tx.sourceAccountId }?.accountName ?: "Account"
    val color = when {
        tx.status == "REVERSED" -> MaterialTheme.colorScheme.onSurfaceVariant
        AccountingEngine.incomeImpactPaise(tx) > 0L || tx.transactionType == TransactionType.REFUND.name -> finColors.inflow
        tx.transactionType in setOf(TransactionType.BANK_TRANSFER.name, TransactionType.CASH_TRANSFER.name, TransactionType.CREDIT_CARD_SETTLEMENT.name, TransactionType.SAVINGS_ALLOCATION.name) -> finColors.transfer
        else -> finColors.outflow
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else finColors.border),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = tx.merchant.ifBlank { tx.description.ifBlank { tx.mainCategory } },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${tx.dateLabel} • ${tx.mainCategory} • ${tx.paymentMethod} • $accName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (tx.status != "POSTED") {
                    Text(
                        text = tx.status,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (tx.status == "DRAFT") finColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            InrAmountText(
                paise = tx.amountPaise,
                color = color,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}
