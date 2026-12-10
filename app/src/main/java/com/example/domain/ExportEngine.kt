package com.example.domain

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.core.MoneyUtils
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExportEngine {

    fun exportTransactionsCsv(
        context: Context,
        uri: Uri,
        transactions: List<LedgerTransaction>,
        accountNames: Map<String, String>
    ): Result<Int> = runCatching {
        val sb = StringBuilder()
        sb.appendLine("Date,Time,Type,Category,Subcategory,Payment Method,UPI App,Account,Merchant,Amount (INR),Reference,Status,Notes")
        for (tx in transactions) {
            val accName = accountNames[tx.sourceAccountId] ?: tx.sourceAccountId
            val amountStr = MoneyUtils.formatInr(tx.amountPaise).replace(",", "")
            sb.appendLine(
                listOf(
                    tx.dateLabel,
                    tx.timeLabel,
                    tx.transactionType,
                    tx.mainCategory,
                    tx.subcategory,
                    tx.paymentMethod,
                    tx.upiApp,
                    accName,
                    tx.merchant,
                    amountStr,
                    tx.referenceNumber,
                    tx.status,
                    tx.notes
                ).joinToString(",") { csvEscape(it) }
            )
        }
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(sb.toString().toByteArray(Charsets.UTF_8))
        } ?: error("Cannot open output stream.")
        transactions.size
    }

    fun exportTransactionsXlsx(
        context: Context,
        uri: Uri,
        transactions: List<LedgerTransaction>,
        accountNames: Map<String, String>
    ): Result<Int> = runCatching {
        val sheetRows = buildList {
            add(listOf("Date", "Time", "Type", "Category", "Method", "Account", "Merchant", "Amount (INR)", "Status"))
            for (tx in transactions) {
                add(
                    listOf(
                        tx.dateLabel,
                        tx.timeLabel,
                        tx.transactionType,
                        tx.mainCategory,
                        tx.paymentMethod,
                        accountNames[tx.sourceAccountId] ?: tx.sourceAccountId,
                        tx.merchant.ifBlank { tx.description },
                        MoneyUtils.formatInr(tx.amountPaise),
                        tx.status
                    )
                )
            }
        }
        val bytes = buildMinimalXlsx(sheetRows)
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            ?: error("Cannot open output stream.")
        transactions.size
    }

    fun exportReportPdf(
        context: Context,
        uri: Uri,
        title: String,
        periodLabel: String,
        summaryLines: List<Pair<String, String>>,
        transactions: List<LedgerTransaction>
    ): Result<Int> = runCatching {
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0D6E4F")
            textSize = 18f
            isFakeBoldText = true
        }
        val bodyPaint = Paint().apply {
            color = Color.BLACK
            textSize = 11f
        }
        val mutedPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 10f
        }

        var y = 44f
        canvas.drawText("Shivam Ledger — $title", 36f, y, titlePaint)
        y += 18f
        canvas.drawText("Period: $periodLabel  |  Currency: INR (₹)  |  Asia/Kolkata", 36f, y, mutedPaint)
        y += 24f

        for ((label, value) in summaryLines) {
            canvas.drawText("$label: $value", 36f, y, bodyPaint)
            y += 16f
        }
        y += 14f
        canvas.drawText("Posted Ledger Entries (showing up to 32 rows):", 36f, y, titlePaint.apply { textSize = 12f })
        y += 18f

        for (tx in transactions.take(32)) {
            val line = "${tx.dateLabel}  |  ${tx.transactionType.take(10)}  |  ${tx.mainCategory.take(14)}  |  ${tx.merchant.ifBlank { tx.description }.take(18)}  |  ${MoneyUtils.formatInr(tx.amountPaise)}"
            canvas.drawText(line, 36f, y, mutedPaint)
            y += 14f
            if (y > 800f) break
        }

        document.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            document.writeTo(out)
        } ?: error("Cannot open PDF output stream.")
        document.close()
        transactions.size
    }

    private fun csvEscape(raw: String): String {
        val safe = raw.replace("\"", "\"\"").replace("\n", " ")
        return "\"$safe\""
    }

    private fun buildMinimalXlsx(rows: List<List<String>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                </Types>""".trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>""".trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/workbook.xml"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="Ledger" sheetId="1" r:id="rId1"/></sheets>
                </workbook>""".trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
            zip.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                </Relationships>""".trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                rows.forEachIndexed { rowIdx, cols ->
                    append("""<row r="${rowIdx + 1}">""")
                    cols.forEach { cell ->
                        val escaped = cell
                            .replace("&", "&amp;")
                            .replace("<", "&lt;")
                            .replace(">", "&gt;")
                        append("""<c t="inlineStr"><is><t>$escaped</t></is></c>""")
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            zip.write(sheetXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return baos.toByteArray()
    }
}
