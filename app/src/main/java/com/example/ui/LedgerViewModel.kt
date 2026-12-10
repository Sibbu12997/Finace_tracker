package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.MoneyUtils
import com.example.core.ReminderScheduler
import com.example.data.FinanceRepository
import com.example.data.StatementImportRepository
import com.example.data.WorkspaceRepository
import com.example.domain.AccountType
import com.example.domain.AccountingEngine
import com.example.domain.AppNotification
import com.example.domain.AuditLog
import com.example.domain.BankTemplate
import com.example.domain.CategoryRule
import com.example.domain.EmailQueueItem
import com.example.domain.ExportEngine
import com.example.domain.FinancialAccount
import com.example.domain.GoalType
import com.example.domain.InterestType
import com.example.domain.JournalEntry
import com.example.domain.LedgerTransaction
import com.example.domain.LoanAccount
import com.example.domain.LoanCategory
import com.example.domain.LoanDirection
import com.example.domain.LoanInstallment
import com.example.domain.MonthlyBudget
import com.example.domain.PaymentMethod
import com.example.domain.ReconciliationRun
import com.example.domain.RecurringFrequency
import com.example.domain.RecurringRule
import com.example.domain.SavingsGoal
import com.example.domain.StatementImportBatch
import com.example.domain.StatementParserEngine
import com.example.domain.StatementRawRow
import com.example.domain.StatementReviewRow
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.UpiApp
import com.example.domain.UserProfile
import com.example.domain.Workspace
import com.example.domain.WorkspaceMember
import com.example.domain.WorkspaceRole
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PeriodFilter(val label: String) {
    CURRENT_MONTH("Current Month"),
    PREVIOUS_MONTH("Previous Month"),
    SELECT_MONTH("Select Month"),
    FINANCIAL_YEAR("Financial Year (Apr–Mar)"),
    CUSTOM_RANGE("Custom Range")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class DashboardFilterState(
    val periodFilter: PeriodFilter = PeriodFilter.CURRENT_MONTH,
    val selectedMonthKey: String = MoneyUtils.currentMonthKey(),
    val customStartMs: Long = MoneyUtils.monthBounds(MoneyUtils.currentMonthKey()).first,
    val customEndMs: Long = MoneyUtils.monthBounds(MoneyUtils.currentMonthKey()).second,
    val selectedAccountId: String? = null
)

data class DashboardSummary(
    val totalIncomePaise: Long = 0L,
    val totalExpensePaise: Long = 0L,
    val netCashFlowPaise: Long = 0L,
    val monthlySavingsPaise: Long = 0L,
    val totalBankBalancePaise: Long = 0L,
    val totalCashBalancePaise: Long = 0L,
    val totalOutstandingDebtPaise: Long = 0L,
    val availableCreditCardPaise: Long = 0L,
    val remainingBudgetPaise: Long? = null,
    val upcomingEmisCount: Int = 0,
    val upcomingBillsCount: Int = 0,
    val filteredTransactions: List<LedgerTransaction> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModel(
    private val workspaceRepo: WorkspaceRepository,
    private val financeRepo: FinanceRepository,
    private val statementRepo: StatementImportRepository,
    val currentUserId: String
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _selectedWorkspaceId = MutableStateFlow(currentUserId)
    val selectedWorkspaceId: StateFlow<String> = _selectedWorkspaceId.asStateFlow()

    private val _selectedImportId = MutableStateFlow("")
    val selectedImportId: StateFlow<String> = _selectedImportId.asStateFlow()

    private val _filterState = MutableStateFlow(DashboardFilterState())
    val filterState: StateFlow<DashboardFilterState> = _filterState.asStateFlow()

    init {
        viewModelScope.launch {
            val res = workspaceRepo.ensureUserAndPersonalWorkspace()
            if (res.isFailure) {
                _errorMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Workspace initialization failed."
            }
        }
    }

    private fun <T> Flow<T>.toSafeUiState(tag: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w("LedgerVM", "Error in $tag", root)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load $tag"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private fun <T> Flow<List<T>>.toSafeListState(tag: String): StateFlow<List<T>> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w("LedgerVM", "Error in $tag", firestoreError ?: error)
            _errorMessage.value = (firestoreError ?: error).localizedMessage
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val userProfile: StateFlow<UiState<UserProfile?>> =
        workspaceRepo.observeUserProfile(currentUserId).toSafeUiState("profile")

    val workspaces: StateFlow<List<Workspace>> =
        workspaceRepo.observeWorkspaces(currentUserId).toSafeListState("workspaces")

    val activeWorkspace: StateFlow<Workspace?> = combine(workspaces, _selectedWorkspaceId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val members: StateFlow<List<WorkspaceMember>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> workspaceRepo.observeMembers(wsId, currentUserId) }
        .toSafeListState("members")

    val accounts: StateFlow<List<FinancialAccount>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeAccounts(wsId, currentUserId) }
        .toSafeListState("accounts")

    val categories: StateFlow<List<CategoryRule>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeCategories(wsId, currentUserId) }
        .toSafeListState("categories")

    val transactions: StateFlow<List<LedgerTransaction>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeTransactions(wsId, currentUserId) }
        .map { list -> list.sortedByDescending { it.transactionEpochMs } }
        .toSafeListState("transactions")

    val journalEntries: StateFlow<List<JournalEntry>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeJournalEntries(wsId, currentUserId) }
        .toSafeListState("journalEntries")

    val loans: StateFlow<List<LoanAccount>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeLoans(wsId, currentUserId) }
        .toSafeListState("loans")

    val loanInstallments: StateFlow<List<LoanInstallment>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeLoanInstallments(wsId, currentUserId) }
        .toSafeListState("loanInstallments")

    val budgets: StateFlow<List<MonthlyBudget>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeBudgets(wsId, currentUserId) }
        .toSafeListState("budgets")

    val recurringRules: StateFlow<List<RecurringRule>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeRecurringRules(wsId, currentUserId) }
        .toSafeListState("recurringRules")

    val savingsGoals: StateFlow<List<SavingsGoal>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeSavingsGoals(wsId, currentUserId) }
        .toSafeListState("savingsGoals")

    val statementImports: StateFlow<List<StatementImportBatch>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> statementRepo.observeStatementImports(wsId, currentUserId) }
        .toSafeListState("statementImports")

    val selectedReviewRows: StateFlow<List<StatementReviewRow>> = combine(_selectedWorkspaceId, _selectedImportId) { wsId, impId ->
        wsId to impId
    }.flatMapLatest { (wsId, impId) ->
        if (impId.isBlank()) flowOf(emptyList()) else statementRepo.observeReviewRows(wsId, impId, currentUserId)
    }.toSafeListState("reviewRows")

    val selectedRawRows: StateFlow<List<StatementRawRow>> = combine(_selectedWorkspaceId, _selectedImportId) { wsId, impId ->
        wsId to impId
    }.flatMapLatest { (wsId, impId) ->
        if (impId.isBlank()) flowOf(emptyList()) else statementRepo.observeRawRows(wsId, impId, currentUserId)
    }.toSafeListState("rawRows")

    val notifications: StateFlow<List<AppNotification>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeNotifications(wsId, currentUserId) }
        .toSafeListState("notifications")

    val auditLogs: StateFlow<List<AuditLog>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeAuditLogs(wsId, currentUserId) }
        .toSafeListState("auditLogs")

    val reconciliationRuns: StateFlow<List<ReconciliationRun>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeReconciliationRuns(wsId, currentUserId) }
        .toSafeListState("reconciliationRuns")

    val emailQueue: StateFlow<List<EmailQueueItem>> = _selectedWorkspaceId
        .flatMapLatest { wsId -> financeRepo.observeEmailQueue(wsId, currentUserId) }
        .toSafeListState("emailQueue")

    val unreadNotificationCount: StateFlow<Int> = notifications
        .map { list -> list.count { !it.read } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    private data class LedgerCoreInputs(
        val filter: DashboardFilterState,
        val accounts: List<FinancialAccount>,
        val transactions: List<LedgerTransaction>
    )

    private data class LedgerPlanningInputs(
        val loans: List<LoanAccount>,
        val budgets: List<MonthlyBudget>,
        val rules: List<RecurringRule>
    )

    val dashboardSummary: StateFlow<DashboardSummary> = combine(
        combine(_filterState, accounts, transactions, ::LedgerCoreInputs),
        combine(loans, budgets, recurringRules, ::LedgerPlanningInputs)
    ) { core, plan ->
        val filter = core.filter
        val accList = core.accounts
        val txList = core.transactions
        val loanList = plan.loans
        val budgetList = plan.budgets
        val ruleList = plan.rules
        val (startMs, endMs) = resolveFilterRange(filter)
        val filtered = txList.filter { tx ->
            tx.transactionEpochMs in startMs..endMs &&
                (filter.selectedAccountId == null || tx.sourceAccountId == filter.selectedAccountId || tx.destinationAccountId == filter.selectedAccountId)
        }
        val postedFiltered = filtered.filter { it.status == TransactionStatus.POSTED.name }
        val income = postedFiltered.sumOf { AccountingEngine.incomeImpactPaise(it) }
        val expense = postedFiltered.sumOf { AccountingEngine.expenseImpactPaise(it) }
        val savingsAlloc = postedFiltered.filter { it.transactionType == TransactionType.SAVINGS_ALLOCATION.name }
            .sumOf { it.amountPaise }
        val cashFlow = income - expense
        val monthlySavings = savingsAlloc + cashFlow.coerceAtLeast(0L)

        val bankBalance = accList.filter {
            it.status == "ACTIVE" && it.accountType in setOf(AccountType.SAVINGS.name, AccountType.CURRENT.name, AccountType.DIGITAL_WALLET.name)
        }.sumOf { it.currentBalancePaise }

        val cashBalance = accList.filter {
            it.status == "ACTIVE" && it.accountType == AccountType.CASH_WALLET.name
        }.sumOf { it.currentBalancePaise }

        val ccDebt = accList.filter {
            it.status == "ACTIVE" && it.accountType == AccountType.CREDIT_CARD.name
        }.sumOf { (-it.currentBalancePaise).coerceAtLeast(0L) }

        val ccAvailable = accList.filter {
            it.status == "ACTIVE" && it.accountType == AccountType.CREDIT_CARD.name
        }.sumOf { (it.creditLimitPaise + it.currentBalancePaise).coerceAtLeast(0L) }

        val loanDebt = loanList.filter { it.status == "ACTIVE" && it.direction == LoanDirection.BORROWED.name }
            .sumOf { it.outstandingPrincipalPaise }

        val activeMonthKey = when (filter.periodFilter) {
            PeriodFilter.PREVIOUS_MONTH -> MoneyUtils.previousMonthKey(MoneyUtils.currentMonthKey())
            PeriodFilter.SELECT_MONTH -> filter.selectedMonthKey
            else -> MoneyUtils.currentMonthKey()
        }
        val overallBudget = budgetList.firstOrNull { it.monthKey == activeMonthKey && it.overall }
        val remainingBudget = overallBudget?.let {
            val monthSpent = txList.filter { tx -> tx.monthKey == activeMonthKey }
                .sumOf { tx -> AccountingEngine.expenseImpactPaise(tx) }
            (it.limitPaise + it.rolloverAmountPaise) - monthSpent
        }

        val now = System.currentTimeMillis()
        val inSevenDays = now + 7L * 24 * 60 * 60 * 1000
        val upcomingEmis = loanList.count { it.status == "ACTIVE" && it.nextEmiDateEpochMs in now..inSevenDays }
        val upcomingBills = ruleList.count { it.active && it.nextDueEpochMs <= inSevenDays }

        DashboardSummary(
            totalIncomePaise = income,
            totalExpensePaise = expense,
            netCashFlowPaise = cashFlow,
            monthlySavingsPaise = monthlySavings,
            totalBankBalancePaise = bankBalance,
            totalCashBalancePaise = cashBalance,
            totalOutstandingDebtPaise = loanDebt + ccDebt,
            availableCreditCardPaise = ccAvailable,
            remainingBudgetPaise = remainingBudget,
            upcomingEmisCount = upcomingEmis,
            upcomingBillsCount = upcomingBills,
            filteredTransactions = filtered
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DashboardSummary())

    fun resolveFilterRange(filter: DashboardFilterState): Pair<Long, Long> {
        return when (filter.periodFilter) {
            PeriodFilter.CURRENT_MONTH -> MoneyUtils.monthBounds(MoneyUtils.currentMonthKey())
            PeriodFilter.PREVIOUS_MONTH -> MoneyUtils.monthBounds(MoneyUtils.previousMonthKey(MoneyUtils.currentMonthKey()))
            PeriodFilter.SELECT_MONTH -> MoneyUtils.monthBounds(filter.selectedMonthKey)
            PeriodFilter.FINANCIAL_YEAR -> MoneyUtils.currentFinancialYearBounds()
            PeriodFilter.CUSTOM_RANGE -> filter.customStartMs to filter.customEndMs
        }
    }

    fun updateFilter(transform: (DashboardFilterState) -> DashboardFilterState) {
        _filterState.value = transform(_filterState.value)
    }

    fun selectWorkspace(workspaceId: String) {
        _selectedWorkspaceId.value = workspaceId
    }

    fun selectImportBatch(importId: String) {
        _selectedImportId.value = importId
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    private inline fun launchAction(
        successMessage: String? = null,
        crossinline block: suspend (Workspace) -> Result<Any>
    ) {
        val ws = activeWorkspace.value
        if (ws == null) {
            _errorMessage.value = "Workspace is still loading. Try again."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            try {
                val result = block(ws)
                if (result.isSuccess) {
                    if (successMessage != null) _statusMessage.value = successMessage
                } else {
                    _errorMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Action failed."
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun createAccount(
        accountName: String,
        bankName: String,
        accountType: AccountType,
        lastFourDigits: String,
        openingRupees: String,
        creditLimitRupees: String
    ) {
        val openingPaise = MoneyUtils.parseRupeesToPaise(openingRupees.ifBlank { "0" })
        val limitPaise = MoneyUtils.parseRupeesToPaise(creditLimitRupees.ifBlank { "0" }) ?: 0L
        if (openingPaise == null) {
            _errorMessage.value = "Enter a valid INR opening balance."
            return
        }
        launchAction("Account created.") { ws ->
            financeRepo.createAccount(ws, accountName, bankName, accountType.name, lastFourDigits, openingPaise, limitPaise)
        }
    }

    fun adjustAccountBalance(account: FinancialAccount, newRupees: String, reason: String) {
        val target = MoneyUtils.parseRupeesToPaise(newRupees)
        if (target == null) {
            _errorMessage.value = "Enter a valid INR amount."
            return
        }
        launchAction("Account balance adjusted with audit trail.") { ws ->
            financeRepo.adjustAccountBalance(ws, account, target, reason)
        }
    }

    fun postManualTransaction(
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
        epochMs: Long = System.currentTimeMillis(),
        linkedGoalId: String = "",
        salaryBasicRupees: String = "",
        salaryAllowancesRupees: String = "",
        salaryDeductionsRupees: String = "",
        replaceDraftId: String? = null
    ) {
        val amountPaise = MoneyUtils.parseRupeesToPaise(rupeesInput)
        if (amountPaise == null || amountPaise <= 0L) {
            _errorMessage.value = "Enter a valid positive amount in ₹."
            return
        }
        val basic = MoneyUtils.parseRupeesToPaise(salaryBasicRupees.ifBlank { "0" }) ?: 0L
        val allow = MoneyUtils.parseRupeesToPaise(salaryAllowancesRupees.ifBlank { "0" }) ?: 0L
        val deduct = MoneyUtils.parseRupeesToPaise(salaryDeductionsRupees.ifBlank { "0" }) ?: 0L

        launchAction("Transaction posted to ledger.") { ws ->
            financeRepo.postTransaction(
                workspace = ws,
                draft = LedgerTransaction(
                    transactionEpochMs = epochMs,
                    amountPaise = amountPaise,
                    transactionType = type.name,
                    mainCategory = category.ifBlank { type.label },
                    subcategory = subcategory,
                    paymentMethod = paymentMethod.name,
                    upiApp = upiApp.name,
                    sourceAccountId = sourceAccountId,
                    destinationAccountId = destinationAccountId,
                    merchant = merchant,
                    description = description.ifBlank { merchant.ifBlank { category } },
                    notes = notes,
                    referenceNumber = referenceNumber,
                    linkedGoalId = linkedGoalId,
                    salaryBasicPaise = basic,
                    salaryAllowancesPaise = allow,
                    salaryDeductionsPaise = deduct
                ),
                existingTransactions = transactions.value,
                budgets = budgets.value,
                replaceDraftId = replaceDraftId
            )
        }
    }

    fun reverseTransaction(tx: LedgerTransaction, reason: String) {
        launchAction("Transaction reversed via audit entry.") { ws ->
            financeRepo.reverseTransaction(ws, tx, journalEntries.value, reason)
        }
    }

    fun recategorizeTransaction(tx: LedgerTransaction, category: String, subcategory: String, saveRule: Boolean) {
        launchAction("Category updated.") { ws ->
            financeRepo.recategorizeTransaction(ws, tx, category, subcategory, saveRule)
        }
    }

    fun bulkRecategorizeTransactions(txIds: Set<String>, category: String, subcategory: String) {
        val targets = transactions.value.filter { it.id in txIds && it.status != TransactionStatus.REVERSED.name }
        if (targets.isEmpty()) return
        launchAction("Updated ${targets.size} transaction(s).") { ws ->
            for (t in targets) {
                val r = financeRepo.recategorizeTransaction(ws, t, category, subcategory, false)
                if (r.isFailure) return@launchAction r
            }
            Result.success(Unit)
        }
    }

    fun splitTransaction(
        original: LedgerTransaction,
        firstCategory: String,
        firstRupees: String,
        secondCategory: String
    ) {
        val firstPaise = MoneyUtils.parseRupeesToPaise(firstRupees)
        if (firstPaise == null || firstPaise <= 0L || firstPaise >= original.amountPaise) {
            _errorMessage.value = "First split must be positive and less than ${MoneyUtils.formatInr(original.amountPaise)}."
            return
        }
        val secondPaise = original.amountPaise - firstPaise
        launchAction("Transaction split via reversal + 2 audit entries.") { ws ->
            val rev = financeRepo.reverseTransaction(ws, original, journalEntries.value, "Split into $firstCategory & $secondCategory")
            if (rev.isFailure) return@launchAction rev
            val p1 = financeRepo.postTransaction(
                ws,
                original.copy(
                    id = "",
                    amountPaise = firstPaise,
                    mainCategory = firstCategory,
                    description = "${original.description} (Split 1)",
                    idempotencyKey = "${original.id}_split1_${System.currentTimeMillis()}"
                ),
                transactions.value,
                budgets.value
            )
            if (p1.isFailure) return@launchAction p1
            financeRepo.postTransaction(
                ws,
                original.copy(
                    id = "",
                    amountPaise = secondPaise,
                    mainCategory = secondCategory,
                    description = "${original.description} (Split 2)",
                    idempotencyKey = "${original.id}_split2_${System.currentTimeMillis()}"
                ),
                transactions.value,
                budgets.value
            )
        }
    }

    fun saveCustomCategoryRule(mainCategory: String, subcategory: String, kind: String, keyword: String) {
        launchAction("Category rule saved.") { ws ->
            financeRepo.saveCategoryRule(ws, mainCategory, subcategory, kind, keyword)
        }
    }

    fun deleteDraft(txId: String) {
        launchAction("Draft removed.") { ws ->
            financeRepo.deleteDraftTransaction(ws, txId)
        }
    }

    fun createLoan(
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
    ) {
        val principalPaise = MoneyUtils.parseRupeesToPaise(principalRupees)
        val tenure = tenureMonthsStr.toIntOrNull()
        val ratePct = annualRatePercent.toDoubleOrNull() ?: 0.0
        val rateBps = (ratePct * 100.0).toLong().coerceIn(0L, 10000L)
        if (principalPaise == null || principalPaise <= 0L || tenure == null || tenure !in 1..480) {
            _errorMessage.value = "Enter valid loan principal and tenure (1–480 months)."
            return
        }
        launchAction("Loan & EMI schedule created.") { ws ->
            financeRepo.createLoanWithSchedule(
                ws, loanName, counterparty, category, direction,
                principalPaise, rateBps, interestType, tenure,
                System.currentTimeMillis(), linkedAccountId, disburseToAccount, notes
            )
        }
    }

    fun payLoanInstallment(
        loan: LoanAccount,
        installment: LoanInstallment?,
        principalRupees: String,
        interestRupees: String,
        feeRupees: String,
        accountId: String,
        earlyClosure: Boolean
    ) {
        val p = MoneyUtils.parseRupeesToPaise(principalRupees.ifBlank { "0" }) ?: 0L
        val i = MoneyUtils.parseRupeesToPaise(interestRupees.ifBlank { "0" }) ?: 0L
        val f = MoneyUtils.parseRupeesToPaise(feeRupees.ifBlank { "0" }) ?: 0L
        launchAction(if (earlyClosure) "Loan closed." else "EMI payment posted.") { ws ->
            financeRepo.payLoanEmiOrPrepayment(ws, loan, installment, p, i, f, accountId, earlyClosure)
        }
    }

    fun saveBudget(monthKey: String, category: String, overall: Boolean, limitRupees: String, rolloverEnabled: Boolean) {
        val limit = MoneyUtils.parseRupeesToPaise(limitRupees)
        if (limit == null || limit <= 0L) {
            _errorMessage.value = "Enter a valid budget limit in ₹."
            return
        }
        launchAction("Budget saved.") { ws ->
            financeRepo.saveBudget(ws, monthKey, category, overall, limit, rolloverEnabled)
        }
    }

    fun saveRecurringRule(
        title: String,
        amountRupees: String,
        frequency: RecurringFrequency,
        category: String,
        paymentMethod: PaymentMethod,
        accountId: String,
        reminderDaysBefore: Long
    ) {
        val amount = MoneyUtils.parseRupeesToPaise(amountRupees)
        if (amount == null || amount <= 0L) {
            _errorMessage.value = "Enter a valid recurring amount."
            return
        }
        launchAction("Recurring payment rule saved.") { ws ->
            financeRepo.saveRecurringRule(
                ws, title, amount, frequency, System.currentTimeMillis(),
                category, paymentMethod, accountId, reminderDaysBefore
            )
        }
    }

    fun toggleRecurringRuleActive(rule: RecurringRule) {
        launchAction(if (rule.active) "Recurring rule paused." else "Recurring rule activated.") { ws ->
            financeRepo.toggleRecurringRuleActive(ws, rule.id, !rule.active)
        }
    }

    fun deleteRecurringRule(ruleId: String) {
        launchAction("Recurring rule deleted.") { ws ->
            financeRepo.deleteRecurringRule(ws, ruleId)
        }
    }

    fun generateDueDrafts() {
        launchAction("Checked recurring schedules for due drafts.") { ws ->
            financeRepo.generateDueRecurringDrafts(ws, recurringRules.value, transactions.value)
        }
    }

    fun createSavingsGoal(goalName: String, goalType: GoalType, targetRupees: String, linkedAccountId: String) {
        val target = MoneyUtils.parseRupeesToPaise(targetRupees)
        if (target == null || target <= 0L) {
            _errorMessage.value = "Enter a valid goal target amount."
            return
        }
        val oneYearLater = System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000
        launchAction("Savings goal created.") { ws ->
            financeRepo.createSavingsGoal(ws, goalName, goalType, target, oneYearLater, linkedAccountId)
        }
    }

    fun importStatementFromUri(
        context: Context,
        uri: Uri,
        fileName: String,
        bankTemplate: BankTemplate,
        accountId: String,
        periodLabel: String,
        pdfPassword: String?,
        useAiWithConsent: Boolean
    ) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _busy.value = true
            try {
                val parsed = withContext(Dispatchers.IO) {
                    StatementParserEngine.parseFromUri(context, uri, fileName, bankTemplate, pdfPassword)
                }
                val res = statementRepo.processParsedStatement(
                    workspace = ws,
                    fileName = fileName,
                    bankName = bankTemplate.displayName,
                    accountId = accountId,
                    periodLabel = periodLabel,
                    parseResult = parsed,
                    userRules = categories.value,
                    existingTransactions = transactions.value,
                    useAiAssistanceWithConsent = useAiWithConsent
                )
                if (res.isSuccess) {
                    _selectedImportId.value = res.getOrThrow()
                    _statusMessage.value = "Statement processed. Review any flagged items below."
                } else {
                    _errorMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Statement import failed."
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun approveStatementRow(
        row: StatementReviewRow,
        type: TransactionType,
        category: String,
        merchant: String,
        method: PaymentMethod,
        destinationAccountId: String,
        saveRule: Boolean
    ) {
        launchAction("Transaction approved and posted.") { ws ->
            statementRepo.approveReviewRow(
                ws, row, type, category, merchant, method, destinationAccountId, saveRule, transactions.value
            )
        }
    }

    fun setStatementRowStatus(row: StatementReviewRow, status: String) {
        launchAction("Updated row status to $status.") { ws ->
            statementRepo.updateReviewRowStatus(ws, row, status)
        }
    }

    fun runReconciliation(repair: Boolean) {
        launchAction(if (repair) "Ledger reconciliation & repair completed." else "Ledger verification completed.") { ws ->
            financeRepo.runLedgerReconciliation(ws, accounts.value, journalEntries.value, repair)
        }
    }

    fun markNotificationRead(id: String) {
        val wsId = _selectedWorkspaceId.value
        viewModelScope.launch {
            financeRepo.markNotificationRead(wsId, id)
        }
    }

    fun triggerReminderSync(context: Context) {
        ReminderScheduler.triggerImmediateCheck(context)
        _statusMessage.value = "Scheduled local WorkManager check for upcoming EMIs & bills."
    }

    fun updateSettings(
        displayName: String,
        workspaceName: String,
        autoApproveEnabled: Boolean,
        autoApproveThreshold: Long,
        familySharingEnabled: Boolean,
        inAppNotif: Boolean,
        emailNotif: Boolean,
        quietStart: Long,
        quietEnd: Long,
        aiConsent: Boolean
    ) {
        launchAction("Settings saved.") { ws ->
            val uRes = workspaceRepo.updateUserPreferences(
                displayName, inAppNotif, emailNotif, quietStart, quietEnd, aiConsent
            )
            if (uRes.isFailure) return@launchAction uRes
            workspaceRepo.updateWorkspaceSettings(
                ws.id, workspaceName, autoApproveEnabled, autoApproveThreshold, familySharingEnabled
            )
        }
    }

    fun inviteFamilyMember(
        email: String,
        displayName: String,
        role: WorkspaceRole,
        canViewAccounts: Boolean,
        canEditTransactions: Boolean,
        canViewLoans: Boolean,
        canViewBudgets: Boolean,
        canViewSavings: Boolean,
        canViewReports: Boolean,
        canViewStatements: Boolean
    ) {
        launchAction("Family invitation created.") { ws ->
            workspaceRepo.inviteFamilyMember(
                ws, email, displayName, role, canViewAccounts, canEditTransactions,
                canViewLoans, canViewBudgets, canViewSavings, canViewReports, canViewStatements
            )
        }
    }

    fun updateFamilyMember(
        memberId: String,
        role: WorkspaceRole,
        status: String,
        canViewAccounts: Boolean,
        canEditTransactions: Boolean,
        canViewLoans: Boolean,
        canViewBudgets: Boolean,
        canViewSavings: Boolean,
        canViewReports: Boolean,
        canViewStatements: Boolean
    ) {
        launchAction("Member permissions updated.") { ws ->
            workspaceRepo.updateMemberPermissions(
                ws, memberId, role, status, canViewAccounts, canEditTransactions,
                canViewLoans, canViewBudgets, canViewSavings, canViewReports, canViewStatements
            )
        }
    }

    fun removeFamilyMember(member: WorkspaceMember) {
        launchAction("Family access revoked.") { ws ->
            workspaceRepo.removeFamilyMember(ws, member)
        }
    }

    fun exportReport(
        context: Context,
        uri: Uri,
        format: String,
        reportTitle: String
    ) {
        val summary = dashboardSummary.value
        val accountMap = accounts.value.associate { it.id to it.accountName }
        viewModelScope.launch {
            _busy.value = true
            try {
                val res = withContext(Dispatchers.IO) {
                    when (format) {
                        "CSV" -> ExportEngine.exportTransactionsCsv(context, uri, summary.filteredTransactions, accountMap)
                        "XLSX" -> ExportEngine.exportTransactionsXlsx(context, uri, summary.filteredTransactions, accountMap)
                        else -> ExportEngine.exportReportPdf(
                            context = context,
                            uri = uri,
                            title = reportTitle,
                            periodLabel = _filterState.value.periodFilter.label,
                            summaryLines = listOf(
                                "Total Income" to MoneyUtils.formatInr(summary.totalIncomePaise),
                                "Total Expenses" to MoneyUtils.formatInr(summary.totalExpensePaise),
                                "Net Cash Flow" to MoneyUtils.formatInr(summary.netCashFlowPaise),
                                "Bank Balance" to MoneyUtils.formatInr(summary.totalBankBalancePaise),
                                "Cash Wallet" to MoneyUtils.formatInr(summary.totalCashBalancePaise),
                                "Outstanding Debt" to MoneyUtils.formatInr(summary.totalOutstandingDebtPaise)
                            ),
                            transactions = summary.filteredTransactions
                        )
                    }
                }
                if (res.isSuccess) {
                    _statusMessage.value = "Exported ${res.getOrThrow()} ledger rows ($format)."
                } else {
                    _errorMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Export failed."
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun deleteAccountData(onDone: () -> Unit) {
        val wsId = _selectedWorkspaceId.value
        viewModelScope.launch {
            _busy.value = true
            try {
                val res = workspaceRepo.deletePersonalAccountAndWorkspace(wsId)
                if (res.isSuccess) onDone()
                else _errorMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Deletion failed."
            } finally {
                _busy.value = false
            }
        }
    }
}
