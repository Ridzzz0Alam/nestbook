package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.SearchHit
import com.binarynest.nestnotebook.core.SearchText
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.nest

@Composable
fun SearchScreen(nav: Navigator) {
    val settings = LocalContext.current.nest.settings
    var text by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var period by rememberSaveable { mutableIntStateOf(0) }
    var notebookId by rememberSaveable { mutableStateOf<Long?>(null) }
    var recent by remember { mutableStateOf(settings.recentSearches) }
    val notebooks by rememberQuery { notebooks() }
    val hits by rememberQuery(text) { if (text.trim().length < 2) emptyList<SearchHit>() else search(text) }
    val found = hits
    val groups = remember(found, kind, period, notebookId) {
        val day = 24L * 60 * 60 * 1000
        val cutoff = when (period) {
            1 -> System.currentTimeMillis() - 7 * day
            2 -> System.currentTimeMillis() - 30 * day
            else -> 0L
        }
        found.orEmpty().filter { hit ->
            (kind == 0 || (kind == 1) == (hit.recordingId != null)) && hit.timeMs >= cutoff &&
                (notebookId == null || hit.notebookId == notebookId)
        }.groupBy { it.recordingId to it.noteId }.values.toList()
    }
    val focus = remember { FocusRequester() }
    // Only on arrival, not again when coming back from a result.
    LaunchedEffect(Unit) { if (text.isEmpty()) focus.requestFocus() }

    fun keepSearch() {
        settings.addRecentSearch(text)
        recent = settings.recentSearches
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        placeholder = { Text("Search recordings and notes", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(20.dp)) },
                        trailingIcon = if (text.isEmpty()) null else ({ IconAction(R.drawable.ic_close, "Clear") { text = "" } }),
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keepSearch()
                            defaultKeyboardAction(ImeAction.Done)
                        }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    TextButton(onClick = nav.back) {
                        Text("Cancel", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterMenu(listOf("All", "Transcripts", "Notes"), kind) { kind = it }
                    FilterMenu(listOf("Any time", "Last 7 days", "Last 30 days"), period) { period = it }
                    val list = notebooks.orEmpty()
                    FilterMenu(listOf("All notebooks") + list.map { it.name }, list.indexOfFirst { it.id == notebookId } + 1) { i ->
                        notebookId = list.getOrNull(i - 1)?.id
                    }
                }
                RowDivider()
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            when {
                text.trim().length < 2 -> if (recent.isEmpty()) {
                    NoteBand("Type at least two letters. Accents don't matter: \"eloadas\" also finds \"előadás\".")
                } else {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        SectionBand("Recent searches")
                        RowGroup(*recent.map<String, @Composable () -> Unit> { { RecentRow(it) { text = it } } }.toTypedArray())
                        TextButton(
                            onClick = {
                                settings.clearRecentSearches()
                                recent = emptyList()
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) { Text("Clear recent searches") }
                    }
                }
                found == null -> Unit
                found.isEmpty() -> EmptyState("Nothing found", "Try different keywords or check another spelling.", R.drawable.ic_search)
                groups.isEmpty() -> EmptyState("No results with these filters", "Try another type, time or notebook.", R.drawable.ic_search)
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "count") { NoteBand(count(groups.sumOf { it.size }, "result")) }
                    items(groups, key = { "${it.first().recordingId}-${it.first().noteId}" }) { group ->
                        ResultGroup(group, text) { hit ->
                            keepSearch()
                            val recording = hit.recordingId
                            val note = hit.noteId
                            if (recording != null) nav.recording(recording, hit.segmentIdx ?: -1) else if (note != null) nav.note(note)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentRow(search: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(rowColor()).clickableRow(onClick).padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Icon(
        painterResource(R.drawable.ic_search), contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp),
    )
    Text(search, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The first option means "no filter"; any other is shown as switched on. */
@Composable
private fun FilterMenu(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected > 0,
            onClick = { open = true },
            label = { Text(options[selected], maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_chevron_down), contentDescription = null, modifier = Modifier.size(16.dp)) },
            colors = chipColors(),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    trailingIcon = if (i == selected) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSelect(i)
                    },
                )
            }
        }
    }
}

/** Everything found in one recording or note. */
@Composable
private fun ResultGroup(hits: List<SearchHit>, query: String, onOpen: (SearchHit) -> Unit) {
    val first = hits.first()
    Column(Modifier.fillMaxWidth().background(rowColor())) {
        RowDivider()
        Text(
            first.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp).semantics { heading() },
        )
        MetaRow(
            R.drawable.ic_calendar to dateAndTime(LocalContext.current, first.timeMs),
            if (first.recordingId != null) R.drawable.ic_mic to "Transcript" else R.drawable.ic_notes to "Note",
        )
        val mark = SpanStyle(background = nestColors.highlight, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        hits.forEach { hit ->
            val shown = remember(hit, query, mark) {
                val excerpt = SearchText.excerpt(hit.snippet, query)
                buildAnnotatedString {
                    append(excerpt)
                    SearchText.matches(excerpt, query).forEach { addStyle(mark, it.first, it.last + 1) }
                }
            }
            Row(
                Modifier.fillMaxWidth().clickableRow { onOpen(hit) }.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                hit.startMs?.let {
                    Text(
                        formatTime(it), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(shown, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        RowDivider()
    }
}
