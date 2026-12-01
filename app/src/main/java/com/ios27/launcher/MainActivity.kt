package com.ios27.launcher

import android.content.Intent
import android.content.pm.PackageManager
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
    private var resumeSignal by mutableIntStateOf(0)
    private var pauseSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent bars with light icons (the launcher draws its own wallpaper)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (bounceIfNotDefault(intent)) return
        setContent { LauncherApp(homeSignal, resumeSignal, pauseSignal) }
    }

    override fun onStart() {
        super.onStart()
        WidgetBridge.start(this)
    }

    override fun onResume() {
        super.onResume()
        resumeSignal++
    }

    override fun onPause() {
        pauseSignal++
        super.onPause()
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
        if (bounceIfNotDefault(intent)) return
        homeSignal++
    }

    /**
     * Another launcher is the chosen home app but the system (or a stale task) opened us as "home":
     * hand over to the real one instead of hijacking the screen. Never triggers for a normal start.
     */
    private fun bounceIfNotDefault(i: Intent?): Boolean {
        try {
            if (i == null || !i.hasCategory(Intent.CATEGORY_HOME)) return false
            val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val ri = packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY) ?: return false
            val pkg = ri.activityInfo?.packageName ?: return false
            if (pkg == packageName || pkg == "android") return false
            val other = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(other)
            finish()
            return true
        } catch (e: Exception) {
            return false
        }
    }
}
