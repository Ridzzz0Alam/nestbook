package com.binarynest.nestnotebook.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Export
import com.binarynest.nestnotebook.core.Inline
import com.binarynest.nestnotebook.core.Languages
import com.binarynest.nestnotebook.core.MarkdownLite
import com.binarynest.nestnotebook.core.MdBlock
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.SourceRef
import com.binarynest.nestnotebook.data.Repository
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.RecorderService
import com.binarynest.nestnotebook.record.RecorderState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Null until the first result is there. */
@Composable
fun <T : Any> rememberQuery(vararg keys: Any?, query: Repository.() -> T): State<T?> {
    val repository = LocalContext.current.nest.repository
    val flow = remember(*keys) { repository.observe(query) }
    return flow.collectAsStateWithLifecycle(initialValue = null)
}

/** For database writes from a button. */
class Writer(private val context: Context) {
    fun write(block: Repository.() -> Unit) {
        context.nest.scope.launch(Dispatchers.IO) { context.nest.repository.block() }
    }
}

@Composable
fun rememberWriter(): Writer {
    val context = LocalContext.current
    return remember(context) { Writer(context) }
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)?,
    showDivider: Boolean = false,
    centered: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    Column(Modifier.background(MaterialTheme.colorScheme.background)) {
        val titleText: @Composable () -> Unit = {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        val backButton: @Composable () -> Unit = {
            if (onBack != null) {
                IconAction(
                    icon = R.drawable.ic_back,
                    label = "Back",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onBack,
                )
            }
        }
        val colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        )
        if (centered) {
            CenterAlignedTopAppBar(title = titleText, navigationIcon = backButton, actions = { actions() }, colors = colors)
        } else {
            TopAppBar(title = titleText, navigationIcon = backButton, actions = { actions() }, colors = colors)
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
fun NestPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 13.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

/** Soft blue-tinted secondary CTA pill matching the Otter secondary button style. */
@Composable
fun NestTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

data class DockAction(
    val icon: Int,
    val label: String,
    val active: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Floating iOS frosted-pill dock with a gliding active capsule that moves smoothly between tabs
 * around the centered circular Record orb.
 */
@Composable
fun NestBottomDock(
    left: List<DockAction>,
    right: List<DockAction>,
    recordIcon: Int = R.drawable.ic_mic,
    recordLabel: String = "Record",
    recordColor: Color = MaterialTheme.colorScheme.primary,
    recordContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    onRecord: () -> Unit,
) {
    val allActions = remember(left, right) { left + right }
    val activeIndex = allActions.indexOfFirst { it.active }
    val slotBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicatorX = remember { Animatable(0f) }
    val indicatorW = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    val targetBounds = slotBounds[activeIndex]
    val previousBounds = slotBounds[DockMotion.lastIndex]
    LaunchedEffect(activeIndex, targetBounds) {
        if (activeIndex >= 0 && targetBounds != null) {
            if (!initialized) {
                if (previousBounds != null && DockMotion.lastIndex != activeIndex) {
                    indicatorX.snapTo(previousBounds.first)
                    indicatorW.snapTo(previousBounds.second)
                    launch { indicatorX.animateTo(targetBounds.first, tabGlide()) }
                    launch { indicatorW.animateTo(targetBounds.second, tabGlide()) }
                } else {
                    indicatorX.snapTo(targetBounds.first)
                    indicatorW.snapTo(targetBounds.second)
                }
                initialized = true
            } else {
                launch { indicatorX.animateTo(targetBounds.first, tabGlide()) }
                launch { indicatorW.animateTo(targetBounds.second, tabGlide()) }
            }
            DockMotion.lastIndex = activeIndex
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.98f),
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp),
            ) {
                // Single gliding pill indicator that physically travels from one tab to another.
                if (activeIndex >= 0 && indicatorW.value > 0f) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .layout { measurable, constraints ->
                                val w = indicatorW.value.roundToInt().coerceIn(0, constraints.maxWidth)
                                val h = (constraints.maxHeight - 2.dp.roundToPx()).coerceAtLeast(0)
                                val placeable = measurable.measure(Constraints.fixed(w, h))
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.placeRelative(
                                        x = indicatorX.value.roundToInt(),
                                        y = (constraints.maxHeight - h) / 2,
                                    )
                                }
                            }
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                    )
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    left.forEachIndexed { idx, action ->
                        DockActionButton(
                            action = action,
                            modifier = Modifier
                                .weight(1f)
                                .onGloballyPositioned { coords ->
                                    slotBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                                },
                        )
                    }

                    // Centered signature circular Record orb.
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(recordColor.copy(alpha = 0.14f)),
                        )
                        Surface(
                            onClick = onRecord,
                            shape = CircleShape,
                            color = recordColor,
                            contentColor = recordContentColor,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .size(46.dp)
                                .shadow(
                                    elevation = 6.dp,
                                    shape = CircleShape,
                                    ambientColor = recordColor.copy(alpha = 0.4f),
                                    spotColor = recordColor.copy(alpha = 0.4f),
                                ),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(recordIcon),
                                    contentDescription = recordLabel,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }

                    right.forEachIndexed { offset, action ->
                        val idx = left.size + offset
                        DockActionButton(
                            action = action,
                            modifier = Modifier
                                .weight(1f)
                                .onGloballyPositioned { coords ->
                                    slotBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockActionButton(action: DockAction, modifier: Modifier = Modifier) {
    val tint by animateColorAsState(
        if (action.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        tabGlide(),
        label = "dockTint",
    )
    val iconScale by animateFloatAsState(
        if (action.active) 1.1f else 1f,
        tabGlide(),
        label = "dockIconScale",
    )
    val scale = LocalDensity.current.fontScale
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .selectable(action.active, role = Role.Tab, onClick = action.onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            painterResource(action.icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Text(
            action.label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = MaterialTheme.typography.labelSmall.fontSize * (minOf(scale, 1.05f) / scale),
            fontWeight = if (action.active) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Native iOS-style segmented control with an elevated white/dark active thumb. */
@Composable
fun IosSegmentedControl(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        // Read while placing only, so that nothing is composed again as the marker slides.
        val position = animateFloatAsState(selected.toFloat(), snappy(), label = "tabMarker")
        Box(Modifier.padding(3.dp)) {
            Surface(
                shape = RoundedCornerShape(8.5.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 1.5.dp,
                modifier = Modifier.matchParentSize().layout { measurable, constraints ->
                    val width = constraints.maxWidth / labels.size
                    val marker = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                    layout(constraints.maxWidth, constraints.maxHeight) { marker.placeRelative((position.value * width).roundToInt(), 0) }
                },
            ) {}
            Row {
                labels.forEachIndexed { index, label ->
                    val isSelected = index == selected
                    val color by animateColorAsState(
                        if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, snappy(), label = "tabText",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.5.dp))
                            .selectable(isSelected, role = Role.Tab) { onSelect(index) }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun IconAction(icon: Int, label: String, enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = label, tint = tint)
    }
}

@Composable
fun MoreMenu(items: List<Pair<String, () -> Unit>>, label: String = "More") {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(R.drawable.ic_more, label) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (text, action) ->
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    open = false
                    action()
                })
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: Int? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(13.dp))
            }
            Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    text: String,
    icon: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            NestPrimaryButton(onClick = onAction) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(action, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Refuses while something is being recorded, since the recording could belong to this notebook. */
@Composable
fun DeleteNotebookDialog(notebook: Notebook, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    ConfirmDialog(
        "Move \"${notebook.name}\" to Trash?",
        "You can restore it later from Trash.",
        "Move to Trash", onDismiss,
    ) {
        if (RecorderService.state.value != RecorderState.Idle) context.toast("Stop the recording first.") else onDelete()
    }
}

@Composable
fun TextDialog(title: String, initial: String, multiline: Boolean = false, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                text,
                { text = it },
                Modifier.fillMaxWidth(),
                singleLine = !multiline,
                maxLines = if (multiline) 12 else 1,
                shape = RoundedCornerShape(14.dp),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                onDismiss()
                onSave(text.trim())
            }) { Text("Save", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun LanguagePicker(code: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Spoken language", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Box {
            OutlinedButton(
                onClick = { open = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    Languages.all.firstOrNull { it.first == code }?.second ?: code,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp).size(18.dp),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                Languages.all.forEach { (value, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        open = false
                        onPick(value)
                    })
                }
            }
        }
    }
}

/** Handles one-time recording consent and microphone/notification permissions before starting [RecorderService]. */
@Composable
fun rememberRecordStarter(onStarted: ((Long) -> Unit)? = null): (Long) -> Unit {
    val context = LocalContext.current
    var pendingNotebook by rememberSaveable { mutableStateOf<Long?>(null) }
    var askConsent by rememberSaveable { mutableStateOf(false) }

    fun hasMicrophone() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startNow(notebookId: Long) {
        RecorderService.start(context, notebookId)
        onStarted?.invoke(notebookId)
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val target = pendingNotebook
        pendingNotebook = null
        if (hasMicrophone() && target != null) {
            startNow(target)
        } else if (!hasMicrophone()) {
            context.toast("Recording needs the microphone. You can allow it in Android's app settings.")
        }
    }

    fun begin(notebookId: Long) {
        val wanted = buildList {
            if (!hasMicrophone()) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (hasMicrophone() && wanted.isEmpty()) {
            startNow(notebookId)
        } else {
            pendingNotebook = notebookId
            permissions.launch(wanted.toTypedArray())
        }
    }

    val consentTarget = pendingNotebook
    if (askConsent && consentTarget != null) {
        ConfirmDialog(
            "Before you record",
            "Make sure people know you're recording.",
            "Continue",
            onDismiss = { askConsent = false },
        ) {
            context.nest.settings.consentSeen = true
            begin(consentTarget)
        }
    }

    return { notebookId ->
        if (context.nest.settings.consentSeen) {
            begin(notebookId)
        } else {
            pendingNotebook = notebookId
            askConsent = true
        }
    }
}

/** Returns a function that asks where to save [Pair.first] as Markdown and then writes [Pair.second]. */
@Composable
fun rememberMarkdownExport(): (String, suspend () -> String) -> Unit {
    val context = LocalContext.current
    val scope: CoroutineScope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<(suspend () -> String)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri: Uri? ->
        val content = pending
        pending = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = content().toByteArray()
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }.isSuccess
            }
            context.toast(if (saved) "Exported" else "The file couldn't be written")
        }
    }
    return { title, content ->
        pending = content
        launcher.launch(Export.fileName(title) + ".md")
    }
}

/** Returns a function that asks where to save the audio file at [Pair.second] under the name [Pair.first]. */
@Composable
fun rememberFileExport(): (String, String) -> Unit {
    val context = LocalContext.current
    val scope: CoroutineScope = rememberCoroutineScope()
    var pendingPath by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/*")) { uri: Uri? ->
        val path = pendingPath
        pendingPath = null
        if (uri == null || path == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val source = File(path)
                    check(source.exists())
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        source.inputStream().use { input -> input.copyTo(out) }
                    }
                }.isSuccess
            }
            context.toast(if (saved) "Exported" else "The file couldn't be written")
        }
    }
    return { name, path ->
        pendingPath = path
        launcher.launch(name)
    }
}

/** [text] from a model or the person, with citations shown as tappable time pills. */
@Composable
fun MarkdownText(text: String, labels: Map<SourceRef, String>, onCite: (SourceRef) -> Unit) {
    val blocks = remember(text) { MarkdownLite.parse(text) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            when (block.kind) {
                MdBlock.Kind.HEADING -> Inlines(
                    block,
                    if (block.level <= 2) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    labels,
                    onCite,
                )
                MdBlock.Kind.PARAGRAPH -> Inlines(block, MaterialTheme.typography.bodyLarge, labels, onCite)
                MdBlock.Kind.LIST_ITEM -> Row(Modifier.padding(start = (block.level * 16).dp)) {
                    Text(
                        block.marker,
                        Modifier.padding(end = 8.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Inlines(block, MaterialTheme.typography.bodyLarge, labels, onCite)
                }
            }
        }
    }
}

@Composable
private fun Inlines(block: MdBlock, style: TextStyle, labels: Map<SourceRef, String>, onCite: (SourceRef) -> Unit) {
    val link = TextLinkStyles(
        style = SpanStyle(
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            background = MaterialTheme.colorScheme.primaryContainer,
            fontFamily = MonoFont,
            fontWeight = FontWeight.SemiBold,
        ),
    )
    val missing = SpanStyle(
        color = MaterialTheme.colorScheme.error,
        background = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
    )
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val annotated = buildAnnotatedString {
        block.inlines.forEach { part ->
            when (part) {
                is Inline.Plain -> withStyle(
                    SpanStyle(
                        fontWeight = if (part.bold) FontWeight.Bold else null,
                        fontStyle = if (part.italic) FontStyle.Italic else null,
                        fontFamily = if (part.code) MonoFont else null,
                        background = if (part.code) codeBg else Color.Unspecified,
                    ),
                ) { append(part.text) }
                is Inline.Cite -> part.refs.forEachIndexed { i, ref ->
                    if (i > 0) append(" ")
                    val label = labels[ref]
                    if (label == null) {
                        // The model pointed at something that isn't there. Say so instead of hiding it.
                        withStyle(missing) { append(" (source not found) ") }
                    } else {
                        withLink(LinkAnnotation.Clickable("cite", link) { onCite(ref) }) { append(" ▸$label ") }
                    }
                }
            }
        }
    }
    Text(annotated, style = style)
}

fun relativeDate(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
