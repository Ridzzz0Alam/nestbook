package com.binarynest.nestnotebook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLogicTest {
    private fun words(vararg items: Triple<String, Long, String>): ScribeResult {
        val out = mutableListOf<ScribeWord>()
        items.forEachIndexed { i, (text, at, who) ->
            if (i > 0) out += ScribeWord(" ", null, null, who, true)
            out += ScribeWord(text, at, at + 200, who, false)
        }
        return ScribeResult("en", "", out)
    }

    @Test fun splitsOnSpeakerAndPause() {
        val s = SegmentBuilder.build(words(Triple("Hello", 0, "a"), Triple("there", 300, "a"), Triple("Hi", 600, "b"), Triple("Later", 9000, "b")))
        assertEquals(listOf("Hello there", "Hi", "Later"), s.map { it.text })
        assertEquals(listOf("a", "b", "b"), s.map { it.speaker })
        assertEquals(listOf(0L, 600L, 9000L), s.map { it.startMs })
        assertEquals(500L, s[0].endMs)
    }

    @Test fun longSpeechIsSplitAtSentencesAndNothingIsLost() {
        val source = List(3000) { i -> Triple(if (i % 12 == 11) "vége." else "szó$i", i * 300L, "a") }
        val s = SegmentBuilder.build(words(*source.toTypedArray()))
        assertEquals(source.joinToString(" ") { it.first }, s.joinToString(" ") { it.text })
        assertTrue(s.all { it.text.length < 700 })
        assertTrue(s.dropLast(1).all { it.text.endsWith(".") })
        assertEquals(s.indices.toList(), s.map { it.idx })
    }

    @Test fun tappingAWordFindsItsTime() {
        val s = SegmentBuilder.build(words(Triple("The", 1000, "a"), Triple("quick", 1300, "a"), Triple("fox", 1700, "a"))).single()
        assertEquals(1000L, WordIndex.startMsAt(s.words, 0))
        assertEquals(1300L, WordIndex.startMsAt(s.words, s.text.indexOf("uick")))
        assertEquals(1700L, WordIndex.startMsAt(s.words, 999))
        assertNull(WordIndex.startMsAt("", 3))
        assertEquals("The", WordIndex.wordRangeAt(s.words, s.text, 1000L)?.let { s.text.substring(it) })
        assertEquals("quick", WordIndex.wordRangeAt(s.words, s.text, 1450L)?.let { s.text.substring(it) })
        assertEquals("fox", WordIndex.wordRangeAt(s.words, s.text, 1850L)?.let { s.text.substring(it) })
        assertNull(WordIndex.wordRangeAt(s.words, s.text, 500L))
    }

    @Test fun textWithoutWordTimingIsKept() {
        assertEquals("Only text", SegmentBuilder.build(ScribeResult(null, " Only text ", emptyList())).single().text)
        assertTrue(SegmentBuilder.build(ScribeResult(null, "", emptyList())).isEmpty())
    }

    @Test fun keytermsFollowScribeLimits() {
        val raw = "szórás, [variancia]\n  p  érték ; szórás\none two three four five six\n" + "x".repeat(60)
        assertEquals(listOf("szórás", "variancia", "p érték"), Keyterms.clean(raw))
        assertTrue(Keyterms.clean("").isEmpty())
    }

    @Test fun readsCitations() {
        assertEquals(
            setOf(SourceRef.InRecording(12, 3), SourceRef.InRecording(12, 9), SourceRef.InNote(5), SourceRef.InRecording(1, 2)),
            Citations.all("A [r12-3]. B [r12-9, n5] C [r1-2-4] D [r1-2-r1-4]"),
        )
        assertTrue(Citations.all("[1] [link](x) [r12] [n] r1-2").isEmpty())
    }

    @Test fun parsesNotes() {
        val blocks = MarkdownLite.parse("## Fő pontok\nElső *sor*\nmásodik\n\n- **Szórás**: a `x` mérték [r1-2]\n  - belső\n1. egy\n2) kettő")
        assertEquals(listOf("HEADING", "PARAGRAPH", "LIST_ITEM", "LIST_ITEM", "LIST_ITEM", "LIST_ITEM"), blocks.map { it.kind.name })
        assertEquals(Inline.Plain("sor", italic = true), blocks[1].inlines[1])
        assertEquals(Inline.Plain("Szórás", bold = true), blocks[2].inlines[0])
        assertEquals(Inline.Cite(listOf(SourceRef.InRecording(1, 2))), blocks[2].inlines.last())
        assertEquals(1, blocks[3].level)
        assertEquals(listOf("1.", "2."), blocks.takeLast(2).map { it.marker })
        assertEquals(listOf(Inline.Plain("2 * 3 * 4 = 24")), MarkdownLite.parse("2 * 3 * 4 = 24").single().inlines)
    }

    private fun doc(id: Long, vararg lines: String) =
        SourceDoc("T$id", lines.mapIndexed { i, t -> SourceLine("r$id-$i", "", t) })

    @Test fun shortSourcesAreSentWhole() {
        val c = ContextBuilder.build(listOf(doc(1, "alpha", "beta")), "x", 1000)
        assertTrue(c.complete)
        assertEquals("## T1\n[r1-0] alpha\n[r1-1] beta\n\n", c.text)
    }

    @Test fun longSourcesKeepWhatMatchesTheQuestion() {
        val lines = Array(500) { "töltelék mondat száma $it ami nem érdekes" }
        lines[321] = "A valószínűségszámítás alapja a mérték."
        val c = ContextBuilder.build(listOf(doc(1, *lines), doc(2, *Array(500) { "other filler $it" })), "Mi a valoszinusegszamitasnak az alapja?", 3000)
        assertFalse(c.complete)
        assertTrue(c.text.length <= 3000)
        assertTrue(c.text.contains("[r1-321]") && c.text.contains("[r1-320]") && c.text.contains("[r1-323]"))
        val order = Regex("""\[r1-(\d+)]""").findAll(c.text).map { it.groupValues[1].toInt() }.toList()
        assertEquals(order.sorted(), order)
    }

    @Test fun searchIgnoresAccentsAndOperators() {
        assertEquals("valoszinuseg* es* or*", SearchText.ftsQuery("Valószínűség \"és\" OR *"))
        assertNull(SearchText.ftsQuery(" \"*- "))
        assertEquals(listOf("গণিত", "ক্লাস"), SearchText.words("গণিত, ক্লাস"))
    }

    @Test fun formats() {
        assertEquals("00:05", formatTime(5999))
        assertEquals("1:30:07", formatTime(5_407_000))
        assertEquals("Speaker 1", speakerLabel("speaker_0", emptyMap()))
        assertEquals("Dr. Kiss", speakerLabel("speaker_0", mapOf("speaker_0" to "Dr. Kiss")))
        assertEquals("Statisztika 3. óra", Export.fileName("Statisztika: 3. óra?"))
        assertEquals("export", Export.fileName("///"))
        assertEquals("X (01:00).", Export.readableCitations("X [r1-2].") { "01:00" })
        assertEquals("X .", Export.readableCitations("X [r1-2].") { null })
    }

    @Test fun promptCarriesRulesAndSources() {
        val nb = Notebook(1, "Stat", "hu", "", "Be brief", 0)
        val p = Prompts.system(nb, BuiltContext("[r1-0] x", complete = false))
        assertTrue(p.contains("Hungarian") && p.contains("Be brief") && p.contains("excerpts") && p.endsWith("[r1-0] x"))
    }

    @Test
    fun roughDurations() = assertEquals(
        listOf("0 sec", "28 sec", "1 min", "24 min", "1 hr", "1 hr 30 min"),
        listOf(0L, 28_900, 60_000, 1_430_000, 3_590_000, 5_400_000).map(::roughDuration),
    )

    @Test
    fun searchMarksWholeWordsWithoutAccents() {
        val text = "Az előadás és az Eloadasok, de nem a tanelőadás."
        assertEquals(listOf("előadás", "Eloadasok"), SearchText.matches(text, "eloadas").map { text.substring(it) })
        assertEquals(emptyList<IntRange>(), SearchText.matches(text, " "))
    }

    @Test
    fun excerptStartsNearTheFirstMatch() {
        val text = "word ".repeat(40) + "exam tomorrow"
        val excerpt = SearchText.excerpt(text, "exam")
        assertEquals(true, excerpt.startsWith("…word") && excerpt.endsWith("exam tomorrow") && excerpt.length < 80)
        assertEquals("the exam", SearchText.excerpt("the exam", "exam"))
        assertEquals("…exam", SearchText.excerpt("x".repeat(100) + " exam", "exam"))
    }

    @Test
    fun previewOfANoteHasNoSymbols() {
        val note = "## Overview\nA test helps you **decide** [r1-0].\n\n### Why?\n- It is *not* `chance` [r1-4, n2]\n2. Larger sample"
        assertEquals("Overview: A test helps you decide. Why? • It is not chance 2. Larger sample", MarkdownLite.plain(note))
        assertEquals("2 * 3 = 6 and [see page 4]", MarkdownLite.plain("2 * 3 = 6\nand [see page 4]"))
        assertEquals("", MarkdownLite.plain(" \n"))
        val late = SearchText.excerpt(MarkdownLite.plain("# Notes\n" + "- filler text\n".repeat(60) + "- the **exam** [r1-2]"), "exam")
        assertEquals(true, late.startsWith("…") && late.endsWith("• the exam") && late.length < 80)
    }
}
