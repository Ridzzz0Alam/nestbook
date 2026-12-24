package com.binarynest.nestnotebook.core

/** A moment at which the person pressed "I'm lost". */
data class Mark(
    val id: Long,
    val recordingId: Long,
    /** On the recording's own clock, which stands still during pauses. */
    val atMs: Long,
    /** Markdown with citations; empty until the AI has explained it. */
    val explanation: String,
    val resolved: Boolean,
)

/** Asks the AI to explain the marked moments of one lecture and reads the answer back. */
object Confusion {
    /** Presses closer together than this are the same moment. */
    const val SAME_MOMENT_MS = 15_000L

    /** The explanation of this many moments still fits in one answer. */
    const val MOST_AT_ONCE = 20

    /** A guess at the length of one explanation in tokens, for the estimate before sending. */
    const val OUTPUT_GUESS = 350L

    private const val BEFORE_MS = 2 * 60_000L
    private const val AFTER_MS = 20_000L

    fun waiting(marks: List<Mark>): List<Mark> = marks.filter { !it.resolved && it.explanation.isEmpty() }.sortedBy { it.atMs }

    /** What was said around the marks. Each paragraph is there once, also when marks are close together. */
    fun passages(segments: List<Segment>, marks: List<Mark>): List<Segment> {
        // The nearest paragraph always counts, for a mark in a long silence or after the last word.
        val nearest = marks.mapNotNull { paragraphAt(segments, it.atMs) }.toSet()
        return segments.filter { s ->
            s.idx in nearest || marks.any { s.endMs >= it.atMs - BEFORE_MS && s.startMs <= it.atMs + AFTER_MS }
        }
    }

    /** The first marks whose passages fit in [maxChars] together, with those passages as sources. */
    fun choose(
        recording: Recording,
        segments: List<Segment>,
        names: Map<String, String>,
        summary: Note?,
        marks: List<Mark>,
        maxChars: Int,
    ): Pair<List<Mark>, BuiltContext>? {
        val lecture = { chosen: List<Mark> -> SourceDoc.of(recording, passages(segments, chosen), names) }
        for (n in marks.size.coerceAtMost(MOST_AT_ONCE) downTo 1) {
            val chosen = marks.take(n)
            for (sources in listOf(listOfNotNull(lecture(chosen), summary?.let(SourceDoc::of)), listOf(lecture(chosen))).distinct()) {
                val context = ContextBuilder.build(sources, "", maxChars)
                if (context.complete) return chosen to context
            }
        }
        return null
    }

    fun request(notebook: Notebook, recording: Recording, segments: List<Segment>, marks: List<Mark>): String = buildString {
        append("The student pressed \"I'm lost\" at the moments below. For each moment, write:\n")
        append("MOMENT <number>\n")
        append("- What was being explained, in one sentence.\n")
        append("- A simpler explanation in at most 120 words, with one everyday example.\n")
        append("- What to know first, if the lecturer assumed it.\n")
        append("Cite the source lines. If you add something the lecturer did not say, start that sentence with \"$NOT_SAID\".\n\n")
        append("The moments:\n")
        marks.forEachIndexed { i, mark ->
            append(i + 1).append(". At ").append(formatTime(mark.atMs))
            paragraphAt(segments, mark.atMs)?.let { append(", around [r").append(recording.id).append('-').append(it).append(']') }
            append('\n')
        }
        append("\nWrite in ").append(Languages.nameOf(notebook.language) ?: "the main language of the sources")
        append(", but keep the word MOMENT as it is. Nothing before the first moment or after the last one.")
    }

    const val NOT_SAID = "Not from the lecture:"

    private val heading = Regex("""^[\s#*_>-]*MOMENT\s+#?(\d{1,3})\b(.*)$""", RegexOption.IGNORE_CASE)

    /** The explanations by their position in the request. Moments that the answer leaves out are missing here too. */
    fun parse(answer: String, count: Int): Map<Int, String> {
        val found = mutableMapOf<Int, StringBuilder>()
        var current: StringBuilder? = null
        for (line in answer.lines()) {
            val match = heading.find(line)
            if (match == null) {
                current?.append(line)?.append('\n')
                continue
            }
            val index = match.groupValues[1].toInt() - 1
            // A number that wasn't asked about, or one that comes twice, is not shown under another moment.
            current = if (index in 0 until count && index !in found) StringBuilder().also { found[index] = it } else null
            // After the number is often only a time, but some models start the explanation there.
            val rest = match.groupValues[2].trimStart(' ', '*', '_', ':', '.', '-', '–', '—').trimEnd(' ', '*', '_')
            if (rest.any { it.isLetter() }) current?.append(rest)?.append("\n\n")
        }
        val read = found.mapValues { it.value.trim().toString() }.filterValues { it.isNotEmpty() }
        // Nothing to mix up when only one moment was asked about.
        return if (found.isEmpty() && count == 1 && answer.isNotBlank()) mapOf(0 to answer.trim()) else read
    }
}
