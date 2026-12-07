package com.harold.tvremote

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/**
 * Message layouts for the Android TV Remote protocol v2, as used by Google TV.
 * Field numbers follow the open-source reference clients (androidtvremote2 and similar).
 * They are NOT verified against a real TV from this repository.
 */
object GoogleTvProtocol {
    const val PAIRING_PORT = 6467
    const val CONTROL_PORT = 6466
    const val SERVICE_TYPE = "_androidtvremote2._tcp."

    private const val STATUS_OK = 200L

    // ---- pairing (port 6467) ----

    // PairingMessage field numbers
    const val PAIR_REQUEST = 10
    const val PAIR_REQUEST_ACK = 11
    const val PAIR_OPTION = 20
    const val PAIR_CONFIGURATION = 30
    const val PAIR_CONFIGURATION_ACK = 31
    const val PAIR_SECRET = 40
    const val PAIR_SECRET_ACK = 41

    private const val ENCODING_HEX = 3
    private const val ROLE_INPUT = 1
    private const val CODE_LENGTH = 6

    private fun pairing(field: Int, body: ProtoWriter) =
        ProtoWriter().int(1, 2).int(2, STATUS_OK).message(field, body).build()

    fun pairingRequest(clientName: String) =
        pairing(PAIR_REQUEST, ProtoWriter().string(1, "androidtv-remote").string(2, clientName))

    private fun encoding() = ProtoWriter().int(1, ENCODING_HEX).int(2, CODE_LENGTH)

    fun pairingOption() = pairing(
        PAIR_OPTION,
        ProtoWriter().message(1, encoding()).int(3, ROLE_INPUT)
    )

    fun pairingConfiguration() = pairing(
        PAIR_CONFIGURATION,
        ProtoWriter().message(1, encoding()).int(2, ROLE_INPUT)
    )

    fun pairingSecret(secret: ByteArray) = pairing(PAIR_SECRET, ProtoWriter().bytes(1, secret))

    /** True when a pairing reply carries status 200. */
    fun pairingOk(reply: ProtoMessage) = reply.long(2) == STATUS_OK

    private fun unsigned(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        return if (b.size > 1 && b[0] == 0.toByte()) b.copyOfRange(1, b.size) else b
    }

    /**
     * The pairing secret: SHA-256 over the client key (modulus, exponent), the TV key
     * (modulus, exponent) and the last two bytes of the on-screen code. The first byte of the
     * code is a check byte that must equal the first byte of the hash. Returns null when the
     * code is not 6 hex characters or the check byte does not match (a typo).
     */
    fun pairingSecretFor(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray? {
        val text = code.trim()
        if (text.length != CODE_LENGTH || !text.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val bytes = ByteArray(3) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").run {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(bytes.copyOfRange(1, 3))
            digest()
        }
        return if (hash[0] == bytes[0]) hash else null
    }

    // ---- control (port 6466) ----

    // RemoteMessage field numbers
    const val R_CONFIGURE = 1
    const val R_SET_ACTIVE = 2
    const val R_ERROR = 3
    const val R_PING_REQUEST = 8
    const val R_PING_RESPONSE = 9
    const val R_KEY_INJECT = 10
    const val R_IME_KEY_INJECT = 20
    const val R_IME_BATCH_EDIT = 21
    const val R_IME_SHOW_REQUEST = 22
    const val R_START = 40
    const val R_SET_VOLUME_LEVEL = 50
    const val R_SET_PREFERRED_AUDIO_DEVICE = 60
    const val R_APP_LINK_LAUNCH = 90

    // Capability feature flags (RemoteConfigure.code1 / RemoteSetActive.active)
    const val FEATURE_PING = 1
    const val FEATURE_KEY = 2
    const val FEATURE_IME = 4
    const val FEATURE_VOICE = 8
    const val FEATURE_POWER = 32
    const val FEATURE_VOLUME = 64
    const val FEATURE_APP_LINK = 512

    const val SUPPORTED_FEATURES =
        FEATURE_PING or FEATURE_KEY or FEATURE_IME or FEATURE_POWER or FEATURE_VOLUME or FEATURE_APP_LINK

    private const val DIRECTION_SHORT = 3

    fun negotiateFeatures(serverFeatures: Int): Int =
        if (serverFeatures == 0) SUPPORTED_FEATURES else ((SUPPORTED_FEATURES and serverFeatures) or FEATURE_PING)

    fun remoteConfigure(features: Int = SUPPORTED_FEATURES) = ProtoWriter().message(
        R_CONFIGURE,
        ProtoWriter().int(1, features).message(
            2,
            ProtoWriter().string(1, "TvRemote").string(2, "Harold").int(3, 1).string(4, "1")
                .string(5, "com.harold.tvremote").string(6, "1.0.0")
        )
    ).build()

    fun remoteSetActive(features: Int = SUPPORTED_FEATURES) =
        ProtoWriter().message(R_SET_ACTIVE, ProtoWriter().int(1, features)).build()

    fun pingResponse(request: ProtoMessage) =
        ProtoWriter().message(R_PING_RESPONSE, ProtoWriter().int(1, request.long(1))).build()

    fun keyInject(keyCode: Int) = ProtoWriter().message(
        R_KEY_INJECT,
        ProtoWriter().int(1, keyCode).int(2, DIRECTION_SHORT)
    ).build()

    fun appLink(link: String): ByteArray {
        require(link.isNotBlank()) { "App link cannot be blank" }
        return ProtoWriter().message(R_APP_LINK_LAUNCH, ProtoWriter().string(1, link)).build()
    }

    /**
     * Maps known TV package names to verified App Links, passes through explicit URIs and
     * `intent:` links verbatim, and falls back to `market://launch?id=` for other packages.
     */
    fun appLinkFor(target: String): String {
        val t = target.trim()
        if (t.isEmpty()) return ""
        if (t.contains("://") || t.startsWith("intent:", ignoreCase = true)) return t
        return when (t) {
            "com.google.android.youtube.tv" -> "https://www.youtube.com"
            "com.netflix.ninja" -> "https://www.netflix.com/title"
            else -> "market://launch?id=$t"
        }
    }

    /** Types [text] into the text field currently focused on the TV. */
    fun imeText(text: String, imeCounter: Int, fieldCounter: Int) = ProtoWriter().message(
        R_IME_BATCH_EDIT,
        ProtoWriter().int(1, imeCounter).int(2, fieldCounter).message(
            3,
            ProtoWriter().int(1, 1).message(
                2,
                ProtoWriter().int(1, text.length - 1).int(2, text.length - 1).string(3, text)
            )
        )
    ).build()

    /** Android KeyEvent codes. */
    fun androidKeyCode(key: RemoteKey): Int = when (key) {
        RemoteKey.UP -> 19
        RemoteKey.DOWN -> 20
        RemoteKey.LEFT -> 21
        RemoteKey.RIGHT -> 22
        RemoteKey.OK -> 23 // DPAD_CENTER
        RemoteKey.ENTER -> 66
        RemoteKey.BACK -> 4
        RemoteKey.HOME -> 3
        RemoteKey.MENU -> 82
        RemoteKey.POWER -> 26
        RemoteKey.SOURCE -> 178 // TV_INPUT
        RemoteKey.VOL_UP -> 24
        RemoteKey.VOL_DOWN -> 25
        RemoteKey.MUTE -> 164
        RemoteKey.CH_UP -> 166
        RemoteKey.CH_DOWN -> 167
        RemoteKey.PLAY -> 126
        RemoteKey.PAUSE -> 127
        RemoteKey.REWIND -> 89
        RemoteKey.FAST_FORWARD -> 90
        else -> 7 + key.name.removePrefix("DIGIT_").toInt() // KEYCODE_0 is 7
    }

    /** Android KeyEvent codes for advanced TV shortcuts, or null when unsupported on Android TV Remote v2. */
    fun androidShortcutCode(shortcut: TvShortcut): Int? = when (shortcut) {
        TvShortcut.SETTINGS -> 176 // KEYCODE_SETTINGS
        TvShortcut.BLUETOOTH -> 225 // KEYCODE_PAIRING
        TvShortcut.INFO -> 165 // KEYCODE_INFO
        TvShortcut.GUIDE -> 172 // KEYCODE_GUIDE
        TvShortcut.CAPTIONS -> 175 // KEYCODE_CAPTIONS
        TvShortcut.SLEEP -> 223 // KEYCODE_SLEEP
        TvShortcut.WIFI, TvShortcut.PICTURE_MODE, TvShortcut.AUDIO_OUTPUT -> null
    }
}
