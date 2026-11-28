@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.ios27.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ICON = 56.dp
private val ScrimBrush = Brush.verticalGradient(
    listOf(Color.Black.copy(.28f), Color.Transparent, Color.Transparent, Color.Black.copy(.38f))
)
private val LabelStyle = TextStyle(
    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(.55f), Offset(0f, 1.5f), 4f)
)
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

/**
 * iOS 27-style glass, drawn once and cached: soft vertical fill + hairline edge.
 * No blur, no layers, no motion-reactive highlight -> cheap on low-end GPUs.
 */
fun Modifier.glass(radius: Dp, a: Float = 0.18f): Modifier = this.drawWithCache {
    val r = CornerRadius(radius.toPx())
    val fill = Brush.verticalGradient(
        listOf(Color.White.copy(a + .12f), Color.White.copy((a - .05f).coerceAtLeast(.02f)))
    )
    val edge = Brush.verticalGradient(
        listOf(Color.White.copy(.60f), Color.White.copy(.10f), Color.White.copy(.30f))
    )
    val sw = 0.7.dp.toPx()
    onDrawBehind {
        drawRoundRect(brush = fill, cornerRadius = r)
        drawRoundRect(
            brush = edge, topLeft = Offset(sw / 2, sw / 2),
            size = Size(size.width - sw, size.height - sw), cornerRadius = r, style = Stroke(sw)
        )
    }
}

class UiState {
    var editing by mutableStateOf(false)
    var dragKey by mutableStateOf<String?>(null)
    var dragPos by mutableStateOf(Offset.Zero)
    var openFolder by mutableStateOf<String?>(null)
    var drawerP by mutableFloatStateOf(0f)
    val cells = HashMap<String, Rect>()
}

fun launchApp(ctx: Context, pkg: String) {
    try {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(it)
        }
    } catch (e: Exception) {
        // app disabled / removed: ignore instead of crashing the launcher
    }
}

@Composable
fun rememberJiggle(active: Boolean): State<Float> {
    if (!active) return remember { mutableFloatStateOf(0f) }
    val inf = rememberInfiniteTransition(label = "jiggle")
    return inf.animateFloat(
        -1.6f, 1.6f, infiniteRepeatable(tween(120, easing = LinearEasing), RepeatMode.Reverse), label = "r"
    )
}

@Composable
fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(30_000) } }
    return now
}

@Composable
fun LauncherApp(homeSignal: Int, onBlur: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val ui = remember { UiState() }
    val model = remember { HomeModel() }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    val byPkg = remember(apps) { apps.associateBy { it.pkg } }
    var lite by remember { mutableStateOf(Prefs.lite(ctx)) }
    var tick by remember { mutableIntStateOf(0) }

    // Reload when apps are installed / removed
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { tick++ }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ctx.registerReceiver(r, f)
        onDispose { ctx.unregisterReceiver(r) }
    }
    LaunchedEffect(tick) {
        try {
            val pair = withContext(Dispatchers.IO) {
                val list = loadApps(ctx)
                list to reconcile(ctx, list)
            }
            apps = pair.first
            model.layout = pair.second
        } catch (e: Exception) {
            // keep whatever we already show
        }
    }
    LaunchedEffect(model.layout) { if (apps.isNotEmpty()) Prefs.save(ctx, model.layout) }

    val pages = remember(model.layout.grid) { paginate(model.layout.grid) }
    val pager = rememberPagerState { pages.size + 1 }
    val jiggle = rememberJiggle(ui.editing)
    val drawerVisible by remember { derivedStateOf { ui.drawerP > 0.001f } }

    fun animateDrawer(to: Float) {
        scope.launch { animate(ui.drawerP, to, animationSpec = tween(200)) { v, _ -> ui.drawerP = v } }
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            ui.editing = false; ui.dragKey = null; ui.openFolder = null
            animateDrawer(0f)
            pager.animateScrollToPage(0)
        }
    }
    BackHandler(enabled = ui.editing || ui.openFolder != null || drawerVisible) {
        when {
            ui.openFolder != null -> { ui.openFolder = null }
            drawerVisible -> { animateDrawer(0f) }
            else -> { ui.editing = false }
        }
    }

    val wantBlur = !lite && (drawerVisible || ui.openFolder != null)
    LaunchedEffect(wantBlur) { onBlur(wantBlur) }

    // Page flip while dragging an icon to the screen edge
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val edge = with(density) { 36.dp.toPx() }
    LaunchedEffect(ui.dragKey != null) {
        while (ui.dragKey != null) {
            val x = ui.dragPos.x
            if (x > screenW - edge && pager.currentPage < pager.pageCount - 2) {
                pager.animateScrollToPage(pager.currentPage + 1); delay(500)
            } else if (x < edge && pager.currentPage > 0) {
                pager.animateScrollToPage(pager.currentPage - 1); delay(500)
            } else delay(80)
        }
    }

    fun finishDrag() {
        val dk = ui.dragKey ?: return
        val pos = ui.dragPos
        var target: String? = null
        for ((k, r) in ui.cells) if (k != dk && r.contains(pos)) { target = k; break }
        if (target != null) {
            val r = ui.cells[target]
            val lay = model.layout
            if (r != null) {
                val near = abs(pos.x - r.center.x) < r.width * 0.22f && abs(pos.y - r.center.y) < r.height * 0.22f
                val dragged = lay.find(dk)?.third
                model.commit(if (near && dragged is AppItem) lay.merge(dk, target) else lay.move(dk, target))
            }
        }
        ui.dragKey = null
    }

    val onTap: (Item) -> Unit = { item ->
        when (item) {
            is AppItem -> { launchApp(ctx, item.pkg) }
            is FolderItem -> { ui.openFolder = item.key }
        }
    }
    val dragHalf = with(density) { (ICON / 2).toPx() }

    Box(
        Modifier.fillMaxSize().background(ScrimBrush).pointerInput(Unit) {
            detectDragGesturesAfterLongPress(
                onDragStart = { off ->
                    if (ui.openFolder == null && ui.drawerP < 0.02f) {
                        var hit: String? = null
                        for ((k, r) in ui.cells) if (r.contains(off)) { hit = k; break }
                        ui.editing = true
                        if (hit != null) { ui.dragKey = hit; ui.dragPos = off }
                    }
                },
                onDrag = { change, amount ->
                    if (ui.dragKey != null) { change.consume(); ui.dragPos = ui.dragPos + amount }
                },
                onDragEnd = { finishDrag() },
                onDragCancel = { ui.dragKey = null }
            )
        }
    ) {
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            // ---- Home pages (swipe up anywhere here -> app drawer) ----
            Box(
                Modifier.weight(1f).pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { animateDrawer(if (ui.drawerP > 0.3f) 1f else 0f) },
                        onDragCancel = { animateDrawer(if (ui.drawerP > 0.3f) 1f else 0f) },
                        onVerticalDrag = { change, dy ->
                            if (!ui.editing && ui.dragKey == null) {
                                change.consume()
                                ui.drawerP = (ui.drawerP - dy / (size.height * 0.7f)).coerceIn(0f, 1f)
                            }
                        }
                    )
                }
            ) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = ui.dragKey == null) { p ->
                    if (p < pages.size) HomePage(p, pages[p], byPkg, ui, jiggle, onTap)
                    else AppLibrary(apps) { launchApp(ctx, it) }
                }
            }

            // ---- Page dots ----
            Row(
                Modifier.fillMaxWidth().height(20.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                val total = pages.size + 1
                if (total > 1) repeat(total) {
                    Box(
                        Modifier.padding(horizontal = 3.dp).size(if (it == pager.currentPage) 7.dp else 6.dp)
                            .clip(CircleShape).background(Color.White.copy(if (it == pager.currentPage) 1f else .4f))
                    )
                }
            }

            // ---- Search pill (opens the app list) ----
            Box(
                Modifier.padding(horizontal = 64.dp, vertical = 4.dp).fillMaxWidth().height(36.dp)
                    .glass(18.dp, .16f)
                    .pointerInput(Unit) { detectTapGestures { animateDrawer(1f) } },
                contentAlignment = Alignment.Center
            ) {
                Text("Search", color = Color.White.copy(.85f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }

            // ---- Dock ----
            Row(
                Modifier.padding(horizontal = 12.dp).padding(top = 6.dp, bottom = 8.dp).fillMaxWidth()
                    .heightIn(min = 88.dp).glass(34.dp, .16f).padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) {
                model.layout.dock.forEach { item ->
                    key(item.key) { ItemCell(item, byPkg, ui, jiggle, false, onTap) }
                }
            }
        }

        // ---- App drawer ----
        if (drawerVisible) {
            AppDrawer(
                apps = apps, ui = ui, lite = lite,
                onLaunch = { launchApp(ctx, it); animateDrawer(0f) },
                onClose = { animateDrawer(0f) },
                onHandleDrag = { dy -> ui.drawerP = (ui.drawerP - dy / 1400f).coerceIn(0f, 1f) },
                onHandleRelease = { animateDrawer(if (ui.drawerP > 0.7f) 1f else 0f) }
            )
        }

        // ---- Folder panel ----
        val folder = ui.openFolder?.let { model.layout.find(it)?.third as? FolderItem }
        if (folder != null) {
            FolderPanel(
                folder, byPkg,
                onLaunch = { launchApp(ctx, it); ui.openFolder = null },
                onPullOut = {
                    model.commit(model.layout.ungroup(folder.key, it))
                    if (folder.pkgs.size <= 2) ui.openFolder = null
                },
                onClose = { name ->
                    if (name != folder.name) model.commit(model.layout.rename(folder.key, name))
                    ui.openFolder = null
                }
            )
        }

        // ---- Edit bar ----
        if (ui.editing) {
            Row(
                Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 8.dp, start = 12.dp, end = 12.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                GlassPill("Undo", model.undoStack.isNotEmpty()) { model.undo() }
                GlassPill("Redo", model.redoStack.isNotEmpty()) { model.redo() }
                GlassPill(if (lite) "Glass: Lite" else "Glass: Full") {
                    lite = !lite; Prefs.setLite(ctx, lite)
                }
                Spacer(Modifier.weight(1f))
                GlassPill("Done") { ui.editing = false; ui.dragKey = null }
            }
        }

        // ---- Icon being dragged ----
        val dk = ui.dragKey
        if (dk != null) {
            val dragged = model.layout.find(dk)?.third
            if (dragged != null) {
                Box(
                    Modifier
                        .offset { IntOffset((ui.dragPos.x - dragHalf).roundToInt(), (ui.dragPos.y - dragHalf).roundToInt()) }
                        .graphicsLayer { scaleX = 1.15f; scaleY = 1.15f }
                ) { ItemVisual(dragged, byPkg, ICON) }
            }
        }
    }
}

@Composable
fun GlassPill(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text, color = Color.White.copy(if (enabled) 1f else .4f), fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.glass(20.dp, .26f)
            .pointerInput(enabled) { detectTapGestures { if (enabled) onClick() } }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
fun HomePage(
    page: Int, items: List<Item>, apps: Map<String, AppInfo>, ui: UiState,
    jiggle: State<Float>, onTap: (Item) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (page == 0) {
            ClockWidget(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(116.dp))
        }
        val rows = if (page == 0) 4 else 6
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (c in 0 until 4) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        val item = items.getOrNull(r * 4 + c)
                        if (item != null) key(item.key) { ItemCell(item, apps, ui, jiggle, true, onTap) }
                    }
                }
            }
        }
    }
}

@Composable
fun ClockWidget(modifier: Modifier) {
    val now = rememberNow()
    val day = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())).uppercase()
    }
    val month = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    }
    Row(
        modifier.glass(26.dp, .16f).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.Center) {
            Text(day, color = Color(0xFFFF6B6B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(now.dayOfMonth.toString(), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Light)
            Text(month, color = Color.White.copy(.85f), fontSize = 12.sp)
        }
        Text(now.format(TIME_FMT), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Thin)
    }
}

@Composable
fun ItemVisual(item: Item, apps: Map<String, AppInfo>, size: Dp) {
    when (item) {
        is AppItem -> {
            val a = apps[item.pkg]
            if (a != null) Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(size))
        }
        is FolderItem -> FolderIcon(item, apps, size)
    }
}

@Composable
fun FolderIcon(f: FolderItem, apps: Map<String, AppInfo>, size: Dp) {
    Column(
        Modifier.size(size).glass(16.dp, .20f).padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        f.pkgs.take(9).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { p ->
                    val a = apps[p]
                    if (a != null) Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(14.dp))
                    else Spacer(Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
fun ItemCell(
    item: Item, apps: Map<String, AppInfo>, ui: UiState, jiggle: State<Float>,
    showLabel: Boolean, onTap: (Item) -> Unit
) {
    val key = item.key
    DisposableEffect(key) { onDispose { ui.cells.remove(key) } }
    Column(
        Modifier
            .onGloballyPositioned { ui.cells[key] = it.boundsInRoot() }
            .graphicsLayer {
                val dragging = ui.dragKey == key
                alpha = if (dragging) 0f else 1f
                rotationZ = if (ui.editing && !dragging) jiggle.value else 0f
            }
            .pointerInput(key) { detectTapGestures(onTap = { if (!ui.editing) onTap(item) }) },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ItemVisual(item, apps, ICON)
        if (showLabel) {
            val label = when (item) {
                is AppItem -> apps[item.pkg]?.label ?: ""
                is FolderItem -> item.name
            }
            Text(
                label, style = LabelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).width(ICON + 14.dp)
            )
        }
    }
}

@Composable
fun FolderPanel(
    folder: FolderItem, apps: Map<String, AppInfo>,
    onLaunch: (String) -> Unit, onPullOut: (String) -> Unit, onClose: (String) -> Unit
) {
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(.38f))
            .pointerInput(name) { detectTapGestures { onClose(name) } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(horizontal = 26.dp).fillMaxWidth().glass(32.dp, .22f)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BasicTextField(
                value = name, onValueChange = { name = it.take(20) }, singleLine = true,
                cursorBrush = SolidColor(Color.White),
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
            )
            folder.pkgs.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    row.forEach { pkg ->
                        val a = apps[pkg]
                        Column(
                            Modifier.weight(1f).pointerInput(pkg) {
                                detectTapGestures(onTap = { onLaunch(pkg) }, onLongPress = { onPullOut(pkg) })
                            },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (a != null) {
                                Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(ICON))
                                Text(a.label, style = LabelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp).width(ICON + 14.dp))
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Text("Long-press an app to take it out", color = Color.White.copy(.6f), fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun AppDrawer(
    apps: List<AppInfo>, ui: UiState, lite: Boolean,
    onLaunch: (String) -> Unit, onClose: () -> Unit,
    onHandleDrag: (Float) -> Unit, onHandleRelease: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    val list = remember(q, apps) {
        if (q.isBlank()) apps else apps.filter { it.label.contains(q.trim(), ignoreCase = true) }
    }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val firstIdx = remember(apps) {
        val m = LinkedHashMap<Char, Int>()
        apps.forEachIndexed { i, a ->
            val ch = a.label.firstOrNull()?.uppercaseChar()
            val c = if (ch != null && ch.isLetter()) ch else '#'
            if (!m.containsKey(c)) m[c] = i
        }
        m
    }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = (1f - ui.drawerP) * size.height }
            .background(Color.Black.copy(if (lite) .74f else .42f))
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().height(30.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { onHandleRelease() }, onDragCancel = { onHandleRelease() },
                            onVerticalDrag = { c, dy -> c.consume(); onHandleDrag(dy) }
                        )
                    }
                    .pointerInput(Unit) { detectTapGestures { onClose() } },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(width = 38.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(.5f)))
            }
            Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(16.dp, .20f)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (q.isEmpty()) Text("Search apps", color = Color.White.copy(.65f), fontSize = 15.sp)
                BasicTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    cursorBrush = SolidColor(Color.White),
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Box(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4), state = gridState,
                    contentPadding = PaddingValues(start = 10.dp, end = 30.dp, top = 10.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(list, key = { it.pkg }) { app ->
                        Column(
                            Modifier.padding(vertical = 8.dp).pointerInput(app.pkg) {
                                detectTapGestures { onLaunch(app.pkg) }
                            },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(ICON))
                            Text(app.label, style = LabelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp).width(ICON + 14.dp))
                        }
                    }
                }
                if (q.isBlank() && firstIdx.size > 1) {
                    val keys = firstIdx.keys.toList()
                    Column(
                        Modifier.align(Alignment.CenterEnd).width(26.dp).fillMaxHeight(0.8f)
                            .pointerInput(keys) {
                                detectTapGestures { o ->
                                    val i = (o.y / size.height * keys.size).toInt().coerceIn(0, keys.size - 1)
                                    scope.launch { gridState.scrollToItem(firstIdx[keys[i]] ?: 0) }
                                }
                            }
                            .pointerInput(keys) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val i = (change.position.y / size.height * keys.size).toInt().coerceIn(0, keys.size - 1)
                                    scope.launch { gridState.scrollToItem(firstIdx[keys[i]] ?: 0) }
                                }
                            },
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        keys.forEach { Text(it.toString(), color = Color.White.copy(.8f), fontSize = 10.sp) }
                    }
                }
            }
        }
    }
}


@Composable
fun AppLibrary(apps: List<AppInfo>, onLaunch: (String) -> Unit) {
    val groups = remember(apps) { apps.groupBy { it.group }.toList().sortedBy { it.first } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            "App Library",
            style = TextStyle(
                color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                shadow = Shadow(Color.Black.copy(.45f), Offset(0f, 2f), 6f)
            ),
            modifier = Modifier.padding(start = 4.dp, bottom = 14.dp)
        )
        groups.chunked(2).forEach { pair ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                pair.forEach { g -> LibraryFolder(g.first, g.second, onLaunch, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun LibraryFolder(name: String, list: List<AppInfo>, onLaunch: (String) -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().glass(28.dp, .18f).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            list.take(4).chunked(2).forEach { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    r.forEach { a ->
                        Image(
                            bitmap = a.icon, contentDescription = null,
                            modifier = Modifier.weight(1f).aspectRatio(1f)
                                .pointerInput(a.pkg) { detectTapGestures { onLaunch(a.pkg) } }
                        )
                    }
                    if (r.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Text(name, style = LabelStyle, modifier = Modifier.padding(top = 6.dp))
    }
}
