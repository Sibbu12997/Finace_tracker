package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtils
import com.example.domain.AccountingEngine
import com.example.domain.BankTemplate
import com.example.domain.FinancialAccount
import com.example.domain.LedgerTransaction
import com.example.domain.LoanAccount
import com.example.domain.PaymentMethod
import com.example.domain.SavingsGoal
import com.example.domain.StatementImportBatch
import com.example.domain.StatementReviewRow
import com.example.domain.TransactionType
import com.example.domain.UpiApp
import com.example.ui.DashboardSummary
import com.example.ui.components.BreakdownSlice
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InrAmountText
import com.example.ui.components.KpiCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalFinancialColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementImportScreen(
    accounts: List<FinancialAccount>,
    batches: List<StatementImportBatch>,
    selectedImportId: String,
    reviewRows: List<StatementReviewRow>,
    aiConsentDefault: Boolean,
    onSelectBatch: (String) -> Unit,
    onUploadStatement: (
        uri: Uri,
        fileName: String,
        bankTemplate: BankTemplate,
        accountId: String,
        periodLabel: String,
        pdfPassword: String?,
        useAiWithConsent: Boolean
    ) -> Unit,
    onApproveRow: (
        row: StatementReviewRow,
        type: TransactionType,
        category: String,
        merchant: String,
        method: PaymentMethod,
        destinationAccountId: String,
        saveRule: Boolean
    ) -> Unit,
    onSetRowStatus: (StatementReviewRow, String) -> Unit
) {
    val context = LocalContext.current
    val finColors = LocalFinancialColors.current
    var bankTemplate by remember { mutableStateOf(BankTemplate.HDFC) }
    var selectedAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
    var periodLabel by remember { mutableStateOf(MoneyUtils.formatMonthDisplay(MoneyUtils.currentMonthKey())) }
    var pdfPassword by remember { mutableStateOf("") }
    var useAi by remember(aiConsentDefault) { mutableStateOf(aiConsentDefault) }
    var bankMenu by remember { mutableStateOf(false) }
    var accMenu by remember { mutableStateOf(false) }
    var editingRow by remember { mutableStateOf<StatementReviewRow?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && selectedAccountId.isNotBlank()) {
            val fileName = resolveFileName(context, uri)
            onUploadStatement(
                uri,
                fileName,
                bankTemplate,
                selectedAccountId,
                periodLabel,
                pdfPassword.takeIf { it.isNotBlank() },
                useAi
            )
            pdfPassword = ""
        }
    }

    val activeBatch = batches.firstOrNull { it.id == selectedImportId } ?: batches.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Bank Statement Import & Review",
                subtitle = "PDF, CSV, XLSX • Safe Audit & 95% Deterministic Auto-Approval"
            )
        }

        if (accounts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Description,
                    title = "Add a Bank Account First",
                    description = "Create at least one bank or credit card account before importing a statement."
                )
            }
        } else {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExposedDropdownMenuBox(expanded = bankMenu, onExpandedChange = { bankMenu = it }) {
                            OutlinedTextField(
                                value = bankTemplate.displayName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Indian Bank Format") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(bankMenu) },
                                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = bankMenu, onDismissRequest = { bankMenu = false }) {
                                BankTemplate.entries.forEach { t ->
                                    DropdownMenuItem(text = { Text(t.displayName) }, onClick = { bankTemplate = t; bankMenu = false })
                                }
                            }
                        }

                        ExposedDropdownMenuBox(expanded = accMenu, onExpandedChange = { accMenu = it }) {
                            val accName = accounts.firstOrNull { it.id == selectedAccountId }?.accountName ?: "Select Account"
                            OutlinedTextField(
                                value = accName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Target Account") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(accMenu) },
                                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = accMenu, onDismissRequest = { accMenu = false }) {
                                accounts.forEach { a ->
                                    DropdownMenuItem(text = { Text("${a.accountName} (${a.bankName})") }, onClick = { selectedAccountId = a.id; accMenu = false })
                                }
                            }
                        }

                        OutlinedTextField(
                            value = periodLabel,
                            onValueChange = { periodLabel = it },
                            label = { Text("Statement Period Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = pdfPassword,
                            onValueChange = { pdfPassword = it },
                            label = { Text("PDF Password (optional, memory-only, never stored)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = useAi, onCheckedChange = { useAi = it })
                            Text(
                                "Allow Gemini AI assistance on ambiguous rows only (explicit user consent)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Button(
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "text/csv",
                                        "text/comma-separated-values",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "application/pdf",
                                        "*/*"
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth().testTag("pick_statement_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = "Select Statement")
                            Text(" Select Statement File (CSV / XLSX / PDF)")
                        }
                    }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Privacy & Storage Disclosure: Original PDF/CSV/XLSX files stay on your device and are NOT uploaded to Cloud Storage. Extracted raw rows, review items, and auditable double-entry postings (including >= 95% auto-approvals with reversal support) are saved to Cloud Firestore only after server confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (batches.isNotEmpty()) {
            item {
                Text("Import History", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    batches.sortedByDescending { it.createdAt?.seconds ?: 0L }.forEach { batch ->
                        FilterChip(
                            selected = batch.id == activeBatch?.id,
                            onClick = { onSelectBatch(batch.id) },
                            label = { Text("${batch.fileName} (${batch.reviewRequiredCount} review)") }
                        )
                    }
                }
            }
        }

        activeBatch?.let { batch ->
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (batch.balanceMismatch) finColors.outflow.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, if (batch.balanceMismatch) finColors.outflow else finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (batch.balanceMismatch) {
                                Icon(Icons.Default.Warning, contentDescription = "Mismatch", tint = finColors.outflow)
                            }
                            Text(
                                "${batch.fileName} • ${batch.extractionStatus}",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            "Opening: ${MoneyUtils.formatInr(batch.openingBalancePaise)}  •  Credits: ${MoneyUtils.formatInr(batch.creditsTotalPaise)}  •  Debits: ${MoneyUtils.formatInr(batch.debitsTotalPaise)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Statement Closing: ${MoneyUtils.formatInr(batch.statementClosingPaise)}  •  Calculated: ${MoneyUtils.formatInr(batch.calculatedClosingPaise)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Auto-Approved: ${batch.autoApprovedCount}  •  Needs Review: ${batch.reviewRequiredCount}  •  Duplicates: ${batch.duplicateCount}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (batch.errorSummary.isNotBlank()) {
                            Text(batch.errorSummary, style = MaterialTheme.typography.bodySmall, color = finColors.outflow)
                        }
                    }
                }
            }
        }

        val queueRows = reviewRows.filter { it.reviewStatus in setOf("NEEDS_REVIEW", "DUPLICATE") }
        val auditRows = reviewRows.filter { it.reviewStatus in setOf("AUTO_APPROVED", "APPROVED") }

        if (queueRows.isNotEmpty()) {
            item {
                SectionHeader(title = "Review Queue (${queueRows.size})", subtitle = "Tap any row to edit, recategorize, link transfer, or reject")
            }
            items(queueRows, key = { it.id }) { row ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (row.reviewStatus == "DUPLICATE") finColors.warning else finColors.border),
                    modifier = Modifier.fillMaxWidth().clickable { editingRow = row }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${row.rawDate} • ${row.suggestedMerchant}", style = MaterialTheme.typography.titleSmall)
                            InrAmountText(
                                paise = row.amountPaise,
                                color = if (row.direction == "CREDIT") finColors.inflow else finColors.outflow,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(row.rawNarration, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${row.reviewStatus} (${row.classificationConfidence}%) • Suggested: ${row.suggestedType} -> ${row.suggestedCategory}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (row.classificationReason.isNotBlank()) {
                            Text(row.classificationReason, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (auditRows.isNotEmpty()) {
            item {
                SectionHeader(title = "Auto-Approved & Approved Audit (${auditRows.size})")
            }
            items(auditRows, key = { it.id }) { row ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${row.rawDate} • ${row.suggestedMerchant}", style = MaterialTheme.typography.titleSmall)
                            Text("${row.suggestedCategory} • ${row.reviewStatus}", style = MaterialTheme.typography.bodySmall)
                        }
                        InrAmountText(paise = row.amountPaise, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }

    editingRow?.let { row ->
        ReviewRowDialog(
            row = row,
            accounts = accounts,
            onDismiss = { editingRow = null },
            onApprove = { t, c, m, pm, dst, saveRule ->
                onApproveRow(row, t, c, m, pm, dst, saveRule)
                editingRow = null
            },
            onStatusChange = { status ->
                onSetRowStatus(row, status)
                editingRow = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewRowDialog(
    row: StatementReviewRow,
    accounts: List<FinancialAccount>,
    onDismiss: () -> Unit,
    onApprove: (TransactionType, String, String, PaymentMethod, String, Boolean) -> Unit,
    onStatusChange: (String) -> Unit
) {
    var txType by remember { mutableStateOf(MoneyUtils.safeEnum(row.suggestedType, TransactionType.EXPENSE)) }
    var category by remember { mutableStateOf(row.suggestedCategory) }
    var merchant by remember { mutableStateOf(row.suggestedMerchant) }
    var method by remember { mutableStateOf(MoneyUtils.safeEnum(row.suggestedPaymentMethod, PaymentMethod.BANK_TRANSFER)) }
    var destId by remember { mutableStateOf(accounts.firstOrNull { it.id != row.assignedAccountId }?.id.orEmpty()) }
    var saveRule by remember { mutableStateOf(true) }
    var typeMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review Statement Row") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${row.rawDate} • ${MoneyUtils.formatInr(row.amountPaise)} (${row.direction})", style = MaterialTheme.typography.titleSmall)
                Text(row.rawNarration, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ExposedDropdownMenuBox(expanded = typeMenu, onExpandedChange = { typeMenu = it }) {
                    OutlinedTextField(value = txType.label, onValueChange = {}, readOnly = true, label = { Text("Transaction Type") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                    ExposedDropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        TransactionType.entries.forEach { t ->
                            DropdownMenuItem(text = { Text(t.label) }, onClick = { txType = t; typeMenu = false })
                        }
                    }
                }
                OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = saveRule, onCheckedChange = { saveRule = it })
                    Text("Learn merchant rule for future imports", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onStatusChange("EXCLUDED") }) { Text("Exclude") }
                OutlinedButton(onClick = { onStatusChange("REJECTED") }) { Text("Reject") }
                Button(onClick = {
                    val dst = if (txType in setOf(TransactionType.BANK_TRANSFER, TransactionType.CASH_TRANSFER, TransactionType.CREDIT_CARD_SETTLEMENT)) destId else ""
                    onApprove(txType, category, merchant, method, dst, saveRule)
                }) { Text("Approve & Post") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private fun resolveFileName(context: android.content.Context, uri: Uri): String {
    var name = "statement.csv"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) {
            name = cursor.getString(idx) ?: name
        }
    }
    return name
}

@Composable
fun ReportsScreen(
    summary: DashboardSummary,
    accounts: List<FinancialAccount>,
    allTransactions: List<LedgerTransaction>,
    loans: List<LoanAccount>,
    goals: List<SavingsGoal>,
    batches: List<StatementImportBatch>,
    onExport: (Uri, String, String) -> Unit
) {
    val finColors = LocalFinancialColors.current
    val reportNames = listOf(
        "Monthly Summary",
        "Annual FY (Apr–Mar)",
        "Category Spending",
        "Merchant Spending",
        "Salary Breakdown",
        "Cash Flow Statement",
        "Account Summary",
        "Cash vs UPI vs Card",
        "UPI App Usage",
        "Credit Card Spend",
        "Loan Amortization",
        "Savings Goal Progress",
        "Statement Audit"
    )
    var selectedReport by remember { mutableStateOf(reportNames.first()) }

    val pdfExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) onExport(uri, "PDF", selectedReport)
    }
    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) onExport(uri, "CSV", selectedReport)
    }
    val xlsxExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) onExport(uri, "XLSX", selectedReport)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(title = "Reports & Analytics", subtitle = MoneyUtils.financialYearLabel())
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                reportNames.forEach { name ->
                    FilterChip(selected = selectedReport == name, onClick = { selectedReport = name }, label = { Text(name) })
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { pdfExporter.launch("shivam_ledger_report.pdf") }, modifier = Modifier.weight(1f).testTag("export_pdf_button")) {
                    Icon(Icons.Default.Download, contentDescription = "PDF")
                    Text(" PDF")
                }
                OutlinedButton(onClick = { csvExporter.launch("shivam_ledger_report.csv") }, modifier = Modifier.weight(1f)) {
                    Text("CSV")
                }
                OutlinedButton(onClick = { xlsxExporter.launch("shivam_ledger_report.xlsx") }, modifier = Modifier.weight(1f)) {
                    Text("XLSX")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Period Income", summary.totalIncomePaise, subtitle = "True income", icon = Icons.Default.Assessment, accentColor = finColors.inflow, testTag = "rep_inc", modifier = Modifier.weight(1f))
                KpiCard("Period Expense", summary.totalExpensePaise, subtitle = "True spend", icon = Icons.Default.Assessment, accentColor = finColors.outflow, testTag = "rep_exp", modifier = Modifier.weight(1f))
            }
        }

        item {
            val slices = when (selectedReport) {
                "Merchant Spending" -> summary.filteredTransactions
                    .mapNotNull { tx ->
                        val amt = AccountingEngine.expenseImpactPaise(tx)
                        if (amt > 0L) tx.merchant.ifBlank { "Merchant" } to amt else null
                    }.groupBy { it.first }.map { (k, v) -> BreakdownSlice(k, v.sumOf { it.second }) }
                "UPI App Usage" -> summary.filteredTransactions
                    .filter { it.paymentMethod == PaymentMethod.UPI.name && AccountingEngine.expenseImpactPaise(it) > 0L }
                    .groupBy { UpiApp.entries.firstOrNull { u -> u.name == it.upiApp }?.label ?: it.upiApp }
                    .map { (k, v) -> BreakdownSlice(k, v.sumOf { AccountingEngine.expenseImpactPaise(it) }) }
                "Cash vs UPI vs Card" -> summary.filteredTransactions
                    .filter { AccountingEngine.expenseImpactPaise(it) > 0L }
                    .groupBy { it.paymentMethod }
                    .map { (k, v) -> BreakdownSlice(k, v.sumOf { AccountingEngine.expenseImpactPaise(it) }) }
                else -> summary.filteredTransactions
                    .mapNotNull { tx ->
                        val amt = AccountingEngine.expenseImpactPaise(tx)
                        if (amt > 0L) tx.mainCategory to amt else null
                    }.groupBy { it.first }.map { (k, v) -> BreakdownSlice(k, v.sumOf { it.second }) }
            }.sortedByDescending { it.amountPaise }

            CategoryDonutChart(title = selectedReport, slices = slices)
        }

        if (selectedReport == "Statement Audit" && batches.isNotEmpty()) {
            items(batches, key = { it.id }) { b ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "${b.fileName}: Auto=${b.autoApprovedCount}, Review=${b.reviewRequiredCount}, Mismatch=${b.balanceMismatch}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}
