package com.ios27.launcher

import android.content.Intent
import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The icon you see in other launchers: tells you if Glass Launcher is the default and lets you set it. */
class SetupActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            SetupScreen(
                tick = tick,
                onSetDefault = { requestDefaultHome(this) },
                onOpen = { startActivity(Intent(this, MainActivity::class.java)) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        tick++
    }
}

@Composable
private fun SetupButton(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .pointerInput(Unit) { detectTapGestures { onClick() } }
            .padding(vertical = 14.dp)
    )
}

@Composable
fun SetupScreen(tick: Int, onSetDefault: () -> Unit, onOpen: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val isDefault = remember(tick) { isDefaultHome(ctx) }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF05070D)).windowInsetsPadding(WindowInsets.systemBars)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically)
    ) {
        Text("Glass Launcher", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            if (isDefault) "Glass Launcher is your home app." else "Glass Launcher is not your home app yet.",
            color = Color.White.copy(.8f), fontSize = 16.sp
        )
        if (!isDefault) SetupButton("Set as default home app", onSetDefault)
        SetupButton("Open launcher", onOpen)
        Text(
            "Tip: to go back to your old launcher, use Settings > Apps > Default apps > Home app. " +
                "Setting it this way (instead of \"Just once\") keeps the choice stable.",
            color = Color.White.copy(.55f), fontSize = 13.sp
        )
    }
}
