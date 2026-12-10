package com.example.data

import android.util.Log
import com.example.core.MoneyUtils
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.CategoryRule
import com.example.domain.ClassifiedStatementRow
import com.example.domain.LedgerTransaction
import com.example.domain.NotificationType
import com.example.domain.PaymentMethod
import com.example.domain.StatementImportBatch
import com.example.domain.StatementParseResult
import com.example.domain.StatementParserEngine
import com.example.domain.StatementRawRow
import com.example.domain.StatementReviewRow
import com.example.domain.TransactionSource
import com.example.domain.TransactionType
import com.example.domain.UpiApp
import com.example.domain.Workspace
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

class StatementImportRepository(
    private val db: FirebaseFirestore,
    private val financeRepository: FinanceRepository,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before importing statements.")
    }

    private val aiSchema = Schema.obj(
        properties = mapOf(
            "rows" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "rowRef" to Schema.string(),
                        "merchant" to Schema.string(),
                        "category" to Schema.string(),
                        "transactionType" to Schema.enumeration(
                            listOf("EXPENSE", "INCOME", "BANK_TRANSFER", "CASH_TRANSFER", "LOAN_REPAYMENT", "REFUND", "CREDIT_CARD_SETTLEMENT")
                        ),
                        "confidence" to Schema.integer(),
                        "reason" to Schema.string()
                    )
                )
            )
        )
    )

    private fun aiConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = aiSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryAiModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = aiConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackAiModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = aiConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                listOf("unavailable", "overloaded", "high demand", "quota", "rate limit").any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithAiFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(25_000L) { block(primaryAiModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w("StatementAI", "Primary Gemini model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w("StatementAI", "Primary Gemini transient failure; falling back", e)
        }
        return withTimeout(35_000L) { block(fallbackAiModel) }
    }

    fun observeStatementImports(workspaceId: String, currentUserId: String): Flow<List<StatementImportBatch>> = flow {
        if (auth.currentUser?.uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "workspaces/$workspaceId/statementImports"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("statementImports")
                .whereArrayContains("statementAllowedUids", currentUserId)
                .snapshots()
                .map { snap -> snap.toObjects(StatementImportBatch::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeReviewRows(workspaceId: String, importId: String, currentUserId: String): Flow<List<StatementReviewRow>> = flow {
        if (auth.currentUser?.uid.isNullOrBlank() || importId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "workspaces/$workspaceId/statementImports/$importId/reviewRows"
        emitAll(
            db.collection("workspaces").document(workspaceId)
                .collection("statementImports").document(importId)
                .collection("reviewRows")
                .whereArrayContains("statementAllowedUids", currentUserId)
                .snapshots()
                .map { snap -> snap.toObjects(StatementReviewRow::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRawRows(workspaceId: String, importId: String, currentUserId: String): Flow<List<StatementRawRow>> = flow {
        if (auth.currentUser?.uid.isNullOrBlank() || importId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "workspaces/$workspaceId/statementImports/$importId/rawRows"
        emitAll(
            db.collection("workspaces").document(workspaceId)
                .collection("statementImports").document(importId)
                .collection("rawRows")
                .whereArrayContains("statementAllowedUids", currentUserId)
                .snapshots()
                .map { snap -> snap.toObjects(StatementRawRow::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun processParsedStatement(
        workspace: Workspace,
        fileName: String,
        bankName: String,
        accountId: String,
        periodLabel: String,
        parseResult: StatementParseResult,
        userRules: List<CategoryRule>,
        existingTransactions: List<LedgerTransaction>,
        useAiAssistanceWithConsent: Boolean
    ): Result<String> {
        val uid = requireUserId()
        val wsRef = db.collection("workspaces").document(workspace.id)
        val batchRef = wsRef.collection("statementImports").document()
        val allowedUids = listOf(workspace.ownerUid)

        return try {
            if (parseResult.rows.isEmpty()) {
                // Record failed extraction safely without logging raw passwords or sensitive body
                batchRef.set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "statementAllowedUids" to allowedUids,
                        "fileName" to fileName.take(160),
                        "bankName" to bankName.take(80),
                        "accountId" to accountId,
                        "fileFormat" to parseResult.format,
                        "periodLabel" to periodLabel.ifBlank { "Custom" }.take(64),
                        "extractionStatus" to "FAILED",
                        "openingBalancePaise" to 0L,
                        "creditsTotalPaise" to 0L,
                        "debitsTotalPaise" to 0L,
                        "statementClosingPaise" to 0L,
                        "calculatedClosingPaise" to 0L,
                        "balanceMismatch" to false,
                        "autoApprovedCount" to 0L,
                        "reviewRequiredCount" to 0L,
                        "duplicateCount" to 0L,
                        "errorSummary" to parseResult.errorMessage.ifBlank { "No extractable rows found." }.take(400),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                financeRepository.emitNotification(
                    workspace = workspace,
                    type = NotificationType.IMPORT_FAILED,
                    title = "Statement Extraction Failed",
                    message = "$fileName: ${parseResult.errorMessage}",
                    actionRoute = "statements",
                    dedupeKey = "import_failed_${batchRef.id}"
                )
                return Result.failure(IllegalStateException(parseResult.errorMessage))
            }

            var classified = StatementParserEngine.classifyAndCheckDuplicates(
                rawRows = parseResult.rows,
                accountId = accountId,
                balanceMismatch = parseResult.balanceMismatch,
                autoApproveEnabled = workspace.autoApproveEnabled,
                autoApproveThreshold = workspace.autoApproveThreshold.toInt(),
                userRules = userRules,
                existingTransactions = existingTransactions
            )

            if (useAiAssistanceWithConsent) {
                val uncertain = classified.filter { !it.autoApproveEligible && it.duplicateCandidateId.isBlank() }.take(25)
                if (uncertain.isNotEmpty()) {
                    classified = enrichWithGeminiConsent(classified, uncertain)
                }
            }

            var autoApproved = 0L
            var reviewRequired = 0L
            var duplicates = 0L

            // Write immutable raw rows & review queue rows
            batchRef.set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "statementAllowedUids" to allowedUids,
                    "fileName" to fileName.take(160),
                    "bankName" to bankName.take(80),
                    "accountId" to accountId,
                    "fileFormat" to parseResult.format,
                    "periodLabel" to periodLabel.ifBlank { "Statement" }.take(64),
                    "extractionStatus" to "NEEDS_REVIEW",
                    "openingBalancePaise" to parseResult.openingBalancePaise,
                    "creditsTotalPaise" to parseResult.creditsTotalPaise,
                    "debitsTotalPaise" to parseResult.debitsTotalPaise,
                    "statementClosingPaise" to parseResult.statementClosingPaise,
                    "calculatedClosingPaise" to parseResult.calculatedClosingPaise,
                    "balanceMismatch" to parseResult.balanceMismatch,
                    "autoApprovedCount" to 0L,
                    "reviewRequiredCount" to 0L,
                    "duplicateCount" to 0L,
                    "errorSummary" to if (parseResult.balanceMismatch) "Statement closing balance does not match Opening + Credits - Debits." else "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            for (item in classified) {
                val rawRef = batchRef.collection("rawRows").document()
                val raw = item.raw
                rawRef.set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "statementAllowedUids" to allowedUids,
                        "importBatchId" to batchRef.id,
                        "rowRef" to raw.rowRef.take(64),
                        "rawDate" to raw.rawDate.take(40),
                        "valueDate" to raw.valueDate.take(40),
                        "rawNarration" to raw.narration.take(500),
                        "debitPaise" to raw.debitPaise,
                        "creditPaise" to raw.creditPaise,
                        "balancePaise" to raw.balancePaise,
                        "referenceNumber" to raw.referenceNumber.take(120),
                        "parseError" to raw.parseError.take(240),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                val isCredit = raw.creditPaise > 0L
                val amountPaise = if (isCredit) raw.creditPaise else raw.debitPaise
                var postedTxId = ""
                val reviewStatus = when {
                    item.duplicateCandidateId.isNotBlank() -> {
                        duplicates++
                        "DUPLICATE"
                    }
                    item.autoApproveEligible -> {
                        val idemp = "stmt_${accountId}_${raw.epochMs}_${amountPaise}_${raw.rowRef}"
                        val res = financeRepository.postTransaction(
                            workspace = workspace,
                            draft = LedgerTransaction(
                                transactionEpochMs = raw.epochMs,
                                amountPaise = amountPaise,
                                transactionType = item.suggestedType.name,
                                mainCategory = item.suggestedCategory,
                                subcategory = item.suggestedSubcategory,
                                paymentMethod = item.suggestedPaymentMethod.name,
                                upiApp = if (item.suggestedPaymentMethod == PaymentMethod.UPI) UpiApp.OTHER.name else UpiApp.NONE.name,
                                sourceAccountId = accountId,
                                merchant = item.suggestedMerchant,
                                description = raw.narration.take(200),
                                notes = "Auto-approved (${item.classificationConfidence}%): ${item.reason}",
                                transactionSource = TransactionSource.STATEMENT_AUTO.name,
                                referenceNumber = raw.referenceNumber,
                                importBatchId = batchRef.id,
                                idempotencyKey = idemp
                            ),
                            existingTransactions = existingTransactions
                        )
                        if (res.isSuccess) {
                            postedTxId = res.getOrThrow()
                            autoApproved++
                            "AUTO_APPROVED"
                        } else {
                            reviewRequired++
                            "NEEDS_REVIEW"
                        }
                    }
                    else -> {
                        reviewRequired++
                        "NEEDS_REVIEW"
                    }
                }

                batchRef.collection("reviewRows").document().set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "statementAllowedUids" to allowedUids,
                        "importBatchId" to batchRef.id,
                        "rawRowId" to rawRef.id,
                        "rawDate" to raw.rawDate.take(40),
                        "rawNarration" to raw.narration.take(500),
                        "amountPaise" to amountPaise,
                        "direction" to if (isCredit) "CREDIT" else "DEBIT",
                        "statementBalancePaise" to raw.balancePaise,
                        "referenceNumber" to raw.referenceNumber.take(120),
                        "suggestedMerchant" to item.suggestedMerchant.take(100),
                        "suggestedType" to item.suggestedType.name,
                        "suggestedCategory" to item.suggestedCategory.take(64),
                        "suggestedSubcategory" to item.suggestedSubcategory.take(64),
                        "suggestedPaymentMethod" to item.suggestedPaymentMethod.name,
                        "assignedAccountId" to accountId,
                        "destinationAccountId" to "",
                        "extractionConfidence" to raw.extractionConfidence.toLong(),
                        "classificationConfidence" to item.classificationConfidence.toLong(),
                        "classificationReason" to item.reason.take(240),
                        "duplicateCandidateId" to item.duplicateCandidateId,
                        "reviewStatus" to reviewStatus,
                        "postedTransactionId" to postedTxId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val finalStatus = if (reviewRequired == 0L && !parseResult.balanceMismatch) "COMPLETED" else "NEEDS_REVIEW"
            batchRef.update(
                mapOf(
                    "extractionStatus" to finalStatus,
                    "autoApprovedCount" to autoApproved,
                    "reviewRequiredCount" to reviewRequired,
                    "duplicateCount" to duplicates,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            financeRepository.emitNotification(
                workspace = workspace,
                type = if (reviewRequired > 0L) NotificationType.REVIEW_REQUIRED else NotificationType.IMPORT_COMPLETED,
                title = if (reviewRequired > 0L) "Statement Needs Review" else "Statement Imported",
                message = "$fileName: $autoApproved auto-approved, $reviewRequired need review, $duplicates duplicate(s).",
                actionRoute = "statements",
                dedupeKey = "import_done_${batchRef.id}"
            )

            wsRef.collection("auditLogs").document().set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                    "actorUid" to uid,
                    "action" to "STATEMENT_IMPORTED",
                    "targetType" to "STATEMENT_IMPORT",
                    "targetId" to batchRef.id,
                    "summary" to "Imported $fileName ($bankName): auto=$autoApproved, review=$reviewRequired, dup=$duplicates".take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(batchRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "workspaces/${workspace.id}/statementImports")
            Result.failure(e)
        }
    }

    suspend fun approveReviewRow(
        workspace: Workspace,
        row: StatementReviewRow,
        editedType: TransactionType,
        editedCategory: String,
        editedMerchant: String,
        editedMethod: PaymentMethod,
        destinationAccountId: String,
        saveRuleForMerchant: Boolean,
        existingTransactions: List<LedgerTransaction>
    ): Result<String> {
        requireUserId()
        return try {
            val epochMs = System.currentTimeMillis()
            val idemp = "stmt_rev_${row.importBatchId}_${row.id}"
            val res = financeRepository.postTransaction(
                workspace = workspace,
                draft = LedgerTransaction(
                    transactionEpochMs = epochMs,
                    amountPaise = row.amountPaise,
                    transactionType = editedType.name,
                    mainCategory = editedCategory,
                    subcategory = row.suggestedSubcategory,
                    paymentMethod = editedMethod.name,
                    upiApp = if (editedMethod == PaymentMethod.UPI) UpiApp.OTHER.name else UpiApp.NONE.name,
                    sourceAccountId = row.assignedAccountId,
                    destinationAccountId = destinationAccountId,
                    merchant = editedMerchant,
                    description = row.rawNarration.take(200),
                    notes = "Approved from statement review (${row.rawDate})",
                    transactionSource = TransactionSource.STATEMENT_REVIEW.name,
                    referenceNumber = row.referenceNumber,
                    importBatchId = row.importBatchId,
                    idempotencyKey = idemp
                ),
                existingTransactions = existingTransactions
            )
            if (res.isFailure) return res
            val txId = res.getOrThrow()

            db.collection("workspaces").document(workspace.id)
                .collection("statementImports").document(row.importBatchId)
                .collection("reviewRows").document(row.id)
                .update(
                    mapOf(
                        "suggestedType" to editedType.name,
                        "suggestedCategory" to editedCategory.take(64),
                        "suggestedMerchant" to editedMerchant.take(100),
                        "suggestedPaymentMethod" to editedMethod.name,
                        "destinationAccountId" to destinationAccountId,
                        "reviewStatus" to "APPROVED",
                        "postedTransactionId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            if (saveRuleForMerchant && editedMerchant.isNotBlank()) {
                val kind = when (editedType) {
                    TransactionType.INCOME -> "INCOME"
                    TransactionType.BANK_TRANSFER, TransactionType.CASH_TRANSFER -> "TRANSFER"
                    else -> "EXPENSE"
                }
                financeRepository.saveCategoryRule(workspace, editedCategory, "", kind, editedMerchant)
            }
            Result.success(txId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.id}/statementImports/${row.importBatchId}/reviewRows/${row.id}")
            Result.failure(e)
        }
    }

    suspend fun updateReviewRowStatus(
        workspace: Workspace,
        row: StatementReviewRow,
        newStatus: String
    ): Result<Unit> {
        requireUserId()
        val path = "workspaces/${workspace.id}/statementImports/${row.importBatchId}/reviewRows/${row.id}"
        return try {
            db.document(path).update(
                mapOf(
                    "reviewStatus" to newStatus,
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

    private suspend fun enrichWithGeminiConsent(
        allRows: List<ClassifiedStatementRow>,
        uncertain: List<ClassifiedStatementRow>
    ): List<ClassifiedStatementRow> {
        return try {
            val prompt = buildString {
                appendLine("Classify these Indian bank statement rows into JSON. Only suggest category and transactionType; never invent amounts.")
                for (u in uncertain) {
                    appendLine("rowRef=${u.raw.rowRef} | dir=${if (u.raw.creditPaise > 0) "CREDIT" else "DEBIT"} | narration=${u.raw.narration.take(120)}")
                }
            }
            val jsonText = runWithAiFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (jsonText.isBlank()) return allRows
            val obj = JSONObject(jsonText)
            val arr = obj.optJSONArray("rows") ?: return allRows
            val aiMap = mutableMapOf<String, Triple<String, String, Int>>()
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val ref = r.optString("rowRef")
                val cat = r.optString("category", "Other")
                val type = r.optString("transactionType", "EXPENSE")
                val conf = r.optInt("confidence", 80).coerceIn(0, 94) // AI suggestions require manual confirmation unless deterministic
                aiMap[ref] = Triple(cat, type, conf)
            }
            allRows.map { item ->
                val ai = aiMap[item.raw.rowRef] ?: return@map item
                item.copy(
                    suggestedCategory = ai.first,
                    suggestedType = MoneyUtils.safeEnum(ai.second, item.suggestedType),
                    classificationConfidence = ai.third,
                    reason = "AI-assisted suggestion (${ai.third}%) — confirm in review",
                    autoApproveEligible = false
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("StatementAI", "AI enrichment skipped due to error: ${e.message}")
            allRows
        }
    }
}
