package com.binarynest.nestnotebook.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.binarynest.nestnotebook.core.ActionItem
import com.binarynest.nestnotebook.core.Backup
import com.binarynest.nestnotebook.core.BackupSummary
import com.binarynest.nestnotebook.core.ChatMessage
import com.binarynest.nestnotebook.core.Credit
import com.binarynest.nestnotebook.core.CreditKind
import com.binarynest.nestnotebook.core.Credits
import com.binarynest.nestnotebook.core.Folder
import com.binarynest.nestnotebook.core.HomeRecording
import com.binarynest.nestnotebook.core.HomeTask
import com.binarynest.nestnotebook.core.Mark
import com.binarynest.nestnotebook.core.MarkdownLite
import com.binarynest.nestnotebook.core.MistakePlace
import com.binarynest.nestnotebook.core.Note
import com.binarynest.nestnotebook.core.Notebook
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.core.RestoreCount
import com.binarynest.nestnotebook.core.Schema
import com.binarynest.nestnotebook.core.SearchHit
import com.binarynest.nestnotebook.core.SearchText
import com.binarynest.nestnotebook.core.Segment
import com.binarynest.nestnotebook.core.SegmentAnnotation
import com.binarynest.nestnotebook.core.SourceRef
import com.binarynest.nestnotebook.core.Sql
import com.binarynest.nestnotebook.core.StorageUse
import com.binarynest.nestnotebook.core.Task
import com.binarynest.nestnotebook.core.TaskSource
import com.binarynest.nestnotebook.core.TrashEntry
import com.binarynest.nestnotebook.core.TrashKind
import com.binarynest.nestnotebook.core.UsageKind
import com.binarynest.nestnotebook.core.UsageRow
import com.binarynest.nestnotebook.core.UsageStore
import com.binarynest.nestnotebook.core.Vocabulary
import com.binarynest.nestnotebook.core.formatTime
import com.binarynest.nestnotebook.core.paragraphAt
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private class Db(context: Context) : SQLiteOpenHelper(context, "nest.db", null, Schema.VERSION) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) = Schema.create.forEach(db::execSQL)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        Schema.upgradeFrom(oldVersion).forEach(db::execSQL)
    }
}

/** Everything stored on the phone. Functions block, so call them off the main thread. */
class Repository(context: Context) {
    private val helper = Db(context)
    private val db get() = helper.writableDatabase
    private val changes = MutableStateFlow(0L)

    /** Goes up with every change. */
    val version: StateFlow<Long> = changes.asStateFlow()

    /** Gets the names of sound files that were deleted for good. */
    var onAudioRemoved: (List<String>) -> Unit = {}

    private fun deleteAudio(paths: List<String>) {
        paths.forEach { File(it).delete() }
        onAudioRemoved(paths.map { File(it).name })
    }

    val audioDir: File = File(context.filesDir, "audio").apply { mkdirs() }

    /** Runs [query] now and again after every change. */
    fun <T> observe(query: Repository.() -> T): Flow<T> =
        changes.map { query() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun changed() = changes.update { it + 1 }

    private fun <T> list(sql: String, vararg args: Any, read: (Cursor) -> T): List<T> =
        db.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(read(c)) }
        }

    private fun values(vararg pairs: Pair<String, Any?>) = ContentValues().apply {
        for ((k, v) in pairs) when (v) {
            null -> putNull(k)
            is Long -> put(k, v)
            is Int -> put(k, v)
            else -> put(k, v.toString())
        }
    }

    private fun update(table: String, id: Long, vararg pairs: Pair<String, Any?>) {
        db.update(table, values(*pairs), "id = ?", arrayOf(id.toString()))
        changed()
    }

    private fun insert(table: String, vararg pairs: Pair<String, Any?>): Long =
        db.insertOrThrow(table, null, values(*pairs)).also { changed() }

    // Spending. Has its own counter: raising [version] would start a Drive backup after every request.

    private val spendingChanges = MutableStateFlow(0L)

    /** Like [observe], for the usage and credit tables. */
    fun <T> observeSpending(query: UsageStore.() -> T): Flow<T> =
        spendingChanges.map { usageStore.query() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    val usageStore = object : UsageStore {
        private fun columns(r: UsageRow) = values(
            "created_at" to r.createdAt, "kind" to r.kind.name, "provider" to r.provider, "model" to r.model, "audio_ms" to r.audioMs,
            "input_tokens" to r.inputTokens, "output_tokens" to r.outputTokens, "cost_micros" to r.costMicros,
            "settled" to if (r.settled) 1 else 0,
        )

        private fun spent() = spendingChanges.update { it + 1 }

        override fun usage(): List<UsageRow> = list(
            "SELECT id, created_at, kind, provider, model, audio_ms, input_tokens, output_tokens, cost_micros, settled FROM usage ORDER BY id",
        ) { c ->
            UsageRow(
                c.getLong(0), c.getLong(1), UsageKind.valueOf(c.getString(2)), c.getString(3), c.getString(4), c.getLong(5),
                c.getLong(6), c.getLong(7), if (c.isNull(8)) null else c.getLong(8), c.getInt(9) == 1,
            )
        }

        override fun credits(): List<Credit> = list("SELECT id, kind, amount_micros, starts_at, expires_at FROM credits ORDER BY id") { c ->
            Credit(c.getLong(0), CreditKind.valueOf(c.getString(1)), c.getLong(2), c.getLong(3), c.getLong(4))
        }

        override fun add(row: UsageRow): Long = db.insertOrThrow("usage", null, columns(row)).also { spent() }

        override fun update(row: UsageRow) {
            db.update("usage", columns(row), "id = ?", arrayOf(row.id.toString()))
            spent()
        }

        override fun remove(id: Long) {
            db.delete("usage", "id = ?", arrayOf(id.toString()))
            spent()
        }

        override fun addCredit(kind: CreditKind, amountMicros: Long, startsAt: Long, expiresAt: Long) {
            db.insertOrThrow(
                "credits", null,
                values(
                    "provider" to Credits.PROVIDER, "kind" to kind.name, "amount_micros" to amountMicros,
                    "starts_at" to startsAt, "expires_at" to expiresAt,
                ),
            )
            spent()
        }

        override fun removeCredit(id: Long) {
            db.delete("credits", "id = ?", arrayOf(id.toString()))
            spent()
        }
    }

    // Notebooks

    private val readNotebook = { c: Cursor ->
        Notebook(
            c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5), c.getInt(6), c.getInt(7),
            if (c.isNull(8)) null else c.getLong(8),
        )
    }

    fun notebooks(): List<Notebook> = list(Schema.NOTEBOOKS + " WHERE n.deleted_at IS NULL ORDER BY n.created_at DESC", read = readNotebook)

    fun notebook(id: Long): Notebook? = list(Schema.NOTEBOOKS + " WHERE n.id = ?", id, read = readNotebook).firstOrNull()

    fun addNotebook(name: String, language: String, folderId: Long? = null): Long = insert(
        "notebooks",
        "name" to name, "language" to language, "folder_id" to folderId, "created_at" to System.currentTimeMillis(),
    )

    fun updateNotebook(id: Long, name: String, language: String, keyterms: String, instructions: String) =
        update("notebooks", id, "name" to name, "language" to language, "keyterms" to keyterms, "instructions" to instructions)

    /** Adds a line to the terms sent along with a transcription, unless it is there already. */
    fun addKeyterm(notebookId: Long, term: String) {
        val old = notebook(notebookId)?.keyterms ?: return
        val new = Vocabulary.add(old, term)
        if (new != old) update("notebooks", notebookId, "keyterms" to new)
    }

    fun moveNotebook(id: Long, folderId: Long?) = update("notebooks", id, "folder_id" to folderId)

    fun deleteNotebook(id: Long) = update("notebooks", id, "deleted_at" to System.currentTimeMillis())

    private fun deleteNotebookForever(id: Long) {
        val files = list("$recordingColumns WHERE notebook_id = ?", id, read = readRecording).map { it.filePath }
        db.delete("notebooks", "id = ?", arrayOf(id.toString()))
        deleteAudio(files)
        changed()
    }

    // Folders

    fun folders(): List<Folder> =
        list("SELECT id, name FROM folders ORDER BY name COLLATE NOCASE") { Folder(it.getLong(0), it.getString(1)) }

    fun addFolder(name: String): Long = insert("folders", "name" to name, "created_at" to System.currentTimeMillis())

    fun renameFolder(id: Long, name: String) = update("folders", id, "name" to name)

    /** The notebooks inside stay, without a folder. */
    fun deleteFolder(id: Long) {
        db.delete("folders", "id = ?", arrayOf(id.toString()))
        changed()
    }

    // Recordings

    private val recordingColumns = "SELECT id, notebook_id, title, file_path, duration_ms, created_at, status, error FROM recordings"
    private val readRecording = { c: Cursor ->
        Recording(
            c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getLong(4), c.getLong(5),
            RecordingStatus.valueOf(c.getString(6)), c.getString(7),
        )
    }

    fun recordings(notebookId: Long): List<Recording> =
        list("$recordingColumns WHERE notebook_id = ? AND deleted_at IS NULL ORDER BY created_at DESC", notebookId, read = readRecording)

    fun homeRecordings(): List<HomeRecording> = list(Schema.HOME_RECORDINGS) { c ->
        HomeRecording(
            readRecording(c), c.getString(8), if (c.isNull(9)) null else c.getLong(9), c.getString(10).orEmpty(),
            c.getInt(11), c.getInt(12), c.getInt(13), c.getInt(14),
        )
    }

    fun recording(id: Long): Recording? = list("$recordingColumns WHERE id = ?", id, read = readRecording).firstOrNull()

    fun unfinishedRecordings(): List<Recording> =
        list("$recordingColumns WHERE status = ? AND deleted_at IS NULL", RecordingStatus.RECORDING, read = readRecording)

    fun addRecording(notebookId: Long, title: String, file: File, status: RecordingStatus, durationMs: Long = 0): Long = insert(
        "recordings",
        "notebook_id" to notebookId, "title" to title, "file_path" to file.path, "duration_ms" to durationMs,
        "created_at" to System.currentTimeMillis(), "status" to status,
    )

    fun renameRecording(id: Long, title: String) = update("recordings", id, "title" to title)

    fun setAudio(id: Long, file: File, durationMs: Long, status: RecordingStatus) =
        update("recordings", id, "file_path" to file.path, "duration_ms" to durationMs, "status" to status)

    fun setStatus(id: Long, status: RecordingStatus, error: String? = null) =
        update("recordings", id, "status" to status, "error" to error)

    fun deleteRecording(id: Long) = update("recordings", id, "deleted_at" to System.currentTimeMillis())

    /** Removes a recording that never started, without a stop in the trash. The caller deletes the sound file. */
    fun discardRecording(id: Long) {
        db.delete("recordings", "id = ?", arrayOf(id.toString()))
        changed()
    }

    private fun deleteRecordingForever(id: Long) {
        val path = recording(id)?.filePath
        db.delete("recordings", "id = ?", arrayOf(id.toString()))
        path?.let { deleteAudio(listOf(it)) }
        changed()
    }

    // Transcripts

    fun segments(recordingId: Long): List<Segment> = list(
        "SELECT idx, speaker, start_ms, end_ms, text, words FROM segments WHERE recording_id = ? ORDER BY idx", recordingId,
    ) { c -> Segment(c.getInt(0), c.getString(1), c.getLong(2), c.getLong(3), c.getString(4), c.getString(5)) }

    fun saveTranscript(recordingId: Long, segments: List<Segment>) {
        val db = db
        db.beginTransaction()
        try {
            val key = arrayOf(recordingId.toString())
            val oldStarts = segments(recordingId).associate { it.idx to it.startMs }
            val oldMarks = annotations(recordingId).values
            val oldTasks = list("SELECT id, segment_idx FROM tasks WHERE recording_id = ? AND segment_idx IS NOT NULL", recordingId) {
                it.getLong(0) to it.getInt(1)
            }
            db.delete("annotations", "recording_id = ?", key)
            db.delete("segments", "recording_id = ?", key)
            db.delete("speakers", "recording_id = ?", key)
            for (s in segments) {
                db.insertOrThrow(
                    "segments", null,
                    values(
                        "recording_id" to recordingId, "idx" to s.idx, "speaker" to s.speaker,
                        "start_ms" to s.startMs, "end_ms" to s.endMs, "text" to s.text, "words" to s.words,
                    ),
                )
            }
            // Paragraphs can be split differently this time, so marks follow the time they were made at.
            fun moved(idx: Int): Int? = oldStarts[idx]?.let { paragraphAt(segments, it) }
            for ((idx, marks) in oldMarks.groupBy { moved(it.segmentIdx) }) {
                if (idx == null) continue
                db.insertOrThrow(
                    "annotations", null,
                    values(
                        "recording_id" to recordingId, "segment_idx" to idx,
                        "highlighted" to (if (marks.any { it.highlighted }) 1 else 0),
                        "comment" to marks.map { it.comment }.filter { it.isNotBlank() }.joinToString("\n"),
                    ),
                )
            }
            for ((task, idx) in oldTasks) {
                db.update("tasks", values("segment_idx" to moved(idx)), "id = ?", arrayOf(task.toString()))
            }
            // Marks have a time and stay as they are, but the explanations cite the old paragraphs.
            db.update("marks", values("explanation" to ""), "recording_id = ?", key)
            db.update("recordings", values("status" to RecordingStatus.DONE, "error" to null), "id = ?", key)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
    }

    fun editSegment(recordingId: Long, idx: Int, text: String) {
        // Word timing no longer fits edited text, so the paragraph keeps only its start time.
        db.update(
            "segments", values("text" to text, "words" to ""),
            "recording_id = ? AND idx = ?", arrayOf(recordingId.toString(), idx.toString()),
        )
        changed()
    }

    /** Leaves out paragraphs that changed since the places were found. */
    fun correctPlaces(recordingId: Long, places: List<MistakePlace>) {
        val now = segments(recordingId).associate { it.idx to it.text }
        for ((idx, inParagraph) in places.groupBy { it.segmentIdx }) {
            if (now[idx] == inParagraph.first().text) editSegment(recordingId, idx, Vocabulary.apply(inParagraph))
        }
    }

    fun speakerNames(recordingId: Long): Map<String, String> =
        list("SELECT speaker, name FROM speakers WHERE recording_id = ?", recordingId) { it.getString(0) to it.getString(1) }.toMap()

    fun nameSpeaker(recordingId: Long, speaker: String, name: String) {
        db.insertWithOnConflict(
            "speakers", null, values("recording_id" to recordingId, "speaker" to speaker, "name" to name),
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        changed()
    }

    // Highlights and comments on transcript paragraphs

    fun annotations(recordingId: Long): Map<Int, SegmentAnnotation> =
        list(
            "SELECT segment_idx, highlighted, comment FROM annotations WHERE recording_id = ?", recordingId,
        ) { SegmentAnnotation(it.getInt(0), it.getInt(1) == 1, it.getString(2)) }.associateBy { it.segmentIdx }

    fun setHighlighted(recordingId: Long, segmentIdx: Int, on: Boolean) =
        saveAnnotation(recordingId, segmentIdx, on, annotations(recordingId)[segmentIdx]?.comment.orEmpty())

    fun setComment(recordingId: Long, segmentIdx: Int, comment: String) {
        val trimmed = comment.trim()
        saveAnnotation(recordingId, segmentIdx, annotations(recordingId)[segmentIdx]?.highlighted == true, trimmed)
    }

    private fun saveAnnotation(recordingId: Long, segmentIdx: Int, highlighted: Boolean, comment: String) {
        val key = "recording_id = ? AND segment_idx = ?"
        val args = arrayOf(recordingId.toString(), segmentIdx.toString())
        if (!highlighted && comment.isEmpty()) {
            db.delete("annotations", key, args)
        } else {
            db.insertWithOnConflict(
                "annotations", null,
                values(
                    "recording_id" to recordingId, "segment_idx" to segmentIdx,
                    "highlighted" to (if (highlighted) 1 else 0), "comment" to comment,
                ),
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
        changed()
    }

    // Moments marked with "I'm lost"

    fun marks(recordingId: Long): List<Mark> = list(
        "SELECT id, recording_id, at_ms, explanation, resolved FROM marks WHERE recording_id = ? ORDER BY at_ms, id", recordingId,
    ) { Mark(it.getLong(0), it.getLong(1), it.getLong(2), it.getString(3), it.getInt(4) == 1) }

    fun addMark(recordingId: Long, atMs: Long) {
        insert("marks", "recording_id" to recordingId, "at_ms" to atMs, "created_at" to System.currentTimeMillis())
    }

    fun setResolved(markId: Long, on: Boolean) = update("marks", markId, "resolved" to (if (on) 1 else 0))

    /** [explanations] are by mark. False, and nothing saved, when the transcript is no longer the one they cite: [segments]. */
    fun saveExplanations(recordingId: Long, segments: List<Segment>, explanations: Map<Long, String>): Boolean {
        val db = db
        db.beginTransaction()
        try {
            if (segments(recordingId).map { it.idx to it.startMs } != segments.map { it.idx to it.startMs }) return false
            for ((mark, text) in explanations) {
                db.update("marks", values("explanation" to text), "id = ?", arrayOf(mark.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
        return true
    }

    // Tasks

    private val readTask = { c: Cursor ->
        val source = if (c.isNull(5)) null else TaskSource(c.getLong(5), c.getInt(6), c.getLong(7), c.getString(8))
        Task(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3) == 1, c.getLong(4), source)
    }

    fun tasks(notebookId: Long): List<Task> = list(Schema.TASKS, notebookId, read = readTask)

    fun homeTasks(): List<HomeTask> =
        list(Schema.HOME_TASKS) { HomeTask(readTask(it), it.getString(9), if (it.isNull(10)) null else it.getLong(10)) }

    /** Adds the tasks that aren't on the list yet and returns how many that were. */
    fun addTasks(notebookId: Long, items: List<ActionItem>): Int {
        val known = tasks(notebookId).map { it.text.lowercase() }.toSet()
        val new = items.filter { it.text.lowercase() !in known }
        // The AI can cite something that doesn't exist, or that belongs to another notebook.
        val real = citationLabels(new.mapNotNull { it.source }.toSet()).keys
        val own = recordings(notebookId).map { it.id }.toSet()
        val now = System.currentTimeMillis()
        val db = db
        db.beginTransaction()
        try {
            for (item in new) {
                val source = item.source?.takeIf { it in real && it.recordingId in own }
                db.insertOrThrow(
                    "tasks", null,
                    values(
                        "notebook_id" to notebookId, "text" to item.text, "done" to 0, "created_at" to now,
                        "recording_id" to source?.recordingId, "segment_idx" to source?.segmentIdx,
                    ),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
        return new.size
    }

    fun addTask(notebookId: Long, text: String): Long =
        insert("tasks", "notebook_id" to notebookId, "text" to text, "done" to 0, "created_at" to System.currentTimeMillis())

    fun setTaskDone(id: Long, done: Boolean) = update("tasks", id, "done" to (if (done) 1 else 0))

    fun updateTaskText(id: Long, text: String) = update("tasks", id, "text" to text)

    fun deleteTask(id: Long) {
        db.delete("tasks", "id = ?", arrayOf(id.toString()))
        changed()
    }

    // Notes

    private val noteColumns = "SELECT id, notebook_id, title, body, ai, updated_at FROM notes"
    private val readNote = { c: Cursor ->
        Note(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getInt(4) == 1, c.getLong(5))
    }

    fun notes(notebookId: Long): List<Note> =
        list("$noteColumns WHERE notebook_id = ? AND deleted_at IS NULL ORDER BY updated_at DESC", notebookId, read = readNote)

    fun note(id: Long): Note? = list("$noteColumns WHERE id = ?", id, read = readNote).firstOrNull()

    fun addNote(notebookId: Long, title: String, body: String, aiGenerated: Boolean): Long = insert(
        "notes", "notebook_id" to notebookId, "title" to title, "body" to body,
        "ai" to (if (aiGenerated) 1 else 0), "updated_at" to System.currentTimeMillis(),
    )

    fun updateNote(id: Long, title: String, body: String) =
        update("notes", id, "title" to title, "body" to body, "updated_at" to System.currentTimeMillis())

    fun deleteNote(id: Long) = update("notes", id, "deleted_at" to System.currentTimeMillis())

    // Trash

    fun trash(): List<TrashEntry> = list(Schema.TRASH) {
        TrashEntry(TrashKind.valueOf(it.getString(0)), it.getLong(1), it.getString(2), it.getLong(3), it.getLong(4))
    }

    fun restore(entry: TrashEntry) = update(
        when (entry.kind) {
            TrashKind.NOTEBOOK -> "notebooks"
            TrashKind.RECORDING -> "recordings"
            TrashKind.NOTE -> "notes"
        },
        entry.id, "deleted_at" to null,
    )

    fun deleteForever(entry: TrashEntry) = when (entry.kind) {
        TrashKind.NOTEBOOK -> deleteNotebookForever(entry.id)
        TrashKind.RECORDING -> deleteRecordingForever(entry.id)
        TrashKind.NOTE -> {
            db.delete("notes", "id = ?", arrayOf(entry.id.toString()))
            changed()
        }
    }

    /** Removes for good what was put in the trash at or before [until]. */
    fun emptyTrash(until: Long = Long.MAX_VALUE) {
        val files = list(Schema.TRASHED_FILES, until, until) { it.getString(0) }
        val db = db
        db.beginTransaction()
        try {
            for (table in listOf("notebooks", "recordings", "notes")) {
                db.delete(table, "deleted_at <= CAST(? AS INTEGER)", arrayOf(until.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        deleteAudio(files)
        changed()
    }

    /** Applies the "delete automatically" setting. Zero days means keep everything. */
    fun purgeTrash(days: Int) {
        if (days > 0) emptyTrash(System.currentTimeMillis() - days * 86_400_000L)
    }

    fun storageUse(): StorageUse {
        val trashed = list(Schema.TRASHED_FILES, Long.MAX_VALUE, Long.MAX_VALUE) { File(it.getString(0)).length() }.sum()
        return StorageUse(audioDir.listFiles().orEmpty().sumOf { it.length() }, trashed, audioDir.usableSpace)
    }

    // Chat

    fun chat(notebookId: Long): List<ChatMessage> =
        list("SELECT id, from_user, content FROM chat WHERE notebook_id = ? ORDER BY id", notebookId) {
            ChatMessage(it.getLong(0), it.getInt(1) == 1, it.getString(2))
        }

    fun addChat(notebookId: Long, fromUser: Boolean, content: String): Long =
        insert("chat", "notebook_id" to notebookId, "from_user" to (if (fromUser) 1 else 0), "content" to content)

    fun deleteChatMessage(id: Long) {
        db.delete("chat", "id = ?", arrayOf(id.toString()))
        changed()
    }

    fun clearChat(notebookId: Long) {
        db.delete("chat", "notebook_id = ?", arrayOf(notebookId.toString()))
        changed()
    }

    // Backup

    private val backupSql = object : Sql {
        override fun each(sql: String, row: (List<Any?>) -> Unit) = db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                row(List(c.columnCount) { i ->
                    when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> null
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        else -> c.getString(i)
                    }
                })
            }
        }

        override fun insert(table: String, values: Map<String, Any?>) {
            db.insertOrThrow(table, null, values(*values.toList().toTypedArray()))
        }
    }

    private fun <T> together(block: () -> T): T {
        val db = db
        db.beginTransactionNonExclusive()
        try {
            return block().also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    /** Everything but the sound, in one file. */
    fun writeBackup(file: File): BackupSummary = together { Backup.write(backupSql, file, System.currentTimeMillis()) }

    /** Sound files to fetch before [restoreBackup]. */
    fun missingAudio(file: File): List<String> = Backup.missingAudio(backupSql, file, audioDir)

    /** Adds what is in the backup and not here. All of it, or nothing when something goes wrong. */
    fun restoreBackup(file: File): RestoreCount = together { Backup.restore(backupSql, file, audioDir) }.also { changed() }

    // Search and citations

    fun search(input: String): List<SearchHit> {
        val query = SearchText.ftsQuery(input) ?: return emptyList()
        val inTranscripts = list(Schema.SEARCH_SEGMENTS, query) { c ->
            SearchHit(c.getLong(0), c.getLong(1), c.getInt(2), null, c.getString(3), c.getString(4), c.getLong(5), c.getLong(6))
        }
        val inNotes = list(Schema.SEARCH_NOTES, query) { c ->
            val preview = SearchText.excerpt(MarkdownLite.plain(c.getString(3)), input).take(300)
            SearchHit(c.getLong(0), null, null, c.getLong(1), c.getString(2), preview, null, c.getLong(4))
        }
        return inTranscripts + inNotes
    }

    /** What to show for each citation. References that don't exist are left out. */
    fun citationLabels(refs: Set<SourceRef>): Map<SourceRef, String> = buildMap {
        for (ref in refs) {
            val label = when (ref) {
                is SourceRef.InRecording -> list(
                    "SELECT start_ms FROM segments WHERE recording_id = ? AND idx = ?", ref.recordingId, ref.segmentIdx,
                ) { formatTime(it.getLong(0)) }.firstOrNull()
                is SourceRef.InNote -> list("SELECT title FROM notes WHERE id = ? AND deleted_at IS NULL", ref.noteId) {
                    it.getString(0)
                }.firstOrNull()
            }
            if (label != null) put(ref, label)
        }
    }
}
