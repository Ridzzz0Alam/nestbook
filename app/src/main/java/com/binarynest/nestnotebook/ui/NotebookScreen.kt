package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.ai.AiStatus
import com.binarynest.nestnotebook.ai.SourceChoice
import com.binarynest.nestnotebook.core.Citations
import com.binarynest.nestnotebook.core.Export
import com.binarynest.nestnotebook.core.Languages
import com.binarynest.nestnotebook.core.Note
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.SourceRef
import com.binarynest.nestnotebook.core.StudyTool
import com.binarynest.nestnotebook.core.Task
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.data.Repository
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.AudioFiles
import com.binarynest.nestnotebook.record.RecorderService
import com.binarynest.nestnotebook.record.RecorderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val RECORDINGS = 0
private const val NOTES = 1
private const val CHAT = 2
private const val TASKS = 3

private enum class NotebookDialog { EDIT, MOVE, DELETE, CLEAR_CHAT, SOURCES }

@Composable
fun NotebookScreen(id: Long, nav: Navigator, openChat: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val writer = rememberWriter()
    val startRecording = rememberRecordStarter()
    val notebook by rememberQuery(id) { listOfNotNull(notebook(id)) }
    val recordings by rememberQuery(id) { recordings(id) }
    val feed by rememberQuery(id) { homeRecordings().filter { it.recording.notebookId == id } }
    val notes by rememberQuery(id) { notes(id) }
    val taskList by rememberQuery(id) { tasks(id) }
    val recorder by RecorderService.state.collectAsStateWithLifecycle()
    val statuses by context.nest.aiJobs.status.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(if (openChat) CHAT else RECORDINGS) }
    var dialog by rememberSaveable { mutableStateOf<NotebookDialog?>(null) }
    var transcribeTarget by remember { mutableStateOf<Recording?>(null) }
    var importing by remember { mutableStateOf(false) }
    // Remembers what is switched off, so that new material is included by default.
    var offRecordings by rememberSaveable { mutableStateOf(longArrayOf()) }
    var offNotes by rememberSaveable { mutableStateOf(longArrayOf()) }

    val export = rememberMarkdownExport()
    val importAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            importing = true
            val problem = withContext(Dispatchers.IO) {
                runCatching { AudioFiles.import(context, context.nest.repository, id, uri) }.exceptionOrNull()
            }
            importing = false
            if (problem != null) context.toast(problem.message ?: "The file couldn't be imported.")
        }
    }

    val current = notebook?.firstOrNull()
    val choice = SourceChoice(
        recordings.orEmpty().filter { it.status == RecordingStatus.DONE && it.id !in offRecordings }.map { it.id }.toSet(),
        notes.orEmpty().filter { it.id !in offNotes }.map { it.id }.toSet(),
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar(if (littleHeight()) current?.name.orEmpty() else "", nav.back) {
                IconAction(R.drawable.ic_tune, "Notebook settings", tint = MaterialTheme.colorScheme.onSurface) {
                    dialog = NotebookDialog.EDIT
                }
                MoreMenu(
                    listOf<Pair<String, () -> Unit>>(
                        "Notebook settings" to { dialog = NotebookDialog.EDIT },
                        "Move to folder" to { dialog = NotebookDialog.MOVE },
                        "Import audio file" to { importAudio.launch("audio/*") },
                        "Export as Markdown" to { export(current?.name ?: "Notebook") { exportNotebook(context.nest.repository, id) } },
                        "Clear chat" to { dialog = NotebookDialog.CLEAR_CHAT },
                        "Delete notebook" to { dialog = NotebookDialog.DELETE },
                    ),
                )
            }
        },
        bottomBar = {
            if (recorder != RecorderState.Idle) {
                RecorderPanel(recorder, id)
            } else if (!keyboardOpen()) {
                NestBottomDock(
                    left = listOf(
                        DockAction(R.drawable.ic_home, "Home") { nav.home(notebooks = false) },
                        DockAction(R.drawable.ic_folder, "Notebooks", active = tab != CHAT) {
                            if (tab == CHAT) tab = RECORDINGS else nav.home(notebooks = true)
                        },
                    ),
                    right = listOf(
                        DockAction(R.drawable.ic_sparkles, "AI Chat", active = tab == CHAT) { tab = CHAT },
                        DockAction(R.drawable.ic_tune, "Settings") { nav.settings() },
                    ),
                    recordIcon = R.drawable.ic_mic,
                    recordLabel = "Record",
                    recordColor = MaterialTheme.colorScheme.primary,
                    onRecord = { startRecording(id) },
                )
            }
        },
        floatingActionButton = {
            if (tab == NOTES) {
                ExtendedFloatingActionButton(
                    text = { Text("New note", fontWeight = FontWeight.SemiBold) },
                    // The button hides its text from screen readers, so the icon carries the label.
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = "New note") },
                    shape = RoundedCornerShape(50),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    onClick = {
                        scope.launch {
                            val note = withContext(Dispatchers.IO) { context.nest.repository.addNote(id, "New note", "", aiGenerated = false) }
                            nav.note(note)
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (current != null && !littleHeight()) {
                BigTitle(current.name)
                MetaRow(
                    R.drawable.ic_mic to count(current.recordingCount, "recording"),
                    R.drawable.ic_notes to count(current.noteCount, "note"),
                    R.drawable.ic_comment to (Languages.nameOf(current.language) ?: "Any language"),
                )
            }
            DetailTabs(listOf("Recordings", "Notes", "AI Chat", "Tasks"), tab) { tab = it }
            if (importing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            val status = statuses[id] ?: AiStatus()
            AiStatusBar(status, id)
            when (tab) {
                RECORDINGS -> RecordingFeed(feed, nav, showNotebook = false, onTranscribe = { transcribeTarget = it })
                NOTES -> NoteList(notes, nav) {
                    scope.launch {
                        val note = withContext(Dispatchers.IO) { context.nest.repository.addNote(id, "New note", "", aiGenerated = false) }
                        nav.note(note)
                    }
                }
                TASKS -> TaskList(
                    id, taskList, nav,
                    canFind = !choice.isEmpty && status.running == null,
                    onFind = { context.nest.aiJobs.findTasks(id, choice) },
                )
                else -> ChatTab(id, choice, status, nav, onSources = { dialog = NotebookDialog.SOURCES }) { tool ->
                    context.nest.aiJobs.study(id, tool, choice, current?.name.orEmpty())
                }
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        NotebookDialog.EDIT -> current?.let { EditNotebookSheet(it, close) }
        NotebookDialog.MOVE -> current?.let { MoveToFolderSheet(it, close) }
        NotebookDialog.DELETE -> current?.let {
            DeleteNotebookDialog(it, close) {
                nav.back()
                writer.write { deleteNotebook(id) }
            }
        }
        NotebookDialog.CLEAR_CHAT -> ConfirmDialog("Clear the chat?", "Questions and answers in this notebook are removed.", "Clear", close) {
            writer.write { clearChat(id) }
        }
        NotebookDialog.SOURCES -> SourcesSheet(
            recordings.orEmpty(), notes.orEmpty(), offRecordings, offNotes, close,
            onRecordings = { offRecordings = it }, onNotes = { offNotes = it },
        )
        null -> Unit
    }

    transcribeTarget?.let { target ->
        TranscribeSheet(target, onDismiss = { transcribeTarget = null })
    }
}

private fun exportNotebook(repository: Repository, id: Long): String = buildString {
    val label: (com.binarynest.nestnotebook.core.SourceRef) -> String? = { repository.citationLabels(setOf(it))[it] }
    append("# ").append(repository.notebook(id)?.name).append("\n\n")
    for (note in repository.notes(id)) {
        append("## ").append(note.title).append("\n\n").append(Export.readableCitations(note.body, label)).append("\n\n")
    }
    append(Export.tasks(repository.tasks(id)))
    for (r in repository.recordings(id)) {
        append(
            Export.transcript(
                r.title, repository.segments(r.id), repository.speakerNames(r.id), repository.annotations(r.id),
                lost = repository.marks(r.id), label = label,
            ),
        )
    }
}

/** The controls of a running recording, styled after Apple Voice Memos precision sheets. */
@Composable
private fun RecorderPanel(state: RecorderState, notebookId: Long) {
    val context = LocalContext.current
    val samples = remember { mutableStateListOf<Float>() }
    val active = state as? RecorderState.Active
    if (active != null) {
        LaunchedEffect(active.elapsedMs, active.level, active.paused) {
            samples.add(if (active.paused || active.silenced) 0.04f else active.level.coerceIn(0.05f, 1f))
            while (samples.size > WAVE_BARS) samples.removeAt(0)
        }
    }
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle iOS sheet grabber handle.
            Box(
                Modifier
                    .padding(top = 8.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            if (active == null) {
                Row(
                    Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Text("Saving the recording…", style = MaterialTheme.typography.titleSmall)
                }
                return@Column
            }
            if (active.silenced) {
                Text(
                    "Another app is using the microphone. Only silence is being recorded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = nestColors.onRecordingContainer,
                    modifier = Modifier.fillMaxWidth().background(nestColors.recordingContainer).padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            // Live pill + tabular mono timer + crisp waveform bars.
            val where = if (active.notebookId == notebookId) "" else " in another notebook"
            Surface(
                shape = RoundedCornerShape(50),
                color = if (active.paused) MaterialTheme.colorScheme.surfaceContainer else nestColors.recordingContainer,
                modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (active.paused) MaterialTheme.colorScheme.onSurfaceVariant else nestColors.recording),
                    )
                    Text(
                        (if (active.paused) "PAUSED" else "LIVE") + where +
                            if (active.marks > 0) " · " + RecorderService.momentsMarked(active.marks) else "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont),
                        fontWeight = FontWeight.SemiBold,
                        color = if (active.paused) MaterialTheme.colorScheme.onSurfaceVariant else nestColors.onRecordingContainer,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val color = when {
                    active.silenced -> nestColors.recording
                    active.paused -> MaterialTheme.colorScheme.outline
                    else -> MaterialTheme.colorScheme.primary
                }
                Waveform(samples, color, Modifier.weight(1f).height(34.dp))
                Text(
                    formatTime(active.elapsedMs),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                )
                Waveform(samples.reversed(), color, Modifier.weight(1f).height(34.dp), fromStart = true)
            }
            // Wide and apart from Stop, so that it can be pressed without looking.
            val lost = @Composable { modifier: Modifier ->
                NestTonalButton(onClick = { RecorderService.mark(context) }, modifier = modifier.heightIn(min = 56.dp), enabled = !active.paused) {
                    Icon(painterResource(R.drawable.ic_lost), contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("I'm lost", style = MaterialTheme.typography.titleMedium)
                }
            }
            val sideways = littleHeight()
            if (!sideways) lost(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 12.dp))
            Row(
                Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                if (sideways) lost(Modifier.weight(1f))
                if (active.paused) {
                    CircleAction(
                        R.drawable.ic_mic, "Resume", 58.dp,
                        container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary,
                    ) { RecorderService.resume(context) }
                } else {
                    CircleAction(
                        R.drawable.ic_pause, "Pause", 58.dp,
                        container = MaterialTheme.colorScheme.surfaceContainer,
                    ) { RecorderService.pause(context) }
                }
                // Apple Voice Memos signature ring-framed red stop button.
                Surface(
                    onClick = { RecorderService.stop(context) },
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(3.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(66.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = nestColors.recording,
                            contentColor = nestColors.onRecording,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(R.drawable.ic_stop),
                                    contentDescription = "Stop",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val WAVE_BARS = 24

/** [samples] fill the bars up to the right edge, or from the left edge with [fromStart]. The rest stay dots. */
@Composable
private fun Waveform(samples: List<Float>, color: Color, modifier: Modifier, fromStart: Boolean = false) = Canvas(modifier) {
    val step = size.width / WAVE_BARS
    val bar = (step * 0.5f).coerceAtLeast(2.dp.toPx())
    val offset = if (fromStart) 0 else WAVE_BARS - samples.size
    for (i in 0 until WAVE_BARS) {
        val sample = samples.getOrNull(i - offset)
        val height = ((sample ?: 0f) * size.height).coerceAtLeast(bar)
        drawRoundRect(
            color = if (sample == null) color.copy(alpha = 0.3f) else color,
            topLeft = Offset(i * step + (step - bar) / 2, (size.height - height) / 2),
            size = Size(bar, height),
            cornerRadius = CornerRadius(bar / 2),
        )
    }
}

@Composable
fun AiStatusBar(status: AiStatus, notebookId: Long) {
    val jobs = LocalContext.current.nest.aiJobs
    if (status.overLimit != null) {
        OverLimitDialog(status.overLimit, onCancel = { jobs.stayWithinLimit(notebookId) }) { jobs.goOverOnce(notebookId) }
    }
    if (status.running != null) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_sparkles),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        status.running,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (status.error != null) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status.error,
                    Modifier.weight(1f).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                TextButton(onClick = { jobs.clearError(notebookId) }) { Text("OK", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

private val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp)

@Composable
private fun NoteList(notes: List<Note>?, nav: Navigator, onNewNote: () -> Unit) {
    if (notes == null) return
    if (notes.isEmpty()) {
        EmptyState(
            title = "No notes",
            text = "Write a note or generate one with AI.",
            icon = R.drawable.ic_notes,
            actionLabel = "New note",
            onAction = onNewNote,
        )
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = listPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(notes, key = { it.id }) { n ->
            Card(
                onClick = { nav.note(n.id) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            n.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (n.aiGenerated) {
                            StatusPill(
                                text = "AI Summary",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                icon = R.drawable.ic_sparkles,
                            )
                        }
                    }
                    val preview = remember(n.body) {
                        Citations.group.replace(n.body, "").replace(Regex("[#*`]+"), "").replace(Regex("\\s+"), " ").trim()
                    }
                    if (preview.isNotEmpty()) {
                        Text(
                            preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        relativeDate(n.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskList(notebookId: Long, tasks: List<Task>?, nav: Navigator, canFind: Boolean, onFind: () -> Unit) {
    val writer = rememberWriter()
    var newTask by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Task?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = newTask,
                onValueChange = { newTask = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Add a task…") },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
            FilledIconButton(
                onClick = {
                    writer.write { addTask(notebookId, newTask.trim()) }
                    newTask = ""
                },
                enabled = newTask.isNotBlank(),
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                ),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "Add task")
            }
        }
        AssistChip(
            onClick = onFind,
            enabled = canFind,
            shape = RoundedCornerShape(50),
            leadingIcon = { Icon(painterResource(R.drawable.ic_sparkles), contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("Find tasks with AI", fontWeight = FontWeight.Medium) },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                tasks == null -> Unit
                tasks.isEmpty() -> EmptyState(
                    title = "No tasks",
                    text = "Add one above or find tasks with AI.",
                    icon = R.drawable.ic_check,
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        TaskCard(task, nav) { editing = task }
                    }
                }
            }
        }
    }

    editing?.let { task ->
        TextDialog("Edit task", task.text, onDismiss = { editing = null }) { updated ->
            writer.write { updateTaskText(task.id, updated) }
        }
    }
}

/** [notebook] is shown where tasks of different notebooks are mixed. */
@Composable
fun TaskCard(task: Task, nav: Navigator, notebook: String? = null, onCite: (SourceRef) -> Unit = nav::cite, onEdit: () -> Unit) {
    val writer = rememberWriter()
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = task.done,
                onCheckedChange = { checked -> writer.write { setTaskDone(task.id, checked) } },
                modifier = Modifier.semantics { contentDescription = "Done: ${task.text}" },
            )
            Column(Modifier.weight(1f)) {
                Text(
                    task.text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().clickableRow(onEdit).padding(vertical = 8.dp),
                )
                if (notebook != null) {
                    Text(
                        notebook,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                task.source?.let { source ->
                    Text(
                        "▶ ${formatTime(source.startMs)} · ${source.title}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickableRow { onCite(SourceRef.InRecording(source.recordingId, source.segmentIdx)) }
                            .padding(top = 4.dp, bottom = 12.dp)
                            .semantics { contentDescription = "Play from ${formatTime(source.startMs)} in ${source.title}" },
                    )
                }
            }
            IconAction(R.drawable.ic_trash, "Delete task", tint = MaterialTheme.colorScheme.onSurfaceVariant) {
                writer.write { deleteTask(task.id) }
            }
        }
    }
}

private val starterPrompts = listOf(
    "Summarize the main points",
    "What decisions or deadlines were mentioned?",
    "Quiz me on the key concepts",
    "Explain the hardest topic simply",
)

@Composable
fun ChatTab(
    notebookId: Long,
    choice: SourceChoice,
    status: AiStatus,
    nav: Navigator,
    /** Null when the sources are fixed. */
    onSources: (() -> Unit)?,
    title: String = "Ask questions about this notebook",
    onCite: (SourceRef) -> Unit = nav::cite,
    onStudy: (StudyTool) -> Unit,
) {
    val context = LocalContext.current
    val messages by rememberQuery(notebookId) { chat(notebookId) }
    val labels by rememberQuery(notebookId) { citationLabels(chat(notebookId).flatMap { Citations.all(it.content) }.toSet()) }
    var question by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val count = messages?.size ?: 0
    LaunchedEffect(count) { if (count > 0) listState.animateScrollToItem(count - 1) }
    LaunchedEffect(status.error) {
        if (status.error != null && status.question != null && question.isEmpty()) question = status.question
    }

    fun sendQuestion(prompt: String) {
        if (status.running != null) return
        if (choice.isEmpty) {
            context.toast("Choose at least one transcribed recording or note as a source.")
            return
        }
        context.nest.aiJobs.ask(notebookId, prompt, choice)
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (messages?.isEmpty() == true) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Cited from your recordings and notes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    // Stacked prompt suggestion rows.
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        starterPrompts.forEach { prompt ->
                            Surface(
                                onClick = { sendQuestion(prompt) },
                                enabled = status.running == null,
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_sparkles),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        prompt,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                items(messages.orEmpty(), key = { it.id }) { m ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val colors = MaterialTheme.colorScheme
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(if (m.fromUser) colors.primaryContainer else colors.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(if (m.fromUser) R.drawable.ic_person else R.drawable.ic_sparkles),
                                contentDescription = null,
                                tint = if (m.fromUser) colors.onPrimaryContainer else colors.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(Modifier.weight(1f).padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (m.fromUser) "You" else "Notewren AI", style = MaterialTheme.typography.titleSmall)
                            SelectionContainer {
                                if (m.fromUser) Text(m.content, style = MaterialTheme.typography.bodyLarge)
                                else MarkdownText(m.content, labels.orEmpty(), onCite)
                            }
                        }
                    }
                }
            }
            if (count > 0 && listState.canScrollForward) {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                    CircleAction(
                        R.drawable.ic_arrow_down, "Go to the end", 44.dp,
                        container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary,
                    ) { scope.launch { listState.animateScrollToItem(count - 1, Int.MAX_VALUE / 2) } }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val total = choice.recordingIds.size + choice.noteIds.size
                    if (onSources != null) FilterChip(
                        selected = total > 0,
                        onClick = onSources,
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        label = { Text(if (total == 1) "1 source" else "$total sources", fontWeight = FontWeight.Medium) },
                    )
                    StudyMenu(enabled = status.running == null && !choice.isEmpty, onPick = onStudy)
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = question,
                        onValueChange = { question = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Ask Notewren…") },
                        leadingIcon = {
                            Icon(
                                painterResource(R.drawable.ic_sparkles), contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp),
                            )
                        },
                        trailingIcon = {
                            Box(Modifier.padding(end = 6.dp)) {
                                CircleAction(
                                    R.drawable.ic_arrow_up, "Send", 40.dp,
                                    enabled = question.isNotBlank() && status.running == null,
                                    container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    val trimmed = question.trim()
                                    question = ""
                                    sendQuestion(trimmed)
                                }
                            }
                        },
                        maxLines = 5,
                        shape = RoundedCornerShape(28.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
fun StudyMenu(enabled: Boolean, onPick: (StudyTool) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            enabled = enabled,
            shape = RoundedCornerShape(50),
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            leadingIcon = {
                Icon(
                    painterResource(R.drawable.ic_sparkles),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text("Create note with AI", fontWeight = FontWeight.Medium) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            StudyTool.entries.forEach { tool ->
                DropdownMenuItem(text = { Text(tool.label) }, onClick = {
                    open = false
                    onPick(tool)
                })
            }
        }
    }
}

@Composable
private fun SourcesSheet(
    recordings: List<Recording>,
    notes: List<Note>,
    offRecordings: LongArray,
    offNotes: LongArray,
    onDismiss: () -> Unit,
    onRecordings: (LongArray) -> Unit,
    onNotes: (LongArray) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun toggled(off: LongArray, id: Long) = if (id in off) off.filter { it != id }.toLongArray() else off + id
    val ready = recordings.filter { it.status == RecordingStatus.DONE }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Sources the AI may use",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (ready.isNotEmpty() || notes.isNotEmpty()) {
                    TextButton(onClick = {
                        onRecordings(longArrayOf())
                        onNotes(longArrayOf())
                    }) { Text("All", fontWeight = FontWeight.SemiBold) }
                    TextButton(onClick = {
                        onRecordings(ready.map { it.id }.toLongArray())
                        onNotes(notes.map { it.id }.toLongArray())
                    }) { Text("None", fontWeight = FontWeight.SemiBold) }
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false)) {
                if (ready.isEmpty() && notes.isEmpty()) {
                    Text(
                        "Transcribe a recording or write a note first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                if (ready.isNotEmpty()) {
                    Text(
                        "RECORDINGS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                    ready.forEach { r ->
                        SourceRow(r.title, r.id !in offRecordings) { onRecordings(toggled(offRecordings, r.id)) }
                    }
                }
                if (ready.isNotEmpty() && notes.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (notes.isNotEmpty()) {
                    Text(
                        "NOTES",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                    notes.forEach { n ->
                        SourceRow(n.title, n.id !in offNotes) { onNotes(toggled(offNotes, n.id)) }
                    }
                }
            }
            NestPrimaryButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SourceRow(title: String, on: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickableRow(onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = on, onCheckedChange = { onToggle() })
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EditNotebookSheet(notebook: Notebook, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val writer = rememberWriter()
    var name by rememberSaveable { mutableStateOf(notebook.name) }
    var language by rememberSaveable { mutableStateOf(notebook.language) }
    var keyterms by rememberSaveable { mutableStateOf(notebook.keyterms) }
    var instructions by rememberSaveable { mutableStateOf(notebook.instructions) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Notebook settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                name, { name = it }, Modifier.fillMaxWidth(),
                label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(14.dp),
            )
            LanguagePicker(language) { language = it }
            OutlinedTextField(
                keyterms, { keyterms = it }, Modifier.fillMaxWidth(),
                label = { Text("Names and technical terms") },
                supportingText = { Text("One per line. Helps with spelling. ElevenLabs charges ${termsPrice()} more per hour when this is used.") },
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
            )
            OutlinedTextField(
                instructions, { instructions = it }, Modifier.fillMaxWidth(),
                label = { Text("Instructions for the AI") },
                supportingText = { Text("For example: explain formulas in simple words.") },
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
            )
            NestPrimaryButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onDismiss()
                    writer.write { updateNotebook(notebook.id, name.trim(), language, keyterms.trim(), instructions.trim()) }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save settings", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}
