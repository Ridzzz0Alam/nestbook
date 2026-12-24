package com.binarynest.nestnotebook.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DOLLAR = 1_000_000L
private const val DAY = 24 * 60 * 60 * 1000L

class SpendingTest {
    private val zone = ZoneId.of("Europe/Budapest")
    private fun time(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private var now = time("2026-12-10T12:00:00")
    private var limit = 15 * DOLLAR

    private class MemoryStore : UsageStore {
        val rows = mutableListOf<UsageRow>()
        val credits = mutableListOf<Credit>()
        private var last = 0L
        override fun usage() = rows.toList()
        override fun credits() = credits.toList()
        override fun add(row: UsageRow) = (++last).also { rows += row.copy(id = it) }
        override fun update(row: UsageRow) { rows[rows.indexOfFirst { it.id == row.id }] = row }
        override fun remove(id: Long) { rows.removeIf { it.id == id } }
        override fun addCredit(kind: CreditKind, amountMicros: Long, startsAt: Long, expiresAt: Long) {
            credits += Credit(++last, kind, amountMicros, startsAt, expiresAt)
        }
        override fun removeCredit(id: Long) { credits.removeIf { it.id == id } }
    }

    private val store = MemoryStore()
    private val guard = SpendGuard(store, { limit }, { zone }, { now })

    private fun ai(cost: Long?) = UsageRow(0, 0, UsageKind.AI, "Gemini", "m", costMicros = cost)
    private fun scribe(cost: Long) = UsageRow(0, 0, UsageKind.TRANSCRIPTION, Credits.PROVIDER, "scribe_v3", costMicros = cost)
    private fun spend(row: UsageRow) = (guard.reserve(row, goOver = true) as SpendDecision.Allowed).id.also { guard.settle(it) }
    private fun credit() = Credits.remaining(store.credits, store.rows, now)

    @Test
    fun pricesFollowTheirStartDate() {
        val before = java.time.Instant.parse("2026-12-31T23:59:59Z").toEpochMilli()
        val after = java.time.Instant.parse("2027-01-01T00:00:00Z").toEpochMilli()
        assertEquals(4_500_000L, Prices.tokens(ProviderPreset.GEMINI, "gemini-3.8-flash", before)!!.cost(1_000_000, 1_000_000))
        assertEquals(9_000_000L, Prices.tokens(ProviderPreset.GEMINI, "models/gemini-3.8-flash", after)!!.cost(1_000_000, 1_000_000))
        assertEquals(500_000L, Prices.tokens(ProviderPreset.OPENROUTER, "google/gemini-2.5-flash-lite", after)!!.cost(1_000_000, 1_000_000))
        assertNull(Prices.tokens(ProviderPreset.OLLAMA, "gemini-3.8-flash", after))
    }

    @Test
    fun ollamaPrices() {
        fun price(model: String, time: String) = Prices.tokens(ProviderPreset.OLLAMA, model, java.time.Instant.parse(time).toEpochMilli())
        val peak = TokenPrice(300_000, 1_200_000)
        val offPeak = TokenPrice(150_000, 600_000)
        // A Thursday.
        assertEquals(offPeak, price("deepseek-v4.1-flash:1214", "2026-12-24T11:59:59Z"))
        assertEquals(peak, price("deepseek-v4.1-flash:1214", "2026-12-24T12:00:00Z"))
        assertEquals(peak, price("deepseek-v4.1-flash:1214", "2026-12-24T17:59:59Z"))
        assertEquals(offPeak, price("deepseek-v4.1-flash:1214", "2026-12-24T18:00:00Z"))
        // Saturday and Sunday.
        assertEquals(offPeak, price("deepseek-v4.1-flash", "2026-12-26T14:00:00Z"))
        assertEquals(offPeak, price("deepseek-v4.1-flash", "2026-12-27T14:00:00Z"))
        for (tag in listOf("", ":cloud", ":1214-cloud", ":1017")) assertEquals(peak, price("deepseek-v4.1-flash$tag", "2026-12-24T14:00:00Z"))
        // Other models cost the same all day.
        assertEquals(TokenPrice(70_000, 300_000), price("gpt-oss:20b-cloud", "2026-12-26T14:00:00Z"))
        assertEquals(TokenPrice(150_000, 600_000), price("gpt-oss:120b", "2026-12-24T14:00:00Z"))
        assertNull(price("gpt-oss:latest", "2026-12-24T14:00:00Z"))
        assertNull(price("deepseek-v4.2-flash", "2026-12-24T14:00:00Z"))
        assertNull(Prices.tokens(ProviderPreset.DEEPSEEK, "deepseek-v4.1-flash", 0))
    }

    @Test
    fun geminiPreviewHasNoPrice() {
        val after = java.time.Instant.parse("2027-01-01T00:00:00Z").toEpochMilli()
        assertNull(Prices.tokens(ProviderPreset.GEMINI, "gemini-3.8-flash-preview", after))
        assertEquals(1L, TokenPrice(1, 1).cost(1, 0))
    }

    @Test
    fun transcriptionOfALecture() {
        val ninetyMinutes = 90 * 60_000L
        assertEquals(300_000L, Prices.scribe(ninetyMinutes, false, now))
        assertEquals(375_000L, Prices.scribe(ninetyMinutes, true, now))
    }

    @Test
    fun amountsAreReadAndShown() {
        assertEquals(15 * DOLLAR, Money.parse("15"))
        assertEquals(3_750_000L, Money.parse(" $3,75 "))
        assertEquals(0L, Money.parse("0"))
        for (bad in listOf("", "-1", "abc", "1.2.3", "9999999")) assertNull(bad, Money.parse(bad))
        assertEquals("$0.00", Money.format(0))
        assertEquals("under $0.01", Money.format(1))
        assertEquals("$0.38", Money.format(375_000))
        assertEquals("$15.00", Money.formatExact(15 * DOLLAR))
        assertEquals("$0.075", Money.formatExact(75_000))
    }

    @Test
    fun monthsFollowThePhonesTimeZone() {
        now = time("2026-12-31T23:59:00")
        spend(ai(DOLLAR))
        assertEquals(DOLLAR, guard.month().total)
        // Still December in UTC, but already January here.
        now = time("2027-01-01T00:01:00")
        assertEquals(0L, guard.month().total)
        spend(ai(2 * DOLLAR))
        assertEquals(2 * DOLLAR, guard.month().total)
    }

    @Test
    fun aMonthWithoutUseIsFree() {
        store.addCredit(CreditKind.TOPUP, 5 * DOLLAR, now - DAY, now + 300 * DAY)
        assertEquals(MonthSpend(0, 0, 0, 0), guard.month())
    }

    @Test
    fun overTheLimitAsksAndGoingOverOnceIsPossible() {
        limit = DOLLAR
        spend(ai(900_000))
        assertEquals(SpendDecision.OverLimit(900_000, 200_000, DOLLAR), guard.reserve(ai(200_000)))
        assertEquals(1, store.rows.size)
        assertTrue(guard.reserve(ai(100_000)) is SpendDecision.Allowed)
        assertTrue(guard.reserve(ai(200_000), goOver = true) is SpendDecision.Allowed)
        // It was for one request only.
        assertTrue(guard.reserve(ai(1)) is SpendDecision.OverLimit)
        limit = 0
        assertTrue(guard.reserve(ai(100 * DOLLAR)) is SpendDecision.Allowed)
    }

    @Test
    fun unknownPriceStopsOnlyAutomaticRequests() {
        assertEquals(SpendDecision.PriceUnknown, guard.reserve(ai(null), automatic = true))
        assertTrue(guard.reserve(ai(null)) is SpendDecision.Allowed)
        assertEquals(1, guard.month().unknown)
        assertEquals(0L, guard.month().total)
    }

    @Test
    fun onlyOneOfManyRequestsGetsTheLastDollar() {
        limit = DOLLAR
        val allowed = AtomicInteger()
        val go = CountDownLatch(1)
        val all = List(8) {
            thread {
                go.await()
                if (guard.reserve(ai(DOLLAR)) is SpendDecision.Allowed) allowed.incrementAndGet()
            }
        }
        go.countDown()
        all.forEach { it.join() }
        assertEquals(1, allowed.get())
        assertEquals(1, store.rows.size)
    }

    @Test
    fun restartedWorkReusesItsRow() {
        val id = (guard.reserve(scribe(300_000)) as SpendDecision.Allowed).id
        assertEquals(id, guard.resume(id))
        guard.settle(id)
        assertNull(guard.resume(id))
        assertNull(guard.resume(0))
        assertNull(guard.resume(99))
    }

    @Test
    fun planCreditIsUsedBeforeATopUp() {
        store.addCredit(CreditKind.TOPUP, 5 * DOLLAR, now - 10 * DAY, now + 5 * DAY)
        store.addCredit(CreditKind.PLAN, DOLLAR, now - DAY, now + 20 * DAY)
        spend(scribe(1_500_000))
        val state = credit()
        assertEquals(listOf(CreditKind.PLAN to 0L, CreditKind.TOPUP to 4_500_000L), state.left.map { it.credit.kind to it.micros })
        // What the plan paid doesn't count toward the limit.
        assertEquals(MonthSpend(500_000, 0, DOLLAR, 0), guard.month())
    }

    @Test
    fun planCreditDoesNotAskAboutTheLimit() {
        limit = DOLLAR
        spend(ai(DOLLAR))
        store.addCredit(CreditKind.PLAN, DOLLAR, now, now + DAY)
        assertTrue(guard.reserve(scribe(DOLLAR)) is SpendDecision.Allowed)
        assertEquals(SpendDecision.OverLimit(DOLLAR, 1, DOLLAR), guard.reserve(scribe(1)))
    }

    @Test
    fun creditThatEndedCountsForNothing() {
        store.addCredit(CreditKind.PLAN, DOLLAR, now - 40 * DAY, now - 10 * DAY)
        store.addCredit(CreditKind.TOPUP, 5 * DOLLAR, now - 400 * DAY, now - 35 * DAY)
        assertEquals(0L, credit().total)
        spend(scribe(300_000))
        assertEquals(CreditState(emptyList(), 300_000, emptyMap()), credit())
        assertEquals(300_000L, guard.month().total)
    }

    @Test
    fun theTopUpThatExpiresFirstGoesFirstAndNothingIsNegative() {
        store.addCredit(CreditKind.TOPUP, 5 * DOLLAR, now - DAY, now + 300 * DAY)
        store.addCredit(CreditKind.TOPUP, DOLLAR, now - DAY, now + 30 * DAY)
        spend(scribe(2 * DOLLAR))
        assertEquals(listOf(0L, 4 * DOLLAR), credit().left.map { it.micros })
        spend(scribe(6 * DOLLAR))
        assertEquals(0L, credit().total)
        assertEquals(2 * DOLLAR, credit().notCovered)
    }

    @Test
    fun usageBeforeTheFirstCreditIsNotHeldAgainstIt() {
        spend(scribe(DOLLAR))
        now += DAY
        store.addCredit(CreditKind.TOPUP, 5 * DOLLAR, now, now + 300 * DAY)
        assertEquals(5 * DOLLAR, credit().total)
        assertEquals(0L, credit().notCovered)
    }

    @Test
    fun theBalanceCanBeCorrectedBothWays() {
        store.addCredit(CreditKind.TOPUP, 5 * DOLLAR, now, now + 300 * DAY)
        spend(scribe(DOLLAR))
        for (shown in listOf(3_210_000L, 4_800_000L, 0L, 6 * DOLLAR)) {
            now += 1000
            guard.correctBalance(shown)
            assertEquals(shown, credit().total)
        }
        assertEquals(DOLLAR, guard.month().total)
        assertEquals(0L, credit().notCovered)
        spend(scribe(DOLLAR))
        assertEquals(5 * DOLLAR, credit().total)
    }

    private fun ask(server: String, price: TokenPrice? = TokenPrice(DOLLAR, 2 * DOLLAR), goOver: Boolean = false, automatic: Boolean = false): String {
        val llm = ActiveLlm(ProviderPreset.GEMINI, "m", ProviderPreset.GEMINI.create(server, "k", "m"))
        return guard.ask(llm, price, "system", listOf(LlmMessage(true, "question")), outputGuess = 1_000, goOver = goOver, automatic = automatic)
    }

    @Test
    fun automaticQuestionsNeedAPriceAndTheLimit() {
        // Port 1 has no server: anything sent would fail in another way.
        assertThrows(PriceUnknownException::class.java) { ask("http://localhost:1", price = null, automatic = true) }
        limit = 1
        assertThrows(OverLimitException::class.java) { ask("http://localhost:1", automatic = true) }
        assertEquals(0, store.rows.size)
    }

    @Test
    fun theRealCostReplacesTheEstimate() {
        FakeServer(answer = """{"choices":[{"message":{"content":"Hi"}}],"usage":{"prompt_tokens":100,"completion_tokens":5,"total_tokens":150}}""").use {
            assertEquals("Hi", ask(it.url))
        }
        val row = store.rows.single()
        assertEquals(listOf(100L, 50L, 200L), listOf(row.inputTokens, row.outputTokens, row.costMicros))
        assertTrue(row.settled)
    }

    @Test
    fun withoutUsageTheLengthIsUsedAndAnUnknownPriceStaysUnknown() {
        FakeServer(answer = """{"choices":[{"message":{"content":"123456"}}]}""").use { ask(it.url, price = null) }
        val row = store.rows.single()
        assertEquals(2L + 3L, row.inputTokens)
        assertEquals(2L, row.outputTokens)
        assertNull(row.costMicros)
    }

    @Test
    fun aLostAnswerKeepsItsRow() {
        FakeServer(answer = null).use { server ->
            assertThrows(ResponseLostException::class.java) { ask(server.url) }
        }
        assertEquals(false, store.rows.single().settled)
        assertTrue(guard.month().total > 0)
    }

    @Test
    fun refusedAndUnsentRequestsCostNothing() {
        FakeServer(429, "{}").use { server -> assertThrows(ApiException::class.java) { ask(server.url) } }
        assertThrows(java.io.IOException::class.java) { ask("http://127.0.0.1:1") }
        assertEquals(0, store.rows.size)
        // An answer that can't be used was still made.
        FakeServer(answer = """{"choices":[]}""").use { server -> assertThrows(ApiException::class.java) { ask(server.url) } }
        assertEquals(1, store.rows.size)
    }

    @Test
    fun nothingIsSentOverTheLimit() {
        limit = 1
        FakeServer(answer = """{"choices":[{"message":{"content":"Hi"}}]}""").use { server ->
            assertThrows(OverLimitException::class.java) { ask(server.url) }
            assertEquals(0, server.requests)
            assertEquals("Hi", ask(server.url, goOver = true))
        }
    }
}
