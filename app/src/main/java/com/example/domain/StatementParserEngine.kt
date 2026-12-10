package com.example.domain

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.core.MoneyUtils
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs

enum class BankTemplate(val displayName: String) {
    HDFC("HDFC Bank"),
    SBI("State Bank of India (SBI)"),
    ICICI("ICICI Bank"),
    AXIS("Axis Bank"),
    GENERIC("Other Indian Bank")
}

data class ParsedRawStatementRow(
    val rowRef: String,
    val rawDate: String,
    val valueDate: String,
    val epochMs: Long,
    val narration: String,
    val debitPaise: Long,
    val creditPaise: Long,
    val balancePaise: Long,
    val referenceNumber: String,
    val extractionConfidence: Int,
    val parseError: String = ""
)

data class ClassifiedStatementRow(
    val raw: ParsedRawStatementRow,
    val suggestedMerchant: String,
    val suggestedType: TransactionType,
    val suggestedCategory: String,
    val suggestedSubcategory: String,
    val suggestedPaymentMethod: PaymentMethod,
    val classificationConfidence: Int,
    val reason: String,
    val duplicateCandidateId: String = "",
    val autoApproveEligible: Boolean
)

data class StatementParseResult(
    val format: String,
    val rows: List<ParsedRawStatementRow>,
    val openingBalancePaise: Long,
    val creditsTotalPaise: Long,
    val debitsTotalPaise: Long,
    val statementClosingPaise: Long,
    val calculatedClosingPaise: Long,
    val balanceMismatch: Boolean,
    val rawTextPreview: String,
    val errorMessage: String = ""
)

object StatementParserEngine {

    private val DATE_PATTERNS = listOf(
        "dd/MM/yyyy", "dd-MM-yyyy", "dd/MM/yy", "dd-MM-yy",
        "dd MMM yyyy", "dd-MMM-yyyy", "yyyy-MM-dd"
    )

    fun parseFromUri(
        context: Context,
        uri: Uri,
        fileName: String,
        bankTemplate: BankTemplate,
        pdfPassword: String? = null
    ): StatementParseResult {
        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.ENGLISH)
        val format = when (ext) {
            "CSV", "TXT" -> "CSV"
            "XLSX" -> "XLSX"
            "PDF" -> "PDF"
            else -> return StatementParseResult(
                format = ext.ifBlank { "UNKNOWN" },
                rows = emptyList(),
                openingBalancePaise = 0L,
                creditsTotalPaise = 0L,
                debitsTotalPaise = 0L,
                statementClosingPaise = 0L,
                calculatedClosingPaise = 0L,
                balanceMismatch = false,
                rawTextPreview = "",
                errorMessage = "Unsupported file format .$ext. Upload PDF, CSV, or XLSX."
            )
        }

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: return StatementParseResult(
                format = format,
                rows = emptyList(),
                openingBalancePaise = 0L,
                creditsTotalPaise = 0L,
                debitsTotalPaise = 0L,
                statementClosingPaise = 0L,
                calculatedClosingPaise = 0L,
                balanceMismatch = false,
                rawTextPreview = "",
                errorMessage = "Unable to open selected statement file."
            )

        return inputStream.use { stream ->
            when (format) {
                "CSV" -> parseCsvStream(stream)
                "XLSX" -> parseXlsxStream(stream)
                "PDF" -> parsePdfStream(stream, bankTemplate, pdfPassword)
                else -> error("Unreachable")
            }
        }
    }

    fun parseCsvText(csvText: String): StatementParseResult {
        val lines = csvText.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) {
            return emptyParseResult("CSV", "Statement CSV is empty.")
        }
        val rowsGrid = lines.map { splitCsvLine(it) }
        return extractRowsFromTable("CSV", rowsGrid, csvText.take(4000))
    }

    private fun parseCsvStream(stream: InputStream): StatementParseResult {
        val text = BufferedReader(InputStreamReader(stream)).readText()
        return parseCsvText(text)
    }

    /**
     * Reads XLSX OOXML archive safely using ZipInputStream + XmlPullParser.
     * Never executes macros, VBA binaries, or spreadsheet formulas.
     */
    private fun parseXlsxStream(stream: InputStream): StatementParseResult {
        val sharedStrings = mutableListOf<String>()
        var sheetXmlBytes: ByteArray? = null

        ZipInputStream(stream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when {
                    entry.name == "xl/sharedStrings.xml" -> {
                        val bytes = zis.readBytes()
                        sharedStrings.addAll(parseSharedStringsXml(bytes))
                    }
                    entry.name == "xl/worksheets/sheet1.xml" && sheetXmlBytes == null -> {
                        sheetXmlBytes = zis.readBytes()
                    }
                    entry.name.startsWith("xl/worksheets/sheet") && sheetXmlBytes == null -> {
                        sheetXmlBytes = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sheetBytes = sheetXmlBytes
            ?: return emptyParseResult("XLSX", "No worksheet found inside XLSX file.")
        val grid = parseWorksheetXml(sheetBytes, sharedStrings)
        if (grid.isEmpty()) {
            return emptyParseResult("XLSX", "Worksheet contained no readable rows.")
        }
        val preview = grid.take(30).joinToString("\n") { it.joinToString(" | ") }
        return extractRowsFromTable("XLSX", grid, preview)
    }

    /**
     * Extracts embedded PDF text operators and matches standard Indian bank table lines.
     * Detects encrypted PDFs so password-protected PDFs can be flagged or routed to AI consent.
     */
    private fun parsePdfStream(
        stream: InputStream,
        bankTemplate: BankTemplate,
        pdfPassword: String?
    ): StatementParseResult {
        val bytes = stream.readBytes()
        if (bytes.size > 25 * 1024 * 1024) {
            return emptyParseResult("PDF", "PDF file exceeds 25 MB limit.")
        }
        val asciiHeader = bytes.take(16).toByteArray().toString(Charsets.ISO_8859_1)
        if (!asciiHeader.startsWith("%PDF-")) {
            return emptyParseResult("PDF", "Invalid PDF header.")
        }
        val rawLatin = bytes.toString(Charsets.ISO_8859_1)
        if (rawLatin.contains("/Encrypt") && pdfPassword.isNullOrBlank()) {
            return emptyParseResult(
                "PDF",
                "This PDF appears password-protected. Enter the statement password (kept in memory only) or export as CSV/XLSX."
            )
        }

        val extractedChunks = extractPdfTextStrings(rawLatin)
        val preview = extractedChunks.joinToString("\n").take(6000)
        val parsedRows = parseLinesForIndianBanks(extractedChunks, bankTemplate)
        if (parsedRows.isEmpty()) {
            return StatementParseResult(
                format = "PDF",
                rows = emptyList(),
                openingBalancePaise = 0L,
                creditsTotalPaise = 0L,
                debitsTotalPaise = 0L,
                statementClosingPaise = 0L,
                calculatedClosingPaise = 0L,
                balanceMismatch = false,
                rawTextPreview = preview,
                errorMessage = "Could not deterministically parse PDF table columns. You can retry with AI-assisted extraction (with your explicit consent) or upload CSV/XLSX."
            )
        }
        return finalizeStatementReconciliation("PDF", parsedRows, preview)
    }

    private fun extractPdfTextStrings(latinContent: String): List<String> {
        val lines = mutableListOf<String>()
        val parenRegex = Regex("\\(([^()\\\\]{2,180})\\)\\s*Tj")
        for (match in parenRegex.findAll(latinContent)) {
            val cleaned = match.groupValues[1].trim()
            if (cleaned.isNotBlank()) lines += cleaned
        }
        return lines
    }

    private fun parseLinesForIndianBanks(
        tokens: List<String>,
        @Suppress("UNUSED_PARAMETER") bankTemplate: BankTemplate
    ): List<ParsedRawStatementRow> {
        val rows = mutableListOf<ParsedRawStatementRow>()
        val dateRegex = Regex("^(\\d{2}[/-]\\d{2}[/-]\\d{2,4}|\\d{2}\\s+[A-Za-z]{3}\\s+\\d{4}).*")
        val amountRegex = Regex("([0-9,]+\\.\\d{2})")
        var idx = 1
        for (line in tokens) {
            val trimmed = line.trim()
            val dateMatch = dateRegex.find(trimmed) ?: continue
            val rawDate = dateMatch.groupValues[1]
            val epochMs = parseDateEpoch(rawDate) ?: continue
            val amounts = amountRegex.findAll(trimmed).mapNotNull {
                MoneyUtils.parseRupeesToPaise(it.groupValues[1])
            }.toList()
            if (amounts.isEmpty()) continue
            val isCredit = trimmed.contains("CR", ignoreCase = true) ||
                trimmed.contains("CREDIT", ignoreCase = true) ||
                trimmed.contains("SALARY", ignoreCase = true)
            val txAmt = amounts.first()
            val bal = if (amounts.size >= 2) amounts.last() else 0L
            rows += ParsedRawStatementRow(
                rowRef = "P$idx",
                rawDate = rawDate,
                valueDate = rawDate,
                epochMs = epochMs,
                narration = trimmed.take(400),
                debitPaise = if (isCredit) 0L else txAmt,
                creditPaise = if (isCredit) txAmt else 0L,
                balancePaise = bal,
                referenceNumber = extractReference(trimmed),
                extractionConfidence = 78
            )
            idx++
        }
        return rows
    }

    private fun extractRowsFromTable(
        format: String,
        grid: List<List<String>>,
        preview: String
    ): StatementParseResult {
        var headerIndex = -1
        var dateCol = -1
        var valueDateCol = -1
        var narrationCol = -1
        var refCol = -1
        var debitCol = -1
        var creditCol = -1
        var amountCol = -1
        var typeCol = -1
        var balanceCol = -1

        for ((rIdx, row) in grid.withIndex().take(25)) {
            val lower = row.map { it.trim().lowercase(Locale.ENGLISH) }
            val hasDate = lower.indexOfFirst { it.contains("date") && !it.contains("value") }
            val hasDesc = lower.indexOfFirst {
                it.contains("narration") || it.contains("description") || it.contains("particular") || it.contains("remark")
            }
            if (hasDate >= 0 && hasDesc >= 0) {
                headerIndex = rIdx
                dateCol = hasDate
                valueDateCol = lower.indexOfFirst { it.contains("value") && it.contains("date") }
                narrationCol = hasDesc
                refCol = lower.indexOfFirst { it.contains("ref") || it.contains("chq") || it.contains("utr") }
                debitCol = lower.indexOfFirst { it.contains("debit") || it.contains("withdrawal") || it == "dr" }
                creditCol = lower.indexOfFirst { it.contains("credit") || it.contains("deposit") || it == "cr" }
                amountCol = lower.indexOfFirst { it == "amount" || it.contains("txn amount") }
                typeCol = lower.indexOfFirst { it == "dr/cr" || it == "type" || it.contains("cr/dr") }
                balanceCol = lower.indexOfFirst { it.contains("balance") }
                break
            }
        }

        if (headerIndex < 0) {
            return emptyParseResult(
                format,
                "Could not locate Date/Narration header columns in $format statement."
            )
        }

        val parsed = mutableListOf<ParsedRawStatementRow>()
        for (i in (headerIndex + 1) until grid.size) {
            val cols = grid[i]
            val rawDate = cols.getOrNull(dateCol)?.trim().orEmpty()
            if (rawDate.isBlank()) continue
            val epochMs = parseDateEpoch(rawDate) ?: continue
            val narration = cols.getOrNull(narrationCol)?.trim().orEmpty()
            val valueDate = cols.getOrNull(valueDateCol)?.trim().orEmpty().ifBlank { rawDate }
            val ref = cols.getOrNull(refCol)?.trim().orEmpty().ifBlank { extractReference(narration) }
            val balancePaise = MoneyUtils.parseRupeesToPaise(cols.getOrNull(balanceCol).orEmpty()) ?: 0L

            var debitPaise = if (debitCol >= 0) MoneyUtils.parseRupeesToPaise(cols.getOrNull(debitCol).orEmpty()) ?: 0L else 0L
            var creditPaise = if (creditCol >= 0) MoneyUtils.parseRupeesToPaise(cols.getOrNull(creditCol).orEmpty()) ?: 0L else 0L

            if (debitPaise == 0L && creditPaise == 0L && amountCol >= 0) {
                val amt = MoneyUtils.parseRupeesToPaise(cols.getOrNull(amountCol).orEmpty()) ?: 0L
                val indicator = cols.getOrNull(typeCol)?.trim()?.uppercase(Locale.ENGLISH).orEmpty()
                if (indicator.startsWith("CR")) {
                    creditPaise = amt
                } else if (indicator.startsWith("DR")) {
                    debitPaise = amt
                } else if (amt < 0L) {
                    debitPaise = abs(amt)
                } else {
                    debitPaise = amt
                }
            }

            if (debitPaise == 0L && creditPaise == 0L) continue

            val confidence = if (narration.isNotBlank() && (debitPaise > 0L || creditPaise > 0L)) 97 else 70
            parsed += ParsedRawStatementRow(
                rowRef = "R${i + 1}",
                rawDate = rawDate,
                valueDate = valueDate,
                epochMs = epochMs,
                narration = narration.take(480),
                debitPaise = debitPaise,
                creditPaise = creditPaise,
                balancePaise = balancePaise,
                referenceNumber = ref.take(100),
                extractionConfidence = confidence
            )
        }

        if (parsed.isEmpty()) {
            return emptyParseResult(format, "No valid transaction rows found below header.")
        }
        return finalizeStatementReconciliation(format, parsed, preview)
    }

    fun finalizeStatementReconciliation(
        format: String,
        rows: List<ParsedRawStatementRow>,
        preview: String
    ): StatementParseResult {
        val credits = rows.sumOf { it.creditPaise }
        val debits = rows.sumOf { it.debitPaise }
        val first = rows.first()
        val last = rows.last()
        // Derive opening balance before the first row: first.balance - first.credit + first.debit
        val opening = if (first.balancePaise != 0L) {
            first.balancePaise - first.creditPaise + first.debitPaise
        } else 0L
        val statementClosing = last.balancePaise
        val calculatedClosing = opening + credits - debits
        val mismatch = statementClosing != 0L && abs(calculatedClosing - statementClosing) > 1L

        return StatementParseResult(
            format = format,
            rows = rows,
            openingBalancePaise = opening,
            creditsTotalPaise = credits,
            debitsTotalPaise = debits,
            statementClosingPaise = statementClosing,
            calculatedClosingPaise = calculatedClosing,
            balanceMismatch = mismatch,
            rawTextPreview = preview
        )
    }

    fun classifyAndCheckDuplicates(
        rawRows: List<ParsedRawStatementRow>,
        accountId: String,
        balanceMismatch: Boolean,
        autoApproveEnabled: Boolean,
        autoApproveThreshold: Int,
        userRules: List<CategoryRule>,
        existingTransactions: List<LedgerTransaction>
    ): List<ClassifiedStatementRow> {
        return rawRows.map { raw ->
            val isCredit = raw.creditPaise > 0L
            val amountPaise = if (isCredit) raw.creditPaise else raw.debitPaise
            val narrationUpper = raw.narration.uppercase(Locale.ENGLISH)

            // 1. Duplicate check against posted & existing transactions
            val duplicate = existingTransactions.firstOrNull { existing ->
                existing.status != TransactionStatus.REVERSED.name &&
                    existing.sourceAccountId == accountId &&
                    existing.amountPaise == amountPaise &&
                    (
                        (raw.referenceNumber.isNotBlank() && existing.referenceNumber == raw.referenceNumber) ||
                            (abs(existing.transactionEpochMs - raw.epochMs) <= 86_400_000L &&
                                normaliseNarration(existing.description) == normaliseNarration(raw.narration))
                        )
            }

            // 2. Priority 1: Explicit user-defined rules / learned corrections
            val matchedRule = userRules.firstOrNull { rule ->
                rule.merchantKeyword.isNotBlank() &&
                    narrationUpper.contains(rule.merchantKeyword.uppercase(Locale.ENGLISH))
            }

            val classification = if (matchedRule != null) {
                ClassificationGuess(
                    merchant = matchedRule.merchantKeyword,
                    type = when (matchedRule.kind) {
                        "INCOME" -> TransactionType.INCOME
                        "TRANSFER" -> TransactionType.BANK_TRANSFER
                        else -> TransactionType.EXPENSE
                    },
                    category = matchedRule.mainCategory,
                    subcategory = matchedRule.subcategory,
                    method = detectPaymentMethod(narrationUpper),
                    confidence = 98,
                    reason = "Matched your saved rule for '${matchedRule.merchantKeyword}'"
                )
            } else {
                deterministicClassify(narrationUpper, isCredit)
            }

            // 3. Auto-approval strict safety gate
            val ambiguousType = classification.type in setOf(
                TransactionType.BANK_TRANSFER,
                TransactionType.CASH_TRANSFER,
                TransactionType.LOAN_REPAYMENT,
                TransactionType.LOAN_RECEIVED,
                TransactionType.CREDIT_CARD_SETTLEMENT,
                TransactionType.REFUND
            )
            val autoApprove = autoApproveEnabled &&
                accountId.isNotBlank() &&
                raw.epochMs > 0L &&
                amountPaise > 0L &&
                raw.extractionConfidence >= autoApproveThreshold &&
                classification.confidence >= autoApproveThreshold &&
                duplicate == null &&
                !balanceMismatch &&
                (!ambiguousType || matchedRule != null)

            ClassifiedStatementRow(
                raw = raw,
                suggestedMerchant = classification.merchant,
                suggestedType = classification.type,
                suggestedCategory = classification.category,
                suggestedSubcategory = classification.subcategory,
                suggestedPaymentMethod = classification.method,
                classificationConfidence = classification.confidence,
                reason = if (duplicate != null) {
                    "Potential duplicate of existing transaction ${duplicate.dateLabel}"
                } else {
                    classification.reason
                },
                duplicateCandidateId = duplicate?.id.orEmpty(),
                autoApproveEligible = autoApprove
            )
        }
    }

    private data class ClassificationGuess(
        val merchant: String,
        val type: TransactionType,
        val category: String,
        val subcategory: String,
        val method: PaymentMethod,
        val confidence: Int,
        val reason: String
    )

    private fun deterministicClassify(narration: String, isCredit: Boolean): ClassificationGuess {
        val method = detectPaymentMethod(narration)
        return when {
            narration.contains("ATM") || narration.contains("CASH WDL") -> ClassificationGuess(
                merchant = "ATM Withdrawal",
                type = TransactionType.CASH_TRANSFER,
                category = "Cash Withdrawal",
                subcategory = "ATM",
                method = PaymentMethod.DEBIT_CARD,
                confidence = 86,
                reason = "ATM withdrawal narration — requires review to link Cash Wallet"
            )
            narration.contains("EMI") || narration.contains("LOAN") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Loan EMI"),
                type = if (isCredit) TransactionType.LOAN_RECEIVED else TransactionType.LOAN_REPAYMENT,
                category = "Loan EMI",
                subcategory = "EMI",
                method = PaymentMethod.AUTO_DEBIT,
                confidence = 82,
                reason = "Loan/EMI pattern — requires principal/interest split review"
            )
            narration.contains("CC PAY") || narration.contains("CREDIT CARD") || narration.contains("CRED") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Credit Card Bill"),
                type = TransactionType.CREDIT_CARD_SETTLEMENT,
                category = "Credit Card Settlement",
                subcategory = "",
                method = PaymentMethod.NET_BANKING,
                confidence = 80,
                reason = "Credit card settlement — requires card account linking"
            )
            isCredit && (narration.contains("SAL") || narration.contains("PAYROLL")) -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Employer Salary"),
                type = TransactionType.INCOME,
                category = "Salary",
                subcategory = "Monthly Salary",
                method = PaymentMethod.BANK_TRANSFER,
                confidence = 97,
                reason = "Salary credit pattern matched"
            )
            isCredit && narration.contains("INT") -> ClassificationGuess(
                merchant = "Bank Interest",
                type = TransactionType.INCOME,
                category = "Interest Credit",
                subcategory = "",
                method = PaymentMethod.BANK_TRANSFER,
                confidence = 96,
                reason = "Interest credit pattern matched"
            )
            isCredit && narration.contains("REFUND") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Merchant Refund"),
                type = TransactionType.REFUND,
                category = "Refund",
                subcategory = "",
                method = method,
                confidence = 78,
                reason = "Refund credit — requires review to link original expense"
            )
            isCredit -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Incoming Transfer"),
                type = TransactionType.INCOME,
                category = "Other Income",
                subcategory = "",
                method = method,
                confidence = 76,
                reason = "Generic credit — verify if income or internal transfer"
            )
            narration.contains("SWIGGY") || narration.contains("ZOMATO") -> ClassificationGuess(
                merchant = if (narration.contains("SWIGGY")) "Swiggy" else "Zomato",
                type = TransactionType.EXPENSE,
                category = "Food",
                subcategory = "Dining & Delivery",
                method = method,
                confidence = 97,
                reason = "Matched food delivery merchant"
            )
            narration.contains("BIGBASKET") || narration.contains("BLINKIT") || narration.contains("ZEPTO") || narration.contains("DMART") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Grocery Store"),
                type = TransactionType.EXPENSE,
                category = "Groceries",
                subcategory = "Daily Essentials",
                method = method,
                confidence = 97,
                reason = "Matched grocery merchant"
            )
            narration.contains("AMAZON") || narration.contains("FLIPKART") || narration.contains("MYNTRA") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Online Shopping"),
                type = TransactionType.EXPENSE,
                category = "Shopping",
                subcategory = "E-Commerce",
                method = method,
                confidence = 96,
                reason = "Matched e-commerce merchant"
            )
            narration.contains("AIRTEL") || narration.contains("JIO") || narration.contains("VI ") || narration.contains("BSNL") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Telecom"),
                type = TransactionType.EXPENSE,
                category = "Mobile",
                subcategory = "Recharge & Bills",
                method = method,
                confidence = 96,
                reason = "Matched telecom provider"
            )
            narration.contains("BESCOM") || narration.contains("MSEDCL") || narration.contains("TATA POWER") || narration.contains("ELECTRIC") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Electricity Board"),
                type = TransactionType.EXPENSE,
                category = "Electricity",
                subcategory = "Utility",
                method = method,
                confidence = 96,
                reason = "Matched electricity utility"
            )
            narration.contains("UBER") || narration.contains("OLA") || narration.contains("METRO") || narration.contains("IRCTC") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Transit"),
                type = TransactionType.EXPENSE,
                category = "Transportation",
                subcategory = "Commute",
                method = method,
                confidence = 96,
                reason = "Matched transport/travel merchant"
            )
            narration.contains("PHARM") || narration.contains("APOLLO") || narration.contains("1MG") || narration.contains("HOSPITAL") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Healthcare"),
                type = TransactionType.EXPENSE,
                category = "Healthcare",
                subcategory = "Medical",
                method = method,
                confidence = 96,
                reason = "Matched pharmacy/healthcare merchant"
            )
            narration.contains("NETFLIX") || narration.contains("SPOTIFY") || narration.contains("YOUTUBE") || narration.contains("PRIME") -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Subscription"),
                type = TransactionType.EXPENSE,
                category = "Subscriptions",
                subcategory = "Digital",
                method = method,
                confidence = 96,
                reason = "Matched digital subscription"
            )
            else -> ClassificationGuess(
                merchant = extractMerchantName(narration, "Merchant"),
                type = TransactionType.EXPENSE,
                category = "Other",
                subcategory = "",
                method = method,
                confidence = 68,
                reason = "No deterministic merchant rule matched — requires review"
            )
        }
    }

    private fun detectPaymentMethod(narration: String): PaymentMethod = when {
        narration.contains("UPI") -> PaymentMethod.UPI
        narration.contains("NEFT") || narration.contains("IMPS") || narration.contains("RTGS") -> PaymentMethod.BANK_TRANSFER
        narration.contains("POS") || narration.contains("DEBIT") || narration.contains("ATM") -> PaymentMethod.DEBIT_CARD
        narration.contains("ACH") || narration.contains("NACH") || narration.contains("ECS") -> PaymentMethod.AUTO_DEBIT
        narration.contains("CHQ") || narration.contains("CHEQUE") -> PaymentMethod.CHEQUE
        else -> PaymentMethod.BANK_TRANSFER
    }

    private fun extractMerchantName(narration: String, fallback: String): String {
        val parts = narration.split('/', '-', ' ')
            .map { it.trim() }
            .filter { it.length >= 3 && !it.all(Char::isDigit) && it !in setOf("UPI", "NEFT", "IMPS", "POS", "ACH", "DR", "CR") }
        return parts.firstOrNull()?.take(40) ?: fallback
    }

    private fun extractReference(narration: String): String {
        val match = Regex("\\b\\d{8,18}\\b").find(narration)
        return match?.value ?: ""
    }

    private fun normaliseNarration(text: String): String =
        text.lowercase(Locale.ENGLISH).replace(Regex("[^a-z0-9]"), "").take(32)

    private fun parseDateEpoch(raw: String): Long? {
        val trimmed = raw.trim()
        for (pattern in DATE_PATTERNS) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                    isLenient = false
                    timeZone = MoneyUtils.INDIA_TIMEZONE
                }
                val date = sdf.parse(trimmed)
                if (date != null) return date.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out += current.toString().trim()
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        out += current.toString().trim()
        return out
    }

    private fun parseSharedStringsXml(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(bytes.inputStream(), "UTF-8")
        var inSi = false
        val currentText = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        inSi = true
                        currentText.clear()
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi) currentText.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si") {
                        list += currentText.toString()
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(bytes.inputStream(), "UTF-8")
        var currentRow = mutableListOf<String>()
        var cellType = ""
        var inValue = false
        val valueBuilder = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> cellType = parser.getAttributeValue(null, "t").orEmpty()
                        "v", "t" -> {
                            inValue = true
                            valueBuilder.clear()
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue) valueBuilder.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v", "t" -> {
                            inValue = false
                            val raw = valueBuilder.toString()
                            val resolved = if (cellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            } else raw
                            currentRow += resolved
                        }
                        "row" -> {
                            if (currentRow.any { it.isNotBlank() }) rows += currentRow
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun emptyParseResult(format: String, error: String) = StatementParseResult(
        format = format,
        rows = emptyList(),
        openingBalancePaise = 0L,
        creditsTotalPaise = 0L,
        debitsTotalPaise = 0L,
        statementClosingPaise = 0L,
        calculatedClosingPaise = 0L,
        balanceMismatch = false,
        rawTextPreview = "",
        errorMessage = error
    )
}
