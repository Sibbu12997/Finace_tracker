package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtils
import com.example.domain.AccountingEngine
import com.example.domain.DefaultCategories
import com.example.domain.FinancialAccount
import com.example.domain.GoalType
import com.example.domain.InterestType
import com.example.domain.LedgerTransaction
import com.example.domain.LoanAccount
import com.example.domain.LoanCategory
import com.example.domain.LoanDirection
import com.example.domain.LoanInstallment
import com.example.domain.MonthlyBudget
import com.example.domain.PaymentMethod
import com.example.domain.RecurringFrequency
import com.example.domain.RecurringRule
import com.example.domain.SavingsGoal
import com.example.domain.TransactionStatus
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InrAmountText
import com.example.ui.components.KpiCard
import com.example.ui.components.ProgressMeterCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalFinancialColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoansScreen(
    loans: List<LoanAccount>,
    installments: List<LoanInstallment>,
    accounts: List<FinancialAccount>,
    onCreateLoan: (
        loanName: String,
        counterparty: String,
        category: LoanCategory,
        direction: LoanDirection,
        principalRupees: String,
        annualRatePercent: String,
        interestType: InterestType,
        tenureMonthsStr: String,
        linkedAccountId: String,
        disburseToAccount: Boolean,
        notes: String
    ) -> Unit,
    onPayInstallment: (
        loan: LoanAccount,
        installment: LoanInstallment?,
        principalRupees: String,
        interestRupees: String,
        feeRupees: String,
        accountId: String,
        earlyClosure: Boolean
    ) -> Unit
) {
    val finColors = LocalFinancialColors.current
    var showCreate by remember { mutableStateOf(false) }
    var payDialogTarget by remember { mutableStateOf<Pair<LoanAccount, LoanInstallment?>?>(null) }

    val borrowed = loans.filter { it.direction == LoanDirection.BORROWED.name }
    val lent = loans.filter { it.direction == LoanDirection.LENT.name }
    val totalOutstanding = borrowed.filter { it.status == "ACTIVE" }.sumOf { it.outstandingPrincipalPaise }
    val totalInterestPaid = borrowed.sumOf { it.interestPaidPaise }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Loans & EMIs",
                subtitle = "Principal vs Interest split • Reducing, Flat & Interest-Free",
                actionLabel = "+ Add Loan",
                onAction = { showCreate = true }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Total Debt", totalOutstanding, subtitle = "${borrowed.count { it.status == "ACTIVE" }} active borrowed", icon = Icons.Default.Payments, accentColor = finColors.outflow, testTag = "loans_debt_kpi", modifier = Modifier.weight(1f))
                KpiCard("Interest Paid", totalInterestPaid, subtitle = "${lent.size} money-lent entries", icon = Icons.Default.Payments, accentColor = finColors.warning, testTag = "loans_interest_kpi", modifier = Modifier.weight(1f))
            }
        }

        if (loans.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Payments,
                    title = "No loans tracked",
                    description = "Add bank loans, personal/family loans, or money lent to track EMI schedules and principal paydown.",
                    actionLabel = "Add Loan",
                    onAction = { showCreate = true }
                )
            }
        } else {
            items(loans, key = { it.id }) { loan ->
                val nextInst = installments
                    .filter { it.loanId == loan.id && it.status == "UPCOMING" }
                    .minByOrNull { it.installmentNumber }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(loan.loanName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${loan.counterparty} • ${loan.direction} • ${loan.interestRateBps / 100.0}% (${loan.interestType.replace('_', ' ')})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                loan.status,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (loan.status == "CLOSED") finColors.inflow else finColors.warning
                            )
                        }
                        ProgressMeterCard(
                            title = "Principal Repaid",
                            subtitle = "EMI ${MoneyUtils.formatInr(loan.emiPaise)} • ${loan.remainingInstallments}/${loan.tenureMonths} left",
                            currentPaise = loan.principalPaidPaise,
                            targetPaise = loan.principalPaise,
                            accentColor = MaterialTheme.colorScheme.primary
                        )
                        if (loan.status == "ACTIVE") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { payDialogTarget = loan to nextInst },
                                    modifier = Modifier.weight(1f).testTag("pay_emi_${loan.id}")
                                ) {
                                    Text(if (nextInst != null) "Pay EMI #${nextInst.installmentNumber}" else "Pay Prepayment")
                                }
                                OutlinedButton(
                                    onClick = { payDialogTarget = loan to null },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Prepay / Close")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateLoanDialog(
            accounts = accounts,
            onDismiss = { showCreate = false },
            onCreate = onCreateLoan
        )
    }

    payDialogTarget?.let { (loan, inst) ->
        PayEmiDialog(
            loan = loan,
            installment = inst,
            accounts = accounts,
            onDismiss = { payDialogTarget = null },
            onPay = { p, i, f, accId, early ->
                onPayInstallment(loan, inst, p, i, f, accId, early)
                payDialogTarget = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateLoanDialog(
    accounts: List<FinancialAccount>,
    onDismiss: () -> Unit,
    onCreate: (String, String, LoanCategory, LoanDirection, String, String, InterestType, String, String, Boolean, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var counterparty by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(LoanCategory.BANK_LOAN) }
    var direction by remember { mutableStateOf(LoanDirection.BORROWED) }
    var principal by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("9.5") }
    var intType by remember { mutableStateOf(InterestType.REDUCING_BALANCE) }
    var tenure by remember { mutableStateOf("12") }
    var accountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
    var disburse by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var accMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Loan & EMI Schedule") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Loan Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = counterparty, onValueChange = { counterparty = it }, label = { Text("Bank / Person") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LoanDirection.entries.forEach { d ->
                        FilterChip(selected = direction == d, onClick = { direction = d }, label = { Text(d.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InterestType.entries.forEach { t ->
                        FilterChip(selected = intType == t, onClick = { intType = t }, label = { Text(t.label.substringBefore(' ')) })
                    }
                }
                OutlinedTextField(value = principal, onValueChange = { principal = it }, label = { Text("Principal (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Rate % p.a.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tenure, onValueChange = { tenure = it.filter(Char::isDigit) }, label = { Text("Months") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                ExposedDropdownMenuBox(expanded = accMenu, onExpandedChange = { accMenu = it }) {
                    val accName = accounts.firstOrNull { it.id == accountId }?.accountName ?: "Select Linked Account"
                    OutlinedTextField(value = accName, onValueChange = {}, readOnly = true, label = { Text("Linked Account") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(accMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                    ExposedDropdownMenu(expanded = accMenu, onDismissRequest = { accMenu = false }) {
                        accounts.forEach { a ->
                            DropdownMenuItem(text = { Text(a.accountName) }, onClick = { accountId = a.id; accMenu = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = disburse, onCheckedChange = { disburse = it })
                    Text("Credit principal disbursement into account", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(name, counterparty, category, direction, principal, rate, intType, tenure, accountId, disburse, notes)
                    onDismiss()
                },
                enabled = accountId.isNotBlank()
            ) { Text("Create Loan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayEmiDialog(
    loan: LoanAccount,
    installment: LoanInstallment?,
    accounts: List<FinancialAccount>,
    onDismiss: () -> Unit,
    onPay: (String, String, String, String, Boolean) -> Unit
) {
    val defaultP = installment?.principalPaise ?: loan.outstandingPrincipalPaise
    val defaultI = installment?.interestPaise ?: 0L
    var principal by remember { mutableStateOf(String.format(java.util.Locale.ENGLISH, "%.2f", defaultP / 100.0)) }
    var interest by remember { mutableStateOf(String.format(java.util.Locale.ENGLISH, "%.2f", defaultI / 100.0)) }
    var fee by remember { mutableStateOf("0") }
    var earlyClosure by remember { mutableStateOf(installment == null) }
    var accountId by remember { mutableStateOf(loan.linkedAccountId.ifBlank { accounts.firstOrNull()?.id.orEmpty() }) }
    var accMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pay ${loan.loanName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Outstanding Principal: ${MoneyUtils.formatInr(loan.outstandingPrincipalPaise)}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = principal, onValueChange = { principal = it }, label = { Text("Principal Portion (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = interest, onValueChange = { interest = it }, label = { Text("Interest Portion (₹ - counted as expense)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = fee, onValueChange = { fee = it }, label = { Text("Fee / Charges (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = accMenu, onExpandedChange = { accMenu = it }) {
                    val accName = accounts.firstOrNull { it.id == accountId }?.accountName ?: "Select Account"
                    OutlinedTextField(value = accName, onValueChange = {}, readOnly = true, label = { Text("Pay From") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(accMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                    ExposedDropdownMenu(expanded = accMenu, onDismissRequest = { accMenu = false }) {
                        accounts.forEach { a ->
                            DropdownMenuItem(text = { Text(a.accountName) }, onClick = { accountId = a.id; accMenu = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = earlyClosure, onCheckedChange = { earlyClosure = it })
                    Text("Mark as early loan closure", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onPay(principal, interest, fee, accountId, earlyClosure) }, enabled = accountId.isNotBlank()) {
                Text("Confirm Payment")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(
    budgets: List<MonthlyBudget>,
    transactions: List<LedgerTransaction>,
    onSaveBudget: (String, String, Boolean, String, Boolean) -> Unit
) {
    val finColors = LocalFinancialColors.current
    val currentMonth = MoneyUtils.currentMonthKey()
    val prevMonth = MoneyUtils.previousMonthKey(currentMonth)
    var showAdd by remember { mutableStateOf(false) }

    val monthBudgets = budgets.filter { it.monthKey == currentMonth }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Monthly Budgets",
                subtitle = MoneyUtils.formatMonthDisplay(currentMonth),
                actionLabel = "+ Set Budget",
                onAction = { showAdd = true }
            )
        }
        if (monthBudgets.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.PieChart,
                    title = "No monthly budgets configured",
                    description = "Set an overall spending cap or per-category budgets with optional rollover and automatic 80%/100% alerts.",
                    actionLabel = "Set First Budget",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(monthBudgets, key = { it.id }) { b ->
                val spent = transactions.filter {
                    it.monthKey == currentMonth && (b.overall || it.mainCategory.equals(b.category, ignoreCase = true))
                }.sumOf { AccountingEngine.expenseImpactPaise(it) }
                val prevSpent = transactions.filter {
                    it.monthKey == prevMonth && (b.overall || it.mainCategory.equals(b.category, ignoreCase = true))
                }.sumOf { AccountingEngine.expenseImpactPaise(it) }
                val cap = b.limitPaise + b.rolloverAmountPaise
                val color = when {
                    spent >= cap -> finColors.outflow
                    spent * 100 >= cap * 80 -> finColors.warning
                    else -> MaterialTheme.colorScheme.primary
                }
                ProgressMeterCard(
                    title = if (b.overall) "Overall Monthly Budget" else b.category,
                    subtitle = "Prev month spent: ${MoneyUtils.formatCompactInr(prevSpent)}${if (b.rolloverEnabled) " • Rollover ON" else ""}",
                    currentPaise = spent,
                    targetPaise = cap,
                    accentColor = color
                )
            }
        }
    }

    if (showAdd) {
        var isOverall by remember { mutableStateOf(false) }
        var category by remember { mutableStateOf("Groceries") }
        var limit by remember { mutableStateOf("") }
        var rollover by remember { mutableStateOf(false) }
        var catMenu by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Set Monthly Budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isOverall, onCheckedChange = { isOverall = it })
                        Text("Overall Monthly Cap")
                    }
                    if (!isOverall) {
                        ExposedDropdownMenuBox(expanded = catMenu, onExpandedChange = { catMenu = it }) {
                            OutlinedTextField(value = category, onValueChange = {}, readOnly = true, label = { Text("Category") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                            ExposedDropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                                DefaultCategories.EXPENSE.forEach { c ->
                                    DropdownMenuItem(text = { Text(c) }, onClick = { category = c; catMenu = false })
                                }
                            }
                        }
                    }
                    OutlinedTextField(value = limit, onValueChange = { limit = it }, label = { Text("Monthly Limit (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = rollover, onCheckedChange = { rollover = it })
                        Text("Enable unspent rollover")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveBudget(currentMonth, category, isOverall, limit, rollover)
                    showAdd = false
                }) { Text("Save Budget") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringPaymentsScreen(
    rules: List<RecurringRule>,
    transactions: List<LedgerTransaction>,
    accounts: List<FinancialAccount>,
    onSaveRule: (String, String, RecurringFrequency, String, PaymentMethod, String, Long) -> Unit,
    onToggleActive: (RecurringRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    onCheckDueDrafts: () -> Unit,
    onConfirmDraft: (LedgerTransaction) -> Unit
) {
    val finColors = LocalFinancialColors.current
    var showAdd by remember { mutableStateOf(false) }
    val pendingDrafts = transactions.filter { it.status == TransactionStatus.DRAFT.name }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Recurring Bills & Subscriptions",
                subtitle = "Generates drafts for explicit payment confirmation",
                actionLabel = "+ Add Bill",
                onAction = { showAdd = true }
            )
        }
        item {
            OutlinedButton(
                onClick = onCheckDueDrafts,
                modifier = Modifier.fillMaxWidth().testTag("check_due_drafts_button")
            ) {
                Text("Check Due Schedules & Generate Drafts")
            }
        }
        if (pendingDrafts.isNotEmpty()) {
            item {
                Text("Pending Draft Confirmations (${pendingDrafts.size})", style = MaterialTheme.typography.titleMedium, color = finColors.warning)
            }
            items(pendingDrafts, key = { it.id }) { draft ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(draft.merchant.ifBlank { draft.description }, style = MaterialTheme.typography.titleSmall)
                            Text("${MoneyUtils.formatInr(draft.amountPaise)} • Due ${draft.dateLabel}", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { onConfirmDraft(draft) }) { Text("Confirm Paid") }
                    }
                }
            }
        }

        if (rules.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.EventRepeat,
                    title = "No recurring bills yet",
                    description = "Schedule rent, electricity, internet, insurance, SIPs, and OTT subscriptions.",
                    actionLabel = "Add Recurring Bill",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(rules, key = { it.id }) { rule ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${MoneyUtils.formatInr(rule.amountPaise)} • ${rule.frequency} • Next: ${MoneyUtils.formatDateDdMmmYyyy(rule.nextDueEpochMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { onDeleteRule(rule.id) }) { Text("Delete") }
                        }
                        Switch(checked = rule.active, onCheckedChange = { onToggleActive(rule) })
                    }
                }
            }
        }
    }

    if (showAdd) {
        var title by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var freq by remember { mutableStateOf(RecurringFrequency.MONTHLY) }
        var category by remember { mutableStateOf("Subscriptions") }
        var accId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
        var accMenu by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add Recurring Payment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title (e.g., Home Rent / JioFiber)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecurringFrequency.entries.forEach { f ->
                            FilterChip(selected = freq == f, onClick = { freq = f }, label = { Text(f.label) })
                        }
                    }
                    ExposedDropdownMenuBox(expanded = accMenu, onExpandedChange = { accMenu = it }) {
                        val accName = accounts.firstOrNull { it.id == accId }?.accountName ?: "Select Account"
                        OutlinedTextField(value = accName, onValueChange = {}, readOnly = true, label = { Text("Account") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(accMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                        ExposedDropdownMenu(expanded = accMenu, onDismissRequest = { accMenu = false }) {
                            accounts.forEach { a ->
                                DropdownMenuItem(text = { Text(a.accountName) }, onClick = { accId = a.id; accMenu = false })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveRule(title, amount, freq, category, PaymentMethod.UPI, accId, 3L)
                    showAdd = false
                }, enabled = accId.isNotBlank()) { Text("Save Rule") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsGoalsScreen(
    goals: List<SavingsGoal>,
    accounts: List<FinancialAccount>,
    onCreateGoal: (String, GoalType, String, String) -> Unit,
    onAllocateToGoal: () -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Savings Goals & Funds",
                subtitle = "Tracked separately from operational spending",
                actionLabel = "+ New Goal",
                onAction = { showAdd = true }
            )
        }
        if (goals.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Savings,
                    title = "No savings goals yet",
                    description = "Track your Emergency Fund, Marriage Fund, Home Improvement, or Travel savings.",
                    actionLabel = "Create Goal",
                    onAction = { showAdd = true }
                )
            }
        } else {
            item {
                Button(onClick = onAllocateToGoal, modifier = Modifier.fillMaxWidth()) {
                    Text("Allocate Funds to Goal")
                }
            }
            items(goals, key = { it.id }) { g ->
                val remaining = (g.targetPaise - g.allocatedPaise).coerceAtLeast(0L)
                ProgressMeterCard(
                    title = g.goalName,
                    subtitle = "${g.goalType.replace('_', ' ')} • Remaining ${MoneyUtils.formatInr(remaining)}",
                    currentPaise = g.allocatedPaise,
                    targetPaise = g.targetPaise,
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var target by remember { mutableStateOf("") }
        var goalType by remember { mutableStateOf(GoalType.EMERGENCY_FUND) }
        var accId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
        var typeMenu by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Create Savings Goal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Goal Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Target Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    ExposedDropdownMenuBox(expanded = typeMenu, onExpandedChange = { typeMenu = it }) {
                        OutlinedTextField(value = goalType.label, onValueChange = {}, readOnly = true, label = { Text("Goal Category") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                        ExposedDropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                            GoalType.entries.forEach { t ->
                                DropdownMenuItem(text = { Text(t.label) }, onClick = { goalType = t; typeMenu = false })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateGoal(name, goalType, target, accId)
                    showAdd = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}
