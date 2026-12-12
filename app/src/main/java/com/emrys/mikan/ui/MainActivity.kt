package com.emrys.mikan.ui

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.emrys.mikan.App
import com.emrys.mikan.data.Lang

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = (application as App).controller
        setContent {
            AppRoot(controller)
        }
    }

    override fun onResume() {
        super.onResume()
        val c = (application as App).controller
        c.syncApi()
        // Screenshot blocking follows the setting even before the first frame is composed.
        if (c.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // A run that died mid-way may have left apps disabled: put them back.
        c.refreshShizuku()
        if (c.extremeMode) {
            com.emrys.mikan.core.ShellBridge.bind(this)
            Thread { runCatching { com.emrys.mikan.core.ExtremeMode.restore(applicationContext) } }.start()
        }
    }
}
