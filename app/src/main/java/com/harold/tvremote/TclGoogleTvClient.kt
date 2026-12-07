package com.harold.tvremote

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/**
 * Google TV / Android TV (TCL, Coocaa, Devant/Skyworth, Philips, Sony, generic) over the Android TV
 * Remote protocol v2: pair once on port 6467 with the code shown on the TV, then control on port 6466.
 * [savedIdentity] is the text kept from a finished pairing (see [ClientIdentity.serialize]), or null to pair now.
 */
class GoogleTvClient(
    private val host: String,
    savedIdentity: String?,
    private val controlPort: Int = GoogleTvProtocol.CONTROL_PORT,
    private val pairingPort: Int = GoogleTvProtocol.PAIRING_PORT
) : TvController, PairingCapable {

    override var onStatus: ((String) -> Unit)? = null
    override var onApps: ((List<TvApp>) -> Unit)? = null
    override var onNotice: ((String) -> Unit)? = null
    override var onToken: ((String) -> Unit)? = null
    override var onPairingNeeded: (() -> Unit)? = null

    private val saved = savedIdentity?.let { ClientIdentity.parse(it) }
    private val identity = saved ?: ClientIdentity.generate()
    private val codes = LinkedBlockingQueue<String>()
    private val writerExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    @Volatile private var closed = false
    @Volatile private var paired = (saved != null)
    @Volatile private var started = false
    @Volatile private var lastStartedAtMs = 0L
    @Volatile private var serverFeatures = 0
    @Volatile private var negotiatedFeatures = GoogleTvProtocol.SUPPORTED_FEATURES
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var imeCounter = 0
    @Volatile private var fieldCounter = 0
    @Volatile private var textFieldSeen = false

    // The TV certificate is self-signed, so it is accepted as is (local network only, like the Samsung client).
    private val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }

    private fun open(port: Int): SSLSocket {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(identity.keyManagers(), arrayOf<TrustManager>(trustAll), SecureRandom())
        val s = ctx.socketFactory.createSocket(host, port) as SSLSocket
        s.soTimeout = 0
        s.startHandshake()
        return s
    }

    private fun closeSocketQuietly() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }

    override fun connect() {
        closed = false
        thread(name = "google-tv-client") {
            try {
                if (saved == null) {
                    onStatus?.invoke("Connecting...")
                    if (!pair()) return@thread
                    paired = true
                    onToken?.invoke(identity.serialize())
                }
                controlWithRecovery()
            } catch (e: Exception) {
                if (!closed) onStatus?.invoke("Failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    override fun submitPairingCode(code: String): String? {
        val clean = code.trim()
        if (clean.length != 6 || !clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            return "The code has 6 characters, 0-9 and A-F."
        }
        codes.offer(clean)
        return null
    }

    private fun readUntil(input: InputStream, field: Int): ProtoMessage {
        while (true) {
            val frame = Proto.readFrame(input) ?: throw IllegalStateException("The TV closed the connection")
            val msg = Proto.parse(frame)
            if (!GoogleTvProtocol.pairingOk(msg)) throw IllegalStateException("The TV refused pairing")
            if (msg.has(field)) return msg
        }
    }

    private fun write(stream: OutputStream, message: ByteArray) {
        synchronized(stream) {
            stream.write(Proto.frame(message))
            stream.flush()
        }
    }

    private fun enqueueWrite(message: ByteArray) {
        if (closed || writerExecutor.isShutdown) return
        try {
            writerExecutor.execute {
                val stream = out ?: return@execute
                try {
                    write(stream, message)
                } catch (e: Exception) {
                    if (!closed) {
                        if (!paired) onStatus?.invoke("Failed: ${e.message ?: e.javaClass.simpleName}")
                        closeSocketQuietly()
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            // Executor was shut down concurrently by close().
        }
    }

    /** Runs the pairing handshake. Returns false when it was cancelled or the code was wrong. */
    private fun pair(): Boolean {
        val s = open(pairingPort)
        socket = s
        val input = s.inputStream
        val output = s.outputStream
        write(output, GoogleTvProtocol.pairingRequest("TvRemote"))
        readUntil(input, GoogleTvProtocol.PAIR_REQUEST_ACK)
        write(output, GoogleTvProtocol.pairingOption())
        readUntil(input, GoogleTvProtocol.PAIR_OPTION)
        write(output, GoogleTvProtocol.pairingConfiguration())
        readUntil(input, GoogleTvProtocol.PAIR_CONFIGURATION_ACK)

        onStatus?.invoke("Enter the code shown on the TV")
        onPairingNeeded?.invoke()
        val serverKey = s.session.peerCertificates[0].publicKey as RSAPublicKey
        val clientKey = identity.certificate.publicKey as RSAPublicKey
        while (!closed) {
            val code = codes.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
            val secret = GoogleTvProtocol.pairingSecretFor(clientKey, serverKey, code)
            if (secret == null) {
                onStatus?.invoke("That code does not match. Check the TV and try again.")
                onPairingNeeded?.invoke()
                continue
            }
            write(output, GoogleTvProtocol.pairingSecret(secret))
            readUntil(input, GoogleTvProtocol.PAIR_SECRET_ACK)
            s.close()
            socket = null
            return true
        }
        s.close()
        socket = null
        return false
    }

    private fun controlWithRecovery() {
        val retryDelaysMs = longArrayOf(300L, 600L)
        var attempt = 0
        while (!closed) {
            val isRetry = attempt > 0
            started = false
            out = null
            lastStartedAtMs = 0L
            closeSocketQuietly()
            try {
                control(isRetry)
                if (closed) return
            } catch (e: IOException) {
                if (closed) return
                if (!paired) {
                    onStatus?.invoke("Failed: ${e.message ?: e.javaClass.simpleName}")
                    return
                }
            }
            if (closed) return
            if (lastStartedAtMs > 0L && System.currentTimeMillis() - lastStartedAtMs >= 5_000L) {
                attempt = 0
            }
            if (!paired || attempt >= retryDelaysMs.size) {
                onStatus?.invoke("Disconnected")
                return
            }
            val delayMs = retryDelaysMs[attempt++]
            try {
                Thread.sleep(delayMs)
            } catch (_: InterruptedException) {
                if (!closed) onStatus?.invoke("Disconnected")
                return
            }
        }
    }

    private fun control(isRetry: Boolean) {
        val s = open(controlPort)
        socket = s
        if (!isRetry) onStatus?.invoke("Waiting for the TV")
        try {
            runControlStream(s.inputStream, s.outputStream)
        } finally {
            closeSocketQuietly()
        }
    }

    internal fun runControlStream(input: InputStream, output: OutputStream) {
        out = output
        started = false
        lastStartedAtMs = 0L
        serverFeatures = 0
        negotiatedFeatures = GoogleTvProtocol.SUPPORTED_FEATURES
        try {
            while (!closed) {
                val frame = try {
                    Proto.readFrame(input)
                } catch (e: IllegalStateException) {
                    throw IOException("Corrupt control frame", e)
                } ?: break
                try {
                    val msg = Proto.parse(frame)
                    when {
                        msg.has(GoogleTvProtocol.R_CONFIGURE) -> {
                            val code1 = msg.message(GoogleTvProtocol.R_CONFIGURE)?.long(1)?.toInt() ?: 0
                            if (code1 != 0) serverFeatures = serverFeatures or code1
                            negotiatedFeatures = GoogleTvProtocol.negotiateFeatures(serverFeatures)
                            enqueueWrite(GoogleTvProtocol.remoteConfigure(negotiatedFeatures))
                        }
                        msg.has(GoogleTvProtocol.R_SET_ACTIVE) -> {
                            val active = msg.message(GoogleTvProtocol.R_SET_ACTIVE)?.long(1)?.toInt() ?: 0
                            if (active != 0) serverFeatures = serverFeatures or active
                            negotiatedFeatures = GoogleTvProtocol.negotiateFeatures(serverFeatures)
                            enqueueWrite(GoogleTvProtocol.remoteSetActive(negotiatedFeatures))
                        }
                        msg.has(GoogleTvProtocol.R_PING_REQUEST) -> {
                            msg.message(GoogleTvProtocol.R_PING_REQUEST)?.let { ping ->
                                enqueueWrite(GoogleTvProtocol.pingResponse(ping))
                            }
                        }
                        msg.has(GoogleTvProtocol.R_START) -> {
                            started = true
                            lastStartedAtMs = System.currentTimeMillis()
                            onStatus?.invoke("Paired")
                        }
                        msg.has(GoogleTvProtocol.R_ERROR) -> {
                            onNotice?.invoke(
                                "The TV could not open that app link. For sideloaded apps, try registering its deep-link URI in Settings."
                            )
                        }
                        msg.has(GoogleTvProtocol.R_IME_KEY_INJECT) -> {
                            textFieldSeen = true
                            msg.message(GoogleTvProtocol.R_IME_KEY_INJECT)?.message(2)?.let {
                                fieldCounter = it.long(1).toInt()
                            }
                        }
                        msg.has(GoogleTvProtocol.R_IME_BATCH_EDIT) -> {
                            textFieldSeen = true
                            msg.message(GoogleTvProtocol.R_IME_BATCH_EDIT)?.let {
                                imeCounter = it.long(1).toInt()
                                fieldCounter = it.long(2).toInt()
                            }
                        }
                    }
                } catch (_: IllegalStateException) {
                    continue
                }
            }
        } finally {
            started = false
            out = null
        }
    }

    private fun send(message: ByteArray): SendResult {
        if (out == null || !started) {
            return SendResult.NotSupported("Not connected to the TV yet.")
        }
        enqueueWrite(message)
        return SendResult.Ok
    }

    override fun sendKey(key: RemoteKey) = send(GoogleTvProtocol.keyInject(GoogleTvProtocol.androidKeyCode(key)))

    override fun sendShortcut(shortcut: TvShortcut): SendResult {
        val code = GoogleTvProtocol.androidShortcutCode(shortcut)
            ?: return SendResult.NotSupported(
                "Google TV Remote v2 cannot open ${shortcut.label} directly. Open Settings on the TV instead."
            )
        return send(GoogleTvProtocol.keyInject(code))
    }

    override fun sendText(text: String): SendResult {
        if (text.isEmpty()) return SendResult.Ok
        if (!textFieldSeen) {
            return SendResult.NotSupported("Open a text field on the TV first, then send the text.")
        }
        return send(GoogleTvProtocol.imeText(text, imeCounter, fieldCounter))
    }

    override fun moveCursor(dx: Int, dy: Int) = SendResult.NotSupported(
        "Google TV has no touchpad cursor. Use the arrows mode on the Touchpad tab."
    )

    override fun launchApp(target: String): SendResult {
        val link = GoogleTvProtocol.appLinkFor(target)
        if (link.isEmpty()) {
            return SendResult.NotSupported("Enter an app package name or link first.")
        }
        if (out == null || !started) {
            return SendResult.NotSupported("Not connected to the TV yet.")
        }
        if (serverFeatures != 0 && (serverFeatures and GoogleTvProtocol.FEATURE_APP_LINK) == 0) {
            return SendResult.NotSupported("This TV does not support launching apps remotely.")
        }
        return send(GoogleTvProtocol.appLink(link))
    }

    override fun listApps() = SendResult.NotSupported(
        "Google TV does not share its app list. Type a package name or link instead."
    )

    override fun close() {
        closed = true
        started = false
        out = null
        closeSocketQuietly()
        writerExecutor.shutdownNow()
    }
}

typealias TclGoogleTvClient = GoogleTvClient
