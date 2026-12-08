package com.harold.tvremote

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cross-module black-box acceptance suite covering ORIGINAL_REQUEST.md & SPEC.md:
 * 1. TCL Google TV & multi-protocol -> ET219i (D226 vs D552) end-to-end framing + HufMZip round-trip.
 * 2. USB IR learning stream reassembly (split headers + continuation collisions) & carrier detection.
 * 3. Permissive multi-category IR database & IrBlasterController acceptance across all 5 categories.
 */
class TvRemoteAcceptanceTest {

    private class RecordingIrTransmitter : IrTransmitter {
        data class SentFrame(val frequencyHz: Int, val pattern: IntArray)

        val sent = mutableListOf<SentFrame>()

        override fun hasEmitter(): Boolean = true

        override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean {
            sent.add(SentFrame(frequencyHz, pattern))
            return true
        }
    }

    @Test
    fun tclMultiProtocolTemplatesFrameCleanlyForD226AndD552WithValidHufMZipAndChecksums() {
        val tvGroups = IrDatabase.brandGroupsFor(ApplianceCategory.TV).toMap()
        val tclTemplates = tvGroups["TCL"].orEmpty()
        assertTrue("Expected >= 24 TCL TV templates, got ${tclTemplates.size}", tclTemplates.size >= 24)

        val requiredEncodings = listOf(
            IrEncoding.NEC,
            IrEncoding.NEC_EXT,
            IrEncoding.RCA_56,
            IrEncoding.RCA_38,
            IrEncoding.RC6,
            IrEncoding.RC5
        )

        for (encoding in requiredEncodings) {
            val match = tclTemplates.firstNotNullOfOrNull { profile ->
                val spec = profile.actions.values
                    .filterIsInstance<IrFrameSpec.Standard>()
                    .firstOrNull { it.encoding == encoding }
                if (spec != null) profile to spec else null
            }
            assertNotNull("Missing TCL TV template for encoding ${encoding.name}", match)
            val (profile, spec) = match!!

            val signal = IrProtocol.encode(spec)
            val expectedFreq = when (encoding) {
                IrEncoding.RCA_56 -> 56_000
                IrEncoding.RC5, IrEncoding.RC6 -> 36_000
                IrEncoding.NEC, IrEncoding.NEC_EXT, IrEncoding.RCA_38 -> 38_000
                else -> signal.frequencyHz
            }
            assertEquals("Unexpected carrier for ${profile.id} (${encoding.name})", expectedFreq, signal.frequencyHz)
            assertTrue(signal.pattern.isNotEmpty())
            assertTrue(signal.pattern.all { it > 0 })

            val wavZip = ElkSmartUsbProtocol.compressPulses(signal.pattern)
            assertTrue("WAVZip must contain FF FF FF separator", findTripleFF(wavZip) > 0)

            val framesD226 = ElkSmartUsbProtocol.buildTransmitFrames(
                signal.frequencyHz,
                signal.pattern,
                ElkSmartDeviceType.D226
            )
            val framesD552 = ElkSmartUsbProtocol.buildTransmitFrames(
                signal.frequencyHz,
                signal.pattern,
                ElkSmartDeviceType.D552
            )

            assertValid62Plus1Chunks(framesD226)
            assertValid62Plus1Chunks(framesD552)

            val streamD226 = reassemblePayloadStream(framesD226)
            val streamD552 = reassemblePayloadStream(framesD552)

            // Verify 9-byte outer header: FF FF FF FF + mangled freq (3) + mangled length (2)
            val expectedFreqHeader = ElkSmartUsbProtocol.encodeFrequency(signal.frequencyHz)
            for (stream in listOf(streamD226, streamD552)) {
                assertArrayEquals(
                    byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()),
                    stream.copyOfRange(0, 4)
                )
                assertArrayEquals(expectedFreqHeader, stream.copyOfRange(4, 7))
            }

            // D552 carries raw WAVZip
            val payloadD552 = streamD552.copyOfRange(9, streamD552.size)
            assertArrayEquals(
                ElkSmartUsbProtocol.encodeLength(payloadD552.size),
                streamD552.copyOfRange(7, 9)
            )
            assertArrayEquals(wavZip, payloadD552)

            // D226 carries HufMZip which round-trips cleanly back to exact WAVZip
            val payloadD226 = streamD226.copyOfRange(9, streamD226.size)
            assertArrayEquals(
                ElkSmartUsbProtocol.encodeLength(payloadD226.size),
                streamD226.copyOfRange(7, 9)
            )
            val recoveredWavZip = ElkSmartUsbProtocol.decompressHuffman(payloadD226)
            assertArrayEquals(
                "HufMZip round-trip mismatch for ${profile.id}/${encoding.name}",
                wavZip,
                recoveredWavZip
            )
        }

        // Verify multi-chunk framing on stateful TCL AC signal
        val acSignal = IrProtocol.buildAcStateSignal("ac_tcl", true, 24, AcMode.COOL, AcFanSpeed.AUTO)
        val acFramesD226 = ElkSmartUsbProtocol.buildTransmitFrames(acSignal.frequencyHz, acSignal.pattern, ElkSmartDeviceType.D226)
        val acFramesD552 = ElkSmartUsbProtocol.buildTransmitFrames(acSignal.frequencyHz, acSignal.pattern, ElkSmartDeviceType.D552)
        assertValid62Plus1Chunks(acFramesD226)
        assertValid62Plus1Chunks(acFramesD552)
        assertTrue("Expected multi-chunk WAVZip AC stream", acFramesD552.size >= 2)
        val acStreamD226 = reassemblePayloadStream(acFramesD226)
        assertArrayEquals(
            ElkSmartUsbProtocol.compressPulses(acSignal.pattern),
            ElkSmartUsbProtocol.decompressHuffman(acStreamD226.copyOfRange(9, acStreamD226.size))
        )
    }

    @Test
    fun usbLearningRoundTripReassemblesSplitHeadersAndSeparatesCarrierFrequencies() {
        val testCases = listOf(
            "RCA_56" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_56, 0x0F, 0x2A)),
            "SONY_SIRC_12" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SONY_SIRC_12, 0x01, 0x15)),
            "KASEIKYO" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.KASEIKYO, 0x0010, 0x3D)),
            "RC5" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RC5, 0x00, 0x0C)),
            "RC6" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RC6, 0x04, 0x0C)),
            "SAMSUNG32" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SAMSUNG32, 0x07, 0x02)),
            "NEC" to IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC, 0x0E, 0xD5))
        )

        for ((label, expectedSignal) in testCases) {
            val encodedPayload = encodePatternToLearnedPayload(expectedSignal.pattern)
            val lenHi = ((encodedPayload.size ushr 8) and 0xFF).toByte()
            val lenLo = (encodedPayload.size and 0xFF).toByte()
            val fullStream = byteArrayOf(
                0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(),
                0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(),
                lenHi, lenLo
            ) + encodedPayload

            // Feed via small irregular USB bulkTransfer chunks so FAx4 + FEx4 + length split across reads
            val assembler = ElkSmartUsbProtocol.LearnedPacketAssembler()
            var pos = 0
            val chunkSizes = intArrayOf(2, 3, 2, 2, 1, 5, 7, 11, 16)
            var sizeIdx = 0
            while (pos < fullStream.size) {
                val n = minOf(chunkSizes[sizeIdx % chunkSizes.size], fullStream.size - pos)
                assembler.feed(fullStream.copyOfRange(pos, pos + n), n)
                pos += n
                sizeIdx++
            }

            assertTrue("$label header should be parsed", assembler.headerParsed)
            assertEquals("$label expectedPayloadBytes", encodedPayload.size, assembler.expectedPayloadBytes)
            assertTrue("$label assembler should be complete", assembler.isComplete)
            assertEquals("$label timing count", expectedSignal.pattern.size, assembler.timings.size)

            for (i in expectedSignal.pattern.indices) {
                val expectedQuantized = (expectedSignal.pattern[i].toDouble() / ElkSmartUsbProtocol.TICK_US)
                    .roundToInt().coerceAtLeast(1) * ElkSmartUsbProtocol.TICK_US
                assertTrue(
                    "$label timing[$i] expected ~$expectedQuantized, got ${assembler.timings[i]}",
                    abs(assembler.timings[i] - expectedQuantized) <= ElkSmartUsbProtocol.TICK_US
                )
            }

            val detectedHz = ElkSmartUsbProtocol.detectCarrierFrequencyHz(assembler.timings.toIntArray())
            assertEquals("Carrier detection mismatch for $label", expectedSignal.frequencyHz, detectedHz)
        }

        // Verify continuation payload containing 0xFA/0xFC/0xFE pulses (4000/4032/4064 us) is preserved
        // across captureElkSmartLearnLoop with a split FE FE FE FE header.
        val rca4000Byte = 250.toByte() // 0xFA -> 4000 us
        val collisionPayload = byteArrayOf(
            rca4000Byte, rca4000Byte, // 4000 us mark, 4000 us space
            0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), // 4032 us * 4 in continuation!
            0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), // 4064 us * 4 in continuation!
            0xFF.toByte(), 52 // 4080 + 832 = 4912 us
        )
        val chunks = listOf(
            byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte()),
            byteArrayOf(0xFE.toByte(), 0x00, collisionPayload.size.toByte()),
            collisionPayload.copyOfRange(0, 6),
            collisionPayload.copyOfRange(6, collisionPayload.size)
        )
        var readIdx = 0
        val now = AtomicLong(1000L)
        val captured = captureElkSmartLearnLoop(
            timeoutMs = 5_000L,
            isCancelled = { false },
            nowMs = { now.get() }
        ) {
            if (readIdx < chunks.size) {
                val c = chunks[readIdx++]
                now.addAndGet(5L)
                c to c.size
            } else {
                ByteArray(64) to -1
            }
        }
        assertArrayEquals(
            intArrayOf(4000, 4000, 4032, 4032, 4032, 4032, 4064, 4064, 4064, 4064, 4912),
            captured
        )
        assertEquals(chunks.size, readIdx)
    }

    @Test
    fun multiCategoryPermissiveDatabaseAndControllerWorkEndToEndAcrossAllCategories() {
        val allProfiles = ApplianceCategory.values().flatMap { IrDatabase.profilesFor(it) }
        assertTrue("Expected >= 250 templates, got ${allProfiles.size}", allProfiles.size >= 250)

        // All 5 categories must have brand groups and non-empty templates
        for (category in ApplianceCategory.values()) {
            val groups = IrDatabase.brandGroupsFor(category)
            assertTrue("Category ${category.name} should have brand groups", groups.isNotEmpty())
            assertTrue("Category ${category.name} should have profiles", IrDatabase.profilesFor(category).isNotEmpty())
        }

        val tclTvCount = IrDatabase.brandGroupsFor(ApplianceCategory.TV).toMap()["TCL"]?.size ?: 0
        assertTrue("Expected >= 24 TCL TV templates, got $tclTvCount", tclTvCount >= 24)

        // Verify all 36 legacy IDs resolve to their expected categories
        val expectedLegacyCategories = mapOf(
            "tv_tcl" to ApplianceCategory.TV,
            "tv_samsung" to ApplianceCategory.TV,
            "tv_coocaa" to ApplianceCategory.TV,
            "tv_devant" to ApplianceCategory.TV,
            "tv_astron" to ApplianceCategory.TV,
            "tv_sony" to ApplianceCategory.TV,
            "tv_philips" to ApplianceCategory.TV,
            "tv_generic" to ApplianceCategory.TV,
            "tv_sharp" to ApplianceCategory.TV,
            "tv_xiaomi" to ApplianceCategory.TV,
            "ac_carrier" to ApplianceCategory.AIR_CONDITIONER,
            "ac_daikin" to ApplianceCategory.AIR_CONDITIONER,
            "ac_lg" to ApplianceCategory.AIR_CONDITIONER,
            "ac_samsung" to ApplianceCategory.AIR_CONDITIONER,
            "ac_midea" to ApplianceCategory.AIR_CONDITIONER,
            "ac_panasonic" to ApplianceCategory.AIR_CONDITIONER,
            "ac_tcl" to ApplianceCategory.AIR_CONDITIONER,
            "ac_koppel" to ApplianceCategory.AIR_CONDITIONER,
            "ac_condura" to ApplianceCategory.AIR_CONDITIONER,
            "ac_kolin" to ApplianceCategory.AIR_CONDITIONER,
            "ac_gree" to ApplianceCategory.AIR_CONDITIONER,
            "ac_haier" to ApplianceCategory.AIR_CONDITIONER,
            "fan_asahi" to ApplianceCategory.FAN,
            "fan_standard" to ApplianceCategory.FAN,
            "fan_kdk" to ApplianceCategory.FAN,
            "fan_dowell" to ApplianceCategory.FAN,
            "audio_samsung" to ApplianceCategory.AUDIO,
            "audio_sony" to ApplianceCategory.AUDIO,
            "audio_lg" to ApplianceCategory.AUDIO,
            "audio_konzert" to ApplianceCategory.AUDIO,
            "stb_cignal" to ApplianceCategory.SET_TOP_BOX,
            "stb_skycable" to ApplianceCategory.SET_TOP_BOX,
            "stb_dtv" to ApplianceCategory.SET_TOP_BOX,
            "stb_affordabox" to ApplianceCategory.SET_TOP_BOX,
            "stb_tvplus" to ApplianceCategory.SET_TOP_BOX,
            "stb_gsat" to ApplianceCategory.SET_TOP_BOX
        )
        assertEquals(36, expectedLegacyCategories.size)
        expectedLegacyCategories.forEach { (id, expectedCat) ->
            val profile = IrDatabase.findProfile(id)
            assertNotNull("Legacy profile missing: $id", profile)
            assertEquals("Wrong category for $id", expectedCat, profile!!.category)
        }

        // End-to-end IrBlasterController verification across all 5 categories
        val tx = RecordingIrTransmitter()
        val controller = IrBlasterController(tx, IrDatabase.findProfile("tv_tcl")!!)
        assertEquals(SendResult.Ok, controller.sendKey(RemoteKey.POWER))
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.VOL_UP))

        controller.profile = IrDatabase.findProfile("fan_asahi")!!
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.FAN_POWER))
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.FAN_OSCILLATE))

        controller.profile = IrDatabase.findProfile("audio_samsung")!!
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.MUTE))

        controller.profile = IrDatabase.findProfile("stb_cignal")!!
        assertEquals(SendResult.Ok, controller.sendKey(RemoteKey.CH_UP))

        // Stateful AC control + discrete action
        val acProfile = IrDatabase.findProfile("ac_carrier")!!
        assertTrue(acProfile.usesStatefulAc)
        controller.profile = acProfile
        assertEquals(SendResult.Ok, controller.sendAcState(true, 22, AcMode.COOL, AcFanSpeed.AUTO))
        assertEquals(SendResult.Ok, controller.sendAcState(true, 25, AcMode.COOL, AcFanSpeed.HIGH))
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.AC_SWING))

        assertEquals(9, tx.sent.size)
        val acSig1 = IrSignal(tx.sent[6].frequencyHz, tx.sent[6].pattern)
        val acSig2 = IrSignal(tx.sent[7].frequencyHz, tx.sent[7].pattern)
        assertNotEquals("Different AC temp/fan must produce distinct IR signals", acSig1, acSig2)

        // Verify permissive license metadata when workspace assets/docs are reachable
        val dbFile = listOf(
            File("app/src/main/assets/ir_database.json"),
            File("src/main/assets/ir_database.json"),
            File("../app/src/main/assets/ir_database.json")
        ).firstOrNull { it.isFile }
        if (dbFile != null) {
            val json = JSONObject(dbFile.readText(Charsets.UTF_8))
            assertEquals(1, json.getInt("schemaVersion"))
            assertEquals("CC0-1.0", json.getString("license"))
        }

        val licenseDoc = listOf(
            File("ASSETS_LICENSE.md"),
            File("../ASSETS_LICENSE.md")
        ).firstOrNull { it.isFile }
        if (licenseDoc != null) {
            val text = licenseDoc.readText(Charsets.UTF_8)
            assertTrue(text.contains("CC0-1.0"))
            assertFalse("Must not rely on GPL-3.0 code", text.contains("licensed under GPL-3.0"))
        }
    }

    private fun encodePatternToLearnedPayload(pattern: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (us in pattern) {
            val ticks = (us.toDouble() / ElkSmartUsbProtocol.TICK_US).roundToInt().coerceAtLeast(1)
            var ffCount = ticks / 255
            var rem = ticks % 255
            if (rem == 0 && ffCount > 0) {
                ffCount--
                rem = 254
            }
            repeat(ffCount) { out.write(0xFF) }
            out.write(rem)
        }
        return out.toByteArray()
    }

    private fun assertValid62Plus1Chunks(frames: List<ByteArray>) {
        assertTrue("Transmit frames must not be empty", frames.isNotEmpty())
        for (i in 0 until frames.size - 1) {
            val f = frames[i]
            assertEquals("Non-final chunk $i must be 63 bytes", 63, f.size)
            assertEquals("Checksum mismatch on chunk $i", ElkSmartUsbProtocol.checksum62(f, 0, 62), f[62])
        }
        val last = frames.last()
        assertTrue("Final chunk size out of range: ${last.size}", last.size in 1..63)
        if (last.size == 63) {
            assertEquals("Checksum mismatch on final 63-byte chunk", ElkSmartUsbProtocol.checksum62(last, 0, 62), last[62])
        }
    }

    private fun reassemblePayloadStream(frames: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        for (i in frames.indices) {
            val f = frames[i]
            if (f.size == 63) {
                out.write(f, 0, 62)
            } else {
                out.write(f, 0, f.size)
            }
        }
        return out.toByteArray()
    }

    private fun findTripleFF(bytes: ByteArray): Int {
        for (i in 0 until bytes.size - 2) {
            if ((bytes[i].toInt() and 0xFF) == 0xFF &&
                (bytes[i + 1].toInt() and 0xFF) == 0xFF &&
                (bytes[i + 2].toInt() and 0xFF) == 0xFF
            ) {
                return i
            }
        }
        return -1
    }
}
