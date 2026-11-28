package com.ios27.launcher

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private var homeSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { LauncherApp(homeSignal) { on -> setBlur(on) } }
    }

    // Home button pressed while launcher is already open
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homeSignal++
    }

    // Real wallpaper blur (Android 12+). Only used in "Full" glass mode.
    private fun setBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                val ok = windowManager.isCrossWindowBlurEnabled
                window.setBackgroundBlurRadius(if (on && ok) 70 else 0)
            } catch (_: Throwable) {
            }
        }
    }
}
