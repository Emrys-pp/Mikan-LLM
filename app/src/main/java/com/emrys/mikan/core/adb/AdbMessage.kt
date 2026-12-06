package com.emrys.mikan.core.adb

import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdbMessage(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val data_length: Int,
    val data_crc32: Int,
    val magic: Int,
    val data: ByteArray?
) {

    constructor(command: Int, arg0: Int, arg1: Int, data: String) : this(
        command, arg0, arg1, "$data\u0000".toByteArray()
    )

    constructor(command: Int, arg0: Int, arg1: Int, data: ByteArray?) : this(
        command, arg0, arg1, data?.size ?: 0, crc32(data), (command.toLong() xor 0xFFFFFFFF).toInt(), data
    )

    fun validate(): Boolean {
        if (command != magic xor -0x1) return false
        if (data_length != 0 && crc32(data) != data_crc32) return false
        return true
    }

    fun validateOrThrow() {
        if (!validate()) throw AdbException("bad message ${toStringShort()}")
    }

    fun toByteArray(): ByteArray {
        val length = HEADER_LENGTH + (data?.size ?: 0)
        return ByteBuffer.allocate(length).apply {
            order(ByteOrder.LITTLE_ENDIAN)
            putInt(command)
            putInt(arg0)
            putInt(arg1)
            putInt(data_length)
            putInt(data_crc32)
            putInt(magic)
            if (data != null) put(data)
        }.array()
    }

    override fun toString() = "AdbMessage(${toStringShort()})"

    fun toStringShort(): String {
        val name = when (command) {
            AdbProtocol.A_SYNC -> "A_SYNC"
            AdbProtocol.A_CNXN -> "A_CNXN"
            AdbProtocol.A_AUTH -> "A_AUTH"
            AdbProtocol.A_OPEN -> "A_OPEN"
            AdbProtocol.A_OKAY -> "A_OKAY"
            AdbProtocol.A_CLSE -> "A_CLSE"
            AdbProtocol.A_WRTE -> "A_WRTE"
            AdbProtocol.A_STLS -> "A_STLS"
            else -> command.toString()
        }
        return "command=$name, arg0=$arg0, arg1=$arg1, len=$data_length"
    }

    companion object {
        const val HEADER_LENGTH = 24

        private fun crc32(data: ByteArray?): Int {
            if (data == null) return 0
            var res = 0
            for (b in data) res += if (b >= 0) b.toInt() else b + 256
            return res
        }
    }
}
