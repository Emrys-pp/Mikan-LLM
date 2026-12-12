package com.emrys.mikan.core.adb

import com.emrys.mikan.Str

import com.emrys.mikan.R

import android.content.Context
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The app's own link to adbd over wireless debugging — the same thing Shizuku does, minus Shizuku.
 * Pairing (one time, with the 6-digit code from developer options) registers this app's RSA key on
 * the device; afterwards `connect()` opens a TLS connection to the connect port and every command
 * becomes a `shell:` stream. Commands run serialized on one thread because a single ADB connection
 * carries one stream at a time in this client.
 */
object AdbShell {
    private const val TAG = "MikanAdb"

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mikan-adb").apply { isDaemon = true }
    }

    @Volatile
    private var client: AdbClient? = null

    @Volatile
    private var address: String = ""

    /** Kept only so a dropped link can be rebuilt without asking the caller for a Context. */
    @Volatile
    private var appContext: android.content.Context? = null

    /** Last failure text for the settings page; blank when the link is healthy. */
    @Volatile
    var lastError: String = ""
        private set

    /** Name shown to adbd, so the key can be recognised in `adb_keys` on the device. */
    private const val KEY_NAME = "mikan@android"

    fun connected(): Boolean = client?.isConnected == true

    fun address(): String = address

    /** Reads the saved connect address ("host:port") out of the regular preferences. */
    fun savedAddress(context: Context): String =
        context.getSharedPreferences("mikan_adb", Context.MODE_PRIVATE).getString("connect", "") ?: ""

    fun saveAddress(context: Context, addr: String) {
        context.getSharedPreferences("mikan_adb", Context.MODE_PRIVATE)
            .edit().putString("connect", addr.trim()).apply()
    }

    fun forget(context: Context) {
        disconnect()
        context.getSharedPreferences("mikan_adb", Context.MODE_PRIVATE)
            .edit().remove("connect").apply()
    }

    /**
     * Pairs with the device. Throws with a readable message when the code is wrong or the pairing
     * service is not listening (wireless debugging dialog closed).
     */
    fun pair(context: Context, host: String, port: Int, code: String): Boolean {
        val key = AdbKey(context, KEY_NAME)
        AdbPairingClient(host, port, code.filter { it.isDigit() }, key).use { it.start() }
        return true
    }

    /** Connects to the saved address; reconnects when the old socket died. */
    fun connect(context: Context, addr: String = savedAddress(context)): String {
        val (host, port) = split(addr) ?: return Str.get(R.string.err_addr_format)
        disconnect()
        appContext = context.applicationContext
        lastError = ""
        address = "$host:$port"
        try {
            val c = AdbClient(host, port, AdbKey(context, KEY_NAME))
            c.connect()
            client = c
            return ""
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
            Log.w(TAG, "connect failed", t)
            return lastError
        }
    }

    fun disconnect() {
        client?.let { runCatching { it.close() } }
        client = null
    }

    /**
     * Connects on its own: the saved address first, then adbd's advertised connect port. Returns
     * blank on success, otherwise a readable reason. Wireless debugging being on is the only
     * prerequisite — the port changes after every reboot, so it is never worth remembering.
     */
    fun connectAuto(context: Context, timeoutMs: Long = 8_000): String {
        if (connected()) return ""
        val saved = savedAddress(context)
        if (saved.isNotBlank()) {
            val err = connect(context, saved)
            if (err.isBlank()) return ""
            Log.w(TAG, "saved address failed: $err")
        }
        val port = AdbMdns.findPort(context, AdbMdns.TLS_CONNECT, timeoutMs)
            ?: return Str.get(R.string.err_port_not_found)
        return connect(context, "127.0.0.1:" + port)
    }

    /** Non-blocking re-connect used before a generation run; leaves the old link alone if it works. */
    fun ensureConnected(context: Context) {
        if (connected()) return
        runCatching { executor.submit { connectAuto(context, 4_000) } }
    }

    /** Blocking; returns "!ERR ..." like the Shizuku path so the diagnostics line stays uniform. */
    fun output(cmd: String, timeoutMs: Long = 12_000): String {
        var c = client
        if (c == null) {
            appContext?.let { connectAuto(it, 4_000) }
            c = client
        }
        if (c == null) return Str.get(R.string.err_shell_offline)
        val future = executor.submit<String> {
            try {
                c.shell(cmd, timeoutMs)
            } catch (t: Throwable) {
                disconnect()
                lastError = t.message ?: t.javaClass.simpleName
                "!ERR " + lastError
            }
        }
        return try {
            future.get(timeoutMs + 4_000, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            future.cancel(true)
            Str.get(R.string.err_shell_timeout)
        }
    }

    /** Exit status is not carried by `shell:`; success means the stream ran and printed no error. */
    fun run(cmd: String, timeoutMs: Long = 8_000): Int {
        val out = output(cmd, timeoutMs)
        return if (out.startsWith("!ERR")) -1 else 0
    }

    fun split(addr: String): Pair<String, Int>? {
        val a = addr.trim()
        val i = a.lastIndexOf(':')
        if (i <= 0) return null
        val port = a.substring(i + 1).toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return a.substring(0, i) to port
    }
}
