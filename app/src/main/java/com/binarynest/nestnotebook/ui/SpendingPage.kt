package com.binarynest.nestnotebook.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.core.Credit
import com.binarynest.nestnotebook.core.CreditKind
import com.binarynest.nestnotebook.core.CreditLeft
import com.binarynest.nestnotebook.core.CreditState
import com.binarynest.nestnotebook.core.Credits
import com.binarynest.nestnotebook.core.Money
import com.binarynest.nestnotebook.core.MonthSpend
import com.binarynest.nestnotebook.core.Prices
import com.binarynest.nestnotebook.core.TokenPrice
import com.binarynest.nestnotebook.core.UsageKind
import com.binarynest.nestnotebook.core.UsageRow
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.data.LlmPurpose
import com.binarynest.nestnotebook.nest
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date

private const val RECENT = 20

private data class SpendingView(val month: MonthSpend, val credit: CreditState, val credits: List<Credit>, val recent: List<UsageRow>)

private sealed interface SpendingDialog {
    data object Limit : SpendingDialog
    data object AddCredit : SpendingDialog
    data object Correct : SpendingDialog
    data class Remove(val credit: Credit) : SpendingDialog
    data class Price(val model: String) : SpendingDialog
}

@Composable
fun SpendingPage(nav: Navigator) {
    val context = LocalContext.current
    val app = context.nest
    val settings = app.settings
    val writer = rememberWriter()
    val view by remember {
        app.repository.observeSpending {
            val now = System.currentTimeMillis()
            val usage = usage()
            val credits = credits()
            SpendingView(
                MonthSpend.of(usage, credits, now, ZoneId.systemDefault()), Credits.remaining(credits, usage, now), credits,
                usage.filter { it.kind != UsageKind.CORRECTION }.takeLast(RECENT).reversed(),
            )
        }
    }.collectAsStateWithLifecycle(initialValue = null)
    var limit by remember { mutableStateOf(settings.monthlyLimitMicros) }
    var pricesChanged by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<SpendingDialog?>(null) }
    val provider = remember { settings.provider }
    val models = remember { LlmPurpose.entries.map { settings.modelFor(provider, it) }.filter { it.isNotEmpty() }.distinct() }

    SettingsList("Spending", nav) {
        val shown = view ?: return@SettingsList
        val total = shown.month.total
        DetailBlock("This month", "Estimates by this app. A limit set at the provider is the only hard stop.") {
            Text(
                if (limit > 0) "${Money.format(total)} of ${Money.format(limit)}" else Money.format(total),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (limit > 0) {
                LinearProgressIndicator(
                    progress = { (total.toFloat() / limit).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (total >= limit / 5 * 4) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
        RowGroup(
            *listOfNotNull<@Composable () -> Unit>(
                { ValueRow("Transcription", Money.format(shown.month.transcription)) },
                { ValueRow("AI for notes and chat", Money.format(shown.month.ai)) },
                if (shown.month.paidByPlan > 0) {
                    { ValueRow("Paid by your ElevenLabs plan, not counted", Money.format(shown.month.paidByPlan)) }
                } else {
                    null
                },
                if (shown.month.unknown > 0) {
                    { ValueRow("Requests with unknown cost, not counted", "${shown.month.unknown}") }
                } else {
                    null
                },
                { LinkRow("Monthly limit", if (limit > 0) Money.format(limit) else "No limit") { dialog = SpendingDialog.Limit } },
            ).toTypedArray(),
        )
        NoteBand("Anything that would go over the limit asks first.")

        SectionBand("ElevenLabs credit")
        CreditRows(shown, onAdd = { dialog = SpendingDialog.AddCredit }, onCorrect = { dialog = SpendingDialog.Correct }) {
            dialog = SpendingDialog.Remove(it)
        }
        NoteBand(
            "The app can't read your balance. Enter the credit you buy, and it keeps count. Use outside this app isn't seen: " +
                "correct the balance when it differs from the ElevenLabs site.",
        )

        if (models.isNotEmpty()) {
            SectionBand("AI prices per million tokens")
            RowGroup(
                *models.map<String, @Composable () -> Unit> { model ->
                    {
                        val price = remember(pricesChanged) { app.spending.price(provider, model) }
                        LinkRow(model, price?.let { "${Money.formatExact(it.input)} in\n${Money.formatExact(it.output)} out" } ?: "Unknown") {
                            dialog = SpendingDialog.Price(model)
                        }
                    }
                }.toTypedArray(),
            )
            NoteBand("Without a price, requests still work, but they don't count toward the limit. You find it on your provider's site.")
            if (models.any { Prices.hasOffPeak(provider, it) }) {
                NoteBand("Ollama charges half for DeepSeek outside 12:00 to 18:00 UTC on weekdays, and the app follows that. A price you enter yourself is used at all hours.")
            }
        }

        if (shown.recent.isNotEmpty()) {
            SectionBand("Last requests")
            RowGroup(*shown.recent.map<UsageRow, @Composable () -> Unit> { row -> { UsageLine(row) } }.toTypedArray())
            if (shown.recent.any { !it.settled }) NoteBand("No answer yet: still running, or the answer was lost. You may have been charged.")
        }
    }

    val close = { dialog = null }
    when (val open = dialog) {
        null -> Unit
        SpendingDialog.Limit -> AmountsDialog(
            "Monthly limit", "In dollars. 0 means no limit.", listOf("Limit" to Money.formatExact(limit).drop(1)), onDismiss = close,
        ) { (amount) ->
            settings.monthlyLimitMicros = amount
            limit = amount
        }
        SpendingDialog.Correct -> AmountsDialog(
            "Correct the balance", "Type the amount the ElevenLabs site shows, in dollars.", listOf("Balance" to ""), onDismiss = close,
        ) { (amount) -> writer.write { app.spending.guard.correctBalance(amount) } }
        is SpendingDialog.Price -> {
            val price = app.spending.price(provider, open.model)
            AmountsDialog(
                "Price per million tokens", open.model,
                listOf(
                    "Input" to price?.let { Money.formatExact(it.input).drop(1) }.orEmpty(),
                    "Output" to price?.let { Money.formatExact(it.output).drop(1) }.orEmpty(),
                ),
                onDismiss = close,
                other = if (settings.handPrice(provider, open.model) == null) null else {
                    "Remove" to {
                        settings.setHandPrice(provider, open.model, null)
                        pricesChanged++
                    }
                },
            ) { (input, output) ->
                settings.setHandPrice(provider, open.model, TokenPrice(input, output))
                pricesChanged++
            }
        }
        SpendingDialog.AddCredit -> AddCreditDialog(close) { kind, amount, from, until ->
            writer.write { usageStore.addCredit(kind, amount, from, until) }
        }
        is SpendingDialog.Remove -> ConfirmDialog(
            "Remove this credit?", "Only this app's count changes, not your ElevenLabs account.", "Remove", close,
        ) { writer.write { usageStore.removeCredit(open.credit.id) } }
    }
}

@Composable
private fun CreditRows(shown: SpendingView, onAdd: () -> Unit, onCorrect: () -> Unit, onRemove: (Credit) -> Unit) {
    val context = LocalContext.current
    val state = shown.credit
    RowGroup(
        *buildList<@Composable () -> Unit> {
            if (shown.credits.isNotEmpty()) add { ValueRow("Left", "${Money.format(state.total)}\n${hoursLeft(state.total)}") }
            state.left.forEach { (credit, micros) -> add { CreditRow(CreditLeft(credit, micros)) { onRemove(credit) } } }
            if (state.notCovered > 0) add { ValueRow("Not covered by any credit", Money.format(state.notCovered)) }
            add { LinkRow("Add credit", onClick = onAdd) }
            if (state.left.isNotEmpty()) add { LinkRow("Correct the balance", onClick = onCorrect) }
            add { LinkRow("Open the ElevenLabs site") { context.openElevenLabs() } }
        }.toTypedArray(),
    )
}

@Composable
private fun CreditRow(left: CreditLeft, onRemove: () -> Unit) {
    val name = if (left.credit.kind == CreditKind.PLAN) "Plan" else "Prepaid"
    LinkRow("$name, until ${date(left.credit.expiresAt)}", Money.format(left.micros), onRemove)
}

@Composable
private fun UsageLine(row: UsageRow) {
    val context = LocalContext.current
    val what = if (row.kind == UsageKind.TRANSCRIPTION) "Transcription, ${formatTime(row.audioMs)}" else row.model
    val cost = row.costMicros?.let(Money::format) ?: "cost unknown"
    ValueRow("$what\n${dateAndTime(context, row.createdAt)}", if (row.settled) cost else "$cost\nno answer yet")
}

/** The lower number is with custom terms, which cost more. */
private fun hoursLeft(micros: Long): String {
    val now = System.currentTimeMillis()
    val fewest = micros / Prices.scribePerHour(withTerms = true, now)
    val most = micros / Prices.scribePerHour(withTerms = false, now)
    return when {
        most == 0L -> "less than an hour"
        most == 1L -> "about 1 hour"
        fewest == most -> "about $most hours"
        else -> "about $fewest to $most hours"
    }
}

private fun date(time: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))

fun Context.openElevenLabs() = try {
    startActivity(Intent(Intent.ACTION_VIEW, "https://elevenlabs.io/app/subscription".toUri()))
} catch (_: ActivityNotFoundException) {
    toast("No browser found. Open elevenlabs.io yourself.")
}

/** Asks whether a request may go over the monthly limit. */
@Composable
fun OverLimitDialog(text: String, onCancel: () -> Unit, onGoOver: () -> Unit) = AlertDialog(
    onDismissRequest = onCancel,
    shape = RoundedCornerShape(22.dp),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    title = { Text("Go over your limit?", fontWeight = FontWeight.Bold) },
    text = { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) },
    confirmButton = { TextButton(onClick = onGoOver) { Text("Go over once", fontWeight = FontWeight.SemiBold) } },
    dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
)

@Composable
private fun AmountField(label: String, text: String, onChange: (String) -> Unit) = OutlinedTextField(
    text,
    { onChange(it.take(10)) },
    Modifier.fillMaxWidth(),
    label = { Text(label) },
    prefix = { Text("$") },
    isError = text.isNotBlank() && Money.parse(text) == null,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    singleLine = true,
    shape = RoundedCornerShape(14.dp),
)

@Composable
private fun AmountsDialog(
    title: String,
    text: String,
    fields: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    other: Pair<String, () -> Unit>? = null,
    onSave: (List<Long>) -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf(fields.map { it.second }) }
    val amounts = typed.map(Money::parse)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                fields.forEachIndexed { i, (label, _) ->
                    AmountField(label, typed[i]) { new -> typed = typed.mapIndexed { j, old -> if (i == j) new else old } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = amounts.none { it == null }, onClick = {
                onDismiss()
                onSave(amounts.filterNotNull())
            }) { Text("Save", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            Row {
                other?.let { (label, action) ->
                    TextButton(onClick = {
                        onDismiss()
                        action()
                    }) { Text(label) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun AddCreditDialog(onDismiss: () -> Unit, onSave: (kind: CreditKind, amount: Long, from: Long, until: Long) -> Unit) {
    val zone = ZoneId.systemDefault()
    val today = remember { LocalDate.now(zone) }
    var kind by rememberSaveable { mutableStateOf(CreditKind.TOPUP) }
    var typed by rememberSaveable { mutableStateOf("") }
    var bought by rememberSaveable { mutableStateOf(today) }
    var ends by rememberSaveable { mutableStateOf(today.plusMonths(1)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val prepaid = kind == CreditKind.TOPUP
    val day = if (prepaid) bought else ends
    val amount = Money.parse(typed)?.takeIf { it > 0 }
    fun start(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    // Prepaid credit lasts 12 months. A plan still works on its last day.
    val until = if (prepaid) start(bought.plusMonths(12)) else start(ends.plusDays(1))
    val possible = until > System.currentTimeMillis() && (!prepaid || !bought.isAfter(today))

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("Add credit", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.selectableGroup()) {
                    for ((value, label) in listOf(CreditKind.TOPUP to "Prepaid credit", CreditKind.PLAN to "Included in a plan")) {
                        Row(
                            Modifier.fillMaxWidth().selectable(kind == value, role = Role.RadioButton) { kind = value }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RadioButton(kind == value, onClick = null)
                            Text(label)
                        }
                    }
                }
                AmountField(if (prepaid) "Amount bought" else "Amount left now", typed) { typed = it }
                TextButton(onClick = { picking = true }) { Text((if (prepaid) "Bought on " else "Plan ends on ") + date(start(day))) }
                Text(
                    when {
                        !possible && prepaid -> "Choose a day in the past 12 months."
                        !possible -> "This plan has already ended."
                        prepaid -> "Expires on ${date(until)}, 12 months after you bought it."
                        else -> "What is left then doesn't carry over in this count."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (possible) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null && possible, onClick = {
                onDismiss()
                // Credit bought today counts from now: what was transcribed earlier today was paid from something else.
                val from = if (prepaid && bought.isBefore(today)) start(bought) else System.currentTimeMillis()
                onSave(kind, amount!!, from, until)
            }) { Text("Add", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (picking) {
        // The picker works with midnight in UTC, whatever the phone's time zone is.
        val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    state.selectedDateMillis?.let {
                        val chosen = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        if (prepaid) bought = chosen else ends = chosen
                    }
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
    }
}
