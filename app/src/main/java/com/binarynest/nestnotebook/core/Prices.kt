package com.binarynest.nestnotebook.core

import java.time.Instant

/** What a million tokens cost, in micros. */
data class TokenPrice(val input: Long, val output: Long) {
    /** Rounded up, so that a request that costs something never counts as free. */
    fun cost(inputTokens: Long, outputTokens: Long): Long = (inputTokens * input + outputTokens * output + 999_999) / 1_000_000
}

/** List prices, last checked on 24 December 2026. A known change has its own start date and applies by itself. */
object Prices {
    private class From<T>(date: String?, val price: T) {
        val start: Long = date?.let { Instant.parse(it + "T00:00:00Z").toEpochMilli() } ?: 0
    }

    private fun <T> List<From<T>>.at(time: Long): T = last { it.start <= time }.price

    private val gemini = mapOf(
        "gemini-3.8-flash" to listOf(From(null, TokenPrice(750_000, 3_750_000)), From("2027-01-01", TokenPrice(1_500_000, 7_500_000))),
        "gemini-2.5-flash-lite" to listOf(From(null, TokenPrice(100_000, 400_000))),
    )

    private val scribeHour = listOf(From(null, 200_000L))
    private val termsHour = listOf(From(null, 50_000L))

    /** Null when the price isn't known; the person can enter it in Settings. */
    fun tokens(provider: ProviderPreset, model: String, time: Long): TokenPrice? = when (provider) {
        ProviderPreset.GEMINI -> gemini[model.trim().removePrefix("models/")]
        ProviderPreset.OPENROUTER -> model.trim().takeIf { it.startsWith("google/") }?.let { gemini[it.removePrefix("google/")] }
        else -> null
    }?.at(time)

    fun scribePerHour(withTerms: Boolean, time: Long): Long = scribeHour.at(time) + if (withTerms) termsHour.at(time) else 0

    fun scribe(audioMs: Long, withTerms: Boolean, time: Long): Long = (audioMs * scribePerHour(withTerms, time) + 3_599_999) / 3_600_000
}
