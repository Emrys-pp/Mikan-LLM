package com.emrys.mikan.core.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Finds the device's own adbd through DNS-SD, the way the system's wireless-debugging screen
 * advertises it. `_adb-tls-pairing._tcp` exists only while the pair-by-code dialog is open,
 * `_adb-tls-connect._tcp` exists the whole time wireless debugging is on — so the port never has to
 * be typed, and it survives a reboot.
 */
class AdbMdns(
    context: Context,
    private val serviceType: String,
    private val onFound: (port: Int) -> Unit
) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private var registered = false
    private var running = false

    fun start() {
        if (running) return
        running = true
        runCatching {
            nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            registered = true
        }.onFailure { Log.w(TAG, "discoverServices($serviceType) failed", it) }
    }

    fun stop() {
        if (!running) return
        running = false
        if (registered) {
            runCatching { nsd.stopServiceDiscovery(discoveryListener) }
            registered = false
        }
    }

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "start discovery failed: $serviceType $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

        override fun onServiceFound(info: NsdServiceInfo) {
            runCatching {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        if (!running) return
                        // Only accept our own adbd, not a neighbour's phone on the same Wi-Fi.
                        val host = info.host?.hostAddress ?: return
                        if (!isLocalAddress(host)) return
                        if (!isPortBusy(info.port)) return
                        Log.d(TAG, "$serviceType -> ${info.port}")
                        onFound(info.port)
                    }
                })
            }
        }

        override fun onServiceLost(info: NsdServiceInfo) = Unit
    }

    companion object {
        const val TLS_CONNECT = "_adb-tls-connect._tcp"
        const val TLS_PAIRING = "_adb-tls-pairing._tcp"
        private const val TAG = "MikanAdbMdns"

        /** Waits up to [timeoutMs] for a locally advertised adbd port; null when nothing shows up. */
        @JvmStatic
        fun findPort(context: Context, serviceType: String, timeoutMs: Long): Int? {
            val latch = CountDownLatch(1)
            var found = 0
            val mdns = AdbMdns(context, serviceType) { port ->
                if (found == 0) {
                    found = port
                    latch.countDown()
                }
            }
            return try {
                mdns.start()
                if (latch.await(timeoutMs, TimeUnit.MILLISECONDS)) found else null
            } finally {
                mdns.stop()
            }
        }

        private fun isLocalAddress(address: String): Boolean = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence().any { nif ->
                nif.inetAddresses.asSequence().any { it.hostAddress == address }
            }
        }.getOrDefault(false)

        private fun isPortBusy(port: Int): Boolean = try {
            ServerSocket().use {
                it.bind(InetSocketAddress("127.0.0.1", port), 1)
                false
            }
        } catch (e: Exception) {
            true
        }
    }
}