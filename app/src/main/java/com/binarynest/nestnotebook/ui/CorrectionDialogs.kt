package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.core.Keyterms
import com.binarynest.nestnotebook.core.MistakePlace
import com.binarynest.nestnotebook.core.Money
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Prices
import com.binarynest.nestnotebook.core.Segment
import com.binarynest.nestnotebook.core.Vocabulary
import com.binarynest.nestnotebook.core.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What custom terms add to the price of transcribing an hour. */
fun termsPrice(): String {
    val now = System.currentTimeMillis()
    return Money.format(Prices.scribePerHour(withTerms = true, now) - Prices.scribePerHour(withTerms = false, now))
}

/**
 * After a paragraph was corrected from [old] to [new]: offers to remember the term, then to correct the same mistake elsewhere.
 * Calls [onDone] when there is nothing (more) to ask.
 */
@Composable
fun AfterCorrection(notebook: Notebook, recordingId: Long, segments: List<Segment>, idx: Int, old: String, new: String, onDone: () -> Unit) {
    val writer = rememberWriter()
    var asked by rememberSaveable { mutableStateOf(false) }
    // As they were at the correction: the answer to the first question would change them.
    val existing = rememberSaveable { notebook.keyterms }
    val terms = remember(old, new) { Vocabulary.suggest(old, new, existing).map { it.right } }
    if (!asked && terms.isNotEmpty()) {
        ChoiceDialog(
            title = if (terms.size == 1) "Add \"${terms[0]}\" to the terms for ${notebook.name}?" else "Add these to the terms for ${notebook.name}?",
            text = "This helps ElevenLabs spell it right the next time you transcribe a recording in this notebook." +
                if (Keyterms.clean(existing).isEmpty()) " Custom terms add ${termsPrice()} per hour to transcription." else "",
            items = terms.map(::AnnotatedString),
            action = { "Add" },
            onDismiss = { asked = true },
        ) { chosen ->
            asked = true
            writer.write { chosen.forEach { addKeyterm(notebook.id, terms[it]) } }
        }
        return
    }
    // The list on screen can still have the old text of the paragraph that was just corrected.
    val places by produceState<List<MistakePlace>?>(null) {
        value = withContext(Dispatchers.Default) {
            Vocabulary.places(segments.map { if (it.idx == idx) it.copy(text = new) else it }, Vocabulary.corrections(old, new))
        }
    }
    val found = places ?: return
    if (found.isEmpty()) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    ChoiceDialog(
        title = "Also correct ${count(found.size, "other place")} in this recording?",
        text = "Tapping a word in a corrected paragraph plays it from its beginning.",
        items = found.map { excerpt(it) },
        action = { if (it == found.size) "Correct all" else "Correct $it" },
        always = true,
        onDismiss = onDone,
    ) { chosen ->
        writer.write { correctPlaces(recordingId, chosen.map { found[it] }) }
        onDone()
    }
}

private const val AROUND = 40

@Composable
private fun excerpt(place: MistakePlace): AnnotatedString = buildAnnotatedString {
    val from = (place.range.first - AROUND).coerceAtLeast(0)
    val to = (place.range.last + 1 + AROUND).coerceAtMost(place.text.length)
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(formatTime(place.startMs)) }
    append("  ")
    if (from > 0) append("…")
    append(place.text.substring(from, place.range.first))
    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(place.text.substring(place.range)) }
    append(' ')
    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)) { append(place.replacement) }
    append(place.text.substring(place.range.last + 1, to))
    if (to < place.text.length) append("…")
}

/** All [items] start out chosen. A single one is only listed with [always]. */
@Composable
private fun ChoiceDialog(
    title: String,
    text: String,
    items: List<AnnotatedString>,
    action: (Int) -> String,
    always: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit,
) {
    var left by rememberSaveable { mutableStateOf(listOf<Int>()) }
    val chosen = items.indices.filter { it !in left }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            // One list, so that the explanation scrolls too when there is little room.
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item { Text(text, Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (always || items.size > 1) itemsIndexed(items) { i, item ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(i !in left, role = Role.Checkbox) { on -> left = if (on) left - i else left + i }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked = i !in left, onCheckedChange = null)
                        Text(item, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onConfirm(chosen) }) { Text(action(chosen.size), fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("No") } },
    )
}
