package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AdvancedControlsTest {

    private class FakeIrTransmitter(
        var emitterPresent: Boolean = true,
        var transmitResult: Boolean = true
    ) : IrTransmitter {
        val transmissions = mutableListOf<Pair<Int, IntArray>>()
        override fun hasEmitter(): Boolean = emitterPresent
        override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean {
            transmissions.add(frequencyHz to pattern)
            return transmitResult
        }
    }

    @Test
    fun remoteKeyCountRemainsThirty() {
        assertEquals(30, RemoteKey.values().size)
        assertEquals(9, TvShortcut.values().size)
    }

    @Test
    fun googleTvShortcutMappingsAndControlDispatch() {
        assertEquals(176, GoogleTvProtocol.androidShortcutCode(TvShortcut.SETTINGS))
        assertEquals(225, GoogleTvProtocol.androidShortcutCode(TvShortcut.BLUETOOTH))
        assertEquals(165, GoogleTvProtocol.androidShortcutCode(TvShortcut.INFO))
        assertEquals(172, GoogleTvProtocol.androidShortcutCode(TvShortcut.GUIDE))
        assertEquals(175, GoogleTvProtocol.androidShortcutCode(TvShortcut.CAPTIONS))
        assertEquals(223, GoogleTvProtocol.androidShortcutCode(TvShortcut.SLEEP))
        assertNull(GoogleTvProtocol.androidShortcutCode(TvShortcut.WIFI))
        assertNull(GoogleTvProtocol.androidShortcutCode(TvShortcut.PICTURE_MODE))
        assertNull(GoogleTvProtocol.androidShortcutCode(TvShortcut.AUDIO_OUTPUT))

        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 8192)
        val clientOut = PipedOutputStream()
        val clientToServerIn = PipedInputStream(clientOut, 8192)
        val pairedLatch = CountDownLatch(1)
        val client = GoogleTvClient("127.0.0.1", ClientIdentity.generate().serialize())
        client.onStatus = { if (it == "Paired") pairedLatch.countDown() }

        val loopThread = Thread { client.runControlStream(clientIn, clientOut) }
        loopThread.start()

        try {
            serverToClientOut.write(
                Proto.frame(
                    ProtoWriter().message(
                        GoogleTvProtocol.R_CONFIGURE,
                        ProtoWriter().int(1, GoogleTvProtocol.SUPPORTED_FEATURES)
                    ).build()
                )
            )
            serverToClientOut.flush()
            Proto.readFrame(clientToServerIn)
            serverToClientOut.write(
                Proto.frame(
                    ProtoWriter().message(
                        GoogleTvProtocol.R_SET_ACTIVE,
                        ProtoWriter().int(1, GoogleTvProtocol.SUPPORTED_FEATURES)
                    ).build()
                )
            )
            serverToClientOut.flush()
            Proto.readFrame(clientToServerIn)
            serverToClientOut.write(
                Proto.frame(ProtoWriter().message(GoogleTvProtocol.R_START, ProtoWriter().int(1, 1)).build())
            )
            serverToClientOut.flush()
            assertTrue(pairedLatch.await(5, TimeUnit.SECONDS))

            val supported = listOf(
                TvShortcut.SETTINGS to 176L,
                TvShortcut.BLUETOOTH to 225L,
                TvShortcut.INFO to 165L,
                TvShortcut.GUIDE to 172L,
                TvShortcut.CAPTIONS to 175L,
                TvShortcut.SLEEP to 223L
            )
            supported.forEach { (shortcut, expectedCode) ->
                assertEquals(SendResult.Ok, client.sendShortcut(shortcut))
                val msg = Proto.parse(Proto.readFrame(clientToServerIn)!!)
                assertEquals(expectedCode, msg.message(GoogleTvProtocol.R_KEY_INJECT)!!.long(1))
            }

            listOf(TvShortcut.WIFI, TvShortcut.PICTURE_MODE, TvShortcut.AUDIO_OUTPUT).forEach { unsupported ->
                val result = client.sendShortcut(unsupported)
                assertTrue("Expected NotSupported for $unsupported", result is SendResult.NotSupported)
                val msg = (result as SendResult.NotSupported).message
                assertTrue(msg.contains("Google TV", ignoreCase = true))
                assertTrue(msg.contains(unsupported.label))
            }
        } finally {
            serverToClientOut.close()
            client.close()
            clientToServerIn.close()
            loopThread.join(2000)
        }
    }

    @Test
    fun samsungShortcutMappingsAndUnsupportedMessages() {
        assertEquals("KEY_TOOLS", SamsungTvClient.samsungShortcutKey(TvShortcut.SETTINGS))
        assertEquals("KEY_INFO", SamsungTvClient.samsungShortcutKey(TvShortcut.INFO))
        assertEquals("KEY_GUIDE", SamsungTvClient.samsungShortcutKey(TvShortcut.GUIDE))
        assertEquals("KEY_CAPTION", SamsungTvClient.samsungShortcutKey(TvShortcut.CAPTIONS))
        assertEquals("KEY_SLEEP", SamsungTvClient.samsungShortcutKey(TvShortcut.SLEEP))
        assertEquals("KEY_PMODE", SamsungTvClient.samsungShortcutKey(TvShortcut.PICTURE_MODE))
        assertEquals("KEY_SMODE", SamsungTvClient.samsungShortcutKey(TvShortcut.AUDIO_OUTPUT))
        assertNull(SamsungTvClient.samsungShortcutKey(TvShortcut.WIFI))
        assertNull(SamsungTvClient.samsungShortcutKey(TvShortcut.BLUETOOTH))

        val samsung = SamsungTvClient("127.0.0.1", null)
        listOf(
            TvShortcut.SETTINGS,
            TvShortcut.INFO,
            TvShortcut.GUIDE,
            TvShortcut.CAPTIONS,
            TvShortcut.SLEEP,
            TvShortcut.PICTURE_MODE,
            TvShortcut.AUDIO_OUTPUT
        ).forEach { shortcut ->
            assertEquals(SendResult.Ok, samsung.sendShortcut(shortcut))
        }
        listOf(TvShortcut.WIFI, TvShortcut.BLUETOOTH).forEach { shortcut ->
            val result = samsung.sendShortcut(shortcut)
            assertTrue(result is SendResult.NotSupported)
            val msg = (result as SendResult.NotSupported).message
            assertTrue(msg.contains("Samsung", ignoreCase = true))
            assertTrue(msg.contains(shortcut.label))
        }
        samsung.close()
    }

    @Test
    fun bluetoothHidShortcutMappings() {
        assertEquals(HidAction.Consumer(0x019F), HidKeyMap.forShortcut(TvShortcut.SETTINGS))
        assertEquals(HidAction.Consumer(0x008D), HidKeyMap.forShortcut(TvShortcut.GUIDE))
        assertEquals(HidAction.Consumer(0x0061), HidKeyMap.forShortcut(TvShortcut.CAPTIONS))
        assertEquals(HidAction.Consumer(0x0032), HidKeyMap.forShortcut(TvShortcut.SLEEP))

        listOf(
            TvShortcut.WIFI,
            TvShortcut.BLUETOOTH,
            TvShortcut.INFO,
            TvShortcut.PICTURE_MODE,
            TvShortcut.AUDIO_OUTPUT
        ).forEach { shortcut ->
            assertNull("Expected null HID mapping for $shortcut", HidKeyMap.forShortcut(shortcut))
        }
    }

    @Test
    fun irShortcutMappingsAndControllerBehavior() {
        assertEquals(IrAction.MENU, IrDatabase.toIrAction(TvShortcut.SETTINGS))
        assertEquals(IrAction.INFO, IrDatabase.toIrAction(TvShortcut.INFO))
        TvShortcut.values().filter { it != TvShortcut.SETTINGS && it != TvShortcut.INFO }.forEach {
            assertNull("Expected null IR mapping for $it", IrDatabase.toIrAction(it))
        }

        val transmitter = FakeIrTransmitter(emitterPresent = true, transmitResult = true)
        val tclController = IrBlasterController(transmitter, IrDatabase.findProfile("tv_tcl")!!)

        assertEquals(SendResult.Ok, tclController.sendShortcut(TvShortcut.SETTINGS))
        assertEquals(SendResult.Ok, tclController.sendShortcut(TvShortcut.INFO))
        assertEquals(2, transmitter.transmissions.size)

        TvShortcut.values().filter { it != TvShortcut.SETTINGS && it != TvShortcut.INFO }.forEach { shortcut ->
            val res = tclController.sendShortcut(shortcut)
            assertTrue("Expected NotSupported for $shortcut", res is SendResult.NotSupported)
            val msg = (res as SendResult.NotSupported).message
            assertTrue(msg.contains("IR", ignoreCase = true))
            assertTrue(msg.contains(shortcut.label))
        }
        assertEquals(2, transmitter.transmissions.size)

        // Profile without INFO action returns clear NotSupported without transmitting
        val audioProfile = IrDatabase.findProfile("audio_samsung")!!
        assertNull(audioProfile.actions[IrAction.INFO])
        val audioController = IrBlasterController(transmitter, audioProfile)
        val missingInfo = audioController.sendShortcut(TvShortcut.INFO)
        assertTrue(missingInfo is SendResult.NotSupported)
        assertTrue((missingInfo as SendResult.NotSupported).message.contains("Samsung Soundbar"))
        assertEquals(2, transmitter.transmissions.size)

        // Missing IR hardware returns NotSupported even for SETTINGS
        transmitter.emitterPresent = false
        assertTrue(tclController.sendShortcut(TvShortcut.SETTINGS) is SendResult.NotSupported)
    }
}
