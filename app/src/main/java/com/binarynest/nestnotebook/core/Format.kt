package com.binarynest.nestnotebook.core

import java.util.Locale

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, s / 60 % 60, s % 60)
    else String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
}

/** "speaker_0" becomes "Speaker 1" unless the person gave a name. */
fun speakerLabel(id: String, names: Map<String, String>): String {
    names[id]?.takeIf { it.isNotBlank() }?.let { return it }
    val number = Regex("""(\d+)$""").find(id)?.value?.toIntOrNull()
    return if (number != null) "Speaker ${number + 1}" else id
}

object Export {
    fun transcript(title: String, segments: List<Segment>, names: Map<String, String>): String = buildString {
        append("# ").append(title).append("\n\n")
        for (s in segments) {
            append("**").append(formatTime(s.startMs))
            s.speaker?.let { append(" · ").append(speakerLabel(it, names)) }
            append("**  \n").append(s.text).append("\n\n")
        }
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
