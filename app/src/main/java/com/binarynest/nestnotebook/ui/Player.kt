package com.binarynest.nestnotebook.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.nest
import java.io.IOException
import kotlinx.coroutines.delay

/** Plays one file. Use from the main thread. */
class Player(initialSpeed: Float = 1f) {
    private var media: MediaPlayer? = null
    private var prepared = false
    private var pendingPlayFrom: Long? = null
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var speed by mutableFloatStateOf(initialSpeed)
        private set
    var problem by mutableStateOf(false)
        private set

    fun open(path: String, startAt: Long = 0) {
        release()
        problem = false
        positionMs = startAt
        val m = MediaPlayer()
        media = m
        m.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        m.setOnPreparedListener {
            prepared = true
            if (pendingPlayFrom == null && startAt > 0) seek(startAt)
            pendingPlayFrom?.let(::playFrom)
            pendingPlayFrom = null
        }
        m.setOnCompletionListener { playing = false }
        m.setOnErrorListener { _, what, extra ->
            Log.e("Player", "Error $what/$extra")
            prepared = false
            playing = false
            problem = true
            true
        }
        try {
            m.setDataSource(path)
            m.prepareAsync()
        } catch (e: IOException) {
            Log.e("Player", "Could not open the file", e)
            problem = true
        }
    }

    fun toggle() {
        val m = media?.takeIf { prepared } ?: return
        if (playing) {
            m.pause()
            playing = false
        } else {
            start(m)
        }
    }

    fun playFrom(ms: Long) {
        val m = media ?: return
        if (!prepared) {
            pendingPlayFrom = ms
            return
        }
        seek(ms)
        start(m)
    }

    fun seek(ms: Long) {
        val m = media?.takeIf { prepared } ?: return
        val target = ms.coerceIn(0, m.duration.toLong().coerceAtLeast(0))
        m.seekTo(target, MediaPlayer.SEEK_CLOSEST)
        positionMs = target
    }

    /** Where to continue next time. Starts over when only the last moments are left. */
    fun resumePoint(durationMs: Long): Long = positionMs.takeIf { it < durationMs - END_MARGIN_MS } ?: 0

    fun changeSpeed(value: Float) {
        speed = value
        // Setting the speed of a paused player would start it.
        media?.takeIf { prepared && playing }?.let { it.playbackParams = it.playbackParams.setSpeed(speed) }
    }

    private fun start(m: MediaPlayer) {
        m.start()
        m.playbackParams = m.playbackParams.setSpeed(speed)
        playing = true
    }

    fun refresh() {
        media?.takeIf { prepared && playing }?.let { positionMs = it.currentPosition.toLong() }
    }

    fun release() {
        media?.release()
        media = null
        prepared = false
        playing = false
    }

    companion object {
        val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        private const val END_MARGIN_MS = 3_000L
    }
}

@Composable
fun rememberPlayer(recordingId: Long, path: String?, durationMs: Long): Player {
    val settings = LocalContext.current.nest.settings
    val player = remember { Player(settings.playbackSpeed) }
    DisposableEffect(path) {
        if (path != null) player.open(path, settings.position(recordingId))
        onDispose {
            if (path != null) settings.setPosition(recordingId, player.resumePoint(durationMs))
            player.release()
        }
    }
    // Android may end the app without telling the screen, so the place is also kept now and then.
    LaunchedEffect(player.playing, path) {
        while (path != null && player.playing) {
            delay(5_000)
            settings.setPosition(recordingId, player.resumePoint(durationMs))
        }
    }
    LaunchedEffect(player.playing) {
        while (player.playing) {
            player.refresh()
            delay(150)
        }
    }
    return player
}

private fun speedLabel(speed: Float) = "${speed.toString().removeSuffix(".0")}×"

@Composable
fun PlayerBar(
    player: Player,
    durationMs: Long,
    /** Both act on the paragraph being played; null without a transcript. */
    onComment: (() -> Unit)? = null,
    onHighlight: (() -> Unit)? = null,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val settings = LocalContext.current.nest.settings
    val skip = remember { settings.skipSeconds }
    var choosingSpeed by remember { mutableStateOf(false) }
    val shownMs = dragging?.toLong() ?: player.positionMs

    val slider = @Composable { modifier: Modifier ->
        Slider(
            value = dragging ?: player.positionMs.toFloat(),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { player.seek(it.toLong()) }
                dragging = null
            },
            valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
            thumb = { Box(Modifier.size(13.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) },
            track = { state ->
                SliderDefaults.Track(
                    state,
                    Modifier.height(3.5.dp),
                    colors = SliderDefaults.colors(
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ),
                    drawStopIndicator = null,
                    thumbTrackGapSize = 0.dp,
                )
            },
            modifier = modifier.height(22.dp).semantics {
                contentDescription = "Position"
                stateDescription = "${formatTime(shownMs)} of ${formatTime(durationMs)}"
            },
        )
    }
    val speed = @Composable {
        Box {
            Surface(
                onClick = { choosingSpeed = true },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.semantics { contentDescription = "Playback speed ${speedLabel(player.speed)}" },
            ) {
                Text(
                    speedLabel(player.speed),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFont,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            DropdownMenu(expanded = choosingSpeed, onDismissRequest = { choosingSpeed = false }) {
                Player.SPEEDS.forEach { sp ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                speedLabel(sp),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont),
                                fontWeight = if (sp == player.speed) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            choosingSpeed = false
                            player.changeSpeed(sp)
                            settings.playbackSpeed = sp
                        },
                    )
                }
            }
        }
    }
    val back = @Composable { SkipButton(skip, forward = false) { player.seek(player.positionMs - skip * 1000L) } }
    val forward = @Composable { SkipButton(skip, forward = true) { player.seek(player.positionMs + skip * 1000L) } }
    val play = @Composable { size: Dp ->
        CircleAction(
            if (player.playing) R.drawable.ic_pause else R.drawable.ic_play,
            if (player.playing) "Pause" else "Play",
            size,
            container = MaterialTheme.colorScheme.primary,
            content = MaterialTheme.colorScheme.onPrimary,
        ) { player.toggle() }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = androidx.compose.foundation.BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (player.problem) {
                    Text(
                        "This recording can't be played.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                // Compact iOS Mini Audio Player primary row (Mockup Screen 3): Play + Scrubber/Times + Speed
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    play(40.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                formatTime(shownMs),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFont,
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                formatTime(durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFont,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        slider(Modifier.fillMaxWidth())
                    }
                    speed()
                }

                // Slim secondary utility row (skip -/+ and transcript comment/highlight)
                if (!littleHeight()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            back()
                            forward()
                        }
                        if (onComment != null || onHighlight != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (onComment != null) {
                                    MiniPlayerChip(R.drawable.ic_comment, "Comment", onComment)
                                }
                                if (onHighlight != null) {
                                    MiniPlayerChip(R.drawable.ic_highlight, "Highlight", onHighlight)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerChip(icon: Int, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
        }
    }
}

/** A round arrow with the number of seconds inside. */
@Composable
private fun SkipButton(seconds: Int, forward: Boolean, onClick: () -> Unit) = IconButton(
    onClick = onClick,
    modifier = Modifier.size(34.dp),
) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_replay),
            contentDescription = if (forward) "Forward $seconds seconds" else "Back $seconds seconds",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(26.dp).graphicsLayer { scaleX = if (forward) -1f else 1f },
        )
        Text(
            "$seconds",
            fontSize = fixedSize(8.dp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).clearAndSetSemantics {},
        )
    }
}
