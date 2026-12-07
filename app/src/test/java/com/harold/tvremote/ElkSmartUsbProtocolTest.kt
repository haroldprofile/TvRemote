package com.harold.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElkSmartUsbProtocolTest {

    @Test
    fun mangleReversesAndInvertsBits() {
        assertEquals(0xFF.toByte(), ElkSmartUsbProtocol.mangle(0x00))
        assertEquals(0x00.toByte(), ElkSmartUsbProtocol.mangle(0xFF))
        // 0x01 (0000_0001) -> reversed 1000_0000 (0x80) -> inverted 0111_1111 (0x7F)
        assertEquals(0x7F.toByte(), ElkSmartUsbProtocol.mangle(0x01))
        // 0xF0 (1111_0000) -> reversed 0000_1111 (0x0F) -> inverted 1111_0000 (0xF0)
        assertEquals(0xF0.toByte(), ElkSmartUsbProtocol.mangle(0xF0))
    }

    @Test
    fun encodeFrequencyUsesMidSigFirstMangledBytes() {
        // 38000 + 0x7FFFF = 0x8946F -> b1=0x94, b2=0x08, b3=0x6F
        val encoded = ElkSmartUsbProtocol.encodeFrequency(38_000)
        assertEquals(3, encoded.size)
        assertEquals(ElkSmartUsbProtocol.mangle(0x94), encoded[0])
        assertEquals(ElkSmartUsbProtocol.mangle(0x08), encoded[1])
        assertEquals(ElkSmartUsbProtocol.mangle(0x6F), encoded[2])
    }

    @Test
    fun encodeLengthProducesBigEndianMangledBytes() {
        val encoded = ElkSmartUsbProtocol.encodeLength(0x0123)
        assertArrayEquals(
            byteArrayOf(ElkSmartUsbProtocol.mangle(0x01), ElkSmartUsbProtocol.mangle(0x23)),
            encoded
        )
    }

    @Test
    fun encodeTickScalesBy16AndEscapes0xFF() {
        // 560us / 16 = 35 -> 0x23
        assertArrayEquals(byteArrayOf(35), ElkSmartUsbProtocol.encodeTick(560))
        // 127 * 16 = 2032us -> single byte 0x7F
        assertArrayEquals(byteArrayOf(0x7F), ElkSmartUsbProtocol.encodeTick(2032))
        // 255 * 16 = 4080us -> LEB128 low byte would be (0x7F | 0x80) = 0xFF, must be escaped to 0xFE!
        val escaped = ElkSmartUsbProtocol.encodeTick(255 * 16)
        assertTrue(escaped.none { (it.toInt() and 0xFF) == 0xFF })
        assertEquals(0xFE.toByte(), escaped[0])
    }

    @Test
    fun compressPulsesBuildsDictionaryAndSeparatorForNecSignal() {
        val nec = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC, 0x04, 0x08))
        val compressed = ElkSmartUsbProtocol.compressPulses(nec.pattern)
        // Must contain the FF FF FF dictionary boundary marker
        var sepIndex = -1
        for (i in 0 until compressed.size - 2) {
            if ((compressed[i].toInt() and 0xFF) == 0xFF &&
                (compressed[i + 1].toInt() and 0xFF) == 0xFF &&
                (compressed[i + 2].toInt() and 0xFF) == 0xFF
            ) {
                sepIndex = i
                break
            }
        }
        assertTrue("Missing FF FF FF dictionary separator", sepIndex > 0)
        // Compressed body should be much shorter than raw 68 timings * 2 bytes
        assertTrue("Expected dictionary compression to shrink NEC signal", compressed.size < 80)
    }

    @Test
    fun buildTransmitFramesChunksAt62BytesWithChecksum() {
        // Long AC-like signal that spans multiple 62-byte chunks
        val longPattern = IntArray(220) { if (it % 2 == 0) 560 else if (it % 4 == 1) 1690 else 560 }
        // Make pairs unique enough to force > 62 bytes of compressed output
        for (i in 0 until 80 step 2) {
            longPattern[i] = 400 + i * 32
            longPattern[i + 1] = 600 + i * 48
        }
        val frames = ElkSmartUsbProtocol.buildTransmitFrames(38_000, longPattern)
        assertTrue("Expected multiple chunks", frames.size >= 2)
        // First chunk starts with FF FF FF FF preamble and has 62 data + 1 checksum = 63 bytes
        assertEquals(63, frames[0].size)
        for (i in 0 until 4) {
            assertEquals(0xFF.toByte(), frames[0][i])
        }
        assertEquals(ElkSmartUsbProtocol.checksum62(frames[0], 0, 62), frames[0][62])
        // Last chunk (remainder < 62) has no trailing checksum byte
        assertTrue(frames.last().size <= 63)
    }

    @Test
    fun handshakeAckDetection() {
        assertTrue(ElkSmartUsbProtocol.isHandshakeAck(byteArrayOf(0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte())))
        assertTrue(ElkSmartUsbProtocol.isHandshakeAck(byteArrayOf(0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte())))
        assertFalse(ElkSmartUsbProtocol.isHandshakeAck(byteArrayOf(0x00, 0x00, 0x00, 0x00)))
        assertFalse(ElkSmartUsbProtocol.isHandshakeAck(byteArrayOf(0xFA.toByte(), 0xFA.toByte()), 2))
    }

    @Test
    fun elkSmartVidAndOcrustarRecognizedByDonglePolicy() {
        assertTrue(IrDonglePolicy.isSupportedUsbIrDevice(0x045C, 0x02AA, 255, "Smart IR Blaster"))
        assertTrue(IrDonglePolicy.isSupportedUsbIrDevice(0x045C, 0x0195, 0, null))
        assertTrue(IrDonglePolicy.isUsbIrLearningCapable(0x045C, "Smart IR Blaster"))
        assertTrue(IrDonglePolicy.isUsbIrLearningCapable(0x9999, "Ocrustar USB IR"))
    }

    @Test
    fun controllerSurfacesTransmitterLastError() {
        val failingTransmitter = object : IrTransmitter {
            override fun hasEmitter(): Boolean = true
            override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean = false
            override fun lastError(): String = "Grant USB permission for the IR dongle and tap again."
        }
        val controller = IrBlasterController(failingTransmitter, IrDatabase.defaultProfile(ApplianceCategory.TV))
        val res = controller.sendAction(IrAction.POWER)
        assertTrue(res is SendResult.NotSupported)
        assertEquals(
            "Grant USB permission for the IR dongle and tap again.",
            (res as SendResult.NotSupported).message
        )
    }

    @Test
    fun handshakeAndLearnCommandConstants() {
        assertArrayEquals(byteArrayOf(0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte()), ElkSmartUsbProtocol.HANDSHAKE_REQUEST)
        assertArrayEquals(byteArrayOf(0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte()), ElkSmartUsbProtocol.HANDSHAKE_ACK)
        assertArrayEquals(byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte()), ElkSmartUsbProtocol.LEARN_START)
        assertArrayEquals(byteArrayOf(0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte()), ElkSmartUsbProtocol.LEARN_STOP)
    }

    @Test
    fun parseLearnedPulsesDecodes0xFFOverflowCarry() {
        // 0xFAx4 status header skipped, then 35*16=560us, then 0xFF+0xFF+0x34 = 4080+4080+832 = 8992us
        val raw = byteArrayOf(
            0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(),
            35,
            0xFF.toByte(), 0xFF.toByte(), 0x34
        )
        val parsed = ElkSmartUsbProtocol.parseLearnedPulses(raw)
        assertArrayEquals(intArrayOf(560, 8992), parsed)
    }

    @Test
    fun decodeLearnedChunkCarriesOverflowAcrossPackets() {
        val out = mutableListOf<Int>()
        val carry1 = ElkSmartUsbProtocol.decodeLearnedChunk(byteArrayOf(0xFF.toByte(), 0xFF.toByte()), 2, 0, out)
        assertEquals(0xFF0 * 2, carry1)
        assertTrue(out.isEmpty())
        val carry2 = ElkSmartUsbProtocol.decodeLearnedChunk(byteArrayOf(0x34), 1, carry1, out)
        assertEquals(0, carry2)
        assertArrayEquals(intArrayOf(8992), out.toIntArray())
    }

    @Test
    fun tclHasMultipleIrTemplatesForMatcher() {
        val tclProfiles = IrDatabase.profilesFor(ApplianceCategory.TV).filter { it.id.startsWith("tv_tcl") }
        assertTrue("Expected at least 4 TCL templates", tclProfiles.size >= 4)
        assertEquals(tclProfiles.size, tclProfiles.map { it.id }.toSet().size)
    }
}
