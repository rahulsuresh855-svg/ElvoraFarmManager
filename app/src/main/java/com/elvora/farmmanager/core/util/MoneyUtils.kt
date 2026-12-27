package com.elvora.farmmanager.core.util

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Exact decimal-safe monetary utilities.
 * All monetary amounts in the database and domain logic are stored as Long paise (₹1.00 = 100L).
 */
object MoneyUtils {

    fun toPaise(rupees: Double): Long {
        require(rupees.isFinite()) { "Amount must be a finite number." }
        return BigDecimal.valueOf(rupees)
            .multiply(BigDecimal(100))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun parseSignedRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty()) return null
        return try {
            BigDecimal(cleaned)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    /** Safely parses a positive finite decimal quantity via BigDecimal (rejects NaN, Infinity, overflow). */
    fun parsePositiveDecimal(input: String, maxValue: Double = 1_000_000.0): Double? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd <= BigDecimal.ZERO) return null
            if (bd > BigDecimal.valueOf(maxValue)) return null
            val asDouble = bd.toDouble()
            if (!asDouble.isFinite() || asDouble <= 0.0) null else asDouble
        } catch (_: Exception) {
            null
        }
    }

    fun paiseToRupeesDouble(paise: Long): Double =
        BigDecimal.valueOf(paise)
            .divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
            .toDouble()

    fun paiseToInputString(paise: Long): String {
        val bd = BigDecimal.valueOf(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        return bd.stripTrailingZeros().toPlainString()
    }

    /** Multiplies a unit price in paise by a decimal quantity using HALF_UP rounding. */
    fun multiply(unitPricePaise: Long, quantity: Double): Long {
        require(quantity.isFinite()) { "Quantity must be a finite number." }
        return BigDecimal.valueOf(unitPricePaise)
            .multiply(BigDecimal.valueOf(quantity))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /** Computes cost per kg (paise) given total cost in paise and weight in grams. */
    fun costPerKgPaise(totalPaise: Long, weightGrams: Long): Long {
        if (weightGrams <= 0L) return 0L
        return BigDecimal.valueOf(totalPaise)
            .multiply(BigDecimal(1000))
            .divide(BigDecimal.valueOf(weightGrams), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /** Computes percentage (e.g., 42.5) safely, returning 0.0 when denominator is 0. */
    fun percent(numerator: Long, denominator: Long): Double {
        if (denominator == 0L) return 0.0
        return BigDecimal.valueOf(numerator)
            .multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP)
            .toDouble()
    }

    /** Formats paise using Indian numbering system (e.g. ₹1,24,500 or ₹1,24,500.50). */
    fun formatInr(
        paise: Long,
        symbol: String = "₹",
        showDecimals: Boolean = false,
        showPlus: Boolean = false,
    ): String {
        val isNegative = paise < 0L
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L

        val formattedInt = formatIndianDigits(rupees)
        val sign = when {
            isNegative -> "-"
            showPlus && paise > 0L -> "+"
            else -> ""
        }
        return if (showDecimals || remPaise != 0L) {
            "$sign$symbol$formattedInt.${remPaise.toString().padStart(2, '0')}"
        } else {
            "$sign$symbol$formattedInt"
        }
    }

    /** Compact Indian currency format (e.g. ₹1.2L, ₹45.3k, ₹850). */
    fun formatInrCompact(paise: Long, symbol: String = "₹"): String {
        val isNegative = paise < 0L
        val rupees = abs(paise) / 100.0
        val sign = if (isNegative) "-" else ""
        return when {
            rupees >= 10_000_000.0 -> "$sign$symbol${trimDecimal(rupees / 10_000_000.0)}Cr"
            rupees >= 100_000.0 -> "$sign$symbol${trimDecimal(rupees / 100_000.0)}L"
            rupees >= 1_000.0 -> "$sign$symbol${trimDecimal(rupees / 1_000.0)}k"
            else -> formatInr(paise, symbol)
        }
    }

    private fun trimDecimal(value: Double): String {
        val bd = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP)
        return bd.stripTrailingZeros().toPlainString()
    }

    private fun formatIndianDigits(value: Long): String {
        val str = value.toString()
        if (str.length <= 3) return str
        val lastThree = str.takeLast(3)
        val rest = str.dropLast(3)
        val sb = StringBuilder()
        var count = 0
        for (i in rest.length - 1 downTo 0) {
            sb.append(rest[i])
            count++
            if (count % 2 == 0 && i != 0) sb.append(',')
        }
        return sb.reverse().toString() + "," + lastThree
    }
}
