package com.binarynest.nestnotebook.core

/** The database definition. Kept free of Android classes so that it can be tested on any computer. */
object Schema {
    private const val FOLDERS_TABLE =
        "CREATE TABLE folders(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at INTEGER NOT NULL)"
    private const val TRASHED_NOTEBOOKS = "(SELECT id FROM notebooks WHERE deleted_at IS NOT NULL)"

    const val VERSION = 5

    /** Requests that cost money, and the ElevenLabs credit. About this phone only, so not in the backup. */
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

    /** Moments at which the person pressed "I'm lost". They have a time and no paragraph, so they outlive a new transcript. */
    private val marks = listOf(
        """CREATE TABLE marks(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            recording_id INTEGER NOT NULL REFERENCES recordings(id) ON DELETE CASCADE,
            at_ms INTEGER NOT NULL, explanation TEXT NOT NULL DEFAULT '', resolved INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL)""",
        "CREATE INDEX marks_recording ON marks(recording_id)",
    )

    val create = listOf(
        FOLDERS_TABLE,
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
    ) + spending + marks + fullText("segments", "text") + fullText("notes", "title, body")

    /** What an existing database of version [old] still needs. Only adds; never drops the person's data. */
    fun upgradeFrom(old: Int): List<String> = buildList {
        if (old < 2) addAll(toVersion2)
        if (old < 3) addAll(toVersion3)
        if (old < 4) addAll(toVersion4)
        if (old < 5) addAll(toVersion5)
    }

    private val toVersion2 = listOf(
        "ALTER TABLE recordings ADD COLUMN deleted_at INTEGER",
        "ALTER TABLE notes ADD COLUMN deleted_at INTEGER",
        """CREATE TABLE annotations(
            recording_id INTEGER NOT NULL REFERENCES recordings(id) ON DELETE CASCADE,
            segment_idx INTEGER NOT NULL, highlighted INTEGER NOT NULL DEFAULT 0, comment TEXT NOT NULL DEFAULT '',
            PRIMARY KEY(recording_id, segment_idx))""",
        """CREATE TABLE tasks(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            notebook_id INTEGER NOT NULL REFERENCES notebooks(id) ON DELETE CASCADE,
            text TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)""",
        "CREATE INDEX tasks_notebook ON tasks(notebook_id)",
    )

    private val toVersion3 = listOf(
        FOLDERS_TABLE,
        "ALTER TABLE notebooks ADD COLUMN folder_id INTEGER REFERENCES folders(id) ON DELETE SET NULL",
        "ALTER TABLE notebooks ADD COLUMN deleted_at INTEGER",
        "ALTER TABLE tasks ADD COLUMN recording_id INTEGER REFERENCES recordings(id) ON DELETE SET NULL",
        "ALTER TABLE tasks ADD COLUMN segment_idx INTEGER",
    )

    private val toVersion4 = spending

    private val toVersion5 = marks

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

    const val SEARCH_SEGMENTS = """SELECT r.notebook_id, r.id, s.idx, r.title, s.text, s.start_ms, r.created_at
        FROM segments_fts f JOIN segments s ON s.id = f.docid JOIN recordings r ON r.id = s.recording_id
        WHERE segments_fts MATCH ? AND r.deleted_at IS NULL AND r.notebook_id NOT IN $TRASHED_NOTEBOOKS
        ORDER BY r.created_at DESC, s.idx LIMIT 100"""

    const val SEARCH_NOTES = """SELECT n.notebook_id, n.id, n.title, n.body, n.updated_at
        FROM notes_fts f JOIN notes n ON n.id = f.docid
        WHERE notes_fts MATCH ? AND n.deleted_at IS NULL AND n.notebook_id NOT IN $TRASHED_NOTEBOOKS ORDER BY n.updated_at DESC LIMIT 50"""

    const val NOTEBOOKS = """SELECT n.id, n.name, n.language, n.keyterms, n.instructions, n.created_at,
        (SELECT COUNT(*) FROM recordings r WHERE r.notebook_id = n.id AND r.deleted_at IS NULL),
        (SELECT COUNT(*) FROM notes t WHERE t.notebook_id = n.id AND t.deleted_at IS NULL),
        n.folder_id FROM notebooks n"""

    /** Starts with the columns of a recording. */
    const val HOME_RECORDINGS = """SELECT r.id, r.notebook_id, r.title, r.file_path, r.duration_ms, r.created_at, r.status, r.error,
        n.name, n.folder_id,
        (SELECT substr(group_concat(p.text, ' '), 1, 240) FROM segments p WHERE p.recording_id = r.id AND p.idx < 3),
        (SELECT COUNT(*) FROM annotations a WHERE a.recording_id = r.id AND a.highlighted = 1),
        (SELECT COUNT(*) FROM annotations a WHERE a.recording_id = r.id AND a.comment <> ''),
        (SELECT COUNT(*) FROM tasks t WHERE t.recording_id = r.id AND t.done = 0),
        (SELECT COUNT(*) FROM marks m WHERE m.recording_id = r.id AND m.resolved = 0)
        FROM recordings r JOIN notebooks n ON n.id = r.notebook_id
        WHERE r.deleted_at IS NULL AND n.deleted_at IS NULL ORDER BY r.created_at DESC, r.id DESC"""

    /** The link is empty when its recording is in the trash or its paragraph is gone. */
    private const val TASK_LINKS = """LEFT JOIN segments s ON s.recording_id = t.recording_id AND s.idx = t.segment_idx
        LEFT JOIN recordings r ON r.id = s.recording_id AND r.deleted_at IS NULL"""
    private const val TASK_COLUMNS = "t.id, t.notebook_id, t.text, t.done, t.created_at, r.id, s.idx, s.start_ms, r.title"

    /** Open tasks first. */
    const val TASKS = """SELECT $TASK_COLUMNS FROM tasks t $TASK_LINKS
        WHERE t.notebook_id = ? ORDER BY t.done ASC, t.created_at ASC, t.id ASC"""

    /** The tasks of every notebook: open ones first, then the newest. */
    const val HOME_TASKS = """SELECT $TASK_COLUMNS, n.name, n.folder_id
        FROM tasks t JOIN notebooks n ON n.id = t.notebook_id $TASK_LINKS
        WHERE n.deleted_at IS NULL ORDER BY t.done ASC, t.created_at DESC, t.id DESC"""

    /** Things inside a trashed notebook are not listed: they come back, or go, with the notebook. */
    const val TRASH = """SELECT 'NOTEBOOK' AS kind, id, name AS title, 0 AS duration_ms, deleted_at
            FROM notebooks WHERE deleted_at IS NOT NULL
        UNION ALL SELECT 'RECORDING', id, title, duration_ms, deleted_at
            FROM recordings WHERE deleted_at IS NOT NULL AND notebook_id NOT IN $TRASHED_NOTEBOOKS
        UNION ALL SELECT 'NOTE', id, title, 0, deleted_at
            FROM notes WHERE deleted_at IS NOT NULL AND notebook_id NOT IN $TRASHED_NOTEBOOKS
        ORDER BY 5 DESC"""

    /** Audio files that belong to anything put in the trash at or before the given time (used twice). */
    const val TRASHED_FILES = """SELECT file_path FROM recordings WHERE deleted_at <= CAST(? AS INTEGER)
        OR notebook_id IN (SELECT id FROM notebooks WHERE deleted_at <= CAST(? AS INTEGER))"""
}
