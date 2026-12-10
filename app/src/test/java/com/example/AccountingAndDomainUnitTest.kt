package com.example

import com.example.core.MoneyUtils
import com.example.core.ReminderQuietHours
import com.example.domain.AccountType
import com.example.domain.AccountingEngine
import com.example.domain.CategoryRule
import com.example.domain.EmailQueueItem
import com.example.domain.FinancialAccount
import com.example.domain.InterestType
import com.example.domain.JournalEntry
import com.example.domain.LedgerTransaction
import com.example.domain.LoanAmortizationEngine
import com.example.domain.StatementParserEngine
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingAndDomainUnitTest {

    @Test
    fun `paise parsing and indian grouping format correctly`() {
        assertEquals(12345678L, MoneyUtils.parseRupeesToPaise("1,23,456.78"))
        assertEquals(500000L, MoneyUtils.parseRupeesToPaise("₹5,000"))
        assertNull(MoneyUtils.parseRupeesToPaise("12.345")) // sub-paise rejected
        assertEquals("₹12,34,567.89", MoneyUtils.formatInr(123456789L))
        assertEquals("-₹500.00", MoneyUtils.formatInr(-50000L))
    }

    @Test
    fun `transfers and cc settlements do not inflate expense or income`() {
        val transfer = LedgerTransaction(
            id = "t1",
            amountPaise = 250000L,
            transactionType = TransactionType.BANK_TRANSFER.name,
            sourceAccountId = "hdfc",
            destinationAccountId = "sbi",
            status = TransactionStatus.POSTED.name
        )
        assertEquals(0L, AccountingEngine.expenseImpactPaise(transfer))
        assertEquals(0L, AccountingEngine.incomeImpactPaise(transfer))
        val plan = AccountingEngine.buildPostingPlan(transfer)
        assertEquals(-250000L, plan.accountBalanceDeltas["hdfc"])
        assertEquals(250000L, plan.accountBalanceDeltas["sbi"])

        val settlement = LedgerTransaction(
            id = "t2",
            amountPaise = 100000L,
            transactionType = TransactionType.CREDIT_CARD_SETTLEMENT.name,
            sourceAccountId = "hdfc",
            destinationAccountId = "cc1",
            status = TransactionStatus.POSTED.name
        )
        assertEquals(0L, AccountingEngine.expenseImpactPaise(settlement))
        assertEquals(0L, AccountingEngine.incomeImpactPaise(settlement))
    }

    @Test
    fun `loan repayment splits principal vs interest expense accurately`() {
        val emiTx = LedgerTransaction(
            id = "emi1",
            amountPaise = 1200000L,
            transactionType = TransactionType.LOAN_REPAYMENT.name,
            sourceAccountId = "hdfc",
            linkedLoanId = "loan1",
            principalPaise = 950000L,
            interestPaise = 240000L,
            feePaise = 10000L,
            status = TransactionStatus.POSTED.name
        )
        assertEquals(250000L, AccountingEngine.expenseImpactPaise(emiTx))
        val plan = AccountingEngine.buildPostingPlan(emiTx)
        assertEquals(3, plan.legs.size)
        assertEquals(-1200000L, plan.accountBalanceDeltas["hdfc"])
    }

    @Test
    fun `reconciled balances recompute accurately from opening plus journal legs`() {
        val acc = FinancialAccount(id = "hdfc", accountName = "HDFC", accountType = AccountType.SAVINGS.name, openingBalancePaise = 1000000L)
        val je1 = JournalEntry(debitAccountCode = "ASSET:hdfc", creditAccountCode = "INCOME:Salary", amountPaise = 5000000L)
        val je2 = JournalEntry(debitAccountCode = "EXPENSE:Rent", creditAccountCode = "ASSET:hdfc", amountPaise = 1500000L)
        val result = AccountingEngine.computeReconciledBalances(listOf(acc), listOf(je1, je2))
        assertEquals(4500000L, result["hdfc"])
    }

    @Test
    fun `loan amortization schedule amortizes principal down to zero`() {
        val schedule = LoanAmortizationEngine.generateSchedule(
            principalPaise = 10000000L,
            annualRateBps = 1000L,
            tenureMonths = 12,
            interestType = InterestType.REDUCING_BALANCE,
            startDateEpochMs = 1770000000000L
        )
        assertEquals(12, schedule.size)
        assertEquals(0L, schedule.last().remainingPrincipalPaise)
        assertEquals(10000000L, schedule.sumOf { it.principalPaise })
    }

    @Test
    fun `csv statement parser reconciles balances and respects 95 percent auto-approval gate`() {
        val csv = """
            Date,Narration,Ref No,Debit,Credit,Balance
            01/04/2026,NEFT/SAL/ACME CORP,UTR10000001,,75000.00,125000.00
            02/04/2026,UPI/SWIGGY ORDER,UPI99887766,450.00,,124550.00
            03/04/2026,UNKNOWN POS VENDOR 123,POS11223344,1200.00,,123350.00
            04/04/2026,ATM CASH WDL BLR,ATM44556677,5000.00,,118350.00
        """.trimIndent()

        val parsed = StatementParserEngine.parseCsvText(csv)
        assertFalse(parsed.balanceMismatch)
        assertEquals(5000000L, parsed.openingBalancePaise)
        assertEquals(11835000L, parsed.statementClosingPaise)
        assertEquals(4, parsed.rows.size)

        val classified = StatementParserEngine.classifyAndCheckDuplicates(
            rawRows = parsed.rows,
            accountId = "hdfc",
            balanceMismatch = parsed.balanceMismatch,
            autoApproveEnabled = true,
            autoApproveThreshold = 95,
            userRules = listOf(CategoryRule(mainCategory = "Salary", kind = "INCOME", merchantKeyword = "ACME CORP")),
            existingTransactions = emptyList()
        )
        assertTrue(classified[0].autoApproveEligible) // Salary rule matched (98%)
        assertTrue(classified[1].autoApproveEligible) // Swiggy matched (97%)
        assertFalse(classified[2].autoApproveEligible) // Unknown vendor -> Needs Review
        assertFalse(classified[3].autoApproveEligible) // ATM Cash Transfer -> Needs Review
    }

    @Test
    fun `quiet hours check and email queue default status behave accurately`() {
        assertTrue(ReminderQuietHours.isInQuietHours(23, 22L, 7L))
        assertTrue(ReminderQuietHours.isInQuietHours(6, 22L, 7L))
        assertFalse(ReminderQuietHours.isInQuietHours(7, 22L, 7L))
        assertFalse(ReminderQuietHours.isInQuietHours(15, 22L, 7L))
        assertFalse(ReminderQuietHours.isInQuietHours(15, 10L, 10L))

        val queueItem = EmailQueueItem(
            workspaceId = "ws1",
            ownerUid = "u1",
            recipientEmail = "shivam@example.com",
            subject = "Upcoming EMI",
            body = "Due in 2 days"
        )
        assertEquals("PENDING_BACKEND", queueItem.status)
    }
}
