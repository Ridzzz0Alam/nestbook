package com.binarynest.nestnotebook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionItemsTest {
    @Test
    fun readsTasksWithTheirSource() {
        val answer = """
            Here are the tasks:
            - Send the slides to **Anna** by Friday [r12-34].
            * [ ] Book a room [n3, r12-40, r12-41]
            2. Read chapter 4
            - book a room [r12-50]
        """.trimIndent()
        assertEquals(
            listOf(
                ActionItem("Send the slides to Anna by Friday.", SourceRef.InRecording(12, 34)),
                ActionItem("Book a room", SourceRef.InRecording(12, 40)),
                ActionItem("Read chapter 4", null),
            ),
            ActionItems.parse(answer),
        )
    }

    @Test
    fun recognisesNoTasks() {
        for (none in listOf("NONE", "none.", "- NONE", "**NONE**")) {
            assertTrue(none, ActionItems.saysNone(none))
            assertEquals(none, emptyList<ActionItem>(), ActionItems.parse(none.uppercase()))
        }
        assertFalse(ActionItems.saysNone("I can't help with that."))
    }

    private fun segment(idx: Int, startMs: Long) = Segment(idx, "speaker_0", startMs, startMs + 900, "Text $idx", "")

    @Test
    fun marksFollowTheirTimeIntoANewTranscript() {
        val new = listOf(segment(0, 500), segment(1, 4_000), segment(2, 9_000))
        assertEquals(0, paragraphAt(new, 0))
        assertEquals(1, paragraphAt(new, 8_999))
        assertEquals(2, paragraphAt(new, 60_000))
        assertEquals(null, paragraphAt(emptyList(), 5))
    }

    @Test
    fun exportsHighlightsCommentsAndTasks() {
        val segments = listOf(segment(0, 0), segment(1, 5_000))
        val marks = mapOf(1 to SegmentAnnotation(1, true, "Ask\nabout this"))
        val all = Export.transcript("T", segments, emptyMap(), marks)
        assertTrue(all.contains("Text 0"))
        val marked = Export.transcript("T", segments, emptyMap(), marks, onlyMarked = true)
        assertEquals("# T\n\n**00:05 · Speaker 1 · ★ Highlighted**  \nText 1\n\n> Comment: Ask\n> about this\n\n", marked)
        val task = Task(1, 1, "Read", true, 0, TaskSource(1, 1, 5_000, "T"))
        assertEquals("## Tasks\n\n- [x] Read (T, 00:05)\n\n", Export.tasks(listOf(task)))
    }
}
