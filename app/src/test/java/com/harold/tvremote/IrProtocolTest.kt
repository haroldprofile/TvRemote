package com.harold.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IrProtocolTest {

    private fun decodeLsbBitDurations(
        pattern: IntArray,
        startIndex: Int,
        bitCount: Int,
        expectedMark: Int,
        zeroSpace: Int,
        oneSpace: Int
    ): IntArray {
        val bytes = IntArray(bitCount / 8)
        for (bitIdx in 0 until bitCount) {
            val mark = pattern[startIndex + bitIdx * 2]
            val space = pattern[startIndex + bitIdx * 2 + 1]
            assertEquals("Mark duration at bit $bitIdx", expectedMark, mark)
            val bit = when (space) {
                zeroSpace -> 0
                oneSpace -> 1
                else -> throw AssertionError("Unexpected space duration $space at bit $bitIdx")
            }
            if (bit == 1) {
                bytes[bitIdx / 8] = bytes[bitIdx / 8] or (1 shl (bitIdx % 8))
            }
        }
        return bytes
    }

    @Test
    fun necEncodes38kHzWithInverseBytesAndRepeatGap() {
        val single = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC, address = 0x0E, command = 0xD5, repeats = 1))
        assertEquals(38_000, single.frequencyHz)
        assertTrue(single.pattern.all { it > 0 })
        assertEquals(9000, single.pattern[0])
        assertEquals(4500, single.pattern[1])
        // 2 leader + 32*2 bit pulses + 1 stop mark = 67 (ends with mark)
        assertEquals(67, single.pattern.size)
        assertEquals(562, single.pattern.last())

        val bytes = decodeLsbBitDurations(single.pattern, startIndex = 2, bitCount = 32, expectedMark = 562, zeroSpace = 562, oneSpace = 1687)
        assertArrayEquals(intArrayOf(0x0E, 0xF1, 0xD5, 0x2A), bytes)

        val repeated = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC, address = 0x0E, command = 0xD5, repeats = 3))
        assertTrue(repeated.pattern.all { it > 0 })
        // 3 frames * 67 + 2 inter-frame gap spaces = 203
        assertEquals(67 * 3 + 2, repeated.pattern.size)
        assertEquals(40_000, repeated.pattern[67])
        assertEquals(9000, repeated.pattern[68])
        assertEquals(40_000, repeated.pattern[135])
        assertEquals(9000, repeated.pattern[136])
    }

    @Test
    fun necExtEncodes16BitAddressWithoutInverse() {
        val signal = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC_EXT, address = 0x1234, command = 0x56))
        assertEquals(38_000, signal.frequencyHz)
        assertEquals(67, signal.pattern.size)
        assertTrue(signal.pattern.all { it > 0 })

        val bytes = decodeLsbBitDurations(signal.pattern, startIndex = 2, bitCount = 32, expectedMark = 562, zeroSpace = 562, oneSpace = 1687)
        assertArrayEquals(intArrayOf(0x34, 0x12, 0x56, 0xA9), bytes)

        // Independent 16-bit addresses like 0x0E0E (equal bytes) and 0xEAC7 (non-inverse pair)
        val equalBytes = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC_EXT, address = 0x0E0E, command = 0xD5))
        assertArrayEquals(
            intArrayOf(0x0E, 0x0E, 0xD5, 0x2A),
            decodeLsbBitDurations(equalBytes.pattern, startIndex = 2, bitCount = 32, expectedMark = 562, zeroSpace = 562, oneSpace = 1687)
        )

        val asymmetricBytes = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC_EXT, address = 0xEAC7, command = 0x17))
        assertArrayEquals(
            intArrayOf(0xC7, 0xEA, 0x17, 0xE8),
            decodeLsbBitDurations(asymmetricBytes.pattern, startIndex = 2, bitCount = 32, expectedMark = 562, zeroSpace = 562, oneSpace = 1687)
        )

        val standard = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC, address = 0x1234, command = 0x56))
        assertNotEquals(standard, signal)
    }

    private fun decodeMsbBits(
        pattern: IntArray,
        startIndex: Int,
        bitCount: Int,
        expectedMark: Int,
        zeroSpace: Int,
        oneSpace: Int
    ): Int {
        var value = 0
        for (bitIdx in 0 until bitCount) {
            val mark = pattern[startIndex + bitIdx * 2]
            val space = pattern[startIndex + bitIdx * 2 + 1]
            assertEquals("Mark duration at MSB bit $bitIdx", expectedMark, mark)
            val bit = when (space) {
                zeroSpace -> 0
                oneSpace -> 1
                else -> throw AssertionError("Unexpected space duration $space at MSB bit $bitIdx")
            }
            value = (value shl 1) or bit
        }
        return value
    }

    @Test
    fun rca56EncodesAt56kHzMsbFirstWithInverseAndRepeatGap() {
        val single = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_56, address = 0x05, command = 0x54, repeats = 1))
        assertEquals(56_000, single.frequencyHz)
        assertEquals(51, single.pattern.size)
        assertTrue(single.pattern.all { it > 0 })
        assertEquals(4000, single.pattern[0])
        assertEquals(4000, single.pattern[1])
        assertEquals(500, single.pattern.last())

        val payload24 = decodeMsbBits(
            pattern = single.pattern,
            startIndex = 2,
            bitCount = 24,
            expectedMark = 500,
            zeroSpace = 1000,
            oneSpace = 2000
        )
        assertEquals(0x554AABu, payload24.toUInt())

        val repeated = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_56, address = 0x0F, command = 0x2A, repeats = 2))
        assertEquals(56_000, repeated.frequencyHz)
        assertEquals(51 * 2 + 1, repeated.pattern.size)
        assertEquals(8_000, repeated.pattern[51])
        assertEquals(4000, repeated.pattern[52])
        assertEquals(4000, repeated.pattern[53])
        assertEquals(500, repeated.pattern.last())
    }

    @Test
    fun rca38EncodesAt38kHzWithIdenticalTimingStructure() {
        val rca38 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_38, address = 0x0E, command = 0x2A, repeats = 1))
        val rca56 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_56, address = 0x0E, command = 0x2A, repeats = 1))
        assertEquals(38_000, rca38.frequencyHz)
        assertEquals(51, rca38.pattern.size)
        assertArrayEquals(rca56.pattern, rca38.pattern)
    }

    @Test
    fun samsung32EncodesRepeatedAddressAnd4500Leader() {
        val signal = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SAMSUNG32, address = 0x07, command = 0x02))
        assertEquals(38_000, signal.frequencyHz)
        assertEquals(67, signal.pattern.size)
        assertTrue(signal.pattern.all { it > 0 })
        assertEquals(4500, signal.pattern[0])
        assertEquals(4500, signal.pattern[1])
        assertEquals(560, signal.pattern.last())

        val bytes = decodeLsbBitDurations(signal.pattern, startIndex = 2, bitCount = 32, expectedMark = 560, zeroSpace = 560, oneSpace = 1690)
        assertArrayEquals(intArrayOf(0x07, 0x07, 0x02, 0xFD), bytes)
    }

    @Test
    fun sonySirc12_15_20EncodeAt40kHzAndCoalesceTrailingSpaceOnRepeats() {
        // 12-bit: 2 leader + 12*2 bits = 26 elements per single frame (ends with space)
        val sirc12Single = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SONY_SIRC_12, address = 0x01, command = 0x15, repeats = 1))
        assertEquals(40_000, sirc12Single.frequencyHz)
        assertEquals(26, sirc12Single.pattern.size)
        assertEquals(2400, sirc12Single.pattern[0])
        assertEquals(600, sirc12Single.pattern[1])
        assertEquals(600, sirc12Single.pattern.last())

        // 3 repeats: trailing space of frames 1 and 2 is coalesced with gap -> size stays 26 * 3 = 78
        val sirc12Three = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SONY_SIRC_12, address = 0x01, command = 0x15, repeats = 3))
        assertEquals(40_000, sirc12Three.frequencyHz)
        assertEquals(26 * 3, sirc12Three.pattern.size)
        assertTrue(sirc12Three.pattern.all { it > 0 })
        // Frame 1 trailing space coalesced (> 10_000 us), immediately followed by frame 2 leader mark 2400
        assertTrue(sirc12Three.pattern[25] >= 10_600)
        assertEquals(2400, sirc12Three.pattern[26])
        assertTrue(sirc12Three.pattern[51] >= 10_600)
        assertEquals(2400, sirc12Three.pattern[52])

        // 15-bit: 2 leader + 15*2 bits = 32 elements
        val sirc15 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, address = 0x10, command = 0x15, repeats = 3))
        assertEquals(40_000, sirc15.frequencyHz)
        assertEquals(32 * 3, sirc15.pattern.size)
        assertEquals(2400, sirc15.pattern[32])
        assertTrue(sirc15.pattern.all { it > 0 })

        // 20-bit: 2 leader + 20*2 bits = 42 elements
        val sirc20 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SONY_SIRC_20, address = 0x1A3, command = 0x2B, repeats = 2))
        assertEquals(40_000, sirc20.frequencyHz)
        assertEquals(42 * 2, sirc20.pattern.size)
        assertEquals(2400, sirc20.pattern[42])
        assertTrue(sirc20.pattern.all { it > 0 })
    }

    @Test
    fun rc5EncodesAt36kHzReflectsToggleAndPreservesRepeatPolarity() {
        val spec = IrFrameSpec.Standard(IrEncoding.RC5, address = 0x00, command = 0x0C, repeats = 1)
        val t0 = IrProtocol.encode(spec, toggle = false)
        val t1 = IrProtocol.encode(spec, toggle = true)

        assertEquals(36_000, t0.frequencyHz)
        assertEquals(36_000, t1.frequencyHz)
        assertTrue(t0.pattern.all { it > 0 && it % 889 == 0 })
        assertTrue(t1.pattern.all { it > 0 && it % 889 == 0 })
        assertNotEquals(t0, t1)

        // Repeat polarity check for both toggle states (one may end with mark, the other with space)
        for (toggle in listOf(false, true)) {
            val single = IrProtocol.encode(spec, toggle = toggle)
            val rep = IrProtocol.encode(spec.copy(repeats = 2), toggle = toggle)
            assertTrue(rep.pattern.all { it > 0 })
            // Total number of elements must stay consistent with alternating mark/space frames:
            // frame ends with space -> 2 * size; frame ends with mark -> 2 * size + 1
            val expectedSize = if (single.pattern.size % 2 == 0) single.pattern.size * 2 else single.pattern.size * 2 + 1
            assertEquals("Repeat polarity size for toggle=$toggle", expectedSize, rep.pattern.size)
        }
    }

    @Test
    fun rc6EncodesAt36kHzWithLeaderReflectsToggleAndRepeats() {
        val spec = IrFrameSpec.Standard(IrEncoding.RC6, address = 0x04, command = 0x0C, repeats = 1)
        val t0 = IrProtocol.encode(spec, toggle = false)
        val t1 = IrProtocol.encode(spec, toggle = true)

        assertEquals(36_000, t0.frequencyHz)
        assertEquals(36_000, t1.frequencyHz)
        assertEquals(2666, t0.pattern[0])
        assertEquals(889, t0.pattern[1])
        assertEquals(2666, t1.pattern[0])
        assertEquals(889, t1.pattern[1])
        assertTrue(t0.pattern.all { it > 0 })
        assertTrue(t1.pattern.all { it > 0 })
        assertNotEquals(t0, t1)

        for (toggle in listOf(false, true)) {
            val single = IrProtocol.encode(spec, toggle = toggle)
            val rep = IrProtocol.encode(spec.copy(repeats = 2), toggle = toggle)
            assertTrue(rep.pattern.all { it > 0 })
            val expectedSize = if (single.pattern.size % 2 == 0) single.pattern.size * 2 else single.pattern.size * 2 + 1
            assertEquals("Repeat polarity size for toggle=$toggle", expectedSize, rep.pattern.size)
        }
    }

    @Test
    fun kaseikyoEncodesAt37kHzWith6ByteXorParity() {
        val signal = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.KASEIKYO, address = 0x1234, command = 0x5A))
        assertEquals(37_000, signal.frequencyHz)
        // 2 leader + 48*2 bits + 1 stop mark = 99
        assertEquals(99, signal.pattern.size)
        assertTrue(signal.pattern.all { it > 0 })
        assertEquals(3456, signal.pattern[0])
        assertEquals(1728, signal.pattern[1])
        assertEquals(432, signal.pattern.last())

        val bytes = decodeLsbBitDurations(signal.pattern, startIndex = 2, bitCount = 48, expectedMark = 432, zeroSpace = 432, oneSpace = 1296)
        val b2 = 0x34
        val b3 = 0x12
        val b4 = 0x5A
        val b5 = b2 xor b3 xor b4
        assertArrayEquals(intArrayOf(0x02, 0x20, b2, b3, b4, b5), bytes)
    }

    @Test
    fun rawSpecValidatesFrequencyAndPositiveNonEmptyPattern() {
        val valid = IrProtocol.encode(IrFrameSpec.Raw(38_000, intArrayOf(9000, 4500, 562)))
        assertEquals(38_000, valid.frequencyHz)
        assertArrayEquals(intArrayOf(9000, 4500, 562), valid.pattern)

        assertThrows(IllegalArgumentException::class.java) {
            IrProtocol.encode(IrFrameSpec.Raw(19_999, intArrayOf(500, 500)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IrProtocol.encode(IrFrameSpec.Raw(60_001, intArrayOf(500, 500)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IrProtocol.encode(IrFrameSpec.Raw(38_000, intArrayOf()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IrProtocol.encode(IrFrameSpec.Raw(38_000, intArrayOf(500, 0, 500)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IrProtocol.encode(IrFrameSpec.Raw(38_000, intArrayOf(500, -100, 500)))
        }
    }

    @Test
    fun buildAcStateSignalClampsTempAndProducesDistinctValidFrames() {
        val minSignal = IrProtocol.buildAcStateSignal("ac_carrier", true, AC_TEMP_MIN, AcMode.COOL, AcFanSpeed.AUTO)
        val belowMin = IrProtocol.buildAcStateSignal("ac_carrier", true, 10, AcMode.COOL, AcFanSpeed.AUTO)
        assertEquals(minSignal, belowMin)

        val maxSignal = IrProtocol.buildAcStateSignal("ac_carrier", true, AC_TEMP_MAX, AcMode.COOL, AcFanSpeed.AUTO)
        val aboveMax = IrProtocol.buildAcStateSignal("ac_carrier", true, 35, AcMode.COOL, AcFanSpeed.AUTO)
        assertEquals(maxSignal, aboveMax)

        assertEquals(38_000, minSignal.frequencyHz)
        assertEquals(9000, minSignal.pattern[0])
        assertEquals(4500, minSignal.pattern[1])
        // 2 leader + 48*2 bits + 1 stop = 99
        assertEquals(99, minSignal.pattern.size)
        assertTrue(minSignal.pattern.all { it > 0 })

        // Every temperature from 16..30 produces a unique signal
        val tempSignals = (AC_TEMP_MIN..AC_TEMP_MAX).map { temp ->
            IrProtocol.buildAcStateSignal("ac_daikin", true, temp, AcMode.COOL, AcFanSpeed.AUTO)
        }.toSet()
        assertEquals(AC_TEMP_MAX - AC_TEMP_MIN + 1, tempSignals.size)

        // Power on vs off differs
        val powerOff = IrProtocol.buildAcStateSignal("ac_daikin", false, AC_TEMP_DEFAULT, AcMode.COOL, AcFanSpeed.AUTO)
        val powerOn = IrProtocol.buildAcStateSignal("ac_daikin", true, AC_TEMP_DEFAULT, AcMode.COOL, AcFanSpeed.AUTO)
        assertNotEquals(powerOff, powerOn)

        // All AcMode values produce distinct signals
        val modeSignals = AcMode.values().map { mode ->
            IrProtocol.buildAcStateSignal("ac_lg", true, AC_TEMP_DEFAULT, mode, AcFanSpeed.AUTO)
        }.toSet()
        assertEquals(AcMode.values().size, modeSignals.size)

        // All AcFanSpeed values produce distinct signals
        val fanSignals = AcFanSpeed.values().map { speed ->
            IrProtocol.buildAcStateSignal("ac_lg", true, AC_TEMP_DEFAULT, AcMode.COOL, speed)
        }.toSet()
        assertEquals(AcFanSpeed.values().size, fanSignals.size)

        // Diverse stateful AC profile IDs produce distinct signals
        val acIds = listOf(
            "ac_carrier", "ac_daikin", "ac_lg", "ac_samsung", "ac_midea", "ac_panasonic", "ac_tcl",
            "ac_koppel", "ac_condura", "ac_kolin", "ac_gree", "ac_haier",
            "ac_carrier_condura_t2", "ac_carrier_condura_t4", "ac_daikin_t2", "ac_daikin_t4"
        )
        val distinctAcSignals = acIds.map { id ->
            IrProtocol.buildAcStateSignal(id, true, AC_TEMP_DEFAULT, AcMode.COOL, AcFanSpeed.AUTO)
        }.toSet()
        assertEquals(acIds.size, distinctAcSignals.size)
    }
}
