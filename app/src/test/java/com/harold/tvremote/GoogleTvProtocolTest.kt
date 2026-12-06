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
        assertEquals("market://launch?id=com.netflix.ninja", GoogleTvProtocol.appLinkFor("com.netflix.ninja"))
        assertEquals("https://www.youtube.com/", GoogleTvProtocol.appLinkFor(" https://www.youtube.com/ "))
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
