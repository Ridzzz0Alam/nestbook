package com.binarynest.nestnotebook.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.ai.AiStatus
import com.binarynest.nestnotebook.ai.ExplainWorker
import com.binarynest.nestnotebook.ai.SourceChoice
import com.binarynest.nestnotebook.ai.TranscribeWorker
import com.binarynest.nestnotebook.ai.TranscriptionCheck
import com.binarynest.nestnotebook.core.Citations
import com.binarynest.nestnotebook.core.Confusion
import com.binarynest.nestnotebook.core.Export
import com.binarynest.nestnotebook.core.Keyterms
import com.binarynest.nestnotebook.core.Mark
import com.binarynest.nestnotebook.core.Money
import com.binarynest.nestnotebook.core.Prices
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.SearchText
import com.binarynest.nestnotebook.core.Segment
import com.binarynest.nestnotebook.core.SegmentAnnotation
import com.binarynest.nestnotebook.core.SourceRef
import com.binarynest.nestnotebook.core.SpendDecision
import com.binarynest.nestnotebook.core.StudyTool
import com.binarynest.nestnotebook.core.Task
import com.binarynest.nestnotebook.core.WordIndex
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.core.paragraphAt
import com.binarynest.nestnotebook.core.speakerLabel
import com.binarynest.nestnotebook.nest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SUMMARY = 0
private const val TRANSCRIPT = 1
private const val CHAT = 2
private const val MARKED = 3

private enum class RecordingDialog { RENAME, DELETE, TRANSCRIBE }

@Composable
fun RecordingScreen(id: Long, openAt: Int, nav: Navigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val writer = rememberWriter()
    val found by rememberQuery(id) { listOfNotNull(recording(id)) }
    val segments by rememberQuery(id) { segments(id) }
    val names by rememberQuery(id) { speakerNames(id) }
    val marks by rememberQuery(id) { annotations(id) }
    val lost by rememberQuery(id) { marks(id) }
    val notebooks by rememberQuery(id) { listOfNotNull(recording(id)?.let { notebook(it.notebookId) }) }
    val statuses by context.nest.aiJobs.status.collectAsStateWithLifecycle()
    val recording = found?.firstOrNull()
    val finished = recording != null && recording.status != RecordingStatus.RECORDING && recording.status != RecordingStatus.BROKEN
    val player = rememberPlayer(id, recording?.filePath?.takeIf { finished }, recording?.durationMs ?: 0)
    val listState = rememberLazyListState()
    val export = rememberMarkdownExport()
    val exportAudio = rememberFileExport()
    var dialog by rememberSaveable { mutableStateOf<RecordingDialog?>(null) }
    var speakerToName by rememberSaveable { mutableStateOf<String?>(null) }
    var segmentToEdit by rememberSaveable { mutableStateOf<Int?>(null) }
    /** The paragraph that was just corrected, with its text before and after. */
    var corrected by rememberSaveable { mutableStateOf<Triple<Int, String, String>?>(null) }
    var actionSegmentIdx by rememberSaveable { mutableStateOf<Int?>(null) }
    var commentSegmentIdx by rememberSaveable { mutableStateOf<Int?>(null) }
    var jumped by rememberSaveable { mutableStateOf(false) }
    var autoFollow by remember { mutableStateOf(true) }
    var tab by rememberSaveable { mutableIntStateOf(TRANSCRIPT) }
    var showTimestamps by rememberSaveable { mutableStateOf(true) }

    var searching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var matchCursor by rememberSaveable { mutableIntStateOf(0) }

    val segmentList = segments.orEmpty()
    val inlineExplained = remember(lost) {
        lost.orEmpty().filter { !it.resolved && it.explanation.isNotEmpty() }
    }
    val explainedLabels by rememberQuery(id, inlineExplained) {
        if (inlineExplained.isEmpty()) emptyMap()
        else citationLabels(inlineExplained.flatMap { Citations.all(it.explanation) }.toSet())
    }
    val transcriptOffset = inlineExplained.size
    val speakerCount = remember(segmentList) { segmentList.mapNotNull { it.speaker }.distinct().size }
    val foldedQuery = remember(searchQuery) { SearchText.fold(searchQuery).trim() }
    val matchIndices = remember(segmentList, foldedQuery) {
        if (foldedQuery.isEmpty()) emptyList()
        else segmentList.mapIndexedNotNull { index, s ->
            if (SearchText.fold(s.text).contains(foldedQuery)) index else null
        }
    }

    LaunchedEffect(matchIndices, transcriptOffset) {
        if (matchIndices.isEmpty()) {
            matchCursor = 0
        } else {
            matchCursor = matchCursor.coerceIn(0, matchIndices.lastIndex)
            listState.animateScrollToItem(matchIndices[matchCursor] + transcriptOffset)
        }
    }

    val activeIndex = remember(segmentList, player.positionMs) {
        if (player.positionMs <= 0L) -1
        else segmentList.indexOfFirst { player.positionMs >= it.startMs && player.positionMs < it.endMs }
    }

    // Pause auto-follow if the person scrolls away manually during playback.
    LaunchedEffect(listState.isScrollInProgress, transcriptOffset) {
        if (tab == TRANSCRIPT && listState.isScrollInProgress && player.playing && activeIndex >= 0) {
            val targetItem = activeIndex + transcriptOffset
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetItem }
            if (!visible) autoFollow = false
        }
    }

    LaunchedEffect(activeIndex, player.playing, autoFollow, tab, transcriptOffset) {
        if (tab == TRANSCRIPT && player.playing && autoFollow && activeIndex >= 0) {
            val targetItem = activeIndex + transcriptOffset
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetItem }
            if (!visible) listState.animateScrollToItem(targetItem)
        }
    }

    // Arriving from a citation or search result: show that paragraph and play it.
    LaunchedEffect(segments?.isNotEmpty(), finished, transcriptOffset) {
        val target = segments?.indexOfFirst { it.idx == openAt } ?: -1
        if (!jumped && target >= 0 && finished) {
            jumped = true
            listState.scrollToItem(target + transcriptOffset)
            player.playFrom(segments!![target].startMs)
        }
    }

    // The title makes room for the transcript once that is scrolled.
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val done = recording?.status == RecordingStatus.DONE
    val compact = littleHeight() || (done && tab == TRANSCRIPT && scrolled)

    fun jumpTo(segmentIdx: Int) {
        val target = segmentList.indexOfFirst { it.idx == segmentIdx }
        if (target < 0) return
        tab = TRANSCRIPT
        autoFollow = true
        scope.launch { listState.scrollToItem(target + transcriptOffset) }
        player.playFrom(segmentList[target].startMs)
    }
    val cite = { ref: SourceRef ->
        if (ref is SourceRef.InRecording && ref.recordingId == id) jumpTo(ref.segmentIdx) else nav.cite(ref)
    }
    val lostAt = remember(segmentList, lost) { lost.orEmpty().mapNotNull { paragraphAt(segmentList, it.atMs) }.toSet() }
    // What is being played, or was played last.
    val atPlayer = segmentList.lastOrNull { it.startMs <= player.positionMs } ?: segmentList.firstOrNull()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar(if (compact) recording?.title.orEmpty() else "", nav.back) {
                if (recording?.status == RecordingStatus.DONE) {
                    IconAction(
                        if (searching) R.drawable.ic_close else R.drawable.ic_search,
                        "Search transcript",
                        tint = MaterialTheme.colorScheme.onSurface,
                    ) {
                        tab = TRANSCRIPT
                        searching = !searching
                        if (!searching) searchQuery = ""
                    }
                }
                MoreMenu(
                    buildList<Pair<String, () -> Unit>> {
                        add("Rename" to { dialog = RecordingDialog.RENAME })
                        if (recording?.status == RecordingStatus.DONE) {
                            add((if (showTimestamps) "Hide timestamps" else "Show timestamps") to { showTimestamps = !showTimestamps })
                            add("Transcribe again" to { dialog = RecordingDialog.TRANSCRIBE })
                            add("Export transcript" to {
                                export(recording.title) {
                                    val repository = context.nest.repository
                                    Export.transcript(recording.title, repository.segments(id), repository.speakerNames(id), repository.annotations(id),
                                        lost = repository.marks(id)) { repository.citationLabels(setOf(it))[it] }
                                }
                            })
                            if (!marks.isNullOrEmpty() || !lost.isNullOrEmpty()) add("Export what is marked" to {
                                export("${recording.title} marked") {
                                    val repository = context.nest.repository
                                    Export.transcript(
                                        recording.title, repository.segments(id), repository.speakerNames(id),
                                        repository.annotations(id), onlyMarked = true, lost = repository.marks(id),
                                    ) { repository.citationLabels(setOf(it))[it] }
                                }
                            })
                        }
                        if (recording != null && finished) {
                            add("Export audio" to {
                                val extension = recording.filePath.substringAfterLast('.', "m4a")
                                exportAudio("${Export.fileName(recording.title)}.$extension", recording.filePath)
                            })
                        }
                        if (recording?.status != RecordingStatus.RECORDING) add("Delete" to { dialog = RecordingDialog.DELETE })
                    },
                )
            }
        },
        bottomBar = {
            // Out of the way while reading a summary or chatting, unless there is something to pause.
            if (finished && !keyboardOpen() && (!done || tab == TRANSCRIPT || tab == MARKED || player.playing)) {
                Column(Modifier.navigationBarsPadding()) {
                    PlayerBar(
                        player, recording!!.durationMs,
                        onComment = if (done && atPlayer != null) ({ commentSegmentIdx = atPlayer.idx }) else null,
                        onHighlight = if (done && atPlayer != null) {
                            {
                                val on = marks?.get(atPlayer.idx)?.highlighted != true
                                writer.write { setHighlighted(id, atPlayer.idx, on) }
                                context.toast(if (on) "Highlighted ${formatTime(atPlayer.startMs)}" else "Highlight removed")
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        },
    ) { padding ->
        if (recording == null) return@Scaffold
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            AnimatedVisibility(visible = !compact) {
                Column {
                    BigTitle(recording.title)
                    MetaRow(
                        *listOfNotNull(
                            R.drawable.ic_calendar to dateAndTime(context, recording.createdAt),
                            R.drawable.ic_clock to formatTime(recording.durationMs),
                            if (speakerCount > 0) R.drawable.ic_person to count(speakerCount, "speaker") else null,
                        ).toTypedArray(),
                    )
                }
            }
            if (done) {
                val marked = marks.orEmpty().size + lost.orEmpty().size
                DetailTabs(listOf("Summary", "Transcript", "AI Chat", if (marked > 0) "Marked ($marked)" else "Marked"), tab) { tab = it }
            }

            val status = statuses[recording.notebookId] ?: AiStatus()
            AiStatusBar(status, recording.notebookId)

            AnimatedVisibility(visible = searching && done && tab == TRANSCRIPT) {
                TranscriptSearchBar(
                    query = searchQuery,
                    onQueryChange = {
                        searchQuery = it
                        matchCursor = 0
                    },
                    matchCount = matchIndices.size,
                    currentMatch = if (matchIndices.isEmpty()) 0 else matchCursor + 1,
                    onPrev = {
                        if (matchIndices.isNotEmpty()) {
                            matchCursor = (matchCursor - 1 + matchIndices.size) % matchIndices.size
                            scope.launch { listState.animateScrollToItem(matchIndices[matchCursor] + transcriptOffset) }
                        }
                    },
                    onNext = {
                        if (matchIndices.isNotEmpty()) {
                            matchCursor = (matchCursor + 1) % matchIndices.size
                            scope.launch { listState.animateScrollToItem(matchIndices[matchCursor] + transcriptOffset) }
                        }
                    },
                )
            }

            when (recording.status) {
                RecordingStatus.DONE -> TabContent(tab, Modifier.weight(1f), position = { it }) { page -> when (page) {
                    SUMMARY -> SummaryTab(recording, status, nav, cite)
                    CHAT -> ChatTab(
                        recording.notebookId, SourceChoice(setOf(id), emptySet()), status, nav,
                        onSources = null, title = "Ask questions about this recording", onCite = cite,
                    ) { tool -> context.study(recording, tool) }
                    MARKED -> MarkedTab(
                        recording, segmentList, marks.orEmpty(), lost.orEmpty(), names.orEmpty(),
                        onPlay = { player.playFrom(it) }, onCite = cite, onOpen = { jumpTo(it) }, onActions = { actionSegmentIdx = it },
                    )
                    else ->
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            Modifier.fillMaxSize(), state = listState,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 56.dp),
                        ) {
                            // Inline Explained callout cards right at the top of the Transcript tab (Mockup Screen 3)
                            items(inlineExplained, key = { "explained-${it.id}" }) { mark ->
                                Box(Modifier.padding(bottom = 10.dp)) {
                                    LostMoment(
                                        mark = mark,
                                        durationMs = recording.durationMs,
                                        labels = explainedLabels.orEmpty(),
                                        onPlay = { player.playFrom(it) },
                                        onCite = cite,
                                    ) { writer.write { setResolved(mark.id, true) } }
                                }
                            }
                            itemsIndexed(segmentList, key = { _, s -> s.idx }) { index, s ->
                                val current = player.positionMs >= s.startMs && player.positionMs < s.endMs && player.positionMs > 0
                                val activeWordRange = if (current) WordIndex.wordRangeAt(s.words, s.text, player.positionMs) else null
                                SegmentRow(
                                    segment = s,
                                    annotation = marks?.get(s.idx),
                                    lost = s.idx in lostAt,
                                    names = names.orEmpty(),
                                    current = current,
                                    isFirst = index == 0,
                                    isLast = index == segmentList.lastIndex,
                                    showTimestamp = showTimestamps,
                                    activeWordRange = activeWordRange,
                                    searchQuery = foldedQuery,
                                    onPlay = { ms ->
                                        autoFollow = true
                                        player.playFrom(ms)
                                    },
                                    onSpeaker = { speakerToName = s.speaker },
                                    onActions = { actionSegmentIdx = s.idx },
                                )
                            }
                        }

                        if (player.playing && activeIndex >= 0 && !autoFollow) {
                            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                                CircleAction(
                                    if (activeIndex + transcriptOffset < listState.firstVisibleItemIndex) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down,
                                    "Follow audio", 48.dp,
                                    container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    autoFollow = true
                                    scope.launch { listState.animateScrollToItem(activeIndex + transcriptOffset) }
                                }
                            }
                        }
                    }
                } }
                RecordingStatus.TRANSCRIBING -> StatusMessageCard(
                    title = "Transcribing…",
                    text = "Runs in the background.",
                    icon = R.drawable.ic_sparkles,
                ) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
                    LostTimes(lost.orEmpty(), recording.durationMs) { player.playFrom(it) }
                }
                RecordingStatus.READY -> StatusMessageCard(
                    title = "Ready to transcribe",
                    text = "Transcribe to read, search, and ask AI.",
                    icon = R.drawable.ic_notes,
                ) {
                    NestPrimaryButton(onClick = { dialog = RecordingDialog.TRANSCRIBE }) {
                        Icon(painterResource(R.drawable.ic_sparkles), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Transcribe", fontWeight = FontWeight.SemiBold)
                    }
                    LostTimes(lost.orEmpty(), recording.durationMs) { player.playFrom(it) }
                }
                RecordingStatus.FAILED -> StatusMessageCard(
                    title = "Transcription failed",
                    text = recording.error ?: "Please try again.",
                    icon = R.drawable.ic_notes,
                ) {
                    NestPrimaryButton(onClick = { dialog = RecordingDialog.TRANSCRIBE }) {
                        Text("Try again", fontWeight = FontWeight.SemiBold)
                    }
                    LostTimes(lost.orEmpty(), recording.durationMs) { player.playFrom(it) }
                }
                RecordingStatus.RECORDING -> StatusMessageCard(
                    title = "Recording…",
                    text = "Stop recording to play or transcribe.",
                    icon = R.drawable.ic_mic,
                ) {}
                RecordingStatus.BROKEN -> StatusMessageCard(
                    title = "Unreadable audio",
                    text = recording.error ?: "Cannot play or transcribe.",
                    icon = R.drawable.ic_mic,
                ) {}
            }
        }
    }

    val close = { dialog = null }
    if (recording != null) when (dialog) {
        RecordingDialog.RENAME -> TextDialog("Rename recording", recording.title, onDismiss = close) { writer.write { renameRecording(id, it) } }
        RecordingDialog.DELETE -> ConfirmDialog(
            "Move this recording to Trash?", "The audio and its transcript can be restored from Trash later.", "Move to Trash", close,
        ) {
            player.release()
            nav.back()
            writer.write { deleteRecording(id) }
        }
        RecordingDialog.TRANSCRIBE -> TranscribeSheet(recording, close)
        null -> Unit
    }

    actionSegmentIdx?.let { idx ->
        segmentList.firstOrNull { it.idx == idx }?.let { seg ->
            val mark = marks?.get(seg.idx)
            SegmentActionSheet(
                segment = seg,
                speakerDisplay = seg.speaker?.let { speakerLabel(it, names.orEmpty()) },
                highlighted = mark?.highlighted == true,
                hasComment = !mark?.comment.isNullOrBlank(),
                onDismiss = { actionSegmentIdx = null },
                onPlay = {
                    actionSegmentIdx = null
                    autoFollow = true
                    player.playFrom(seg.startMs)
                },
                onCopy = {
                    actionSegmentIdx = null
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Transcript", seg.text))
                    context.toast("Copied paragraph")
                },
                onEdit = {
                    actionSegmentIdx = null
                    segmentToEdit = seg.idx
                },
                onToggleHighlight = {
                    actionSegmentIdx = null
                    writer.write { setHighlighted(id, seg.idx, mark?.highlighted != true) }
                },
                onComment = {
                    actionSegmentIdx = null
                    commentSegmentIdx = seg.idx
                },
                onRemoveComment = {
                    actionSegmentIdx = null
                    writer.write { setComment(id, seg.idx, "") }
                },
                onRenameSpeaker = seg.speaker?.let { sp ->
                    {
                        actionSegmentIdx = null
                        speakerToName = sp
                    }
                },
            )
        }
    }

    commentSegmentIdx?.let { idx ->
        segments?.firstOrNull { it.idx == idx }?.let { seg ->
            TextDialog(
                "Comment on this paragraph",
                marks?.get(idx)?.comment.orEmpty(),
                multiline = true,
                onDismiss = { commentSegmentIdx = null },
            ) {
                writer.write { setComment(id, idx, it) }
            }
        }
    }

    speakerToName?.let { speaker ->
        TextDialog("Who is this?", names.orEmpty()[speaker] ?: speakerLabel(speaker, emptyMap()), onDismiss = { speakerToName = null }) {
            writer.write { nameSpeaker(id, speaker, it) }
        }
    }
    segmentToEdit?.let { idx ->
        segments?.firstOrNull { it.idx == idx }?.let { s ->
            TextDialog("Correct the text", s.text, multiline = true, onDismiss = { segmentToEdit = null }) {
                if (it != s.text) {
                    writer.write { editSegment(id, idx, it) }
                    corrected = Triple(idx, s.text, it)
                }
            }
        }
    }
    corrected?.let { (idx, old, new) ->
        val notebook = notebooks?.firstOrNull()
        if (notebook != null && segments != null) AfterCorrection(notebook, id, segmentList, idx, old, new) { corrected = null }
    }
}

@Composable
private fun TranscriptSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    currentMatch: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Find in transcript…") },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                trailingIcon = {
                    if (query.isNotBlank()) {
                        Text(
                            if (matchCount == 0) "0" else "$currentMatch/$matchCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                },
            )
            IconAction(R.drawable.ic_chevron_up, "Previous match", enabled = matchCount > 0, onClick = onPrev)
            IconAction(R.drawable.ic_chevron_down, "Next match", enabled = matchCount > 0, onClick = onNext)
        }
    }
}

@Composable
private fun StatusMessageCard(title: String, text: String, icon: Int, action: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action()
    }
}

private fun speakerInitials(displayName: String): String {
    val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        parts[0].equals("Speaker", ignoreCase = true) && parts[1].all { it.isDigit() } -> "S${parts[1]}"
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}

/** Tap a word to hear it, tap the speaker badge to name them, long-press a paragraph for actions. */
@Composable
private fun SegmentRow(
    segment: Segment,
    annotation: SegmentAnnotation?,
    lost: Boolean,
    names: Map<String, String>,
    current: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    showTimestamp: Boolean,
    activeWordRange: IntRange?,
    searchQuery: String,
    onPlay: (Long) -> Unit,
    onSpeaker: () -> Unit,
    onActions: () -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val play by rememberUpdatedState(onPlay)
    val actions by rememberUpdatedState(onActions)

    val wordHighlight = SpanStyle(
        background = nestColors.spokenWord,
        color = nestColors.onSpokenWord,
        fontWeight = FontWeight.SemiBold,
    )
    val searchHighlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        fontWeight = FontWeight.SemiBold,
    )

    val marked = SpanStyle(background = nestColors.highlight)
    val highlighted = annotation?.highlighted == true

    val annotated = remember(segment.text, activeWordRange, searchQuery, wordHighlight, searchHighlight, highlighted, marked) {
        buildAnnotatedString {
            append(segment.text)
            if (highlighted) addStyle(marked, 0, segment.text.length)
            if (searchQuery.isNotEmpty()) {
                val folded = SearchText.fold(segment.text)
                if (folded.length == segment.text.length) {
                    var start = 0
                    while (start < folded.length) {
                        val foundAt = folded.indexOf(searchQuery, start)
                        if (foundAt < 0) break
                        addStyle(searchHighlight, foundAt, (foundAt + searchQuery.length).coerceAtMost(segment.text.length))
                        start = foundAt + searchQuery.length
                    }
                }
            }
            if (activeWordRange != null && activeWordRange.first >= 0 && activeWordRange.last < segment.text.length) {
                addStyle(wordHighlight, activeWordRange.first, activeWordRange.last + 1)
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val rowShape = RoundedCornerShape(
        topStart = if (isFirst) 16.dp else 0.dp,
        topEnd = if (isFirst) 16.dp else 0.dp,
        bottomStart = if (isLast) 16.dp else 0.dp,
        bottomEnd = if (isLast) 16.dp else 0.dp,
    )
    val accentColor = colors.primary
    Surface(
        shape = rowShape,
        color = if (current) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (current) {
                        drawRect(
                            color = accentColor,
                            topLeft = Offset.Zero,
                            size = Size(3.5.dp.toPx(), size.height),
                        )
                    }
                },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val sp = segment.speaker
                if (sp != null) SpeakerBadge(sp, names, Modifier.clickableRow(onSpeaker).clearAndSetSemantics {})
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sp != null || showTimestamp || lost) Row(
                        Modifier.fillMaxWidth().heightIn(min = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (sp != null) Text(
                            speakerLabel(sp, names),
                            style = MaterialTheme.typography.titleSmall,
                            color = speakerColors(sp).second,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).clickable(onClickLabel = "Name this speaker", onClick = onSpeaker),
                        ) else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (lost) Icon(
                            painterResource(R.drawable.ic_lost), contentDescription = "You were lost here",
                            modifier = Modifier.size(16.dp), tint = colors.primary,
                        )
                        if (showTimestamp) Text(
                            formatTime(segment.startMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFont,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (current) colors.primary else colors.onSurfaceVariant,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                    Text(
                        annotated,
                        Modifier.fillMaxWidth().pointerInput(segment) {
                            detectTapGestures(
                                onLongPress = { actions() },
                                onTap = { position ->
                                    val offset = layout?.getOffsetForPosition(position) ?: 0
                                    play(WordIndex.startMsAt(segment.words, offset) ?: segment.startMs)
                                },
                            )
                        }.semantics {
                            // Screen readers can't tap a word or hold a finger down.
                            onClick("Play from here") {
                                play(segment.startMs)
                                true
                            }
                            onLongClick("Show options") {
                                actions()
                                true
                            }
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                        onTextLayout = { layout = it },
                    )
                    annotation?.comment?.takeIf { it.isNotBlank() }?.let { CommentLine(it) }
                }
            }
            if (!isLast) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = if (segment.speaker != null) 56.dp else 16.dp),
                    thickness = 0.5.dp,
                    color = colors.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun SpeakerBadge(speaker: String, names: Map<String, String>, modifier: Modifier = Modifier) {
    val (background, foreground) = speakerColors(speaker)
    Box(Modifier.size(28.dp).clip(CircleShape).background(background).then(modifier), contentAlignment = Alignment.Center) {
        Text(
            speakerInitials(speakerLabel(speaker, names)),
            fontSize = fixedSize(11.dp), fontWeight = FontWeight.Bold, color = foreground,
        )
    }
}

@Composable
private fun CommentLine(comment: String) = Surface(
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
) {
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_comment), contentDescription = "Comment",
            modifier = Modifier.padding(top = 1.dp).size(15.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Text(comment, style = MaterialTheme.typography.bodySmall)
    }
}

private fun Context.study(recording: Recording, tool: StudyTool) {
    nest.aiJobs.study(recording.notebookId, tool, SourceChoice(setOf(recording.id), emptySet()), recording.title)
    toast("It will appear in the Summary tab, and in the notebook under Notes.")
}

/** The AI notes that refer to this recording, and the tasks found in it. */
@Composable
private fun SummaryTab(recording: Recording, status: AiStatus, nav: Navigator, onCite: (SourceRef) -> Unit) {
    val context = LocalContext.current
    val id = recording.id
    val writer = rememberWriter()
    val notes by rememberQuery(id) {
        notes(recording.notebookId).filter { n ->
            n.aiGenerated && Citations.all(n.body).any { it is SourceRef.InRecording && it.recordingId == id }
        }
    }
    val labels by rememberQuery(id) { citationLabels(notes(recording.notebookId).flatMap { Citations.all(it.body) }.toSet()) }
    val tasks by rememberQuery(id) { tasks(recording.notebookId).filter { it.source?.recordingId == id } }
    var editing by remember { mutableStateOf<Task?>(null) }
    val shownNotes = notes ?: return
    val shownTasks = tasks ?: return
    val source = SourceChoice(setOf(id), emptySet())

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (shownNotes.isEmpty()) item(key = "intro") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No summary yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pick an AI tool below.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(shownNotes, key = { "note ${it.id}" }) { note ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(note.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                    TextButton(onClick = { nav.note(note.id) }) { Text("Open") }
                }
                SelectionContainer { MarkdownText(note.body, labels.orEmpty(), onCite) }
            }
        }
        if (shownTasks.isNotEmpty()) {
            item(key = "tasks") { Text("Tasks", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }) }
            items(shownTasks, key = { "task ${it.id}" }) { task -> TaskCard(task, nav, onCite = onCite) { editing = task } }
        }
        item(key = "create") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Create with AI", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                StudyTool.entries.forEach { tool ->
                    CreateRow(tool.label, status.running == null) { context.study(recording, tool) }
                }
                CreateRow("Find tasks", status.running == null) { context.nest.aiJobs.findTasks(recording.notebookId, source) }
            }
        }
    }
    editing?.let { task ->
        TextDialog("Edit task", task.text, onDismiss = { editing = null }) { writer.write { updateTaskText(task.id, it) } }
    }
}

@Composable
private fun CreateRow(label: String, enabled: Boolean, onClick: () -> Unit) = Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
) {
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_sparkles), contentDescription = null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp),
        )
        Text(
            label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
        )
    }
}

@Composable
private fun MarkedTab(
    recording: Recording,
    segments: List<Segment>,
    marks: Map<Int, SegmentAnnotation>,
    lost: List<Mark>,
    names: Map<String, String>,
    onPlay: (Long) -> Unit,
    onCite: (SourceRef) -> Unit,
    onOpen: (Int) -> Unit,
    onActions: (Int) -> Unit,
) {
    val writer = rememberWriter()
    val labels by rememberQuery(recording.id) { citationLabels(marks(recording.id).flatMap { Citations.all(it.explanation) }.toSet()) }
    val marked = segments.filter { it.idx in marks }
    if (marked.isEmpty() && lost.isEmpty()) {
        EmptyState(
            "Nothing marked",
            "Tap \"I'm lost\" while recording, or hold a paragraph to highlight.",
            R.drawable.ic_highlight,
        )
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (lost.isNotEmpty()) {
            item(key = "lost") { MarkedHeading("Where you were lost") }
            item(key = "explain") { ExplainBar(recording.id, Confusion.waiting(lost).size) }
            items(lost.sortedBy { it.resolved }, key = { "lost ${it.id}" }) { mark ->
                LostMoment(mark, recording.durationMs, labels.orEmpty(), onPlay, onCite) { writer.write { setResolved(mark.id, !mark.resolved) } }
            }
        }
        if (marked.isNotEmpty() && lost.isNotEmpty()) item(key = "highlights") { MarkedHeading("Highlights and comments") }
        items(marked, key = { it.idx }) { segment ->
            val mark = marks.getValue(segment.idx)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickableRow { onOpen(segment.idx) }.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            listOfNotNull(formatTime(segment.startMs), segment.speaker?.let { speakerLabel(it, names) }).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont, fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val background = if (mark.highlighted) nestColors.highlight else Color.Transparent
                        Text(
                            buildAnnotatedString { withStyle(SpanStyle(background = background)) { append(segment.text) } },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (mark.comment.isNotBlank()) CommentLine(mark.comment)
                    }
                    IconAction(R.drawable.ic_more, "Options for ${formatTime(segment.startMs)}") { onActions(segment.idx) }
                }
            }
        }
    }
}

@Composable
private fun MarkedHeading(text: String) = Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp).semantics { heading() },
)

/** What the AI is doing about the [waiting] moments, or why it did nothing, with a button to start it. */
@Composable
private fun ExplainBar(recordingId: Long, waiting: Int) {
    val context = LocalContext.current
    val settings = context.nest.settings
    val running by remember(recordingId) { ExplainWorker.status(context, recordingId) }.collectAsStateWithLifecycle(initialValue = null)
    val notes by settings.explainNotes.collectAsStateWithLifecycle()
    val note = notes[recordingId]
    if (waiting == 0) return
    if (note?.ask == true && running == null) {
        OverLimitDialog(note.text, onCancel = { settings.setExplainNote(recordingId, note.copy(ask = false)) }) {
            settings.setExplainNote(recordingId, null)
            ExplainWorker.enqueue(context, recordingId, goOver = true)
        }
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val doing = running
            if (doing != null) {
                Text(doing, style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            } else {
                Text(
                    note?.text ?: "${count(waiting, "moment")} waiting.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NestPrimaryButton(onClick = {
                    settings.setExplainNote(recordingId, null)
                    ExplainWorker.enqueue(context, recordingId)
                }) {
                    Icon(painterResource(R.drawable.ic_sparkles), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (waiting == 1) "Explain this moment" else "Explain $waiting moments", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** What got the person lost was said before they pressed the button. */
private fun playStart(mark: Mark, durationMs: Long) = (mark.atMs.coerceAtMost(durationMs) - 15_000).coerceAtLeast(0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LostMoment(
    mark: Mark,
    durationMs: Long,
    labels: Map<SourceRef, String>,
    onPlay: (Long) -> Unit,
    onCite: (SourceRef) -> Unit,
    onResolve: () -> Unit,
) = Surface(
    shape = RoundedCornerShape(16.dp),
    color = if (mark.resolved) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    border = BorderStroke(
        width = 1.dp,
        color = if (mark.resolved) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
    ),
    modifier = Modifier.fillMaxWidth(),
) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                painterResource(if (mark.resolved) R.drawable.ic_check else R.drawable.ic_lost), contentDescription = null,
                modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                (if (mark.explanation.isNotEmpty()) "EXPLAINED AT " else "MARKED AT ") +
                    formatTime(mark.atMs) +
                    if (mark.resolved) " · CLEAR NOW" else "",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFont,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (mark.explanation.isNotEmpty()) SelectionContainer { MarkdownText(mark.explanation, labels, onCite) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val start = playStart(mark, durationMs)
            TextButton(onClick = { onPlay(start) }) { Text("Play from ${formatTime(start)}") }
            TextButton(onClick = onResolve) { Text(if (mark.resolved) "Still unclear" else "I get it now", fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** For a recording without a transcript, which can already be listened to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LostTimes(marks: List<Mark>, durationMs: Long, onPlay: (Long) -> Unit) {
    if (marks.isEmpty()) return
    Text(
        "${count(marks.size, "marked moment")}. Tap to play.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        marks.forEach { mark ->
            NestTonalButton(onClick = { onPlay(playStart(mark, durationMs)) }) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = "Play", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(formatTime(mark.atMs))
            }
        }
    }
}

@Composable
private fun SegmentActionSheet(
    segment: Segment,
    speakerDisplay: String?,
    highlighted: Boolean,
    hasComment: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onToggleHighlight: () -> Unit,
    onComment: () -> Unit,
    onRemoveComment: () -> Unit,
    onRenameSpeaker: (() -> Unit)?,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                "${formatTime(segment.startMs)}" + (speakerDisplay?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            ListItem(
                headlineContent = { Text("Play from here", fontWeight = FontWeight.Medium) },
                leadingContent = { Icon(painterResource(R.drawable.ic_play), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickableRow(onPlay),
            )
            ListItem(
                headlineContent = { Text("Copy paragraph", fontWeight = FontWeight.Medium) },
                leadingContent = { Icon(painterResource(R.drawable.ic_copy), contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickableRow(onCopy),
            )
            ListItem(
                headlineContent = { Text("Correct text", fontWeight = FontWeight.Medium) },
                leadingContent = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickableRow(onEdit),
            )
            ListItem(
                headlineContent = {
                    Text(if (highlighted) "Remove highlight" else "Highlight paragraph", fontWeight = FontWeight.Medium)
                },
                leadingContent = { Icon(painterResource(R.drawable.ic_highlight), contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickableRow(onToggleHighlight),
            )
            ListItem(
                headlineContent = { Text(if (hasComment) "Edit comment" else "Add comment", fontWeight = FontWeight.Medium) },
                leadingContent = { Icon(painterResource(R.drawable.ic_comment), contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickableRow(onComment),
            )
            if (hasComment) {
                ListItem(
                    headlineContent = { Text("Remove comment", fontWeight = FontWeight.Medium) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickableRow(onRemoveComment),
                )
            }
            if (onRenameSpeaker != null) {
                ListItem(
                    headlineContent = { Text("Name speaker ($speakerDisplay)", fontWeight = FontWeight.Medium) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_person), contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickableRow(onRenameSpeaker),
                )
            }
        }
    }
}

@Composable
fun TranscribeSheet(recording: Recording, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val notebook by rememberQuery(recording.notebookId) { listOfNotNull(notebook(recording.notebookId)) }
    var speakers by rememberSaveable { mutableStateOf(true) }
    val cleanTerms = Keyterms.clean(notebook?.firstOrNull()?.keyterms.orEmpty())
    val withTerms = cleanTerms.isNotEmpty()
    val cost = remember(withTerms) { Prices.scribe(recording.durationMs, withTerms, System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()
    var lowCredit by remember { mutableStateOf<TranscriptionCheck?>(null) }
    var overLimit by remember { mutableStateOf<SpendDecision.OverLimit?>(null) }

    fun start(goOver: Boolean) {
        onDismiss()
        TranscribeWorker.enqueue(context, recording.id, speakers, goOver)
        context.toast("Transcription starts as soon as there is a connection.")
    }

    fun askAboutLimit(check: TranscriptionCheck) {
        if (check.overLimit != null) overLimit = check.overLimit else start(goOver = false)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Transcribe with Scribe", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "The audio for \"${recording.title}\" is sent securely to ElevenLabs.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(text = "Length ${formatTime(recording.durationMs)}")
                StatusPill(
                    text = "Est. ${Money.format(cost)}",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (withTerms) {
                    StatusPill(
                        text = "${cleanTerms.size} terms",
                        containerColor = nestColors.successContainer,
                        contentColor = nestColors.onSuccessContainer,
                    )
                }
            }
            if (recording.status == RecordingStatus.DONE) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Re-transcribing replaces the current transcript and your manual edits. Older note citations may shift.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickableRow { speakers = !speakers }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Tell speakers apart", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Labels each paragraph by speaker so you can name them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = speakers, onCheckedChange = { speakers = it })
                }
            }
            NestPrimaryButton(
                onClick = {
                    if (context.nest.settings.scribeKey.isEmpty()) {
                        onDismiss()
                        context.toast("Add your ElevenLabs API key in Settings first.")
                    } else {
                        scope.launch {
                            val check = withContext(Dispatchers.IO) { context.nest.spending.checkTranscription(recording.durationMs, withTerms) }
                            if (check.creditLeft != null) lowCredit = check else askAboutLimit(check)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(painterResource(R.drawable.ic_sparkles), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Start transcription", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
    lowCredit?.let { check ->
        AlertDialog(
            onDismissRequest = { lowCredit = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("Not enough ElevenLabs credit", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This needs about ${Money.format(check.cost)}, and by this app's count you have ${Money.format(check.creditLeft ?: 0)} left.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    lowCredit = null
                    askAboutLimit(check)
                }) { Text("Try anyway") }
            },
            dismissButton = {
                TextButton(onClick = {
                    lowCredit = null
                    context.openElevenLabs()
                }) { Text("Add credit", fontWeight = FontWeight.SemiBold) }
            },
        )
    }
    overLimit?.let { over ->
        OverLimitDialog(over.text, onCancel = { overLimit = null }) {
            overLimit = null
            start(goOver = true)
        }
    }
}
