package com.harold.tvremote

import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Pure Kotlin encoder/decoder for ElkSmart / Ocrustar USB OTG IR blasters (VID 0x045C).
 * Implements the handshake bytes, bit-mangling, carrier frequency encoding, 16us tick
 * WAVZip dictionary compression, 0xFF -> 0xFE collision escaping, and 62+1 byte chunking.
 */
object ElkSmartUsbProtocol {
    const val ELKSMART_VID = 0x045C
    const val CHUNK_DATA_SIZE = 62
    const val TICK_US = 16

    val HANDSHAKE_REQUEST: ByteArray = byteArrayOf(
        0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte()
    )

    val HANDSHAKE_ACK: ByteArray = byteArrayOf(
        0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte()
    )

    val LEARN_START: ByteArray = byteArrayOf(
        0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte()
    )

    val LEARN_STOP: ByteArray = byteArrayOf(
        0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte()
    )

    val SERIAL_QUERY: ByteArray = byteArrayOf(
        0xFB.toByte(), 0xFB.toByte(), 0xFB.toByte(), 0xFB.toByte()
    )

    private val PREAMBLE: ByteArray = byteArrayOf(
        0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()
    )

    private val DICT_SEPARATOR: ByteArray = byteArrayOf(
        0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()
    )

    /** Accepts standard 0xFAx4 ACK (and 0xFCx4 echo seen on some revisions). */
    fun isHandshakeAck(response: ByteArray, length: Int = response.size): Boolean {
        if (length < 4 || response.size < 4) return false
        val allFa = (0 until 4).all { (response[it].toInt() and 0xFF) == 0xFA }
        val allFc = (0 until 4).all { (response[it].toInt() and 0xFF) == 0xFC }
        return allFa || allFc
    }

    /** Reverses the 8 bits of [value] and bitwise-inverts the result. */
    fun mangle(value: Int): Byte {
        var b = value and 0xFF
        var rev = 0
        repeat(8) {
            rev = (rev shl 1) or (b and 1)
            b = b ushr 1
        }
        return ((rev.inv()) and 0xFF).toByte()
    }

    /**
     * Encodes carrier frequency in Hz as (frequency + 0x7FFFF) split across 3 mangled bytes
     * in mid-significance-first order: [bits 15:8], [bits 23:16], [bits 7:0].
     */
    fun encodeFrequency(frequencyHz: Int): ByteArray {
        val clamped = frequencyHz.coerceIn(15_000, 100_000)
        val encoded = clamped + 0x7FFFF
        val b1 = (encoded ushr 8) and 0xFF
        val b2 = (encoded ushr 16) and 0xFF
        val b3 = encoded and 0xFF
        return byteArrayOf(mangle(b1), mangle(b2), mangle(b3))
    }

    /** Encodes payload length as 2 big-endian mangled bytes (required by ElkSmart/Ocrustar firmware). */
    fun encodeLength(length: Int): ByteArray {
        val clamped = length.coerceIn(0, 0xFFFF)
        return byteArrayOf(
            mangle((clamped ushr 8) and 0xFF),
            mangle(clamped and 0xFF)
        )
    }

    /**
     * Encodes a microsecond duration as 16us ticks in LEB128, escaping any 0xFF byte to 0xFE
     * so it cannot collide with structural 0xFF delimiters.
     */
    fun encodeTick(microseconds: Int): ByteArray {
        var ticks = (microseconds.coerceAtLeast(TICK_US).toDouble() / TICK_US).roundToInt().coerceAtLeast(1)
        val out = ByteArrayOutputStream()
        while (true) {
            var byteVal = ticks and 0x7F
            ticks = ticks ushr 7
            if (ticks != 0) {
                byteVal = byteVal or 0x80
            }
            if (byteVal == 0xFF) byteVal = 0xFE
            out.write(byteVal)
            if (ticks == 0) break
        }
        return out.toByteArray()
    }

    /**
     * WAVZip-style pulse pair compression: extracts the two most frequent (mark, space) pairs,
     * sorts them by total duration (shorter = 0x00, longer = 0x01), emits pair 0x01 then pair 0x00,
     * appends FF FF FF separator, then encodes the pulse stream using 0x00/0x01 references or
     * inline LEB128 ticks.
     */
    fun compressPulses(pattern: IntArray): ByteArray {
        require(pattern.isNotEmpty()) { "IR pattern cannot be empty" }
        // Ensure even number of mark/space timings by adding a short trailing space if odd.
        val even = if (pattern.size % 2 == 0) pattern else pattern + intArrayOf(1000)

        data class PairTicks(val markUs: Int, val spaceUs: Int) {
            val total: Int get() = markUs + spaceUs
        }

        val pairs = ArrayList<PairTicks>(even.size / 2)
        val counts = LinkedHashMap<PairTicks, Int>()
        var i = 0
        while (i + 1 < even.size) {
            // Quantize to 16us ticks so near-identical timings share dictionary entries.
            val m = ((even[i].coerceAtLeast(TICK_US).toDouble() / TICK_US).roundToInt().coerceAtLeast(1)) * TICK_US
            val s = ((even[i + 1].coerceAtLeast(TICK_US).toDouble() / TICK_US).roundToInt().coerceAtLeast(1)) * TICK_US
            val p = PairTicks(m, s)
            pairs.add(p)
            counts[p] = (counts[p] ?: 0) + 1
            i += 2
        }

        val topTwo = counts.entries
            .sortedWith(compareByDescending<Map.Entry<PairTicks, Int>> { it.value }.thenBy { it.key.total })
            .take(2)
            .map { it.key }
            .sortedBy { it.total }

        val pair0 = topTwo.getOrNull(0) ?: pairs.first()
        val pair1 = topTwo.getOrNull(1) ?: pair0

        val out = ByteArrayOutputStream()
        // Header emits longer pair (0x01) first, then shorter pair (0x00), then FF FF FF.
        out.write(encodeTick(pair1.markUs))
        out.write(encodeTick(pair1.spaceUs))
        out.write(encodeTick(pair0.markUs))
        out.write(encodeTick(pair0.spaceUs))
        out.write(DICT_SEPARATOR)

        for (p in pairs) {
            when (p) {
                pair0 -> out.write(0x00)
                pair1 -> out.write(0x01)
                else -> {
                    out.write(encodeTick(p.markUs))
                    out.write(encodeTick(p.spaceUs))
                }
            }
        }
        return out.toByteArray()
    }

    /** Computes the mangled checksum byte for a 62-byte chunk. */
    fun checksum62(chunk: ByteArray, offset: Int = 0, length: Int = chunk.size): Byte {
        var sum = 0
        for (i in offset until (offset + length)) {
            sum += chunk[i].toInt() and 0xFF
        }
        val raw = (sum and 0xF0) or ((sum ushr 8) and 0x0F)
        return mangle(raw)
    }

    /**
     * Builds the framed USB Bulk OUT packets for a single IR transmission.
     * Full 62-byte chunks receive a trailing mangled checksum byte (63 bytes total);
     * a shorter final remainder is sent without a trailing checksum.
     */
    fun buildTransmitFrames(frequencyHz: Int, pattern: IntArray): List<ByteArray> {
        val compressed = compressPulses(pattern)
        val full = ByteArrayOutputStream()
        full.write(PREAMBLE)
        full.write(encodeFrequency(frequencyHz))
        full.write(encodeLength(compressed.size))
        full.write(compressed)
        val bytes = full.toByteArray()

        val frames = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < bytes.size) {
            val remaining = bytes.size - offset
            if (remaining >= CHUNK_DATA_SIZE) {
                val frame = ByteArray(CHUNK_DATA_SIZE + 1)
                System.arraycopy(bytes, offset, frame, 0, CHUNK_DATA_SIZE)
                frame[CHUNK_DATA_SIZE] = checksum62(bytes, offset, CHUNK_DATA_SIZE)
                frames.add(frame)
                offset += CHUNK_DATA_SIZE
            } else {
                frames.add(bytes.copyOfRange(offset, bytes.size))
                offset = bytes.size
            }
        }
        return frames
    }

    /**
     * Decodes a chunk of raw 16us-tick learned bytes from an ElkSmart/Ocrustar dongle.
     * Each 0xFF byte adds 0xFF0 (4080 us) overflow to [carryIn]; any byte < 0xFF emits
     * `b * 16 + carry` microseconds and resets carry. Returns remaining carry for the next packet.
     */
    fun decodeLearnedChunk(
        raw: ByteArray,
        length: Int = raw.size,
        carryIn: Int = 0,
        out: MutableList<Int>
    ): Int {
        val limit = length.coerceAtMost(raw.size)
        var i = 0
        // Skip leading 4-byte 0xFC/0xFA status headers if present at the start of a packet.
        if (limit >= 4 && isHandshakeAck(raw, limit)) {
            i = 4
        }
        var carry = carryIn
        while (i < limit) {
            val b = raw[i++].toInt() and 0xFF
            if (b == 0xFF) {
                carry += 0xFF0
                continue
            }
            val us = b * TICK_US + carry
            carry = 0
            if (us in 100..150_000) {
                out.add(us)
            }
        }
        return carry
    }

    /** Convenience wrapper for single-chunk learned pulse decoding. */
    fun parseLearnedPulses(raw: ByteArray, length: Int = raw.size): IntArray {
        val out = mutableListOf<Int>()
        decodeLearnedChunk(raw, length, 0, out)
        return out.toIntArray()
    }
}
