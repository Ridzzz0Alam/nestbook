package com.binarynest.nestnotebook.core

import java.util.Locale

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, s / 60 % 60, s % 60)
    else String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
}

/** For lists, where the exact length doesn't matter: "28 sec", "24 min", "1 hr 5 min". */
fun roughDuration(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    val minutes = (seconds + 30) / 60
    return when {
        seconds < 60 -> "$seconds sec"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} hr"
        else -> "${minutes / 60} hr ${minutes % 60} min"
    }
}

/** "speaker_0" becomes "Speaker 1" unless the person gave a name. */
fun speakerLabel(id: String, names: Map<String, String>): String {
    names[id]?.takeIf { it.isNotBlank() }?.let { return it }
    val number = Regex("""(\d+)$""").find(id)?.value?.toIntOrNull()
    return if (number != null) "Speaker ${number + 1}" else id
}

object Export {
    /** With [onlyMarked], leaves out paragraphs that have neither a highlight nor a comment. */
    fun transcript(
        title: String,
        segments: List<Segment>,
        names: Map<String, String>,
        marks: Map<Int, SegmentAnnotation> = emptyMap(),
        onlyMarked: Boolean = false,
    ): String = buildString {
        append("# ").append(title).append("\n\n")
        for (s in segments) {
            val mark = marks[s.idx]
            if (onlyMarked && mark == null) continue
            append("**").append(formatTime(s.startMs))
            s.speaker?.let { append(" · ").append(speakerLabel(it, names)) }
            if (mark?.highlighted == true) append(" · ★ Highlighted")
            append("**  \n").append(s.text).append("\n\n")
            mark?.comment?.takeIf { it.isNotBlank() }?.let {
                append("> Comment: ").append(it.trim().replace("\n", "\n> ")).append("\n\n")
            }
        }
    }

    fun tasks(tasks: List<Task>): String = if (tasks.isEmpty()) "" else buildString {
        append("## Tasks\n\n")
        for (t in tasks) {
            append(if (t.done) "- [x] " else "- [ ] ").append(t.text)
            t.source?.let { append(" (").append(it.title).append(", ").append(formatTime(it.startMs)).append(")") }
            append('\n')
        }
        append('\n')
    }

    /** Replaces internal tags with times or note titles, which make sense outside the app. */
    fun readableCitations(text: String, label: (SourceRef) -> String?): String =
        Citations.group.replace(text) { m ->
            Citations.refs(m.value).mapNotNull(label).takeIf { it.isNotEmpty() }?.joinToString(", ", "(", ")") ?: ""
        }

    /** A file name that every file system accepts. */
    fun fileName(title: String): String =
        title.replace(Regex("""[^\p{L}\p{M}\p{N} ._-]"""), "").trim().trimStart('.').take(80).ifEmpty { "export" }
}
