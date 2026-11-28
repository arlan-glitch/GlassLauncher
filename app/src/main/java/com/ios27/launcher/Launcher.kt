@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.ios27.launcher

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Static glass: translucent fill + hairline edge. iOS 27 dropped motion-reactive specular highlights, so none here. */
fun Modifier.glass(shape: Shape, alpha: Float = 0.20f) = this
    .clip(shape)
    .background(Color.White.copy(alpha))
    .border(
        0.8.dp,
        Brush.verticalGradient(listOf(Color.White.copy(.40f), Color.White.copy(.06f))),
        shape
    )

val Squircle = RoundedCornerShape(percent = 24)

fun launch(ctx: Context, pkg: String) {
    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(it)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppInfo, label: Boolean, editing: Boolean, selected: Boolean, jiggle: Float,
    size: Dp = 60.dp, onClick: () -> Unit, onLong: () -> Unit
) {
    Column(
        Modifier
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .graphicsLayer {
                rotationZ = if (editing && !selected) jiggle else 0f
                val s = if (selected) 1.14f else 1f; scaleX = s; scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            app.icon, app.label,
            Modifier.size(size).shadow(6.dp, Squircle).clip(Squircle)
        )
        if (label) Text(
            app.label, color = Color.White, fontSize = 11.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 5.dp).width(size + 14.dp)
        )
    }
}

@Composable
fun GlassPill(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text, color = Color.White.copy(if (enabled) 1f else .4f), fontSize = 15.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.glass(CircleShape, .24f)
            .combinedClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherApp(homeSignal: Int) {
    val ctx = LocalContext.current
    val model = remember { HomeModel() }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) { loadApps(ctx) }
        apps = list; model.order = list.map { it.pkg }
    }
    val byPkg = remember(apps) { apps.associateBy { it.pkg } }
    val pages = remember(model.order) { paginate(model.order.drop(DOCK)) }
    val pageCount = pages.size + 2
    val pager = rememberPagerState { pageCount }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) { editing = false; selected = -1; pager.animateScrollToPage(0) }
    }
    BackHandler(editing) { editing = false; selected = -1 }

    val inf = rememberInfiniteTransition(label = "jiggle")
    val jiggle by inf.animateFloat(
        -1.8f, 1.8f, infiniteRepeatable(tween(110, easing = LinearEasing), RepeatMode.Reverse), label = "r"
    )

    fun tapIcon(globalIdx: Int, pkg: String) {
        if (!editing) { launch(ctx, pkg); return }
        if (selected == -1) selected = globalIdx
        else { model.swap(selected, globalIdx); selected = -1 }
    }
    fun longIcon(globalIdx: Int) { editing = true; selected = globalIdx }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(.25f), Color.Transparent, Color.Black.copy(.35f))))
    ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            // Edit bar (Undo / Redo / Done)
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (editing) {
                    GlassPill("Undo", model.undoStack.isNotEmpty()) { model.undo(); selected = -1 }
                    GlassPill("Redo", model.redoStack.isNotEmpty()) { model.redo(); selected = -1 }
                    Spacer(Modifier.weight(1f))
                    GlassPill("Done") { editing = false; selected = -1 }
                }
            }

            HorizontalPager(pager, Modifier.weight(1f)) { p ->
                when {
                    p < pages.size -> HomePage(
                        p, pages[p], byPkg, editing, selected, jiggle, ::tapIcon, ::longIcon
                    )
                    p == pages.size -> XLWidgetPage()
                    else -> AppLibrary(apps) { launch(ctx, it) }
                }
            }

            // Page dots + search pill
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                if (editing) Text("Tap an icon, then another to swap", color = Color.White.copy(.85f), fontSize = 12.sp)
                else Row(
                    Modifier.glass(CircleShape, .2f).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    repeat(pageCount) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(Color.White.copy(if (it == pager.currentPage) 1f else .4f))
                        )
                    }
                }
            }

            // Dock
            Row(
                Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp).fillMaxWidth()
                    .glass(RoundedCornerShape(36.dp), .22f).padding(horizontal = 10.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                model.order.take(DOCK).forEachIndexed { i, pkg ->
                    byPkg[pkg]?.let {
                        AppIcon(it, false, editing, selected == i, jiggle, 58.dp, { tapIcon(i, pkg) }, { longIcon(i) })
                    }
                }
            }
        }
    }
}

@Composable
fun HomePage(
    page: Int, items: List<String>, byPkg: Map<String, AppInfo>, editing: Boolean, selected: Int,
    jiggle: Float, onTap: (Int, String) -> Unit, onLong: (Int) -> Unit
) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (page == 0) {
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ClockWidget(Modifier.weight(1f).fillMaxHeight())
                BatteryWidget(ctx, Modifier.weight(1f).fillMaxHeight())
            }
        }
        val cols = 4
        items.chunked(cols).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until cols) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        row.getOrNull(c)?.let { pkg ->
                            val j = r * cols + c
                            val g = globalIndex(page, j)
                            byPkg[pkg]?.let {
                                AppIcon(it, true, editing, selected == g, jiggle, 60.dp, { onTap(g, pkg) }, { onLong(g) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(15_000) } }
    return now
}

@Composable
fun ClockWidget(modifier: Modifier) {
    val now = rememberNow()
    Column(modifier.glass(RoundedCornerShape(26.dp)).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Text(now.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())).uppercase(),
            color = Color(0xFFFF6B6B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(now.format(DateTimeFormatter.ofPattern("d")), color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Light)
        Text(now.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())), color = Color.White.copy(.85f), fontSize = 13.sp)
    }
}

@Composable
fun batteryLevel(ctx: Context): Int {
    val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    var lvl by remember { mutableIntStateOf(bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)) }
    LaunchedEffect(Unit) { while (true) { lvl = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); delay(30_000) } }
    return lvl
}

@Composable
fun BatteryWidget(ctx: Context, modifier: Modifier) {
    val lvl = batteryLevel(ctx)
    Column(modifier.glass(RoundedCornerShape(26.dp)).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Text("BATTERY", color = Color(0xFF7CE38B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("$lvl%", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light)
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(.25f))) {
            Box(Modifier.fillMaxWidth(lvl.coerceIn(0, 100) / 100f).fillMaxHeight().background(Color(0xFF7CE38B)))
        }
    }
}

/** iOS 27 "extra large" widget: fills a whole 4x6 page. */
@Composable
fun XLWidgetPage() {
    val ctx = LocalContext.current
    val now = rememberNow()
    val lvl = batteryLevel(ctx)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp).glass(RoundedCornerShape(36.dp), .18f).padding(28.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())),
                color = Color.White.copy(.85f), fontSize = 16.sp)
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")),
                color = Color.White, fontSize = 88.sp, fontWeight = FontWeight.Thin)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Today", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            (1..4).forEach { d ->
                val day = now.plusDays(d.toLong())
                Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), .12f).padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), color = Color.White)
                    Text("—", color = Color.White.copy(.6f))
                }
            }
        }
        Text("Battery $lvl%", color = Color.White.copy(.9f), fontSize = 15.sp)
    }
}

@Composable
fun AppLibrary(apps: List<AppInfo>, onOpen: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Box(Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp), .22f).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (q.isEmpty()) Text("App Library", color = Color.White.copy(.7f), fontSize = 16.sp)
            BasicTextField(q, { q = it }, singleLine = true, cursorBrush = SolidColor(Color.White),
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (q.isNotBlank()) {
                apps.filter { it.label.contains(q.trim(), true) }.forEach {
                    Row(Modifier.fillMaxWidth().combinedClickableCompat { onOpen(it.pkg) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Image(it.icon, it.label, Modifier.size(44.dp).clip(Squircle))
                        Text(it.label, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            } else {
                apps.groupBy { it.group }.toList().chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { (name, list) -> LibraryFolder(name, list, onOpen, Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.combinedClickable(onClick = onClick)

@Composable
fun LibraryFolder(name: String, list: List<AppInfo>, onOpen: (String) -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), .20f).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            list.take(4).chunked(2).forEach { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    r.forEach {
                        Box(Modifier.weight(1f).aspectRatio(1f).combinedClickableCompat { onOpen(it.pkg) }) {
                            Image(it.icon, it.label, Modifier.fillMaxSize().clip(Squircle))
                        }
                    }
                    if (r.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Text(name, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
