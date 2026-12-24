package com.binarynest.nestnotebook.core

/** [PLAN] is included in a subscription, [TOPUP] is prepaid. */
enum class CreditKind { PLAN, TOPUP }

data class Credit(val id: Long, val kind: CreditKind, val amountMicros: Long, val startsAt: Long, val expiresAt: Long) {
    fun validAt(time: Long) = time in startsAt until expiresAt
}

data class CreditLeft(val credit: Credit, val micros: Long)

data class CreditState(
    /** The credit that can be used now. */
    val left: List<CreditLeft>,
    /** Transcription since the first credit that no credit covers. */
    val notCovered: Long,
    /** How much of each request, by usage ID, the subscription paid. */
    val paidByPlan: Map<Long, Long>,
) {
    val total: Long get() = left.sumOf { it.micros }
}

/** Works out what is left of the ElevenLabs credit the person entered. The app can't read the real balance. */
object Credits {
    const val PROVIDER = "ElevenLabs"

    fun remaining(credits: List<Credit>, usage: List<UsageRow>, now: Long): CreditState {
        // ElevenLabs uses plan credit before prepaid credit.
        val order = credits.sortedWith(compareBy({ it.kind }, { it.expiresAt }, { it.id }))
        val left = credits.associateTo(HashMap()) { it.id to it.amountMicros }
        val first = credits.minOfOrNull { it.startsAt } ?: Long.MAX_VALUE
        val paidByPlan = HashMap<Long, Long>()
        var notCovered = 0L
        for (row in usage.filter { it.provider == PROVIDER && it.createdAt >= first }.sortedWith(compareBy({ it.createdAt }, { it.id }))) {
            var open = row.costMicros ?: continue
            val usable = order.filter { it.validAt(row.createdAt) }
            if (open < 0) {
                // A correction upwards: the real balance was higher.
                usable.lastOrNull()?.let { left[it.id] = left.getValue(it.id) - open }
                continue
            }
            for (credit in usable) {
                val part = minOf(open, left.getValue(credit.id))
                left[credit.id] = left.getValue(credit.id) - part
                open -= part
                if (credit.kind == CreditKind.PLAN && part > 0) paidByPlan.merge(row.id, part, Long::plus)
            }
            if (row.kind != UsageKind.CORRECTION) notCovered += open
        }
        return CreditState(order.filter { it.validAt(now) }.map { CreditLeft(it, left.getValue(it.id)) }, notCovered, paidByPlan)
    }
}
