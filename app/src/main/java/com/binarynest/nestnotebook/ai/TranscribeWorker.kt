package com.binarynest.nestnotebook.ai

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.binarynest.nestnotebook.MainActivity
import com.binarynest.nestnotebook.NestApp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.ApiException
import com.binarynest.nestnotebook.core.Keyterms
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.ResponseLostException
import com.binarynest.nestnotebook.core.ScribeClient
import com.binarynest.nestnotebook.core.SegmentBuilder
import com.binarynest.nestnotebook.nest
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sends one recording to Scribe. Waits for a connection and carries on when the app is closed. */
class TranscribeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val recordingId = params.inputData.getLong(KEY_RECORDING, 0)
    private val diarize = params.inputData.getBoolean(KEY_DIARIZE, true)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repository = applicationContext.nest.repository
        val recording = repository.recording(recordingId) ?: return@withContext Result.failure()
        fun fail(message: String): Result {
            repository.setStatus(recordingId, RecordingStatus.FAILED, message)
            announce("Transcription failed", recording.title)
            return Result.failure()
        }
        fun retry(): Result {
            repository.setStatus(recordingId, RecordingStatus.TRANSCRIBING)
            return Result.retry()
        }
        if (recording.status == RecordingStatus.TRANSCRIBING && recording.error == UPLOADED) {
            // Android stopped the app while it waited for the answer. Sending again could cost twice.
            return@withContext fail(
                "Android stopped the app while it waited for the transcript. You may have been charged. " +
                    "Check your ElevenLabs usage before you try again.",
            )
        }
        val key = applicationContext.nest.settings.scribeKey
        if (key.isEmpty()) return@withContext fail("Add your ElevenLabs API key in Settings first.")
        val notebook = repository.notebook(recording.notebookId) ?: return@withContext Result.failure()

        repository.setStatus(recordingId, RecordingStatus.TRANSCRIBING)
        try {
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
            // Not allowed from the background. The work still runs, with Android's normal time limit.
            Log.w(TAG, "Running without a foreground notification", e)
        }
        try {
            val result = ScribeClient(key).transcribe(
                File(recording.filePath), notebook.language, Keyterms.clean(notebook.keyterms), diarize,
            ) { sent -> if (sent >= 1f) repository.setStatus(recordingId, RecordingStatus.TRANSCRIBING, UPLOADED) }
            val segments = SegmentBuilder.build(result)
            if (segments.isEmpty()) return@withContext fail("No speech was found in this recording.")
            repository.saveTranscript(recordingId, segments)
            announce("Transcript ready", recording.title)
            Result.success()
        } catch (e: ResponseLostException) {
            Log.w(TAG, "Answer lost", e)
            fail(e.message.orEmpty() + " Check your ElevenLabs usage before you try again.")
        } catch (e: ApiException) {
            if (e.status == 429 && runAttemptCount < MAX_ATTEMPTS) retry() else fail(e.message.orEmpty())
        } catch (e: IOException) {
            // The upload itself broke off, so nothing was transcribed or charged yet.
            Log.w(TAG, "Upload failed", e)
            if (runAttemptCount < MAX_ATTEMPTS) retry() else fail("The upload kept failing. Check your connection and try again.")
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Unreadable answer", e)
            fail("Scribe sent an answer this app can't read.")
        }
    }

    /** Tells the person the result, unless they turned this off here or in Android's settings. */
    private fun announce(title: String, recordingTitle: String) {
        val manager = NotificationManagerCompat.from(applicationContext)
        if (!applicationContext.nest.settings.notifyTranscript || !manager.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            applicationContext, recordingId.toInt(),
            Intent(applicationContext, MainActivity::class.java).putExtra(MainActivity.EXTRA_RECORDING, recordingId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(applicationContext, NestApp.CHANNEL_READY)
            .setSmallIcon(R.drawable.ic_notes)
            .setContentTitle(title)
            .setContentText(recordingTitle)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(READY_TAG, recordingId.toInt(), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications were switched off just now", e)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val open = PendingIntent.getActivity(
            applicationContext, 0, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, NestApp.CHANNEL_TRANSCRIPTION)
            .setSmallIcon(R.drawable.ic_notes)
            .setContentTitle("Transcribing")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        return ForegroundInfo(NOTIFICATION_BASE + recordingId.toInt(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val TAG = "TranscribeWorker"
        private const val READY_TAG = "ready"
        private const val KEY_RECORDING = "recording"
        private const val KEY_DIARIZE = "diarize"
        private const val NOTIFICATION_BASE = 1000
        private const val MAX_ATTEMPTS = 5

        /** Kept in the error column while transcribing; never shown. */
        private const val UPLOADED = "uploaded"

        fun enqueue(context: Context, recordingId: Long, diarize: Boolean) {
            val request = OneTimeWorkRequestBuilder<TranscribeWorker>()
                .setInputData(workDataOf(KEY_RECORDING to recordingId, KEY_DIARIZE to diarize))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("transcribe-$recordingId", ExistingWorkPolicy.KEEP, request)
        }
    }
}
