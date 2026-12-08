package com.harold.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ChallengerIrUpdateTest {

    // ---- 1. ElkSmartUsbProtocol: HufMZip, WAVZip, 62+1, LearnedPacketAssembler, Carrier, Lock ----

    @Test
    fun hufMZipHandlesBoundaryPayloadsHighEntropyAndBitPackingBoundaries() {
        // 1-byte inputs
        for (b in listOf(0x00, 0x42, 0xFF)) {
            val single = byteArrayOf(b.toByte())
            val compressed = ElkSmartUsbProtocol.compressHuffman(single)
            assertArrayEquals(single, ElkSmartUsbProtocol.decompressHuffman(compressed))
        }

        // Single symbol repeated 300 times (weight > 255)
        val single300 = ByteArray(300) { 0xE5.toByte() }
        assertArrayEquals(
            single300,
            ElkSmartUsbProtocol.decompressHuffman(ElkSmartUsbProtocol.compressHuffman(single300))
        )

        // All 256 byte values (wire symbolCount == 0x00 meaning 256)
        val all256 = ByteArray(256) { it.toByte() }
        val hufAll256 = ElkSmartUsbProtocol.compressHuffman(all256)
        assertEquals(0, hufAll256[2].toInt() and 0xFF)
        assertArrayEquals(all256, ElkSmartUsbProtocol.decompressHuffman(hufAll256))

        // Incompressible / high-entropy payloads (where HufMZip > input size)
        val rng = Random(20261208L)
        for (len in listOf(1, 7, 8, 9, 15, 16, 17, 63, 64, 65, 255, 256, 512, 1024)) {
            val raw = ByteArray(len).also { rng.nextBytes(it) }
            val compressed = ElkSmartUsbProtocol.compressHuffman(raw)
            assertArrayEquals("HufMZip round-trip failed for len=$len", raw, ElkSmartUsbProtocol.decompressHuffman(compressed))
        }

        // Exact multiple-of-8 bit boundary vs non-multiple (2 balanced symbols -> 1 bit/symbol)
        val bits8 = ByteArray(8) { if (it % 2 == 0) 0x11 else 0x22 }
        val hufBits8 = ElkSmartUsbProtocol.compressHuffman(bits8)
        assertEquals(3 + 2 * 3 + 1, hufBits8.size)
        assertArrayEquals(bits8, ElkSmartUsbProtocol.decompressHuffman(hufBits8))

        val bits9 = ByteArray(9) { if (it % 2 == 0) 0x11 else 0x22 }
        val hufBits9 = ElkSmartUsbProtocol.compressHuffman(bits9)
        assertEquals(3 + 2 * 3 + 2, hufBits9.size)
        assertArrayEquals(bits9, ElkSmartUsbProtocol.decompressHuffman(hufBits9))
    }

    @Test
    fun wavZipEscapesLeb128BoundaryTicksProtects1TickLiteralsAndHandlesOddPatterns() {
        // 1..23 us literal pulses clamp to >= 2 ticks (>= 0x02) so they never collide with 0x00/0x01
        for (us in listOf(1, 16, 23, 24, 31, 32)) {
            val lit = ElkSmartUsbProtocol.encodeLiteralTick(us)
            assertTrue("Literal $us us must not emit 0x00 or 0x01", (lit[0].toInt() and 0xFF) >= 2)
        }

        // LEB128 boundary ticks: 127, 128, 255 (4080 us -> 0xFE 0x01), 16383 (0xFE 0x7F), 16384
        for (ticks in listOf(127, 128, 255, 16383, 16384)) {
            val enc = ElkSmartUsbProtocol.encodeTick(ticks * ElkSmartUsbProtocol.TICK_US)
            assertTrue("LEB128 tick $ticks must escape 0xFF", enc.none { (it.toInt() and 0xFF) == 0xFF })
        }

        // Odd-length pattern (1 element and 3 elements)
        val wav1 = ElkSmartUsbProtocol.compressPulses(intArrayOf(9000))
        assertTrue(wav1.size > 7)
        val wav3 = ElkSmartUsbProtocol.compressPulses(intArrayOf(9000, 4500, 562))
        assertTrue(wav3.size > 7)
    }

    @Test
    fun learnedPacketAssemblerHandles1ByteFragmentsSplitLenBytesCollisionsAndMultiCarry() {
        val payload = byteArrayOf(
            0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), // 4000 us * 4
            0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), 0xFC.toByte(), // 4032 us * 4
            0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), // 4064 us * 4
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 10             // 4080*3 + 160 = 12400 us
        )
        val fullStream = byteArrayOf(
            0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(),
            0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(),
            0x00, payload.size.toByte()
        ) + payload

        // 1-byte-at-a-time streaming
        val asm1 = ElkSmartUsbProtocol.LearnedPacketAssembler()
        for (b in fullStream) {
            asm1.feed(byteArrayOf(b), 1)
        }
        assertTrue(asm1.headerParsed)
        assertEquals(payload.size, asm1.expectedPayloadBytes)
        assertTrue(asm1.isComplete)
        assertArrayEquals(
            intArrayOf(
                4000, 4000, 4000, 4000,
                4032, 4032, 4032, 4032,
                4064, 4064, 4064, 4064,
                12_400
            ),
            asm1.timings.toIntArray()
        )

        // Split header where bytes [4..5] (lenHi, lenLo) arrive in the next chunk after FEx4
        val asmSplit = ElkSmartUsbProtocol.LearnedPacketAssembler()
        assertEquals(0, asmSplit.feed(byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte())))
        assertFalse(asmSplit.headerParsed)
        assertEquals(0, asmSplit.feed(byteArrayOf(0x00)))
        assertFalse(asmSplit.headerParsed)
        asmSplit.feed(byteArrayOf(payload.size.toByte()) + payload)
        assertTrue(asmSplit.headerParsed)
        assertTrue(asmSplit.isComplete)
        assertArrayEquals(asm1.timings.toIntArray(), asmSplit.timings.toIntArray())
    }

    @Test
    fun detectCarrierFrequencyHandlesRcaVsSamsung32BoundariesAndShortNoisyPatterns() {
        val rcaData = buildList {
            repeat(8) { idx ->
                add(500)
                add(if (idx % 2 == 0) 1000 else 2000)
            }
            add(500)
        }
        // 4300/4300 is upper inclusive RCA boundary -> 56 kHz
        assertEquals(56_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz((listOf(4300, 4300) + rcaData).toIntArray()))
        // 4350/4350 and 4500/4500 belong to Samsung32 -> 38 kHz
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz((listOf(4350, 4350) + rcaData).toIntArray()))
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz((listOf(4500, 4500) + rcaData).toIntArray()))

        // Short noisy patterns (< 8 data spaces) do not crash and fall back to 38 kHz
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(intArrayOf(4000, 4000, 500, 1000, 500)))
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(intArrayOf(500, 500)))
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(intArrayOf()))
    }

    @Test
    fun bug_elkSmartUsbLockRejectsConcurrentCaptureSessionsWhileCapturing() {
        assertTrue(ElkSmartUsbLock.beginCaptureSession(200L))
        ElkSmartUsbLock.unlockAfterCaptureSetup()
        assertTrue(ElkSmartUsbLock.capturing)

        val secondAcquired = AtomicBoolean(false)
        val done = CountDownLatch(1)
        val thread2 = Thread {
            val ok = ElkSmartUsbLock.beginCaptureSession(60L)
            secondAcquired.set(ok)
            if (ok) {
                ElkSmartUsbLock.endCaptureSessionAndUnlock()
            }
            done.countDown()
        }
        thread2.start()
        assertTrue(done.await(2, TimeUnit.SECONDS))

        if (ElkSmartUsbLock.capturing) {
            ElkSmartUsbLock.lockForCaptureTeardown()
            ElkSmartUsbLock.endCaptureSessionAndUnlock()
        }

        assertFalse(
            "beginCaptureSession() must wait/fail while another capture session is active",
            secondAcquired.get()
        )
    }

    @Test
    fun elkSmartUsbLockStressConcurrentOperationsDoNotDeadlock() {
        val operationsOk = AtomicInteger(0)
        repeat(10) {
            assertTrue(ElkSmartUsbLock.beginCaptureSession(200L))
            ElkSmartUsbLock.unlockAfterCaptureSetup()

            val txWaiter = Thread {
                if (ElkSmartUsbLock.tryAcquireForOperation(250L)) {
                    operationsOk.incrementAndGet()
                    ElkSmartUsbLock.releaseOperation()
                }
            }
            txWaiter.start()
            Thread.sleep(15L)

            ElkSmartUsbLock.lockForCaptureTeardown()
            ElkSmartUsbLock.endCaptureSessionAndUnlock()
            txWaiter.join(1000L)
            assertFalse("Waiter thread deadlocked", txWaiter.isAlive)
        }
        assertTrue("Expected waiters to unblock after capture end", operationsOk.get() >= 8)
    }

    // ---- 2. IrProtocol Reference-Differential & IrDatabase Stress Scan ----

    @Test
    fun referenceDifferentialCheckForRca56Rca38NecExtAndRc6() {
        // RCA_56: 56kHz, 4000/4000 leader, 24 MSB bits (addr4, cmd8, ~addr4, ~cmd8), 500us mark, 1000/2000 spaces, 500us stop
        val rca56 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_56, address = 0x0E, command = 0x2A, repeats = 1))
        assertEquals(56_000, rca56.frequencyHz)
        assertEquals(51, rca56.pattern.size)
        assertEquals(4000, rca56.pattern[0])
        assertEquals(4000, rca56.pattern[1])
        assertEquals(500, rca56.pattern[50])
        var decodedRca = 0
        for (bit in 0 until 24) {
            assertEquals(500, rca56.pattern[2 + bit * 2])
            val space = rca56.pattern[2 + bit * 2 + 1]
            decodedRca = (decodedRca shl 1) or if (space == 2000) 1 else 0
        }
        assertEquals(0xE2A1D5, decodedRca)

        // RCA_38 matches RCA_56 timings at 38 kHz
        val rca38 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RCA_38, address = 0x0E, command = 0x2A, repeats = 1))
        assertEquals(38_000, rca38.frequencyHz)
        assertArrayEquals(rca56.pattern, rca38.pattern)

        // NEC_EXT: 16-bit address (b0=low, b1=high) without forced ~addr, followed by cmd and ~cmd (LSB-first)
        val necExt = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC_EXT, address = 0xEAC7, command = 0x17))
        assertEquals(38_000, necExt.frequencyHz)
        val necBytes = IntArray(4)
        for (bit in 0 until 32) {
            assertEquals(562, necExt.pattern[2 + bit * 2])
            val isOne = necExt.pattern[2 + bit * 2 + 1] == 1687
            if (isOne) necBytes[bit / 8] = necBytes[bit / 8] or (1 shl (bit % 8))
        }
        assertArrayEquals(intArrayOf(0xC7, 0xEA, 0x17, 0xE8), necBytes)

        // RC6: 36 kHz, 2666/889 leader, total signal energy positive & toggle alters waveform
        val rc6a = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RC6, address = 0x04, command = 0x0C), toggle = false)
        val rc6b = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RC6, address = 0x04, command = 0x0C), toggle = true)
        assertEquals(36_000, rc6a.frequencyHz)
        assertEquals(2666, rc6a.pattern[0])
        assertEquals(889, rc6a.pattern[1])
        assertNotEquals(rc6a, rc6b)
        assertEquals(rc6a.pattern.sum(), rc6b.pattern.sum())
    }

    @Test
    fun bug_noActionBitWidthOverflowOrSignalCollisionWithinAnyDatabaseProfile() {
        val allProfiles = ApplianceCategory.values().flatMap { IrDatabase.profilesFor(it) }
        assertTrue(allProfiles.size >= 250)

        val violations = mutableListOf<String>()
        for (profile in allProfiles) {
            val encodedSignals = mutableMapOf<IrSignal, IrAction>()
            for ((action, spec) in profile.actions) {
                if (spec is IrFrameSpec.Standard) {
                    when (spec.encoding) {
                        IrEncoding.RC5 -> {
                            if (spec.address !in 0..0x1F) {
                                violations.add("${profile.id}/${action.name}: RC5 address ${spec.address} exceeds 5 bits (0..31)")
                            }
                            if (spec.command !in 0..0x3F) {
                                violations.add("${profile.id}/${action.name}: RC5 command ${spec.command} exceeds 6 bits (0..63)")
                            }
                        }
                        IrEncoding.SONY_SIRC_12 -> {
                            if (spec.address !in 0..0x1F) {
                                violations.add("${profile.id}/${action.name}: SONY_SIRC_12 address 0x${spec.address.toString(16)} exceeds 5 bits (0..0x1F)")
                            }
                            if (spec.command !in 0..0x7F) {
                                violations.add("${profile.id}/${action.name}: SONY_SIRC_12 command ${spec.command} exceeds 7 bits (0..127)")
                            }
                        }
                        IrEncoding.SONY_SIRC_15 -> {
                            if (spec.address !in 0..0xFF) {
                                violations.add("${profile.id}/${action.name}: SONY_SIRC_15 address ${spec.address} exceeds 8 bits")
                            }
                            if (spec.command !in 0..0x7F) {
                                violations.add("${profile.id}/${action.name}: SONY_SIRC_15 command ${spec.command} exceeds 7 bits")
                            }
                        }
                        IrEncoding.RCA_56, IrEncoding.RCA_38 -> {
                            if (spec.address !in 0..0x0F) {
                                violations.add("${profile.id}/${action.name}: RCA address ${spec.address} exceeds 4 bits (0..15)")
                            }
                        }
                        else -> Unit
                    }
                }

                val sig = IrProtocol.encode(spec, toggle = false)
                assertTrue("${profile.id}/${action.name} freq out of range", sig.frequencyHz in 20_000..60_000)
                assertTrue("${profile.id}/${action.name} empty pattern", sig.pattern.isNotEmpty())
                assertTrue("${profile.id}/${action.name} non-positive pulse", sig.pattern.all { it > 0 })

                val prior = encodedSignals.put(sig, action)
                if (prior != null) {
                    violations.add("${profile.id}: actions ${prior.name} and ${action.name} encode to identical IrSignal")
                }
            }
        }
        assertTrue(
            "Found ${violations.size} protocol encoding violations in ir_database.json:\n" +
                violations.take(20).joinToString("\n"),
            violations.isEmpty()
        )
    }

    @Test
    fun databaseHasZeroProbonopdOrGplAssetsAndAllLegacyIdsIntact() {
        val dbFile = listOf(
            File("app/src/main/assets/ir_database.json"),
            File("../app/src/main/assets/ir_database.json")
        ).firstOrNull { it.isFile }
        assertNotNull("Expected ir_database.json on disk", dbFile)
        val raw = dbFile!!.readText(Charsets.UTF_8)
        assertFalse(raw.contains("probonopd/irdb\""))
        assertFalse(raw.contains("\"GPL-3.0"))

        val legacyIds = listOf(
            "tv_tcl", "tv_samsung", "tv_coocaa", "tv_devant", "tv_astron", "tv_sony", "tv_philips",
            "tv_generic", "tv_sharp", "tv_xiaomi",
            "ac_carrier", "ac_daikin", "ac_lg", "ac_samsung", "ac_midea", "ac_panasonic", "ac_tcl",
            "ac_koppel", "ac_condura", "ac_kolin", "ac_gree", "ac_haier",
            "fan_asahi", "fan_standard", "fan_kdk", "fan_dowell",
            "audio_samsung", "audio_sony", "audio_lg", "audio_konzert",
            "stb_cignal", "stb_skycable", "stb_dtv", "stb_affordabox", "stb_tvplus", "stb_gsat"
        )
        legacyIds.forEach { assertNotNull("Missing legacy ID $it", IrDatabase.findProfile(it)) }
    }

    // ---- 3. IrSetupState & IrSetupHelpers ----

    @Test
    fun irSetupStateAndHelpersCoverAllBoundaryCasesAndAllDatabaseProfiles() {
        val initial = IrSetupUiState()
        assertEquals(initial, IrSetupReducer.stepTemplate(initial, -1))
        assertEquals(initial, IrSetupReducer.stepTemplate(initial, 1))
        assertNull(IrSetupReducer.goBack(initial))

        val brandStep = IrSetupReducer.selectCategory(initial, ApplianceCategory.TV)
        assertEquals(IrDatabase.brandGroupsFor(ApplianceCategory.TV), IrSetupReducer.filteredBrands(IrSetupReducer.updateBrandSearch(brandStep, "")))
        assertEquals(IrDatabase.brandGroupsFor(ApplianceCategory.TV), IrSetupReducer.filteredBrands(IrSetupReducer.updateBrandSearch(brandStep, "   ")))
        assertTrue(IrSetupReducer.filteredBrands(IrSetupReducer.updateBrandSearch(brandStep, "__nonexistent_brand__")).isEmpty())
        assertEquals(IrSetupStep.CATEGORY, IrSetupReducer.goBack(brandStep)?.step)

        val testStep = IrSetupReducer.selectBrand(brandStep, "TCL")
        val wrapped = IrSetupReducer.stepTemplate(testStep, -1)
        assertEquals(testStep.templates.size - 1, wrapped.templateIndex)
        assertEquals(IrSetupStep.BRAND, IrSetupReducer.goBack(wrapped)?.step)

        // Every profile across all 400 templates encodes test actions and materializes CustomIrRemote cleanly
        val allProfiles = ApplianceCategory.values().flatMap { IrDatabase.profilesFor(it) }
        for (p in allProfiles) {
            for (action in IrSetupHelpers.testActionsFor(p.category)) {
                val sig = IrSetupHelpers.encodeTestAction(p, action)
                assertNotNull("${p.id} missing test action ${action.name}", sig)
                assertTrue(sig!!.frequencyHz in 20_000..60_000)
                assertTrue(sig.pattern.isNotEmpty())
            }
            val remote = IrSetupHelpers.buildCustomIrRemoteForProfile(p)
            assertTrue("${p.id} produced empty CustomIrRemote", remote.buttons.isNotEmpty())
            if (p.usesStatefulAc) {
                assertTrue(remote.buttons.any { it.label == "Power On" })
                assertTrue(remote.buttons.any { it.label == "Power Off" })
                assertTrue(remote.buttons.any { it.label == "Cool 24°C" })
            }
        }
    }
}
