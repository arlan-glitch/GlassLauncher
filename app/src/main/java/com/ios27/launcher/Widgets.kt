package com.ios27.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

fun readBattery(ctx: Context): Pair<Int, Boolean> {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return Pair(level * 100 / scale.coerceAtLeast(1), charging)
}

/** Widgets adapt to their size: "wide" = pill (like the weather pill in the reference photo). */
@Composable
fun WeatherWidget(w: Weather?, fahrenheit: Boolean, wide: Boolean, modifier: Modifier) {
    fun t(c: Int): Int = if (fahrenheit) c * 9 / 5 + 32 else c
    val city = if (w == null || w.city.isBlank()) "Weather" else w.city
    val temp = if (w != null) "${t(w.temp)}\u00B0" else "--\u00B0"
    val hl = if (w != null) "H:${t(w.hi)}\u00B0 L:${t(w.lo)}\u00B0" else "H:--\u00B0 L:--\u00B0"
    val glyph = if (w != null) weatherGlyph(w.code) else "\u2601"
    if (wide) {
        Row(
            modifier.frosted(30.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(glyph, color = Color.White, fontSize = 34.sp)
            Text(temp, color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Light,
                modifier = Modifier.padding(start = 10.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text(city, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hl, color = Color.White.copy(.9f), fontSize = 13.sp)
            }
        }
    } else {
        Column(
            modifier.frosted(30.dp).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(city, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(temp, color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Light)
            }
            Column {
                Text(glyph, color = Color.White, fontSize = 22.sp)
                Text(if (w != null) weatherDesc(w.code) else "No data", color = Color.White,
                    fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hl, color = Color.White.copy(.85f), fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun BatteryWidget(wide: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    var bat by remember { mutableStateOf(readBattery(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            bat = readBattery(ctx)
        }
    }
    val pct = bat.first
    val charging = bat.second
    val ring: @Composable () -> Unit = {
        Box(
            Modifier.size(54.dp).drawBehind {
                val sw = 5.dp.toPx()
                val tl = Offset(sw / 2, sw / 2)
                val sz = Size(size.width - sw, size.height - sw)
                drawArc(Color.White.copy(.22f), -90f, 360f, false, tl, sz, style = Stroke(sw))
                drawArc(Color(0xFF34C759), -90f, 360f * pct / 100f, false, tl, sz,
                    style = Stroke(sw, cap = StrokeCap.Round))
            },
            contentAlignment = Alignment.Center
        ) {
            Text(if (charging) "\u26A1" else "", color = Color.White, fontSize = 18.sp)
        }
    }
    val number: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$pct", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Medium)
            Text("%", color = Color.White.copy(.7f), fontSize = 24.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
        }
    }
    if (wide) {
        Row(
            modifier.frosted(30.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ring()
            number()
        }
    } else {
        Column(
            modifier.frosted(30.dp).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ring()
            number()
        }
    }
}

@Composable
fun MediaWidget(modifier: Modifier) {
    Row(
        modifier.frosted(26.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(46.dp).glass(14.dp, .12f),
            contentAlignment = Alignment.Center
        ) {
            Text("\u266A", color = Color.White.copy(.9f), fontSize = 22.sp)
        }
        Text("Nothing playing", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
fun ClockWidget(wide: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(30_000)
        }
    }
    val time = now.format(DateTimeFormatter.ofPattern("HH:mm"))
    val day = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    if (wide) {
        Row(
            modifier.frosted(30.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(time, color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Thin)
            Text(day, color = Color.White.copy(.9f), fontSize = 14.sp, maxLines = 2)
        }
    } else {
        Column(
            modifier.frosted(30.dp).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(day, color = Color(0xFFFF6B6B), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(time, color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Thin)
        }
    }
}
