package com.binarynest.nestnotebook.core

data class Notebook(
    val id: Long,
    val name: String,
    /** ISO 639-1 code such as "hu", or "" for automatic detection. */
    val language: String,
    /** One custom term per line. */
    val keyterms: String,
    val instructions: String,
    val createdAt: Long,
    val recordingCount: Int = 0,
    val noteCount: Int = 0,
    val folderId: Long? = null,
)

/** In bytes. [trashed] is part of [recordings]. */
data class StorageUse(val recordings: Long, val trashed: Long, val free: Long)

data class Folder(val id: Long, val name: String)

enum class TrashKind { NOTEBOOK, RECORDING, NOTE }

data class TrashEntry(
    val kind: TrashKind,
    val id: Long,
    val title: String,
    /** Zero for anything but a recording. */
    val durationMs: Long,
    val deletedAt: Long,
)

enum class RecordingStatus { RECORDING, READY, TRANSCRIBING, DONE, FAILED, BROKEN }

data class Recording(
    val id: Long,
    val notebookId: Long,
    val title: String,
    val filePath: String,
    val durationMs: Long,
    val createdAt: Long,
    val status: RecordingStatus,
    val error: String?,
)

/** A recording as the home screen lists it, across all notebooks. */
data class HomeRecording(
    val recording: Recording,
    val notebook: String,
    val folderId: Long?,
    /** How the transcript begins; empty without one. */
    val preview: String,
    val highlights: Int,
    val comments: Int,
    val openTasks: Int,
    /** Moments marked with "I'm lost" that aren't clear yet. */
    val lost: Int,
)

data class HomeTask(val task: Task, val notebook: String, val folderId: Long?)

data class Segment(
    val idx: Int,
    val speaker: String?,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    /** See [WordIndex]. */
    val words: String,
)

data class Note(
    val id: Long,
    val notebookId: Long,
    val title: String,
    val body: String,
    val aiGenerated: Boolean,
    val updatedAt: Long,
)

data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val content: String,
)

data class SearchHit(
    val notebookId: Long,
    val recordingId: Long?,
    val segmentIdx: Int?,
    val noteId: Long?,
    val title: String,
    val snippet: String,
    val startMs: Long?,
    /** Recording creation time for transcripts, note update time for notes. */
    val timeMs: Long = 0,
)

data class SegmentAnnotation(
    val segmentIdx: Int,
    val highlighted: Boolean,
    val comment: String,
)

data class Task(
    val id: Long,
    val notebookId: Long,
    val text: String,
    val done: Boolean,
    val createdAt: Long,
    /** Where the task was said, if that is known and the recording is still there. */
    val source: TaskSource? = null,
)

data class TaskSource(val recordingId: Long, val segmentIdx: Int, val startMs: Long, val title: String)
