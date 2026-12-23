package com.binarynest.nestnotebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Citations
import com.binarynest.nestnotebook.core.Export
import com.binarynest.nestnotebook.core.Note
import com.binarynest.nestnotebook.nest

@Composable
fun NoteScreen(id: Long, nav: Navigator) {
    val found by rememberQuery(id) { listOfNotNull(note(id)) }
    val note = found?.firstOrNull() ?: return
    // An empty note opens ready to type.
    var editing by rememberSaveable { mutableStateOf(note.body.isEmpty()) }
    if (editing) NoteEditor(note) { editing = false } else NoteView(note, nav) { editing = true }
}

@Composable
private fun NoteEditor(note: Note, onDone: () -> Unit) {
    val writer = rememberWriter()
    var title by rememberSaveable { mutableStateOf(note.title) }
    var body by rememberSaveable { mutableStateOf(note.body) }
    fun save() {
        val newTitle = title.trim().ifEmpty { "Untitled note" }
        if (newTitle != note.title || body != note.body) writer.write { updateNote(note.id, newTitle, body) }
        onDone()
    }
    // Leaving always saves, so nothing typed is lost.
    BackHandler { save() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar("Edit note", onBack = { save() }, showDivider = true) {
                TextButton(onClick = { save() }) {
                    Text("Save", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
        ) {
            val colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            )
            TextField(
                title, { title = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("Title", style = MaterialTheme.typography.headlineSmall) },
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                singleLine = true, colors = colors,
            )
            RowDivider()
            TextField(
                body, { body = it }, Modifier.fillMaxWidth().weight(1f),
                placeholder = { Text("Write your note…") },
                textStyle = MaterialTheme.typography.bodyLarge, colors = colors,
            )
        }
    }
}

@Composable
private fun NoteView(note: Note, nav: Navigator, onEdit: () -> Unit) {
    val context = LocalContext.current
    val writer = rememberWriter()
    val export = rememberMarkdownExport()
    val labels by rememberQuery(note.id, note.body) { citationLabels(Citations.all(note.body)) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar("", nav.back) {
                TextButton(onClick = onEdit) {
                    Text("Edit", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
                MoreMenu(
                    listOf<Pair<String, () -> Unit>>(
                        "Export as Markdown" to {
                            export(note.title) {
                                val names = context.nest.repository.citationLabels(Citations.all(note.body))
                                "# ${note.title}\n\n" + Export.readableCitations(note.body) { names[it] }
                            }
                        },
                        "Delete" to { deleting = true },
                    ),
                )
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        ) {
            BigTitle(note.title)
            MetaRow(
                *listOfNotNull(
                    R.drawable.ic_calendar to dateAndTime(context, note.updatedAt),
                    if (note.aiGenerated) R.drawable.ic_sparkles to "Made with AI" else null,
                ).toTypedArray(),
            )
            RowDivider()
            labels?.let {
                SelectionContainer(Modifier.padding(horizontal = 16.dp, vertical = 18.dp)) { MarkdownText(note.body, it, nav::cite) }
            }
        }
    }
    if (deleting) {
        ConfirmDialog(
            "Move this note to Trash?",
            "You can restore it from Trash later.",
            "Move to Trash",
            onDismiss = { deleting = false },
        ) {
            nav.back()
            writer.write { deleteNote(note.id) }
        }
    }
}
