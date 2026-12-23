package com.binarynest.nestnotebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
            Modifier.fillMaxSize().padding(padding).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                title,
                { title = it },
                Modifier.fillMaxWidth(),
                label = { Text("Title") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
            OutlinedTextField(
                body,
                { body = it },
                Modifier.fillMaxWidth().weight(1f),
                label = { Text("Note") },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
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
            TopBar(note.title, nav.back, showDivider = true) {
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
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (note.aiGenerated) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_sparkles),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "AI Summary · Tap any time pill to jump to that moment.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
            labels?.let { SelectionContainer { MarkdownText(note.body, it, nav::cite) } }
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
