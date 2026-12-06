package com.emrys.mikan.core.adb

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLSocket

/** Minimal ADB client: connects to adbd (TLS when it asks), opens one `shell:` stream per command. */
class AdbClient(private val host: String, private val port: Int, private val key: AdbKey) : Closeable {

    private lateinit var socket: Socket
    private lateinit var plainInputStream: DataInputStream
    private lateinit var plainOutputStream: DataOutputStream

    private var useTls = false
    private var tlsSocket: SSLSocket? = null
    private lateinit var tlsInputStream: DataInputStream
    private lateinit var tlsOutputStream: DataOutputStream

    private val inputStream get() = if (useTls) tlsInputStream else plainInputStream
    private val outputStream get() = if (useTls) tlsOutputStream else plainOutputStream

    val isConnected: Boolean get() = runCatching { socket.isConnected && !socket.isClosed }.getOrDefault(false)

    @Synchronized
    fun connect() {
        socket = Socket(host, port)
        socket.tcpNoDelay = true
        socket.soTimeout = 15_000
        plainInputStream = DataInputStream(socket.getInputStream())
        plainOutputStream = DataOutputStream(socket.getOutputStream())

        write(AdbProtocol.A_CNXN, AdbProtocol.A_VERSION, AdbProtocol.A_MAXDATA, "host::")

        var message = read()
        if (message.command == AdbProtocol.A_STLS) {
            write(AdbProtocol.A_STLS, AdbProtocol.A_STLS_VERSION, 0)

            val ssl = key.sslContext.socketFactory.createSocket(socket, host, port, true) as SSLSocket
            ssl.startHandshake()
            tlsSocket = ssl
            tlsInputStream = DataInputStream(ssl.inputStream)
            tlsOutputStream = DataOutputStream(ssl.outputStream)
            useTls = true
            message = read()
        }

        // Either side may now challenge us with a token; answer until we get CNXN.
        var rounds = 0
        while (message.command == AdbProtocol.A_AUTH && rounds++ < 4) {
            when (message.arg0) {
                AdbProtocol.ADB_AUTH_TOKEN -> write(AdbProtocol.A_AUTH, AdbProtocol.ADB_AUTH_SIGNATURE, 0, key.sign(message.data!!))
                else -> write(AdbProtocol.A_AUTH, AdbProtocol.ADB_AUTH_RSAPUBLICKEY, 0, key.adbPublicKey)
            }
            message = read()
        }
        if (message.command != AdbProtocol.A_CNXN) throw AdbException("adbd replied ${message.toStringShort()} instead of CNXN")
    }

    /**
     * Runs one shell command and returns everything it printed.
     *
     * adbd does not promise a strict OKAY → WRTE → CLSE order (and a command that was abandoned on
     * timeout leaves messages behind), so this consumes every message, keeps only the ones that
     * belong to our stream id, and gives up on its own deadline instead of throwing.
     */
    @Synchronized
    fun shell(command: String, timeoutMs: Long = 20_000): String {
        if (!::plainOutputStream.isInitialized) throw AdbException("not connected")
        val localId = 1
        drainPending()
        socket.soTimeout = 800
        write(AdbProtocol.A_OPEN, localId, 0, "shell:" + command)

        val out = java.io.ByteArrayOutputStream()
        var remoteId = 0
        var idle = 0
        val deadline = System.currentTimeMillis() + timeoutMs
        socket.soTimeout = 800
        while (System.currentTimeMillis() < deadline) {
            val message = try {
                read().also { idle = 0 }
            } catch (e: java.net.SocketTimeoutException) {
                // Some adbd builds never send CLSE; two quiet seconds after output means it is done.
                if (out.size() > 0 && ++idle >= 3) break
                continue
            }
            // Messages for our stream carry our local id in arg1; the device's id rides in arg0.
            val mine = message.arg1 == localId || message.arg0 == localId
            when (message.command) {
                AdbProtocol.A_OKAY -> if (mine) remoteId = message.arg0
                AdbProtocol.A_WRTE -> {
                    if (!mine) continue
                    if (remoteId == 0) remoteId = message.arg0
                    message.data?.let { if (it.isNotEmpty()) out.write(it) }
                    write(AdbProtocol.A_OKAY, localId, remoteId)
                }
                AdbProtocol.A_CLSE -> {
                    if (mine) {
                        if (remoteId == 0) remoteId = message.arg0
                        write(AdbProtocol.A_CLSE, localId, remoteId)
                        socket.soTimeout = 15_000
                        return out.toString("UTF-8")
                    }
                }
            }
        }
        socket.soTimeout = 15_000
        return out.toString("UTF-8")
    }

    /** Throws away whatever the previous (timed-out) command left in the socket. */
    private fun drainPending() {
        val old = socket.soTimeout
        socket.soTimeout = 100
        try {
            while (true) read()
        } catch (t: Throwable) {
            // A timeout means the socket is quiet again; anything else means it is unusable.
        } finally {
            socket.soTimeout = old
        }
    }

    private fun write(command: Int, arg0: Int, arg1: Int, data: ByteArray? = null) = write(AdbMessage(command, arg0, arg1, data))

    private fun write(command: Int, arg0: Int, arg1: Int, data: String) = write(AdbMessage(command, arg0, arg1, data))

    private fun write(message: AdbMessage) {
        outputStream.write(message.toByteArray())
        outputStream.flush()
    }

    private fun read(): AdbMessage {
        val header = ByteArray(AdbMessage.HEADER_LENGTH)
        inputStream.readFully(header)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val dataLength = buffer.int
        val checksum = buffer.int
        val magic = buffer.int
        if (dataLength < 0 || dataLength > 16 * 1024 * 1024) throw AdbException("bad length $dataLength")
        val data = if (dataLength > 0) ByteArray(dataLength).also { inputStream.readFully(it) } else null
        val message = AdbMessage(command, arg0, arg1, dataLength, checksum, magic, data)
        message.validateOrThrow()
        return message
    }

    override fun close() {
        runCatching { tlsSocket?.close() }
        runCatching { socket.close() }
    }
}
