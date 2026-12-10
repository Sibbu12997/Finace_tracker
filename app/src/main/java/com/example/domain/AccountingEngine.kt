package com.example.domain

import com.example.core.MoneyUtils

data class JournalLegSpec(
    val debitAccountCode: String,
    val creditAccountCode: String,
    val amountPaise: Long,
    val memo: String
)

data class PostingPlan(
    val legs: List<JournalLegSpec>,
    val accountBalanceDeltas: Map<String, Long>
)

object AccountingEngine {

    fun assetCode(accountId: String): String = "ASSET:$accountId"
    fun expenseCode(category: String): String = "EXPENSE:$category"
    fun incomeCode(category: String): String = "INCOME:$category"
    fun liabilityCode(id: String): String = "LIABILITY:$id"

    fun buildPostingPlan(tx: LedgerTransaction): PostingPlan {
        require(tx.amountPaise > 0L) { "Transaction amount must be positive paise." }
        require(tx.sourceAccountId.isNotBlank()) { "Source account is required." }

        val type = MoneyUtils.safeEnum(tx.transactionType, TransactionType.EXPENSE)
        val memo = tx.description.ifBlank { tx.merchant.ifBlank { type.label } }
        val legs = mutableListOf<JournalLegSpec>()
        val deltas = mutableMapOf<String, Long>()

        fun addDelta(accountId: String, delta: Long) {
            if (accountId.isNotBlank() && delta != 0L) {
                deltas[accountId] = (deltas[accountId] ?: 0L) + delta
            }
        }

        when (type) {
            TransactionType.EXPENSE -> {
                legs += JournalLegSpec(
                    debitAccountCode = expenseCode(tx.mainCategory.ifBlank { "Other" }),
                    creditAccountCode = assetCode(tx.sourceAccountId),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, -tx.amountPaise)
            }

            TransactionType.INCOME -> {
                legs += JournalLegSpec(
                    debitAccountCode = assetCode(tx.sourceAccountId),
                    creditAccountCode = incomeCode(tx.mainCategory.ifBlank { "Other Income" }),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, tx.amountPaise)
            }

            TransactionType.BANK_TRANSFER, TransactionType.CASH_TRANSFER -> {
                require(tx.destinationAccountId.isNotBlank()) { "Destination account is required for transfer." }
                require(tx.destinationAccountId != tx.sourceAccountId) { "Source and destination accounts must differ." }
                legs += JournalLegSpec(
                    debitAccountCode = assetCode(tx.destinationAccountId),
                    creditAccountCode = assetCode(tx.sourceAccountId),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, -tx.amountPaise)
                addDelta(tx.destinationAccountId, tx.amountPaise)
            }

            TransactionType.SAVINGS_ALLOCATION -> {
                val destCode = if (tx.destinationAccountId.isNotBlank()) {
                    addDelta(tx.destinationAccountId, tx.amountPaise)
                    assetCode(tx.destinationAccountId)
                } else {
                    "SAVINGS_GOAL:${tx.linkedGoalId.ifBlank { "GENERAL" }}"
                }
                if (tx.destinationAccountId.isNotBlank()) {
                    addDelta(tx.sourceAccountId, -tx.amountPaise)
                }
                legs += JournalLegSpec(
                    debitAccountCode = destCode,
                    creditAccountCode = assetCode(tx.sourceAccountId),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
            }

            TransactionType.LOAN_RECEIVED -> {
                val loanKey = tx.linkedLoanId.ifBlank { tx.id.ifBlank { "LOAN" } }
                legs += JournalLegSpec(
                    debitAccountCode = assetCode(tx.sourceAccountId),
                    creditAccountCode = liabilityCode(loanKey),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, tx.amountPaise)
            }

            TransactionType.LOAN_REPAYMENT -> {
                val loanKey = tx.linkedLoanId.ifBlank { "LOAN" }
                val principal = tx.principalPaise
                val interest = tx.interestPaise
                val fee = tx.feePaise
                val splitTotal = principal + interest + fee
                val effectivePrincipal = if (splitTotal == tx.amountPaise && splitTotal > 0L) {
                    principal
                } else {
                    tx.amountPaise
                }
                val effectiveInterest = if (splitTotal == tx.amountPaise) interest else 0L
                val effectiveFee = if (splitTotal == tx.amountPaise) fee else 0L

                if (effectivePrincipal > 0L) {
                    legs += JournalLegSpec(
                        debitAccountCode = liabilityCode(loanKey),
                        creditAccountCode = assetCode(tx.sourceAccountId),
                        amountPaise = effectivePrincipal,
                        memo = "$memo (Principal)"
                    )
                }
                if (effectiveInterest > 0L) {
                    legs += JournalLegSpec(
                        debitAccountCode = expenseCode("Loan Interest"),
                        creditAccountCode = assetCode(tx.sourceAccountId),
                        amountPaise = effectiveInterest,
                        memo = "$memo (Interest)"
                    )
                }
                if (effectiveFee > 0L) {
                    legs += JournalLegSpec(
                        debitAccountCode = expenseCode("Bank & Loan Fees"),
                        creditAccountCode = assetCode(tx.sourceAccountId),
                        amountPaise = effectiveFee,
                        memo = "$memo (Fee)"
                    )
                }
                addDelta(tx.sourceAccountId, -tx.amountPaise)
            }

            TransactionType.CREDIT_CARD_PURCHASE -> {
                legs += JournalLegSpec(
                    debitAccountCode = expenseCode(tx.mainCategory.ifBlank { "Shopping" }),
                    creditAccountCode = assetCode(tx.sourceAccountId),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, -tx.amountPaise)
            }

            TransactionType.CREDIT_CARD_SETTLEMENT -> {
                require(tx.destinationAccountId.isNotBlank()) { "Credit card account is required for settlement." }
                legs += JournalLegSpec(
                    debitAccountCode = assetCode(tx.destinationAccountId),
                    creditAccountCode = assetCode(tx.sourceAccountId),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, -tx.amountPaise)
                addDelta(tx.destinationAccountId, tx.amountPaise)
            }

            TransactionType.REFUND -> {
                legs += JournalLegSpec(
                    debitAccountCode = assetCode(tx.sourceAccountId),
                    creditAccountCode = expenseCode(tx.mainCategory.ifBlank { "Refund" }),
                    amountPaise = tx.amountPaise,
                    memo = memo
                )
                addDelta(tx.sourceAccountId, tx.amountPaise)
            }

            TransactionType.ADJUSTMENT -> {
                val isPositive = tx.mainCategory.equals("Credit Adjustment", ignoreCase = true)
                if (isPositive) {
                    legs += JournalLegSpec(
                        debitAccountCode = assetCode(tx.sourceAccountId),
                        creditAccountCode = "EQUITY:Reconciliation",
                        amountPaise = tx.amountPaise,
                        memo = memo
                    )
                    addDelta(tx.sourceAccountId, tx.amountPaise)
                } else {
                    legs += JournalLegSpec(
                        debitAccountCode = "EQUITY:Reconciliation",
                        creditAccountCode = assetCode(tx.sourceAccountId),
                        amountPaise = tx.amountPaise,
                        memo = memo
                    )
                    addDelta(tx.sourceAccountId, -tx.amountPaise)
                }
            }
        }

        return PostingPlan(legs = legs, accountBalanceDeltas = deltas)
    }

    /**
     * Counts true economic expenses only (excludes transfers, ATM withdrawals, credit card settlements,
     * savings allocations, and loan principal repayments; includes loan interest & fees).
     */
    fun expenseImpactPaise(tx: LedgerTransaction): Long {
        if (tx.status != TransactionStatus.POSTED.name) return 0L
        return when (MoneyUtils.safeEnum(tx.transactionType, TransactionType.EXPENSE)) {
            TransactionType.EXPENSE, TransactionType.CREDIT_CARD_PURCHASE -> tx.amountPaise
            TransactionType.LOAN_REPAYMENT -> tx.interestPaise + tx.feePaise
            TransactionType.REFUND -> -tx.amountPaise
            else -> 0L
        }
    }

    /**
     * Counts true income only (excludes loan disbursements, internal transfers, refunds).
     */
    fun incomeImpactPaise(tx: LedgerTransaction): Long {
        if (tx.status != TransactionStatus.POSTED.name) return 0L
        return when (MoneyUtils.safeEnum(tx.transactionType, TransactionType.EXPENSE)) {
            TransactionType.INCOME -> tx.amountPaise
            else -> 0L
        }
    }

    /**
     * Recomputes expected balance for each account from openingBalancePaise + all journal legs.
     */
    fun computeReconciledBalances(
        accounts: List<FinancialAccount>,
        journalEntries: List<JournalEntry>
    ): Map<String, Long> {
        val balances = accounts.associate { it.id to it.openingBalancePaise }.toMutableMap()
        for (entry in journalEntries) {
            if (entry.debitAccountCode.startsWith("ASSET:")) {
                val accId = entry.debitAccountCode.removePrefix("ASSET:")
                if (balances.containsKey(accId)) {
                    balances[accId] = (balances[accId] ?: 0L) + entry.amountPaise
                }
            }
            if (entry.creditAccountCode.startsWith("ASSET:")) {
                val accId = entry.creditAccountCode.removePrefix("ASSET:")
                if (balances.containsKey(accId)) {
                    balances[accId] = (balances[accId] ?: 0L) - entry.amountPaise
                }
            }
        }
        return balances
    }
}
