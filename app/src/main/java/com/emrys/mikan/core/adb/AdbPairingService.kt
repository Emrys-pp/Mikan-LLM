package com.emrys.mikan.core.adb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.emrys.mikan.R

/**
 * Pairing without leaving the notification shade: the service finds adbd's pairing port through
 * DNS-SD, then posts a notification with an inline text field (RemoteInput) for the 6-digit code.
 * Typing the code there does the TLS + SPAKE2 handshake and connects, so the user only ever copies
 * six digits from the system dialog — no addresses, no port numbers.
 */
class AdbPairingService : Service() {

    companion object {
        private const val TAG = "MikanAdbPair"
        private const val CHANNEL = "mikan_adb_pairing"
        private const val NOTIFICATION_ID = 41
        private const val KEY_CODE = "pair_code"
        private const val EXTRA_PORT = "port"

        private const val ACTION_START = "com.emrys.mikan.adb.PAIR_START"
        private const val ACTION_STOP = "com.emrys.mikan.adb.PAIR_STOP"
        private const val ACTION_REPLY = "com.emrys.mikan.adb.PAIR_REPLY"
        private const val ACTION_CONNECT = "com.emrys.mikan.adb.PAIR_CONNECT"

        private const val REQ_STOP = 1
        private const val REQ_REPLY = 2
        private const val REQ_OPEN = 3

        fun start(context: Context) {
            val i = Intent(context, AdbPairingService::class.java).setAction(ACTION_START)
            runCatching { context.startForegroundService(i) }
                .onFailure { context.startService(i) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, AdbPairingService::class.java).setAction(ACTION_STOP)) }
        }

        /** True when the pairing notification is still on screen. */
        fun running(context: Context): Boolean = runCatching {
            context.getSystemService(NotificationManager::class.java)
                .activeNotifications.any { it.id == NOTIFICATION_ID }
        }.getOrDefault(false)
    }

    private var mdns: AdbMdns? = null
    private var port = 0

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.adb_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                setShowBadge(false)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                mdns?.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_CONNECT -> {
                startForeground(NOTIFICATION_ID, working())
                Thread {
                    val err = AdbShell.connectAuto(this, 10_000)
                    finish(
                        getString(if (err.isBlank()) R.string.adb_pair_ok else R.string.adb_pair_ok_no_link),
                        if (err.isBlank()) getString(R.string.adb_pair_ok_text) else err,
                        retry = ACTION_CONNECT.takeIf { err.isNotBlank() }
                    )
                }.start()
                return START_NOT_STICKY
            }

            ACTION_REPLY -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString().orEmpty()
                val p = intent.getIntExtra(EXTRA_PORT, port)
                if (code.isNotBlank() && p > 0) {
                    startForeground(NOTIFICATION_ID, working())
                    Thread { doPair(code.filter { it.isDigit() }, p) }.start()
                } else {
                    startForeground(NOTIFICATION_ID, searching())
                }
                return START_NOT_STICKY
            }

            else -> {
                startForeground(NOTIFICATION_ID, searching())
                search()
                return START_NOT_STICKY
            }
        }
    }

    private fun search() {
        if (mdns != null) return
        port = 0
        mdns = AdbMdns(this, AdbMdns.TLS_PAIRING) { found ->
            port = found
            notify(input(found))
        }.also { it.start() }
    }

    private fun doPair(code: String, p: Int) {
        val err = runCatching { AdbShell.pair(this, "127.0.0.1", p, code) }
            .exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName } ?: ""
        if (err.isNotBlank()) {
            Log.w(TAG, "pair failed: $err")
            finish(
                getString(R.string.adb_pair_failed),
                when {
                    err.contains("Invalid pairing code", true) -> getString(R.string.adb_pair_wrong_code)
                    err.contains("refused", true) || err.contains("Failed to connect", true) -> getString(R.string.adb_pair_closed)
                    else -> err
                },
                retry = ACTION_START
            )
            return
        }
        mdns?.stop()
        // Pairing only registers the key; the shell link is a separate connection.
        val connectError = AdbShell.connectAuto(this, 10_000)
        finish(
            getString(if (connectError.isBlank()) R.string.adb_pair_ok else R.string.adb_pair_ok_no_link),
            if (connectError.isBlank()) getString(R.string.adb_pair_ok_text) else getString(R.string.adb_pair_ok_no_link_text, connectError),
            retry = ACTION_CONNECT.takeIf { connectError.isNotBlank() }
        )
    }

    private fun finish(title: String, text: String, retry: String?) {
        val n = base()
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
        if (retry != null) {
            val label = if (retry == ACTION_CONNECT) getString(R.string.adb_retry_connect) else getString(R.string.adb_retry)
            n.addAction(action(label, serviceIntent(retry, REQ_STOP)))
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n.build())
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun notify(n: Notification) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n)
    }

    private fun base(): Notification.Builder = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_link)
        .setColor(0xFF2B2620.toInt())
        .setOnlyAlertOnce(true)
        .setAutoCancel(false)

    private fun searching(): Notification = base()
        .setContentTitle(getString(R.string.adb_searching))
        .setContentText(getString(R.string.adb_searching_text))
        .addAction(action(getString(R.string.adb_stop), serviceIntent(ACTION_STOP, REQ_STOP)))
        .build()

    private fun working(): Notification = base()
        .setContentTitle(getString(R.string.adb_pairing))
        .build()

    /** The inline reply: user types the 6 digits straight into the shade. */
    private fun input(foundPort: Int): Notification {
        val remoteInput = RemoteInput.Builder(KEY_CODE)
            .setLabel(getString(R.string.adb_code_label))
            .setAllowFreeFormInput(true)
            .build()
        val intent = Intent(this, AdbPairingService::class.java)
            .setAction(ACTION_REPLY)
            .putExtra(EXTRA_PORT, foundPort)
        val pi = PendingIntent.getService(
            this, REQ_REPLY, intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val reply = Notification.Action.Builder(null, getString(R.string.adb_code_action), pi)
            .addRemoteInput(remoteInput)
            .build()
        return base()
            .setContentTitle(getString(R.string.adb_found, foundPort))
            .setContentText(getString(R.string.adb_found_text))
            .addAction(reply)
            .addAction(action(getString(R.string.adb_stop), serviceIntent(ACTION_STOP, REQ_STOP)))
            .build()
    }

    private fun action(label: String, intent: PendingIntent): Notification.Action =
        Notification.Action.Builder(null, label, intent).build()

    private fun serviceIntent(actionName: String, requestCode: Int): PendingIntent {
        val i = Intent(this, AdbPairingService::class.java).setAction(actionName)
        return PendingIntent.getService(
            this, requestCode, i,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_IMMUTABLE else 0
        )
    }

    override fun onDestroy() {
        mdns?.stop()
        mdns = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}