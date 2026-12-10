package com.example.core

import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object MoneyUtils {
    val INDIA_TIMEZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val INDIA_LOCALE = Locale("en", "IN")

    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            val paise = bd.movePointRight(2)
            if (paise.stripTrailingZeros().scale() > 0) return null
            paise.longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun formatInr(paise: Long, includeSign: Boolean = false): String {
        val isNegative = paise < 0
        val absPaise = abs(paise)
        val rupees = absPaise / 100
        val remPaise = absPaise % 100
        val formattedInt = formatIndianGrouping(rupees)
        val sign = when {
            isNegative -> "-"
            includeSign && paise > 0 -> "+"
            else -> ""
        }
        return "${sign}₹$formattedInt.${remPaise.toString().padStart(2, '0')}"
    }

    fun formatCompactInr(paise: Long): String {
        val absPaise = abs(paise)
        val prefix = if (paise < 0) "-₹" else "₹"
        val rupees = absPaise / 100.0
        return when {
            rupees >= 1_00_00_000 -> String.format(INDIA_LOCALE, "%s%.2fCr", prefix, rupees / 1_00_00_000)
            rupees >= 1_00_000 -> String.format(INDIA_LOCALE, "%s%.2fL", prefix, rupees / 1_00_000)
            rupees >= 1_000 -> String.format(INDIA_LOCALE, "%s%.1fK", prefix, rupees / 1_000)
            else -> formatInr(paise)
        }
    }

    private fun formatIndianGrouping(number: Long): String {
        val str = number.toString()
        if (str.length <= 3) return str
        val lastThree = str.takeLast(3)
        var rest = str.dropLast(3)
        val parts = mutableListOf<String>()
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + lastThree
    }

    fun formatDateDdMmmYyyy(epochMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
        sdf.timeZone = INDIA_TIMEZONE
        return sdf.format(Date(epochMs))
    }

    fun formatTimeHhMm(epochMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.ENGLISH)
        sdf.timeZone = INDIA_TIMEZONE
        return sdf.format(Date(epochMs))
    }

    fun monthKeyFromEpoch(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.ENGLISH)
        sdf.timeZone = INDIA_TIMEZONE
        return sdf.format(Date(epochMs))
    }

    fun formatMonthDisplay(monthKey: String): String {
        return try {
            val parse = SimpleDateFormat("yyyy-MM", Locale.ENGLISH).apply { timeZone = INDIA_TIMEZONE }
            val out = SimpleDateFormat("MMM yyyy", Locale.ENGLISH).apply { timeZone = INDIA_TIMEZONE }
            val date = parse.parse(monthKey) ?: return monthKey
            out.format(date)
        } catch (_: Exception) {
            monthKey
        }
    }

    fun currentMonthKey(nowMs: Long = System.currentTimeMillis()): String = monthKeyFromEpoch(nowMs)

    fun previousMonthKey(monthKey: String): String {
        val cal = Calendar.getInstance(INDIA_TIMEZONE)
        val parts = monthKey.split("-")
        if (parts.size != 2) return monthKey
        cal.set(Calendar.YEAR, parts[0].toIntOrNull() ?: 2026)
        cal.set(Calendar.MONTH, (parts[1].toIntOrNull() ?: 1) - 1)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.add(Calendar.MONTH, -1)
        return monthKeyFromEpoch(cal.timeInMillis)
    }

    fun currentFinancialYearBounds(nowMs: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance(INDIA_TIMEZONE).apply { timeInMillis = nowMs }
        val month = cal.get(Calendar.MONTH) // 0=Jan, 3=Apr
        val fyStartYear = if (month >= Calendar.APRIL) cal.get(Calendar.YEAR) else cal.get(Calendar.YEAR) - 1
        val start = Calendar.getInstance(INDIA_TIMEZONE).apply {
            set(fyStartYear, Calendar.APRIL, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = Calendar.getInstance(INDIA_TIMEZONE).apply {
            set(fyStartYear + 1, Calendar.MARCH, 31, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        return start to end
    }

    fun financialYearLabel(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(INDIA_TIMEZONE).apply { timeInMillis = nowMs }
        val month = cal.get(Calendar.MONTH)
        val startYear = if (month >= Calendar.APRIL) cal.get(Calendar.YEAR) else cal.get(Calendar.YEAR) - 1
        val endShort = (startYear + 1) % 100
        return "FY $startYear-${endShort.toString().padStart(2, '0')}"
    }

    fun monthBounds(monthKey: String): Pair<Long, Long> {
        val parts = monthKey.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: 2026
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val start = Calendar.getInstance(INDIA_TIMEZONE).apply {
            set(year, month, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return start.timeInMillis to end.timeInMillis
    }

    inline fun <reified T : Enum<T>> safeEnum(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }
}
