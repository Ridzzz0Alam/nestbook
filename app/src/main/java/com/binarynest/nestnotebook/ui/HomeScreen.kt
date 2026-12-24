package com.binarynest.nestnotebook.ui

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Folder
import com.binarynest.nestnotebook.core.HomeRecording
import com.binarynest.nestnotebook.core.HomeTask
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.Task
import com.binarynest.nestnotebook.core.roughDuration
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.RecorderService
import com.binarynest.nestnotebook.record.RecorderState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/** What a notebook is being chosen for. */
private enum class PickFor { RECORD, CHAT }

@Composable
fun HomeScreen(nav: Navigator) {
    val context = LocalContext.current
    val settings = context.nest.settings
    val notebooks by rememberQuery { notebooks() }
    val folders by rememberQuery { folders() }
    val recordings by rememberQuery { homeRecordings() }
    val tasks by rememberQuery { homeTasks() }
    val recorder by RecorderService.state.collectAsStateWithLifecycle()
    val startRecording = rememberRecordStarter(onStarted = { nav.notebook(it) })
    val writer = rememberWriter()
    var showNotebooks by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var chosenFolder by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var addingFolder by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<PickFor?>(null) }
    var setupDismissed by remember { mutableStateOf(settings.setupDismissed) }
    // The import screen asks which notebook the files belong in, as it does for shared files.
    val importAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { files: List<Uri> ->
        if (files.isNotEmpty()) context.nest.shared.value = files
    }

    val hasAnyKey = settings.scribeKey.isNotEmpty() || settings.llmKey(settings.provider).isNotEmpty()
    val list = notebooks
    LaunchedEffect(list?.isEmpty()) {
        // Only for someone new: a person with notebooks already knows the app.
        if (list?.isEmpty() == true && !settings.tourSeen) {
            settings.tourSeen = true
            nav.tour()
        }
    }
    val folder = folders?.firstOrNull { it.id == chosenFolder }
    val active = recorder as? RecorderState.Active

    fun pick(purpose: PickFor, id: Long) = when (purpose) {
        PickFor.RECORD -> startRecording(id)
        PickFor.CHAT -> nav.notebook(id, chat = true)
    }
    fun choose(purpose: PickFor) = when {
        list == null -> Unit
        list.isEmpty() -> adding = true
        list.size == 1 -> pick(purpose, list.first().id)
        else -> picking = purpose
    }

    BackHandler(enabled = showNotebooks) { showNotebooks = false }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar(if (showNotebooks) "Notebooks" else "Notewren", onBack = null) {
                Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RoundAction(R.drawable.ic_search, "Search") { nav.search() }
                    Box {
                        var open by remember { mutableStateOf(false) }
                        RoundAction(R.drawable.ic_add, "Add") { open = true }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            listOf<Triple<Int, String, () -> Unit>>(
                                Triple(R.drawable.ic_notes, "New notebook") { adding = true },
                                Triple(R.drawable.ic_folder, "New folder") { addingFolder = true },
                                Triple(R.drawable.ic_mic, "Import audio") { importAudio.launch("audio/*") },
                            ).forEach { (icon, label, onClick) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp)) },
                                    onClick = {
                                        open = false
                                        onClick()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            NestBottomDock(
                left = listOf(
                    DockAction(R.drawable.ic_home, "Home", active = !showNotebooks) { showNotebooks = false },
                    DockAction(R.drawable.ic_folder, "Notebooks", active = showNotebooks) { showNotebooks = true },
                ),
                right = listOf(
                    DockAction(R.drawable.ic_sparkles, "AI Chat") { choose(PickFor.CHAT) },
                    DockAction(R.drawable.ic_tune, "Settings") { nav.settings() },
                ),
                recordLabel = if (active != null) "Open live recording" else "Record",
                recordColor = if (active != null) nestColors.recording else MaterialTheme.colorScheme.primary,
                recordContentColor = if (active != null) nestColors.onRecording else MaterialTheme.colorScheme.onPrimary,
                onRecord = {
                    when {
                        active != null -> nav.notebook(active.notebookId)
                        recorder == RecorderState.Saving -> Unit
                        else -> choose(PickFor.RECORD)
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!showNotebooks) HomeTabs(tab) { tab = it }
            if (recorder != RecorderState.Idle) {
                ActiveRecordingBanner(recorder) { notebookId -> nav.notebook(notebookId) }
            }
            // Part of the lists, so that it scrolls away with them.
            val setup: (@Composable () -> Unit)? = if (hasAnyKey || setupDismissed) null else {
                {
                    SetupPromptCard(
                        onOpenSettings = { nav.settings() },
                        onDismiss = {
                            setupDismissed = true
                            settings.setupDismissed = true
                        },
                    )
                }
            }
            val picker = @Composable { FolderPicker(folders.orEmpty(), folder) { chosenFolder = it } }
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    title = "No notebooks yet",
                    text = "Create a notebook for each course, lecture series, or meeting. Recordings, transcripts, notes, and AI chat stay organized inside.",
                    icon = R.drawable.ic_folder,
                    actionLabel = "Create your first notebook",
                    onAction = { adding = true },
                )
                showNotebooks -> NotebookList(
                    list, folders.orEmpty(), folder, active?.notebookId, nav, setup,
                    onFolder = { chosenFolder = it }, onNewFolder = { addingFolder = true },
                )
                tab == 0 -> RecordingFeed(recordings?.filter { folder == null || it.folderId == folder.id }, nav, picker, setup)
                else -> TaskFeed(tasks?.filter { folder == null || it.folderId == folder.id }, nav, picker, setup)
            }
        }
    }

    if (adding) {
        NewNotebookSheet(onDismiss = { adding = false }) { name, language ->
            showNotebooks = true
            writer.write { addNotebook(name, language, folder?.id) }
        }
    }
    if (addingFolder) {
        TextDialog("New folder", "", onDismiss = { addingFolder = false }) { name ->
            showNotebooks = true
            writer.write { addFolder(name) }
        }
    }
    picking?.let { purpose ->
        PickNotebookSheet(
            title = if (purpose == PickFor.RECORD) "Record into notebook" else "Chat about notebook",
            notebooks = list.orEmpty(),
            onDismiss = { picking = null },
            onPick = {
                picking = null
                pick(purpose, it)
            },
            onCreateNew = {
                picking = null
                adding = true
            },
        )
    }
}

@Composable
private fun RoundAction(icon: Int, label: String, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier.size(40.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) { Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun HomeTabs(selected: Int, onSelect: (Int) -> Unit) {
    PrimaryTabRow(
        selectedTabIndex = selected,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary,
        divider = { HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant) },
    ) {
        listOf("Recordings", "Tasks").forEachIndexed { i, label ->
            Tab(
                selected = selected == i,
                onClick = { onSelect(i) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Medium,
                    )
                },
            )
        }
    }
}

/** Limits the lists to one folder. Without folders there is nothing to choose. */
@Composable
private fun FolderPicker(folders: List<Folder>, selected: Folder?, onSelect: (Long?) -> Unit) {
    if (folders.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Choose a folder", role = Role.DropdownList) { open = true }
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                selected?.name ?: "All folders",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(painterResource(R.drawable.ic_unfold), contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf<Folder?>(null) + folders).forEach { folder ->
                DropdownMenuItem(
                    text = { Text(folder?.name ?: "All folders") },
                    trailingIcon = if (folder?.id == selected?.id) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSelect(folder?.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun FeedHeader(title: String, picker: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        picker()
    }
}

private val feedPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)

@Composable
fun RecordingFeed(
    recordings: List<HomeRecording>?,
    nav: Navigator,
    picker: @Composable () -> Unit = {},
    top: (@Composable () -> Unit)? = null,
    /** Off inside a notebook, where it would be the same on every card. */
    showNotebook: Boolean = true,
    onTranscribe: ((Recording) -> Unit)? = null,
) {
    if (recordings == null) return
    if (recordings.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                top?.invoke()
                FeedHeader("Today", picker)
            }
            EmptyState("No recordings here yet", "Start capturing by recording or importing audio. It will appear here.", R.drawable.ic_mic)
        }
        return
    }
    val context = LocalContext.current
    val days = remember(recordings) {
        recordings.groupBy { Instant.ofEpochMilli(it.recording.createdAt).atZone(ZoneId.systemDefault()).toLocalDate() }.toList()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = feedPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (top != null) item(key = "top") { top() }
        days.forEachIndexed { i, (day, items) ->
            item(key = "day $day") { FeedHeader(dayTitle(context, day, items.first().recording.createdAt), if (i == 0) picker else ({})) }
            items(items, key = { it.recording.id }) { item ->
                FeedCard(item, showNotebook, onTranscribe) {
                    // While it is being recorded, the controls are in the notebook.
                    if (showNotebook && item.recording.status == RecordingStatus.RECORDING) nav.notebook(item.recording.notebookId)
                    else nav.recording(item.recording.id)
                }
            }
        }
    }
}

private fun dayTitle(context: Context, day: LocalDate, time: Long): String = when (day) {
    LocalDate.now() -> "Today"
    LocalDate.now().minusDays(1) -> "Yesterday"
    else -> DateUtils.formatDateTime(
        context, time, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL,
    )
}

@Composable
private fun FeedCard(item: HomeRecording, showNotebook: Boolean, onTranscribe: ((Recording) -> Unit)?, onClick: () -> Unit) {
    val r = item.recording
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // The same notebook always gets the same colour.
        val (background, foreground) = speakerColors(r.notebookId.toString())
        if (showNotebook) Box(
            Modifier.padding(top = 12.dp).size(36.dp).clip(CircleShape).background(background).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                item.notebook.trim().take(1).uppercase(),
                fontSize = fixedSize(14.dp), fontWeight = FontWeight.Bold, color = foreground,
            )
        }
        Card(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f),
        ) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        DateUtils.formatDateTime(LocalContext.current, r.createdAt, DateUtils.FORMAT_SHOW_TIME),
                        roughDuration(r.durationMs),
                        item.notebook.takeIf { showNotebook },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.preview.isNotBlank()) {
                    Text(
                        item.preview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FeedStatus(r.status)
                if (onTranscribe != null && (r.status == RecordingStatus.READY || r.status == RecordingStatus.FAILED)) {
                    NestTonalButton(
                        onClick = { onTranscribe(r) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) { Text(if (r.status == RecordingStatus.FAILED) "Try again" else "Transcribe", fontWeight = FontWeight.SemiBold) }
                }
                val counts = listOf(
                    Triple(R.drawable.ic_highlight, item.highlights, "highlight"),
                    Triple(R.drawable.ic_lost, item.lost, "unclear moment"),
                    Triple(R.drawable.ic_comment, item.comments, "comment"),
                    Triple(R.drawable.ic_check, item.openTasks, "open task"),
                ).filter { it.second > 0 }
                if (counts.isNotEmpty()) {
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        counts.forEach { (icon, n, word) -> CountPill(icon, n, count(n, word)) }
                    }
                }
            }
        }
    }
}

/** Only for what isn't the normal case: a finished transcript shows itself. */
@Composable
private fun FeedStatus(status: RecordingStatus) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        RecordingStatus.DONE -> Unit
        RecordingStatus.READY -> StatusPill("Not transcribed")
        RecordingStatus.TRANSCRIBING -> StatusPill("Transcribing…", colors.primaryContainer, colors.onPrimaryContainer)
        RecordingStatus.RECORDING -> StatusPill("Recording", nestColors.recordingContainer, nestColors.onRecordingContainer)
        RecordingStatus.FAILED -> StatusPill("Transcription failed", colors.errorContainer, colors.onErrorContainer)
        RecordingStatus.BROKEN -> StatusPill("Unreadable audio", colors.errorContainer, colors.onErrorContainer)
    }
}

@Composable
private fun CountPill(icon: Int, n: Int, description: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(14.dp))
            Text("$n", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TaskFeed(tasks: List<HomeTask>?, nav: Navigator, picker: @Composable () -> Unit, top: (@Composable () -> Unit)?) {
    val writer = rememberWriter()
    var editing by remember { mutableStateOf<Task?>(null) }
    if (tasks == null) return
    val open = tasks.count { !it.task.done }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = feedPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (top != null) item(key = "top") { top() }
        item(key = "header") { FeedHeader(if (open == 0) "Nothing left to do" else count(open, "open task"), picker) }
        if (tasks.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Tasks from all your notebooks appear here. Add them in a notebook's Tasks tab, or let the AI find them in a transcript.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(tasks, key = { it.task.id }) { TaskCard(it.task, nav, it.notebook) { editing = it.task } }
    }
    editing?.let { task ->
        TextDialog("Edit task", task.text, onDismiss = { editing = null }) { updated ->
            writer.write { updateTaskText(task.id, updated) }
        }
    }
}

@Composable
private fun NotebookList(
    notebooks: List<Notebook>,
    folders: List<Folder>,
    folder: Folder?,
    recordingInto: Long?,
    nav: Navigator,
    top: (@Composable () -> Unit)?,
    onFolder: (Long?) -> Unit,
    onNewFolder: () -> Unit,
) {
    val writer = rememberWriter()
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deletingFolder by rememberSaveable { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Notebook?>(null) }
    var deleting by remember { mutableStateOf<Notebook?>(null) }
    val shown = if (folder == null) notebooks else notebooks.filter { it.folderId == folder.id }

    FolderChips(folders, folder?.id, onSelect = onFolder, onNew = onNewFolder)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = feedPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (top != null) item(key = "top") { top() }
        item(key = "header") {
            FeedHeader(if (folder == null) count(shown.size, "notebook") else "${folder.name} · ${count(shown.size, "notebook")}") {
                if (folder != null) {
                    MoreMenu(
                        listOf("Rename folder" to { renaming = true }, "Delete folder" to { deletingFolder = true }),
                        label = "Folder options",
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    "This folder is empty. Use the menu on a notebook to move it here, or press + at the top.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(shown, key = { it.id }) { notebook ->
            NotebookCard(
                notebook, recordingInto == notebook.id,
                onMove = { moving = notebook },
                onDelete = { deleting = notebook },
            ) { nav.notebook(notebook.id) }
        }
    }

    if (folder != null && renaming) {
        TextDialog("Rename folder", folder.name, onDismiss = { renaming = false }) { name ->
            writer.write { renameFolder(folder.id, name) }
        }
    }
    if (folder != null && deletingFolder) {
        ConfirmDialog(
            "Delete the folder \"${folder.name}\"?", "The notebooks inside are kept, without a folder.",
            "Delete folder", onDismiss = { deletingFolder = false },
        ) { writer.write { deleteFolder(folder.id) } }
    }
    moving?.let { notebook -> MoveToFolderSheet(notebook) { moving = null } }
    deleting?.let { notebook ->
        DeleteNotebookDialog(notebook, onDismiss = { deleting = null }) { writer.write { deleteNotebook(notebook.id) } }
    }
}
