package com.binarynest.nestnotebook.ui

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Folder
import com.binarynest.nestnotebook.core.HomeRecording
import com.binarynest.nestnotebook.core.HomeTask
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.Task
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.RecorderService
import com.binarynest.nestnotebook.record.RecorderState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs

/** What a notebook is being chosen for. */
private enum class PickFor { RECORD, CHAT }

private enum class HomeTab { RECORDINGS, TASKS, NOTEBOOKS }

/** What the home screen lists. Null means everything. */
private data class HomePage(val tab: HomeTab, val folder: Long? = null, val notebook: Long? = null) {
    fun includes(folderId: Long?, notebookId: Long) = (folder == null || folderId == folder) && (notebook == null || notebookId == notebook)
}

@Composable
fun HomeScreen(
    nav: Navigator,
    showNotebooks: Boolean = false,
    onShowNotebooks: (Boolean) -> Unit = {},
    onOpenLiveSheet: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = context.nest.settings
    val notebooks by rememberQuery { notebooks() }
    val folders by rememberQuery { folders() }
    val recordings by rememberQuery { homeRecordings() }
    val tasks by rememberQuery { homeTasks() }
    val recorder by RecorderService.state.collectAsStateWithLifecycle()
    val startRecording = rememberRecordStarter(onStarted = { onOpenLiveSheet() })
    val writer = rememberWriter()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var chosenFolder by rememberSaveable { mutableStateOf<Long?>(null) }
    var chosenNotebook by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var addingFolder by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<PickFor?>(null) }
    var setupDismissed by remember { mutableStateOf(settings.setupDismissed) }
    // The import screen asks which notebook the files belong in, as it does for shared files.
    val importAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { files: List<Uri> ->
        if (files.isNotEmpty()) context.nest.shared.value = files
    }

    // Decrypting a key is slow, so never while drawing. Until it is known, nothing asks for a key.
    val hasAnyKey by produceState(true) {
        value = withContext(Dispatchers.IO) { settings.scribeKey.isNotEmpty() || settings.llmKey(settings.provider).isNotEmpty() }
    }
    val list = notebooks
    LaunchedEffect(list?.isEmpty()) {
        // Only for someone new: a person with notebooks already knows the app.
        if (list?.isEmpty() == true && !settings.tourSeen) {
            settings.tourSeen = true
            nav.tour()
        }
    }
    val folder = folders?.firstOrNull { it.id == chosenFolder }
    val selectedNotebook = list?.firstOrNull { it.id == chosenNotebook }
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

    BackHandler(enabled = showNotebooks) { onShowNotebooks(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(start = 18.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        if (showNotebooks) "Notebooks" else "Notewren",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            var menuOpen by remember { mutableStateOf(false) }
                            RoundAction(R.drawable.ic_more, "More options") { menuOpen = true }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                listOf<Triple<Int, String, () -> Unit>>(
                                    Triple(R.drawable.ic_tune, "Settings") { nav.settings() },
                                    Triple(R.drawable.ic_trash, "Trash") { nav.trash() },
                                    Triple(R.drawable.ic_sparkles, "Quick tour") { nav.tour() },
                                ).forEach { (icon, label, onClick) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            menuOpen = false
                                            onClick()
                                        },
                                    )
                                }
                            }
                        }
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
                                        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp)) },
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
                Spacer(Modifier.height(10.dp))
                IosSearchBarPlaceholder(onClick = { nav.search() })
            }
        },
        bottomBar = {
            NestBottomDock(
                left = listOf(
                    DockAction(R.drawable.ic_home, "Home", active = !showNotebooks) { onShowNotebooks(false) },
                    DockAction(R.drawable.ic_folder, "Notebooks", active = showNotebooks) { onShowNotebooks(true) },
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
                        active != null -> onOpenLiveSheet()
                        recorder == RecorderState.Saving -> Unit
                        else -> choose(PickFor.RECORD)
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AnimatedVisibility(!showNotebooks, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                val openTaskCount = tasks?.count { !it.task.done } ?: 0
                HomeFilterPills(
                    folders = folders.orEmpty(),
                    notebooks = list.orEmpty(),
                    selectedTab = tab,
                    selectedFolderId = folder?.id,
                    selectedNotebookId = selectedNotebook?.id,
                    openTasks = openTaskCount,
                    onSelectAll = {
                        tab = 0
                        chosenFolder = null
                        chosenNotebook = null
                    },
                    onSelectFolder = { id ->
                        tab = 0
                        chosenFolder = id
                        chosenNotebook = null
                    },
                    onSelectNotebook = { id ->
                        tab = 0
                        chosenFolder = null
                        chosenNotebook = id
                    },
                    onSelectTasks = { tab = 1 },
                )
            }
            if (recorder != RecorderState.Idle) {
                ActiveRecordingBanner(recorder) { onOpenLiveSheet() }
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
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    title = "No notebooks",
                    text = "Create a notebook to organize recordings and notes.",
                    icon = R.drawable.ic_folder,
                    actionLabel = "New notebook",
                    onAction = { adding = true },
                )
                else -> TabContent(
                    // The list of notebooks has its own choice of folder, which is not a change of page.
                    if (showNotebooks) HomePage(HomeTab.NOTEBOOKS)
                    else HomePage(if (tab == 0) HomeTab.RECORDINGS else HomeTab.TASKS, folder?.id, selectedNotebook?.id),
                    Modifier.weight(1f),
                    position = { page ->
                        when {
                            page.tab == HomeTab.NOTEBOOKS -> Int.MAX_VALUE
                            page.tab == HomeTab.TASKS -> Int.MAX_VALUE - 1
                            page.notebook != null -> 1 + folders.orEmpty().size + list.indexOfFirst { it.id == page.notebook }
                            page.folder != null -> 1 + folders.orEmpty().indexOfFirst { it.id == page.folder }
                            else -> 0
                        }
                    },
                ) { page ->
                    when (page.tab) {
                        HomeTab.NOTEBOOKS -> NotebookList(
                            list, folders.orEmpty(), folder, active?.notebookId, nav, setup,
                            onFolder = { chosenFolder = it }, onNewFolder = { addingFolder = true },
                        )
                        HomeTab.RECORDINGS -> RecordingFeed(
                            recordings?.filter { page.includes(it.folderId, it.recording.notebookId) }, nav, top = setup,
                        )
                        HomeTab.TASKS -> TaskFeed(tasks?.filter { page.includes(it.folderId, it.task.notebookId) }, nav, top = setup)
                    }
                }
            }
        }
    }

    if (adding) {
        NewNotebookSheet(onDismiss = { adding = false }) { name, language ->
            onShowNotebooks(true)
            writer.write { addNotebook(name, language, folder?.id) }
        }
    }
    if (addingFolder) {
        TextDialog("New folder", "", onDismiss = { addingFolder = false }) { name ->
            onShowNotebooks(true)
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
private fun IosSearchBarPlaceholder(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().height(38.dp),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            Text(
                "Search recordings, transcripts…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painterResource(R.drawable.ic_mic),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Crisp 34dp iOS circular top-right action button without Material's 48dp visual padding bloat. */
@Composable
private fun RoundAction(icon: Int, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.primary,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = Modifier
            .size(34.dp)
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

private data class FilterPillSpec(
    val key: String,
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** Horizontal scrollable iOS filter pills with a gliding solid cobalt capsule that moves and morphs between tabs. */
@Composable
private fun HomeFilterPills(
    folders: List<Folder>,
    notebooks: List<Notebook>,
    selectedTab: Int,
    selectedFolderId: Long?,
    selectedNotebookId: Long?,
    openTasks: Int,
    onSelectAll: () -> Unit,
    onSelectFolder: (Long) -> Unit,
    onSelectNotebook: (Long) -> Unit,
    onSelectTasks: () -> Unit,
) {
    val allActive = selectedTab == 0 && selectedFolderId == null && selectedNotebookId == null
    val pills = buildList {
        add(FilterPillSpec("all", "All Notes", allActive, onSelectAll))
        if (folders.isNotEmpty()) {
            folders.forEach { f ->
                add(FilterPillSpec("folder-${f.id}", f.name, selectedTab == 0 && selectedFolderId == f.id) { onSelectFolder(f.id) })
            }
        } else {
            notebooks.take(8).forEach { nb ->
                add(FilterPillSpec("nb-${nb.id}", nb.name, selectedTab == 0 && selectedNotebookId == nb.id) { onSelectNotebook(nb.id) })
            }
        }
        val tasksLabel = if (openTasks > 0) "Tasks · $openTasks" else "Tasks"
        add(FilterPillSpec("tasks", tasksLabel, selectedTab == 1, onSelectTasks))
    }

    val selectedIndex = pills.indexOfFirst { it.selected }.coerceAtLeast(0)
    val bounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicatorX = remember { Animatable(0f) }
    val indicatorW = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    val target = bounds[selectedIndex]
    LaunchedEffect(selectedIndex, target) {
        if (target != null) {
            if (!initialized) {
                indicatorX.snapTo(target.first)
                indicatorW.snapTo(target.second)
                initialized = true
            } else {
                launch { indicatorX.animateTo(target.first, tabGlide()) }
                launch { indicatorW.animateTo(target.second, tabGlide()) }
            }
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        // Gliding solid cobalt capsule moving from one filter tab to another
        if (indicatorW.value > 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val w = indicatorW.value.roundToInt().coerceIn(0, constraints.maxWidth)
                        val placeable = measurable.measure(Constraints.fixed(w, constraints.maxHeight))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeRelative(indicatorX.value.roundToInt(), 0)
                        }
                    }
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pills.forEachIndexed { idx, pill ->
                IosFilterPill(
                    label = pill.label,
                    selected = pill.selected,
                    onClick = pill.onClick,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        bounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                    },
                )
            }
        }
    }
}

@Composable
private fun IosFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        if (selected) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
        tabGlide(),
        label = "pillBg",
    )
    val borderColor by animateColorAsState(
        if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
        tabGlide(),
        label = "pillBorder",
    )
    val textColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        tabGlide(),
        label = "pillText",
    )
    Surface(
        shape = RoundedCornerShape(50),
        color = bgColor,
        border = BorderStroke(0.6.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .selectable(selected, role = Role.Tab, onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun FeedHeader(title: String, picker: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        picker()
    }
}

private val feedPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp)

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
            EmptyState("No recordings", "Record or import audio to get started.", R.drawable.ic_mic)
        }
        return
    }
    val context = LocalContext.current
    val days = remember(recordings) {
        recordings.groupBy { Instant.ofEpochMilli(it.recording.createdAt).atZone(ZoneId.systemDefault()).toLocalDate() }.toList()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = feedPadding) {
        if (top != null) item(key = "top") { top() }
        days.forEachIndexed { i, (day, items) ->
            item(key = "day $day") {
                FeedHeader(dayTitle(context, day, items.first().recording.createdAt), if (i == 0) picker else ({}))
            }
            // Inset grouped iOS container per day with 0.5dp inset separators between rows.
            item(key = "group $day") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        items.forEachIndexed { index, item ->
                            FeedRow(item, showNotebook, onTranscribe) {
                                // While it is being recorded, the controls are in the notebook.
                                if (showNotebook && item.recording.status == RecordingStatus.RECORDING) nav.notebook(item.recording.notebookId)
                                else nav.recording(item.recording.id)
                            }
                            if (index < items.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 18.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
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
private fun FeedRow(item: HomeRecording, showNotebook: Boolean, onTranscribe: ((Recording) -> Unit)?, onClick: () -> Unit) {
    val r = item.recording
    val durationText = if (r.durationMs > 0) formatTime(r.durationMs) else ""
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            // Top line: Crisp Inter title + tabular JetBrains Mono duration.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    r.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (durationText.isNotEmpty()) {
                    Text(
                        durationText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFont,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Second line: Notebook · Time + colored status badges.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val meta = listOfNotNull(
                    item.notebook.takeIf { showNotebook },
                    DateUtils.formatDateTime(LocalContext.current, r.createdAt, DateUtils.FORMAT_SHOW_TIME),
                ).joinToString(" · ")
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                FeedStatus(r.status)
                if (r.status == RecordingStatus.DONE && item.lost > 0) {
                    StatusPill(
                        text = "Explained",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (item.openTasks > 0) {
                    StatusPill(
                        text = count(item.openTasks, "task"),
                        containerColor = nestColors.successContainer,
                        contentColor = nestColors.onSuccessContainer,
                    )
                }
            }

            // Excerpt preview
            if (item.preview.isNotBlank()) {
                Text(
                    item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (onTranscribe != null && (r.status == RecordingStatus.READY || r.status == RecordingStatus.FAILED)) {
                Spacer(Modifier.height(2.dp))
                NestTonalButton(
                    onClick = { onTranscribe(r) },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                ) { Text(if (r.status == RecordingStatus.FAILED) "Try again" else "Transcribe", fontWeight = FontWeight.SemiBold) }
            }

            // Bottom row: Subtle mini audio waveform signature + remaining count pills.
            val counts = listOf(
                Triple(R.drawable.ic_highlight, item.highlights, "highlight"),
                Triple(R.drawable.ic_comment, item.comments, "comment"),
            ).filter { it.second > 0 }

            Row(
                Modifier.fillMaxWidth().padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MiniWaveform(
                    seed = r.id,
                    activeColor = MaterialTheme.colorScheme.primary,
                    mutedColor = MaterialTheme.colorScheme.outlineVariant,
                )
                if (counts.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        counts.forEach { (icon, n, word) -> CountPill(icon, n, count(n, word)) }
                    }
                }
            }
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(16.dp),
        )
    }
}

/** Crisp 12-bar decorative audio waveform signature matching the iOS library rows. */
@Composable
private fun MiniWaveform(seed: Long, activeColor: Color, mutedColor: Color) {
    val heights = remember(seed) {
        val base = listOf(0.35f, 0.72f, 0.48f, 1.0f, 0.78f, 0.42f, 0.88f, 0.62f, 0.36f, 0.80f, 0.52f, 0.40f)
        val shift = abs((seed * 7 + 3).toInt()) % base.size
        List(base.size) { i -> base[(i + shift) % base.size] }
    }
    Canvas(Modifier.width(64.dp).height(14.dp).clearAndSetSemantics {}) {
        val count = heights.size
        val step = size.width / count
        val barWidth = 2.2.dp.toPx()
        heights.forEachIndexed { idx, frac ->
            val h = (size.height * frac).coerceAtLeast(barWidth)
            drawRoundRect(
                color = if (idx < 5) activeColor else mutedColor,
                topLeft = Offset(idx * step, (size.height - h) / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

/** Only for what isn't the normal case: a finished transcript shows itself. */
@Composable
private fun FeedStatus(status: RecordingStatus) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        RecordingStatus.DONE -> Unit
        RecordingStatus.READY -> StatusPill("Untranscribed")
        RecordingStatus.TRANSCRIBING -> StatusPill("Transcribing…", colors.primaryContainer, colors.onPrimaryContainer)
        RecordingStatus.RECORDING -> StatusPill("Recording", nestColors.recordingContainer, nestColors.onRecordingContainer)
        RecordingStatus.FAILED -> StatusPill("Failed", colors.errorContainer, colors.onErrorContainer)
        RecordingStatus.BROKEN -> StatusPill("Unreadable", colors.errorContainer, colors.onErrorContainer)
    }
}

@Composable
private fun CountPill(icon: Int, n: Int, description: String) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(12.dp))
            Text(
                "$n",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFont,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun TaskFeed(tasks: List<HomeTask>?, nav: Navigator, picker: @Composable () -> Unit = {}, top: (@Composable () -> Unit)? = null) {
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
                    "No tasks yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = feedPadding) {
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
                    "This folder is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        } else {
            item(key = "notebooks-group") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        shown.forEachIndexed { index, notebook ->
                            NotebookCard(
                                notebook, recordingInto == notebook.id,
                                onMove = { moving = notebook },
                                onDelete = { deleting = notebook },
                            ) { nav.notebook(notebook.id) }
                            if (index < shown.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 70.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }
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
