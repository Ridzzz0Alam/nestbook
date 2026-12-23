package com.binarynest.nestnotebook.core

data class SourceLine(val tag: String, val prefix: String, val text: String)

data class SourceDoc(val title: String, val lines: List<SourceLine>) {
    companion object {
        fun of(recording: Recording, segments: List<Segment>, speakerNames: Map<String, String>) = SourceDoc(
            title = "Recording: ${recording.title}",
            lines = segments.map { s ->
                val who = s.speaker?.let { speakerLabel(it, speakerNames) + ": " }.orEmpty()
                SourceLine("r${recording.id}-${s.idx}", "(${formatTime(s.startMs)}) $who", s.text)
            },
        )

        fun of(note: Note) = SourceDoc("Note: ${note.title}", listOf(SourceLine("n${note.id}", "", note.body)))
    }
}

data class BuiltContext(val text: String, val complete: Boolean)

/** Fits the chosen sources into the model's budget, keeping the parts that match the question. */
object ContextBuilder {
    private const val NEIGHBOURS = 2

    fun build(sources: List<SourceDoc>, question: String, maxChars: Int): BuiltContext {
        val full = render(sources) { _, _ -> true }
        if (full.length <= maxChars) return BuiltContext(full, complete = true)

        val stems = SearchText.stems(question)
        data class Scored(val doc: Int, val line: Int, val score: Double)
        val scored = sources.flatMapIndexed { d, doc ->
            doc.lines.mapIndexed { l, line ->
                val words = SearchText.words(line.text)
                val hits = stems.count { stem -> words.any { it.startsWith(stem) } }
                // Earlier lines win ties, which keeps introductions when nothing matches.
                Scored(d, l, hits.toDouble())
            }
        }.sortedByDescending { it.score }

        val keep = HashSet<Pair<Int, Int>>()
        var used = sources.sumOf { it.title.length + 8 }
        fun tryAdd(d: Int, l: Int) {
            val line = sources[d].lines.getOrNull(l) ?: return
            if (d to l in keep) return
            val cost = line.tag.length + line.prefix.length + line.text.length + 10
            if (used + cost > maxChars) return
            used += cost
            keep += d to l
        }
        for (s in scored) {
            if (used >= maxChars) break
            tryAdd(s.doc, s.line)
            if (s.score > 0) for (n in 1..NEIGHBOURS) {
                tryAdd(s.doc, s.line - n)
                tryAdd(s.doc, s.line + n)
            }
        }
        return BuiltContext(render(sources) { d, l -> d to l in keep }, complete = false)
    }

    private fun render(sources: List<SourceDoc>, include: (Int, Int) -> Boolean): String = buildString {
        sources.forEachIndexed { d, doc ->
            if (doc.lines.indices.none { include(d, it) }) return@forEachIndexed
            append("## ").append(doc.title).append('\n')
            var gap = false
            doc.lines.forEachIndexed { l, line ->
                if (include(d, l)) {
                    if (gap) append("…\n")
                    append('[').append(line.tag).append("] ").append(line.prefix).append(line.text).append('\n')
                    gap = false
                } else {
                    gap = true
                }
            }
            append('\n')
        }
    }
}
