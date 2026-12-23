package com.binarynest.nestnotebook.core

import java.io.BufferedInputStream
import java.io.InputStream

data class AdtsFormat(val sampleRate: Int, val channels: Int, val audioSpecificConfig: ByteArray)

/**
 * Reads AAC frames from an ADTS (.aac) stream.
 *
 * The recorder writes ADTS because the file stays readable if the app dies halfway through. This reader
 * skips damaged bytes and an unfinished last frame.
 */
class AdtsReader(input: InputStream) {
    private val input = BufferedInputStream(input, 64 * 1024)
    private val header = ByteArray(HEADER)
    var format: AdtsFormat? = null
        private set
    var frames = 0L
        private set

    val durationMs: Long get() = format?.let { frames * SAMPLES_PER_FRAME * 1000 / it.sampleRate } ?: 0

    /** The next raw AAC frame, or null at the end. */
    fun next(): ByteArray? {
        while (true) {
            input.mark(HEADER)
            if (!readFully(header, HEADER)) return null
            val found = parse(header)
            if (found == null || (format != null && found.first.sampleRate != format!!.sampleRate)) {
                input.reset()
                input.skip(1)
                continue
            }
            val (frameFormat, frameLength, crc) = found
            if (crc && !readFully(ByteArray(2), 2)) return null
            val payload = ByteArray(frameLength - HEADER - if (crc) 2 else 0)
            if (!readFully(payload, payload.size)) return null
            if (format == null) format = frameFormat
            frames++
            return payload
        }
    }

    private fun readFully(target: ByteArray, count: Int): Boolean {
        var done = 0
        while (done < count) {
            val n = input.read(target, done, count - done)
            if (n < 0) return false
            done += n
        }
        return true
    }

    companion object {
        const val SAMPLES_PER_FRAME = 1024
        private const val HEADER = 7
        private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        private fun parse(h: ByteArray): Triple<AdtsFormat, Int, Boolean>? {
            fun u(i: Int) = h[i].toInt() and 0xFF
            // Sync word, and layer bits that are always zero.
            if (u(0) != 0xFF || (u(1) and 0xF6) != 0xF0) return null
            val hasCrc = (u(1) and 1) == 0
            val objectType = (u(2) shr 6) + 1
            val rateIndex = (u(2) shr 2) and 0xF
            val channels = ((u(2) and 1) shl 2) or (u(3) shr 6)
            val length = ((u(3) and 3) shl 11) or (u(4) shl 3) or (u(5) shr 5)
            if (rateIndex >= RATES.size || channels == 0 || length <= HEADER + if (hasCrc) 2 else 0) return null
            val config = (objectType shl 11) or (rateIndex shl 7) or (channels shl 3)
            val format = AdtsFormat(RATES[rateIndex], channels, byteArrayOf((config shr 8).toByte(), config.toByte()))
            return Triple(format, length, hasCrc)
        }
    }
}
