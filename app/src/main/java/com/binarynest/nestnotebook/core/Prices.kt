package com.binarynest.nestnotebook.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset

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

    /** From ollama.com/pricing. Its cheaper price for cached input is left out, so the count is never too low because of it. */
    private val ollama = mapOf(
        "beam" to TokenPrice(125_000, 400_000),
        "deepseek-v4.1-flash" to TokenPrice(300_000, 1_200_000),
        "deepseek-v4-pro" to TokenPrice(1_320_000, 3_960_000),
        "ergo" to TokenPrice(1_100_000, 3_300_000),
        "gemma4" to TokenPrice(140_000, 400_000),
        "glm-5.4" to TokenPrice(1_400_000, 4_400_000),
        "glm-5.3" to TokenPrice(1_400_000, 4_400_000),
        "glm-5.3-flash" to TokenPrice(150_000, 500_000),
        "glm-5.2" to TokenPrice(1_400_000, 4_400_000),
        "gpt-oss:120b" to TokenPrice(150_000, 600_000),
        "gpt-oss:20b" to TokenPrice(70_000, 300_000),
        "hy4" to TokenPrice(834_000, 2_501_000),
        "inkling-2-small" to TokenPrice(300_000, 1_000_000),
        "kimi-k3.1-pro" to TokenPrice(2_000_000, 10_000_000),
        "kimi-k3" to TokenPrice(3_000_000, 15_000_000),
        "kimi-k2.7-code" to TokenPrice(950_000, 4_000_000),
        "kimi-k2.6" to TokenPrice(950_000, 4_000_000),
        "mimo-v2.6-flash" to TokenPrice(140_000, 280_000),
        "mimo-v2.6-pro" to TokenPrice(435_000, 870_000),
        "minimax-m3.1-flash" to TokenPrice(150_000, 600_000),
        "minimax-m3" to TokenPrice(600_000, 2_400_000),
        "mistral-large-4" to TokenPrice(700_000, 2_100_000),
        "muse-spark-open" to TokenPrice(1_250_000, 4_250_000),
        "nemotron-3.5-super" to TokenPrice(190_000, 630_000),
        "nemotron-3-super" to TokenPrice(15_000, 600_000),
        "nemotron-3-ultra" to TokenPrice(100_000, 3_000_000),
    )

    /** Half price outside [ollamaPeak]. */
    private val ollamaOffPeak = setOf("deepseek-v4.1-flash", "deepseek-v4-pro")

    /** 12:00 to 18:00 UTC on weekdays. */
    private fun ollamaPeak(time: Long): Boolean = Instant.ofEpochMilli(time).atOffset(ZoneOffset.UTC).let {
        it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY && it.hour in 12..17
    }

    private fun ollama(model: String, time: Long): TokenPrice? {
        // "name:1214", "name:cloud" and "name:1214-cloud" cost the same as "name". Only gpt-oss has a price per size.
        val tagged = model.trim().removeSuffix("-cloud")
        val name = if (tagged in ollama) tagged else tagged.substringBefore(':')
        val price = ollama[name] ?: return null
        return if (name in ollamaOffPeak && !ollamaPeak(time)) TokenPrice(price.input / 2, price.output / 2) else price
    }

    /** Whether the price depends on the hour. */
    fun hasOffPeak(provider: ProviderPreset, model: String): Boolean =
        provider == ProviderPreset.OLLAMA && model.trim().substringBefore(':') in ollamaOffPeak

    private val scribeHour = listOf(From(null, 200_000L))
    private val termsHour = listOf(From(null, 50_000L))

    /** Null when the price isn't known; the person can enter it in Settings. */
    fun tokens(provider: ProviderPreset, model: String, time: Long): TokenPrice? = when (provider) {
        ProviderPreset.GEMINI -> gemini[model.trim().removePrefix("models/")]?.at(time)
        ProviderPreset.OPENROUTER -> model.trim().takeIf { it.startsWith("google/") }?.let { gemini[it.removePrefix("google/")] }?.at(time)
        ProviderPreset.OLLAMA -> ollama(model, time)
        else -> null
    }

    fun scribePerHour(withTerms: Boolean, time: Long): Long = scribeHour.at(time) + if (withTerms) termsHour.at(time) else 0

    fun scribe(audioMs: Long, withTerms: Boolean, time: Long): Long = (audioMs * scribePerHour(withTerms, time) + 3_599_999) / 3_600_000
}
