package com.binarynest.nestnotebook.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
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
import com.binarynest.nestnotebook.core.Note
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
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
fun NotebookScreen(id: Long, nav: Navigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val writer = rememberWriter()
    val startRecording = rememberRecordStarter()
    val notebook by rememberQuery(id) { listOfNotNull(notebook(id)) }
    val recordings by rememberQuery(id) { recordings(id) }
    val notes by rememberQuery(id) { notes(id) }
    val taskList by rememberQuery(id) { tasks(id) }
    val recorder by RecorderService.state.collectAsStateWithLifecycle()
    val statuses by context.nest.aiJobs.status.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(RECORDINGS) }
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
            TopBar(current?.name.orEmpty(), nav.back) {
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
            if (tab == RECORDINGS && recorder == RecorderState.Idle) {
                NestBottomDock(
                    leftAction = DockAction(
                        icon = R.drawable.ic_folder,
                        label = "Import",
                        onClick = { importAudio.launch("audio/*") },
                    ),
                    rightAction = DockAction(
                        icon = R.drawable.ic_sparkles,
                        label = "AI Chat",
                        onClick = { tab = CHAT },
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
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            RecorderPanel(recorder, id)
            PrimaryScrollableTabRow(
                selectedTabIndex = tab,
                edgePadding = 4.dp,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tab, matchContentSize = false),
                        width = 56.dp,
                        height = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                divider = {
                    HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outlineVariant)
                },
            ) {
                listOf("Recordings", "Notes", "AI Chat", "Tasks").forEachIndexed { i, label ->
                    val selected = tab == i
                    Tab(
                        selected = selected,
                        onClick = { tab = i },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                    )
                }
            }
            if (importing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            val status = statuses[id] ?: AiStatus()
            AiStatusBar(status) { context.nest.aiJobs.clearError(id) }
            when (tab) {
                RECORDINGS -> RecordingList(
                    recordings = recordings,
                    nav = nav,
                    onRecord = { startRecording(id) },
                    onTranscribe = { transcribeTarget = it },
                )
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
        append(Export.transcript(r.title, repository.segments(r.id), repository.speakerNames(r.id), repository.annotations(r.id)))
    }
}

@Composable
private fun RecorderPanel(state: RecorderState, notebookId: Long) {
    val context = LocalContext.current
    if (state == RecorderState.Idle) return
    var expanded by rememberSaveable { mutableStateOf(true) }
    val samples = remember { mutableStateListOf<Float>() }

    if (state is RecorderState.Active) {
        LaunchedEffect(state.elapsedMs, state.level, state.paused) {
            val next = if (state.paused || state.silenced) 0.04f else state.level.coerceIn(0.05f, 1f)
            samples.add(next)
            while (samples.size > 48) samples.removeAt(0)
        }
    }

    val pulse = rememberInfiniteTransition(label = "recPulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "dotAlpha",
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if ((state as? RecorderState.Active)?.silenced == true) nestColors.recording
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state !is RecorderState.Active) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Text("Saving and packaging recording…", style = MaterialTheme.typography.titleSmall)
                }
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .size(11.dp)
                        .alpha(if (state.paused) 0.5f else dotAlpha)
                        .clip(CircleShape)
                        .background(if (state.paused) MaterialTheme.colorScheme.outline else nestColors.recording),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        formatTime(state.elapsedMs),
                        style = (if (expanded) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
                            .copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                    )
                    val where = if (state.notebookId == notebookId) "" else " · in another notebook"
                    Text(
                        (if (state.paused) "Paused" else "Recording live") + where,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.paused) MaterialTheme.colorScheme.onSurfaceVariant else nestColors.recording,
                    )
                }
                if (!expanded) {
                    FilledTonalIconButton(
                        onClick = { if (state.paused) RecorderService.resume(context) else RecorderService.pause(context) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            painterResource(if (state.paused) R.drawable.ic_mic else R.drawable.ic_pause),
                            contentDescription = if (state.paused) "Resume" else "Pause",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    FilledIconButton(
                        onClick = { RecorderService.stop(context) },
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = nestColors.recording,
                            contentColor = nestColors.onRecording,
                        ),
                    ) {
                        Icon(painterResource(R.drawable.ic_stop), contentDescription = "Stop", modifier = Modifier.size(18.dp))
                    }
                }
                IconAction(
                    if (expanded) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down,
                    if (expanded) "Collapse recorder" else "Expand recorder",
                ) { expanded = !expanded }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (state.silenced) nestColors.recordingContainer.copy(alpha = 0.5f)
                        else nestColors.successContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        WaveformView(
                            samples = samples,
                            silenced = state.silenced,
                            paused = state.paused,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .height(42.dp),
                        )
                    }
                    if (state.silenced) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = nestColors.recordingContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "Another app is using the microphone. Only silence is being recorded.",
                                style = MaterialTheme.typography.bodySmall,
                                color = nestColors.onRecordingContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StatusPill(
                            text = if (state.paused) "Paused" else "Lock-screen safe",
                            containerColor = if (state.paused) MaterialTheme.colorScheme.surfaceContainer else nestColors.successContainer,
                            contentColor = if (state.paused) MaterialTheme.colorScheme.onSurfaceVariant else nestColors.onSuccessContainer,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { if (state.paused) RecorderService.resume(context) else RecorderService.pause(context) },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(
                                painterResource(if (state.paused) R.drawable.ic_mic else R.drawable.ic_pause),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.paused) "Resume" else "Pause", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { RecorderService.stop(context) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = nestColors.recording,
                                contentColor = nestColors.onRecording,
                            ),
                        ) {
                            Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveformView(samples: List<Float>, silenced: Boolean, paused: Boolean, modifier: Modifier = Modifier) {
    val activeColor = when {
        silenced -> nestColors.recording
        paused -> MaterialTheme.colorScheme.outline
        else -> nestColors.success
    }
    val trackColor = activeColor.copy(alpha = 0.25f)
    Canvas(modifier) {
        val barCount = 48
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(2.dp.toPx())
        val centerY = size.height / 2f
        val offset = barCount - samples.size
        for (i in 0 until barCount) {
            val sampleIndex = i - offset
            val amp = if (sampleIndex in samples.indices) samples[sampleIndex] else 0f
            val h = if (sampleIndex in samples.indices) (size.height * amp).coerceAtLeast(4.dp.toPx()) else 4.dp.toPx()
            val x = i * (barWidth + gap)
            drawRoundRect(
                color = if (sampleIndex in samples.indices) activeColor else trackColor,
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
fun AiStatusBar(status: AiStatus, onDismiss: () -> Unit) {
    if (status.running != null) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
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
        Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status.error,
                    Modifier.weight(1f).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                TextButton(onClick = onDismiss) { Text("OK", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

private val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp)

@Composable
private fun RecordingList(
    recordings: List<Recording>?,
    nav: Navigator,
    onRecord: () -> Unit,
    onTranscribe: (Recording) -> Unit,
) {
    if (recordings == null) return
    if (recordings.isEmpty()) {
        EmptyState(
            title = "No recordings yet",
            text = "Tap the blue Record button below to capture a lecture or meeting, or import an existing audio file.",
            icon = R.drawable.ic_mic,
            actionLabel = "Start recording",
            onAction = onRecord,
        )
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(recordings, key = { it.id }) { r ->
            RecordingCard(r, onClick = { nav.recording(r.id) }, onTranscribe = { onTranscribe(r) })
        }
    }
}

@Composable
private fun RecordingCard(r: Recording, onClick: () -> Unit, onTranscribe: () -> Unit) {
    val badgeColors = when (r.status) {
        RecordingStatus.DONE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        RecordingStatus.TRANSCRIBING -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        RecordingStatus.RECORDING -> nestColors.recordingContainer to nestColors.recording
        RecordingStatus.FAILED, RecordingStatus.BROKEN -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.surfaceContainerLow to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(badgeColors.first),
                contentAlignment = Alignment.Center,
            ) {
                if (r.status == RecordingStatus.TRANSCRIBING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.2.dp,
                        color = badgeColors.second,
                    )
                } else {
                    Icon(
                        painterResource(if (r.status == RecordingStatus.DONE) R.drawable.ic_play else R.drawable.ic_mic),
                        contentDescription = null,
                        tint = badgeColors.second,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    r.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatTime(r.durationMs)} · ${relativeDate(r.createdAt)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (r.status) {
                        RecordingStatus.DONE -> StatusPill(
                            text = "Transcribed",
                            containerColor = nestColors.successContainer,
                            contentColor = nestColors.onSuccessContainer,
                            icon = R.drawable.ic_check,
                        )
                        RecordingStatus.TRANSCRIBING -> StatusPill(
                            text = "Transcribing…",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        RecordingStatus.READY -> StatusPill(text = "Not transcribed")
                        RecordingStatus.RECORDING -> StatusPill(
                            text = "Recording",
                            containerColor = nestColors.recordingContainer,
                            contentColor = nestColors.onRecordingContainer,
                        )
                        RecordingStatus.FAILED -> StatusPill(
                            text = "Transcription failed",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        RecordingStatus.BROKEN -> StatusPill(
                            text = r.error ?: "Unreadable audio",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
            if (r.status == RecordingStatus.READY || r.status == RecordingStatus.FAILED) {
                Surface(
                    onClick = onTranscribe,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        if (r.status == RecordingStatus.FAILED) "Retry" else "Transcribe",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteList(notes: List<Note>?, nav: Navigator, onNewNote: () -> Unit) {
    if (notes == null) return
    if (notes.isEmpty()) {
        EmptyState(
            title = "No notes yet",
            text = "Write your own notes or generate AI summaries, key terms, and exam questions from any transcript.",
            icon = R.drawable.ic_notes,
            actionLabel = "Write a note",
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
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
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
                            maxLines = 2,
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
                modifier = Modifier.size(46.dp),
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
                    title = "No tasks yet",
                    text = "Add your own, or transcribe a recording and let the AI find the tasks in it.",
                    icon = R.drawable.ic_check,
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = task.done,
                                    onCheckedChange = { checked -> writer.write { setTaskDone(task.id, checked) } },
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        task.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                                        color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.fillMaxWidth().clickableRow { editing = task }.padding(vertical = 8.dp),
                                    )
                                    task.source?.let { source ->
                                        Text(
                                            "▶ ${formatTime(source.startMs)} · ${source.title}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickableRow { nav.recording(source.recordingId, source.segmentIdx) }
                                                .padding(top = 4.dp, bottom = 12.dp),
                                        )
                                    }
                                }
                                IconAction(R.drawable.ic_trash, "Delete task", tint = MaterialTheme.colorScheme.onSurfaceVariant) {
                                    writer.write { deleteTask(task.id) }
                                }
                            }
                        }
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

private val starterPrompts = listOf(
    "Summarize the main points",
    "What decisions or deadlines were mentioned?",
    "Quiz me on the key concepts",
    "Explain the hardest topic simply",
)

@Composable
private fun ChatTab(
    notebookId: Long,
    choice: SourceChoice,
    status: AiStatus,
    nav: Navigator,
    onSources: () -> Unit,
    onStudy: (StudyTool) -> Unit,
) {
    val context = LocalContext.current
    val messages by rememberQuery(notebookId) { chat(notebookId) }
    val labels by rememberQuery(notebookId) { citationLabels(chat(notebookId).flatMap { Citations.all(it.content) }.toSet()) }
    var question by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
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
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_sparkles),
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        "Ask AI about this notebook",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Answers are grounded in your selected recordings and notes, with tappable links to the exact moment.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    // Stacked prompt suggestion rows.
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        starterPrompts.forEach { prompt ->
                            Surface(
                                onClick = { sendQuestion(prompt) },
                                enabled = status.running == null,
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(messages.orEmpty(), key = { it.id }) { m ->
                    if (m.fromUser) {
                        Row(Modifier.fillMaxWidth().padding(start = 48.dp), horizontalArrangement = Arrangement.End) {
                            Surface(
                                shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) {
                                Text(
                                    m.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_sparkles),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        "AI Answer",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                SelectionContainer { MarkdownText(m.content, labels.orEmpty(), nav::cite) }
                            }
                        }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val total = choice.recordingIds.size + choice.noteIds.size
                    FilterChip(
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
                        placeholder = { Text("Ask AI anything…") },
                        maxLines = 5,
                        shape = RoundedCornerShape(26.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )
                    FilledIconButton(
                        onClick = {
                            val trimmed = question.trim()
                            question = ""
                            sendQuestion(trimmed)
                        },
                        enabled = question.isNotBlank() && status.running == null,
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        ),
                    ) {
                        Icon(painterResource(R.drawable.ic_send), contentDescription = "Send")
                    }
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
                supportingText = { Text("One per line. Helps with spelling. ElevenLabs charges extra when this is used.") },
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
