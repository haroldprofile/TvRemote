package com.harold.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

class GoogleTvProtocolTest {

    @Test
    fun protoRoundTrip() {
        val bytes = ProtoWriter().int(1, 300).string(2, "hi").message(3, ProtoWriter().int(1, 7)).build()
        val m = Proto.parse(bytes)
        assertEquals(300L, m.long(1))
        assertEquals("hi", m.string(2))
        assertEquals(7L, m.message(3)!!.long(1))
    }

    @Test
    fun framingUsesVarintLength() {
        val payload = ByteArray(200) { 1 }
        val framed = Proto.frame(payload)
        assertEquals(2, framed.size - payload.size) // 200 needs a 2-byte varint
        assertArrayEquals(payload, Proto.readFrame(ByteArrayInputStream(framed)))
    }

    @Test
    fun keyInjectEncodesCodeAndShortPress() {
        val m = Proto.parse(GoogleTvProtocol.keyInject(19)).message(GoogleTvProtocol.R_KEY_INJECT)!!
        assertEquals(19L, m.long(1))
        assertEquals(3L, m.long(2))
    }

    @Test
    fun everyKeyHasAndroidCode() {
        assertEquals(19, GoogleTvProtocol.androidKeyCode(RemoteKey.UP))
        assertEquals(23, GoogleTvProtocol.androidKeyCode(RemoteKey.OK))
        assertEquals(4, GoogleTvProtocol.androidKeyCode(RemoteKey.BACK))
        assertEquals(24, GoogleTvProtocol.androidKeyCode(RemoteKey.VOL_UP))
        assertEquals(164, GoogleTvProtocol.androidKeyCode(RemoteKey.MUTE))
        assertEquals(7, GoogleTvProtocol.androidKeyCode(RemoteKey.DIGIT_0))
        assertEquals(16, GoogleTvProtocol.androidKeyCode(RemoteKey.DIGIT_9))
        val codes = RemoteKey.values().map { GoogleTvProtocol.androidKeyCode(it) }
        assertEquals(RemoteKey.values().size, codes.toSet().size)
    }

    @Test
    fun appTargets() {
        assertEquals("https://www.youtube.com", GoogleTvProtocol.appLinkFor("com.google.android.youtube.tv"))
        assertEquals("https://www.netflix.com/title", GoogleTvProtocol.appLinkFor("com.netflix.ninja"))
        assertEquals(
            "market://launch?id=io.gh.reisxd.tizentube.cobalt",
            GoogleTvProtocol.appLinkFor("io.gh.reisxd.tizentube.cobalt")
        )
        assertEquals("https://www.youtube.com/", GoogleTvProtocol.appLinkFor(" https://www.youtube.com/ "))
        assertEquals(
            "intent://launch#Intent;package=io.gh.reisxd.tizentube.cobalt;end",
            GoogleTvProtocol.appLinkFor("  intent://launch#Intent;package=io.gh.reisxd.tizentube.cobalt;end  ")
        )
        assertEquals("INTENT://foo", GoogleTvProtocol.appLinkFor("INTENT://foo"))
        assertEquals("", GoogleTvProtocol.appLinkFor("   "))
    }

    @Test
    fun supportedFeaturesAndNegotiation() {
        assertEquals(615, GoogleTvProtocol.SUPPORTED_FEATURES)
        assertTrue((GoogleTvProtocol.SUPPORTED_FEATURES and GoogleTvProtocol.FEATURE_PING) != 0)
        assertTrue((GoogleTvProtocol.SUPPORTED_FEATURES and GoogleTvProtocol.FEATURE_APP_LINK) != 0)
        assertEquals(0, GoogleTvProtocol.SUPPORTED_FEATURES and GoogleTvProtocol.FEATURE_VOICE)

        assertEquals(GoogleTvProtocol.SUPPORTED_FEATURES, GoogleTvProtocol.negotiateFeatures(0))
        // Server announces VOICE + KEY + APP_LINK without PING -> client drops VOICE and keeps PING.
        val negotiated = GoogleTvProtocol.negotiateFeatures(
            GoogleTvProtocol.FEATURE_KEY or GoogleTvProtocol.FEATURE_VOICE or GoogleTvProtocol.FEATURE_APP_LINK
        )
        assertEquals(
            GoogleTvProtocol.FEATURE_PING or GoogleTvProtocol.FEATURE_KEY or GoogleTvProtocol.FEATURE_APP_LINK,
            negotiated
        )
    }

    @Test
    fun appLinkEncodesField90AndNestedField1() {
        val bytes = GoogleTvProtocol.appLink("https://www.youtube.com")
        // Field 90, wire type 2 -> (90 shl 3) or 2 = 722 -> varint bytes 0xD2 0x05
        assertEquals(0xD2.toByte(), bytes[0])
        assertEquals(0x05.toByte(), bytes[1])
        val parsed = Proto.parse(bytes)
        assertEquals("https://www.youtube.com", parsed.message(GoogleTvProtocol.R_APP_LINK_LAUNCH)?.string(1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun appLinkRejectsBlank() {
        GoogleTvProtocol.appLink("   ")
    }

    @Test(expected = IllegalStateException::class)
    fun protoParseRejectsOutOfBoundsLength() {
        // Field 1 wire type 2 (0x0A), length 50 (0x32), only 2 payload bytes follow.
        Proto.parse(byteArrayOf(0x0A, 0x32, 0x01, 0x02))
    }

    @Test(expected = IllegalStateException::class)
    fun protoParseRejectsNegativeLength() {
        // Field 1 wire type 2 (0x0A), 32-bit negative length varint (-1 in int32: 0xFF 0xFF 0xFF 0xFF 0x0F).
        Proto.parse(byteArrayOf(0x0A, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x0F))
    }

    private fun rsa() = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }
        .generateKeyPair().public as RSAPublicKey

    @Test
    fun pairingSecretMatchesManualHash() {
        val client = rsa()
        val server = rsa()
        fun u(n: BigInteger) = n.toByteArray().let { if (it[0] == 0.toByte() && it.size > 1) it.copyOfRange(1, it.size) else it }
        // Find a code whose check byte matches, the way the TV would generate one.
        val tail = byteArrayOf(0x12, 0x34)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(u(client.modulus)); md.update(u(client.publicExponent))
        md.update(u(server.modulus)); md.update(u(server.publicExponent)); md.update(tail)
        val expected = md.digest()
        val code = "%02X1234".format(expected[0].toInt() and 0xFF)
        assertArrayEquals(expected, GoogleTvProtocol.pairingSecretFor(client, server, code))
        assertArrayEquals(expected, GoogleTvProtocol.pairingSecretFor(client, server, code.lowercase()))
    }

    @Test
    fun pairingRejectsBadCodes() {
        val client = rsa()
        val server = rsa()
        assertNull(GoogleTvProtocol.pairingSecretFor(client, server, "12345"))
        assertNull(GoogleTvProtocol.pairingSecretFor(client, server, "12345G"))
        assertNull(GoogleTvProtocol.pairingSecretFor(client, server, "")) 
    }

    @Test
    fun pairingMessagesCarryVersionAndStatus() {
        val m = Proto.parse(GoogleTvProtocol.pairingRequest("TvRemote"))
        assertEquals(2L, m.long(1))
        assertTrue(GoogleTvProtocol.pairingOk(m))
        assertEquals("TvRemote", m.message(GoogleTvProtocol.PAIR_REQUEST)!!.string(2))
    }

    @Test
    fun identityIsAValidCertificateAndSurvivesSaving() {
        val id = ClientIdentity.generate()
        id.certificate.checkValidity()
        id.certificate.verify(id.certificate.publicKey) // self-signed signature is valid
        val back = ClientIdentity.parse(id.serialize())
        assertNotNull(back)
        assertArrayEquals(id.certificate.encoded, back!!.certificate.encoded)
        assertArrayEquals(id.privateKey.encoded, back.privateKey.encoded)
        assertNotNull(id.keyManagers().firstOrNull())
    }
}
