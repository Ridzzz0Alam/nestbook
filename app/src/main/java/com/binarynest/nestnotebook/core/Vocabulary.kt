package com.binarynest.nestnotebook.core

/** Something the transcript got wrong, and what the person made of it. */
data class Correction(val wrong: String, val right: String)

/** Another place with the same mistake. [range] is where it stands in [text], the paragraph as it was when it was found. */
data class MistakePlace(val segmentIdx: Int, val startMs: Long, val text: String, val range: IntRange, val replacement: String)

/** Learns terms from the corrections a person makes in a transcript. */
object Vocabulary {
    private const val LETTER = """\p{L}\p{M}\p{N}"""
    private val word = Regex("""[$LETTER]+(?:['’-][$LETTER]+)*""")
    private const val SHORT = 4

    private class Token(val text: String, val range: IntRange)

    private fun tokens(text: String) = word.findAll(text).map { Token(it.value, it.range) }.toList()

    /** The terms in [new] that replaced something in [old]. Empty when the paragraph was rewritten rather than corrected. */
    fun corrections(old: String, new: String): List<Correction> {
        val before = tokens(old)
        val after = tokens(new)
        val found = mutableListOf<Correction>()
        var changed = 0
        for ((gone, come) in differences(before.map { it.text }, after.map { it.text })) {
            changed += maxOf(gone.count(), come.count())
            if (gone.isEmpty() || come.isEmpty()) continue
            val whole = correction(old, before.slice(gone), new, after.slice(come))
            if (whole != null) {
                found += whole
            } else if (gone.count() == come.count()) {
                // Punctuation stands between these words, so they are not one term.
                gone.zip(come).mapNotNullTo(found) { (g, c) -> correction(old, listOf(before[g]), new, listOf(after[c])) }
            }
        }
        if (changed * 2 > maxOf(before.size, after.size)) return emptyList()
        return found.filter { isTerm(it) }.distinct()
    }

    /** The corrections whose term is not in [existing], a notebook's list, yet. */
    fun suggest(old: String, new: String, existing: String): List<Correction> {
        val known = Keyterms.clean(existing).toSet()
        return corrections(old, new).filter { it.right !in known }.distinctBy { it.right }
    }

    /** [existing] with [term] on a line of its own, unless it is there already. */
    fun add(existing: String, term: String): String =
        if (term in Keyterms.clean(existing)) existing else (existing.trimEnd() + "\n" + term).trim()

    /** Everywhere the same mistakes stand as whole words. A place that is already right is left out. */
    fun places(segments: List<Segment>, corrections: List<Correction>): List<MistakePlace> {
        val patterns = corrections.map { it to whole(it.wrong) }
        return segments.flatMap { s ->
            val taken = mutableListOf<IntRange>()
            for ((correction, pattern) in patterns) {
                val right = whole(correction.right).findAll(s.text).filter { it.value == correction.right }.map { it.range }.toList()
                for (match in pattern.findAll(s.text)) {
                    if (right.none { it.overlaps(match.range) } && taken.none { it.overlaps(match.range) }) taken += match.range
                }
            }
            taken.sortedBy { it.first }.map { range ->
                val wrong = s.text.substring(range)
                val correction = patterns.first { (_, p) -> p.matches(wrong) }.first
                MistakePlace(s.idx, s.startMs, s.text, range, likeIn(wrong, correction))
            }
        }
    }

    /** The paragraph of [places], which all belong to it, with every one of them corrected. */
    fun apply(places: List<MistakePlace>): String =
        places.sortedByDescending { it.range.first }.fold(places.first().text) { text, p -> text.replaceRange(p.range, p.replacement) }

    /** At the start of a sentence an ordinary word keeps its capital letter. */
    private fun likeIn(found: String, correction: Correction): String =
        if (found.first().isUpperCase() && correction.wrong.first().isLowerCase() && correction.right.first().isLowerCase()) {
            correction.right.replaceFirstChar { it.uppercaseChar() }
        } else {
            correction.right
        }

    private fun IntRange.overlaps(other: IntRange) = first <= other.last && other.first <= last

    private fun whole(term: String) = Regex(
        "(?<![$LETTER])" + term.split(' ').joinToString("""\s+""") { Regex.escape(it) } + "(?![$LETTER])", RegexOption.IGNORE_CASE,
    )

    /** Null when the words don't follow each other with only spaces between them, or are too many for one term. */
    private fun correction(old: String, gone: List<Token>, new: String, come: List<Token>): Correction? {
        val wrong = joined(old, gone) ?: return null
        val right = joined(new, come) ?: return null
        if (Keyterms.clean(right) != listOf(right)) return null
        // A capital at the start of a sentence is grammar, and a lost capital is no term.
        val onlyCapitals = wrong.equals(right, ignoreCase = true)
        if (onlyCapitals && (right == right.lowercase() || startsSentence(new, come.first().range.first) && right.drop(1) == wrong.drop(1))) return null
        return Correction(wrong, right)
    }

    private fun joined(text: String, words: List<Token>): String? {
        val gaps = words.zipWithNext { a, b -> text.substring(a.range.last + 1, b.range.first) }
        return if (gaps.all { it.isBlank() }) words.joinToString(" ") { it.text } else null
    }

    private fun startsSentence(text: String, at: Int): Boolean =
        text.substring(0, at).trimEnd { !it.isLetterOrDigit() && it !in ".!?…" }.let { it.isEmpty() || !it.last().isLetterOrDigit() }

    /** Numbers and small words such as "is" are corrected often, but no help for the next lecture. */
    private fun isTerm(c: Correction) = c.right.split(' ').any { w ->
        w.any { it.isLetter() } && (w.length >= SHORT || w != w.lowercase())
    }

    /** What differs between two lists of words: the positions that went and the ones that came in their place. */
    private fun differences(old: List<String>, new: List<String>): List<Pair<IntRange, IntRange>> {
        val start = old.zip(new).takeWhile { (a, b) -> a == b }.size
        val end = old.drop(start).asReversed().zip(new.drop(start).asReversed()).takeWhile { (a, b) -> a == b }.size
        val rows = old.size - start - end
        val columns = new.size - start - end
        // Far more than a correction, and the table below would get large.
        if (rows.toLong() * columns > 1_000_000) return listOf(start until start + rows to (start until start + columns))
        // The length of the longest common part of what is left from each pair of positions.
        val common = Array(rows + 1) { IntArray(columns + 1) }
        for (i in rows - 1 downTo 0) for (j in columns - 1 downTo 0) {
            common[i][j] = if (old[start + i] == new[start + j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
        }
        val found = mutableListOf<Pair<IntRange, IntRange>>()
        var i = 0
        var j = 0
        while (i < rows || j < columns) {
            val fromI = i
            val fromJ = j
            while (i < rows && j < columns && old[start + i] != new[start + j] || (i < rows) != (j < columns)) {
                if (j >= columns || i < rows && common[i + 1][j] >= common[i][j + 1]) i++ else j++
            }
            if (i > fromI || j > fromJ) found += (start + fromI until start + i) to (start + fromJ until start + j)
            while (i < rows && j < columns && old[start + i] == new[start + j]) {
                i++
                j++
            }
        }
        return found
    }
}
