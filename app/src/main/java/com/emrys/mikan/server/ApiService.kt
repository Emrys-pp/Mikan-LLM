package com.emrys.mikan.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.emrys.mikan.App
import com.emrys.mikan.Str
import com.emrys.mikan.R
import com.emrys.mikan.core.LlmEngine
import com.emrys.mikan.data.Prefs
import com.emrys.mikan.ui.MainActivity
import java.net.Inet4Address
import java.net.NetworkInterface

object ApiState {
    @Volatile
    var running: Boolean = false

    @Volatile
    var port: Int = 8080

    @Volatile
    var address: String = ""

    /** Live counters for the notification, written by ApiServer during a request. */
    @Volatile
    var generating: Boolean = false

    fun localIp(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.asSequence() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress ?: ""
        } catch (e: Exception) {
            ""
        }
    }
}

class ApiService : Service() {

    private var server: ApiServer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastBody: String = ""

    /**
     * The notification is the only place a phone user can watch an API request that was
     * triggered from a browser, so poll the live counters while the server runs and push
     * a fresh body only when the text actually changes (notify() every 700 ms would flicker).
     */
    private val ticker = object : Runnable {
        override fun run() {
            if (server != null) {
                updateNotification(progressText())
                handler.postDelayed(this, 700)
            }
        }
    }

    private fun progressText(): String? {
        if (!ApiState.generating) return null
        // Read the engine directly so the non-streaming path (which has no per-token
        // callback) also reports progress instead of sitting at 0.
        val tokens = LlmEngine.liveTokens
        val speed = LlmEngine.tokensPerSecond
        return if (speed > 0f) {
            Str.get(R.string.api_generating_speed, tokens, speed)
        } else {
            Str.get(R.string.api_generating, tokens)
        }
    }

    private fun updateNotification(text: String?) {
        val body = text ?: "http://${ApiState.address.ifBlank { "0.0.0.0" }}:${ApiState.port}/v1"
        if (body == lastBody) return
        lastBody = body
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // must be called within 5s of startForegroundService()
        startForeground(NOTIFICATION_ID, buildNotification(Str.get(R.string.api_starting)))
        if (intent?.action == ACTION_STOP) {
            stopServer()
            stopSelf()
            return START_NOT_STICKY
        }
        startServer()
        return START_STICKY
    }

    private fun startServer() {
        if (server != null) return
        val prefs = Prefs(this)
        val port = prefs.port
        try {
            val s = ApiServer(port, prefs, this@ApiService) { path ->
                // The controller owns model state, so route switches through it; a service can
                // outlive a not-yet-created controller only in theory, hence runCatching.
                runCatching { (application as App).controller.switchModelBlocking(path) }
                    .getOrElse { Str.get(R.string.api_not_ready) }
            }
            s.start()
            server = s
            ApiState.running = true
            ApiState.port = port
            ApiState.address = ApiState.localIp()
            lastBody = ""
            startForeground(NOTIFICATION_ID, buildNotification(null))
            handler.postDelayed(ticker, 700)
        } catch (e: Exception) {
            ApiState.running = false
            startForeground(NOTIFICATION_ID, buildNotification(Str.get(R.string.api_port_busy)))
            stopSelf()
        }
    }

    private fun stopServer() {
        server?.stop()
        server = null
        ApiState.running = false
    }

    private fun buildNotification(text: String?): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, Str.get(R.string.api_channel_name), NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ip = ApiState.address.ifBlank { "0.0.0.0" }
        val body = text ?: "http://$ip:${ApiState.port}/v1"
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(Str.get(R.string.api_notif_title))
            .setContentText(body)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        stopServer()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "mikan_api"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.emrys.mikan.STOP_API"

        fun start(context: Context) {
            val intent = Intent(context, ApiService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ApiService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
