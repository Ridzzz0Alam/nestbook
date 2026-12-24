package com.binarynest.nestnotebook.core

/** The database exactly as version 4 created it. Never edit: it stands for data already on phones. */
object SchemaV4 {
    private val spending = listOf(
        """CREATE TABLE usage(
            id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, kind TEXT NOT NULL,
            provider TEXT NOT NULL, model TEXT NOT NULL, audio_ms INTEGER NOT NULL DEFAULT 0,
            input_tokens INTEGER NOT NULL DEFAULT 0, output_tokens INTEGER NOT NULL DEFAULT 0,
            cost_micros INTEGER, settled INTEGER NOT NULL DEFAULT 0)""",
        "CREATE INDEX usage_created ON usage(created_at)",
        """CREATE TABLE credits(
            id INTEGER PRIMARY KEY AUTOINCREMENT, provider TEXT NOT NULL, kind TEXT NOT NULL,
            amount_micros INTEGER NOT NULL, starts_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)""",
    )

    val create = listOf(
        "CREATE TABLE folders(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at INTEGER NOT NULL)",
        """CREATE TABLE notebooks(
            id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, language TEXT NOT NULL DEFAULT '',
            keyterms TEXT NOT NULL DEFAULT '', instructions TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL,
            folder_id INTEGER REFERENCES folders(id) ON DELETE SET NULL, deleted_at INTEGER)""",
        """CREATE TABLE recordings(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            notebook_id INTEGER NOT NULL REFERENCES notebooks(id) ON DELETE CASCADE,
            title TEXT NOT NULL, file_path TEXT NOT NULL, duration_ms INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL, status TEXT NOT NULL, error TEXT, deleted_at INTEGER)""",
        "CREATE INDEX recordings_notebook ON recordings(notebook_id)",
        """CREATE TABLE segments(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            recording_id INTEGER NOT NULL REFERENCES recordings(id) ON DELETE CASCADE,
            idx INTEGER NOT NULL, speaker TEXT, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL,
            text TEXT NOT NULL, words TEXT NOT NULL, UNIQUE(recording_id, idx))""",
        """CREATE TABLE speakers(
            recording_id INTEGER NOT NULL REFERENCES recordings(id) ON DELETE CASCADE,
            speaker TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(recording_id, speaker))""",
        """CREATE TABLE annotations(
            recording_id INTEGER NOT NULL REFERENCES recordings(id) ON DELETE CASCADE,
            segment_idx INTEGER NOT NULL, highlighted INTEGER NOT NULL DEFAULT 0, comment TEXT NOT NULL DEFAULT '',
            PRIMARY KEY(recording_id, segment_idx))""",
        """CREATE TABLE notes(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            notebook_id INTEGER NOT NULL REFERENCES notebooks(id) ON DELETE CASCADE,
            title TEXT NOT NULL, body TEXT NOT NULL, ai INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL,
            deleted_at INTEGER)""",
        "CREATE INDEX notes_notebook ON notes(notebook_id)",
        """CREATE TABLE tasks(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            notebook_id INTEGER NOT NULL REFERENCES notebooks(id) ON DELETE CASCADE,
            text TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL,
            recording_id INTEGER REFERENCES recordings(id) ON DELETE SET NULL, segment_idx INTEGER)""",
        "CREATE INDEX tasks_notebook ON tasks(notebook_id)",
        """CREATE TABLE chat(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            notebook_id INTEGER NOT NULL REFERENCES notebooks(id) ON DELETE CASCADE,
            from_user INTEGER NOT NULL, content TEXT NOT NULL)""",
        "CREATE INDEX chat_notebook ON chat(notebook_id)",
    ) + spending + fullText("segments", "text") + fullText("notes", "title, body")

    /** An FTS4 index that reads its text from [table]; triggers keep the two in step. */
    private fun fullText(table: String, columns: String): List<String> {
        val new = columns.split(", ").joinToString(", ") { "new.$it" }
        val insert = "INSERT INTO ${table}_fts(docid, $columns) VALUES(new.id, $new)"
        val delete = "DELETE FROM ${table}_fts WHERE docid = old.id"
        return listOf(
            "CREATE VIRTUAL TABLE ${table}_fts USING fts4(content=\"$table\", $columns, tokenize=unicode61)",
            "CREATE TRIGGER ${table}_bd BEFORE DELETE ON $table BEGIN $delete; END",
            "CREATE TRIGGER ${table}_bu BEFORE UPDATE ON $table BEGIN $delete; END",
            "CREATE TRIGGER ${table}_au AFTER UPDATE ON $table BEGIN $insert; END",
            "CREATE TRIGGER ${table}_ai AFTER INSERT ON $table BEGIN $insert; END",
        )
    }
}
