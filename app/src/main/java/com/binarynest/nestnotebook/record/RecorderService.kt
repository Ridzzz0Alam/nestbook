package com.binarynest.nestnotebook.record

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.binarynest.nestnotebook.MainActivity
import com.binarynest.nestnotebook.NestApp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Confusion
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.nest
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface RecorderState {
    data object Idle : RecorderState
    data object Saving : RecorderState
    data class Active(
        val notebookId: Long,
        val elapsedMs: Long,
        val paused: Boolean,
        /** 0 to 1. */
        val level: Float,
        /** Another app has the microphone, so only silence is being recorded. */
        val silenced: Boolean,
        /** Moments marked with "I'm lost" so far. */
        val marks: Int,
    ) : RecorderState
}

private class StartProblem(message: String) : Exception(message)

/** Records in the foreground so that Android keeps it running with the screen locked. */
class RecorderService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var recordingId = 0L
    private var notebookId = 0L
    private var ticker: Job? = null
    private var starting = false
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var file: File

    private var elapsedBeforePause = 0L
    private var runningSince = 0L
    private var paused = false
    private var silenced = false
    private var marks = 0
    private var lastMarkMs: Long? = null
    private val elapsedMs get() = elapsedBeforePause + if (paused) 0 else SystemClock.elapsedRealtime() - runningSince

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> when {
                // Android ends an app that doesn't show its notification after a start.
                !showInForeground() -> {
                    fail("Android didn't allow the recording to start. Check the microphone permission.")
                    if (recorder == null && !starting) stopSelf()
                }
                recorder == null && !starting && state.value == RecorderState.Idle ->
                    begin(intent.getLongExtra(EXTRA_NOTEBOOK, 0))
            }
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> finish(null)
            ACTION_MARK -> mark()
            else -> if (recorder == null && !starting) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun showInForeground(): Boolean = try {
        if (recorder == null) runningSince = SystemClock.elapsedRealtime()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        true
    } catch (e: Exception) {
        Log.e(TAG, "Foreground start refused", e)
        false
    }

    private fun begin(notebook: Long) {
        starting = true
        // A failed start must never touch the recording before it.
        recordingId = 0
        notebookId = notebook
        scope.launch {
            nest.recovery.join()
            val now = System.currentTimeMillis()
            val repository = nest.repository
            file = File(repository.audioDir, "rec_$now.aac")
            try {
                if (filesDir.usableSpace < MIN_FREE_TO_START) throw StartProblem("There is too little free space on the phone.")
                val created = createRecorder()
                recorder = created
                created.prepare()
                recordingId = withContext(Dispatchers.IO) {
                    val title = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(now))
                    repository.addRecording(notebook, title, file, RecordingStatus.RECORDING)
                }
                created.start()
            } catch (e: Exception) {
                Log.e(TAG, "Recorder start failed", e)
                recorder?.release()
                recorder = null
                starting = false
                withContext(Dispatchers.IO) {
                    if (recordingId != 0L) repository.discardRecording(recordingId)
                    file.delete()
                }
                fail((e as? StartProblem)?.message ?: "The microphone couldn't be started.")
                close()
                return@launch
            }
            starting = false
            runningSince = SystemClock.elapsedRealtime()
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nest:recording")
                .apply { acquire(MAX_RECORDING_MS) }
            updateNotification()
            ticker = launch { tick() }
        }
    }

    private fun createRecorder(): MediaRecorder {
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioSamplingRate(44_100)
        r.setAudioEncodingBitRate(64_000)
        r.setOutputFile(file.path)
        r.setOnErrorListener { _, what, extra ->
            Log.e(TAG, "Recorder error $what/$extra")
            finish("The microphone stopped unexpectedly. What was recorded so far is saved.")
        }
        return r
    }

    private suspend fun tick() {
        var count = 0
        while (true) {
            val r = recorder ?: return
            val nowSilenced = !paused && r.activeRecordingConfiguration?.isClientSilenced == true
            if (nowSilenced != silenced) {
                silenced = nowSilenced
                updateNotification()
            }
            // Square root, so that quiet speech still moves the meter.
            val level = if (paused) 0f else kotlin.math.sqrt(r.maxAmplitude / 32767f)
            mutableState.value = RecorderState.Active(notebookId, elapsedMs, paused, level, silenced, marks)
            if (++count % 100 == 0 && filesDir.usableSpace < MIN_FREE_TO_CONTINUE) {
                finish("The phone is almost full, so the recording was stopped and saved.")
                return
            }
            delay(200)
        }
    }

    private fun pause() {
        val r = recorder ?: return
        if (paused || starting) return
        r.pause()
        elapsedBeforePause = elapsedMs
        paused = true
        updateNotification()
    }

    private fun resume() {
        val r = recorder ?: return
        if (!paused) return
        r.resume()
        runningSince = SystemClock.elapsedRealtime()
        paused = false
        updateNotification()
    }

    /** Saved at once, so that it survives a crash or a flat battery. */
    private fun mark() {
        if (recorder == null) {
            // A leftover notification button.
            if (!starting && state.value == RecorderState.Idle) stopSelf()
            return
        }
        if (paused || starting) return
        val at = elapsedMs
        if (lastMarkMs?.let { at - it < Confusion.SAME_MOMENT_MS } == true) return
        lastMarkMs = at
        marks++
        val id = recordingId
        val repository = nest.repository
        nest.scope.launch(Dispatchers.IO) { repository.addMark(id, at) }
        vibrate()
        updateNotification()
    }

    /** Lets the person feel that it worked, without looking at the phone. */
    private fun vibrate() {
        @Suppress("DEPRECATION")
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
        vibrator.vibrate(VibrationEffect.createOneShot(VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun finish(message: String?) {
        val r = recorder
        if (r == null) {
            // A leftover notification button, for example.
            if (!starting && state.value == RecorderState.Idle) stopSelf()
            return
        }
        if (starting) return
        recorder = null
        ticker?.cancel()
        mutableState.value = RecorderState.Saving
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    r.stop()
                } catch (e: RuntimeException) {
                    // Thrown when stopped within the first moments; the file is checked below.
                    Log.w(TAG, "Recorder stop failed", e)
                }
                r.release()
                nest.repository.recording(recordingId)?.let { AudioFiles.finish(nest.repository, it) }
            }
            if (message != null) fail(message)
            close()
        }
    }

    private fun fail(message: String) {
        mutableMessage.value = message
    }

    private fun close() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        mutableState.value = RecorderState.Idle
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        ticker?.cancel()
        recorder?.let { r ->
            // Normally already closed. This saves the recording when Android ends the service early.
            recorder = null
            val app = nest
            val id = recordingId
            r.release()
            app.scope.launch(Dispatchers.IO) { app.repository.recording(id)?.let { AudioFiles.finish(app.repository, it) } }
        }
        wakeLock?.takeIf { it.isHeld }?.release()
        if (state.value is RecorderState.Active) mutableState.value = RecorderState.Idle
        scope.cancel()
        super.onDestroy()
    }

    private fun updateNotification() =
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, RecorderService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, NestApp.CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(if (paused) "Recording paused" else "Recording")
            .setContentText(
                when {
                    silenced -> "Another app is using the microphone. Only silence is being recorded."
                    marks > 0 -> momentsMarked(marks)
                    else -> null
                },
            )
            // There is nothing private in it, and the buttons are needed on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setWhen(System.currentTimeMillis() - elapsedMs)
            .setShowWhen(!paused)
            .setUsesChronometer(!paused)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                if (paused) R.drawable.ic_mic else R.drawable.ic_pause,
                if (paused) "Resume" else "Pause",
                if (paused) action(ACTION_RESUME, 1) else action(ACTION_PAUSE, 2),
            )
            .addAction(R.drawable.ic_stop, "Stop and save", action(ACTION_STOP, 3))
            .addAction(R.drawable.ic_lost, "I'm lost", action(ACTION_MARK, 4))
            .build()
    }

    companion object {
        private const val TAG = "RecorderService"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_NOTEBOOK = "notebook"
        private const val ACTION_START = "start"
        private const val ACTION_PAUSE = "pause"
        private const val ACTION_RESUME = "resume"
        private const val ACTION_STOP = "stop"
        private const val ACTION_MARK = "mark"
        private const val VIBRATION_MS = 60L
        private const val MIN_FREE_TO_START = 200L * 1024 * 1024
        private const val MIN_FREE_TO_CONTINUE = 120L * 1024 * 1024
        private const val MAX_RECORDING_MS = 12L * 60 * 60 * 1000

        private val mutableState = MutableStateFlow<RecorderState>(RecorderState.Idle)
        val state: StateFlow<RecorderState> = mutableState.asStateFlow()

        /** A problem to show to the person, until [messageShown]. */
        private val mutableMessage = MutableStateFlow<String?>(null)
        val message: StateFlow<String?> = mutableMessage.asStateFlow()
        fun messageShown() {
            mutableMessage.value = null
        }

        /** Call only while the app is on screen and holds the microphone permission. */
        fun start(context: Context, notebookId: Long) = ContextCompat.startForegroundService(
            context,
            Intent(context, RecorderService::class.java).setAction(ACTION_START).putExtra(EXTRA_NOTEBOOK, notebookId),
        )

        private fun send(context: Context, action: String) {
            context.startService(Intent(context, RecorderService::class.java).setAction(action))
        }

        fun pause(context: Context) = send(context, ACTION_PAUSE)
        fun resume(context: Context) = send(context, ACTION_RESUME)
        fun stop(context: Context) = send(context, ACTION_STOP)
        fun mark(context: Context) = send(context, ACTION_MARK)

        fun momentsMarked(n: Int) = if (n == 1) "1 moment marked" else "$n moments marked"
    }
}
