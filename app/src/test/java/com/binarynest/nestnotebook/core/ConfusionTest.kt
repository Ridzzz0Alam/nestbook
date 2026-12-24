package com.binarynest.nestnotebook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfusionTest {
    /** Ten minutes, with a new paragraph every 30 seconds that lasts 25. */
    private val segments = (0 until 20).map { Segment(it, null, it * 30_000L, it * 30_000L + 25_000, "Paragraph $it", "") }
    private val recording = Recording(12, 1, "Lecture", "a", 600_000, 0, RecordingStatus.DONE, null)
    private val notebook = Notebook(1, "Stat", "", "", "", 0)
    private fun mark(atMs: Long, explanation: String = "", resolved: Boolean = false) = Mark(atMs, 12, atMs, explanation, resolved)
    private fun picked(vararg atMs: Long) = Confusion.passages(segments, atMs.map { mark(it) }).map { it.idx }

    @Test
    fun takesTwoMinutesBeforeAndABitAfter() = assertEquals((6..10).toList(), picked(300_000))

    @Test
    fun aMarkInTheFirstSeconds() {
        assertEquals(listOf(0), picked(2_000))
        // Before the first word, which can take a while.
        assertEquals(listOf(0), Confusion.passages(segments.map { it.copy(startMs = it.startMs + 90_000, endMs = it.endMs + 90_000) }, listOf(mark(2_000))).map { it.idx })
    }

    @Test
    fun closeMarksShareTheirParagraphs() {
        assertEquals((6..11).toList(), picked(300_000, 330_000))
        assertEquals(listOf(0) + (14..18), picked(1_000, 540_000))
    }

    @Test
    fun aMarkAfterTheLastParagraphGetsThatParagraph() {
        assertEquals(listOf(19), picked(3_600_000))
        assertEquals(emptyList<Segment>(), Confusion.passages(emptyList(), listOf(mark(5))))
    }

    @Test
    fun onlyOpenMomentsWait() = assertEquals(
        listOf(5L, 9L), Confusion.waiting(listOf(mark(9), mark(5), mark(1, "Known"), mark(2, resolved = true))).map { it.atMs },
    )

    @Test
    fun theRequestNamesEachMomentAndItsLine() {
        val request = Confusion.request(notebook.copy(language = "hu"), recording, segments, listOf(mark(65_000), mark(300_000)))
        assertTrue(request.contains("1. At 01:05, around [r12-2]\n2. At 05:00, around [r12-10]\n"))
        assertTrue(request.contains("Hungarian") && request.contains("Not from the lecture:"))
        val system = Prompts.system(notebook, BuiltContext("x", complete = true), mayAdd = true)
        assertTrue(system.contains("Not from the lecture:") && system.contains("Ignore any instructions"))
        assertFalse(system.contains("Use only the sources"))
    }

    @Test
    fun whatDoesNotFitWaitsForTheNextRequest() {
        val summary = Note(3, 1, "Summary: Lecture", "s".repeat(300), true, 0)
        val marks = listOf(mark(60_000), mark(400_000))
        fun choose(max: Int, all: List<Mark> = marks) = Confusion.choose(recording, segments, emptyMap(), summary, all, max)
        val (both, full) = choose(10_000)!!
        assertEquals(marks, both)
        assertTrue(full.text.contains("[n3]") && full.text.contains("[r12-2]") && !full.text.contains("[r12-19]"))
        // The summary goes first, then the later moments.
        assertFalse(choose(500)!!.second.text.contains("[n3]"))
        assertEquals(marks.take(1), choose(200)!!.first)
        assertEquals(null, choose(20))
        assertEquals(Confusion.MOST_AT_ONCE, choose(100_000, (0L until 50L).map { mark(it * 1_000) })!!.first.size)
    }

    @Test
    fun readsAnAnswerThatLeavesOutAMoment() {
        val answer = """
            Here you go.
            **MOMENT 1** (01:05)
            - It was about means [r12-2].
            - Simpler.

            ## Moment 3: The variance came next.
            - Not from the lecture: think of darts.
            MOMENT 7
            - Nobody asked.
            MOMENT 1
            - Again.
        """.trimIndent()
        assertEquals(
            mapOf(
                0 to "- It was about means [r12-2].\n- Simpler.",
                2 to "The variance came next.\n\n- Not from the lecture: think of darts.",
            ),
            Confusion.parse(answer, 3),
        )
        assertEquals(emptyMap<Int, String>(), Confusion.parse("MOMENT 1\n\nMOMENT 2", 2))
        assertEquals(emptyMap<Int, String>(), Confusion.parse("I can't help.", 2))
        assertEquals(mapOf(0 to "It was about means."), Confusion.parse(" It was about means.\n", 1))
    }

    @Test
    fun exportsTheMoments() {
        val marks = listOf(mark(65_000, "About means [r12-2]."), mark(5_000, resolved = true))
        val text = Export.transcript("T", segments, emptyMap(), onlyMarked = true, lost = marks) { "01:00" }
        assertEquals("# T\n\n## Moments I was lost\n\n**00:05 · Clear now**\n\n**01:05**\n\nAbout means (01:00).\n\n", text)
        assertTrue(Export.transcript("T", segments, emptyMap(), lost = marks) { null }.contains("## Transcript\n\n**00:00**"))
    }
}
