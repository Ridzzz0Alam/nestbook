package com.binarynest.nestnotebook.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdtsReaderTest {
    /** 44.1 kHz mono AAC-LC. */
    private fun frame(payload: ByteArray): ByteArray {
        val n = payload.size + 7
        return byteArrayOf(
            0xFF.toByte(), 0xF1.toByte(), 0x50, (0x40 or (n shr 11)).toByte(), (n shr 3).toByte(), ((n and 7) shl 5 or 0x1F).toByte(), 0xFC.toByte(),
        ) + payload
    }

    private fun payloads(bytes: ByteArray): Pair<AdtsReader, List<ByteArray>> {
        val reader = AdtsReader(bytes.inputStream())
        return reader to generateSequence { reader.next() }.toList()
    }

    @Test fun readsFrames() {
        val (reader, found) = payloads(frame(ByteArray(300) { 1 }) + frame(ByteArray(2500) { 2 }))
        assertEquals(listOf(300, 2500), found.map { it.size })
        assertEquals(44100, reader.format!!.sampleRate)
        assertEquals(1, reader.format!!.channels)
        assertArrayEquals(byteArrayOf(0x12, 0x08), reader.format!!.audioSpecificConfig)
        assertEquals(2L * 1024 * 1000 / 44100, reader.durationMs)
    }

    @Test fun survivesDamageAndACutOffEnd() {
        val good = frame(ByteArray(100) { 3 })
        val (_, found) = payloads(good + byteArrayOf(9, 9, 0xFF.toByte(), 9) + good + good.copyOf(50))
        assertEquals(2, found.size)
    }

    @Test fun emptyFile() {
        val (reader, found) = payloads(ByteArray(0))
        assertEquals(0, found.size)
        assertNull(reader.format)
        assertEquals(0L, reader.durationMs)
    }
}
