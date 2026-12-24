package com.binarynest.nestnotebook.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Amounts are kept in millionths of a dollar ("micros"), so that adding many tiny costs stays exact. */
object Money {
    private const val MICROS = 1_000_000L
    private val most = BigDecimal(100_000)

    fun format(micros: Long): String = when {
        micros in 1 until MICROS / 100 -> "under $0.01"
        else -> String.format(Locale.ROOT, "$%.2f", micros / MICROS.toDouble())
    }

    /** For prices, which can have more than two decimals. */
    fun formatExact(micros: Long): String {
        val amount = BigDecimal.valueOf(micros, 6).stripTrailingZeros()
        return "$" + amount.setScale(maxOf(2, amount.scale())).toPlainString()
    }

    /** What the person typed, with a point or a comma; null when it isn't an amount. */
    fun parse(text: String): Long? {
        val amount = text.trim().removePrefix("$").trim().replace(',', '.').toBigDecimalOrNull() ?: return null
        if (amount.signum() < 0 || amount > most) return null
        return amount.setScale(6, RoundingMode.HALF_UP).unscaledValue().toLong()
    }
}
