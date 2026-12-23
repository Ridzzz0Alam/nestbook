package com.binarynest.nestnotebook.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
fun PlayerBar(player: Player, durationMs: Long) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val settings = LocalContext.current.nest.settings
    val skip = remember { settings.skipSeconds }
    var choosingSpeed by remember { mutableStateOf(false) }
    val shownMs = dragging?.toLong() ?: player.positionMs

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp)) {
                if (player.problem) {
                    Text(
                        "This recording can't be played.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Slider(
                    value = dragging ?: player.positionMs.toFloat(),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { player.seek(it.toLong()) }
                        dragging = null
                    },
                    valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ),
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        formatTime(shownMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatTime(durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Surface(
                            onClick = { choosingSpeed = true },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                speedLabel(player.speed),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    .semantics { contentDescription = "Playback speed ${speedLabel(player.speed)}" },
                            )
                        }
                        DropdownMenu(expanded = choosingSpeed, onDismissRequest = { choosingSpeed = false }) {
                            Player.SPEEDS.forEach { speed ->
                                DropdownMenuItem(
                                    text = {
                                        Text(speedLabel(speed), fontWeight = if (speed == player.speed) FontWeight.Bold else FontWeight.Normal)
                                    },
                                    onClick = {
                                        choosingSpeed = false
                                        player.changeSpeed(speed)
                                        settings.playbackSpeed = speed
                                    },
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconAction(
                            R.drawable.ic_rewind,
                            "Back $skip seconds",
                            tint = MaterialTheme.colorScheme.onSurface,
                        ) { player.seek(player.positionMs - skip * 1000L) }

                        FilledIconButton(
                            onClick = { player.toggle() },
                            modifier = Modifier
                                .size(52.dp)
                                .shadow(6.dp, CircleShape, ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(
                                painterResource(if (player.playing) R.drawable.ic_pause else R.drawable.ic_play),
                                contentDescription = if (player.playing) "Pause" else "Play",
                                modifier = Modifier.size(26.dp),
                            )
                        }

                        IconAction(
                            R.drawable.ic_forward,
                            "Forward $skip seconds",
                            tint = MaterialTheme.colorScheme.onSurface,
                        ) { player.seek(player.positionMs + skip * 1000L) }
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
