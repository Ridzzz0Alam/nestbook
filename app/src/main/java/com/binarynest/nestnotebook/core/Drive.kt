package com.binarynest.nestnotebook.core

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Google Drive answered with an error. [reason] is Google's own short code. */
class DriveException(val status: Int, val reason: String, message: String) : Exception(message) {
    val signInNeeded get() = status == 401
    val full get() = reason == "storageQuotaExceeded"
    val temporary get() = status == 429 || status >= 500 || reason in setOf("rateLimitExceeded", "userRateLimitExceeded")
}

data class DriveFile(val id: String, val name: String, val size: Long, val modified: String, val props: Map<String, String>)

/** The few calls Nest needs. With the access it asks for, Drive only shows the files Nest made. All calls block. */
class DriveClient(private val token: String, private val base: String = "https://www.googleapis.com") {
    private val files = "$base/drive/v3/files"
    private val fields = "id,name,size,modifiedTime,appProperties"

    private fun connect(url: String, readTimeout: Int = 60_000): HttpURLConnection =
        Http.open(url, mapOf("Authorization" to "Bearer $token"), readTimeout)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun check(conn: HttpURLConnection) {
        val status = conn.responseCode
        if (status in 200..299) return
        val body = try {
            conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        } catch (_: IOException) {
            ""
        }
        val error = runCatching { parseJson(body).obj()?.get("error").obj() }.getOrNull()
        val reason = error?.get("errors").arr()?.firstOrNull().obj()?.get("reason").str().orEmpty()
        throw DriveException(status, reason, error?.get("message").str()?.take(300) ?: "Google Drive answered with error $status.")
    }

    private fun json(conn: HttpURLConnection): JsonObject = try {
        check(conn)
        val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        if (text.isBlank()) JsonObject(emptyMap()) else parseJson(text).obj() ?: throw IOException("Unexpected answer")
    } catch (e: IllegalArgumentException) {
        throw IOException("Unexpected answer", e)
    } finally {
        conn.disconnect()
    }

    private fun send(url: String, body: Map<String, JsonElement>, patch: Boolean = false, more: Map<String, String> = emptyMap()): HttpURLConnection {
        val bytes = JsonObject(body).toString().toByteArray()
        val conn = connect(url)
        conn.requestMethod = "POST"
        // Java's client doesn't know PATCH; Google accepts it this way.
        if (patch) conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        more.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(bytes.size)
        conn.outputStream.use { it.write(bytes) }
        return conn
    }

    private fun file(o: JsonObject) = DriveFile(
        o["id"].str().orEmpty(), o["name"].str().orEmpty(), o["size"].str()?.toLongOrNull() ?: 0, o["modifiedTime"].str().orEmpty(),
        o["appProperties"].obj().orEmpty().mapValues { it.value.str().orEmpty() },
    )

    private fun props(p: Map<String, String>) = JsonObject(p.mapValues { JsonPrimitive(it.value) })

    fun email(): String = json(connect("$base/drive/v3/about?fields=" + enc("user(emailAddress)")))["user"].obj()?.get("emailAddress").str().orEmpty()

    private fun list(query: String): List<DriveFile> = buildList {
        var page: String? = null
        do {
            val next = page?.let { "&pageToken=" + enc(it) }.orEmpty()
            val answer = json(connect("$files?pageSize=1000&orderBy=createdTime&fields=" + enc("nextPageToken,files($fields)") + "&q=" + enc(query) + next))
            answer["files"].arr().orEmpty().mapNotNull { it.obj() }.forEach { add(file(it)) }
            page = answer["nextPageToken"].str()
        } while (page != null)
    }

    fun findFolder(): String? = list("appProperties has { key='nest' and value='folder' } and trashed = false").firstOrNull()?.id

    fun createFolder(name: String): String = json(
        send(
            "$files?fields=id",
            mapOf(
                "name" to JsonPrimitive(name), "mimeType" to JsonPrimitive("application/vnd.google-apps.folder"),
                "appProperties" to props(mapOf("nest" to "folder")),
            ),
        ),
    )["id"].str() ?: throw IOException("Unexpected answer")

    fun filesIn(folder: String): List<DriveFile> = list("'$folder' in parents and trashed = false")

    /** Makes a new file, or replaces the contents of [replace]. Drive only shows it once all of it has arrived. */
    fun upload(folder: String, name: String, source: File, props: Map<String, String>, replace: String? = null, onSent: (Long) -> Unit = {}) {
        val size = source.length()
        val about = buildMap<String, JsonElement> {
            put("name", JsonPrimitive(name))
            put("appProperties", props(props))
            if (replace == null) put("parents", JsonArray(listOf(JsonPrimitive(folder))))
        }
        val start = send(
            "$base/upload/drive/v3/files" + (replace?.let { "/$it" }.orEmpty()) + "?uploadType=resumable", about, patch = replace != null,
            mapOf("X-Upload-Content-Type" to "application/octet-stream", "X-Upload-Content-Length" to "$size"),
        )
        val target = try {
            check(start)
            start.getHeaderField("Location") ?: throw IOException("No upload address")
        } finally {
            start.disconnect()
        }
        // The token goes along, so only ever to Google itself.
        if (!target.startsWith("$base/")) throw IOException("Unexpected upload address")
        val conn = connect(target, 5 * 60_000)
        conn.requestMethod = "PUT"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        conn.setFixedLengthStreamingMode(size)
        try {
            conn.outputStream.use { out -> source.inputStream().use { copy(it, out, onSent) } }
        } catch (e: IOException) {
            conn.disconnect()
            throw e
        }
        json(conn)
    }

    fun download(id: String, target: File, onReceived: (Long) -> Unit = {}) {
        val conn = connect("$files/${enc(id)}?alt=media")
        try {
            check(conn)
            conn.inputStream.use { from -> target.outputStream().use { copy(from, it, onReceived) } }
        } finally {
            conn.disconnect()
        }
    }

    /** Drive keeps it in its own trash for 30 days. */
    fun trash(id: String) {
        json(send("$files/${enc(id)}?fields=id", mapOf("trashed" to JsonPrimitive(true)), patch = true))
    }

    private fun copy(from: java.io.InputStream, to: java.io.OutputStream, onMoved: (Long) -> Unit) {
        val buffer = ByteArray(64 * 1024)
        var moved = 0L
        while (true) {
            val n = from.read(buffer)
            if (n < 0) break
            to.write(buffer, 0, n)
            moved += n
            onMoved(moved)
        }
    }
}

/** One phone's backup. */
data class BackupCopy(val fileId: String, val device: String, val modified: String, val recordings: Int, val fromThisPhone: Boolean)

/**
 * How the backup is laid out in Drive: one folder with every sound file, and per phone one file with all the text.
 * A phone only ever replaces its own text file, so a new, empty phone can't overwrite an older phone's backup.
 */
class DriveBackup(private val drive: DriveClient, private val install: String, private val device: String) {
    private fun isData(f: DriveFile) = f.props["nest"] == "data"
    private fun isAudio(f: DriveFile) = f.props["nest"] == "audio"

    fun copies(): List<BackupCopy> {
        val folder = drive.findFolder() ?: return emptyList()
        return drive.filesIn(folder).filter(::isData).sortedByDescending { it.modified }.map {
            BackupCopy(it.id, it.props["device"].orEmpty(), it.modified, it.props["recordings"]?.toIntOrNull() ?: 0, it.props["install"] == install)
        }
    }

    /** [removed] are names of sound files the person deleted for good. [progress] can throw to stop. */
    fun backUp(data: File, summary: BackupSummary, audioDir: File, removed: Set<String>, progress: (String) -> Unit) {
        progress("Preparing…")
        val folder = drive.findFolder() ?: drive.createFolder("Nest Notebook")
        val there = drive.filesIn(folder)
        val old = there.filter { isData(it) && it.props["install"] == install }.maxByOrNull { it.modified }
        // If this phone lost everything, keep its last good backup next to the new one.
        val lostAll = summary.notebooks == 0 && (old?.props?.get("notebooks")?.toIntOrNull() ?: 0) > 0
        progress("Saving transcripts and notes…")
        // First, because it is small and can't be made again.
        drive.upload(
            folder, "Transcripts and notes ($device).nest", data,
            mapOf(
                // Drive allows 124 bytes for a name and its value together.
                "nest" to "data", "install" to install, "device" to device.take(30),
                "notebooks" to "${summary.notebooks}", "recordings" to "${summary.recordings}",
            ),
            old?.id?.takeIf { !lostAll },
        ) { progress("Saving transcripts and notes…") }

        val sizes = there.filter(::isAudio).associate { it.name to it.size }
        val waiting = summary.audioFiles.map { File(audioDir, it) }.filter { it.isFile && sizes[it.name] != it.length() }
        waiting.forEachIndexed { i, sound ->
            val label = "Uploading recording ${i + 1} of ${waiting.size}"
            progress(label)
            drive.upload(
                folder, sound.name, sound, mapOf("nest" to "audio", "install" to install),
                there.firstOrNull { isAudio(it) && it.name == sound.name }?.id,
            ) { sent -> progress("$label · ${sent * 100 / sound.length().coerceAtLeast(1)}%") }
        }
        there.filter { isAudio(it) && it.name in removed && it.name !in summary.audioFiles }.forEach {
            progress("Tidying up…")
            drive.trash(it.id)
        }
    }

    /** Fetches [names] and returns how many Drive didn't have. Can be repeated: finished files are kept. */
    fun fetchAudio(names: List<String>, audioDir: File, progress: (String) -> Unit): Int {
        if (names.isEmpty()) return 0
        val folder = drive.findFolder() ?: return names.size
        val there = drive.filesIn(folder).filter(::isAudio).associateBy { it.name }
        val found = names.mapNotNull { there[it] }
        found.forEachIndexed { i, sound ->
            val label = "Downloading recording ${i + 1} of ${found.size}"
            progress(label)
            val part = File(audioDir, sound.name + ".part")
            try {
                drive.download(sound.id, part) { progress("$label · ${it * 100 / sound.size.coerceAtLeast(1)}%") }
                if (part.length() != sound.size || !part.renameTo(File(audioDir, sound.name))) throw IOException("The download was cut off")
            } finally {
                part.delete()
            }
        }
        return names.size - found.size
    }
}
