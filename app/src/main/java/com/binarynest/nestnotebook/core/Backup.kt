package com.binarynest.nestnotebook.core

import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** The little that a backup needs from a database, so that it can be tested without Android. */
interface Sql {
    fun each(sql: String, row: (List<Any?>) -> Unit)
    fun insert(table: String, values: Map<String, Any?>)
}

data class BackupSummary(val notebooks: Int, val recordings: Int, val audioFiles: List<String>)

data class RestoreCount(val notebooks: Int, val recordings: Int, val notes: Int)

/** The message is written for the person. */
class BackupUnreadableException(message: String) : Exception(message)

/**
 * Everything but the sound, as one compressed file with a JSON object per line. Sound files are listed by name.
 * API keys are not in the database, so they are never in a backup.
 */
object Backup {
    private const val FORMAT = 1L

    /** Parents come before their children. Only these names are ever read from a backup. */
    private val tables = linkedMapOf(
        "folders" to listOf("id", "name", "created_at"),
        "notebooks" to listOf("id", "name", "language", "keyterms", "instructions", "created_at", "folder_id", "deleted_at"),
        "recordings" to listOf("id", "notebook_id", "title", "file_path", "duration_ms", "created_at", "status", "error", "deleted_at"),
        "segments" to listOf("recording_id", "idx", "speaker", "start_ms", "end_ms", "text", "words"),
        "speakers" to listOf("recording_id", "speaker", "name"),
        "annotations" to listOf("recording_id", "segment_idx", "highlighted", "comment"),
        "marks" to listOf("recording_id", "at_ms", "explanation", "resolved", "created_at"),
        "notes" to listOf("id", "notebook_id", "title", "body", "ai", "updated_at", "deleted_at"),
        "tasks" to listOf("notebook_id", "text", "done", "created_at", "recording_id", "segment_idx"),
        "chat" to listOf("notebook_id", "from_user", "content"),
    )

    // A recording that is still running has no finished sound file yet; the next backup has it.
    private const val RUNNING = "(SELECT id FROM recordings WHERE status = 'RECORDING')"

    private fun select(table: String, columns: List<String>): String {
        val chosen = columns.joinToString(", ") {
            when {
                table != "recordings" -> it
                // Another phone can't finish a transcription that this one started.
                it == "status" -> "CASE WHEN status <> 'TRANSCRIBING' THEN status " +
                    "WHEN EXISTS(SELECT 1 FROM segments s WHERE s.recording_id = recordings.id) THEN 'DONE' ELSE 'READY' END"
                it == "error" -> "CASE WHEN status = 'TRANSCRIBING' THEN NULL ELSE error END"
                else -> it
            }
        }
        val where = when (table) {
            "recordings" -> " WHERE id NOT IN $RUNNING"
            "segments", "speakers", "annotations", "marks" -> " WHERE recording_id NOT IN $RUNNING"
            else -> ""
        }
        return "SELECT $chosen FROM $table$where ORDER BY rowid"
    }

    private fun fileName(path: String) = path.substringAfterLast('/')

    /** Call inside a transaction, so that the parts fit together. */
    fun write(sql: Sql, file: File, now: Long): BackupSummary {
        var notebooks = 0
        val audio = mutableListOf<String>()
        GZIPOutputStream(file.outputStream()).bufferedWriter().use { out ->
            fun line(o: JsonObject) = out.append(o.toString()).append('\n')
            line(JsonObject(mapOf("nest" to JsonPrimitive(FORMAT), "schema" to JsonPrimitive(Schema.VERSION), "made" to JsonPrimitive(now))))
            for ((table, columns) in tables) {
                sql.each(select(table, columns)) { row ->
                    val values = columns.zip(row).toMap().toMutableMap()
                    if (table == "notebooks") notebooks++
                    if (table == "recordings") {
                        val name = fileName(values["file_path"].toString())
                        values["file_path"] = name
                        audio += name
                    }
                    line(JsonObject(mapOf("t" to JsonPrimitive(table)) + values.mapValues { (_, v) ->
                        when (v) {
                            null -> JsonNull
                            is Number -> JsonPrimitive(v.toLong())
                            else -> JsonPrimitive(v.toString())
                        }
                    }))
                }
            }
            // Without this line the file was cut off.
            line(JsonObject(mapOf("t" to JsonPrimitive("end"))))
        }
        return BackupSummary(notebooks, audio.size, audio)
    }

    private fun read(file: File, row: (table: String, values: Map<String, Any?>) -> Unit) {
        var ended = false
        try {
            GZIPInputStream(file.inputStream()).bufferedReader().useLines { lines ->
                lines.forEachIndexed { i, text ->
                    val o = parseJson(text).obj() ?: throw IllegalArgumentException("Not an object")
                    if (i == 0) {
                        val format = (o["nest"] as? JsonPrimitive)?.longOrNull ?: throw IllegalArgumentException("No header")
                        val schema = (o["schema"] as? JsonPrimitive)?.longOrNull ?: 0
                        if (format > FORMAT || schema > Schema.VERSION) {
                            throw BackupUnreadableException("This backup was made with a newer version of Notewren. Update the app first.")
                        }
                        return@forEachIndexed
                    }
                    val table = o["t"].str().orEmpty()
                    if (table == "end") ended = true
                    val columns = tables[table] ?: return@forEachIndexed
                    row(table, columns.filter { it in o }.associateWith { c ->
                        val p = o[c] as? JsonPrimitive
                        if (p == null || p is JsonNull) null else if (p.isString) p.content else p.longOrNull
                    })
                }
            }
        } catch (e: java.io.EOFException) {
            throw BackupUnreadableException("This backup is incomplete.")
        } catch (e: java.util.zip.ZipException) {
            throw BackupUnreadableException("This backup is damaged.")
        } catch (e: IllegalArgumentException) {
            throw BackupUnreadableException("This backup is damaged.")
        }
        if (!ended) throw BackupUnreadableException("This backup is incomplete.")
    }

    /** The recording's file name without its ending, which changes when a recording is finished. */
    private fun recordingKey(path: String) = fileName(path).substringBeforeLast('.')

    /** Sound files that the backup has and this phone does not. */
    fun missingAudio(sql: Sql, file: File, audioDir: File): List<String> {
        val here = mutableSetOf<String>()
        sql.each("SELECT file_path FROM recordings") { if (File(it[0].toString()).exists()) here += recordingKey(it[0].toString()) }
        val missing = mutableListOf<String>()
        read(file) { table, v ->
            if (table != "recordings") return@read
            val name = fileName(v["file_path"].toString())
            if (safe(name) && recordingKey(name) !in here && !File(audioDir, name).exists()) missing += name
        }
        return missing
    }

    private fun safe(name: String) = name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

    /**
     * Adds what is in the backup and not on this phone. Never changes or removes what is there.
     * Everything gets a new number, so links between things are renumbered too. Call inside a transaction.
     */
    fun restore(sql: Sql, file: File, audioDir: File): RestoreCount {
        fun existing(query: String): MutableMap<Any?, Long> {
            val found = mutableMapOf<Any?, Long>()
            sql.each(query) { found[if (it.size == 2) it[1] else it.drop(1)] = (it[0] as Number).toLong() }
            return found
        }
        val next = mutableMapOf<String, Long>()
        sql.each("SELECT seq, name FROM sqlite_sequence") { next[it[1].toString()] = (it[0] as Number).toLong() }
        fun newId(table: String): Long = ((next[table] ?: 0) + 1).also { next[table] = it }
        fun long(v: Any?) = (v as? Number)?.toLong()

        val folders = existing("SELECT id, name FROM folders")
        val notebooks = existing("SELECT id, created_at FROM notebooks").mapKeys { long(it.key) }
        val recordings = existing("SELECT id, file_path FROM recordings").mapKeys { recordingKey(it.key.toString()) }
        val notes = existing("SELECT id, notebook_id, updated_at FROM notes").mapKeys { (k, _) -> (k as List<*>).map(::long) }
        val tasks = existing("SELECT id, notebook_id, created_at, text FROM tasks").keys
            .map { k -> (k as List<*>).let { listOf(long(it[0]), long(it[1]), it[2].toString()) } }.toSet()

        val folderIds = mutableMapOf<Long?, Long>()
        val notebookIds = mutableMapOf<Long?, Long>()
        val recordingIds = mutableMapOf<Long?, Long>()
        val noteIds = mutableMapOf<Long?, Long>()
        val newNotebooks = mutableSetOf<Long>()
        val newRecordings = mutableSetOf<Long>()
        // These can cite notes that come later in the file.
        val newNotes = mutableListOf<Map<String, Any?>>()
        val newChat = mutableListOf<Map<String, Any?>>()
        val newMarks = mutableListOf<Map<String, Any?>>()

        read(file) { table, v ->
            val old = long(v["id"])
            when (table) {
                "folders" -> folderIds[old] = folders[v["name"]] ?: newId(table).also { sql.insert(table, v + ("id" to it)) }
                "notebooks" -> notebookIds[old] = notebooks[long(v["created_at"])] ?: newId(table).also {
                    sql.insert(table, v + mapOf("id" to it, "folder_id" to folderIds[long(v["folder_id"])]))
                    newNotebooks += it
                }
                "recordings" -> {
                    val notebook = notebookIds[long(v["notebook_id"])] ?: return@read
                    val name = fileName(v["file_path"].toString())
                    if (!safe(name)) return@read
                    recordingIds[old] = recordings[recordingKey(name)] ?: newId(table).also {
                        sql.insert(table, v + mapOf("id" to it, "notebook_id" to notebook, "file_path" to File(audioDir, name).path))
                        newRecordings += it
                    }
                }
                "segments", "speakers", "annotations" -> {
                    val recording = recordingIds[long(v["recording_id"])]
                    if (recording in newRecordings) sql.insert(table, v + ("recording_id" to recording))
                }
                "marks" -> {
                    val recording = recordingIds[long(v["recording_id"])]
                    if (recording in newRecordings) newMarks += v + ("recording_id" to recording)
                }
                "notes" -> {
                    val notebook = notebookIds[long(v["notebook_id"])] ?: return@read
                    noteIds[old] = notes[listOf(notebook, long(v["updated_at"]))] ?: newId(table).also {
                        newNotes += v + mapOf("id" to it, "notebook_id" to notebook)
                    }
                }
                "tasks" -> {
                    val notebook = notebookIds[long(v["notebook_id"])] ?: return@read
                    if (listOf(notebook, long(v["created_at"]), v["text"].toString()) in tasks) return@read
                    sql.insert(table, v + mapOf("notebook_id" to notebook, "recording_id" to recordingIds[long(v["recording_id"])]))
                }
                "chat" -> {
                    val notebook = notebookIds[long(v["notebook_id"])]
                    if (notebook in newNotebooks) newChat += v + ("notebook_id" to notebook)
                }
            }
        }
        fun relink(text: Any?) = Citations.renumber(text.toString(), { recordingIds[it] }, { noteIds[it] })
        newNotes.forEach { sql.insert("notes", it + ("body" to relink(it["body"]))) }
        newChat.forEach { sql.insert("chat", it + ("content" to relink(it["content"]))) }
        newMarks.forEach { sql.insert("marks", it + ("explanation" to relink(it["explanation"] ?: ""))) }
        return RestoreCount(newNotebooks.size, newRecordings.size, newNotes.size)
    }
}
