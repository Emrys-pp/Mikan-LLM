package com.emrys.mikan.core.adb

import android.content.Context
import android.util.Base64
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.cert.X509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec
import java.security.spec.RSAPublicKeySpec
import java.util.Date
import javax.crypto.Cipher
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager

/**
 * The app's ADB identity: one RSA-2048 key, registered on the device during pairing, plus the
 * self-signed certificate the TLS handshake of wireless debugging wants from the client.
 * The private key lives in the app's private preferences (`adb_rsa`).
 */
class AdbKey(context: Context, private val name: String) {

    companion object {
        private const val PREFS = "mikan_adb"
        private const val KEY_RSA = "adb_rsa"

        // PKCS#1 v1.5 SHA-1 DigestInfo prefix; adbd wants the raw RSASSA-PKCS1-v1_5 block.
        private val PADDING = byteArrayOf(
            0x00, 0x01, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
            0x00,
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00,
            0x04, 0x14
        )

        private const val MODULUS_SIZE_WORDS = 64
        private const val MODULUS_SIZE = MODULUS_SIZE_WORDS * 4
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val privateKey: RSAPrivateKey
    private val publicKey: RSAPublicKey
    private val certificate: X509Certificate

    init {
        this.privateKey = getOrCreatePrivateKey()
        this.publicKey = KeyFactory.getInstance("RSA")
            .generatePublic(RSAPublicKeySpec(privateKey.modulus, RSAKeyGenParameterSpec.F4)) as RSAPublicKey

        val signer = JcaContentSignerBuilder("SHA256withRSA").build(privateKey)
        val cert = X509v3CertificateBuilder(
            X500Name("CN=$name"), BigInteger.ONE, Date(0), Date(2461449600L * 1000),
            X500Name("CN=$name"), SubjectPublicKeyInfo.getInstance(publicKey.encoded)
        ).build(signer)
        this.certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(cert.encoded.inputStream()) as X509Certificate
    }

    private fun getOrCreatePrivateKey(): RSAPrivateKey {
        val factory = KeyFactory.getInstance("RSA")
        prefs.getString(KEY_RSA, null)?.let { stored ->
            runCatching {
                return factory.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(stored, Base64.NO_WRAP))) as RSAPrivateKey
            }
        }
        val generator = java.security.KeyPairGenerator.getInstance("RSA")
        generator.initialize(RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4))
        val key = generator.generateKeyPair().private as RSAPrivateKey
        prefs.edit().putString(KEY_RSA, Base64.encodeToString(key.encoded, Base64.NO_WRAP)).apply()
        return key
    }

    /** adbd's public key format: android_pubkey.c + " name\0". */
    val adbPublicKey: ByteArray by lazy {
        val modulus = publicKey.modulus
        val r32 = BigInteger.ZERO.setBit(32)
        val n0inv = modulus.remainder(r32).modInverse(r32).negate()
        val r = BigInteger.ZERO.setBit(MODULUS_SIZE * 8)
        val rr = r.modPow(BigInteger.valueOf(2), modulus)

        val buffer = ByteBuffer.allocate(4 + 4 + MODULUS_SIZE + MODULUS_SIZE + 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(MODULUS_SIZE_WORDS)
        buffer.putInt(n0inv.toInt())
        modulus.littleEndianWords().forEach { buffer.putInt(it) }
        rr.littleEndianWords().forEach { buffer.putInt(it) }
        buffer.putInt(publicKey.publicExponent.toInt())

        val b64 = Base64.encode(buffer.array(), Base64.NO_WRAP)
        val tail = " $name\u0000".toByteArray()
        val out = ByteArray(b64.size + tail.size)
        b64.copyInto(out)
        tail.copyInto(out, b64.size)
        out
    }

    private fun BigInteger.littleEndianWords(): IntArray {
        val out = IntArray(MODULUS_SIZE_WORDS)
        val r32 = BigInteger.ZERO.setBit(32)
        var tmp = add(BigInteger.ZERO)
        for (i in 0 until MODULUS_SIZE_WORDS) {
            val q = tmp.divideAndRemainder(r32)
            tmp = q[0]
            out[i] = q[1].toInt()
        }
        return out
    }

    /** Raw RSASSA-PKCS1-v1_5 signature of a 20-byte token, as adbd expects for AUTH(SIGNATURE). */
    fun sign(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKey)
        cipher.update(PADDING)
        return cipher.doFinal(data)
    }

    val sslContext: SSLContext by lazy {
        val keyManager = object : X509ExtendedKeyManager() {
            override fun chooseClientAlias(keyTypes: Array<out String>, issuers: Array<out Principal>?, socket: Socket?): String? =
                if (keyTypes.contains("RSA")) "key" else null

            override fun getCertificateChain(alias: String?): Array<X509Certificate> =
                if (alias == "key") arrayOf(certificate) else emptyArray()

            override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == "key") privateKey else null

            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null

            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null

            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
        }
        val trustManager = object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket?) = Unit
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine?) = Unit
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        SSLContext.getInstance("TLSv1.3").apply {
            init(arrayOf(keyManager), arrayOf(trustManager), SecureRandom())
        }
    }
}
