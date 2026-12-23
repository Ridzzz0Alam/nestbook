package com.binarynest.nestnotebook.core

data class ActionItem(val text: String, val source: SourceRef.InRecording?)

/** Asks the AI for tasks as a plain list and reads the answer back. */
object ActionItems {
    const val NONE = "NONE"
    private val bullet = Regex("""^\s*(?:[-*•]|\d{1,3}[.)])\s+(?:\[[ xX]?]\s+)?(.+)$""")

    fun request(notebook: Notebook): String {
        val language = Languages.nameOf(notebook.language) ?: "the main language of the sources"
        return "List every task, assignment or follow-up that someone agreed or was told to do. " +
            "Write one per line, starting with \"- \", as a short instruction with who is responsible and the deadline if they were said, " +
            "and end each line with the tag of the source line it comes from. " +
            "No headings, no introduction and nothing after the list. " +
            "Leave out general advice and things already done. If there are no tasks, answer only $NONE.\n\nWrite in $language."
    }

    /** Lines that aren't list items, such as an introduction, are skipped. */
    fun parse(answer: String): List<ActionItem> = answer.lines().mapNotNull { line ->
        val content = bullet.find(line)?.groupValues?.get(1) ?: return@mapNotNull null
        val source = Citations.all(content).filterIsInstance<SourceRef.InRecording>().firstOrNull()
        val text = Citations.group.replace(content, "").replace("**", "").replace(Regex("""\s+"""), " ")
            .replace(Regex(""" ([.,;])"""), "$1").trim()
        if (text.isEmpty() || text == NONE) null else ActionItem(text, source)
    }.distinctBy { it.text.lowercase() }

    fun saysNone(answer: String): Boolean = answer.trim().trim('.', '*', '-', ' ').equals(NONE, ignoreCase = true)
}
