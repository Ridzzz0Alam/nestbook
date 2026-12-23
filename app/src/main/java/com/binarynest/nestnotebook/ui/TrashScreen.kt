package com.binarynest.nestnotebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.TrashEntry
import com.binarynest.nestnotebook.core.TrashKind
import com.binarynest.nestnotebook.core.SearchText
import com.binarynest.nestnotebook.core.roughDuration
import com.binarynest.nestnotebook.nest

private const val DAY = 24L * 60 * 60 * 1000

private enum class TrashSort(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name") }

private val TrashEntry.key get() = "$kind$id"

private fun describe(entry: TrashEntry): String = listOfNotNull(
    when (entry.kind) {
        TrashKind.NOTEBOOK -> "Notebook"
        TrashKind.RECORDING -> "Recording"
        TrashKind.NOTE -> "Note"
    },
    entry.durationMs.takeIf { it > 0 }?.let(::roughDuration),
    "deleted ${relativeDate(entry.deletedAt)}",
).joinToString(" · ")

@Composable
fun TrashScreen(nav: Navigator) {
    val context = LocalContext.current
    val writer = rememberWriter()
    val entries by rememberQuery { trash() }
    val days = remember { context.nest.settings.trashDays }
    var sort by rememberSaveable { mutableStateOf(TrashSort.NEWEST) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var emptyAll by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { writer.write { purgeTrash(days) } }

    val items = remember(entries, sort) {
        when (sort) {
            TrashSort.NEWEST -> entries.orEmpty().sortedByDescending { it.deletedAt }
            TrashSort.OLDEST -> entries.orEmpty().sortedBy { it.deletedAt }
            TrashSort.NAME -> entries.orEmpty().sortedBy { SearchText.fold(it.title) }
        }
    }
    val selected = items.filter { it.key in chosen }
    fun stop() {
        selecting = false
        chosen = emptyList()
    }
    // Restoring or deleting the last entry leaves nothing to select.
    LaunchedEffect(entries?.isEmpty()) { if (entries?.isEmpty() == true) stop() }
    BackHandler(enabled = selecting) { stop() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            if (selected.isEmpty()) "Select items" else "${selected.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    },
                    navigationIcon = { TextButton(onClick = { stop() }) { Text("Cancel") } },
                    actions = {
                        val all = selected.size == items.size
                        TextButton(onClick = { chosen = if (all) emptyList() else items.map { it.key } }) {
                            Text(if (all) "Select none" else "Select all")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            } else {
                TopBar("", nav.back) {
                    if (items.isNotEmpty()) TextButton(onClick = { selecting = true }) { Text("Select") }
                }
            }
        },
        bottomBar = {
            if (selecting) Column(Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                RowDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(
                        onClick = { deleting = true }, enabled = selected.isNotEmpty(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete forever") }
                    TextButton(
                        onClick = {
                            val entriesToRestore = selected
                            stop()
                            writer.write { entriesToRestore.forEach(::restore) }
                        },
                        enabled = selected.isNotEmpty(),
                    ) { Text("Restore") }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "title") {
                Column {
                    BigTitle("Trash")
                    Text(
                        if (days > 0) "Things that have been here for more than $days days are deleted automatically." else "Things stay here until you remove them.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    if (items.isNotEmpty()) Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = { emptyAll = true }) { Text("Empty trash now") }
                        SortMenu(sort) { sort = it }
                    }
                }
            }
            if (entries?.isEmpty() == true) item(key = "empty") {
                Box(Modifier.fillParentMaxHeight(0.6f)) {
                    EmptyState("Trash is empty", "Deleted notebooks, recordings and notes can be restored from here.", R.drawable.ic_trash)
                }
            }
            items(items, key = { it.key }) { entry ->
                TrashRow(entry, days, selecting, entry.key in chosen) {
                    selecting = true
                    chosen = if (entry.key in chosen) chosen - entry.key else chosen + entry.key
                }
            }
        }
    }

    if (deleting) {
        ConfirmDialog(
            "Delete forever?",
            if (selected.size == 1) "\"${selected.first().title}\" can't be brought back." else "These ${selected.size} items can't be brought back.",
            "Delete forever",
            onDismiss = { deleting = false },
        ) {
            val entriesToDelete = selected
            stop()
            writer.write { entriesToDelete.forEach(::deleteForever) }
        }
    }

    if (emptyAll) {
        ConfirmDialog(
            "Empty the trash?",
            "Everything in the trash is removed from this phone for good.",
            "Empty trash",
            onDismiss = { emptyAll = false },
        ) {
            stop()
            writer.write { emptyTrash() }
        }
    }
}

@Composable
private fun SortMenu(sort: TrashSort, onSort: (TrashSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(sort.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(
                painterResource(R.drawable.ic_chevron_down), contentDescription = "Change the order",
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TrashSort.entries.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = {
                    open = false
                    onSort(option)
                })
            }
        }
    }
}

@Composable
private fun TrashRow(entry: TrashEntry, days: Int, selecting: Boolean, chosen: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (chosen) colors.surfaceContainer else colors.background)
            .toggleable(chosen, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val circle = Modifier.size(40.dp).clip(CircleShape)
        Box(
            when {
                chosen -> circle.background(colors.primary)
                selecting -> circle.border(1.5.dp, colors.outline, CircleShape)
                else -> circle.background(colors.surfaceContainer)
            },
            contentAlignment = Alignment.Center,
        ) {
            if (chosen || !selecting) Icon(
                painterResource(
                    when {
                        chosen -> R.drawable.ic_check
                        entry.kind == TrashKind.NOTEBOOK -> R.drawable.ic_folder
                        entry.kind == TrashKind.RECORDING -> R.drawable.ic_mic
                        else -> R.drawable.ic_notes
                    },
                ),
                contentDescription = null,
                tint = if (chosen) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                describe(entry), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (days > 0) {
            val left = (days - (System.currentTimeMillis() - entry.deletedAt) / DAY).coerceIn(0, days.toLong())
            Text("${count(left.toInt(), "day")} left", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    HorizontalDivider(Modifier.padding(start = 68.dp), thickness = 0.6.dp, color = colors.outlineVariant)
}
