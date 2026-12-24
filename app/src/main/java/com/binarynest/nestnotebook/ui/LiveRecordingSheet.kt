package com.binarynest.nestnotebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Languages
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.record.RecorderService
import com.binarynest.nestnotebook.record.RecorderState

private const val LIVE_WAVE_BARS = 36

/**
 * Full-screen Apple Voice Memos-inspired live recording sheet matching the Notewren iOS design.
 */
@Composable
fun LiveRecordingSheet(
    state: RecorderState,
    onHide: () -> Unit,
) {
    val context = LocalContext.current
    val active = state as? RecorderState.Active
    val notebookResult by rememberQuery(active?.notebookId) {
        active?.notebookId?.let { listOfNotNull(notebook(it)) } ?: emptyList()
    }
    val notebook = notebookResult?.firstOrNull()
    val samples = remember { mutableStateListOf<Float>() }

    if (active != null) {
        LaunchedEffect(active.elapsedMs, active.level, active.paused, active.silenced) {
            samples.add(if (active.paused || active.silenced) 0.05f else active.level.coerceIn(0.08f, 1f))
            while (samples.size > LIVE_WAVE_BARS) samples.removeAt(0)
        }
    }

    val pulse = rememberInfiniteTransition(label = "livePulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "liveDotAlpha",
    )

    BackHandler(onBack = onHide)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
            // Grabber handle
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 38.dp, height = 4.5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )

            // Header bar: Hide | LIVE badge | Done
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onHide) {
                    Text(
                        "Hide",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Centered LIVE / PAUSED / SAVING pill
                val pillBg = when {
                    active == null || active.paused -> MaterialTheme.colorScheme.surfaceContainer
                    else -> nestColors.recordingContainer
                }
                val pillFg = when {
                    active == null || active.paused -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> nestColors.onRecordingContainer
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = pillBg,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .alpha(if (active == null || active.paused) 0.5f else dotAlpha)
                                .clip(CircleShape)
                                .background(if (active == null || active.paused) MaterialTheme.colorScheme.onSurfaceVariant else nestColors.recording),
                        )
                        Text(
                            when {
                                active == null -> "SAVING"
                                active.paused -> "PAUSED"
                                else -> "LIVE"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFont,
                                letterSpacing = 0.8.sp,
                            ),
                            fontWeight = FontWeight.Bold,
                            color = pillFg,
                        )
                    }
                }

                TextButton(
                    enabled = active != null,
                    onClick = { RecorderService.stop(context) },
                ) {
                    Text(
                        "Done",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (active == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text("Saving recording…", style = MaterialTheme.typography.titleMedium)
                    }
                }
                return@Column
            }

            // Scrollable middle canvas so it stays responsive even in landscape / large font sizes.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(14.dp))

                // Title & local audio subtitle
                Text(
                    notebook?.name ?: "Recording",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val subtitle = listOfNotNull(
                    "Local Audio",
                    "On-Device",
                    notebook?.language?.let { Languages.nameOf(it) },
                ).joinToString(" · ")
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))

                // Hero tabular JetBrains Mono live clock
                Text(
                    formatLiveClock(active.elapsedMs),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFamily = MonoFont,
                        fontSize = 46.sp,
                        lineHeight = 52.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-1.2).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )

                Spacer(Modifier.height(22.dp))

                // Precision Live Waveform Card with time ticks + coral playhead needle
                LiveWaveformCard(
                    samples = samples,
                    elapsedMs = active.elapsedMs,
                    paused = active.paused,
                    silenced = active.silenced,
                )

                if (active.silenced) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = nestColors.recordingContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Another app is using the microphone. Only silence is being recorded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = nestColors.onRecordingContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Live Notes & Confusion Marking Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    "LIVE NOTES",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoFont,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                if (active.marks > 0) RecorderService.momentsMarked(active.marks) else "On-device",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFont,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            if (active.marks > 0) {
                                "Marked moments will be explained by AI after transcription."
                            } else {
                                "Saved locally. Tap below whenever something is unclear."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        // Crisp white / elevated pill button matching Mockup Screen 2
                        Surface(
                            onClick = { RecorderService.mark(context) },
                            enabled = !active.paused,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .alpha(if (active.paused) 0.5f else 1f),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_lost),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Mark confusing moment",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
            }

            // Bottom 3-Button Hardware Deck
            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                // Left: Pause / Resume
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (active.paused) {
                        CircleAction(
                            R.drawable.ic_mic,
                            "Resume",
                            54.dp,
                            container = MaterialTheme.colorScheme.primary,
                            content = MaterialTheme.colorScheme.onPrimary,
                        ) { RecorderService.resume(context) }
                    } else {
                        CircleAction(
                            R.drawable.ic_pause,
                            "Pause",
                            54.dp,
                            container = MaterialTheme.colorScheme.surfaceContainer,
                            content = MaterialTheme.colorScheme.onSurface,
                        ) { RecorderService.pause(context) }
                    }
                    Text(
                        if (active.paused) "Resume" else "Pause",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Center: Signature Apple Voice Memos Ring-Framed Coral Stop Button
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        onClick = { RecorderService.stop(context) },
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(3.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .size(72.dp)
                            .semantics { contentDescription = "Stop recording" },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                shape = CircleShape,
                                color = nestColors.recording,
                                contentColor = nestColors.onRecording,
                                modifier = Modifier.size(60.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(nestColors.onRecording),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        "Stop",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Right: Quick Bookmark / Mark Moment
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircleAction(
                        R.drawable.ic_lost,
                        "Mark moment",
                        54.dp,
                        enabled = !active.paused,
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.primary,
                    ) { RecorderService.mark(context) }
                    Text(
                        "Mark",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveWaveformCard(
    samples: List<Float>,
    elapsedMs: Long,
    paused: Boolean,
    silenced: Boolean,
) {
    val barColor = when {
        silenced -> nestColors.recording
        paused -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.primary
    }
    val playheadColor = nestColors.recording
    val guideColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            // Subtle time ruler ticks across the top of the waveform card
            val rightSec = (elapsedMs / 1000L).coerceAtLeast(0L)
            val midSec = (rightSec - 15L).coerceAtLeast(0L)
            val leftSec = (rightSec - 30L).coerceAtLeast(0L)
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(
                    formatTime(leftSec * 1000L),
                    formatTime(midSec * 1000L),
                    formatTime(rightSec * 1000L),
                ).forEach { tick ->
                    Text(
                        tick,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFont,
                            fontSize = 10.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }

            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(104.dp),
            ) {
                val playheadX = size.width * 0.76f
                val activeWidth = playheadX - 8.dp.toPx()
                val step = activeWidth / LIVE_WAVE_BARS
                val barW = (step * 0.48f).coerceIn(2.dp.toPx(), 4.dp.toPx())
                val centerY = size.height / 2f

                // Subtle center baseline
                drawLine(
                    color = guideColor.copy(alpha = 0.55f),
                    start = Offset(0f, centerY),
                    end = Offset(size.width, centerY),
                    strokeWidth = 1.dp.toPx(),
                )

                // Live recorded bars scrolling toward the coral playhead
                val offset = LIVE_WAVE_BARS - samples.size
                for (i in 0 until LIVE_WAVE_BARS) {
                    val sample = samples.getOrNull(i - offset)
                    val amp = sample ?: 0.06f
                    val h = (amp * size.height * 0.86f).coerceAtLeast(barW * 1.4f)
                    val x = i * step + (step - barW) / 2f
                    drawRoundRect(
                        color = if (sample == null) guideColor.copy(alpha = 0.55f) else barColor,
                        topLeft = Offset(x, centerY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }

                // Vertical coral playhead line + top dot matching Apple Voice Memos
                drawLine(
                    color = playheadColor,
                    start = Offset(playheadX, 4.dp.toPx()),
                    end = Offset(playheadX, size.height),
                    strokeWidth = 1.8.dp.toPx(),
                )
                drawCircle(
                    color = playheadColor,
                    radius = 4.dp.toPx(),
                    center = Offset(playheadX, 4.dp.toPx()),
                )
            }
        }
    }
}

private fun formatLiveClock(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val tenths = (safe % 1000L) / 100L
    return "${formatTime(safe)}.$tenths"
}
