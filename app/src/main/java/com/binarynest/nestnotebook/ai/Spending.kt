package com.binarynest.nestnotebook.ai

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.binarynest.nestnotebook.MainActivity
import com.binarynest.nestnotebook.NestApp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.ActiveLlm
import com.binarynest.nestnotebook.core.CreditKind
import com.binarynest.nestnotebook.core.CreditState
import com.binarynest.nestnotebook.core.Credits
import com.binarynest.nestnotebook.core.LlmMessage
import com.binarynest.nestnotebook.core.Money
import com.binarynest.nestnotebook.core.MonthSpend
import com.binarynest.nestnotebook.core.Prices
import com.binarynest.nestnotebook.core.ProviderPreset
import com.binarynest.nestnotebook.core.SpendDecision
import com.binarynest.nestnotebook.core.SpendGuard
import com.binarynest.nestnotebook.core.TokenPrice
import com.binarynest.nestnotebook.core.UsageKind
import com.binarynest.nestnotebook.core.UsageRow
import java.text.DateFormat
import java.time.ZoneId
import java.util.Date

/** Reasons to ask before a transcription starts. */
data class TranscriptionCheck(val creditLeft: Long?, val cost: Long, val overLimit: SpendDecision.OverLimit?)

/** Connects the spending rules to the app's settings, database and notifications. Functions block. */
class Spending(private val app: NestApp) {
    private val store get() = app.repository.usageStore
    val guard = SpendGuard(app.repository.usageStore, { app.settings.monthlyLimitMicros })

    fun price(provider: ProviderPreset, model: String): TokenPrice? =
        app.settings.handPrice(provider, model) ?: Prices.tokens(provider, model, System.currentTimeMillis())

    fun ask(
        llm: ActiveLlm,
        system: String,
        messages: List<LlmMessage>,
        outputGuess: Long,
        goOver: Boolean,
        automatic: Boolean = false,
    ): String = try {
        guard.ask(llm, price(llm.provider, llm.model), system, messages, outputGuess, goOver, automatic)
    } finally {
        notifyIfNeeded()
    }

    fun transcription(audioMs: Long, withTerms: Boolean) = UsageRow(
        0, 0, UsageKind.TRANSCRIPTION, Credits.PROVIDER, "scribe_v3",
        audioMs = audioMs, costMicros = Prices.scribe(audioMs, withTerms, System.currentTimeMillis()),
    )

    fun credit(): CreditState = Credits.remaining(store.credits(), store.usage(), System.currentTimeMillis())

    fun checkTranscription(audioMs: Long, withTerms: Boolean): TranscriptionCheck {
        val estimate = transcription(audioMs, withTerms)
        val cost = estimate.costMicros ?: 0
        // Without any credit entered, the balance is unknown rather than empty.
        val left = if (store.credits().isEmpty()) null else credit().total
        return TranscriptionCheck(left?.takeIf { it < cost }, cost, guard.check(estimate) as? SpendDecision.OverLimit)
    }

    /** Each warning is shown once: per month, per top-up and per expiry date. */
    @Synchronized
    fun notifyIfNeeded() {
        val settings = app.settings
        val now = System.currentTimeMillis()
        val limit = settings.monthlyLimitMicros
        val month = MonthSpend.monthOf(now, ZoneId.systemDefault()).toString()
        val spent = guard.month().total
        if (limit > 0 && spent >= limit / 5 * 4 && settings.warnedMonth != month) {
            val text = "${Money.format(spent)} of your ${Money.format(limit)} limit. Requests that would go over it ask first."
            if (notify(LIMIT_ID, "Most of this month's limit is used", text)) settings.warnedMonth = month
        }
        val credit = credit()
        val newest = credit.left.maxOfOrNull { it.credit.id } ?: return
        if (credit.total < LOW_CREDIT && settings.warnedLowCredit != newest) {
            val text = "${Money.format(credit.total)} left by this app's count. Add credit on the ElevenLabs site."
            if (notify(CREDIT_ID, "ElevenLabs credit is almost used up", text)) settings.warnedLowCredit = newest
        }
        val expiring = credit.left.filter { it.credit.kind == CreditKind.TOPUP && it.micros > 0 && it.credit.expiresAt - now < EXPIRY_NOTICE_MS }
        for ((topUp, micros) in expiring) {
            if (topUp.id in settings.warnedExpiry) continue
            val text = "${Money.format(micros)} expires on ${DateFormat.getDateInstance().format(Date(topUp.expiresAt))}."
            if (notify(EXPIRY_ID, "ElevenLabs credit expires soon", text)) settings.warnedExpiry += topUp.id
        }
    }

    /** False when notifications are off, so that the warning can still come later. */
    private fun notify(id: Int, title: String, text: String): Boolean {
        val manager = NotificationManagerCompat.from(app)
        if (!manager.areNotificationsEnabled()) return false
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(app, NestApp.CHANNEL_SPENDING)
            .setSmallIcon(R.drawable.ic_notes)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify("spending", id, notification)
            true
        } catch (e: SecurityException) {
            Log.w("Spending", "Notifications were switched off just now", e)
            false
        }
    }

    private companion object {
        const val LOW_CREDIT = 1_000_000L
        const val EXPIRY_NOTICE_MS = 30L * 24 * 60 * 60 * 1000
        const val LIMIT_ID = 1
        const val CREDIT_ID = 2
        const val EXPIRY_ID = 3
    }
}
