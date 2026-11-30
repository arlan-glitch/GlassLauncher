package com.ios27.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private var homeSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent bars with light icons (the launcher draws its own dark-ish wallpaper)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent { LauncherApp(homeSignal) }
    }

    override fun onStart() {
        super.onStart()
        WidgetBridge.start(this)
    }

    override fun onStop() {
        WidgetBridge.stop(this)
        super.onStop()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == WidgetBridge.REQ_BIND || requestCode == WidgetBridge.REQ_CONFIG) {
            WidgetBridge.onResult?.invoke(requestCode, resultCode == RESULT_OK)
        }
    }

    // Home button pressed while the launcher is already open
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homeSignal++
    }
}
