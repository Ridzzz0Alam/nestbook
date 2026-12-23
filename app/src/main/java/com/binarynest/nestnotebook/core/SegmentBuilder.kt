package com.binarynest.nestnotebook.core

/** Turns Scribe's word list into readable paragraphs that keep word-level timing. */
/** The paragraph in [segments] being spoken at [ms]; carries marks over to a new transcript of the same sound. */
fun paragraphAt(segments: List<Segment>, ms: Long): Int? =
    (segments.lastOrNull { it.startMs <= ms } ?: segments.firstOrNull())?.idx

object SegmentBuilder {
    private const val PAUSE_MS = 1500L
    private const val SOFT_LIMIT = 240
    private const val HARD_LIMIT = 600
    // Latin, Arabic question mark, Bangla/Hindi danda, CJK full stop.
    private const val SENTENCE_END = ".!?…؟।。"

    fun build(result: ScribeResult): List<Segment> {
        val out = mutableListOf<Segment>()
        val text = StringBuilder()
        val index = mutableListOf<Pair<Int, Long>>()
        var speaker: String? = null
        var start = 0L
        var end = 0L

        fun flush() {
            val trimmed = text.toString().trimEnd()
            if (trimmed.isNotEmpty()) {
                out += Segment(out.size, speaker, start, end, trimmed, WordIndex.encode(index))
            }
            text.clear()
            index.clear()
        }

        for (word in result.words) {
            if (word.isSpacing) {
                if (text.isNotEmpty()) text.append(' ')
                continue
            }
            if (word.text.isBlank()) continue
            val wordStart = word.startMs ?: end
            if (text.isNotEmpty()) {
                val sentenceEnded = text.trimEnd().last() in SENTENCE_END
                val newSpeaker = word.speaker != null && word.speaker != speaker
                val longPause = wordStart - end > PAUSE_MS
                if (newSpeaker || longPause || text.length > HARD_LIMIT || (sentenceEnded && text.length > SOFT_LIMIT)) {
                    flush()
                }
            }
            if (text.isEmpty()) {
                speaker = word.speaker ?: speaker
                start = wordStart
            }
            index += text.length to wordStart
            text.append(word.text)
            end = maxOf(word.endMs ?: wordStart, wordStart)
        }
        flush()

        if (out.isEmpty() && result.text.isNotBlank()) {
            out += Segment(0, null, 0, 0, result.text.trim(), "")
        }
        return out
    }
}

/** Compact "character offset:start time" list stored with each segment. */
object WordIndex {
    fun encode(words: List<Pair<Int, Long>>): String = words.joinToString(",") { "${it.first}:${it.second}" }

    /** Start time of the word at [offset], or null when the segment has no word timing. */
    fun startMsAt(encoded: String, offset: Int): Long? {
        var found: Long? = null
        if (encoded.isEmpty()) return null
        for (pair in encoded.splitToSequence(',')) {
            val sep = pair.indexOf(':')
            val at = pair.substring(0, sep).toInt()
            if (at > offset && found != null) break
            found = pair.substring(sep + 1).toLong()
        }
        return found
    }

    /** Character range of the word spoken at [positionMs], or null when unavailable. */
    fun wordRangeAt(encoded: String, text: String, positionMs: Long): IntRange? {
        if (encoded.isEmpty() || text.isEmpty()) return null
        var wordStart = -1
        var wordEnd = text.length
        for (pair in encoded.splitToSequence(',')) {
            val sep = pair.indexOf(':')
            if (sep <= 0) continue
            val at = pair.substring(0, sep).toIntOrNull() ?: continue
            val ms = pair.substring(sep + 1).toLongOrNull() ?: continue
            if (ms <= positionMs) {
                wordStart = at
            } else {
                if (wordStart >= 0) wordEnd = at
                break
            }
        }
        if (wordStart < 0 || wordStart >= text.length) return null
        var trimmedEnd = wordEnd.coerceAtMost(text.length)
        while (trimmedEnd > wordStart && text[trimmedEnd - 1].isWhitespace()) trimmedEnd--
        return if (trimmedEnd > wordStart) wordStart until trimmedEnd else null
    }
}
