package com.ios27.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** Everything needed to host widgets of other apps (the same mechanism Android launchers use). */
object WidgetBridge {
    const val HOST_ID = 4242
    const val REQ_BIND = 9101
    const val REQ_CONFIG = 9102

    private var host: AppWidgetHost? = null

    /** Called by MainActivity.onActivityResult: (requestCode, resultOk) */
    var onResult: ((Int, Boolean) -> Unit)? = null

    fun host(ctx: Context): AppWidgetHost {
        var h = host
        if (h == null) {
            h = AppWidgetHost(ctx.applicationContext, HOST_ID)
            host = h
        }
        return h
    }

    fun mgr(ctx: Context): AppWidgetManager = AppWidgetManager.getInstance(ctx.applicationContext)

    fun start(ctx: Context) {
        try { host(ctx).startListening() } catch (e: Exception) { }
    }

    fun stop(ctx: Context) {
        try { host(ctx).stopListening() } catch (e: Exception) { }
    }

    fun installed(ctx: Context): List<AppWidgetProviderInfo> {
        return try { mgr(ctx).installedProviders } catch (e: Exception) { emptyList() }
    }

    fun allocate(ctx: Context): Int = host(ctx).allocateAppWidgetId()

    fun delete(ctx: Context, id: Int) {
        try { host(ctx).deleteAppWidgetId(id) } catch (e: Exception) { }
    }

    /** true when bound right away (we are the home app); false -> the system asks the user first */
    fun tryBind(ctx: Context, id: Int, info: AppWidgetProviderInfo): Boolean {
        return try { mgr(ctx).bindAppWidgetIdIfAllowed(id, info.provider) } catch (e: Exception) { false }
    }

    fun askBind(act: Activity, id: Int, info: AppWidgetProviderInfo) {
        val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        act.startActivityForResult(i, REQ_BIND)
    }

    fun configure(act: Activity, id: Int) {
        host(act).startAppWidgetConfigureActivityForResult(act, id, 0, REQ_CONFIG, null)
    }
}

/** How many grid cells a provider needs (cell size in dp). */
fun spanFor(info: AppWidgetProviderInfo, ctx: Context, cellWdp: Float, cellHdp: Float): Pair<Int, Int> {
    val d = ctx.resources.displayMetrics.density
    val wDp = info.minWidth / d
    val hDp = info.minHeight / d
    val sc = Math.ceil((wDp / cellWdp).toDouble()).toInt().coerceIn(1, GRID_C)
    val sr = Math.ceil((hDp / cellHdp).toDouble()).toInt().coerceIn(1, GRID_R)
    return Pair(sc, sr)
}

/** A widget from another app, drawn by Android's own AppWidgetHostView. */
@Composable
fun ExtWidget(w: WidgetItem, radiusDp: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val info: AppWidgetProviderInfo? = remember(w.appWidgetId) {
        try { WidgetBridge.mgr(ctx).getAppWidgetInfo(w.appWidgetId) } catch (e: Exception) { null }
    }
    val holder = remember { arrayOfNulls<AppWidgetHostView>(1) }
    if (info == null) {
        Box(modifier.glass(24.dp, .12f), contentAlignment = Alignment.Center) {
            Text("Widget unavailable", color = Color.White.copy(.7f), fontSize = 12.sp)
        }
        return
    }
    val radiusPx = radiusDp * density.density
    AndroidView(
        factory = { c ->
            val v: AppWidgetHostView = WidgetBridge.host(c).createView(c, w.appWidgetId, info)
            v.setPadding(0, 0, 0, 0)
            v.clipToOutline = true
            v.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            holder[0] = v
            v
        },
        modifier = modifier.onSizeChanged { sz ->
            // tell the widget how big it really is so it can pick the right layout
            val wDp = (sz.width / density.density).toInt()
            val hDp = (sz.height / density.density).toInt()
            if (wDp > 0 && hDp > 0) {
                try { holder[0]?.updateAppWidgetSize(null, wDp, hDp, wDp, hDp) } catch (e: Exception) { }
            }
        }
    )
}
