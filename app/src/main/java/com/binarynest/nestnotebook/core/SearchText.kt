package com.binarynest.nestnotebook.core

import java.text.Normalizer
import java.util.Locale

object SearchText {
    private val latinAccents = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val separators = Regex("""[^\p{L}\p{M}\p{N}]+""")

    /** Lower case without Latin accents, so "Valószínűség" and "valoszinuseg" are equal. */
    fun fold(text: String): String = Normalizer
        .normalize(Normalizer.normalize(text, Normalizer.Form.NFD).replace(latinAccents, ""), Normalizer.Form.NFC)
        .lowercase(Locale.ROOT)

    fun words(text: String): List<String> = fold(text).split(separators).filter { it.isNotEmpty() }

    private val word = Regex("""[\p{L}\p{M}\p{N}]+""")

    /** The words in [text] that [query] finds, for marking them. */
    fun matches(text: String, query: String): List<IntRange> {
        val wanted = words(query)
        return word.findAll(text).filter { w -> fold(w.value).let { found -> wanted.any(found::startsWith) } }.map { it.range }.toList()
    }

    /** Leaves out the beginning of a long text when the first match comes late. */
    fun excerpt(text: String, query: String, lead: Int = 60): String {
        val first = matches(text, query).firstOrNull()?.first ?: return text
        if (first <= lead) return text
        return "…" + text.substring(text.indexOf(' ', first - lead).takeIf { it in 0 until first }?.plus(1) ?: first)
    }

    /** An SQLite FTS4 MATCH expression: every word must appear, as a prefix. Null for no usable words. */
    fun ftsQuery(input: String): String? =
        words(input).takeIf { it.isNotEmpty() }?.joinToString(" ") { "$it*" }

    /**
     * Rough stems for relevance ranking. Hungarian and German put endings on words, so only the first
     * two thirds of a longer word has to match.
     */
    fun stems(text: String): Set<String> =
        words(text).filter { it.length >= 3 }.map { if (it.length <= 4) it else it.take(maxOf(4, it.length * 2 / 3)) }.toSet()
}
