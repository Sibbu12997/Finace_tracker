package com.example.domain

import com.example.core.MoneyUtils
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Calendar
import kotlin.math.pow

data class AmortizationRow(
    val installmentNumber: Int,
    val dueDateEpochMs: Long,
    val principalPaise: Long,
    val interestPaise: Long,
    val totalPaise: Long,
    val remainingPrincipalPaise: Long
)

object LoanAmortizationEngine {

    fun calculateMonthlyEmiPaise(
        principalPaise: Long,
        annualRateBps: Long,
        tenureMonths: Int,
        interestType: InterestType
    ): Long {
        if (principalPaise <= 0L || tenureMonths <= 0) return 0L
        return when (interestType) {
            InterestType.INTEREST_FREE -> {
                BigDecimal(principalPaise)
                    .divide(BigDecimal(tenureMonths), 0, RoundingMode.CEILING)
                    .toLong()
            }
            InterestType.FLAT -> {
                val years = BigDecimal(tenureMonths).divide(BigDecimal(12), 10, RoundingMode.HALF_UP)
                val totalInterest = BigDecimal(principalPaise)
                    .multiply(BigDecimal(annualRateBps))
                    .multiply(years)
                    .divide(BigDecimal(10000), 0, RoundingMode.HALF_UP)
                BigDecimal(principalPaise).add(totalInterest)
                    .divide(BigDecimal(tenureMonths), 0, RoundingMode.CEILING)
                    .toLong()
            }
            InterestType.REDUCING_BALANCE -> {
                if (annualRateBps <= 0L) {
                    return BigDecimal(principalPaise)
                        .divide(BigDecimal(tenureMonths), 0, RoundingMode.CEILING)
                        .toLong()
                }
                val monthlyRate = annualRateBps.toDouble() / 10000.0 / 12.0
                val factor = (1.0 + monthlyRate).pow(tenureMonths.toDouble())
                val emi = principalPaise.toDouble() * monthlyRate * factor / (factor - 1.0)
                BigDecimal.valueOf(emi).setScale(0, RoundingMode.HALF_UP).toLong()
            }
        }
    }

    fun generateSchedule(
        principalPaise: Long,
        annualRateBps: Long,
        tenureMonths: Int,
        interestType: InterestType,
        startDateEpochMs: Long
    ): List<AmortizationRow> {
        if (principalPaise <= 0L || tenureMonths <= 0) return emptyList()
        val emiPaise = calculateMonthlyEmiPaise(principalPaise, annualRateBps, tenureMonths, interestType)
        val rows = mutableListOf<AmortizationRow>()
        var remaining = principalPaise
        val monthlyRateBd = BigDecimal(annualRateBps)
            .divide(BigDecimal(120000), MathContext.DECIMAL128)
        val totalFlatInterest = if (interestType == InterestType.FLAT && annualRateBps > 0L) {
            BigDecimal(principalPaise)
                .multiply(BigDecimal(annualRateBps))
                .multiply(BigDecimal(tenureMonths))
                .divide(BigDecimal(120000), 0, RoundingMode.HALF_UP)
                .toLong()
        } else 0L
        val flatMonthlyInterest = if (tenureMonths > 0) totalFlatInterest / tenureMonths else 0L

        val cal = Calendar.getInstance(MoneyUtils.INDIA_TIMEZONE).apply { timeInMillis = startDateEpochMs }

        for (index in 1..tenureMonths) {
            cal.add(Calendar.MONTH, 1)
            val dueMs = cal.timeInMillis
            val interest = when (interestType) {
                InterestType.INTEREST_FREE -> 0L
                InterestType.FLAT -> flatMonthlyInterest
                InterestType.REDUCING_BALANCE -> {
                    BigDecimal(remaining)
                        .multiply(monthlyRateBd)
                        .setScale(0, RoundingMode.HALF_UP)
                        .toLong()
                }
            }
            val principalPart = if (index == tenureMonths || emiPaise - interest >= remaining) {
                remaining
            } else {
                (emiPaise - interest).coerceAtLeast(0L)
            }
            remaining = (remaining - principalPart).coerceAtLeast(0L)
            rows += AmortizationRow(
                installmentNumber = index,
                dueDateEpochMs = dueMs,
                principalPaise = principalPart,
                interestPaise = interest,
                totalPaise = principalPart + interest,
                remainingPrincipalPaise = remaining
            )
            if (remaining == 0L) break
        }
        return rows
    }
}
