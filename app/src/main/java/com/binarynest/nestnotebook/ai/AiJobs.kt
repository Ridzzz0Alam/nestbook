package com.binarynest.nestnotebook.ai

import android.util.Log
import com.binarynest.nestnotebook.NestApp
import com.binarynest.nestnotebook.core.ActionItems
import com.binarynest.nestnotebook.core.ApiException
import com.binarynest.nestnotebook.core.ContextBuilder
import com.binarynest.nestnotebook.core.LlmMessage
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Prompts
import com.binarynest.nestnotebook.core.SourceDoc
import com.binarynest.nestnotebook.core.StudyTool
import java.io.IOException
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

/** [question] is the chat question being asked, handed back when it fails so that it needn't be typed again. */
data class AiStatus(val running: String? = null, val error: String? = null, val question: String? = null)

/** Runs requests outside the screens, so that leaving a page doesn't waste a paid answer. One per notebook. */
class AiJobs(private val app: NestApp) {
    private val repository get() = app.repository
    private val mutableStatus = MutableStateFlow<Map<Long, AiStatus>>(emptyMap())
    val status: StateFlow<Map<Long, AiStatus>> = mutableStatus.asStateFlow()

    fun clearError(notebookId: Long) = mutableStatus.update { it - notebookId }

    fun ask(notebookId: Long, question: String, choice: SourceChoice) = run(notebookId, "Thinking…", question) { notebook ->
        val earlier = repository.chat(notebookId).takeLast(HISTORY).dropWhile { !it.fromUser }
        val questionId = repository.addChat(notebookId, fromUser = true, question)
        try {
            val answer = complete(notebook, choice, question, earlier.map { LlmMessage(it.fromUser, it.content) } + LlmMessage(true, question))
            repository.addChat(notebookId, fromUser = false, answer)
        } catch (e: Exception) {
            // Keeps questions and answers in pairs, which some providers insist on.
            repository.deleteChatMessage(questionId)
            throw e
        }
    }

    fun study(notebookId: Long, tool: StudyTool, choice: SourceChoice, about: String) =
        run(notebookId, "Writing: ${tool.label}…") { notebook ->
            val request = Prompts.studyRequest(tool, notebook)
            val body = complete(notebook, choice, request, listOf(LlmMessage(true, request)), needsAll = true)
            repository.addNote(notebookId, "${tool.label}: $about", body, aiGenerated = true)
        }

    /** Puts the tasks found in the sources on the notebook's task list. */
    fun findTasks(notebookId: Long, choice: SourceChoice) = run(notebookId, "Looking for tasks…") { notebook ->
        val request = ActionItems.request(notebook)
        val answer = complete(notebook, choice, request, listOf(LlmMessage(true, request)), needsAll = true)
        val items = ActionItems.parse(answer)
        check(items.isNotEmpty() || ActionItems.saysNone(answer)) { "The AI didn't answer with a list of tasks. Try again or choose another model." }
        check(items.isNotEmpty()) { "No tasks were found in the chosen sources." }
        check(repository.addTasks(notebookId, items) > 0) { "Nothing new: all the tasks found are already on the list." }
    }

    /** With [needsAll], sources that don't fit are an error: picking lines by the request's own words would leave out random parts. */
    private fun complete(
        notebook: Notebook,
        choice: SourceChoice,
        question: String,
        messages: List<LlmMessage>,
        needsAll: Boolean = false,
    ): String {
        val llm = app.settings.activeLlm()
        val sources = repository.recordings(notebook.id).filter { it.id in choice.recordingIds }.sortedBy { it.createdAt }
            .map { SourceDoc.of(it, repository.segments(it.id), repository.speakerNames(it.id)) }
            .filter { it.lines.isNotEmpty() } +
            repository.notes(notebook.id).filter { it.id in choice.noteIds && it.body.isNotBlank() }.map { SourceDoc.of(it) }
        check(sources.isNotEmpty()) { "Choose at least one transcribed recording or note as a source." }
        val context = ContextBuilder.build(sources, question, app.settings.maxSourceChars)
        check(context.complete || !needsAll) { "These sources are too long for one request. Choose fewer recordings." }
        return llm.complete(Prompts.system(notebook, context), messages)
    }

    private fun run(notebookId: Long, label: String, question: String? = null, block: suspend (Notebook) -> Unit) {
        if (mutableStatus.value[notebookId]?.running != null) return
        mutableStatus.update { it + (notebookId to AiStatus(running = label, question = question)) }
        app.scope.launch(Dispatchers.IO) {
            val error = try {
                repository.notebook(notebookId)?.let { block(it) }
                null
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
    }
}
