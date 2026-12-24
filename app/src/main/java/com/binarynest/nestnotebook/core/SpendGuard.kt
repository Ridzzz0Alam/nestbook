package com.binarynest.nestnotebook.core

import java.io.IOException
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** [CORRECTION] brings the ElevenLabs balance in line with what their site shows; it is not a request. */
enum class UsageKind { TRANSCRIPTION, AI, CORRECTION }

data class UsageRow(
    val id: Long,
    val createdAt: Long,
    val kind: UsageKind,
    val provider: String,
    val model: String,
    val audioMs: Long = 0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    /** Null when the price is unknown. */
    val costMicros: Long?,
    /** False while the request runs, and for good when its answer was lost: it may have been charged. */
    val settled: Boolean = false,
)

interface UsageStore {
    fun usage(): List<UsageRow>
    fun credits(): List<Credit>

    /** Ignores the ID of [row] and returns the new one. */
    fun add(row: UsageRow): Long
    fun update(row: UsageRow)
    fun remove(id: Long)
    fun addCredit(kind: CreditKind, amountMicros: Long, startsAt: Long, expiresAt: Long)
    fun removeCredit(id: Long)
}

/** What counts toward the limit in one month. */
data class MonthSpend(val transcription: Long, val ai: Long, val paidByPlan: Long, val unknown: Int) {
    val total: Long get() = transcription + ai

    companion object {
        fun of(usage: List<UsageRow>, credits: List<Credit>, now: Long, zone: ZoneId): MonthSpend {
            val month = monthOf(now, zone)
            val paid = Credits.remaining(credits, usage, now).paidByPlan
            val rows = usage.filter { it.kind != UsageKind.CORRECTION && monthOf(it.createdAt, zone) == month }
            fun sum(kind: UsageKind) = rows.filter { it.kind == kind }.sumOf { (it.costMicros ?: 0) - (paid[it.id] ?: 0) }
            return MonthSpend(
                sum(UsageKind.TRANSCRIPTION), sum(UsageKind.AI), rows.sumOf { paid[it.id] ?: 0 }, rows.count { it.costMicros == null },
            )
        }

        fun monthOf(time: Long, zone: ZoneId): YearMonth = YearMonth.from(Instant.ofEpochMilli(time).atZone(zone))
    }
}

sealed interface SpendDecision {
    /** [id] is the row that holds the money; 0 when nothing was reserved. */
    data class Allowed(val id: Long) : SpendDecision

    data class OverLimit(val spent: Long, val estimate: Long, val limit: Long) : SpendDecision {
        val text: String
            get() = "This is estimated at ${Money.format(estimate)}. You have used ${Money.format(spent)} of your " +
                "${Money.format(limit)} limit this month."
    }

    /** Only for requests that nobody pressed a button for. */
    data object PriceUnknown : SpendDecision
}

/** An automatic request for a model without a known price. Nothing was sent. */
class PriceUnknownException : Exception("The price of this model isn't known.")

class OverLimitException(val over: SpendDecision.OverLimit) : Exception(over.text)

/** Counts every paid request, and holds back the ones that would go over the monthly limit. */
class SpendGuard(
    private val store: UsageStore,
    /** In micros; 0 means no limit. */
    private val limit: () -> Long,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun month(): MonthSpend = MonthSpend.of(store.usage(), store.credits(), now(), zone())

    /** What [reserve] would say, without reserving. */
    @Synchronized
    fun check(estimate: UsageRow, automatic: Boolean = false): SpendDecision {
        if (estimate.costMicros == null) return if (automatic) SpendDecision.PriceUnknown else SpendDecision.Allowed(0)
        val most = limit()
        if (most == 0L) return SpendDecision.Allowed(0)
        val time = now()
        val usage = store.usage()
        val credits = store.credits()
        val before = MonthSpend.of(usage, credits, time, zone()).total
        // Counted together with the rest, because plan credit may pay for part of it.
        val newest = estimate.copy(id = Long.MAX_VALUE, createdAt = time)
        val after = MonthSpend.of(usage + newest, credits, time, zone()).total
        return if (after > before && after > most) SpendDecision.OverLimit(before, after - before, most) else SpendDecision.Allowed(0)
    }

    /** Synchronized with itself, so that two requests can't both take the last dollar. */
    @Synchronized
    fun reserve(estimate: UsageRow, goOver: Boolean = false, automatic: Boolean = false): SpendDecision {
        val decision = check(estimate, automatic)
        if (decision == SpendDecision.PriceUnknown || decision is SpendDecision.OverLimit && !goOver) return decision
        return SpendDecision.Allowed(store.add(estimate.copy(createdAt = now(), settled = false)))
    }

    /** The row of work that Android stopped and started again, if it is still open. */
    @Synchronized
    fun resume(id: Long): Long? = id.takeIf { it > 0 && store.usage().any { row -> row.id == it && !row.settled } }

    /** The answer came. [change] replaces the estimate with the real numbers. */
    @Synchronized
    fun settle(id: Long, change: (UsageRow) -> UsageRow = { it }) {
        store.usage().firstOrNull { it.id == id }?.let { store.update(change(it).copy(settled = true)) }
    }

    /** The request was refused or never sent, so it cost nothing. */
    @Synchronized
    fun release(id: Long) = store.remove(id)

    /** Writes the difference with the balance ElevenLabs shows, which includes use outside this app. */
    @Synchronized
    fun correctBalance(shown: Long) {
        val time = now()
        val difference = Credits.remaining(store.credits(), store.usage(), time).total - shown
        if (difference != 0L) {
            store.add(UsageRow(0, time, UsageKind.CORRECTION, Credits.PROVIDER, "", costMicros = difference, settled = true))
        }
    }

    /**
     * Sends a question and counts it.
     * @throws OverLimitException when it would go over the limit and [goOver] is false; nothing was sent then.
     * @throws PriceUnknownException when nobody pressed a button for it ([automatic]) and the cost can't be estimated.
     */
    fun ask(
        llm: ActiveLlm,
        price: TokenPrice?,
        system: String,
        messages: List<LlmMessage>,
        outputGuess: Long,
        goOver: Boolean,
        automatic: Boolean = false,
    ): String {
        val input = estimateTokens(system) + messages.sumOf { estimateTokens(it.content) }
        val estimate = UsageRow(
            0, 0, UsageKind.AI, llm.provider.label, llm.model,
            inputTokens = input, outputTokens = outputGuess, costMicros = price?.cost(input, outputGuess),
        )
        val id = when (val decision = reserve(estimate, goOver, automatic)) {
            is SpendDecision.Allowed -> decision.id
            is SpendDecision.OverLimit -> throw OverLimitException(decision)
            SpendDecision.PriceUnknown -> throw PriceUnknownException()
        }
        // When the answer is lost (ResponseLostException) or unusable (status 200), the row stays: it may have been charged.
        val answer = try {
            llm.client.complete(system, messages)
        } catch (e: ApiException) {
            if (e.status != 200) release(id)
            throw e
        } catch (e: IOException) {
            release(id)
            throw e
        } catch (e: RuntimeException) {
            release(id)
            throw e
        }
        val used = answer.usage ?: TokenUsage(input, estimateTokens(answer.text))
        settle(id) { it.copy(inputTokens = used.input, outputTokens = used.output, costMicros = price?.cost(used.input, used.output)) }
        return answer.text
    }
}
