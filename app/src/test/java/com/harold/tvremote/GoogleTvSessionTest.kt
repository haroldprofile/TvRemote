package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class GoogleTvSessionTest {

    private fun testServerContext(serverIdentity: ClientIdentity): SSLContext {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        return SSLContext.getInstance("TLS").apply {
            init(serverIdentity.keyManagers(), arrayOf<TrustManager>(trustAll), SecureRandom())
        }
    }

    private fun openServer(serverIdentity: ClientIdentity): SSLServerSocket {
        val sslSocket = testServerContext(serverIdentity).serverSocketFactory.createServerSocket(0) as SSLServerSocket
        sslSocket.needClientAuth = true
        return sslSocket
    }

    private fun writeFrame(socket: SSLSocket, msg: ByteArray) {
        val out = socket.outputStream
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

    @Test
    fun handshakeNegotiatesFeaturesAndLaunchesAppsWithoutDisconnecting() {
        val serverIdentity = ClientIdentity.generate()
        val clientIdentity = ClientIdentity.generate()
        val server = openServer(serverIdentity)
        val receivedAppLinks = CopyOnWriteArrayList<String>()
        val receivedConfigureFeatures = CopyOnWriteArrayList<Int>()
        val receivedActiveFeatures = CopyOnWriteArrayList<Int>()
        val allLinksReceived = CountDownLatch(3)

        val serverThread = Thread {
            server.use { srv ->
                srv.accept().use { raw ->
                    val sock = raw as SSLSocket
                    sock.startHandshake()
                    val input = sock.inputStream
                    val tvMask = GoogleTvProtocol.FEATURE_KEY or
                        GoogleTvProtocol.FEATURE_IME or
                        GoogleTvProtocol.FEATURE_VOICE or
                        GoogleTvProtocol.FEATURE_POWER or
                        GoogleTvProtocol.FEATURE_VOLUME or
                        GoogleTvProtocol.FEATURE_APP_LINK
                    writeFrame(sock, configureMessage(tvMask))
                    val cfgReply = Proto.parse(Proto.readFrame(input)!!)
                    receivedConfigureFeatures.add(cfgReply.message(GoogleTvProtocol.R_CONFIGURE)!!.long(1).toInt())

                    writeFrame(sock, setActiveMessage(tvMask))
                    val activeReply = Proto.parse(Proto.readFrame(input)!!)
                    receivedActiveFeatures.add(activeReply.message(GoogleTvProtocol.R_SET_ACTIVE)!!.long(1).toInt())

                    writeFrame(sock, startMessage())

                    while (true) {
                        val frame = Proto.readFrame(input) ?: break
                        val msg = Proto.parse(frame)
                        if (msg.has(GoogleTvProtocol.R_APP_LINK_LAUNCH)) {
                            receivedAppLinks.add(msg.message(GoogleTvProtocol.R_APP_LINK_LAUNCH)!!.string(1)!!)
                            allLinksReceived.countDown()
                        }
                    }
                }
            }
        }
        serverThread.start()

        val statuses = CopyOnWriteArrayList<String>()
        val pairedLatch = CountDownLatch(1)
        val client = GoogleTvClient("127.0.0.1", clientIdentity.serialize(), controlPort = server.localPort)
        client.onStatus = {
            statuses.add(it)
            if (it == "Paired") pairedLatch.countDown()
        }

        try {
            client.connect()
            assertTrue("Timed out waiting for Paired", pairedLatch.await(5, TimeUnit.SECONDS))

            assertEquals(SendResult.Ok, client.launchApp("com.google.android.youtube.tv"))
            assertEquals(SendResult.Ok, client.launchApp("com.netflix.ninja"))
            assertEquals(SendResult.Ok, client.launchApp("io.gh.reisxd.tizentube.cobalt"))

            assertTrue("Timed out waiting for app links", allLinksReceived.await(5, TimeUnit.SECONDS))
            assertEquals(
                listOf(
                    "https://www.youtube.com",
                    "https://www.netflix.com/title",
                    "market://launch?id=io.gh.reisxd.tizentube.cobalt"
                ),
                receivedAppLinks
            )
            assertEquals(listOf(GoogleTvProtocol.SUPPORTED_FEATURES), receivedConfigureFeatures)
            assertEquals(listOf(GoogleTvProtocol.SUPPORTED_FEATURES), receivedActiveFeatures)
            assertEquals("Paired", statuses.last())
        } finally {
            client.close()
            serverThread.join(2000)
        }
    }

    @Test
    fun nonFatalRemoteErrorKeepsPairedStatusAndNotifiesUser() {
        val serverIdentity = ClientIdentity.generate()
        val clientIdentity = ClientIdentity.generate()
        val server = openServer(serverIdentity)
        val keepOpen = CountDownLatch(1)

        val serverThread = Thread {
            server.use { srv ->
                srv.accept().use { raw ->
                    val sock = raw as SSLSocket
                    sock.startHandshake()
                    val input = sock.inputStream
                    writeFrame(sock, configureMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
                    Proto.readFrame(input)
                    writeFrame(sock, setActiveMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
                    Proto.readFrame(input)
                    writeFrame(sock, startMessage())

                    val launchFrame = Proto.readFrame(input)!!
                    assertTrue(Proto.parse(launchFrame).has(GoogleTvProtocol.R_APP_LINK_LAUNCH))
                    writeFrame(sock, errorMessage())

                    keepOpen.await(5, TimeUnit.SECONDS)
                }
            }
        }
        serverThread.start()

        val statuses = CopyOnWriteArrayList<String>()
        val notices = CopyOnWriteArrayList<String>()
        val pairedLatch = CountDownLatch(1)
        val noticeLatch = CountDownLatch(1)
        val client = GoogleTvClient("127.0.0.1", clientIdentity.serialize(), controlPort = server.localPort)
        client.onStatus = {
            statuses.add(it)
            if (it == "Paired") pairedLatch.countDown()
        }
        client.onNotice = {
            notices.add(it)
            noticeLatch.countDown()
        }

        try {
            client.connect()
            assertTrue(pairedLatch.await(5, TimeUnit.SECONDS))
            assertEquals(SendResult.Ok, client.launchApp("io.gh.reisxd.tizentube.cobalt"))
            assertTrue("Expected onNotice after R_ERROR", noticeLatch.await(5, TimeUnit.SECONDS))
            assertTrue(notices.last().isNotBlank())
            assertEquals("Paired", statuses.last())
        } finally {
            keepOpen.countDown()
            client.close()
            serverThread.join(2000)
        }
    }

    private fun pairingCodeFor(client: RSAPublicKey, server: RSAPublicKey): String {
        fun u(n: java.math.BigInteger) =
            n.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        val tail = byteArrayOf(0x12, 0x34)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(u(client.modulus))
        md.update(u(client.publicExponent))
        md.update(u(server.modulus))
        md.update(u(server.publicExponent))
        md.update(tail)
        val expected = md.digest()
        return "%02X1234".format(expected[0].toInt() and 0xFF)
    }

    @Test
    fun unexpectedEofAfterFreshPairingTriggersAutoReconnectBackToPaired() {
        val serverIdentity = ClientIdentity.generate()
        val pairingServer = openServer(serverIdentity)
        val controlServer = openServer(serverIdentity)
        val secondConnectionLatch = CountDownLatch(1)
        val keepSecondAlive = CountDownLatch(1)
        val expectedCode = java.util.concurrent.atomic.AtomicReference<String>()
        val codeReady = CountDownLatch(1)

        val pairingThread = Thread {
            pairingServer.use { srv ->
                srv.accept().use { raw ->
                    val sock = raw as SSLSocket
                    sock.startHandshake()
                    val input = sock.inputStream
                    val serverKey = serverIdentity.certificate.publicKey as RSAPublicKey
                    val clientKey = sock.session.peerCertificates[0].publicKey as RSAPublicKey
                    expectedCode.set(pairingCodeFor(clientKey, serverKey))
                    codeReady.countDown()

                    Proto.parse(Proto.readFrame(input)!!) // PAIR_REQUEST
                    writeFrame(sock, ProtoWriter().int(1, 2).int(2, 200).message(GoogleTvProtocol.PAIR_REQUEST_ACK, ProtoWriter()).build())
                    Proto.parse(Proto.readFrame(input)!!) // PAIR_OPTION
                    writeFrame(sock, ProtoWriter().int(1, 2).int(2, 200).message(GoogleTvProtocol.PAIR_OPTION, ProtoWriter()).build())
                    Proto.parse(Proto.readFrame(input)!!) // PAIR_CONFIGURATION
                    writeFrame(sock, ProtoWriter().int(1, 2).int(2, 200).message(GoogleTvProtocol.PAIR_CONFIGURATION_ACK, ProtoWriter()).build())

                    val secretMsg = Proto.parse(Proto.readFrame(input)!!)
                    val receivedSecret = secretMsg.message(GoogleTvProtocol.PAIR_SECRET)!!.bytes(1)!!
                    assertEquals(32, receivedSecret.size)
                    writeFrame(sock, ProtoWriter().int(1, 2).int(2, 200).message(GoogleTvProtocol.PAIR_SECRET_ACK, ProtoWriter()).build())
                }
            }
        }
        pairingThread.start()

        val controlThread = Thread {
            controlServer.use { srv ->
                // First control connection: handshake, start, then drop socket (unexpected EOF).
                srv.accept().use { raw ->
                    val sock = raw as SSLSocket
                    sock.startHandshake()
                    val input = sock.inputStream
                    writeFrame(sock, configureMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
                    Proto.readFrame(input)
                    writeFrame(sock, setActiveMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
                    Proto.readFrame(input)
                    writeFrame(sock, startMessage())
                    Thread.sleep(100)
                }

                // Second control connection from auto-recovery: handshake and stay open.
                srv.accept().use { raw ->
                    val sock = raw as SSLSocket
                    sock.startHandshake()
                    val input = sock.inputStream
                    writeFrame(sock, configureMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
                    Proto.readFrame(input)
                    writeFrame(sock, setActiveMessage(GoogleTvProtocol.SUPPORTED_FEATURES))
                    Proto.readFrame(input)
                    writeFrame(sock, startMessage())
                    secondConnectionLatch.countDown()
                    keepSecondAlive.await(5, TimeUnit.SECONDS)
                }
            }
        }
        controlThread.start()

        val statuses = CopyOnWriteArrayList<String>()
        val pairedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val recoveredLatch = CountDownLatch(1)
        val tokenLatch = CountDownLatch(1)
        val client = GoogleTvClient(
            host = "127.0.0.1",
            savedIdentity = null,
            controlPort = controlServer.localPort,
            pairingPort = pairingServer.localPort
        )
        client.onStatus = {
            statuses.add(it)
            if (it == "Paired" && pairedCount.incrementAndGet() >= 2) {
                recoveredLatch.countDown()
            }
        }
        client.onToken = { tokenLatch.countDown() }
        client.onPairingNeeded = {
            if (codeReady.await(5, TimeUnit.SECONDS)) {
                client.submitPairingCode(expectedCode.get())
            }
        }

        try {
            client.connect()
            assertTrue("Expected pairing token to be emitted", tokenLatch.await(5, TimeUnit.SECONDS))
            assertTrue("Expected second control connection after EOF", secondConnectionLatch.await(5, TimeUnit.SECONDS))
            assertTrue("Expected Paired status after auto-reconnect", recoveredLatch.await(5, TimeUnit.SECONDS))
            assertFalse("Auto-recovery should not emit Failed:", statuses.any { it.startsWith("Failed:") })
            assertEquals("Paired", statuses.last())
        } finally {
            keepSecondAlive.countDown()
            client.close()
            pairingThread.join(2000)
            controlThread.join(2000)
        }
    }

    @Test
    fun launchAppReturnsNotSupportedWhenTvExplicitlyOmitsAppLinkFeature() {
        val serverIdentity = ClientIdentity.generate()
        val clientIdentity = ClientIdentity.generate()
        val server = openServer(serverIdentity)
        val keepOpen = CountDownLatch(1)

        val serverThread = Thread {
            server.use { srv ->
                srv.accept().use { raw ->
                    val sock = raw as SSLSocket
                    sock.startHandshake()
                    val input = sock.inputStream
                    val noAppLinkMask = GoogleTvProtocol.FEATURE_KEY or GoogleTvProtocol.FEATURE_POWER
                    writeFrame(sock, configureMessage(noAppLinkMask))
                    Proto.readFrame(input)
                    writeFrame(sock, setActiveMessage(noAppLinkMask))
                    Proto.readFrame(input)
                    writeFrame(sock, startMessage())
                    keepOpen.await(5, TimeUnit.SECONDS)
                }
            }
        }
        serverThread.start()

        val pairedLatch = CountDownLatch(1)
        val client = GoogleTvClient("127.0.0.1", clientIdentity.serialize(), controlPort = server.localPort)
        client.onStatus = { if (it == "Paired") pairedLatch.countDown() }

        try {
            client.connect()
            assertTrue(pairedLatch.await(5, TimeUnit.SECONDS))
            val result = client.launchApp("com.google.android.youtube.tv")
            assertTrue("Expected NotSupported when TV omits FEATURE_APP_LINK", result is SendResult.NotSupported)
        } finally {
            keepOpen.countDown()
            client.close()
            serverThread.join(2000)
        }
    }
}
