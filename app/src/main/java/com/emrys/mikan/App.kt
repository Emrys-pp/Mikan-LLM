package com.emrys.mikan

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import com.emrys.mikan.data.Lang
import com.emrys.mikan.core.NativeEngine
import com.emrys.mikan.ui.AppController
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class App : Application() {

    lateinit var controller: AppController
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Lang.wrap(base))
        Str.context = this
    }

    override fun onCreate() {
        super.onCreate()
        installCrashLog()
        try {
            NativeEngine.create()
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        controller = AppController(this)
    }

    /**
     * No adb here: keep the last crash next to the settings so it can be reported after the fact.
     * Written to filesDir/last-crash.txt, survives the process dying.
     */
    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                File(filesDir, "last-crash.txt").writeText(
                    "time: $stamp\nthread: ${thread.name}\n\n${sw}"
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

/** App-language text for code that runs outside a composable: toasts, services, errors. */
object Str {
    lateinit var context: Context

    fun get(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
}
