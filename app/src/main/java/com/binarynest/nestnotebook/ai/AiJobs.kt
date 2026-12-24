package com.binarynest.nestnotebook.ai

import android.util.Log
import com.binarynest.nestnotebook.NestApp
import com.binarynest.nestnotebook.core.ActionItems
import com.binarynest.nestnotebook.core.ApiException
import com.binarynest.nestnotebook.core.ContextBuilder
import com.binarynest.nestnotebook.core.LlmMessage
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.OverLimitException
import com.binarynest.nestnotebook.core.Prompts
import com.binarynest.nestnotebook.core.ResponseLostException
import com.binarynest.nestnotebook.core.SourceDoc
import com.binarynest.nestnotebook.core.StudyTool
import com.binarynest.nestnotebook.data.LlmPurpose
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which material a request may use. */
data class SourceChoice(val recordingIds: Set<Long>, val noteIds: Set<Long>) {
    val isEmpty get() = recordingIds.isEmpty() && noteIds.isEmpty()
}

/**
 * [question] is the chat question being asked, handed back when it fails so that it needn't be typed again.
 * [overLimit] asks the person whether a request may go over the monthly limit; it waits for the answer.
 */
data class AiStatus(
    val running: String? = null,
    val error: String? = null,
    val question: String? = null,
    val overLimit: String? = null,
)

/** Runs requests outside the screens, so that leaving a page doesn't waste a paid answer. One per notebook. */
class AiJobs(private val app: NestApp) {
    private val repository get() = app.repository
    private val mutableStatus = MutableStateFlow<Map<Long, AiStatus>>(emptyMap())
    val status: StateFlow<Map<Long, AiStatus>> = mutableStatus.asStateFlow()

    /** Requests that wait for a decision about the limit. */
    private val held = ConcurrentHashMap<Long, () -> Unit>()

    fun clearError(notebookId: Long) = mutableStatus.update { it - notebookId }

    fun goOverOnce(notebookId: Long) {
        // Without a request to repeat there is nothing to ask about either.
        held.remove(notebookId)?.invoke() ?: clearError(notebookId)
    }

    fun stayWithinLimit(notebookId: Long) {
        held.remove(notebookId)
        mutableStatus.update { all ->
            val question = all[notebookId]?.question ?: return@update all - notebookId
            all + (notebookId to AiStatus(error = "Not sent, because of your monthly limit.", question = question))
        }
    }

    fun ask(notebookId: Long, question: String, choice: SourceChoice) = run(notebookId, "Thinking…", question) { notebook, goOver ->
        val earlier = repository.chat(notebookId).takeLast(HISTORY).dropWhile { !it.fromUser }
        val questionId = repository.addChat(notebookId, fromUser = true, question)
        try {
            val answer = complete(notebook, choice, question, earlier.map { LlmMessage(it.fromUser, it.content) } + LlmMessage(true, question), LlmPurpose.CHAT, goOver)
            repository.addChat(notebookId, fromUser = false, answer)
        } catch (e: Exception) {
            // Keeps questions and answers in pairs, which some providers insist on.
            repository.deleteChatMessage(questionId)
            throw e
        }
    }

    fun study(notebookId: Long, tool: StudyTool, choice: SourceChoice, about: String) =
        run(notebookId, "Writing: ${tool.label}…") { notebook, goOver ->
            val request = Prompts.studyRequest(tool, notebook)
            val body = complete(notebook, choice, request, listOf(LlmMessage(true, request)), LlmPurpose.NOTES, goOver)
            repository.addNote(notebookId, "${tool.label}: $about", body, aiGenerated = true)
        }

    /** Puts the tasks found in the sources on the notebook's task list. */
    fun findTasks(notebookId: Long, choice: SourceChoice) = run(notebookId, "Looking for tasks…") { notebook, goOver ->
        val request = ActionItems.request(notebook)
        val answer = complete(notebook, choice, request, listOf(LlmMessage(true, request)), LlmPurpose.NOTES, goOver)
        val items = ActionItems.parse(answer)
        check(items.isNotEmpty() || ActionItems.saysNone(answer)) { "The AI didn't answer with a list of tasks. Try again or choose another model." }
        check(items.isNotEmpty()) { "No tasks were found in the chosen sources." }
        check(repository.addTasks(notebookId, items) > 0) { "Nothing new: all the tasks found are already on the list." }
    }

    /** For notes, sources that don't fit are an error: picking lines by the request's own words would leave out random parts. */
    private fun complete(
        notebook: Notebook,
        choice: SourceChoice,
        question: String,
        messages: List<LlmMessage>,
        purpose: LlmPurpose,
        goOver: Boolean,
    ): String {
        val llm = app.settings.activeLlm(purpose)
        val sources = repository.recordings(notebook.id).filter { it.id in choice.recordingIds }.sortedBy { it.createdAt }
            .map { SourceDoc.of(it, repository.segments(it.id), repository.speakerNames(it.id)) }
            .filter { it.lines.isNotEmpty() } +
            repository.notes(notebook.id).filter { it.id in choice.noteIds && it.body.isNotBlank() }.map { SourceDoc.of(it) }
        check(sources.isNotEmpty()) { "Choose at least one transcribed recording or note as a source." }
        val context = ContextBuilder.build(sources, question, app.settings.maxSourceChars)
        check(context.complete || purpose == LlmPurpose.CHAT) { "These sources are too long for one request. Choose fewer recordings." }
        return app.spending.ask(llm, Prompts.system(notebook, context), messages, purpose.outputGuess, goOver)
    }

    private fun run(
        notebookId: Long,
        label: String,
        question: String? = null,
        goOver: Boolean = false,
        block: suspend (Notebook, Boolean) -> Unit,
    ) {
        if (mutableStatus.value[notebookId]?.running != null) return
        mutableStatus.update { it + (notebookId to AiStatus(running = label, question = question)) }
        held.remove(notebookId)
        app.scope.launch(Dispatchers.IO) {
            val error = try {
                repository.notebook(notebookId)?.let { block(it, goOver) }
                null
            } catch (e: OverLimitException) {
                held[notebookId] = { run(notebookId, label, question, goOver = true, block) }
                mutableStatus.update { it + (notebookId to AiStatus(question = question, overLimit = e.over.text)) }
                return@launch
            } catch (e: ResponseLostException) {
                Log.w(TAG, "Answer lost", e)
                e.message
            } catch (e: ApiException) {
                e.message
            } catch (e: IllegalStateException) {
                e.message
            } catch (e: IOException) {
                Log.w(TAG, "Request failed", e)
                "No answer from the provider. Check your connection and try again."
            } catch (e: Exception) {
                Log.e(TAG, "Request failed", e)
                "Something went wrong: ${e.message}"
            }
            mutableStatus.update { if (error == null) it - notebookId else it + (notebookId to AiStatus(error = error, question = question)) }
        }
    }

    private companion object {
        const val TAG = "AiJobs"
        const val HISTORY = 6

        /** A guess at the length of the answer in tokens, for the estimate before sending. */
        val LlmPurpose.outputGuess: Long get() = if (this == LlmPurpose.CHAT) 1_000 else 2_000
    }
}
