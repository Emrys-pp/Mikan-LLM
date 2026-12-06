package com.emrys.mikan.core.adb

import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLSocket

private const val TAG = "MikanAdbPair"

private const val kCurrentKeyHeaderVersion = 1.toByte()
private const val kMinSupportedKeyHeaderVersion = 1.toByte()
private const val kMaxSupportedKeyHeaderVersion = 1.toByte()
private const val kMaxPeerInfoSize = 8192
private const val kMaxPayloadSize = kMaxPeerInfoSize * 2

private const val kExportedKeyLabel = "adb-label\u0000"
private const val kExportedKeySize = 64

private const val kPairingPacketHeaderSize = 6

private class PeerInfo(val type: Byte, data: ByteArray) {

    val data = ByteArray(kMaxPeerInfoSize - 1)

    init {
        data.copyInto(this.data, 0, 0, data.size.coerceAtMost(kMaxPeerInfoSize - 1))
    }

    fun writeTo(buffer: ByteBuffer) {
        buffer.put(type)
        buffer.put(data)
    }

    companion object {
        fun readFrom(buffer: ByteBuffer): PeerInfo {
            val type = buffer.get()
            val data = ByteArray(kMaxPeerInfoSize - 1)
            buffer.get(data)
            return PeerInfo(type, data)
        }
    }
}

private class PairingPacketHeader(val version: Byte, val type: Byte, val payload: Int) {

    fun writeTo(buffer: ByteBuffer) {
        buffer.put(version)
        buffer.put(type)
        buffer.putInt(payload)
    }

    companion object {
        const val TYPE_SPAKE2_MSG: Byte = 0
        const val TYPE_PEER_INFO: Byte = 1

        fun readFrom(buffer: ByteBuffer): PairingPacketHeader? {
            val version = buffer.get()
            val type = buffer.get()
            val payload = buffer.int
            if (version < kMinSupportedKeyHeaderVersion || version > kMaxSupportedKeyHeaderVersion) {
                Log.e(TAG, "header version mismatch: $version")
                return null
            }
            if (type != TYPE_SPAKE2_MSG && type != TYPE_PEER_INFO) {
                Log.e(TAG, "unknown packet type=$type")
                return null
            }
            if (payload <= 0 || payload > kMaxPayloadSize) {
                Log.e(TAG, "payload out of range: $payload")
                return null
            }
            return PairingPacketHeader(version, type, payload)
        }
    }
}

/** SPAKE2 + AES-GCM over the pairing channel; the crypto lives in libadbpair.so (BoringSSL). */
private class PairingContext private constructor(private val nativePtr: Long) {

    val msg: ByteArray = nativeMsg(nativePtr)

    fun initCipher(theirMsg: ByteArray) = nativeInitCipher(nativePtr, theirMsg)

    fun encrypt(`in`: ByteArray) = nativeEncrypt(nativePtr, `in`)

    fun decrypt(`in`: ByteArray) = nativeDecrypt(nativePtr, `in`)

    fun destroy() = nativeDestroy(nativePtr)

    private external fun nativeMsg(nativePtr: Long): ByteArray
    private external fun nativeInitCipher(nativePtr: Long, theirMsg: ByteArray): Boolean
    private external fun nativeEncrypt(nativePtr: Long, inbuf: ByteArray): ByteArray?
    private external fun nativeDecrypt(nativePtr: Long, inbuf: ByteArray): ByteArray?
    private external fun nativeDestroy(nativePtr: Long)

    companion object {
        fun create(password: ByteArray): PairingContext? {
            val ptr = nativeConstructor(true, password)
            return if (ptr != 0L) PairingContext(ptr) else null
        }

        @JvmStatic
        private external fun nativeConstructor(isClient: Boolean, password: ByteArray): Long
    }
}

/** TLS key exporter of the platform Conscrypt, reached through reflection. */
private fun exportKeyingMaterial(socket: SSLSocket, label: String, context: ByteArray?, length: Int): ByteArray {
    HiddenApiBypass.addHiddenApiExemptions("Lcom/android/org/conscrypt")
    val clazz = Class.forName("com.android.org.conscrypt.Conscrypt")
    val method = clazz.getMethod("exportKeyingMaterial", SSLSocket::class.java, String::class.java, ByteArray::class.java, Int::class.javaPrimitiveType)
    return method.invoke(null, socket, label, context, length) as ByteArray
}

/**
 * Wireless-debugging pairing client (adb pairing). Mirrors adbd's pairing protocol:
 * TLS 1.3 handshake → export keying material → SPAKE2 with "code + keyMaterial" → swap PeerInfo.
 */
class AdbPairingClient(
    private val host: String,
    private val port: Int,
    private val pairCode: String,
    private val key: AdbKey
) : Closeable {

    private var socket: Socket? = null
    private lateinit var inputStream: DataInputStream
    private lateinit var outputStream: DataOutputStream

    private val peerInfo = PeerInfo(0, key.adbPublicKey)
    private var pairingContext: PairingContext? = null

    fun start(): Boolean {
        setupTlsConnection()

        val ctx = pairingContext!!
        // 1. SPAKE2 messages
        val msg = ctx.msg
        writeHeader(PairingPacketHeader(kCurrentKeyHeaderVersion, PairingPacketHeader.TYPE_SPAKE2_MSG, msg.size), msg)
        val theirHeader = readHeader() ?: return false
        if (theirHeader.type != PairingPacketHeader.TYPE_SPAKE2_MSG) return false
        val theirMessage = ByteArray(theirHeader.payload)
        inputStream.readFully(theirMessage)
        if (!ctx.initCipher(theirMessage)) return false

        // 2. PeerInfo (our RSA public key, encrypted)
        val buf = ByteBuffer.allocate(kMaxPeerInfoSize).order(ByteOrder.BIG_ENDIAN)
        peerInfo.writeTo(buf)
        val outbuf = ctx.encrypt(buf.array()) ?: return false
        writeHeader(PairingPacketHeader(kCurrentKeyHeaderVersion, PairingPacketHeader.TYPE_PEER_INFO, outbuf.size), outbuf)

        val infoHeader = readHeader() ?: return false
        if (infoHeader.type != PairingPacketHeader.TYPE_PEER_INFO) return false
        val infoMessage = ByteArray(infoHeader.payload)
        inputStream.readFully(infoMessage)

        val decrypted = ctx.decrypt(infoMessage) ?: throw AdbInvalidPairingCodeException()
        if (decrypted.size != kMaxPeerInfoSize) return false
        PeerInfo.readFrom(ByteBuffer.wrap(decrypted))
        Log.d(TAG, "pairing done")
        return true
    }

    private fun setupTlsConnection() {
        val s = Socket(host, port)
        socket = s
        s.tcpNoDelay = true
        val sslSocket = key.sslContext.socketFactory.createSocket(s, host, port, true) as SSLSocket
        sslSocket.startHandshake()

        inputStream = DataInputStream(sslSocket.inputStream)
        outputStream = DataOutputStream(sslSocket.outputStream)

        val pairCodeBytes = pairCode.toByteArray()
        val keyMaterial = exportKeyingMaterial(sslSocket, kExportedKeyLabel, null, kExportedKeySize)
        val password = ByteArray(pairCodeBytes.size + keyMaterial.size)
        pairCodeBytes.copyInto(password)
        keyMaterial.copyInto(password, pairCodeBytes.size)

        val ctx = PairingContext.create(password)
        checkNotNull(ctx) { "Unable to create PairingContext." }
        pairingContext = ctx
    }

    private fun readHeader(): PairingPacketHeader? {
        val bytes = ByteArray(kPairingPacketHeaderSize)
        inputStream.readFully(bytes)
        return PairingPacketHeader.readFrom(ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN))
    }

    private fun writeHeader(header: PairingPacketHeader, payload: ByteArray) {
        val buffer = ByteBuffer.allocate(kPairingPacketHeaderSize).order(ByteOrder.BIG_ENDIAN)
        header.writeTo(buffer)
        outputStream.write(buffer.array())
        outputStream.write(payload)
        outputStream.flush()
    }

    override fun close() {
        runCatching { inputStream.close() }
        runCatching { outputStream.close() }
        runCatching { socket?.close() }
        pairingContext?.destroy()
    }

    companion object {
        init {
            System.loadLibrary("adbpair")
        }
    }
}
