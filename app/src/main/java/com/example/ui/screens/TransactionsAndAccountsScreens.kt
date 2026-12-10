package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtils
import com.example.domain.AccountType
import com.example.domain.AccountingEngine
import com.example.domain.FinancialAccount
import com.example.domain.LedgerTransaction
import com.example.domain.PaymentMethod
import com.example.domain.ReconciliationRun
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.ui.components.AdjustBalanceDialog
import com.example.ui.components.BreakdownSlice
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InrAmountText
import com.example.ui.components.KpiCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalFinancialColors

@Composable
fun TransactionsScreen(
    transactions: List<LedgerTransaction>,
    accounts: List<FinancialAccount>,
    onReverse: (LedgerTransaction, String) -> Unit,
    onSplit: (LedgerTransaction, String, String, String) -> Unit,
    onRecategorize: (LedgerTransaction, String, String, Boolean) -> Unit,
    onBulkRecategorize: (Set<String>, String, String) -> Unit,
    onDeleteDraft: (String) -> Unit,
    onConfirmDraft: (LedgerTransaction) -> Unit,
    onExport: (Uri, String, String) -> Unit,
    onOpenQuickAdd: () -> Unit
) {
    val context = LocalContext.current
    val finColors = LocalFinancialColors.current
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var sortDesc by remember { mutableStateOf(true) }
    var pageLimit by remember { mutableIntStateOf(25) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var activeTx by remember { mutableStateOf<LedgerTransaction?>(null) }
    var showBulkDialog by remember { mutableStateOf(false) }

    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) onExport(uri, "CSV", "Ledger Export")
    }
    val xlsxExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) onExport(uri, "XLSX", "Ledger Export")
    }

    val filtered = remember(transactions, query, typeFilter, sortDesc) {
        transactions.filter { tx ->
            val qMatch = query.isBlank() ||
                tx.merchant.contains(query, ignoreCase = true) ||
                tx.description.contains(query, ignoreCase = true) ||
                tx.mainCategory.contains(query, ignoreCase = true) ||
                tx.referenceNumber.contains(query, ignoreCase = true)
            val tMatch = typeFilter == null || tx.transactionType == typeFilter || tx.status == typeFilter
            qMatch && tMatch
        }.let { list ->
            if (sortDesc) list.sortedByDescending { it.transactionEpochMs }
            else list.sortedBy { it.transactionEpochMs }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    label = { Text("Search merchant, category, reference") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("tx_search_input")
                )
                Button(onClick = onOpenQuickAdd, modifier = Modifier.testTag("tx_add_button")) {
                    Icon(Icons.Default.Add, contentDescription = "Add")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = typeFilter == null, onClick = { typeFilter = null }, label = { Text("All") })
                FilterChip(selected = typeFilter == TransactionType.EXPENSE.name, onClick = { typeFilter = TransactionType.EXPENSE.name }, label = { Text("Expenses") })
                FilterChip(selected = typeFilter == TransactionType.INCOME.name, onClick = { typeFilter = TransactionType.INCOME.name }, label = { Text("Income") })
                FilterChip(selected = typeFilter == TransactionType.BANK_TRANSFER.name, onClick = { typeFilter = TransactionType.BANK_TRANSFER.name }, label = { Text("Transfers") })
                FilterChip(selected = typeFilter == TransactionStatus.DRAFT.name, onClick = { typeFilter = TransactionStatus.DRAFT.name }, label = { Text("Drafts") })
                FilterChip(selected = !sortDesc, onClick = { sortDesc = !sortDesc }, label = { Text(if (sortDesc) "Newest" else "Oldest") })
                OutlinedButton(onClick = { csvExporter.launch("shivam_ledger_transactions.csv") }) {
                    Icon(Icons.Default.Download, contentDescription = "CSV")
                    Text(" CSV")
                }
                OutlinedButton(onClick = { xlsxExporter.launch("shivam_ledger_transactions.xlsx") }) {
                    Text("XLSX")
                }
            }
        }

        if (selectedIds.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showBulkDialog = true }) { Text("Bulk Recategorize") }
                            TextButton(onClick = { selectedIds = emptySet() }) { Text("Clear") }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Search,
                    title = "No matching transactions",
                    description = "Adjust filters or record a new INR transaction.",
                    actionLabel = "Add Transaction",
                    onAction = onOpenQuickAdd
                )
            }
        } else {
            items(filtered.take(pageLimit), key = { it.id }) { tx ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Checkbox(
                        checked = tx.id in selectedIds,
                        onCheckedChange = { checked ->
                            selectedIds = if (checked) selectedIds + tx.id else selectedIds - tx.id
                        }
                    )
                    TransactionRowCard(
                        tx = tx,
                        accounts = accounts,
                        selected = tx.id in selectedIds,
                        onClick = { activeTx = tx }
                    )
                }
            }
            if (filtered.size > pageLimit) {
                item {
                    OutlinedButton(
                        onClick = { pageLimit += 25 },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Load More (${filtered.size - pageLimit} remaining)")
                    }
                }
            }
        }
    }

    activeTx?.let { tx ->
        TransactionActionDialog(
            tx = tx,
            onDismiss = { activeTx = null },
            onReverse = { reason ->
                onReverse(tx, reason)
                activeTx = null
            },
            onRecategorize = { cat, sub, saveRule ->
                onRecategorize(tx, cat, sub, saveRule)
                activeTx = null
            },
            onSplit = { c1, amt1, c2 ->
                onSplit(tx, c1, amt1, c2)
                activeTx = null
            },
            onConfirmDraft = {
                onConfirmDraft(tx)
                activeTx = null
            },
            onDeleteDraft = {
                onDeleteDraft(tx.id)
                activeTx = null
            }
        )
    }

    if (showBulkDialog) {
        var cat by remember { mutableStateOf("Groceries") }
        var sub by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBulkDialog = false },
            title = { Text("Bulk Recategorize (${selectedIds.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = cat, onValueChange = { cat = it }, label = { Text("New Category") })
                    OutlinedTextField(value = sub, onValueChange = { sub = it }, label = { Text("Subcategory (optional)") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    onBulkRecategorize(selectedIds, cat, sub)
                    selectedIds = emptySet()
                    showBulkDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TransactionActionDialog(
    tx: LedgerTransaction,
    onDismiss: () -> Unit,
    onReverse: (String) -> Unit,
    onRecategorize: (String, String, Boolean) -> Unit,
    onSplit: (String, String, String) -> Unit,
    onConfirmDraft: () -> Unit,
    onDeleteDraft: () -> Unit
) {
    var category by remember { mutableStateOf(tx.mainCategory) }
    var subcategory by remember { mutableStateOf(tx.subcategory) }
    var saveRule by remember { mutableStateOf(false) }
    var reverseReason by remember { mutableStateOf("") }
    var splitMode by remember { mutableStateOf(false) }
    var splitCat1 by remember { mutableStateOf(tx.mainCategory) }
    var splitAmt1 by remember { mutableStateOf("") }
    var splitCat2 by remember { mutableStateOf("Other") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tx.merchant.ifBlank { tx.mainCategory }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${MoneyUtils.formatInr(tx.amountPaise)} • ${tx.dateLabel} • ${tx.status}",
                    style = MaterialTheme.typography.titleSmall
                )
                if (tx.notes.isNotBlank()) {
                    Text(tx.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (tx.status == TransactionStatus.DRAFT.name) {
                    Text("This recurring draft awaits payment confirmation.")
                } else if (tx.status == TransactionStatus.POSTED.name) {
                    if (!splitMode) {
                        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") })
                        OutlinedTextField(value = subcategory, onValueChange = { subcategory = it }, label = { Text("Subcategory") })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = saveRule, onCheckedChange = { saveRule = it })
                            Text("Save merchant auto-category rule", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(value = reverseReason, onValueChange = { reverseReason = it }, label = { Text("Reversal Reason (audit log)") })
                    } else {
                        OutlinedTextField(value = splitCat1, onValueChange = { splitCat1 = it }, label = { Text("Split 1 Category") })
                        OutlinedTextField(
                            value = splitAmt1,
                            onValueChange = { splitAmt1 = it },
                            label = { Text("Split 1 Amount (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        OutlinedTextField(value = splitCat2, onValueChange = { splitCat2 = it }, label = { Text("Split 2 Category (remainder)") })
                    }
                }
            }
        },
        confirmButton = {
            when (tx.status) {
                TransactionStatus.DRAFT.name -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDeleteDraft) { Text("Delete") }
                        Button(onClick = onConfirmDraft) { Text("Confirm & Post") }
                    }
                }
                TransactionStatus.POSTED.name -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!splitMode) {
                            OutlinedButton(onClick = { splitMode = true }) { Text("Split") }
                            OutlinedButton(onClick = { onReverse(reverseReason) }) { Text("Reverse") }
                            Button(onClick = { onRecategorize(category, subcategory, saveRule) }) { Text("Save") }
                        } else {
                            Button(onClick = { onSplit(splitCat1, splitAmt1, splitCat2) }) { Text("Apply Split") }
                        }
                    }
                }
                else -> Button(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun IncomeSalaryScreen(
    transactions: List<LedgerTransaction>,
    accounts: List<FinancialAccount>,
    onAddIncome: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val incomeTxs = remember(transactions) {
        transactions.filter { AccountingEngine.incomeImpactPaise(it) > 0L }
    }
    val salaryTxs = remember(incomeTxs) {
        incomeTxs.filter { it.mainCategory.equals("Salary", ignoreCase = true) }
    }
    val bonusTxs = remember(incomeTxs) {
        incomeTxs.filter { !it.mainCategory.equals("Salary", ignoreCase = true) }
    }
    val totalSalary = salaryTxs.sumOf { it.amountPaise }
    val totalOther = bonusTxs.sumOf { it.amountPaise }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Income & Salary",
                subtitle = "Exact net credits, basic/allowances/deductions & bonuses",
                actionLabel = "+ Log Income",
                onAction = onAddIncome
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(
                    title = "Salary Credits",
                    valuePaise = totalSalary,
                    subtitle = "${salaryTxs.size} salary entries",
                    icon = Icons.Default.AccountBalance,
                    accentColor = finColors.inflow,
                    testTag = "income_salary_kpi",
                    modifier = Modifier.weight(1f)
                )
                KpiCard(
                    title = "Bonus & Other",
                    valuePaise = totalOther,
                    subtitle = "${bonusTxs.size} other credits",
                    icon = Icons.Default.Add,
                    accentColor = MaterialTheme.colorScheme.primary,
                    testTag = "income_other_kpi",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (salaryTxs.isNotEmpty()) {
            val totalBasic = salaryTxs.sumOf { it.salaryBasicPaise }
            val totalAllow = salaryTxs.sumOf { it.salaryAllowancesPaise }
            val totalDeduct = salaryTxs.sumOf { it.salaryDeductionsPaise }
            if (totalBasic + totalAllow + totalDeduct > 0L) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, finColors.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Salary Structure Totals", style = MaterialTheme.typography.titleMedium)
                            Text("Basic: ${MoneyUtils.formatInr(totalBasic)} • Allowances: ${MoneyUtils.formatInr(totalAllow)} • Deductions: ${MoneyUtils.formatInr(totalDeduct)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (incomeTxs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.AccountBalance,
                    title = "No income recorded yet",
                    description = "Record monthly salary, bonus, reimbursements, or import your bank statement.",
                    actionLabel = "Log Salary / Income",
                    onAction = onAddIncome
                )
            }
        } else {
            items(incomeTxs, key = { it.id }) { tx ->
                TransactionRowCard(tx = tx, accounts = accounts, onClick = {})
            }
        }
    }
}

@Composable
fun ExpensesScreen(
    transactions: List<LedgerTransaction>,
    accounts: List<FinancialAccount>,
    onAddExpense: () -> Unit
) {
    val expenseTxs = remember(transactions) {
        transactions.filter { AccountingEngine.expenseImpactPaise(it) != 0L }
    }
    val categorySlices = remember(expenseTxs) {
        expenseTxs.groupBy { it.mainCategory.ifBlank { "Other" } }
            .map { (c, rows) -> BreakdownSlice(c, rows.sumOf { AccountingEngine.expenseImpactPaise(it) }.coerceAtLeast(0L)) }
            .sortedByDescending { it.amountPaise }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Expenses",
                subtitle = "Excludes internal transfers, ATM withdrawals & CC settlements",
                actionLabel = "+ Add Expense",
                onAction = onAddExpense
            )
        }
        item {
            CategoryDonutChart(title = "Expenses by Category", slices = categorySlices)
        }
        if (expenseTxs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = "No expenses logged yet",
                    description = "Add an expense or upload a bank statement to track your spend.",
                    actionLabel = "Log Expense",
                    onAction = onAddExpense
                )
            }
        } else {
            items(expenseTxs, key = { it.id }) { tx ->
                TransactionRowCard(tx = tx, accounts = accounts, onClick = {})
            }
        }
    }
}

@Composable
fun AccountsScreen(
    accounts: List<FinancialAccount>,
    reconciliationRuns: List<ReconciliationRun>,
    onAddAccount: () -> Unit,
    onAdjustBalance: (FinancialAccount, String, String) -> Unit,
    onRunReconciliation: (Boolean) -> Unit
) {
    val finColors = LocalFinancialColors.current
    var adjusting by remember { mutableStateOf<FinancialAccount?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Bank Accounts & Cards",
                subtitle = "Double-entry reconciled balances",
                actionLabel = "+ Add Account",
                onAction = onAddAccount
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onRunReconciliation(false) },
                    modifier = Modifier.weight(1f).testTag("verify_ledger_button")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Verify")
                    Text(" Verify Ledger")
                }
                Button(
                    onClick = { onRunReconciliation(true) },
                    modifier = Modifier.weight(1f).testTag("repair_ledger_button")
                ) {
                    Icon(Icons.Default.Sync, contentDescription = "Reconcile")
                    Text(" Reconcile & Repair")
                }
            }
        }
        if (reconciliationRuns.isNotEmpty()) {
            val latest = reconciliationRuns.maxByOrNull { it.createdAt?.seconds ?: 0L }
            if (latest != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Last Audit: ${latest.summary}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        if (accounts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.AccountBalance,
                    title = "No accounts added",
                    description = "Create your Savings, Current, Cash Wallet, or Credit Card accounts.",
                    actionLabel = "Add Account",
                    onAction = onAddAccount
                )
            }
        } else {
            items(accounts, key = { it.id }) { acc ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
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
                                color = if (acc.currentBalancePaise < 0) finColors.outflow else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (acc.accountType == AccountType.CREDIT_CARD.name && acc.creditLimitPaise > 0L) {
                            val avail = (acc.creditLimitPaise + acc.currentBalancePaise).coerceAtLeast(0L)
                            Text(
                                "Limit: ${MoneyUtils.formatInr(acc.creditLimitPaise)} • Available: ${MoneyUtils.formatInr(avail)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Status: ${acc.reconciledStatus}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (acc.reconciledStatus == "MISMATCH") finColors.outflow else finColors.inflow
                            )
                            TextButton(onClick = { adjusting = acc }) { Text("Adjust Balance") }
                        }
                    }
                }
            }
        }
    }

    adjusting?.let { acc ->
        AdjustBalanceDialog(
            account = acc,
            onDismiss = { adjusting = null },
            onConfirm = { newRs, reason ->
                onAdjustBalance(acc, newRs, reason)
                adjusting = null
            }
        )
    }
}

@Composable
fun CashWalletScreen(
    accounts: List<FinancialAccount>,
    transactions: List<LedgerTransaction>,
    onAtmWithdraw: () -> Unit,
    onCashSpend: () -> Unit,
    onCreateCashWallet: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    val cashAccounts = remember(accounts) {
        accounts.filter { it.accountType == AccountType.CASH_WALLET.name }
    }
    val cashIds = remember(cashAccounts) { cashAccounts.map { it.id }.toSet() }
    val openingCash = cashAccounts.sumOf { it.openingBalancePaise }
    val currentCash = cashAccounts.sumOf { it.currentBalancePaise }
    val atmIn = transactions.filter {
        it.status == "POSTED" && it.transactionType == TransactionType.CASH_TRANSFER.name && it.destinationAccountId in cashIds
    }.sumOf { it.amountPaise }
    val cashSpent = transactions.filter {
        it.status == "POSTED" && (it.sourceAccountId in cashIds) && AccountingEngine.expenseImpactPaise(it) > 0L
    }.sumOf { it.amountPaise }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(title = "Cash Wallet", subtitle = "Opening + ATM Withdrawals − Cash Expenses = Closing Cash")
        }
        if (cashAccounts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = "No Cash Wallet configured",
                    description = "Add a Cash Wallet account to reconcile ATM withdrawals and cash spending separately from bank balances.",
                    actionLabel = "Add Cash Wallet",
                    onAction = onCreateCashWallet
                )
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard("Cash in Hand", currentCash, subtitle = "Opening ${MoneyUtils.formatCompactInr(openingCash)}", icon = Icons.Default.AccountBalanceWallet, accentColor = MaterialTheme.colorScheme.primary, testTag = "cash_hand_kpi", modifier = Modifier.weight(1f))
                    KpiCard("ATM Withdrawn", atmIn, subtitle = "Spent ${MoneyUtils.formatCompactInr(cashSpent)}", icon = Icons.Default.AccountBalance, accentColor = finColors.transfer, testTag = "cash_atm_kpi", modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onAtmWithdraw, modifier = Modifier.weight(1f)) { Text("+ ATM Withdrawal") }
                    OutlinedButton(onClick = onCashSpend, modifier = Modifier.weight(1f)) { Text("+ Cash Expense") }
                }
            }
            val cashTxs = transactions.filter { it.sourceAccountId in cashIds || it.destinationAccountId in cashIds }
            items(cashTxs, key = { it.id }) { tx ->
                TransactionRowCard(tx = tx, accounts = accounts, onClick = {})
            }
        }
    }
}
