package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Note
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.formatTime

private sealed interface TrashItem {
    val key: String
    val title: String
    val subtitle: String

    data class Audio(val recording: Recording) : TrashItem {
        override val key = "r${recording.id}"
        override val title = recording.title
        override val subtitle = "${formatTime(recording.durationMs)} · ${relativeDate(recording.createdAt)}"
    }

    data class Text(val note: Note) : TrashItem {
        override val key = "n${note.id}"
        override val title = note.title
        override val subtitle = "Note · ${relativeDate(note.updatedAt)}"
    }
}

@Composable
fun TrashScreen(nav: Navigator) {
    val writer = rememberWriter()
    val recordings by rememberQuery { trashedRecordings() }
    val notes by rememberQuery { trashedNotes() }
    val trashItems = remember(recordings, notes) {
        recordings.orEmpty().map { TrashItem.Audio(it) } + notes.orEmpty().map { TrashItem.Text(it) }
    }
    var deleteForever by rememberSaveable { mutableStateOf<TrashItem?>(null) }
    var emptyAll by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar("Trash", nav.back, showDivider = true) {
                if (trashItems.isNotEmpty()) {
                    TextButton(onClick = { emptyAll = true }) {
                        Text("Empty trash", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
    ) { padding ->
        when {
            recordings == null || notes == null -> Unit
            trashItems.isEmpty() -> EmptyState(
                title = "Trash is empty",
                text = "Deleted recordings and notes stay here until you remove them for good.",
                icon = R.drawable.ic_trash,
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "count") {
                    Text(
                        "${trashItems.size} ITEMS",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                items(trashItems.size, key = { trashItems[it].key }) { index ->
                    val item = trashItems[index]
                    TrashRow(
                        item = item,
                        onRestore = {
                            writer.write {
                                when (item) {
                                    is TrashItem.Audio -> restoreRecording(item.recording.id)
                                    is TrashItem.Text -> restoreNote(item.note.id)
                                }
                            }
                        },
                        onDeleteForever = { deleteForever = item },
                    )
                }
            }
        }
    }

    deleteForever?.let { item ->
        ConfirmDialog(
            "Delete forever?",
            "\"${item.title}\" can't be brought back.",
            "Delete forever",
            onDismiss = { deleteForever = null },
        ) {
            val target = item
            writer.write {
                when (target) {
                    is TrashItem.Audio -> deleteRecordingForever(target.recording.id)
                    is TrashItem.Text -> deleteNoteForever(target.note.id)
                }
            }
        }
    }

    if (emptyAll) {
        ConfirmDialog(
            "Empty the trash?",
            "All recordings and notes in the trash are removed from this phone for good.",
            "Empty trash",
            onDismiss = { emptyAll = false },
        ) {
            writer.write { emptyTrash() }
        }
    }
}

@Composable
private fun TrashRow(item: TrashItem, onRestore: () -> Unit, onDeleteForever: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRestore) {
                Icon(
                    painterResource(R.drawable.ic_restore),
                    contentDescription = "Restore",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = onDeleteForever) {
                Icon(
                    painterResource(R.drawable.ic_trash),
                    contentDescription = "Delete forever",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
