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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.TrashEntry
import com.binarynest.nestnotebook.core.TrashKind
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.nest

private fun describe(entry: TrashEntry): String = listOfNotNull(
    when (entry.kind) {
        TrashKind.NOTEBOOK -> "Notebook"
        TrashKind.RECORDING -> "Recording"
        TrashKind.NOTE -> "Note"
    },
    entry.durationMs.takeIf { it > 0 }?.let(::formatTime),
    "deleted ${relativeDate(entry.deletedAt)}",
).joinToString(" · ")

@Composable
fun TrashScreen(nav: Navigator) {
    val context = LocalContext.current
    val writer = rememberWriter()
    val entries by rememberQuery { trash() }
    val days = remember { context.nest.settings.trashDays }
    val items = entries.orEmpty()
    // Not saved across process death: an entry isn't something Android can store.
    var toDelete by remember { mutableStateOf<TrashEntry?>(null) }
    var emptyAll by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { writer.write { purgeTrash(days) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar("Trash", nav.back, showDivider = true) {
                if (items.isNotEmpty()) {
                    TextButton(onClick = { emptyAll = true }) {
                        Text("Empty trash", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
    ) { padding ->
        when {
            entries == null -> Unit
            items.isEmpty() -> EmptyState(
                title = "Trash is empty",
                text = "Deleted notebooks, recordings and notes can be restored from here.",
                icon = R.drawable.ic_trash,
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "count") {
                    Text(
                        if (days > 0) "Removed for good after $days days. You can change this in Settings." else "Kept until you remove them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                items(items, key = { "${it.kind}${it.id}" }) { entry ->
                    TrashRow(entry, onRestore = { writer.write { restore(entry) } }, onDeleteForever = { toDelete = entry })
                }
            }
        }
    }

    toDelete?.let { entry ->
        ConfirmDialog(
            "Delete forever?",
            "\"${entry.title}\" can't be brought back.",
            "Delete forever",
            onDismiss = { toDelete = null },
        ) { writer.write { deleteForever(entry) } }
    }

    if (emptyAll) {
        ConfirmDialog(
            "Empty the trash?",
            "Everything in the trash is removed from this phone for good.",
            "Empty trash",
            onDismiss = { emptyAll = false },
        ) {
            writer.write { emptyTrash() }
        }
    }
}

@Composable
private fun TrashRow(entry: TrashEntry, onRestore: () -> Unit, onDeleteForever: () -> Unit) {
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
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    describe(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRestore) {
                Icon(
                    painterResource(R.drawable.ic_restore),
                    contentDescription = "Restore ${entry.title}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = onDeleteForever) {
                Icon(
                    painterResource(R.drawable.ic_trash),
                    contentDescription = "Delete ${entry.title} forever",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
