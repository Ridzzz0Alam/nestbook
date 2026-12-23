package com.binarynest.nestnotebook.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Languages
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.SearchHit
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.RecorderService
import com.binarynest.nestnotebook.record.RecorderState

@Composable
fun NotebooksScreen(nav: Navigator) {
    val context = LocalContext.current
    val settings = context.nest.settings
    val notebooks by rememberQuery { notebooks() }
    val folders by rememberQuery { folders() }
    val recorder by RecorderService.state.collectAsStateWithLifecycle()
    val startRecording = rememberRecordStarter(onStarted = { nav.notebook(it) })
    var adding by rememberSaveable { mutableStateOf(false) }
    var pickingForRecord by rememberSaveable { mutableStateOf(false) }
    var setupDismissed by remember { mutableStateOf(settings.setupDismissed) }
    val writer = rememberWriter()
    var chosenFolder by rememberSaveable { mutableStateOf<Long?>(null) }
    var addingFolder by rememberSaveable { mutableStateOf(false) }
    var renamingFolder by rememberSaveable { mutableStateOf(false) }
    var deletingFolder by rememberSaveable { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Notebook?>(null) }
    var deleting by remember { mutableStateOf<Notebook?>(null) }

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
    val shown = if (folder == null) list.orEmpty() else list.orEmpty().filter { it.folderId == folder.id }
    val activeRecorder = recorder as? RecorderState.Active

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar("Nest Notebook", onBack = null) {
                IconAction(R.drawable.ic_search, "Search", tint = MaterialTheme.colorScheme.onSurface) { nav.search() }
                IconAction(R.drawable.ic_tune, "Settings", tint = MaterialTheme.colorScheme.onSurface) { nav.settings() }
                MoreMenu(listOf("Trash" to { nav.trash() }))
            }
        },
        bottomBar = {
            NestBottomDock(
                leftAction = DockAction(
                    icon = R.drawable.ic_folder,
                    label = "Notebooks",
                    active = true,
                    onClick = {},
                ),
                rightAction = DockAction(
                    icon = R.drawable.ic_add,
                    label = "New",
                    onClick = { adding = true },
                ),
                recordIcon = R.drawable.ic_mic,
                recordLabel = if (activeRecorder != null) "Open live recording" else "Record",
                recordColor = if (activeRecorder != null) nestColors.recording else MaterialTheme.colorScheme.primary,
                recordContentColor = if (activeRecorder != null) nestColors.onRecording else MaterialTheme.colorScheme.onPrimary,
                onRecord = {
                    when {
                        activeRecorder != null -> nav.notebook(activeRecorder.notebookId)
                        recorder == RecorderState.Saving -> Unit
                        list.isNullOrEmpty() -> adding = true
                        list.size == 1 -> startRecording(list.first().id)
                        else -> pickingForRecord = true
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            HomeSearchBar(onClick = { nav.search() })
            if (recorder != RecorderState.Idle) {
                ActiveRecordingBanner(recorder) { notebookId -> nav.notebook(notebookId) }
            }
            if (!hasAnyKey && !setupDismissed) {
                SetupPromptCard(
                    onOpenSettings = { nav.settings() },
                    onDismiss = {
                        setupDismissed = true
                        settings.setupDismissed = true
                    },
                )
            }
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    title = "No notebooks yet",
                    text = "Create a notebook for each course, lecture series, or meeting. Recordings, transcripts, notes, and AI chat stay organized inside.",
                    icon = R.drawable.ic_folder,
                    actionLabel = "Create your first notebook",
                    onAction = { adding = true },
                )
                else -> {
                    FolderChips(folders.orEmpty(), folder?.id, onSelect = { chosenFolder = it }, onNew = { addingFolder = true })
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "header") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    folder?.name?.uppercase() ?: "MY NOTEBOOKS",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    count(shown.size, "notebook"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (folder != null) {
                                    MoreMenu(
                                        listOf("Rename folder" to { renamingFolder = true }, "Delete folder" to { deletingFolder = true }),
                                        label = "Folder options",
                                    )
                                }
                            }
                        }
                        if (shown.isEmpty()) {
                            item(key = "empty") {
                                Text(
                                    "This folder is empty. Use the menu on a notebook to move it here, or press New.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
                                )
                            }
                        }
                        items(shown, key = { it.id }) { notebook ->
                            val isRecordingHere = activeRecorder?.notebookId == notebook.id
                            NotebookCard(
                                notebook, isRecordingHere,
                                onMove = { moving = notebook },
                                onDelete = { deleting = notebook },
                            ) { nav.notebook(notebook.id) }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        NewNotebookSheet(onDismiss = { adding = false }) { name, language ->
            writer.write { addNotebook(name, language, folder?.id) }
        }
    }
    if (addingFolder) {
        TextDialog("New folder", "", onDismiss = { addingFolder = false }) { name -> writer.write { addFolder(name) } }
    }
    if (folder != null && renamingFolder) {
        TextDialog("Rename folder", folder.name, onDismiss = { renamingFolder = false }) { name ->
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

    if (pickingForRecord && !list.isNullOrEmpty()) {
        PickNotebookSheet(
            title = "Record into notebook",
            notebooks = list,
            onDismiss = { pickingForRecord = false },
            onPick = { notebookId ->
                pickingForRecord = false
                startRecording(notebookId)
            },
            onCreateNew = {
                pickingForRecord = false
                adding = true
            },
        )
    }
}

@Composable
private fun HomeSearchBar(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Text(
                "Search recordings and notes",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActiveRecordingBanner(state: RecorderState, onOpenNotebook: (Long) -> Unit) {
    val active = state as? RecorderState.Active
    val pulse = rememberInfiniteTransition(label = "bannerPulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "bannerDotAlpha",
    )

    Surface(
        onClick = { if (active != null) onOpenNotebook(active.notebookId) },
        shape = RoundedCornerShape(16.dp),
        color = nestColors.recordingContainer,
        border = BorderStroke(1.dp, nestColors.recording.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .alpha(if (active?.paused == true) 0.5f else dotAlpha)
                    .clip(CircleShape)
                    .background(nestColors.recording),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        active == null -> "Saving recording…"
                        active.paused -> "Recording paused"
                        else -> "Recording live"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = nestColors.onRecordingContainer,
                )
                if (active != null) {
                    Text(
                        "${formatTime(active.elapsedMs)} · Tap to return",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = nestColors.onRecordingContainer.copy(alpha = 0.85f),
                    )
                }
            }
            if (active != null) {
                Surface(
                    shape = CircleShape,
                    color = nestColors.recording,
                    contentColor = nestColors.onRecording,
                    modifier = Modifier.size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(R.drawable.ic_mic),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupPromptCard(onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_sparkles),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    "Set up transcription & AI",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                }
            }
            Text(
                "Record and play back right away. Add your ElevenLabs and AI provider keys in Settings whenever you're ready.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp, top = 6.dp),
            )
            Spacer(Modifier.height(10.dp))
            NestPrimaryButton(
                onClick = onOpenSettings,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("Open Settings", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun NotebookCard(
    notebook: Notebook,
    isRecordingHere: Boolean,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(
            width = 1.dp,
            color = if (isRecordingHere) nestColors.recording.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isRecordingHere) nestColors.recordingContainer else MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (isRecordingHere) R.drawable.ic_mic else R.drawable.ic_folder),
                    contentDescription = null,
                    tint = if (isRecordingHere) nestColors.recording else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        notebook.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isRecordingHere) {
                        StatusPill(
                            text = "Live",
                            containerColor = nestColors.recordingContainer,
                            contentColor = nestColors.onRecordingContainer,
                        )
                    } else {
                        Languages.nameOf(notebook.language)?.let { lang ->
                            StatusPill(
                                text = lang,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                val details = listOf(
                    count(notebook.recordingCount, "recording"),
                    count(notebook.noteCount, "note"),
                    relativeDate(notebook.createdAt),
                )
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MoreMenu(
                listOf("Move to folder" to onMove, "Delete" to onDelete),
                label = "Options for ${notebook.name}",
            )
        }
    }
}

private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

@Composable
fun NewNotebookSheet(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf("") }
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("New notebook", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                name,
                { name = it },
                Modifier.fillMaxWidth(),
                label = { Text("Notebook name") },
                placeholder = { Text("e.g., Probability 101 or Team Standups") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            LanguagePicker(language) { language = it }
            NestPrimaryButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onCreate(name.trim(), language)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Create notebook", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@Composable
fun PickNotebookSheet(
    title: String,
    notebooks: List<Notebook>,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
    onCreateNew: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            notebooks.forEach { nb ->
                ListItem(
                    headlineContent = { Text(nb.name, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Text(
                            listOfNotNull(count(nb.recordingCount, "recording"), Languages.nameOf(nb.language)).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_mic),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickableRow { onPick(nb.id) },
                )
            }
            TextButton(
                onClick = onCreateNew,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Create new notebook", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
fun SearchScreen(nav: Navigator) {
    var text by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(0) }
    var period by rememberSaveable { mutableStateOf(0) }
    val hits by rememberQuery(text) { if (text.trim().length < 2) emptyList<SearchHit>() else search(text) }
    val found = hits
    val filtered = remember(found, kind, period) {
        val week = 7L * 24 * 60 * 60 * 1000
        val cutoff = when (period) {
            1 -> System.currentTimeMillis() - week
            2 -> System.currentTimeMillis() - 30 * 24 * 60 * 60 * 1000
            else -> 0L
        }
        found.orEmpty().filter { hit ->
            val typeOk = when (kind) {
                1 -> hit.recordingId != null
                2 -> hit.noteId != null
                else -> true
            }
            typeOk && hit.timeMs >= cutoff
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopBar("Search", nav.back) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search words in transcripts or notes") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = {
                    if (text.isNotEmpty()) {
                        IconAction(R.drawable.ic_close, "Clear") { text = "" }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("All", "Transcripts", "Notes").forEachIndexed { i, label ->
                    FilterChip(
                        selected = kind == i,
                        onClick = { kind = i },
                        label = { Text(label) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
                listOf("Any time", "Last 7 days", "Last 30 days").forEachIndexed { i, label ->
                    FilterChip(
                        selected = period == i,
                        onClick = { period = i },
                        label = { Text(label) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
            when {
                text.trim().length < 2 -> EmptyState(
                    title = "Search across everything",
                    text = "Type at least two letters to search transcripts and notes, with or without accents.",
                    icon = R.drawable.ic_search,
                )
                found != null && found.isEmpty() -> EmptyState(
                    title = "Nothing found",
                    text = "Try different keywords or check another spelling.",
                    icon = R.drawable.ic_search,
                )
                found != null && filtered.isEmpty() -> EmptyState(
                    title = "No results with these filters",
                    text = "Try another type or time range.",
                    icon = R.drawable.ic_search,
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "count") {
                        Text(
                            "${filtered.size} RESULTS",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                    items(filtered) { hit ->
                        Card(
                            onClick = {
                                val recording = hit.recordingId
                                val note = hit.noteId
                                if (recording != null) nav.recording(recording, hit.segmentIdx ?: -1) else if (note != null) nav.note(note)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        hit.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val time = hit.startMs
                                    if (time != null) {
                                        StatusPill(
                                            text = "▸ ${formatTime(time)}",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    } else {
                                        StatusPill(
                                            text = "Note",
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    hit.snippet,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
