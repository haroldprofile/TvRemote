package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ChallengerRegressionTest {

    private fun writeFrame(out: PipedOutputStream, msg: ByteArray) {
        out.write(Proto.frame(msg))
        out.flush()
    }

    private fun configureMessage(features: Int): ByteArray =
        ProtoWriter().message(GoogleTvProtocol.R_CONFIGURE, ProtoWriter().int(1, features)).build()

    private fun setActiveMessage(features: Int): ByteArray =
        ProtoWriter().message(GoogleTvProtocol.R_SET_ACTIVE, ProtoWriter().int(1, features)).build()

    private fun startMessage(): ByteArray =
        ProtoWriter().message(GoogleTvProtocol.R_START, ProtoWriter().int(1, 1)).build()

    private fun errorMessage(): ByteArray =
        ProtoWriter().message(GoogleTvProtocol.R_ERROR, ProtoWriter().int(1, 1)).build()

    private fun pingRequestMessage(value: Long): ByteArray =
        ProtoWriter().message(GoogleTvProtocol.R_PING_REQUEST, ProtoWriter().int(1, value)).build()

    @Test
    fun r1_rapidBurstLaunchAppsConcurrentlyWithPingAndError() {
        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 32768)
        val clientOut = PipedOutputStream()
        val clientToServerIn = PipedInputStream(clientOut, 32768)

        val status = AtomicReference("")
        val statuses = CopyOnWriteArrayList<String>()
        val notices = CopyOnWriteArrayList<String>()
        val pairedLatch = CountDownLatch(1)

        val client = GoogleTvClient("127.0.0.1", ClientIdentity.generate().serialize())
        client.onStatus = {
            status.set(it)
            statuses.add(it)
            if (it == "Paired") pairedLatch.countDown()
        }
        client.onNotice = { notices.add(it) }

        val loopThread = Thread({ client.runControlStream(clientIn, clientOut) }, "challenger-r1-burst")
        loopThread.start()

        val receivedLinks = CopyOnWriteArrayList<String>()
        val receivedPings = CopyOnWriteArrayList<Long>()
        val readerThread = Thread({
            try {
                while (true) {
                    val f = Proto.readFrame(clientToServerIn) ?: break
                    val m = Proto.parse(f)
                    if (m.has(GoogleTvProtocol.R_APP_LINK_LAUNCH)) {
                        receivedLinks.add(m.message(GoogleTvProtocol.R_APP_LINK_LAUNCH)!!.string(1)!!)
                    }
                    if (m.has(GoogleTvProtocol.R_PING_RESPONSE)) {
                        receivedPings.add(m.message(GoogleTvProtocol.R_PING_RESPONSE)!!.long(1))
                    }
                }
            } catch (_: java.io.IOException) {
            }
        }, "challenger-r1-reader")
        readerThread.start()

        try {
            writeFrame(serverToClientOut, configureMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
            writeFrame(serverToClientOut, setActiveMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
            writeFrame(serverToClientOut, startMessage())
            assertTrue(pairedLatch.await(5, TimeUnit.SECONDS))

            val pool = Executors.newFixedThreadPool(4)
            val targets = listOf(
                "com.google.android.youtube.tv",
                "com.netflix.ninja",
                "io.gh.reisxd.tizentube.cobalt",
                "https://tv.youtube.com/watch",
                "intent://launch#Intent;package=io.gh.reisxd.tizentube.cobalt;end"
            )
            val burstLatch = CountDownLatch(25)
            repeat(25) { i ->
                val target = targets[i % targets.size]
                pool.execute {
                    try {
                        assertEquals(SendResult.Ok, client.launchApp(target))
                    } finally {
                        burstLatch.countDown()
                    }
                }
            }
            repeat(5) { idx ->
                writeFrame(serverToClientOut, pingRequestMessage(100L + idx))
                writeFrame(serverToClientOut, errorMessage())
            }
            assertTrue(burstLatch.await(5, TimeUnit.SECONDS))
            pool.shutdownNow()

            assertTrue(client.launchApp("") is SendResult.NotSupported)
            assertTrue(client.launchApp("   \t\n ") is SendResult.NotSupported)

            val deadline = System.currentTimeMillis() + 3000
            while ((receivedLinks.size < 25 || receivedPings.size < 5) && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertEquals(25, receivedLinks.size)
            assertEquals(listOf(100L, 101L, 102L, 103L, 104L), receivedPings)
            assertEquals(5, notices.size)
            assertEquals("Paired", status.get())
            assertTrue(statuses.all { it == "Paired" })
        } finally {
            serverToClientOut.close()
            client.close()
            clientToServerIn.close()
            loopThread.join(2000)
            readerThread.join(2000)
        }
    }

    @Test(expected = IllegalStateException::class)
    fun r1_protoParseRejects64BitLengthTruncation() {
        // Length varint = 0x100000001L (4294967297L); .toInt() must not truncate to 1.
        val payload = byteArrayOf(
            0x0A,
            0x81.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x10,
            0x41
        )
        Proto.parse(payload)
    }

    @Test(expected = IllegalStateException::class)
    fun r1_protoReadFrameRejectsNegativeVarintWithoutNegativeArraySizeException() {
        // 5-byte varint with bit 31 set: 0x80 0x80 0x80 0x80 0x08 -> Int.MIN_VALUE if unchecked.
        val raw = byteArrayOf(
            0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x08,
            0x01, 0x02
        )
        Proto.readFrame(ByteArrayInputStream(raw))
    }

    @Test
    fun r1_malformedNestedSubmessageInControlLoopDoesNotCrashSession() {
        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 8192)
        val clientOut = PipedOutputStream()
        val clientToServerIn = PipedInputStream(clientOut, 8192)

        val pairedLatch = CountDownLatch(1)
        val client = GoogleTvClient("127.0.0.1", ClientIdentity.generate().serialize())
        client.onStatus = { if (it == "Paired") pairedLatch.countDown() }

        val loopError = AtomicReference<Throwable?>(null)
        val loopThread = Thread({
            try {
                client.runControlStream(clientIn, clientOut)
            } catch (t: Throwable) {
                loopError.set(t)
            }
        }, "challenger-r1-nested")
        loopThread.start()

        try {
            writeFrame(serverToClientOut, configureMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
            Proto.readFrame(clientToServerIn)
            writeFrame(serverToClientOut, setActiveMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
            Proto.readFrame(clientToServerIn)
            writeFrame(serverToClientOut, startMessage())
            assertTrue(pairedLatch.await(5, TimeUnit.SECONDS))

            val corruptNestedConfigure = ProtoWriter()
                .bytes(GoogleTvProtocol.R_CONFIGURE, byteArrayOf(0x0A, 0x50, 0x01))
                .build()
            writeFrame(serverToClientOut, corruptNestedConfigure)

            Thread.sleep(200)
            if (loopError.get() != null) {
                fail("Malformed nested submessage inside R_CONFIGURE crashed runControlStream: ${loopError.get()}")
            }
            writeFrame(serverToClientOut, pingRequestMessage(777L))
            val pingResp = Proto.readFrame(clientToServerIn)
            assertNotNull("Expected ping response after malformed nested submessage", pingResp)
        } finally {
            serverToClientOut.close()
            client.close()
            clientToServerIn.close()
            loopThread.join(2000)
        }
    }

    @Test
    fun r3_widgetCommandPlannerVolUpAndVolDownDoNotPickChannelButtons() {
        val chPlus = CustomIrButton("b1", "Ch +", 38_000, intArrayOf(9000, 4500, 100), CustomIrButtonRole.CHANNEL)
        val volPlus = CustomIrButton("b2", "Vol +", 38_000, intArrayOf(9000, 4500, 200), CustomIrButtonRole.VOLUME)
        val chMinus = CustomIrButton("b3", "Ch -", 38_000, intArrayOf(9000, 4500, 300), CustomIrButtonRole.CHANNEL)
        val volMinus = CustomIrButton("b4", "Vol -", 38_000, intArrayOf(9000, 4500, 400), CustomIrButtonRole.VOLUME)
        val remote = CustomIrRemote("r1", "TV IR", buttons = listOf(chPlus, volPlus, chMinus, volMinus))
        val device = SavedDevice(SavedDevice.irId("r1"), "TV IR", SavedDeviceType.CUSTOM_IR, irRemoteId = "r1")

        val volUpPlan = WidgetCommandPlanner.plan(device, WidgetAction.VOL_UP, remote) as WidgetExecutionPlan.CustomIrKey
        assertEquals(volPlus, volUpPlan.button)

        val volDownPlan = WidgetCommandPlanner.plan(device, WidgetAction.VOL_DOWN, remote) as WidgetExecutionPlan.CustomIrKey
        assertEquals(volMinus, volDownPlan.button)
    }

    @Test
    fun r3_widgetCommandPlannerHomePrefersHomeOverMenu() {
        val menu = CustomIrButton("b1", "Menu", 38_000, intArrayOf(9000, 4500, 100), CustomIrButtonRole.NAV)
        val home = CustomIrButton("b2", "Home", 38_000, intArrayOf(9000, 4500, 200), CustomIrButtonRole.NAV)
        val remote = CustomIrRemote("r1", "TV IR", buttons = listOf(menu, home))
        val device = SavedDevice(SavedDevice.irId("r1"), "TV IR", SavedDeviceType.CUSTOM_IR, irRemoteId = "r1")

        val homePlan = WidgetCommandPlanner.plan(device, WidgetAction.HOME, remote) as WidgetExecutionPlan.CustomIrKey
        assertEquals(home, homePlan.button)
    }

    @Test
    fun r4_allShortcutsAcrossControllersNeverCrash() {
        val gtv = GoogleTvClient("127.0.0.1", null)
        TvShortcut.values().forEach { s ->
            val r = gtv.sendShortcut(s)
            assertTrue(r is SendResult.NotSupported)
            assertTrue((r as SendResult.NotSupported).message.isNotBlank())
        }
        gtv.close()

        val sam = SamsungTvClient("127.0.0.1", null)
        TvShortcut.values().forEach { s ->
            val r = sam.sendShortcut(s)
            if (r is SendResult.NotSupported) assertTrue(r.message.isNotBlank())
        }
        sam.close()

        TvShortcut.values().forEach { s ->
            HidKeyMap.forShortcut(s)
        }

        val tx = object : IrTransmitter {
            override fun hasEmitter() = true
            override fun transmit(frequencyHz: Int, pattern: IntArray) = true
        }
        val ir = IrBlasterController(tx, IrDatabase.defaultProfile(ApplianceCategory.TV))
        TvShortcut.values().forEach { s ->
            val r = ir.sendShortcut(s)
            if (r is SendResult.NotSupported) assertTrue(r.message.isNotBlank())
        }
    }

    @Test
    fun r5_irTokenDoesNotFalsePositiveOnSubstrings() {
        val falsePositiveNames = listOf(
            "Wireless Mouse",
            "Air Mouse",
            "Firmware Updater",
            "Corsair Gaming Keyboard",
            "Logitech Unifying Receiver",
            "Inspire Controller",
            "Wired Keyboard",
            "DirectInput Pad"
        )
        falsePositiveNames.forEach { name ->
            assertFalse("False positive for '$name'", isSupportedUsbIrDevice(0x1234, 0x5678, 3, name))
        }
        assertTrue(isSupportedUsbIrDevice(0x1234, 0x5678, 3, "USB IR Blaster"))
        assertTrue(isSupportedUsbIrDevice(0x1234, 0x5678, 255, "IR-Transceiver"))
        assertTrue(isSupportedUsbIrDevice(0x1234, 0x5678, 0, "Mini_IR_v2"))
    }

    @Test
    fun r6_boundaryFrequenciesAndInvalidProntoHeaders() {
        val tx = object : IrTransmitter {
            override fun hasEmitter() = true
            override fun transmit(frequencyHz: Int, pattern: IntArray) = true
        }
        val ir = IrBlasterController(tx, IrDatabase.defaultProfile(ApplianceCategory.TV))

        assertEquals(SendResult.Ok, ir.sendCustomSignal(IrSignal(20_000, intArrayOf(500, 500))))
        assertEquals(SendResult.Ok, ir.sendCustomSignal(IrSignal(60_000, intArrayOf(500, 500))))
        assertTrue(ir.sendCustomSignal(IrSignal(19_999, intArrayOf(500, 500))) is SendResult.NotSupported)
        assertTrue(ir.sendCustomSignal(IrSignal(60_001, intArrayOf(500, 500))) is SendResult.NotSupported)

        assertTrue(IrSignalParser.parseProntoHex("0000 0000 0001 0000 0016 0016").isFailure)
        assertTrue(IrSignalParser.parseProntoHex("0001 006D 0001 0000 0016 0016").isFailure)
    }

    @Test
    fun r6_parseProntoHexRejectsNegativeBurstPairCounts() {
        val negSeq = IrSignalParser.parseProntoHex("0000 006D -001 0003 0016 0016 0016 0016")
        assertTrue("parseProntoHex must reject negative burst pair counts", negSeq.isFailure)
    }

    @Test
    fun r6_customIrCodecRejectsNonIntegerSchemaVersion() {
        val floatVersionJson = """
            {"schemaVersion": 1.5, "remote": {"name": "Test", "columns": 2, "buttons": []}}
        """.trimIndent()
        assertTrue(CustomIrCodec.importRemotes(floatVersionJson).isFailure)
    }
}
