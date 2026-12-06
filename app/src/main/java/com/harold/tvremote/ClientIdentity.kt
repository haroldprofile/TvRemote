package com.harold.tvremote

import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.TimeZone
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory

/** The phone's own TLS identity (self-signed certificate plus key) used to pair with a Google TV. */
class ClientIdentity(val certificate: X509Certificate, val privateKey: PrivateKey) {

    /** Text form kept in the app store: certificate and key, both base64. */
    fun serialize(): String =
        Base64.getEncoder().encodeToString(certificate.encoded) + "\n" +
            Base64.getEncoder().encodeToString(privateKey.encoded)

    fun keyManagers(): Array<KeyManager> {
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null)
        ks.setKeyEntry("client", privateKey, CharArray(0), arrayOf(certificate))
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, CharArray(0))
        return kmf.keyManagers
    }

    companion object {
        fun parse(text: String): ClientIdentity? = try {
            val (c, k) = text.lines()
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(Base64.getDecoder().decode(c))) as X509Certificate
            val key = KeyFactory.getInstance("RSA")
                .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(k)))
            ClientIdentity(cert, key)
        } catch (e: Exception) {
            null
        }

        fun generate(): ClientIdentity {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            return ClientIdentity(selfSigned(pair, "tvremote"), pair.private)
        }

        // ---- minimal DER writer, enough for a self-signed SHA256withRSA certificate ----

        private fun tlv(tag: Int, content: ByteArray): ByteArray {
            val len = content.size
            val header = when {
                len < 0x80 -> byteArrayOf(tag.toByte(), len.toByte())
                len < 0x100 -> byteArrayOf(tag.toByte(), 0x81.toByte(), len.toByte())
                else -> byteArrayOf(tag.toByte(), 0x82.toByte(), (len shr 8).toByte(), len.toByte())
            }
            return header + content
        }

        private fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
        private val sha256WithRsa = seq(
            tlv(0x06, byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)),
            tlv(0x05, ByteArray(0))
        )

        private fun name(cn: String) = seq(
            tlv(0x31, seq(tlv(0x06, byteArrayOf(0x55, 0x04, 0x03)), tlv(0x0C, cn.toByteArray())))
        )

        private fun time(date: Date, general: Boolean): ByteArray {
            val fmt = SimpleDateFormat(if (general) "yyyyMMddHHmmss'Z'" else "yyMMddHHmmss'Z'")
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return tlv(if (general) 0x18 else 0x17, fmt.format(date).toByteArray())
        }

        private fun selfSigned(pair: KeyPair, cn: String): X509Certificate {
            val now = System.currentTimeMillis()
            val serial = BigInteger(64, SecureRandom()).abs().add(BigInteger.ONE)
            val tbs = seq(
                tlv(0xA0, tlv(0x02, byteArrayOf(2))), // version 3
                tlv(0x02, serial.toByteArray()),
                sha256WithRsa,
                name(cn),
                seq(time(Date(now - 86_400_000L), false), time(Date(now + 30L * 365 * 86_400_000L), true)),
                name(cn),
                pair.public.encoded
            )
            val sig = Signature.getInstance("SHA256withRSA").run {
                initSign(pair.private)
                update(tbs)
                sign()
            }
            val der = seq(tbs, sha256WithRsa, tlv(0x03, byteArrayOf(0) + sig))
            return CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        }
    }
}
