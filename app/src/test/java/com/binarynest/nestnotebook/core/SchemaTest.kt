package com.binarynest.nestnotebook.core

import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Test

class SchemaTest {
    private fun database(statements: List<String>, use: Connection.() -> Unit) =
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.run("PRAGMA foreign_keys = ON")
            statements.forEach { db.run(it) }
            db.use()
        }

    private fun Connection.run(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.rows(sql: String, vararg args: Any): List<List<Any?>> = prepareStatement(sql).use { s ->
        args.forEachIndexed { i, a -> s.setObject(i + 1, a) }
        s.executeQuery().use { r -> buildList { while (r.next()) add((1..r.metaData.columnCount).map(r::getObject)) } }
    }

    private fun Connection.columns(): Map<String, Set<Any?>> =
        rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE '%fts%' AND name NOT LIKE 'sqlite%'")
            .map { it[0] as String }.associateWith { t -> rows("PRAGMA table_info($t)").map { it[1] }.toSet() }

    private fun Connection.fill() {
        run("INSERT INTO notebooks(id, name, created_at) VALUES(1, 'Maths', 1), (2, 'Physics', 2)")
        run("INSERT INTO recordings(id, notebook_id, title, file_path, created_at, status) VALUES(1, 1, 'A', 'a', 1, 'DONE'), (2, 2, 'B', 'b', 2, 'DONE')")
        run("INSERT INTO segments(recording_id, idx, start_ms, end_ms, text, words) VALUES(1, 0, 0, 9, 'integral', ''), (2, 0, 0, 9, 'integral', '')")
        run("INSERT INTO notes(id, notebook_id, title, body, updated_at) VALUES(1, 1, 'Note', 'integral', 1)")
        run("INSERT INTO tasks(id, notebook_id, text, created_at) VALUES(1, 1, 'Homework', 1)")
    }

    @Test
    fun upgradeKeepsDataAndMatchesANewDatabase() {
        var fresh = emptyMap<String, Set<Any?>>()
        database(Schema.create) { fresh = columns() }
        database(SchemaV2.create) {
            fill()
            Schema.upgradeFrom(2).forEach { run(it) }
            assertEquals(fresh, columns())
            assertEquals(listOf(listOf<Any?>("Maths", null, null), listOf<Any?>("Physics", null, null)), rows("SELECT name, folder_id, deleted_at FROM notebooks"))
            assertEquals(listOf(listOf<Any?>("Homework", null)), rows("SELECT text, recording_id FROM tasks"))
            assertEquals(2, rows(Schema.SEARCH_SEGMENTS, "integral").size)
        }
    }

    @Test
    fun upgradeFromVersion3KeepsDataAndMatchesANewDatabase() {
        var fresh = emptyMap<String, Set<Any?>>()
        database(Schema.create) { fresh = columns() }
        database(SchemaV3.create) {
            fill()
            Schema.upgradeFrom(3).forEach { run(it) }
            assertEquals(fresh, columns())
            assertEquals(2, rows("SELECT id FROM recordings").size)
            assertEquals(2, rows(Schema.SEARCH_SEGMENTS, "integral").size)
            run("INSERT INTO usage(created_at, kind, provider, model) VALUES(1, 'AI', 'Gemini', 'm')")
            assertEquals(listOf(listOf<Any?>(null, 0)), rows("SELECT cost_micros, settled FROM usage"))
        }
    }

    @Test
    fun upgradeFromVersion4KeepsDataAndMatchesANewDatabase() {
        var fresh = emptyMap<String, Set<Any?>>()
        database(Schema.create) { fresh = columns() }
        database(SchemaV4.create) {
            fill()
            run("INSERT INTO usage(created_at, kind, provider, model, cost_micros) VALUES(1, 'AI', 'Gemini', 'm', 5)")
            Schema.upgradeFrom(4).forEach { run(it) }
            assertEquals(fresh, columns())
            assertEquals(2, rows("SELECT id FROM recordings").size)
            assertEquals(2, rows(Schema.SEARCH_SEGMENTS, "integral").size)
            assertEquals(listOf(listOf<Any?>(5)), rows("SELECT cost_micros FROM usage"))
            run("INSERT INTO marks(recording_id, at_ms, created_at) VALUES(1, 5, 1)")
            assertEquals(listOf(listOf<Any?>("", 0)), rows("SELECT explanation, resolved FROM marks"))
            run("DELETE FROM recordings WHERE id = 1")
            assertEquals(0, rows("SELECT id FROM marks").size)
        }
    }

    @Test
    fun deletingAFolderKeepsItsNotebooks() = database(Schema.create) {
        fill()
        run("INSERT INTO folders(id, name, created_at) VALUES(5, 'Term 1', 1)")
        run("UPDATE notebooks SET folder_id = 5 WHERE id = 1")
        run("DELETE FROM folders")
        assertEquals(listOf(listOf<Any?>(1, null), listOf<Any?>(2, null)), rows("SELECT id, folder_id FROM notebooks"))
    }

    @Test
    fun trashedNotebookHidesItsContents() = database(Schema.create) {
        fill()
        run("UPDATE recordings SET deleted_at = 50 WHERE id = 1")
        run("UPDATE recordings SET deleted_at = 60 WHERE id = 2")
        run("UPDATE notebooks SET deleted_at = 70 WHERE id = 1")
        assertEquals(listOf(listOf<Any?>("NOTEBOOK", 1), listOf<Any?>("RECORDING", 2)), rows(Schema.TRASH).map { it.take(2) })
        run("UPDATE recordings SET deleted_at = NULL")
        assertEquals(listOf<Any?>(2), rows(Schema.SEARCH_SEGMENTS, "integral").map { it[0] })
        assertEquals(0, rows(Schema.SEARCH_NOTES, "integral").size)
    }

    @Test
    fun homeListsEveryNotebookButNothingFromTheTrash() = database(Schema.create) {
        fill()
        run("INSERT INTO segments(recording_id, idx, start_ms, end_ms, text, words) VALUES(1, 1, 9, 19, 'next', ''), (1, 3, 19, 29, 'later', '')")
        run("INSERT INTO annotations VALUES(1, 0, 1, 'why?'), (1, 1, 1, '')")
        run("INSERT INTO tasks(notebook_id, text, done, created_at, recording_id, segment_idx) VALUES(1, 'Linked', 0, 2, 1, 0), (2, 'Done', 1, 3, 1, 0)")
        run("INSERT INTO marks(recording_id, at_ms, resolved, created_at) VALUES(1, 5, 0, 1), (1, 25, 1, 1), (1, 45, 0, 1)")
        val home = rows(Schema.HOME_RECORDINGS)
        assertEquals(listOf("B", "A"), home.map { it[2] })
        assertEquals(listOf<Any?>("Maths", null, "integral next", 2, 1, 1, 2), home[1].drop(8))
        assertEquals(listOf("Linked" to "Maths", "Homework" to "Maths", "Done" to "Physics"), rows(Schema.HOME_TASKS).map { it[2] to it[9] })
        run("UPDATE recordings SET deleted_at = 5 WHERE id = 2")
        run("UPDATE notebooks SET deleted_at = 5 WHERE id = 1")
        assertEquals(0, rows(Schema.HOME_RECORDINGS).size)
        assertEquals(listOf<Any?>("Done"), rows(Schema.HOME_TASKS).map { it[2] })
    }

    @Test
    fun purgeFindsOnlyOldEnoughFiles() = database(Schema.create) {
        fill()
        run("UPDATE notebooks SET deleted_at = 100 WHERE id = 1")
        run("UPDATE recordings SET deleted_at = 200 WHERE id = 2")
        // The app binds these as text, as Android's rawQuery does.
        assertEquals(emptyList<Any?>(), rows(Schema.TRASHED_FILES, "99", "99"))
        assertEquals(listOf<Any?>("a"), rows(Schema.TRASHED_FILES, "100", "100").map { it[0] })
        assertEquals(2, rows(Schema.TRASHED_FILES, "200", "200").size)
        assertEquals(2, rows(Schema.TRASHED_FILES, Long.MAX_VALUE.toString(), Long.MAX_VALUE.toString()).size)
    }

    @Test
    fun deletingARecordingKeepsItsTask() = database(Schema.create) {
        fill()
        run("UPDATE tasks SET recording_id = 1, segment_idx = 0")
        run("DELETE FROM recordings WHERE id = 1")
        assertEquals(listOf(listOf<Any?>("Homework", null)), rows("SELECT text, recording_id FROM tasks"))
    }

    @Test
    fun taskLinksOnlyToARecordingThatIsThere() = database(Schema.create) {
        fill()
        fun links() = rows(Schema.TASKS, 1).map { it.drop(5) }
        run("UPDATE tasks SET recording_id = 1, segment_idx = 0")
        assertEquals(listOf(listOf<Any?>(1, 0, 0, "A")), links())
        run("UPDATE recordings SET deleted_at = 5")
        assertEquals(null, links().single().first())
        run("UPDATE recordings SET deleted_at = NULL")
        run("UPDATE tasks SET segment_idx = 77")
        assertEquals(listOf(listOf<Any?>(null, null, null, null)), links())
    }
}
