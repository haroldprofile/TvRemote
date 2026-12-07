package com.harold.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomIrRemoteTest {

    private class FakeIrTransmitter(
        var emitterPresent: Boolean = true,
        var transmitResult: Boolean = true
    ) : IrTransmitter {
        val transmissions = mutableListOf<IrSignal>()
        override fun hasEmitter(): Boolean = emitterPresent
        override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean {
            transmissions.add(IrSignal(frequencyHz, pattern.copyOf()))
            return transmitResult
        }
    }

    @Test
    fun customIrButtonStructuralEqualityUsesPatternContents() {
        val a = CustomIrButton("b1", "Power", 38_000, intArrayOf(9000, 4500, 560), CustomIrButtonRole.POWER)
        val b = CustomIrButton("b1", "Power", 38_000, intArrayOf(9000, 4500, 560), CustomIrButtonRole.POWER)
        val c = CustomIrButton("b1", "Power", 38_000, intArrayOf(9000, 4500, 1680), CustomIrButtonRole.POWER)

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }

    @Test
    fun codecRoundTripAndValidation() {
        val remote = CustomIrRemote(
            id = "custom_1",
            name = "Living Room Fan",
            applianceType = "Fan",
            columns = 2,
            buttons = listOf(
                CustomIrButton("p1", "Power", 38_000, intArrayOf(9000, 4500, 562, 562), CustomIrButtonRole.POWER),
                CustomIrButton("s1", "Speed", 38_000, intArrayOf(9000, 4500, 562, 1687), CustomIrButtonRole.CUSTOM)
            )
        )

        val singleJson = CustomIrCodec.exportRemote(remote)
        val importedSingle = CustomIrCodec.importRemotes(singleJson).getOrThrow()
        assertEquals(listOf(remote), importedSingle)

        val multiJson = CustomIrCodec.exportRemotes(listOf(remote))
        val importedMulti = CustomIrCodec.importRemotes(multiJson).getOrThrow()
        assertEquals(listOf(remote), importedMulti)

        // Bare remote object without wrapper
        val bareJson = """
            {
              "id": "bare_1",
              "name": "Soundbar",
              "applianceType": "Audio",
              "columns": 3,
              "buttons": [
                {"id": "b1", "label": "Mute", "frequencyHz": 38000, "pattern": [4500, 4500, 560], "role": "VOLUME"}
              ]
            }
        """.trimIndent()
        val importedBare = CustomIrCodec.importRemotes(bareJson).getOrThrow()
        assertEquals(1, importedBare.size)
        assertEquals("Soundbar", importedBare[0].name)
        assertEquals(CustomIrButtonRole.VOLUME, importedBare[0].buttons[0].role)

        // Reject invalid inputs
        assertTrue(CustomIrCodec.importRemotes("").isFailure)
        assertTrue(CustomIrCodec.importRemotes("{not json").isFailure)
        assertTrue(CustomIrCodec.importRemotes("""{"schemaVersion":99,"remote":{"name":"X","columns":2,"buttons":[]}}""").isFailure)
        assertTrue(CustomIrCodec.importRemotes("""{"schemaVersion":1,"remote":{"name":"  ","columns":2,"buttons":[]}}""").isFailure)
        assertTrue(CustomIrCodec.importRemotes("""{"schemaVersion":1,"remote":{"name":"X","columns":5,"buttons":[]}}""").isFailure)
        assertTrue(CustomIrCodec.importRemotes("""{"schemaVersion":1,"remote":{"name":"X","columns":0,"buttons":[]}}""").isFailure)
        assertTrue(
            CustomIrCodec.importRemotes(
                """{"schemaVersion":1,"remote":{"name":"X","columns":2,"buttons":[{"label":"Power","frequencyHz":15000,"pattern":[9000]}]}}"""
            ).isFailure
        )
        assertTrue(
            CustomIrCodec.importRemotes(
                """{"schemaVersion":1,"remote":{"name":"X","columns":2,"buttons":[{"label":"Power","frequencyHz":38000,"pattern":[]}]}}"""
            ).isFailure
        )
        assertTrue(
            CustomIrCodec.importRemotes(
                """{"schemaVersion":1,"remote":{"name":"X","columns":2,"buttons":[{"label":"Power","frequencyHz":38000,"pattern":[9000,0]}]}}"""
            ).isFailure
        )
    }

    @Test
    fun signalParserHandlesRawProntoAndStandardProtocols() {
        val raw = IrSignalParser.parseMicrosecondPattern("9000, 4500; 560 1690\n560").getOrThrow()
        assertArrayEquals(intArrayOf(9000, 4500, 560, 1690, 560), raw)
        assertTrue(IrSignalParser.parseMicrosecondPattern("").isFailure)
        assertTrue(IrSignalParser.parseMicrosecondPattern("9000, -10").isFailure)
        assertTrue(IrSignalParser.parseMicrosecondPattern("9000, abc").isFailure)

        // Standard 38 kHz NEC-like 0000 Pronto Hex (divider 0x006D = 109 -> ~38029 Hz)
        val pronto = "0000 006D 0002 0000 0156 00AB 0016 0016"
        val parsedPronto = IrSignalParser.parseProntoHex(pronto).getOrThrow()
        assertTrue(parsedPronto.frequencyHz in 37_500..38_500)
        assertEquals(4, parsedPronto.pattern.size)
        assertTrue(parsedPronto.pattern.all { it > 0 })
        assertTrue(IrSignalParser.parseProntoHex("0100 006D 0001 0000 0016 0016").isFailure)
        assertTrue(IrSignalParser.parseProntoHex("0000 006D 0002 0000 0016").isFailure)

        val nec = IrSignalParser.fromStandardProtocol(IrEncoding.NEC, 0x0E, 0xD5)
        assertEquals(38_000, nec.frequencyHz)
        assertTrue(nec.pattern.isNotEmpty())
        val sony = IrSignalParser.fromStandardProtocol(IrEncoding.SONY_SIRC_12, 0x01, 0x15, repeats = 3)
        assertEquals(40_000, sony.frequencyHz)
        assertTrue(sony.pattern.isNotEmpty())
    }

    @Test
    fun learningReceiverTransmitOnlyVsFakeLearningCapture() {
        val transmitOnly = object : IrLearningReceiver {
            override fun isLearningSupported(): Boolean = false
            override fun capabilityMessage(): String = AndroidIrLearningReceiver.TRANSMIT_ONLY_MESSAGE
            override fun captureSignal(timeoutMs: Long): IrCaptureResult =
                IrCaptureResult.NotSupported(capabilityMessage())
        }
        assertTrue(!transmitOnly.isLearningSupported())
        val unsupported = transmitOnly.captureSignal()
        assertTrue(unsupported is IrCaptureResult.NotSupported)
        assertTrue((unsupported as IrCaptureResult.NotSupported).reason.contains("transmit-only"))

        val expectedSignal = IrSignal(38_000, intArrayOf(9000, 4500, 562, 562))
        val learning = object : IrLearningReceiver {
            override fun isLearningSupported(): Boolean = true
            override fun capabilityMessage(): String = "USB learning IR dongle ready"
            override fun captureSignal(timeoutMs: Long): IrCaptureResult =
                IrCaptureResult.Captured(expectedSignal, "Fake Tiqiaa USB IR")
        }
        assertTrue(learning.isLearningSupported())
        val captured = learning.captureSignal()
        assertTrue(captured is IrCaptureResult.Captured)
        assertEquals(expectedSignal, (captured as IrCaptureResult.Captured).signal)

        val detached = IrDongleState(attached = false, kind = IrDongleKind.NONE)
        assertFalse(AndroidIrLearningReceiver.isLearningSupported(detached))
        assertEquals(
            AndroidIrLearningReceiver.TRANSMIT_ONLY_MESSAGE,
            AndroidIrLearningReceiver.capabilityMessage(detached)
        )

        val audioJack = IrDongleState(
            attached = true,
            kind = IrDongleKind.AUDIO_JACK,
            deviceName = "Audio-jack IR attachment",
            supportsLearning = false
        )
        assertFalse(AndroidIrLearningReceiver.isLearningSupported(audioJack))
        assertEquals(
            AndroidIrLearningReceiver.TRANSMIT_ONLY_MESSAGE,
            AndroidIrLearningReceiver.capabilityMessage(audioJack)
        )

        val transmitOnlyUsb = IrDongleState(
            attached = true,
            kind = IrDongleKind.USB_OTG,
            deviceName = "eHome IR TX",
            supportsLearning = false
        )
        assertFalse(AndroidIrLearningReceiver.isLearningSupported(transmitOnlyUsb))
        val txUsbMsg = AndroidIrLearningReceiver.capabilityMessage(transmitOnlyUsb)
        assertTrue(txUsbMsg.contains("eHome IR TX"))
        assertTrue(txUsbMsg.contains("transmit-only"))

        val learningUsb = IrDongleState(
            attached = true,
            kind = IrDongleKind.USB_OTG,
            deviceName = "Tiqiaa USB IR",
            supportsLearning = true
        )
        assertTrue(AndroidIrLearningReceiver.isLearningSupported(learningUsb))
        val learningMsg = AndroidIrLearningReceiver.capabilityMessage(learningUsb)
        assertTrue(learningMsg.contains("Tiqiaa USB IR"))
        assertTrue(learningMsg.contains("ready"))
    }

    @Test
    fun controllerSendCustomSignalValidatesAndTransmits() {
        val tx = FakeIrTransmitter(emitterPresent = true, transmitResult = true)
        val controller = IrBlasterController(tx, IrDatabase.defaultProfile(ApplianceCategory.TV))

        val sig = IrSignal(38_000, intArrayOf(9000, 4500, 560, 1690, 560))
        assertEquals(SendResult.Ok, controller.sendCustomSignal(sig))
        assertEquals(listOf(sig), tx.transmissions)

        // Invalid frequency rejected without calling transmit
        val badFreq = controller.sendCustomSignal(IrSignal(10_000, intArrayOf(500, 500)))
        assertTrue(badFreq is SendResult.NotSupported)
        assertEquals(1, tx.transmissions.size)

        // Missing hardware returns NotSupported
        tx.emitterPresent = false
        assertTrue(controller.sendCustomSignal(sig) is SendResult.NotSupported)
    }
}
