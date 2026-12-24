package com.binarynest.nestnotebook.ai

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.binarynest.nestnotebook.core.ApiException
import com.binarynest.nestnotebook.core.Confusion
import com.binarynest.nestnotebook.core.LlmMessage
import com.binarynest.nestnotebook.core.OverLimitException
import com.binarynest.nestnotebook.core.PriceUnknownException
import com.binarynest.nestnotebook.core.Prompts
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.ResponseLostException
import com.binarynest.nestnotebook.core.SourceRef
import com.binarynest.nestnotebook.core.Citations
import com.binarynest.nestnotebook.core.StudyTool
import com.binarynest.nestnotebook.data.ExplainNote
import com.binarynest.nestnotebook.data.LlmPurpose
import com.binarynest.nestnotebook.nest
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Explains the moments marked with "I'm lost" in one recording, in one request.
 * Always ends in success, because a failure would also cancel a newer request that waits behind this one.
 * What went wrong is kept as a note for the person instead.
 */
class ExplainWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val recordingId = params.inputData.getLong(KEY_RECORDING, 0)
    private val automatic = params.inputData.getBoolean(KEY_AUTOMATIC, false)
    private val goOver = params.inputData.getBoolean(KEY_GO_OVER, false)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext.nest
        val settings = app.settings
        val repository = app.repository
        fun done(note: String? = null, ask: Boolean = false): Result {
            settings.setExplainNote(recordingId, note?.let { ExplainNote(it, ask) })
            return Result.success()
        }
        if (settings.explanationSent(recordingId)) {
            // Android stopped the app while it waited for the answer. What was reserved stays counted.
            settings.setExplanationSent(recordingId, false)
            return@withContext done("Android stopped the app while it waited for the explanation. You may have been charged.")
        }
        if (automatic && !settings.explainMarks) return@withContext done()
        val recording = repository.recording(recordingId)?.takeIf { it.status == RecordingStatus.DONE } ?: return@withContext done()
        val notebook = repository.notebook(recording.notebookId) ?: return@withContext done()
        val waiting = Confusion.waiting(repository.marks(recordingId))
        val segments = repository.segments(recordingId)
        if (waiting.isEmpty() || segments.isEmpty()) return@withContext done()

        try {
            val llm = settings.activeLlm(LlmPurpose.NOTES)
            val summary = repository.notes(notebook.id).firstOrNull { note ->
                note.aiGenerated && note.title.startsWith(StudyTool.SUMMARY.label) &&
                    Citations.all(note.body).any { it is SourceRef.InRecording && it.recordingId == recordingId }
            }
            val (marks, context) = Confusion.choose(
                recording, segments, repository.speakerNames(recordingId), summary, waiting, settings.maxSourceChars,
            ) ?: return@withContext done("These passages are too long for one request. Allow more source text in Settings, AI for notes and chat.")
            val request = Confusion.request(notebook, recording, segments, marks)
            settings.setExplanationSent(recordingId, true)
            val answer = try {
                app.spending.ask(
                    llm, Prompts.system(notebook, context, mayAdd = true), listOf(LlmMessage(true, request)),
                    Confusion.OUTPUT_GUESS * marks.size, goOver, automatic,
                )
            } finally {
                settings.setExplanationSent(recordingId, false)
            }
            val found = Confusion.parse(answer, marks.size)
            val saved = repository.saveExplanations(recordingId, segments, found.mapKeys { marks[it.key].id })
            when {
                found.isEmpty() -> done("The AI didn't answer in a form this app can read. Try again or choose another model.")
                !saved -> done("The recording was transcribed again in the meantime, so the explanation no longer fits.")
                found.size < marks.size -> done("The AI left out a part of the moments.")
                else -> done()
            }
        } catch (e: OverLimitException) {
            if (automatic) done("Not explained yet, because of your monthly limit. ${e.over.text}") else done(e.over.text, ask = true)
        } catch (e: PriceUnknownException) {
            done(
                "Not explained automatically, because the price of ${settings.modelFor(settings.provider, LlmPurpose.NOTES)} isn't known. " +
                    "You can enter it in Settings, Spending.",
            )
        } catch (e: ResponseLostException) {
            Log.w(TAG, "Answer lost", e)
            done(e.message)
        } catch (e: ApiException) {
            if ((e.status == 429 || e.status >= 500) && runAttemptCount < MAX_ATTEMPTS) Result.retry() else done(e.message)
        } catch (e: IOException) {
            // Nothing reached the provider.
            Log.w(TAG, "Request failed", e)
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else done("No answer from the provider. Check your connection and try again.")
        } catch (e: IllegalStateException) {
            // Something is missing in the settings.
            done(e.message)
        }
    }

    companion object {
        private const val TAG = "ExplainWorker"
        private const val KEY_RECORDING = "recording"
        private const val KEY_AUTOMATIC = "automatic"
        private const val KEY_GO_OVER = "go_over"
        private const val MAX_ATTEMPTS = 3

        private fun name(recordingId: Long) = "explain-$recordingId"

        /** With [goOver], the person agreed to go over the monthly limit. [automatic] is for a request nobody pressed a button for. */
        fun enqueue(context: Context, recordingId: Long, automatic: Boolean = false, goOver: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<ExplainWorker>()
                .setInputData(workDataOf(KEY_RECORDING to recordingId, KEY_AUTOMATIC to automatic, KEY_GO_OVER to goOver))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            // After one that is still running, which may be about the transcript before this one. It does nothing if all is explained.
            WorkManager.getInstance(context).enqueueUniqueWork(name(recordingId), ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        /** What it is doing, or null when there is nothing under way. */
        fun status(context: Context, recordingId: Long): Flow<String?> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(name(recordingId)).map { work ->
                val open = work.filter { !it.state.isFinished }
                when {
                    open.isEmpty() -> null
                    open.any { it.state == WorkInfo.State.RUNNING } -> "Explaining…"
                    open.any { it.runAttemptCount > 0 } -> "Trying again soon…"
                    else -> "Waiting for a connection…"
                }
            }
    }
}
