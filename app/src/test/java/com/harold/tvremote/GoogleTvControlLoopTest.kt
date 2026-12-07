package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class GoogleTvControlLoopTest {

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
    fun handshakeNegotiatesFeaturesLaunchesAppsAndHandlesErrorAndPingInMemory() {
        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 8192)
        val clientOut = PipedOutputStream()
        val clientToServerIn = PipedInputStream(clientOut, 8192)

        val status = AtomicReference("")
        val statuses = CopyOnWriteArrayList<String>()
        val notices = CopyOnWriteArrayList<String>()
        val pairedLatch = CountDownLatch(1)
        val noticeLatch = CountDownLatch(1)

        val client = GoogleTvClient("127.0.0.1", ClientIdentity.generate().serialize())
        client.onStatus = {
            status.set(it)
            statuses.add(it)
            if (it == "Paired") pairedLatch.countDown()
        }
        client.onNotice = {
            notices.add(it)
            noticeLatch.countDown()
        }

        val loopThread = Thread({
            client.runControlStream(clientIn, clientOut)
        }, "test-control-loop")
        loopThread.start()

        try {
            // Server advertises VOICE + KEY + IME + POWER + VOLUME + APP_LINK (without PING).
            val serverMask = GoogleTvProtocol.FEATURE_KEY or
                GoogleTvProtocol.FEATURE_IME or
                GoogleTvProtocol.FEATURE_VOICE or
                GoogleTvProtocol.FEATURE_POWER or
                GoogleTvProtocol.FEATURE_VOLUME or
                GoogleTvProtocol.FEATURE_APP_LINK
            writeFrame(serverToClientOut, configureMessage(serverMask))

            val cfgReply = Proto.parse(Proto.readFrame(clientToServerIn)!!)
            val cfgFeatures = cfgReply.message(GoogleTvProtocol.R_CONFIGURE)!!.long(1).toInt()
            assertTrue((cfgFeatures and GoogleTvProtocol.FEATURE_PING) != 0)
            assertEquals(0, cfgFeatures and GoogleTvProtocol.FEATURE_VOICE)
            assertEquals(GoogleTvProtocol.SUPPORTED_FEATURES, cfgFeatures)

            writeFrame(serverToClientOut, setActiveMessage(serverMask))
            val activeReply = Proto.parse(Proto.readFrame(clientToServerIn)!!)
            val activeFeatures = activeReply.message(GoogleTvProtocol.R_SET_ACTIVE)!!.long(1).toInt()
            assertEquals(GoogleTvProtocol.SUPPORTED_FEATURES, activeFeatures)

            writeFrame(serverToClientOut, startMessage())
            assertTrue("Expected Paired status after R_START", pairedLatch.await(5, TimeUnit.SECONDS))
            assertEquals("Paired", status.get())

            // Launch YouTube, Netflix, and TizenTube -> exact URIs, status stays Paired.
            assertEquals(SendResult.Ok, client.launchApp("com.google.android.youtube.tv"))
            assertEquals(SendResult.Ok, client.launchApp("com.netflix.ninja"))
            assertEquals(SendResult.Ok, client.launchApp("io.gh.reisxd.tizentube.cobalt"))

            val launchLinks = listOf(
                Proto.parse(Proto.readFrame(clientToServerIn)!!).message(GoogleTvProtocol.R_APP_LINK_LAUNCH)!!.string(1),
                Proto.parse(Proto.readFrame(clientToServerIn)!!).message(GoogleTvProtocol.R_APP_LINK_LAUNCH)!!.string(1),
                Proto.parse(Proto.readFrame(clientToServerIn)!!).message(GoogleTvProtocol.R_APP_LINK_LAUNCH)!!.string(1)
            )
            assertEquals(
                listOf(
                    "https://www.youtube.com",
                    "https://www.netflix.com/title",
                    "market://launch?id=io.gh.reisxd.tizentube.cobalt"
                ),
                launchLinks
            )
            assertEquals("Paired", status.get())

            // Non-fatal R_ERROR triggers onNotice and preserves Paired status.
            writeFrame(serverToClientOut, errorMessage())
            assertTrue("Expected onNotice on R_ERROR", noticeLatch.await(5, TimeUnit.SECONDS))
            assertTrue(notices.last().isNotBlank())
            assertEquals("Paired", status.get())

            // Ping request echoes matching ping value.
            writeFrame(serverToClientOut, pingRequestMessage(4242L))
            val pingReply = Proto.parse(Proto.readFrame(clientToServerIn)!!)
            assertEquals(4242L, pingReply.message(GoogleTvProtocol.R_PING_RESPONSE)!!.long(1))
            assertEquals("Paired", status.get())
            assertTrue(statuses.all { it == "Paired" })
        } finally {
            serverToClientOut.close()
            client.close()
            clientToServerIn.close()
            loopThread.join(2000)
        }
    }

    @Test
    fun launchAppReturnsNotSupportedWhenServerOmitsAppLinkFeature() {
        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 8192)
        val clientOut = PipedOutputStream()
        val clientToServerIn = PipedInputStream(clientOut, 8192)

        val pairedLatch = CountDownLatch(1)
        val client = GoogleTvClient("127.0.0.1", ClientIdentity.generate().serialize())
        client.onStatus = { if (it == "Paired") pairedLatch.countDown() }

        val loopThread = Thread({
            client.runControlStream(clientIn, clientOut)
        }, "test-control-loop-no-applink")
        loopThread.start()

        try {
            val noAppLinkMask = GoogleTvProtocol.FEATURE_KEY or GoogleTvProtocol.FEATURE_POWER
            writeFrame(serverToClientOut, configureMessage(noAppLinkMask))
            Proto.readFrame(clientToServerIn)
            writeFrame(serverToClientOut, setActiveMessage(noAppLinkMask))
            Proto.readFrame(clientToServerIn)
            writeFrame(serverToClientOut, startMessage())
            assertTrue(pairedLatch.await(5, TimeUnit.SECONDS))

            val result = client.launchApp("com.google.android.youtube.tv")
            assertTrue("Expected NotSupported when FEATURE_APP_LINK is absent", result is SendResult.NotSupported)
        } finally {
            serverToClientOut.close()
            client.close()
            clientToServerIn.close()
            loopThread.join(2000)
        }
    }
}
