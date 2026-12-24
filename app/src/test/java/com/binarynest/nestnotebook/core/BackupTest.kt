package com.binarynest.nestnotebook.core

import java.io.File
import java.net.URLDecoder
import java.sql.Connection
import java.sql.DriverManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class JdbcSql(val db: Connection) : Sql {
    override fun each(sql: String, row: (List<Any?>) -> Unit) = db.createStatement().use { s ->
        s.executeQuery(sql).use { r -> while (r.next()) row((1..r.metaData.columnCount).map(r::getObject)) }
    }

    override fun insert(table: String, values: Map<String, Any?>) {
        db.prepareStatement("INSERT INTO $table(${values.keys.joinToString()}) VALUES(${values.keys.joinToString { "?" }})").use { s ->
            values.values.forEachIndexed { i, v -> s.setObject(i + 1, v) }
            s.execute()
        }
    }

    fun run(sql: String) = db.createStatement().use { it.execute(sql) }
    fun rows(sql: String): List<List<Any?>> = buildList { each(sql) { add(it) } }
}

/** Enough of Google Drive for [DriveClient]. */
private class FakeDrive : AutoCloseable {
    class Item(val id: String, var name: String, var props: Map<String, String>, var bytes: ByteArray, val parent: String?, var trashed: Boolean = false)

    val items = mutableListOf<Item>()
    var failUploadsAfter = Int.MAX_VALUE
    var uploads = 0
    private val pending = mutableMapOf<String, Item>()
    private var count = 0
    private val server: FakeServer = FakeServer { s -> answer(s) }
    val client = DriveClient("token", server.url)

    private fun json(o: Map<String, Any?>) = Reply(200, JsonObject(o.mapValues { (_, v) -> v as? kotlinx.serialization.json.JsonElement ?: JsonPrimitive(v.toString()) }).toString().toByteArray())

    private fun answer(s: FakeServer): Reply {
        assertEquals("Bearer token", s.headers["authorization"])
        val (method, target) = s.requestLine.split(' ')
        val path = target.substringBefore('?')
        val query = URLDecoder.decode(target.substringAfter('?', ""), "UTF-8")
        val body = if (s.headers["content-type"].orEmpty().startsWith("application/json")) parseJson(s.bodyText).obj()!! else JsonObject(emptyMap())
        val props = body["appProperties"].obj().orEmpty().mapValues { it.value.str()!! }
        val patch = s.headers["x-http-method-override"] == "PATCH"
        return when {
            path.endsWith("/about") -> Reply(200, """{"user":{"emailAddress":"me@example.com"}}""".toByteArray())
            path == "/put" -> {
                if (uploads++ >= failUploadsAfter) {
                    return Reply(403, """{"error":{"message":"Full","errors":[{"reason":"storageQuotaExceeded"}]}}""".toByteArray())
                }
                val item = pending.remove(query)!!
                item.bytes = s.body
                if (item !in items) items += item
                json(mapOf("id" to item.id))
            }
            path.startsWith("/upload/") -> {
                val item = if (patch) {
                    items.single { it.id == path.substringAfterLast('/') }.also { it.props = props }
                } else {
                    Item("f${++count}", body["name"].str()!!, props, ByteArray(0), body["parents"].arr()!!.single().str())
                }
                pending[item.id] = item
                Reply(200, headers = mapOf("Location" to "${server.url}/put?${item.id}"))
            }
            method == "GET" && "alt=media" in query -> Reply(200, items.single { it.id == path.substringAfterLast('/') }.bytes)
            method == "GET" -> {
                val parent = Regex("'(\\w+)' in parents").find(query)?.groupValues?.get(1)
                val found = items.filter { !it.trashed && if (parent != null) it.parent == parent else it.props["nest"] == "folder" }
                // Two per page, to test that every page is read.
                val from = Regex("pageToken=(\\d+)").find(query)?.groupValues?.get(1)?.toInt() ?: 0
                val list = found.drop(from).take(2).joinToString(",") { i ->
                    val p = i.props.map { "\"${it.key}\":\"${it.value}\"" }.joinToString(",")
                    """{"id":"${i.id}","name":"${i.name}","size":"${i.bytes.size}","modifiedTime":"2026-01-01T00:00:${10 + items.indexOf(i)}Z","appProperties":{$p}}"""
                }
                val next = if (from + 2 < found.size) "\"nextPageToken\":\"${from + 2}\"," else ""
                Reply(200, "{$next\"files\":[$list]}".toByteArray())
            }
            patch -> {
                items.single { it.id == path.substringAfterLast('/') }.trashed = true
                json(mapOf("id" to "x"))
            }
            else -> json(mapOf("id" to Item("f${++count}", body["name"].str()!!, props, ByteArray(0), null).also { items += it }.id))
        }
    }

    override fun close() = server.close()
}

class BackupTest {
    @get:Rule val temp = TemporaryFolder()

    private fun database(use: JdbcSql.() -> Unit) = DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
        JdbcSql(db).run {
            run("PRAGMA foreign_keys = ON")
            Schema.create.forEach { run(it) }
            use()
        }
    }

    private fun JdbcSql.fill(audio: File) {
        run("INSERT INTO folders(id, name, created_at) VALUES(4, 'Term 1', 1)")
        run("INSERT INTO notebooks(id, name, language, created_at, folder_id) VALUES(7, 'Üzleti \"kommunikáció\"', 'hu', 100, 4), (8, 'Physics', '', 200, NULL)")
        run(
            """INSERT INTO recordings(id, notebook_id, title, file_path, duration_ms, created_at, status, error) VALUES
            (11, 7, 'One', '$audio/rec_1.m4a', 9, 1, 'DONE', NULL), (12, 7, 'Two', '$audio/rec_2.m4a', 9, 2, 'TRANSCRIBING', 'uploaded'),
            (13, 8, 'Running', '$audio/rec_3.aac', 0, 3, 'RECORDING', NULL), (14, 8, 'Again', '$audio/rec_4.m4a', 9, 4, 'TRANSCRIBING', NULL)""",
        )
        run("INSERT INTO segments(recording_id, idx, speaker, start_ms, end_ms, text, words) VALUES(11, 0, 's', 0, 9, 'integral\nline', 'w'), (14, 0, NULL, 0, 9, 'old', '')")
        run("INSERT INTO speakers VALUES(11, 's', 'Anna')")
        run("INSERT INTO annotations VALUES(11, 0, 1, 'why?')")
        run("INSERT INTO marks(recording_id, at_ms, explanation, resolved, created_at) VALUES(11, 5, 'See [r11-0, n22].', 1, 7), (11, 8, '', 0, 8), (13, 1, '', 0, 9)")
        run("INSERT INTO notes(id, notebook_id, title, body, ai, updated_at) VALUES(21, 7, 'A', 'See [r11-0, n22] and [r99-1]. r11-0 stays.', 1, 5), (22, 7, 'B', 'x [r11-0-r11-2]', 0, 6)")
        run("INSERT INTO tasks(notebook_id, text, done, created_at, recording_id, segment_idx) VALUES(7, 'Read', 1, 5, 11, 0), (7, 'Write', 0, 5, NULL, NULL)")
        run("INSERT INTO chat(notebook_id, from_user, content) VALUES(7, 1, 'Q'), (7, 0, 'A [n21]')")
    }

    private fun JdbcSql.write(): Pair<File, BackupSummary> = temp.newFile().let { it to Backup.write(this, it, 1) }

    private val tables = listOf("folders", "notebooks", "recordings", "segments", "speakers", "annotations", "marks", "notes", "tasks", "chat")
    private fun JdbcSql.counts() = tables.associateWith { rows("SELECT COUNT(*) FROM $it")[0][0] }

    @Test
    fun restoresOnANewPhoneWithNewNumbers() {
        lateinit var file: File
        val audio = temp.newFolder()
        database {
            fill(File("/old"))
            val (f, summary) = write()
            file = f
            assertEquals(BackupSummary(2, 3, listOf("rec_1.m4a", "rec_2.m4a", "rec_4.m4a")), summary)
        }
        database {
            // Something is there already, so the numbers can't stay the same.
            run("INSERT INTO notebooks(id, name, created_at) VALUES(7, 'Mine', 999)")
            run("INSERT INTO recordings(id, notebook_id, title, file_path, created_at, status) VALUES(11, 7, 'Mine', '$audio/mine.m4a', 5, 'READY')")
            run("INSERT INTO notes(id, notebook_id, title, body, updated_at) VALUES(30, 7, 'Mine', 'mine [r11-0]', 5)")
            assertEquals(3, Backup.missingAudio(this, file, audio).size)
            assertEquals(RestoreCount(2, 3, 2), Backup.restore(this, file, audio))

            assertEquals(listOf(listOf<Any?>("Mine", null), listOf<Any?>("Üzleti \"kommunikáció\"", "Term 1"), listOf<Any?>("Physics", null)),
                rows("SELECT n.name, f.name FROM notebooks n LEFT JOIN folders f ON f.id = n.folder_id ORDER BY n.id"))
            assertEquals(listOf<List<Any?>>(listOf("One", "$audio/rec_1.m4a", "DONE", null), listOf("Two", "$audio/rec_2.m4a", "READY", null), listOf("Again", "$audio/rec_4.m4a", "DONE", null)),
                rows("SELECT title, file_path, status, error FROM recordings WHERE title <> 'Mine' ORDER BY id"))
            val one = rows("SELECT id FROM recordings WHERE title = 'One'")[0][0]
            val (a, b) = rows("SELECT id FROM notes WHERE title <> 'Mine' ORDER BY title").map { it[0] }
            assertEquals("See [r$one-0, n$b] and [r0-1]. r11-0 stays.", rows("SELECT body FROM notes WHERE id = $a")[0][0])
            assertEquals("x [r$one-0-r$one-2]", rows("SELECT body FROM notes WHERE id = $b")[0][0])
            assertEquals("mine [r11-0]", rows("SELECT body FROM notes WHERE id = 30")[0][0])
            assertEquals("A [n$a]", rows("SELECT content FROM chat ORDER BY id DESC")[0][0])
            assertEquals(listOf(listOf(one, 0, 1)), rows("SELECT recording_id, segment_idx, done FROM tasks WHERE text = 'Read'"))
            assertEquals(listOf(listOf<Any?>(one, "Anna")), rows("SELECT recording_id, name FROM speakers"))
            // Not the mark of the recording that was still running.
            assertEquals(listOf(listOf<Any?>(one, 5, "See [r$one-0, n$b].", 1, 7), listOf<Any?>(one, 8, "", 0, 8)),
                rows("SELECT recording_id, at_ms, explanation, resolved, created_at FROM marks ORDER BY at_ms"))
            assertEquals(1, rows(Schema.SEARCH_SEGMENTS.replace("?", "'integral'")).size)
        }
    }

    @Test
    fun restoringTwiceOrOnTheSamePhoneAddsNothing() = database {
        fill(File("/old"))
        run("DELETE FROM recordings WHERE status = 'RECORDING'")
        val (file) = write()
        val before = counts()
        run("UPDATE notebooks SET name = 'Renamed' WHERE id = 7")
        assertEquals(RestoreCount(0, 0, 0), Backup.restore(this, file, File("/old")))
        assertEquals(before, counts())
        assertEquals("Renamed", rows("SELECT name FROM notebooks WHERE id = 7")[0][0])
        // Only what is gone comes back.
        run("DELETE FROM recordings WHERE id = 11")
        assertEquals(RestoreCount(0, 1, 0), Backup.restore(this, file, File("/old")))
        assertEquals(before, counts())
    }

    @Test
    fun refusesDamagedCutOffAndNewerBackups() = database {
        fill(File("/old"))
        val (file) = write()
        val bytes = file.readBytes()
        fun refused(b: ByteArray) = assertThrows(BackupUnreadableException::class.java) { Backup.missingAudio(this, temp.newFile().apply { writeBytes(b) }, File("/x")) }
        refused(bytes.copyOf(bytes.size / 2))
        refused("not a backup".toByteArray())
        refused(ByteArray(0))
        val newer = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write("{\"nest\":1,\"schema\":999}\n{\"t\":\"end\"}\n".toByteArray()) } }
        assertTrue(refused(newer.toByteArray()).message!!.contains("newer"))
    }

    @Test
    fun backsUpToDriveAndRestoresOnAnotherPhone() = FakeDrive().use { drive ->
        val old = temp.newFolder()
        val new = temp.newFolder()
        listOf("rec_1.m4a" to 200_000, "rec_2.m4a" to 5, "rec_4.m4a" to 0).forEach { (name, size) -> File(old, name).writeBytes(ByteArray(size) { it.toByte() }) }
        val phone = DriveBackup(drive.client, "old", "OnePlus")
        assertEquals("me@example.com", drive.client.email())
        assertEquals(emptyList<BackupCopy>(), phone.copies())
        database {
            fill(old)
            val (file, summary) = write()
            phone.backUp(file, summary, old, emptySet()) {}
            assertEquals(5, drive.items.size)
            val sent = drive.uploads
            // Nothing new: only the text goes again, into the same file.
            phone.backUp(file, summary, old, emptySet()) {}
            assertEquals(sent + 1, drive.uploads)
            assertEquals(5, drive.items.size)
        }
        database {
            val other = DriveBackup(drive.client, "new", "Pixel")
            // The new phone backs up while it is still empty.
            val (empty, none) = write()
            other.backUp(empty, none, new, emptySet()) {}
            val copy = other.copies().single { !it.fromThisPhone }
            assertEquals("OnePlus" to 3, copy.device to copy.recordings)
            val file = temp.newFile()
            drive.client.download(copy.fileId, file)
            assertEquals(0, other.fetchAudio(Backup.missingAudio(this, file, new), new) {})
            Backup.restore(this, file, new)
            assertEquals(setOf("rec_1.m4a", "rec_2.m4a", "rec_4.m4a"), new.list()!!.toSet())
            assertTrue(File(old, "rec_1.m4a").readBytes().contentEquals(File(new, "rec_1.m4a").readBytes()))
            assertEquals(emptyList<String>(), Backup.missingAudio(this, file, new))
        }
    }

    @Test
    fun removesOnlyWhatWasDeletedForGoodAndNeverReplacesAGoodBackupWithNothing() = FakeDrive().use { drive ->
        val audio = temp.newFolder()
        listOf("rec_1.m4a", "rec_2.m4a", "rec_4.m4a").forEach { File(audio, it).writeText(it) }
        val phone = DriveBackup(drive.client, "a", "OnePlus")
        database {
            fill(audio)
            write().let { (f, s) -> phone.backUp(f, s, audio, emptySet()) {} }
            run("DELETE FROM recordings WHERE id IN (11, 12)")
            write().let { (f, s) -> phone.backUp(f, s, audio, setOf("rec_1.m4a", "rec_4.m4a")) {} }
            assertEquals(listOf("rec_1.m4a"), drive.items.filter { it.trashed }.map { it.name })
        }
        database {
            write().let { (f, s) -> phone.backUp(f, s, audio, emptySet()) {} }
            assertEquals(listOf(0, 1), phone.copies().map { it.recordings })
            assertEquals(1, drive.items.count { it.trashed })
        }
    }

    @Test
    fun aFullDriveKeepsTheTextAndIsReported() = FakeDrive().use { drive ->
        val audio = temp.newFolder()
        File(audio, "rec_1.m4a").writeText("x")
        drive.failUploadsAfter = 1
        database {
            fill(audio)
            val (f, s) = write()
            val e = assertThrows(DriveException::class.java) { DriveBackup(drive.client, "a", "P").backUp(f, s, audio, emptySet()) {} }
            assertTrue(e.full)
            assertFalse(e.temporary)
            assertEquals(1, DriveBackup(drive.client, "a", "P").copies().size)
        }
    }
}
