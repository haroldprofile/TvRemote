package com.harold.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class IrLearningReceiverTest {

    @Test
    fun assemblerStripsSplitLearnHeaderAndPreservesContinuationCollisions() {
        val assembler = ElkSmartUsbProtocol.LearnedPacketAssembler()

        // Leading FAx4 status echo split across 2 reads, then FEx4 + 2-byte length split across 3 reads
        assertEquals(0, assembler.feed(byteArrayOf(0xFA.toByte(), 0xFA.toByte())))
        assertFalse(assembler.headerParsed)
        assertEquals(0, assembler.feed(byteArrayOf(0xFA.toByte(), 0xFA.toByte())))
        assertFalse(assembler.headerParsed)

        assertEquals(0, assembler.feed(byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte())))
        assertFalse(assembler.headerParsed)
        assertEquals(0, assembler.feed(byteArrayOf(0xFE.toByte(), 0x00)))
        assertFalse(assembler.headerParsed)
        // Length = 10 payload bytes; first 2 payload bytes follow immediately (35*16=560, 70*16=1120)
        val decoded1 = assembler.feed(byteArrayOf(0x0A, 35, 70))
        assertTrue(assembler.headerParsed)
        assertEquals(10, assembler.expectedPayloadBytes)
        assertEquals(2, decoded1)
        assertFalse(assembler.isComplete)

        // Continuation chunks contain FAx4 (4000 us * 4) and FEx4 (4064 us * 4) which MUST NOT be stripped!
        val decoded2 = assembler.feed(
            byteArrayOf(0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte())
        )
        assertEquals(4, decoded2)
        assertFalse(assembler.isComplete)

        val decoded3 = assembler.feed(
            byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte())
        )
        assertEquals(4, decoded3)
        assertTrue(assembler.isComplete)
        assertEquals(10, assembler.payloadBytesRead)

        assertArrayEquals(
            intArrayOf(560, 1120, 4000, 4000, 4000, 4000, 4064, 4064, 4064, 4064),
            assembler.timings.toIntArray()
        )
    }

    @Test
    fun assemblerHandlesRawStreamStartingWithPartialFaPrefixWithoutHeader() {
        val assembler = ElkSmartUsbProtocol.LearnedPacketAssembler()
        // 4000 us mark + 4000 us space + 496 us mark + 992 us space (no FEx4 header)
        assertEquals(0, assembler.feed(byteArrayOf(0xFA.toByte(), 0xFA.toByte())))
        assertFalse(assembler.headerParsed)

        val decoded = assembler.feed(byteArrayOf(0x1F, 0x3E))
        assertTrue(assembler.headerParsed)
        assertEquals(null, assembler.expectedPayloadBytes)
        assertEquals(4, decoded)
        assertArrayEquals(intArrayOf(4000, 4000, 496, 992), assembler.timings.toIntArray())
    }

    @Test
    fun decodeLearnedChunkStripsFex4HeaderOnlyAtStart() {
        val out = mutableListOf<Int>()
        val chunk1 = byteArrayOf(
            0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(),
            0x00, 0x06,
            35, 70
        )
        val carry1 = ElkSmartUsbProtocol.decodeLearnedChunk(chunk1, chunk1.size, 0, out)
        assertEquals(0, carry1)
        assertArrayEquals(intArrayOf(560, 1120), out.toIntArray())

        // Continuation chunk starts with FAx4: must be decoded as four 4000us pulses, NOT stripped!
        val chunk2 = byteArrayOf(0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte(), 0xFA.toByte())
        val carry2 = ElkSmartUsbProtocol.decodeLearnedChunk(chunk2, chunk2.size, carry1, out)
        assertEquals(0, carry2)
        assertArrayEquals(intArrayOf(560, 1120, 4000, 4000, 4000, 4000), out.toIntArray())
    }

    @Test
    fun learnLoopStopsOnExpectedPayloadLengthWithoutIdleWait() {
        val now = AtomicLong(1_000L)
        var reads = 0
        val chunks = listOf(
            byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0x00, 0x04),
            byteArrayOf(35, 70, 35, 105)
        )
        val result = captureElkSmartLearnLoop(
            timeoutMs = 5_000L,
            isCancelled = { false },
            nowMs = { now.get() }
        ) { timeout ->
            if (reads < chunks.size) {
                val c = chunks[reads++]
                now.addAndGet(5L)
                c to c.size
            } else {
                now.addAndGet(timeout.toLong())
                ByteArray(64) to -1
            }
        }
        assertArrayEquals(intArrayOf(560, 1120, 560, 1680), result)
        assertEquals("Should stop immediately after expectedPayloadBytes without extra timeout reads", 2, reads)
    }

    @Test
    fun learnLoopWaitsFor200msIdleGapAfterAtLeast4TimingsAndNotPrematurely() {
        val now = AtomicLong(0L)
        var step = 0
        val result = captureElkSmartLearnLoop(
            timeoutMs = 5_000L,
            isCancelled = { false },
            nowMs = { now.get() }
        ) { timeout ->
            when (step++) {
                // Only 2 timings initially
                0 -> {
                    now.addAndGet(10L)
                    byteArrayOf(35, 70) to 2
                }
                // Timeout while < 4 timings: must NOT abort
                1 -> {
                    now.addAndGet(timeout.toLong())
                    ByteArray(64) to -1
                }
                // Next 2 timings arrive (total 4 timings)
                2 -> {
                    now.addAndGet(10L)
                    byteArrayOf(35, 105) to 2
                }
                // Brief 100ms timeout (< 200ms idle gap): must NOT abort yet
                3 -> {
                    now.addAndGet(100L)
                    ByteArray(64) to -1
                }
                // Second frame arrives after 100ms gap
                4 -> {
                    now.addAndGet(10L)
                    byteArrayOf(35, 70) to 2
                }
                // Full >= 200ms idle timeout after >= 4 timings -> stops cleanly
                else -> {
                    now.addAndGet(timeout.toLong())
                    ByteArray(64) to -1
                }
            }
        }
        assertArrayEquals(intArrayOf(560, 1120, 560, 1680, 560, 1120), result)
    }

    @Test
    fun learnLoopRespectsCancelAndMaxTimings() {
        val cancelled = AtomicBoolean(false)
        val now = AtomicLong(0L)
        var reads = 0
        val cancelledResult = captureElkSmartLearnLoop(
            timeoutMs = 5_000L,
            isCancelled = { cancelled.get() },
            nowMs = { now.get() }
        ) {
            reads++
            cancelled.set(true)
            byteArrayOf(35, 70) to 2
        }
        assertEquals(1, reads)
        assertArrayEquals(intArrayOf(560, 1120), cancelledResult)

        // Cap at maxTimings = 6 even if more bytes arrive
        val capped = captureElkSmartLearnLoop(
            timeoutMs = 5_000L,
            maxTimings = 6,
            isCancelled = { false },
            nowMs = { now.incrementAndGet() }
        ) {
            ByteArray(16) { 35 } to 16
        }
        assertEquals(6, capped.size)
    }

    @Test
    fun usbLockSupportsNonBlockingCancelAndBusyWaitDuringCapture() {
        assertTrue(ElkSmartUsbLock.beginCaptureSession())
        ElkSmartUsbLock.unlockAfterCaptureSetup()
        assertTrue(ElkSmartUsbLock.capturing)

        // Transmit/handshake attempt while capture is in read loop times out cleanly at ~50ms
        val startMs = System.currentTimeMillis()
        assertFalse(ElkSmartUsbLock.tryAcquireForOperation(50L))
        assertFalse(ElkSmartUsbLock.beginCaptureSession(40L))
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Expected non-stalling wait, took ${elapsedMs}ms", elapsedMs < 400L)

        // A waiter on tryAcquireForOperation(500L) unblocks immediately when capture ends
        val acquiredAfterCancel = AtomicBoolean(false)
        val waiterStarted = CountDownLatch(1)
        val waiterDone = CountDownLatch(1)
        val t = Thread {
            waiterStarted.countDown()
            val ok = ElkSmartUsbLock.tryAcquireForOperation(500L)
            acquiredAfterCancel.set(ok)
            if (ok) ElkSmartUsbLock.releaseOperation()
            waiterDone.countDown()
        }
        t.start()
        assertTrue(waiterStarted.await(1, TimeUnit.SECONDS))
        Thread.sleep(25L)
        ElkSmartUsbLock.lockForCaptureTeardown()
        ElkSmartUsbLock.endCaptureSessionAndUnlock()
        assertTrue(waiterDone.await(1, TimeUnit.SECONDS))
        assertTrue(acquiredAfterCancel.get())
        assertFalse(ElkSmartUsbLock.capturing)
    }

    @Test
    fun detectCarrierFrequencyClassifiesAllSupportedProtocolsWithoutRcaSamsungCollision() {
        // Header override takes precedence when valid
        assertEquals(42_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(intArrayOf(9000, 4500, 560, 560), 42_000))
        // Out-of-range header override falls back to timing classification
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(intArrayOf(9000, 4500, 560, 560), 90_000))

        // RCA 56 kHz pattern (4000/4000 leader, 500 mark, 1000/2000 spaces)
        val rca56Pattern = buildList {
            add(4000)
            add(4000)
            repeat(24) { bit ->
                add(500)
                add(if (bit % 2 == 0) 1000 else 2000)
            }
            add(500)
        }.toIntArray()
        assertEquals(56_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(rca56Pattern))

        // Samsung32 (4500/4500 leader, 560/1690 spaces) MUST resolve to 38 kHz, never 56 kHz
        val samsung = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SAMSUNG32, 0x07, 0x02))
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(samsung.pattern))

        // NEC -> 38 kHz
        val nec = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.NEC, 0x0E, 0x10))
        assertEquals(38_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(nec.pattern))

        // Sony SIRC -> 40 kHz
        val sony = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.SONY_SIRC_12, 0x01, 0x15))
        assertEquals(40_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(sony.pattern))

        // Kaseikyo -> 37 kHz
        val kaseikyo = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.KASEIKYO, 0x0010, 0x3D))
        assertEquals(37_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(kaseikyo.pattern))

        // RC6 -> 36 kHz
        val rc6 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RC6, 0x00, 0x0C))
        assertEquals(36_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(rc6.pattern))

        // RC5 -> 36 kHz
        val rc5 = IrProtocol.encode(IrFrameSpec.Standard(IrEncoding.RC5, 0x00, 0x0C))
        assertEquals(36_000, ElkSmartUsbProtocol.detectCarrierFrequencyHz(rc5.pattern))
    }

    @Test
    fun learningCapabilityPolicyMessagesReflectDongleState() {
        val elkSmart = IrDongleState(
            attached = true,
            kind = IrDongleKind.USB_OTG,
            deviceName = "Smart IR Blaster",
            supportsLearning = true,
            vendorId = 0x045C,
            productId = 0x02AA
        )
        assertTrue(AndroidIrLearningReceiver.isLearningSupported(elkSmart))
        assertTrue(AndroidIrLearningReceiver.capabilityMessage(elkSmart).contains("Smart IR Blaster"))

        val txOnly = IrDongleState(
            attached = true,
            kind = IrDongleKind.AUDIO_JACK,
            deviceName = "Audio IR",
            supportsLearning = false
        )
        assertFalse(AndroidIrLearningReceiver.isLearningSupported(txOnly))
        assertEquals(AndroidIrLearningReceiver.TRANSMIT_ONLY_MESSAGE, AndroidIrLearningReceiver.capabilityMessage(txOnly))
    }
}
