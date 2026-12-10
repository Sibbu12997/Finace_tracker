package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtils
import com.example.domain.AccountType
import com.example.domain.CategoryRule
import com.example.domain.DefaultCategories
import com.example.domain.FinancialAccount
import com.example.domain.PaymentMethod
import com.example.domain.SavingsGoal
import com.example.domain.TransactionType
import com.example.domain.UpiApp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAccountDialog(
    onDismiss: () -> Unit,
    onCreate: (
        accountName: String,
        bankName: String,
        accountType: AccountType,
        lastFourDigits: String,
        openingRupees: String,
        creditLimitRupees: String
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var bankName by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.SAVINGS) }
    var lastFour by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf("0") }
    var limit by remember { mutableStateOf("") }
    var typeExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Financial Account") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Account Name (e.g., HDFC Salary)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_name_input")
                )
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it },
                    label = { Text("Bank / Institution (e.g., HDFC / Cash)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("bank_name_input")
                )
                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { typeExpanded = it }
                ) {
                    OutlinedTextField(
                        value = type.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Account Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        AccountType.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    type = option
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = lastFour,
                    onValueChange = { lastFour = it.filter(Char::isDigit).take(4) },
                    label = { Text("Last 4 Digits (masked display)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = opening,
                    onValueChange = { opening = it },
                    label = { Text(if (type == AccountType.CREDIT_CARD) "Initial Balance (₹, negative if due)" else "Opening Balance (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("opening_balance_input")
                )
                if (type == AccountType.CREDIT_CARD) {
                    OutlinedTextField(
                        value = limit,
                        onValueChange = { limit = it },
                        label = { Text("Credit Limit (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(name, bankName, type, lastFour, opening, limit)
                    onDismiss()
                },
                modifier = Modifier.testTag("save_account_button")
            ) {
                Text("Save Account")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTransactionDialog(
    initialType: TransactionType = TransactionType.EXPENSE,
    accounts: List<FinancialAccount>,
    customCategories: List<CategoryRule>,
    goals: List<SavingsGoal>,
    onDismiss: () -> Unit,
    onSubmit: (
        rupeesInput: String,
        type: TransactionType,
        category: String,
        subcategory: String,
        paymentMethod: PaymentMethod,
        upiApp: UpiApp,
        sourceAccountId: String,
        destinationAccountId: String,
        merchant: String,
        description: String,
        notes: String,
        referenceNumber: String,
        linkedGoalId: String,
        salaryBasic: String,
        salaryAllowances: String,
        salaryDeductions: String
    ) -> Unit
) {
    var txType by remember { mutableStateOf(initialType) }
    var amount by remember { mutableStateOf("") }
    val allExpenseCats = remember(customCategories) {
        (DefaultCategories.EXPENSE + customCategories.filter { it.kind == "EXPENSE" }.map { it.mainCategory }).distinct()
    }
    val allIncomeCats = remember(customCategories) {
        (DefaultCategories.INCOME + customCategories.filter { it.kind == "INCOME" }.map { it.mainCategory }).distinct()
    }
    var category by remember(txType) {
        mutableStateOf(
            when (txType) {
                TransactionType.INCOME -> "Salary"
                TransactionType.CASH_TRANSFER -> "Cash Withdrawal"
                TransactionType.BANK_TRANSFER -> "Internal Transfer"
                TransactionType.CREDIT_CARD_SETTLEMENT -> "Credit Card Settlement"
                TransactionType.SAVINGS_ALLOCATION -> "Savings Goal"
                TransactionType.REFUND -> "Refund"
                else -> "Groceries"
            }
        )
    }
    var customCategory by remember { mutableStateOf("") }
    var subcategory by remember { mutableStateOf("") }
    var method by remember {
        mutableStateOf(
            if (initialType == TransactionType.CASH_TRANSFER) PaymentMethod.DEBIT_CARD else PaymentMethod.UPI
        )
    }
    var upiApp by remember { mutableStateOf(UpiApp.GOOGLE_PAY) }
    var sourceAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
    var destAccountId by remember(accounts) {
        mutableStateOf(accounts.drop(1).firstOrNull()?.id.orEmpty())
    }
    var linkedGoalId by remember(goals) { mutableStateOf(goals.firstOrNull()?.id.orEmpty()) }
    var merchant by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var refNo by remember { mutableStateOf("") }
    var salaryBasic by remember { mutableStateOf("") }
    var salaryAllowances by remember { mutableStateOf("") }
    var salaryDeductions by remember { mutableStateOf("") }

    var typeMenu by remember { mutableStateOf(false) }
    var catMenu by remember { mutableStateOf(false) }
    var methodMenu by remember { mutableStateOf(false) }
    var srcMenu by remember { mutableStateOf(false) }
    var dstMenu by remember { mutableStateOf(false) }
    var goalMenu by remember { mutableStateOf(false) }

    val needsDestination = txType in setOf(
        TransactionType.BANK_TRANSFER,
        TransactionType.CASH_TRANSFER,
        TransactionType.CREDIT_CARD_SETTLEMENT
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Entry") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExposedDropdownMenuBox(expanded = typeMenu, onExpandedChange = { typeMenu = it }) {
                    OutlinedTextField(
                        value = txType.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Transaction Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeMenu) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        listOf(
                            TransactionType.EXPENSE,
                            TransactionType.INCOME,
                            TransactionType.BANK_TRANSFER,
                            TransactionType.CASH_TRANSFER,
                            TransactionType.CREDIT_CARD_PURCHASE,
                            TransactionType.CREDIT_CARD_SETTLEMENT,
                            TransactionType.SAVINGS_ALLOCATION,
                            TransactionType.REFUND
                        ).forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.label) },
                                onClick = {
                                    txType = opt
                                    typeMenu = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (₹ INR)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tx_amount_input")
                )

                val catList = if (txType == TransactionType.INCOME) allIncomeCats else allExpenseCats
                ExposedDropdownMenuBox(expanded = catMenu, onExpandedChange = { catMenu = it }) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catMenu) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                        catList.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = {
                                    category = cat
                                    catMenu = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customCategory,
                    onValueChange = { customCategory = it },
                    label = { Text("Or Custom Category (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                ExposedDropdownMenuBox(expanded = srcMenu, onExpandedChange = { srcMenu = it }) {
                    val srcLabel = accounts.firstOrNull { it.id == sourceAccountId }
                        ?.let { "${it.accountName} (${MoneyUtils.formatCompactInr(it.currentBalancePaise)})" }
                        ?: "Select Account"
                    OutlinedTextField(
                        value = srcLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (txType == TransactionType.INCOME) "Credit To Account" else "Source Account") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(srcMenu) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = srcMenu, onDismissRequest = { srcMenu = false }) {
                        accounts.forEach { acc ->
                            DropdownMenuItem(
                                text = { Text("${acc.accountName} (${acc.bankName})") },
                                onClick = {
                                    sourceAccountId = acc.id
                                    srcMenu = false
                                }
                            )
                        }
                    }
                }

                if (needsDestination) {
                    ExposedDropdownMenuBox(expanded = dstMenu, onExpandedChange = { dstMenu = it }) {
                        val dstLabel = accounts.firstOrNull { it.id == destAccountId }
                            ?.accountName ?: "Select Destination Account"
                        OutlinedTextField(
                            value = dstLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Destination Account") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(dstMenu) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = dstMenu, onDismissRequest = { dstMenu = false }) {
                            accounts.filter { it.id != sourceAccountId }.forEach { acc ->
                                DropdownMenuItem(
                                    text = { Text("${acc.accountName} (${acc.bankName})") },
                                    onClick = {
                                        destAccountId = acc.id
                                        dstMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (txType == TransactionType.SAVINGS_ALLOCATION && goals.isNotEmpty()) {
                    ExposedDropdownMenuBox(expanded = goalMenu, onExpandedChange = { goalMenu = it }) {
                        val gName = goals.firstOrNull { it.id == linkedGoalId }?.goalName ?: "Select Savings Goal"
                        OutlinedTextField(
                            value = gName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Savings Goal") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(goalMenu) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = goalMenu, onDismissRequest = { goalMenu = false }) {
                            goals.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text(g.goalName) },
                                    onClick = {
                                        linkedGoalId = g.id
                                        goalMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = methodMenu, onExpandedChange = { methodMenu = it }) {
                    OutlinedTextField(
                        value = method.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Payment Method") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(methodMenu) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = methodMenu, onDismissRequest = { methodMenu = false }) {
                        PaymentMethod.entries.forEach { pm ->
                            DropdownMenuItem(
                                text = { Text(pm.label) },
                                onClick = {
                                    method = pm
                                    methodMenu = false
                                }
                            )
                        }
                    }
                }

                if (method == PaymentMethod.UPI) {
                    Text("UPI App", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(UpiApp.GOOGLE_PAY, UpiApp.PHONEPE, UpiApp.PAYTM, UpiApp.BHIM).forEach { app ->
                            FilterChip(
                                selected = upiApp == app,
                                onClick = { upiApp = app },
                                label = { Text(app.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                if (txType == TransactionType.INCOME && category.equals("Salary", ignoreCase = true)) {
                    OutlinedTextField(
                        value = salaryBasic,
                        onValueChange = { salaryBasic = it },
                        label = { Text("Basic Pay (₹ optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = salaryAllowances,
                            onValueChange = { salaryAllowances = it },
                            label = { Text("Allowances (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = salaryDeductions,
                            onValueChange = { salaryDeductions = it },
                            label = { Text("Deductions (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text(if (txType == TransactionType.INCOME) "Employer / Payer" else "Merchant / Payee") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tx_merchant_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description / Notes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = refNo,
                    onValueChange = { refNo = it },
                    label = { Text("UPI / Bank Reference No. (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosenCat = customCategory.trim().ifBlank { category }
                    onSubmit(
                        amount,
                        txType,
                        chosenCat,
                        subcategory,
                        method,
                        if (method == PaymentMethod.UPI) upiApp else UpiApp.NONE,
                        sourceAccountId,
                        destAccountId,
                        merchant,
                        description,
                        notes,
                        refNo,
                        linkedGoalId,
                        salaryBasic,
                        salaryAllowances,
                        salaryDeductions
                    )
                    onDismiss()
                },
                enabled = sourceAccountId.isNotBlank(),
                modifier = Modifier.testTag("submit_tx_button")
            ) {
                Text("Post Entry")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AdjustBalanceDialog(
    account: FinancialAccount,
    onDismiss: () -> Unit,
    onConfirm: (newRupees: String, reason: String) -> Unit
) {
    var balanceStr by remember {
        mutableStateOf(String.format(java.util.Locale.ENGLISH, "%.2f", account.currentBalancePaise / 100.0))
    }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust ${account.accountName} Balance") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Current ledger balance: ${MoneyUtils.formatInr(account.currentBalancePaise)}. Adjustments record a double-entry audit journal entry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = balanceStr,
                    onValueChange = { balanceStr = it },
                    label = { Text("Actual Verified Balance (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Audit Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(balanceStr, reason)
                onDismiss()
            }) { Text("Record Adjustment") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
