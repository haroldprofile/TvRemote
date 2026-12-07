package com.harold.tvremote

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.LinkedBlockingQueue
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
class GoogleTvClient(private val host: String, savedIdentity: String?) : TvController, PairingCapable {

    override var onStatus: ((String) -> Unit)? = null
    override var onApps: ((List<TvApp>) -> Unit)? = null
    override var onToken: ((String) -> Unit)? = null
    override var onPairingNeeded: (() -> Unit)? = null

    private val saved = savedIdentity?.let { ClientIdentity.parse(it) }
    private val identity = saved ?: ClientIdentity.generate()
    private val codes = LinkedBlockingQueue<String>()

    @Volatile private var closed = false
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

    override fun connect() {
        closed = false
        thread(name = "google-tv-client") {
            try {
                if (saved == null) {
                    onStatus?.invoke("Connecting...")
                    if (!pair()) return@thread
                    onToken?.invoke(identity.serialize())
                }
                control()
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

    /** Runs the pairing handshake. Returns false when it was cancelled or the code was wrong. */
    private fun pair(): Boolean {
        val s = open(GoogleTvProtocol.PAIRING_PORT)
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
            return true
        }
        s.close()
        return false
    }

    private fun control() {
        val s = open(GoogleTvProtocol.CONTROL_PORT)
        socket = s
        val input = s.inputStream
        out = s.outputStream
        onStatus?.invoke("Waiting for the TV")
        while (!closed) {
            val frame = Proto.readFrame(input) ?: break
            val msg = Proto.parse(frame)
            val o = out ?: break
            when {
                msg.has(GoogleTvProtocol.R_CONFIGURE) -> write(o, GoogleTvProtocol.remoteConfigure())
                msg.has(GoogleTvProtocol.R_SET_ACTIVE) -> write(o, GoogleTvProtocol.remoteSetActive())
                msg.has(GoogleTvProtocol.R_PING_REQUEST) ->
                    write(o, GoogleTvProtocol.pingResponse(msg.message(GoogleTvProtocol.R_PING_REQUEST)!!))
                msg.has(GoogleTvProtocol.R_START) -> onStatus?.invoke("Paired")
                msg.has(GoogleTvProtocol.R_ERROR) -> onStatus?.invoke("The TV reported an error")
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
        }
        if (!closed) onStatus?.invoke("Disconnected")
    }

    private fun send(message: ByteArray): SendResult {
        val o = out ?: return SendResult.NotSupported("Not connected to the TV yet.")
        thread { try { write(o, message) } catch (e: Exception) { if (!closed) onStatus?.invoke("Failed: ${e.message}") } }
        return SendResult.Ok
    }

    override fun sendKey(key: RemoteKey) = send(GoogleTvProtocol.keyInject(GoogleTvProtocol.androidKeyCode(key)))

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

    override fun launchApp(target: String) = send(GoogleTvProtocol.appLink(GoogleTvProtocol.appLinkFor(target)))

    override fun listApps() = SendResult.NotSupported(
        "Google TV does not share its app list. Type a package name or link instead."
    )

    override fun close() {
        closed = true
        try { socket?.close() } catch (e: Exception) { }
        out = null
    }
}

typealias TclGoogleTvClient = GoogleTvClient
