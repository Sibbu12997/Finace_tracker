package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class AccountType(val label: String) {
    SAVINGS("Savings Account"),
    CURRENT("Current Account"),
    CASH_WALLET("Cash Wallet"),
    CREDIT_CARD("Credit Card"),
    DIGITAL_WALLET("Digital Wallet"),
    OTHER("Other")
}

enum class TransactionType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income"),
    BANK_TRANSFER("Bank Transfer"),
    CASH_TRANSFER("Cash Transfer"),
    LOAN_RECEIVED("Loan Received"),
    LOAN_REPAYMENT("Loan Repayment"),
    REFUND("Refund"),
    SAVINGS_ALLOCATION("Savings Allocation"),
    CREDIT_CARD_PURCHASE("Credit Card Purchase"),
    CREDIT_CARD_SETTLEMENT("Credit Card Settlement"),
    ADJUSTMENT("Adjustment")
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    DEBIT_CARD("Debit Card"),
    CREDIT_CARD("Credit Card"),
    NET_BANKING("Net Banking"),
    BANK_TRANSFER("Bank Transfer"),
    AUTO_DEBIT("Auto Debit"),
    CHEQUE("Cheque"),
    OTHER("Other")
}

enum class UpiApp(val label: String) {
    NONE("None"),
    GOOGLE_PAY("Google Pay"),
    PHONEPE("PhonePe"),
    PAYTM("Paytm"),
    BHIM("BHIM"),
    OTHER("Other UPI")
}

enum class TransactionSource {
    MANUAL,
    STATEMENT_AUTO,
    STATEMENT_REVIEW,
    RECURRING_DRAFT,
    SYSTEM_REVERSAL
}

enum class TransactionStatus {
    POSTED,
    DRAFT,
    REVERSED
}

enum class LoanCategory(val label: String) {
    BANK_LOAN("Bank Loan"),
    PERSONAL_LOAN("Personal Loan"),
    FAMILY_LOAN("Family Loan"),
    FRIEND_LOAN("Friend's Loan"),
    MONEY_LENT("Money Lent")
}

enum class LoanDirection(val label: String) {
    BORROWED("Borrowed"),
    LENT("Lent")
}

enum class InterestType(val label: String) {
    REDUCING_BALANCE("Reducing Balance"),
    FLAT("Flat Rate"),
    INTEREST_FREE("Interest-Free")
}

enum class WorkspaceRole(val label: String) {
    OWNER("Owner"),
    ADMIN("Admin"),
    EDITOR("Editor"),
    VIEWER("Viewer")
}

enum class GoalType(val label: String) {
    EMERGENCY_FUND("Emergency Fund"),
    MARRIAGE("Marriage Expenses"),
    HOME_IMPROVEMENT("Home Improvement"),
    PERSONAL_SAVINGS("Personal Savings"),
    TRAVEL("Travel"),
    OTHER("Other Goal")
}

enum class RecurringFrequency(val label: String) {
    MONTHLY("Monthly"),
    QUARTERLY("Quarterly"),
    YEARLY("Yearly"),
    WEEKLY("Weekly")
}

enum class NotificationType(val label: String) {
    UPCOMING_EMI("Upcoming EMI"),
    DUE_BILL("Due Bill"),
    OVERDUE_PAYMENT("Overdue Payment"),
    BUDGET_WARNING("Budget Warning"),
    OVERSPENDING("Overspending"),
    SALARY_EXPECTED("Salary Expected"),
    SALARY_RECEIVED("Salary Received"),
    IMPORT_COMPLETED("Statement Completed"),
    IMPORT_FAILED("Statement Failed"),
    REVIEW_REQUIRED("Review Required"),
    FAMILY_INVITE("Family Invitation"),
    ACCOUNT_UPDATE("Account Update")
}

object DefaultCategories {
    val EXPENSE = listOf(
        "Rent", "Groceries", "Food", "Transportation", "Fuel",
        "Electricity", "Internet", "Mobile", "Shopping", "Family support",
        "Healthcare", "Travel", "Entertainment", "Subscriptions",
        "Education", "Loan Interest", "Bank & Loan Fees", "Other"
    )
    val INCOME = listOf(
        "Salary", "Bonus", "Incentives", "Reimbursements",
        "Interest Credit", "Freelance", "Refund", "Other Income"
    )
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val currency: String = "INR",
    val timezone: String = "Asia/Kolkata",
    val dateFormat: String = "DD MMM YYYY",
    val financialYearStartMonth: Long = 4L,
    val inAppNotificationsEnabled: Boolean = true,
    val emailNotificationsEnabled: Boolean = false,
    val quietHoursStart: Long = 22L,
    val quietHoursEnd: Long = 7L,
    val aiConsentGranted: Boolean = false,
    val defaultWorkspaceId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Workspace(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val currency: String = "INR",
    val timezone: String = "Asia/Kolkata",
    val autoApproveEnabled: Boolean = true,
    val autoApproveThreshold: Long = 95L,
    val familySharingEnabled: Boolean = false,
    val memberUids: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkspaceMember(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val userId: String = "",
    val invitedEmail: String = "",
    val displayName: String = "",
    val role: String = WorkspaceRole.VIEWER.name,
    val status: String = "INVITED",
    val canViewAccounts: Boolean = true,
    val canEditTransactions: Boolean = false,
    val canViewLoans: Boolean = true,
    val canViewBudgets: Boolean = true,
    val canViewSavings: Boolean = true,
    val canViewReports: Boolean = true,
    val canViewStatements: Boolean = false,
    val expiresAtEpochMs: Long = 0L,
    val memberUids: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FinancialAccount(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val accountName: String = "",
    val bankName: String = "",
    val accountType: String = AccountType.SAVINGS.name,
    val lastFourDigits: String = "",
    val openingBalancePaise: Long = 0L,
    val currentBalancePaise: Long = 0L,
    val creditLimitPaise: Long = 0L,
    val openingDateEpochMs: Long = 0L,
    val status: String = "ACTIVE",
    val reconciledStatus: String = "RECONCILED",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CategoryRule(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val mainCategory: String = "",
    val subcategory: String = "",
    val kind: String = "EXPENSE",
    val merchantKeyword: String = "",
    val customCreated: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LedgerTransaction(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val transactionEpochMs: Long = 0L,
    val dateLabel: String = "",
    val timeLabel: String = "",
    val monthKey: String = "",
    val amountPaise: Long = 0L,
    val transactionType: String = TransactionType.EXPENSE.name,
    val mainCategory: String = "",
    val subcategory: String = "",
    val paymentMethod: String = PaymentMethod.UPI.name,
    val upiApp: String = UpiApp.NONE.name,
    val sourceAccountId: String = "",
    val destinationAccountId: String = "",
    val merchant: String = "",
    val recipient: String = "",
    val description: String = "",
    val notes: String = "",
    val tags: List<String> = emptyList(),
    val transactionSource: String = TransactionSource.MANUAL.name,
    val referenceNumber: String = "",
    val importBatchId: String = "",
    val idempotencyKey: String = "",
    val status: String = TransactionStatus.POSTED.name,
    val reversedTransactionId: String = "",
    val linkedLoanId: String = "",
    val linkedGoalId: String = "",
    val principalPaise: Long = 0L,
    val interestPaise: Long = 0L,
    val feePaise: Long = 0L,
    val salaryBasicPaise: Long = 0L,
    val salaryAllowancesPaise: Long = 0L,
    val salaryDeductionsPaise: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class JournalEntry(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val transactionId: String = "",
    val debitAccountCode: String = "",
    val creditAccountCode: String = "",
    val amountPaise: Long = 0L,
    val memo: String = "",
    val reversalOfEntryId: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LoanAccount(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val loanName: String = "",
    val counterparty: String = "",
    val loanCategory: String = LoanCategory.BANK_LOAN.name,
    val direction: String = LoanDirection.BORROWED.name,
    val principalPaise: Long = 0L,
    val outstandingPrincipalPaise: Long = 0L,
    val principalPaidPaise: Long = 0L,
    val interestPaidPaise: Long = 0L,
    val interestRateBps: Long = 0L,
    val interestType: String = InterestType.REDUCING_BALANCE.name,
    val emiPaise: Long = 0L,
    val tenureMonths: Long = 12L,
    val remainingInstallments: Long = 12L,
    val startDateEpochMs: Long = 0L,
    val nextEmiDateEpochMs: Long = 0L,
    val linkedAccountId: String = "",
    val notes: String = "",
    val status: String = "ACTIVE",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LoanInstallment(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val loanId: String = "",
    val installmentNumber: Long = 1L,
    val dueDateEpochMs: Long = 0L,
    val principalPaise: Long = 0L,
    val interestPaise: Long = 0L,
    val feePaise: Long = 0L,
    val totalPaise: Long = 0L,
    val status: String = "UPCOMING",
    val linkedTransactionId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MonthlyBudget(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val monthKey: String = "",
    val category: String = "OVERALL",
    val overall: Boolean = false,
    val limitPaise: Long = 0L,
    val rolloverEnabled: Boolean = false,
    val rolloverAmountPaise: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecurringRule(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val amountPaise: Long = 0L,
    val frequency: String = RecurringFrequency.MONTHLY.name,
    val nextDueEpochMs: Long = 0L,
    val startEpochMs: Long = 0L,
    val endEpochMs: Long = 0L,
    val category: String = "",
    val paymentMethod: String = PaymentMethod.UPI.name,
    val linkedAccountId: String = "",
    val active: Boolean = true,
    val reminderDaysBefore: Long = 3L,
    val lastDraftEpochMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavingsGoal(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val goalName: String = "",
    val goalType: String = GoalType.EMERGENCY_FUND.name,
    val targetPaise: Long = 0L,
    val allocatedPaise: Long = 0L,
    val targetDateEpochMs: Long = 0L,
    val linkedAccountId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatementImportBatch(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val statementAllowedUids: List<String> = emptyList(),
    val fileName: String = "",
    val bankName: String = "",
    val accountId: String = "",
    val fileFormat: String = "CSV",
    val periodLabel: String = "",
    val extractionStatus: String = "COMPLETED",
    val openingBalancePaise: Long = 0L,
    val creditsTotalPaise: Long = 0L,
    val debitsTotalPaise: Long = 0L,
    val statementClosingPaise: Long = 0L,
    val calculatedClosingPaise: Long = 0L,
    val balanceMismatch: Boolean = false,
    val autoApprovedCount: Long = 0L,
    val reviewRequiredCount: Long = 0L,
    val duplicateCount: Long = 0L,
    val errorSummary: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatementRawRow(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val statementAllowedUids: List<String> = emptyList(),
    val importBatchId: String = "",
    val rowRef: String = "",
    val rawDate: String = "",
    val valueDate: String = "",
    val rawNarration: String = "",
    val debitPaise: Long = 0L,
    val creditPaise: Long = 0L,
    val balancePaise: Long = 0L,
    val referenceNumber: String = "",
    val parseError: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatementReviewRow(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val statementAllowedUids: List<String> = emptyList(),
    val importBatchId: String = "",
    val rawRowId: String = "",
    val rawDate: String = "",
    val rawNarration: String = "",
    val amountPaise: Long = 0L,
    val direction: String = "DEBIT",
    val statementBalancePaise: Long = 0L,
    val referenceNumber: String = "",
    val suggestedMerchant: String = "",
    val suggestedType: String = TransactionType.EXPENSE.name,
    val suggestedCategory: String = "Other",
    val suggestedSubcategory: String = "",
    val suggestedPaymentMethod: String = PaymentMethod.BANK_TRANSFER.name,
    val assignedAccountId: String = "",
    val destinationAccountId: String = "",
    val extractionConfidence: Long = 0L,
    val classificationConfidence: Long = 0L,
    val classificationReason: String = "",
    val duplicateCandidateId: String = "",
    val reviewStatus: String = "NEEDS_REVIEW",
    val postedTransactionId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val type: String = NotificationType.ACCOUNT_UPDATE.name,
    val title: String = "",
    val message: String = "",
    val read: Boolean = false,
    val actionRoute: String = "dashboard",
    val dedupeKey: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val actorUid: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val summary: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReconciliationRun(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val checkedAccounts: Long = 0L,
    val mismatchesFound: Long = 0L,
    val repairedAccounts: Long = 0L,
    val summary: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmailQueueItem(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val recipientEmail: String = "",
    val notificationType: String = NotificationType.ACCOUNT_UPDATE.name,
    val subject: String = "",
    val body: String = "",
    val status: String = "PENDING_BACKEND",
    val dedupeKey: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)
