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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.formatTime
import java.io.IOException
import kotlinx.coroutines.delay

/** Plays one file. Use from the main thread. */
class Player {
    private var media: MediaPlayer? = null
    private var prepared = false
    private var pendingPlayFrom: Long? = null
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var problem by mutableStateOf(false)
        private set

    fun open(path: String) {
        release()
        problem = false
        val m = MediaPlayer()
        media = m
        m.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        m.setOnPreparedListener {
            prepared = true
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

    fun nextSpeed() {
        speed = when (speed) {
            1f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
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
}

@Composable
fun rememberPlayer(path: String?): Player {
    val player = remember { Player() }
    DisposableEffect(path) {
        if (path != null) player.open(path)
        onDispose { player.release() }
    }
    LaunchedEffect(player.playing) {
        while (player.playing) {
            player.refresh()
            delay(150)
        }
    }
    return player
}

@Composable
fun PlayerBar(player: Player, durationMs: Long) {
    var dragging by remember { mutableStateOf<Float?>(null) }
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
                        thumbColor = OtterBlue,
                        activeTrackColor = OtterBlue,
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
                            onClick = { player.nextSpeed() },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                "${player.speed.toString().removeSuffix(".0")}×",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconAction(
                            R.drawable.ic_rewind,
                            "Back 10 seconds",
                            tint = MaterialTheme.colorScheme.onSurface,
                        ) { player.seek(player.positionMs - 10_000) }

                        FilledIconButton(
                            onClick = { player.toggle() },
                            modifier = Modifier
                                .size(52.dp)
                                .shadow(6.dp, CircleShape, ambientColor = OtterBlue, spotColor = OtterBlue),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = OtterBlue,
                                contentColor = Color.White,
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
                            "Forward 10 seconds",
                            tint = MaterialTheme.colorScheme.onSurface,
                        ) { player.seek(player.positionMs + 10_000) }
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
