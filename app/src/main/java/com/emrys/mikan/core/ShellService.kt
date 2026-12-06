package com.emrys.mikan.core

import android.content.Context
import com.emrys.mikan.core.adb.AdbShell

/**
 * One place for "run a shell command at ADB privilege". The privilege comes from the app's own
 * wireless-debugging link ([AdbShell]); this object exists so extreme mode does not need to know
 * how that link is built or re-established.
 */
object ShellBridge {

    /** Last failure text, for the diagnostics line. */
    val lastBindError: String get() = AdbShell.lastError

    val address: String get() = AdbShell.address()

    fun granted(): Boolean = AdbShell.connected()

    /** Makes sure a link exists; safe to call repeatedly. */
    fun bind(context: Context) {
        if (!AdbShell.connected()) AdbShell.connectAuto(context, 4_000)
    }

    fun output(context: Context, cmd: String, waitMs: Long = 4_000): String = AdbShell.output(cmd, waitMs)

    fun run(context: Context, cmd: String, waitMs: Long = 4_000): Int = AdbShell.run(cmd, waitMs)
}