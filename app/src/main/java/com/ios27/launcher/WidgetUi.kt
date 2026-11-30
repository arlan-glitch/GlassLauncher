package com.ios27.launcher

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class ProviderRow(val info: AppWidgetProviderInfo, val label: String, val app: String, val size: String)

fun buildProviderRows(ctx: Context): List<ProviderRow> {
    val pm = ctx.packageManager
    val d = ctx.resources.displayMetrics.density
    return WidgetBridge.installed(ctx).mapNotNull { info ->
        try {
            val label = info.loadLabel(pm) ?: ""
            val app = try {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (e: Exception) {
                info.provider.packageName
            }
            val wCells = Math.ceil((info.minWidth / d / 80f).toDouble()).toInt().coerceIn(1, GRID_C)
            val hCells = Math.ceil((info.minHeight / d / 90f).toDouble()).toInt().coerceIn(1, GRID_R)
            ProviderRow(info, label, app, "${wCells}\u00D7${hCells}")
        } catch (e: Exception) {
            null
        }
    }.sortedWith(compareBy({ it.app.lowercase() }, { it.label.lowercase() }))
}

@Composable
fun WidgetPicker(
    rows: List<ProviderRow>, onBuiltin: (String) -> Unit,
    onExternal: (AppWidgetProviderInfo) -> Unit, onClose: () -> Unit
) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        FrostedBackdrop(Modifier.fillMaxSize(), 0.6f)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Add widget", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                GlassPill("Close") { onClose() }
            }
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Text("COMET WIDGETS", color = Color.White.copy(.7f), fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                }
                listItems(listOf("weather" to "Weather", "battery" to "Battery", "media" to "Media", "clock" to "Clock")) { kv ->
                    PickerRow(kv.second, "Glass widget \u2022 resizable") { onBuiltin(kv.first) }
                }
                item {
                    Text("FROM YOUR APPS", color = Color.White.copy(.7f), fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                }
                if (rows.isEmpty()) {
                    item {
                        Text("No app widgets found on this phone.", color = Color.White.copy(.6f), fontSize = 13.sp)
                    }
                }
                listItems(rows) { r ->
                    PickerRow(r.label.ifBlank { r.app }, r.app + " \u2022 " + r.size) { onExternal(r.info) }
                }
                item { Box(Modifier.padding(bottom = 24.dp)) }
            }
        }
    }
}

@Composable
private fun PickerRow(title: String, sub: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass(18.dp, .12f)
            .pointerInput(Unit) { detectTapGestures { onClick() } }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = Color.White.copy(.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
