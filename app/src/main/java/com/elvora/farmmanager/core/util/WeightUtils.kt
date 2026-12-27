package com.elvora.farmmanager.core.util

import com.elvora.farmmanager.domain.model.SaleUnit
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Exact integer weight & inventory quantity utilities.
 * - Mushroom weights are stored as Long grams (1 kg = 1000L g).
 * - Inventory quantities are stored as Long scaled by 1000 (1.000 unit = 1000L).
 */
object WeightUtils {
    const val GRAMS_PER_KG = 1000L
    const val SCALE = 1000L

    fun kgToGrams(kg: Double): Long {
        require(kg.isFinite()) { "Weight must be a finite number." }
        return BigDecimal.valueOf(kg)
            .multiply(BigDecimal(GRAMS_PER_KG))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun parseKgToGrams(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(BigDecimal(GRAMS_PER_KG))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun parseGrams(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun parseToScaled(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(BigDecimal(SCALE))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun toGrams(quantity: Double, unit: SaleUnit, packWeightGrams: Long): Long {
        require(quantity.isFinite()) { "Quantity must be a finite number." }
        require(packWeightGrams > 0L) { "Pack weight must be greater than zero." }
        return when (unit) {
            SaleUnit.KG -> kgToGrams(quantity)
            SaleUnit.GRAM -> BigDecimal.valueOf(quantity).setScale(0, RoundingMode.HALF_UP).longValueExact()
            SaleUnit.PACK -> BigDecimal.valueOf(quantity)
                .multiply(BigDecimal.valueOf(packWeightGrams))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }
    }

    fun gramsToKgDouble(grams: Long): Double =
        BigDecimal.valueOf(grams)
            .divide(BigDecimal(GRAMS_PER_KG), 3, RoundingMode.HALF_UP)
            .toDouble()

    fun scaledToDouble(scaled: Long): Double =
        BigDecimal.valueOf(scaled)
            .divide(BigDecimal(SCALE), 3, RoundingMode.HALF_UP)
            .toDouble()

    fun formatKg(grams: Long, decimals: Int = 2): String {
        val bd = BigDecimal.valueOf(grams)
            .divide(BigDecimal(GRAMS_PER_KG), decimals, RoundingMode.HALF_UP)
        val clean = if (decimals > 0) bd.stripTrailingZeros().toPlainString() else bd.toPlainString()
        return "$clean kg"
    }

    fun formatSmart(grams: Long): String {
        return if (kotlin.math.abs(grams) >= GRAMS_PER_KG || grams == 0L) {
            formatKg(grams, 2)
        } else {
            "$grams g"
        }
    }

    fun formatQuantity(scaled: Long, unitLabel: String): String {
        val bd = BigDecimal.valueOf(scaled)
            .divide(BigDecimal(SCALE), 2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        return "$bd $unitLabel"
    }

    fun formatRawNumber(value: Double): String =
        BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()

    fun gramsToInputKg(grams: Long): String =
        if (grams == 0L) "" else BigDecimal.valueOf(grams)
            .divide(BigDecimal(GRAMS_PER_KG), 3, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()

    /** Yield per bag in grams. */
    fun yieldPerBagGrams(totalWeightGrams: Long, bagsHarvested: Int): Long {
        if (bagsHarvested <= 0) return 0L
        return totalWeightGrams / bagsHarvested
    }
}
