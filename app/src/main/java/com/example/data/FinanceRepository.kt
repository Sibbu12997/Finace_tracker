package com.example.data

import com.example.core.MoneyUtils
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.AccountingEngine
import com.example.domain.AppNotification
import com.example.domain.AuditLog
import com.example.domain.CategoryRule
import com.example.domain.EmailQueueItem
import com.example.domain.FinancialAccount
import com.example.domain.InterestType
import com.example.domain.JournalEntry
import com.example.domain.LedgerTransaction
import com.example.domain.LoanAccount
import com.example.domain.LoanAmortizationEngine
import com.example.domain.LoanCategory
import com.example.domain.LoanDirection
import com.example.domain.LoanInstallment
import com.example.domain.MonthlyBudget
import com.example.domain.NotificationType
import com.example.domain.PaymentMethod
import com.example.domain.ReconciliationRun
import com.example.domain.RecurringFrequency
import com.example.domain.RecurringRule
import com.example.domain.SavingsGoal
import com.example.domain.TransactionSource
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.UpiApp
import com.example.domain.UserProfile
import com.example.domain.Workspace
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import java.util.UUID

class FinanceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing financial records.")
    }

    private fun <T> observeMemberCollection(
        workspaceId: String,
        collection: String,
        currentUserId: String,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        if (auth.currentUser?.uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "workspaces/$workspaceId/$collection"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection(collection)
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snap -> snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAccounts(wsId: String, uid: String) =
        observeMemberCollection(wsId, "accounts", uid, FinancialAccount::class.java)

    fun observeCategories(wsId: String, uid: String) =
        observeMemberCollection(wsId, "categories", uid, CategoryRule::class.java)

    fun observeTransactions(wsId: String, uid: String) =
        observeMemberCollection(wsId, "transactions", uid, LedgerTransaction::class.java)

    fun observeJournalEntries(wsId: String, uid: String) =
        observeMemberCollection(wsId, "journalEntries", uid, JournalEntry::class.java)

    fun observeLoans(wsId: String, uid: String) =
        observeMemberCollection(wsId, "loans", uid, LoanAccount::class.java)

    fun observeLoanInstallments(wsId: String, uid: String) =
        observeMemberCollection(wsId, "loanInstallments", uid, LoanInstallment::class.java)

    fun observeBudgets(wsId: String, uid: String) =
        observeMemberCollection(wsId, "budgets", uid, MonthlyBudget::class.java)

    fun observeRecurringRules(wsId: String, uid: String) =
        observeMemberCollection(wsId, "recurringRules", uid, RecurringRule::class.java)

    fun observeSavingsGoals(wsId: String, uid: String) =
        observeMemberCollection(wsId, "savingsGoals", uid, SavingsGoal::class.java)

    fun observeNotifications(wsId: String, uid: String) =
        observeMemberCollection(wsId, "notifications", uid, AppNotification::class.java)

    fun observeAuditLogs(wsId: String, uid: String) =
        observeMemberCollection(wsId, "auditLogs", uid, AuditLog::class.java)

    fun observeReconciliationRuns(wsId: String, uid: String) =
        observeMemberCollection(wsId, "reconciliationRuns", uid, ReconciliationRun::class.java)

    fun observeEmailQueue(wsId: String, uid: String) =
        observeMemberCollection(wsId, "emailQueue", uid, EmailQueueItem::class.java)

    suspend fun createAccount(
        workspace: Workspace,
        accountName: String,
        bankName: String,
        accountType: String,
        lastFourDigits: String,
        openingBalancePaise: Long,
        creditLimitPaise: Long
    ): Result<String> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/accounts"
        return try {
            require(accountName.trim().isNotEmpty()) { "Account name is required." }
            require(bankName.trim().isNotEmpty()) { "Bank or institution name is required." }
            val digits = lastFourDigits.filter(Char::isDigit).takeLast(4)
            val wsRef = db.collection("workspaces").document(workspace.id)
            val accRef = wsRef.collection("accounts").document()
            val members = workspace.memberUids.ifEmpty { listOf(uid) }

            accRef.set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to members,
                    "accountName" to accountName.trim().take(80),
                    "bankName" to bankName.trim().take(80),
                    "accountType" to accountType,
                    "lastFourDigits" to digits,
                    "openingBalancePaise" to openingBalancePaise,
                    "currentBalancePaise" to openingBalancePaise,
                    "creditLimitPaise" to creditLimitPaise.coerceAtLeast(0L),
                    "openingDateEpochMs" to System.currentTimeMillis(),
                    "status" to "ACTIVE",
                    "reconciledStatus" to "RECONCILED",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            wsRef.collection("auditLogs").document().set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to members,
                    "actorUid" to uid,
                    "action" to "ACCOUNT_CREATED",
                    "targetType" to "ACCOUNT",
                    "targetId" to accRef.id,
                    "summary" to "Created $accountName ($accountType) opening ${MoneyUtils.formatInr(openingBalancePaise)}",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(accRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun adjustAccountBalance(
        workspace: Workspace,
        account: FinancialAccount,
        targetBalancePaise: Long,
        reason: String
    ): Result<String> {
        val diff = targetBalancePaise - account.currentBalancePaise
        if (diff == 0L) return Result.failure(IllegalArgumentException("New balance matches current balance."))
        val isPositive = diff > 0L
        val tx = LedgerTransaction(
            workspaceId = workspace.id,
            ownerUid = workspace.ownerUid,
            memberUids = workspace.memberUids,
            transactionEpochMs = System.currentTimeMillis(),
            amountPaise = kotlin.math.abs(diff),
            transactionType = TransactionType.ADJUSTMENT.name,
            mainCategory = if (isPositive) "Credit Adjustment" else "Debit Adjustment",
            subcategory = "Balance Reconciliation",
            paymentMethod = PaymentMethod.OTHER.name,
            upiApp = UpiApp.NONE.name,
            sourceAccountId = account.id,
            description = reason.ifBlank { "Manual balance adjustment" },
            notes = "Adjusted ${account.accountName} to ${MoneyUtils.formatInr(targetBalancePaise)}",
            transactionSource = TransactionSource.MANUAL.name
        )
        return postTransaction(workspace, tx, existingTransactions = emptyList())
    }

    suspend fun saveCategoryRule(
        workspace: Workspace,
        mainCategory: String,
        subcategory: String,
        kind: String,
        merchantKeyword: String
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/categories"
        return try {
            require(mainCategory.trim().isNotEmpty()) { "Category name is required." }
            val members = workspace.memberUids.ifEmpty { listOf(uid) }
            db.collection("workspaces").document(workspace.id).collection("categories").document()
                .set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "mainCategory" to mainCategory.trim().take(64),
                        "subcategory" to subcategory.trim().take(64),
                        "kind" to kind,
                        "merchantKeyword" to merchantKeyword.trim().take(80),
                        "customCreated" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun postTransaction(
        workspace: Workspace,
        draft: LedgerTransaction,
        existingTransactions: List<LedgerTransaction>,
        budgets: List<MonthlyBudget> = emptyList(),
        replaceDraftId: String? = null
    ): Result<String> {
        val uid = requireUserId()
        val wsRef = db.collection("workspaces").document(workspace.id)
        val path = "workspaces/${workspace.id}/transactions"
        return try {
            require(draft.amountPaise > 0L) { "Amount must be greater than zero." }
            require(draft.sourceAccountId.isNotBlank()) { "Select an account." }

            val idempotency = draft.idempotencyKey.ifBlank { UUID.randomUUID().toString() }
            if (existingTransactions.any { it.idempotencyKey == idempotency && it.status != TransactionStatus.REVERSED.name }) {
                return Result.failure(IllegalStateException("Duplicate submission prevented (idempotency match)."))
            }

            // Prevent duplicate salary credit from bank statement if already logged for same month & amount
            if (draft.transactionType == TransactionType.INCOME.name &&
                draft.mainCategory.equals("Salary", ignoreCase = true) &&
                draft.transactionSource != TransactionSource.MANUAL.name
            ) {
                val duplicateSalary = existingTransactions.any {
                    it.status == TransactionStatus.POSTED.name &&
                        it.transactionType == TransactionType.INCOME.name &&
                        it.mainCategory.equals("Salary", ignoreCase = true) &&
                        it.monthKey == MoneyUtils.monthKeyFromEpoch(draft.transactionEpochMs) &&
                        it.amountPaise == draft.amountPaise
                }
                if (duplicateSalary) {
                    return Result.failure(IllegalStateException("Salary credit already recorded for this month."))
                }
            }

            val epoch = if (draft.transactionEpochMs > 0L) draft.transactionEpochMs else System.currentTimeMillis()
            val normalized = draft.copy(
                workspaceId = workspace.id,
                ownerUid = workspace.ownerUid,
                memberUids = workspace.memberUids.ifEmpty { listOf(uid) },
                transactionEpochMs = epoch,
                dateLabel = MoneyUtils.formatDateDdMmmYyyy(epoch),
                timeLabel = MoneyUtils.formatTimeHhMm(epoch),
                monthKey = MoneyUtils.monthKeyFromEpoch(epoch),
                idempotencyKey = idempotency,
                status = TransactionStatus.POSTED.name
            )

            val plan = AccountingEngine.buildPostingPlan(normalized)
            val txDocRef = if (!replaceDraftId.isNullOrBlank()) {
                wsRef.collection("transactions").document(replaceDraftId)
            } else {
                wsRef.collection("transactions").document()
            }

            db.runTransaction { transaction ->
                val accRefs = plan.accountBalanceDeltas.keys.associateWith { accId ->
                    wsRef.collection("accounts").document(accId)
                }
                val accSnapshots = accRefs.mapValues { (_, ref) -> transaction.get(ref) }

                for ((accId, delta) in plan.accountBalanceDeltas) {
                    val snap = accSnapshots[accId] ?: error("Missing account $accId")
                    if (!snap.exists()) error("Account $accId not found.")
                    val current = snap.getLong("currentBalancePaise") ?: 0L
                    transaction.update(
                        accRefs.getValue(accId),
                        mapOf(
                            "currentBalancePaise" to (current + delta),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val payload = buildTransactionCreateMap(normalized)
                if (!replaceDraftId.isNullOrBlank()) {
                    transaction.update(
                        txDocRef,
                        payload.filterKeys { it != "workspaceId" && it != "ownerUid" && it != "createdAt" && it != "importBatchId" && it != "idempotencyKey" }
                    )
                } else {
                    transaction.set(txDocRef, payload)
                }

                for (leg in plan.legs) {
                    val jeRef = wsRef.collection("journalEntries").document()
                    transaction.set(
                        jeRef,
                        mapOf(
                            "workspaceId" to workspace.id,
                            "ownerUid" to workspace.ownerUid,
                            "memberUids" to normalized.memberUids,
                            "transactionId" to txDocRef.id,
                            "debitAccountCode" to leg.debitAccountCode.take(128),
                            "creditAccountCode" to leg.creditAccountCode.take(128),
                            "amountPaise" to leg.amountPaise,
                            "memo" to leg.memo.take(200),
                            "reversalOfEntryId" to "",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (normalized.transactionType == TransactionType.SAVINGS_ALLOCATION.name &&
                    normalized.linkedGoalId.isNotBlank()
                ) {
                    val goalRef = wsRef.collection("savingsGoals").document(normalized.linkedGoalId)
                    val goalSnap = transaction.get(goalRef)
                    if (goalSnap.exists()) {
                        val currAlloc = goalSnap.getLong("allocatedPaise") ?: 0L
                        transaction.update(
                            goalRef,
                            mapOf(
                                "allocatedPaise" to (currAlloc + normalized.amountPaise),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                val auditRef = wsRef.collection("auditLogs").document()
                transaction.set(
                    auditRef,
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to normalized.memberUids,
                        "actorUid" to uid,
                        "action" to "TRANSACTION_POSTED",
                        "targetType" to "TRANSACTION",
                        "targetId" to txDocRef.id,
                        "summary" to "${normalized.transactionType} ${MoneyUtils.formatInr(normalized.amountPaise)} (${normalized.mainCategory})".take(400),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            // Post-commit budget threshold check for real expenses
            val expenseDelta = AccountingEngine.expenseImpactPaise(normalized)
            if (expenseDelta > 0L && budgets.isNotEmpty()) {
                checkBudgetThresholds(
                    workspace = workspace,
                    monthKey = normalized.monthKey,
                    category = normalized.mainCategory,
                    existingTransactions = existingTransactions + normalized.copy(id = txDocRef.id),
                    budgets = budgets
                )
            }

            // Salary received notification
            if (normalized.transactionType == TransactionType.INCOME.name &&
                normalized.mainCategory.equals("Salary", ignoreCase = true)
            ) {
                emitNotification(
                    workspace = workspace,
                    type = NotificationType.SALARY_RECEIVED,
                    title = "Salary Credited",
                    message = "${MoneyUtils.formatInr(normalized.amountPaise)} credited on ${normalized.dateLabel}.",
                    actionRoute = "income",
                    dedupeKey = "salary_${normalized.monthKey}_${txDocRef.id}"
                )
            }

            Result.success(txDocRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun reverseTransaction(
        workspace: Workspace,
        original: LedgerTransaction,
        journalEntries: List<JournalEntry>,
        reason: String
    ): Result<String> {
        val uid = requireUserId()
        val wsRef = db.collection("workspaces").document(workspace.id)
        val path = "workspaces/${workspace.id}/transactions/${original.id}"
        return try {
            require(original.status == TransactionStatus.POSTED.name) { "Only posted transactions can be reversed." }
            val originalPlan = AccountingEngine.buildPostingPlan(original)
            val matchingLegs = journalEntries.filter { it.transactionId == original.id }
            val now = System.currentTimeMillis()
            val members = workspace.memberUids.ifEmpty { listOf(uid) }

            val reversalRef = wsRef.collection("transactions").document()
            db.runTransaction { transaction ->
                val accRefs = originalPlan.accountBalanceDeltas.keys.associateWith { accId ->
                    wsRef.collection("accounts").document(accId)
                }
                val accSnapshots = accRefs.mapValues { (_, ref) -> transaction.get(ref) }

                // Reverse every account balance delta
                for ((accId, origDelta) in originalPlan.accountBalanceDeltas) {
                    val snap = accSnapshots[accId]
                    if (snap != null && snap.exists()) {
                        val curr = snap.getLong("currentBalancePaise") ?: 0L
                        transaction.update(
                            accRefs.getValue(accId),
                            mapOf(
                                "currentBalancePaise" to (curr - origDelta),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                // Mark original transaction REVERSED (locked from future edits)
                transaction.update(
                    wsRef.collection("transactions").document(original.id),
                    mapOf(
                        "status" to TransactionStatus.REVERSED.name,
                        "reversedTransactionId" to reversalRef.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                // Write identifiable reversal transaction record
                val reversalTx = original.copy(
                    transactionEpochMs = now,
                    dateLabel = MoneyUtils.formatDateDdMmmYyyy(now),
                    timeLabel = MoneyUtils.formatTimeHhMm(now),
                    monthKey = MoneyUtils.monthKeyFromEpoch(now),
                    transactionSource = TransactionSource.SYSTEM_REVERSAL.name,
                    description = "Reversal: ${original.description.ifBlank { original.mainCategory }}",
                    notes = reason.ifBlank { "Auditable reversal of ${original.id}" },
                    idempotencyKey = "reversal_${original.id}",
                    status = TransactionStatus.REVERSED.name,
                    reversedTransactionId = original.id
                )
                transaction.set(reversalRef, buildTransactionCreateMap(reversalTx))

                // Write inverse double-entry journal legs
                if (matchingLegs.isNotEmpty()) {
                    for (leg in matchingLegs) {
                        val jeRef = wsRef.collection("journalEntries").document()
                        transaction.set(
                            jeRef,
                            mapOf(
                                "workspaceId" to workspace.id,
                                "ownerUid" to workspace.ownerUid,
                                "memberUids" to members,
                                "transactionId" to reversalRef.id,
                                "debitAccountCode" to leg.creditAccountCode,
                                "creditAccountCode" to leg.debitAccountCode,
                                "amountPaise" to leg.amountPaise,
                                "memo" to "Reversal: ${leg.memo}".take(200),
                                "reversalOfEntryId" to leg.id,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                } else {
                    for (leg in originalPlan.legs) {
                        val jeRef = wsRef.collection("journalEntries").document()
                        transaction.set(
                            jeRef,
                            mapOf(
                                "workspaceId" to workspace.id,
                                "ownerUid" to workspace.ownerUid,
                                "memberUids" to members,
                                "transactionId" to reversalRef.id,
                                "debitAccountCode" to leg.creditAccountCode,
                                "creditAccountCode" to leg.debitAccountCode,
                                "amountPaise" to leg.amountPaise,
                                "memo" to "Reversal: ${leg.memo}".take(200),
                                "reversalOfEntryId" to original.id,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                val auditRef = wsRef.collection("auditLogs").document()
                transaction.set(
                    auditRef,
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "actorUid" to uid,
                        "action" to "TRANSACTION_REVERSED",
                        "targetType" to "TRANSACTION",
                        "targetId" to original.id,
                        "summary" to "Reversed ${MoneyUtils.formatInr(original.amountPaise)}: ${reason.ifBlank { "User reversal" }}".take(400),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(reversalRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recategorizeTransaction(
        workspace: Workspace,
        tx: LedgerTransaction,
        newCategory: String,
        newSubcategory: String,
        saveMerchantRule: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/transactions/${tx.id}"
        return try {
            require(tx.status != TransactionStatus.REVERSED.name) { "Reversed transactions cannot be modified." }
            db.collection("workspaces").document(workspace.id)
                .collection("transactions").document(tx.id)
                .update(
                    mapOf(
                        "mainCategory" to newCategory.trim().take(64),
                        "subcategory" to newSubcategory.trim().take(64),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            if (saveMerchantRule && tx.merchant.isNotBlank()) {
                val kind = if (tx.transactionType == TransactionType.INCOME.name) "INCOME" else "EXPENSE"
                saveCategoryRule(workspace, newCategory, newSubcategory, kind, tx.merchant)
            }

            db.collection("workspaces").document(workspace.id).collection("auditLogs").document().set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                    "actorUid" to uid,
                    "action" to "TRANSACTION_RECATEGORIZED",
                    "targetType" to "TRANSACTION",
                    "targetId" to tx.id,
                    "summary" to "Updated category to $newCategory",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDraftTransaction(workspace: Workspace, txId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/${workspace.id}/transactions/$txId"
        return try {
            db.collection("workspaces").document(workspace.id)
                .collection("transactions").document(txId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createLoanWithSchedule(
        workspace: Workspace,
        loanName: String,
        counterparty: String,
        loanCategory: LoanCategory,
        direction: LoanDirection,
        principalPaise: Long,
        interestRateBps: Long,
        interestType: InterestType,
        tenureMonths: Int,
        startDateEpochMs: Long,
        linkedAccountId: String,
        disburseToAccount: Boolean,
        notes: String
    ): Result<String> {
        val uid = requireUserId()
        val wsRef = db.collection("workspaces").document(workspace.id)
        val path = "workspaces/${workspace.id}/loans"
        return try {
            require(loanName.trim().isNotEmpty()) { "Loan name is required." }
            require(principalPaise > 0L) { "Principal must be positive." }
            require(tenureMonths in 1..480) { "Tenure must be 1 to 480 months." }
            require(linkedAccountId.isNotBlank()) { "Select a linked account." }

            val emiPaise = LoanAmortizationEngine.calculateMonthlyEmiPaise(
                principalPaise, interestRateBps, tenureMonths, interestType
            )
            val schedule = LoanAmortizationEngine.generateSchedule(
                principalPaise, interestRateBps, tenureMonths, interestType, startDateEpochMs
            )
            val members = workspace.memberUids.ifEmpty { listOf(uid) }
            val loanRef = wsRef.collection("loans").document()
            val nextEmiDate = schedule.firstOrNull()?.dueDateEpochMs ?: startDateEpochMs

            val batch = db.batch()
            batch.set(
                loanRef,
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to members,
                    "loanName" to loanName.trim().take(80),
                    "counterparty" to counterparty.trim().ifBlank { "Lender" }.take(80),
                    "loanCategory" to loanCategory.name,
                    "direction" to direction.name,
                    "principalPaise" to principalPaise,
                    "outstandingPrincipalPaise" to principalPaise,
                    "principalPaidPaise" to 0L,
                    "interestPaidPaise" to 0L,
                    "interestRateBps" to interestRateBps.coerceIn(0L, 10000L),
                    "interestType" to interestType.name,
                    "emiPaise" to emiPaise,
                    "tenureMonths" to tenureMonths.toLong(),
                    "remainingInstallments" to schedule.size.toLong(),
                    "startDateEpochMs" to startDateEpochMs,
                    "nextEmiDateEpochMs" to nextEmiDate,
                    "linkedAccountId" to linkedAccountId,
                    "notes" to notes.trim().take(300),
                    "status" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            for (row in schedule) {
                val instRef = wsRef.collection("loanInstallments").document()
                batch.set(
                    instRef,
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "loanId" to loanRef.id,
                        "installmentNumber" to row.installmentNumber.toLong(),
                        "dueDateEpochMs" to row.dueDateEpochMs,
                        "principalPaise" to row.principalPaise,
                        "interestPaise" to row.interestPaise,
                        "feePaise" to 0L,
                        "totalPaise" to row.totalPaise,
                        "status" to "UPCOMING",
                        "linkedTransactionId" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()

            if (disburseToAccount && direction == LoanDirection.BORROWED) {
                postTransaction(
                    workspace = workspace,
                    draft = LedgerTransaction(
                        transactionEpochMs = startDateEpochMs,
                        amountPaise = principalPaise,
                        transactionType = TransactionType.LOAN_RECEIVED.name,
                        mainCategory = "Loan Disbursement",
                        subcategory = loanCategory.label,
                        paymentMethod = PaymentMethod.BANK_TRANSFER.name,
                        sourceAccountId = linkedAccountId,
                        merchant = counterparty,
                        description = "Loan disbursed: $loanName",
                        linkedLoanId = loanRef.id
                    ),
                    existingTransactions = emptyList()
                )
            }

            Result.success(loanRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun payLoanEmiOrPrepayment(
        workspace: Workspace,
        loan: LoanAccount,
        installment: LoanInstallment?,
        principalPaise: Long,
        interestPaise: Long,
        feePaise: Long,
        accountId: String,
        isEarlyClosure: Boolean
    ): Result<String> {
        val uid = requireUserId()
        val totalPaise = principalPaise + interestPaise + feePaise
        if (totalPaise <= 0L) return Result.failure(IllegalArgumentException("Payment amount must be positive."))

        val txResult = postTransaction(
            workspace = workspace,
            draft = LedgerTransaction(
                transactionEpochMs = System.currentTimeMillis(),
                amountPaise = totalPaise,
                transactionType = TransactionType.LOAN_REPAYMENT.name,
                mainCategory = if (isEarlyClosure) "Loan Closure" else "Loan EMI",
                subcategory = loan.loanName,
                paymentMethod = PaymentMethod.AUTO_DEBIT.name,
                sourceAccountId = accountId,
                merchant = loan.counterparty,
                description = if (isEarlyClosure) "Early closure: ${loan.loanName}" else "EMI #${installment?.installmentNumber ?: 0}: ${loan.loanName}",
                linkedLoanId = loan.id,
                principalPaise = principalPaise,
                interestPaise = interestPaise,
                feePaise = feePaise
            ),
            existingTransactions = emptyList()
        )
        if (txResult.isFailure) return txResult
        val txId = txResult.getOrThrow()

        return try {
            val wsRef = db.collection("workspaces").document(workspace.id)
            val newOutstanding = (loan.outstandingPrincipalPaise - principalPaise).coerceAtLeast(0L)
            val newPrincipalPaid = loan.principalPaidPaise + principalPaise
            val newInterestPaid = loan.interestPaidPaise + interestPaise
            val remaining = if (newOutstanding == 0L || isEarlyClosure) 0L else (loan.remainingInstallments - 1L).coerceAtLeast(0L)
            val status = if (newOutstanding == 0L || isEarlyClosure) "CLOSED" else "ACTIVE"

            wsRef.collection("loans").document(loan.id).update(
                mapOf(
                    "outstandingPrincipalPaise" to newOutstanding,
                    "principalPaidPaise" to newPrincipalPaid,
                    "interestPaidPaise" to newInterestPaid,
                    "remainingInstallments" to remaining,
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (installment != null) {
                wsRef.collection("loanInstallments").document(installment.id).update(
                    mapOf(
                        "principalPaise" to principalPaise,
                        "interestPaise" to interestPaise,
                        "feePaise" to feePaise,
                        "totalPaise" to totalPaise,
                        "status" to if (isEarlyClosure) "PREPAID" else "PAID",
                        "linkedTransactionId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(txId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.id}/loans/${loan.id}")
            Result.failure(e)
        }
    }

    suspend fun saveBudget(
        workspace: Workspace,
        monthKey: String,
        category: String,
        overall: Boolean,
        limitPaise: Long,
        rolloverEnabled: Boolean,
        rolloverAmountPaise: Long = 0L
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/budgets"
        return try {
            require(limitPaise > 0L) { "Budget limit must be positive." }
            val safeKey = "${monthKey}_${if (overall) "OVERALL" else category.replace(Regex("[^a-zA-Z0-9_]"), "_")}"
            val docRef = db.collection("workspaces").document(workspace.id).collection("budgets").document(safeKey)
            val members = workspace.memberUids.ifEmpty { listOf(uid) }
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "limitPaise" to limitPaise,
                        "rolloverEnabled" to rolloverEnabled,
                        "rolloverAmountPaise" to rolloverAmountPaise.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "monthKey" to monthKey,
                        "category" to if (overall) "OVERALL" else category,
                        "overall" to overall,
                        "limitPaise" to limitPaise,
                        "rolloverEnabled" to rolloverEnabled,
                        "rolloverAmountPaise" to rolloverAmountPaise.coerceAtLeast(0L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveRecurringRule(
        workspace: Workspace,
        title: String,
        amountPaise: Long,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        category: String,
        paymentMethod: PaymentMethod,
        linkedAccountId: String,
        reminderDaysBefore: Long
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/recurringRules"
        return try {
            require(title.trim().isNotEmpty()) { "Bill/payment title is required." }
            require(amountPaise > 0L) { "Amount must be positive." }
            val members = workspace.memberUids.ifEmpty { listOf(uid) }
            db.collection("workspaces").document(workspace.id).collection("recurringRules").document()
                .set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "title" to title.trim().take(80),
                        "amountPaise" to amountPaise,
                        "frequency" to frequency.name,
                        "nextDueEpochMs" to nextDueEpochMs,
                        "startEpochMs" to nextDueEpochMs,
                        "endEpochMs" to 0L,
                        "category" to category.ifBlank { "Other" },
                        "paymentMethod" to paymentMethod.name,
                        "linkedAccountId" to linkedAccountId,
                        "active" to true,
                        "reminderDaysBefore" to reminderDaysBefore.coerceIn(0L, 30L),
                        "lastDraftEpochMs" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRecurringRuleActive(workspace: Workspace, ruleId: String, active: Boolean): Result<Unit> {
        requireUserId()
        val path = "workspaces/${workspace.id}/recurringRules/$ruleId"
        return try {
            db.document(path).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRecurringRule(workspace: Workspace, ruleId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/${workspace.id}/recurringRules/$ruleId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Generates DRAFT transactions for due recurring payments (never marks paid automatically).
     */
    suspend fun generateDueRecurringDrafts(
        workspace: Workspace,
        rules: List<RecurringRule>,
        existingTransactions: List<LedgerTransaction>
    ): Result<Int> {
        val uid = requireUserId()
        val now = System.currentTimeMillis()
        var created = 0
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            val members = workspace.memberUids.ifEmpty { listOf(uid) }
            for (rule in rules) {
                if (!rule.active) continue
                val due = rule.nextDueEpochMs
                if (due <= now + 86_400_000L && rule.lastDraftEpochMs < due) {
                    val idemp = "recurring_${rule.id}_$due"
                    if (existingTransactions.none { it.idempotencyKey == idemp }) {
                        val draftTx = LedgerTransaction(
                            workspaceId = workspace.id,
                            ownerUid = workspace.ownerUid,
                            memberUids = members,
                            transactionEpochMs = due,
                            dateLabel = MoneyUtils.formatDateDdMmmYyyy(due),
                            timeLabel = "09:00",
                            monthKey = MoneyUtils.monthKeyFromEpoch(due),
                            amountPaise = rule.amountPaise,
                            transactionType = TransactionType.EXPENSE.name,
                            mainCategory = rule.category,
                            paymentMethod = rule.paymentMethod,
                            upiApp = UpiApp.NONE.name,
                            sourceAccountId = rule.linkedAccountId,
                            merchant = rule.title,
                            description = "Draft bill: ${rule.title}",
                            transactionSource = TransactionSource.RECURRING_DRAFT.name,
                            idempotencyKey = idemp,
                            status = TransactionStatus.DRAFT.name
                        )
                        wsRef.collection("transactions").document().set(buildTransactionCreateMap(draftTx)).await()
                        created++
                    }
                    val nextDue = advanceRecurringDate(due, MoneyUtils.safeEnum(rule.frequency, RecurringFrequency.MONTHLY))
                    wsRef.collection("recurringRules").document(rule.id).update(
                        mapOf(
                            "lastDraftEpochMs" to due,
                            "nextDueEpochMs" to nextDue,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    emitNotification(
                        workspace = workspace,
                        type = if (due < now) NotificationType.OVERDUE_PAYMENT else NotificationType.DUE_BILL,
                        title = if (due < now) "Overdue Bill Draft: ${rule.title}" else "Bill Due: ${rule.title}",
                        message = "Draft of ${MoneyUtils.formatInr(rule.amountPaise)} created. Confirm payment once paid.",
                        actionRoute = "recurring",
                        dedupeKey = "bill_${rule.id}_$due"
                    )
                }
            }
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "workspaces/${workspace.id}/recurringRules")
            Result.failure(e)
        }
    }

    suspend fun createSavingsGoal(
        workspace: Workspace,
        goalName: String,
        goalType: com.example.domain.GoalType,
        targetPaise: Long,
        targetDateEpochMs: Long,
        linkedAccountId: String
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/savingsGoals"
        return try {
            require(goalName.trim().isNotEmpty()) { "Goal name is required." }
            require(targetPaise > 0L) { "Target amount must be positive." }
            val members = workspace.memberUids.ifEmpty { listOf(uid) }
            db.collection("workspaces").document(workspace.id).collection("savingsGoals").document()
                .set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "goalName" to goalName.trim().take(80),
                        "goalType" to goalType.name,
                        "targetPaise" to targetPaise,
                        "allocatedPaise" to 0L,
                        "targetDateEpochMs" to targetDateEpochMs,
                        "linkedAccountId" to linkedAccountId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun runLedgerReconciliation(
        workspace: Workspace,
        accounts: List<FinancialAccount>,
        journalEntries: List<JournalEntry>,
        repairBalances: Boolean
    ): Result<ReconciliationRun> {
        val uid = requireUserId()
        val wsRef = db.collection("workspaces").document(workspace.id)
        val path = "workspaces/${workspace.id}/reconciliationRuns"
        return try {
            val expectedMap = AccountingEngine.computeReconciledBalances(accounts, journalEntries)
            var mismatches = 0L
            var repaired = 0L
            val members = workspace.memberUids.ifEmpty { listOf(uid) }

            for (acc in accounts) {
                val expected = expectedMap[acc.id] ?: acc.openingBalancePaise
                val mismatch = expected != acc.currentBalancePaise
                if (mismatch) mismatches++
                if (mismatch && repairBalances) {
                    wsRef.collection("accounts").document(acc.id).update(
                        mapOf(
                            "currentBalancePaise" to expected,
                            "reconciledStatus" to "RECONCILED",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    repaired++
                } else {
                    val status = if (mismatch) "MISMATCH" else "RECONCILED"
                    if (acc.reconciledStatus != status) {
                        wsRef.collection("accounts").document(acc.id).update(
                            mapOf(
                                "reconciledStatus" to status,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }

            val summary = "Checked ${accounts.size} accounts: $mismatches mismatch(es), $repaired repaired."
            val runRef = wsRef.collection("reconciliationRuns").document()
            runRef.set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to members,
                    "checkedAccounts" to accounts.size.toLong(),
                    "mismatchesFound" to mismatches,
                    "repairedAccounts" to repaired,
                    "summary" to summary,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(
                ReconciliationRun(
                    id = runRef.id,
                    workspaceId = workspace.id,
                    ownerUid = workspace.ownerUid,
                    memberUids = members,
                    checkedAccounts = accounts.size.toLong(),
                    mismatchesFound = mismatches,
                    repairedAccounts = repaired,
                    summary = summary
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(workspaceId: String, notificationId: String): Result<Unit> {
        requireUserId()
        val path = "workspaces/$workspaceId/notifications/$notificationId"
        return try {
            db.collection("workspaces").document(workspaceId)
                .collection("notifications").document(notificationId)
                .update(
                    mapOf(
                        "read" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun emitNotification(
        workspace: Workspace,
        type: NotificationType,
        title: String,
        message: String,
        actionRoute: String,
        dedupeKey: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        val members = workspace.memberUids.ifEmpty { listOf(uid) }
        val docId = dedupeKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        try {
            val notifRef = db.collection("workspaces").document(workspace.id)
                .collection("notifications").document(docId)
            if (!notifRef.get().await().exists()) {
                notifRef.set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberUids" to members,
                        "type" to type.name,
                        "title" to title.take(120),
                        "message" to message.take(400),
                        "read" to false,
                        "actionRoute" to actionRoute.take(80),
                        "dedupeKey" to dedupeKey.take(160),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Prepare emailQueue record only if opted in; actual delivery requires future trusted SMTP backend
            val profileSnap = db.collection("users").document(uid).get().await()
            val profile = profileSnap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val recipient = profile?.email?.trim().orEmpty()
            if (profile?.emailNotificationsEnabled == true && recipient.contains("@") && recipient.length >= 3) {
                enqueueEmailReminderInternal(
                    workspace = workspace,
                    members = members,
                    recipientEmail = recipient,
                    type = type,
                    subject = "[Shivam Ledger] ${title.take(120)}",
                    body = message.take(900),
                    dedupeKey = dedupeKey
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "workspaces/${workspace.id}/notifications/$docId")
        }
    }

    private suspend fun enqueueEmailReminderInternal(
        workspace: Workspace,
        members: List<String>,
        recipientEmail: String,
        type: NotificationType,
        subject: String,
        body: String,
        dedupeKey: String
    ) {
        val docId = "eq_${dedupeKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")}".take(120)
        val docRef = db.collection("workspaces").document(workspace.id)
            .collection("emailQueue").document(docId)
        val existing = docRef.get().await()
        if (existing.exists()) return
        docRef.set(
            mapOf(
                "workspaceId" to workspace.id,
                "ownerUid" to workspace.ownerUid,
                "memberUids" to members,
                "recipientEmail" to recipientEmail.take(160),
                "notificationType" to type.name,
                "subject" to subject.take(160),
                "body" to body.take(1000),
                "status" to "PENDING_BACKEND",
                "dedupeKey" to dedupeKey.take(160),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    private suspend fun checkBudgetThresholds(
        workspace: Workspace,
        monthKey: String,
        category: String,
        existingTransactions: List<LedgerTransaction>,
        budgets: List<MonthlyBudget>
    ) {
        val monthTxs = existingTransactions.filter { it.monthKey == monthKey }
        val catBudget = budgets.firstOrNull { it.monthKey == monthKey && !it.overall && it.category.equals(category, ignoreCase = true) }
        if (catBudget != null) {
            val spent = monthTxs.filter { it.mainCategory.equals(category, ignoreCase = true) }
                .sumOf { AccountingEngine.expenseImpactPaise(it) }
            val limit = catBudget.limitPaise + catBudget.rolloverAmountPaise
            if (spent >= limit) {
                emitNotification(
                    workspace = workspace,
                    type = NotificationType.OVERSPENDING,
                    title = "Budget Exceeded: $category",
                    message = "Spent ${MoneyUtils.formatInr(spent)} of ${MoneyUtils.formatInr(limit)} in ${MoneyUtils.formatMonthDisplay(monthKey)}.",
                    actionRoute = "budgets",
                    dedupeKey = "budget_over_${monthKey}_$category"
                )
            } else if (spent * 100 >= limit * 80) {
                emitNotification(
                    workspace = workspace,
                    type = NotificationType.BUDGET_WARNING,
                    title = "80% Budget Alert: $category",
                    message = "Spent ${MoneyUtils.formatInr(spent)} of ${MoneyUtils.formatInr(limit)}.",
                    actionRoute = "budgets",
                    dedupeKey = "budget_warn_${monthKey}_$category"
                )
            }
        }
    }

    private fun advanceRecurringDate(fromMs: Long, freq: RecurringFrequency): Long {
        val cal = Calendar.getInstance(MoneyUtils.INDIA_TIMEZONE).apply { timeInMillis = fromMs }
        when (freq) {
            RecurringFrequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            RecurringFrequency.MONTHLY -> cal.add(Calendar.MONTH, 1)
            RecurringFrequency.QUARTERLY -> cal.add(Calendar.MONTH, 3)
            RecurringFrequency.YEARLY -> cal.add(Calendar.YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun buildTransactionCreateMap(tx: LedgerTransaction): Map<String, Any> {
        return mapOf(
            "workspaceId" to tx.workspaceId,
            "ownerUid" to tx.ownerUid,
            "memberUids" to tx.memberUids,
            "transactionEpochMs" to tx.transactionEpochMs,
            "dateLabel" to tx.dateLabel.take(32),
            "timeLabel" to tx.timeLabel.take(16),
            "monthKey" to tx.monthKey.take(7),
            "amountPaise" to tx.amountPaise,
            "transactionType" to tx.transactionType,
            "mainCategory" to tx.mainCategory.ifBlank { "Other" }.take(64),
            "subcategory" to tx.subcategory.take(64),
            "paymentMethod" to tx.paymentMethod,
            "upiApp" to tx.upiApp,
            "sourceAccountId" to tx.sourceAccountId,
            "destinationAccountId" to tx.destinationAccountId,
            "merchant" to tx.merchant.take(100),
            "recipient" to tx.recipient.take(100),
            "description" to tx.description.take(240),
            "notes" to tx.notes.take(500),
            "tags" to tx.tags.take(15),
            "transactionSource" to tx.transactionSource,
            "referenceNumber" to tx.referenceNumber.take(100),
            "importBatchId" to tx.importBatchId,
            "idempotencyKey" to tx.idempotencyKey.take(160),
            "status" to tx.status,
            "reversedTransactionId" to tx.reversedTransactionId,
            "linkedLoanId" to tx.linkedLoanId,
            "linkedGoalId" to tx.linkedGoalId,
            "principalPaise" to tx.principalPaise,
            "interestPaise" to tx.interestPaise,
            "feePaise" to tx.feePaise,
            "salaryBasicPaise" to tx.salaryBasicPaise,
            "salaryAllowancesPaise" to tx.salaryAllowancesPaise,
            "salaryDeductionsPaise" to tx.salaryDeductionsPaise,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}
