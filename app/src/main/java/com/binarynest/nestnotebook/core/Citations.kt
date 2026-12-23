package com.binarynest.nestnotebook.core

/** Points at a transcript paragraph (`r12-34`) or a whole note (`n5`). */
sealed interface SourceRef {
    data class InRecording(val recordingId: Long, val segmentIdx: Int) : SourceRef
    data class InNote(val noteId: Long) : SourceRef
}

object Citations {
    private const val REF = """(?:r\d{1,18}-\d{1,9}(?:\s*[-–]\s*(?:r\d{1,18}-)?\d{1,9})?|n\d{1,18})"""
    /** Matches [r1-2], [r1-2, r1-5], [r1-2-4] and [n3]. */
    val group = Regex("""\[\s*$REF(?:\s*[,;]\s*$REF)*\s*]""")
    private val single = Regex("""r(\d{1,18})-(\d{1,9})|n(\d{1,18})""")

    fun refs(groupText: String): List<SourceRef> =
        groupText.trim('[', ']').split(',', ';').mapNotNull { part ->
            val m = single.find(part) ?: return@mapNotNull null
            val (recording, segment, note) = m.destructured
            if (note.isNotEmpty()) {
                SourceRef.InNote(note.toLong())
            } else {
                segment.toIntOrNull()?.let { SourceRef.InRecording(recording.toLong(), it) }
            }
        }

    private val number = Regex("""([rn])(\d{1,18})""")

    /** Points citations at new numbers. What has no new number becomes 0, which nothing has, so it can't point at something else. */
    fun renumber(text: String, recording: (Long) -> Long?, note: (Long) -> Long?): String =
        group.replace(text) { cited ->
            number.replace(cited.value) { m ->
                val (kind, old) = m.destructured
                kind + ((if (kind == "r") recording(old.toLong()) else note(old.toLong())) ?: 0)
            }
        }

    fun all(text: String): Set<SourceRef> = group.findAll(text).flatMap { refs(it.value) }.toSet()
}
