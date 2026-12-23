package com.binarynest.nestnotebook.core

sealed interface Inline {
    data class Plain(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false) : Inline
    data class Cite(val refs: List<SourceRef>) : Inline
}

data class MdBlock(val kind: Kind, val inlines: List<Inline>, val level: Int = 0, val marker: String = "") {
    enum class Kind { PARAGRAPH, HEADING, LIST_ITEM }
}

/** The small part of Markdown that models use for notes, plus this app's citations. */
object MarkdownLite {
    private val heading = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
    private val bullet = Regex("""^(\s*)[-*•]\s+(.+)$""")
    private val numbered = Regex("""^(\s*)(\d{1,3})[.)]\s+(.+)$""")
    private val style = Regex("""\*\*(.+?)\*\*|(?<![*\w])\*([^*\s](?:[^*]*[^*\s])?)\*(?!\w)|`([^`]+)`""")

    fun parse(text: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val paragraph = mutableListOf<String>()
        fun flush() {
            if (paragraph.isNotEmpty()) blocks += MdBlock(MdBlock.Kind.PARAGRAPH, inlines(paragraph.joinToString("\n")))
            paragraph.clear()
        }
        for (line in text.lines()) {
            val h = heading.matchEntire(line)
            val b = bullet.matchEntire(line)
            val n = numbered.matchEntire(line)
            when {
                line.isBlank() -> flush()
                h != null -> {
                    flush()
                    blocks += MdBlock(MdBlock.Kind.HEADING, inlines(h.groupValues[2]), h.groupValues[1].length)
                }
                b != null -> {
                    flush()
                    blocks += MdBlock(MdBlock.Kind.LIST_ITEM, inlines(b.groupValues[2]), indent(b.groupValues[1]), "•")
                }
                n != null -> {
                    flush()
                    blocks += MdBlock(MdBlock.Kind.LIST_ITEM, inlines(n.groupValues[3]), indent(n.groupValues[1]), n.groupValues[2] + ".")
                }
                else -> paragraph += line.trimEnd()
            }
        }
        flush()
        return blocks
    }

    private val spaces = Regex("""\s+""")
    private val gapBeforeMark = Regex(""" +([.,;:!?])""")

    /** The words of a note on one line, without symbols and citations, for a preview. */
    fun plain(text: String): String = parse(text).joinToString(" ") { block ->
        val words = block.inlines.joinToString("") { if (it is Inline.Plain) it.text else " " }
            .replace(spaces, " ").replace(gapBeforeMark, "$1").trim()
        when {
            block.kind == MdBlock.Kind.HEADING && words.lastOrNull()?.isLetterOrDigit() == true -> "$words:"
            block.kind == MdBlock.Kind.LIST_ITEM -> "${block.marker} $words"
            else -> words
        }
    }.trim()

    private fun indent(spaces: String) = (spaces.replace("\t", "  ").length / 2).coerceAtMost(3)

    private fun inlines(text: String): List<Inline> {
        val out = mutableListOf<Inline>()
        var pos = 0
        for (m in Citations.group.findAll(text)) {
            styled(text.substring(pos, m.range.first), out)
            out += Inline.Cite(Citations.refs(m.value))
            pos = m.range.last + 1
        }
        styled(text.substring(pos), out)
        return out
    }

    private fun styled(text: String, out: MutableList<Inline>) {
        var pos = 0
        for (m in style.findAll(text)) {
            if (m.range.first > pos) out += Inline.Plain(text.substring(pos, m.range.first))
            val (b, i, c) = m.destructured
            out += when {
                b.isNotEmpty() -> Inline.Plain(b, bold = true)
                i.isNotEmpty() -> Inline.Plain(i, italic = true)
                else -> Inline.Plain(c, code = true)
            }
            pos = m.range.last + 1
        }
        if (pos < text.length) out += Inline.Plain(text.substring(pos))
    }
}
