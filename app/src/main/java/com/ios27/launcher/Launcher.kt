@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.ios27.launcher

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private val ScrimBrush = Brush.verticalGradient(
    listOf(Color.Black.copy(.25f), Color.Transparent, Color.Transparent, Color.Black.copy(.30f))
)
private val LabelStyle = TextStyle(
    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
    shadow = Shadow(Color.Black.copy(.55f), Offset(0f, 1.5f), 4f)
)

class UiState {
    var editing by mutableStateOf(false)
    var dragKey by mutableStateOf<String?>(null)
    var dragPos by mutableStateOf(Offset.Zero)
    var openFolder by mutableStateOf<String?>(null)
    var drawerP by mutableFloatStateOf(0f)
    var menuOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    var pickerOpen by mutableStateOf(false)
    val cells = HashMap<String, Rect>()
    val widgetCells = HashMap<String, Rect>()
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
fun LauncherApp(homeSignal: Int) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val settings = remember { Settings(ctx) }
    val ui = remember { UiState() }
    val model = remember { HomeModel() }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    val byPkg = remember(apps) { apps.associateBy { it.pkg } }
    var tick by remember { mutableIntStateOf(0) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var wall by remember { mutableStateOf<Bitmap?>(null) }
    var env by remember { mutableStateOf(GlassEnv(null, null, 1f, 1f)) }
    var weather by remember { mutableStateOf(loadCachedWeather(ctx)) }

    // ---- data loading ----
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
    LaunchedEffect(Unit) {
        val cached = loadCachedWeather(ctx)
        if (cached == null || System.currentTimeMillis() - cached.time > 30 * 60 * 1000L) {
            val w = withContext(Dispatchers.IO) { fetchWeather() }
            if (w != null) { weather = w; saveWeather(ctx, w) }
        }
    }

    // ---- wallpaper + frosted picture ----
    LaunchedEffect(rootSize, settings.wallVer.value) {
        if (rootSize.width > 0 && rootSize.height > 0) {
            wall = withContext(Dispatchers.IO) {
                loadWallpaperFile(ctx, rootSize.width, rootSize.height)
                    ?: makeDefaultWallpaper(rootSize.width, rootSize.height)
            }
        }
    }
    // Low = tiny + very soft (frosted). Medium / High keep more detail so the lens has something to bend.
    val level = settings.level()
    val blurDiv = if (level >= 3) 4 else if (level == 2) 6 else 8
    val blurRadius = 1 + (settings.blur.value * (if (level >= 3) 3f else if (level == 2) 4f else 5f)).toInt()
    LaunchedEffect(wall, blurRadius, blurDiv) {
        val w0 = wall
        if (w0 != null) {
            val bl = withContext(Dispatchers.IO) { makeBlur(w0, blurRadius, blurDiv) }
            env = GlassEnv(bl, bl.asImageBitmap(), rootSize.width.toFloat(), rootSize.height.toFloat())
        }
    }
    val scrollHolder = remember { ScrollHolder() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { saveWallpaper(ctx, uri) }
                if (ok) settings.wallVer.value = settings.wallVer.value + 1
            }
        }
    }

    // ---- pages ----
    val pages = remember(model.layout.grid, model.layout.widgets) { paginate(model.layout.grid, model.layout.widgets) }
    val pager = rememberPagerState { pages.size + 1 }
    // Liquid glass flows with the swipe (Medium / High only)
    LaunchedEffect(pager, level) {
        if (level >= 2) {
            snapshotFlow { pager.currentPageOffsetFraction }.collect { scrollHolder.x = it }
        } else {
            scrollHolder.x = 0f
        }
    }
    val jiggle = rememberJiggle(ui.editing && settings.animations.value > 0)
    val drawerVisible by remember { derivedStateOf { ui.drawerP > 0.001f } }

    fun animateDrawer(to: Float) {
        val mode = settings.animations.value
        if (mode == 0) { ui.drawerP = to; return }
        scope.launch {
            animate(ui.drawerP, to, animationSpec = tween(if (mode == 1) 120 else 220)) { v, _ -> ui.drawerP = v }
        }
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            ui.editing = false; ui.dragKey = null; ui.openFolder = null
            ui.menuOpen = false; ui.settingsOpen = false
            animateDrawer(0f)
            pager.animateScrollToPage(0)
        }
    }
    BackHandler(enabled = ui.editing || ui.openFolder != null || drawerVisible || ui.menuOpen || ui.settingsOpen || ui.pickerOpen) {
        when {
            ui.pickerOpen -> { ui.pickerOpen = false }
            ui.settingsOpen -> { ui.settingsOpen = false }
            ui.menuOpen -> { ui.menuOpen = false }
            ui.openFolder != null -> { ui.openFolder = null }
            drawerVisible -> { animateDrawer(0f) }
            else -> { ui.editing = false }
        }
    }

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

    // ---- widgets from other apps ----
    var providerRows by remember { mutableStateOf<List<ProviderRow>>(emptyList()) }
    var pendingId by remember { mutableIntStateOf(-1) }
    var pendingInfo by remember { mutableStateOf<AppWidgetProviderInfo?>(null) }
    LaunchedEffect(ui.pickerOpen) {
        if (ui.pickerOpen) providerRows = withContext(Dispatchers.IO) { buildProviderRows(ctx) }
    }
    fun targetPage(): Int = pager.currentPage.coerceAtMost((pages.size - 1).coerceAtLeast(0))
    fun placeWidget(kind: String, appId: Int, provider: String, sc: Int, sr: Int): Boolean {
        val lay = model.layout
        val spot = lay.findFree(targetPage(), sc, sr) ?: return false
        val w = WidgetItem(
            "w" + System.nanoTime(), kind, appId, provider, spot.first, spot.second, spot.third, sc, sr
        )
        model.commit(lay.withWidget(w))
        scope.launch { pager.animateScrollToPage(spot.first) }
        return true
    }
    fun finishExternal(id: Int, info: AppWidgetProviderInfo) {
        val dm = ctx.resources.displayMetrics
        val cellW = (dm.widthPixels / dm.density - 28f) / 4f
        val sp = spanFor(info, ctx, cellW, 92f)
        if (!placeWidget("ext", id, info.provider.flattenToString(), sp.first, sp.second)) {
            WidgetBridge.delete(ctx, id)
        }
        pendingId = -1; pendingInfo = null
        ui.pickerOpen = false
    }
    fun afterBind(id: Int, info: AppWidgetProviderInfo) {
        val act = ctx as? Activity
        if (info.configure != null && act != null) {
            try { WidgetBridge.configure(act, id) } catch (e: Exception) { finishExternal(id, info) }
        } else {
            finishExternal(id, info)
        }
    }
    fun addExternal(info: AppWidgetProviderInfo) {
        val act = ctx as? Activity ?: return
        val id = try { WidgetBridge.allocate(ctx) } catch (e: Exception) { return }
        pendingId = id; pendingInfo = info
        if (WidgetBridge.tryBind(ctx, id, info)) afterBind(id, info)
        else {
            try { WidgetBridge.askBind(act, id, info) } catch (e: Exception) {
                WidgetBridge.delete(ctx, id); pendingId = -1; pendingInfo = null
            }
        }
    }
    DisposableEffect(Unit) {
        WidgetBridge.onResult = { req, ok ->
            val info = pendingInfo
            val id = pendingId
            if (info != null && id >= 0) {
                if (!ok) {
                    WidgetBridge.delete(ctx, id); pendingId = -1; pendingInfo = null
                } else if (req == WidgetBridge.REQ_BIND) {
                    afterBind(id, info)
                } else if (req == WidgetBridge.REQ_CONFIG) {
                    finishExternal(id, info)
                }
            }
        }
        onDispose { WidgetBridge.onResult = null }
    }
    val addBuiltin: (String) -> Unit = { kind ->
        val sc = when (kind) { "media" -> 4; "clock" -> 2; else -> 2 }
        val sr = when (kind) { "media" -> 1; else -> 2 }
        placeWidget(kind, 0, "", sc, sr)
        ui.pickerOpen = false
    }
    val changeWidget: (WidgetItem) -> Unit = { w -> model.commit(model.layout.updateWidget(w)) }
    val removeWidget: (WidgetItem) -> Unit = { w ->
        if (w.kind == "ext") WidgetBridge.delete(ctx, w.appWidgetId)
        model.commit(model.layout.withoutWidget(w.id))
    }

    val onTap: (Item) -> Unit = { item ->
        when (item) {
            is AppItem -> { launchApp(ctx, item.pkg) }
            is FolderItem -> { ui.openFolder = item.key }
        }
    }
    val iconDp = settings.iconSize.value.dp
    val dragHalf = with(density) { (iconDp / 2).toPx() }

    CompositionLocalProvider(LocalSettings provides settings, LocalGlass provides env, LocalScroll provides scrollHolder) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .onSizeChanged { rootSize = it }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { off ->
                            if (ui.openFolder == null && ui.drawerP < 0.02f && !ui.settingsOpen && !ui.menuOpen) {
                                var hit: String? = null
                                for ((k, r) in ui.cells) if (r.contains(off)) { hit = k; break }
                                var wHit = false
                                for ((_, r) in ui.widgetCells) if (r.contains(off)) { wHit = true; break }
                                if (hit != null) {
                                    ui.editing = true; ui.dragKey = hit; ui.dragPos = off
                                } else if (wHit) {
                                    ui.editing = true
                                } else if (!ui.editing) {
                                    ui.menuOpen = true
                                }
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
            // ---- wallpaper ----
            val wallImg: ImageBitmap? = remember(wall) { wall?.asImageBitmap() }
            if (wallImg != null) {
                Image(
                    bitmap = wallImg, contentDescription = null, contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                Modifier.fillMaxSize().background(ScrimBrush)
                    .drawBehind { drawRect(Color.Black.copy(alpha = settings.dim.value)) }
            )

            Column(
                Modifier.fillMaxSize()
                    .then(
                        if (level >= 2) Modifier.graphicsLayer {
                            val sc = 1f - 0.06f * ui.drawerP
                            scaleX = sc; scaleY = sc
                        } else Modifier
                    )
                    .windowInsetsPadding(WindowInsets.systemBars)
            ) {
                // ---- Home pages (swipe up anywhere here -> app list) ----
                Box(
                    Modifier.weight(1f).pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { animateDrawer(if (ui.drawerP > 0.3f) 1f else 0f) },
                            onDragCancel = { animateDrawer(if (ui.drawerP > 0.3f) 1f else 0f) },
                            onVerticalDrag = { change, dy ->
                                if (!ui.editing && ui.dragKey == null && !ui.menuOpen) {
                                    change.consume()
                                    ui.drawerP = (ui.drawerP - dy / (size.height * 0.7f)).coerceIn(0f, 1f)
                                }
                            }
                        )
                    }
                ) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = ui.dragKey == null) { p ->
                        if (p < pages.size) HomePage(p, pages[p], model.layout.widgets.filter { it.page == p }, byPkg, ui, jiggle, weather, onTap, changeWidget, removeWidget, pages.size)
                        else AppLibrary(apps) { launchApp(ctx, it) }
                    }
                }

                // ---- Page dots ----
                Row(
                    Modifier.fillMaxWidth().height(16.dp),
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

                // ---- Search pill + assistant button ----
                if (settings.showSearch.value || settings.showAi.value) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (settings.showSearch.value) {
                            Box(
                                Modifier.width(128.dp).height(34.dp).frosted(17.dp)
                                    .pointerInput(Unit) { detectTapGestures { animateDrawer(1f) } },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Search", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        if (settings.showAi.value) {
                            Box(
                                Modifier.size(34.dp).frosted(17.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures {
                                            try {
                                                ctx.startActivity(
                                                    Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            } catch (e: Exception) {
                                                animateDrawer(1f)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("\u2726", color = Color.White, fontSize = 16.sp)
                            }
                        }
                    }
                }

                // ---- Dock ----
                Row(
                    Modifier.padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp).fillMaxWidth()
                        .heightIn(min = iconDp + 30.dp).frosted(32.dp).padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
                ) {
                    model.layout.dock.forEach { item ->
                        key(item.key) { ItemCell(item, byPkg, ui, jiggle, false, onTap) }
                    }
                }
            }

            // ---- App list ----
            if (drawerVisible) {
                AppDrawer(
                    apps = apps, ui = ui, level = level,
                    onLaunch = { launchApp(ctx, it); animateDrawer(0f) },
                    onClose = { animateDrawer(0f) },
                    onHandleDrag = { dy -> ui.drawerP = (ui.drawerP - dy / 1400f).coerceIn(0f, 1f) },
                    onHandleRelease = { animateDrawer(if (ui.drawerP > 0.7f) 1f else 0f) },
                    onWebSearch = { q ->
                        try {
                            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ctx.startActivity(i)
                            animateDrawer(0f)
                        } catch (e: Exception) {
                        }
                    }
                )
            }

            // ---- Folder panel ----
            val folder = ui.openFolder?.let { model.layout.find(it)?.third as? FolderItem }
            if (folder != null) {
                FolderPanel(
                    folder, byPkg, settings.animations.value,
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
                    GlassPill("+ Widget") { ui.pickerOpen = true }
                    Spacer(Modifier.weight(1f))
                    GlassPill("Done") { ui.editing = false; ui.dragKey = null }
                }
            }

            // ---- Long-press menu ----
            if (ui.menuOpen) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { ui.menuOpen = false } }) {
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 200.dp)
                            .frosted(26.dp).padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MenuButton("Edit") { ui.menuOpen = false; ui.editing = true }
                        MenuButton("Widgets") { ui.menuOpen = false; ui.pickerOpen = true }
                        MenuButton("Wallpaper") { ui.menuOpen = false; pick.launch("image/*") }
                        MenuButton("Settings") { ui.menuOpen = false; ui.settingsOpen = true }
                    }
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
                    ) { ItemVisual(dragged, byPkg, iconDp, settings.iconGlass.value) }
                }
            }

            // ---- Widget picker ----
            if (ui.pickerOpen) {
                WidgetPicker(
                    rows = providerRows,
                    onBuiltin = addBuiltin,
                    onExternal = { addExternal(it) },
                    onClose = { ui.pickerOpen = false }
                )
            }

            // ---- Settings (on top of everything) ----
            if (ui.settingsOpen) {
                SettingsScreen(
                    st = settings,
                    onClose = { ui.settingsOpen = false },
                    onPickWallpaper = { pick.launch("image/*") },
                    onResetWallpaper = {
                        File(ctx.filesDir, "wallpaper.jpg").delete()
                        settings.wallVer.value = settings.wallVer.value + 1
                    },
                    onResetLayout = { Prefs.clearLayout(ctx); tick++ },
                    onAddWidget = { ui.settingsOpen = false; ui.pickerOpen = true },
                    onResetWidgets = { model.commit(model.layout.copy(widgets = defaultWidgets())) }
                )
            }
        }
    }
}

@Composable
fun MenuButton(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.pointerInput(Unit) { detectTapGestures { onClick() } }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    )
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
    page: Int, items: List<Item>, widgets: List<WidgetItem>, apps: Map<String, AppInfo>, ui: UiState,
    jiggle: State<Float>, weather: Weather?, onTap: (Item) -> Unit,
    onWidgetChange: (WidgetItem) -> Unit, onWidgetRemove: (WidgetItem) -> Unit, pageCount: Int
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        val cellW = maxWidth / GRID_C
        val cellH = maxHeight / GRID_R
        // cells covered by widgets are not available to icons
        val occ = BooleanArray(GRID_C * GRID_R)
        for (w in widgets) {
            for (r in w.row until minOf(w.row + w.spanR, GRID_R)) {
                for (c in w.col until minOf(w.col + w.spanC, GRID_C)) occ[r * GRID_C + c] = true
            }
        }
        var idx = 0
        for (cell in 0 until GRID_C * GRID_R) {
            if (occ[cell]) continue
            val item = items.getOrNull(idx) ?: break
            idx++
            key(item.key) {
                Box(
                    Modifier.offset(cellW * (cell % GRID_C), cellH * (cell / GRID_C)).size(cellW, cellH),
                    contentAlignment = Alignment.Center
                ) { ItemCell(item, apps, ui, jiggle, true, onTap) }
            }
        }
        for (w in widgets) {
            key(w.id) {
                WidgetSlot(w, widgets, page, pageCount, cellW, cellH, weather, ui, onWidgetChange, onWidgetRemove)
            }
        }
    }
}

/** One free-placed widget. In edit mode: drag to move (snaps to cells), corner handle to resize, x to remove. */
@Composable
fun WidgetSlot(
    w: WidgetItem, onPage: List<WidgetItem>, page: Int, pageCount: Int,
    cellW: Dp, cellH: Dp, weather: Weather?, ui: UiState,
    onChange: (WidgetItem) -> Unit, onRemove: (WidgetItem) -> Unit
) {
    val st = LocalSettings.current
    val density = LocalDensity.current
    val cwPx = with(density) { cellW.toPx() }
    val chPx = with(density) { cellH.toPx() }
    var off by remember(w.id, w.col, w.row, w.spanC, w.spanR) { mutableStateOf(Offset.Zero) }
    var grow by remember(w.id, w.col, w.row, w.spanC, w.spanR) { mutableStateOf(Offset.Zero) }
    DisposableEffect(w.id) { onDispose { ui.widgetCells.remove(w.id) } }

    fun free(c: Int, r: Int, sc: Int, sr: Int): Boolean {
        if (c < 0 || r < 0 || sc < 1 || sr < 1 || c + sc > GRID_C || r + sr > GRID_R) return false
        for (o in onPage) {
            if (o.id == w.id) continue
            val apart = c >= o.col + o.spanC || c + sc <= o.col || r >= o.row + o.spanR || r + sr <= o.row
            if (!apart) return false
        }
        return true
    }

    val liveW = cellW * w.spanC + with(density) { grow.x.toDp() }
    val liveH = cellH * w.spanR + with(density) { grow.y.toDp() }
    Box(
        Modifier
            .offset(cellW * w.col, cellH * w.row)
            .size(liveW.coerceAtLeast(cellW * 0.9f), liveH.coerceAtLeast(cellH * 0.9f))
            .graphicsLayer { translationX = off.x; translationY = off.y }
            .onGloballyPositioned { ui.widgetCells[w.id] = it.boundsInRoot() }
    ) {
        val wide = w.spanC >= w.spanR * 2
        val pad = 5.dp
        val inner = Modifier.fillMaxSize().padding(pad)
        when (w.kind) {
            "weather" -> WeatherWidget(weather, st.tempF.value, wide, inner)
            "battery" -> BatteryWidget(wide, inner)
            "media" -> MediaWidget(inner)
            "clock" -> ClockWidget(wide, inner)
            else -> ExtWidget(w, 26, inner)
        }
        if (ui.editing) {
            // touch shield + move gesture
            Box(
                Modifier.fillMaxSize()
                    .drawBehind {
                        drawRoundRect(
                            Color.White.copy(.85f), Offset(2.dp.toPx(), 2.dp.toPx()),
                            androidx.compose.ui.geometry.Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                            androidx.compose.ui.geometry.CornerRadius(26.dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
                        )
                    }
                    .pointerInput(w.id, w.col, w.row, w.spanC, w.spanR) {
                        detectDragGestures(
                            onDragEnd = {
                                val nc = ((w.col * cwPx + off.x) / cwPx).roundToInt()
                                val nr = ((w.row * chPx + off.y) / chPx).roundToInt()
                                if ((nc != w.col || nr != w.row) && free(nc, nr, w.spanC, w.spanR)) {
                                    onChange(w.copy(col = nc, row = nr))
                                }
                                off = Offset.Zero
                            },
                            onDragCancel = { off = Offset.Zero }
                        ) { change, amount ->
                            change.consume()
                            off = off + amount
                        }
                    }
            )
            // remove
            Text(
                "\u2715", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopStart).padding(2.dp).size(28.dp).glass(14.dp, .35f)
                    .pointerInput(w.id) { detectTapGestures { onRemove(w) } }
                    .padding(top = 5.dp)
            )
            // move to previous / next page
            Row(Modifier.align(Alignment.TopEnd).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (page > 0) {
                    Text(
                        "\u25C0", color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.size(28.dp).glass(14.dp, .35f)
                            .pointerInput(w.id) { detectTapGestures { onChange(w.copy(page = page - 1)) } }
                            .padding(top = 6.dp)
                    )
                }
                Text(
                    "\u25B6", color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.size(28.dp).glass(14.dp, .35f)
                        .pointerInput(w.id) { detectTapGestures { onChange(w.copy(page = page + 1)) } }
                        .padding(top = 6.dp)
                )
            }
            // resize handle
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(30.dp).glass(15.dp, .40f)
                    .pointerInput(w.id, w.col, w.row, w.spanC, w.spanR) {
                        detectDragGestures(
                            onDragEnd = {
                                val nsc = ((w.spanC * cwPx + grow.x) / cwPx).roundToInt().coerceIn(1, GRID_C - w.col)
                                val nsr = ((w.spanR * chPx + grow.y) / chPx).roundToInt().coerceIn(1, GRID_R - w.row)
                                if ((nsc != w.spanC || nsr != w.spanR) && free(w.col, w.row, nsc, nsr)) {
                                    onChange(w.copy(spanC = nsc, spanR = nsr))
                                }
                                grow = Offset.Zero
                            },
                            onDragCancel = { grow = Offset.Zero }
                        ) { change, amount ->
                            change.consume()
                            grow = grow + amount
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("\u2922", color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun ItemVisual(item: Item, apps: Map<String, AppInfo>, size: Dp, glass: Boolean) {
    when (item) {
        is AppItem -> {
            val a = apps[item.pkg]
            if (a != null) Image(bitmap = a.pick(glass), contentDescription = null, modifier = Modifier.size(size))
        }
        is FolderItem -> FolderIcon(item, apps, size, glass)
    }
}

@Composable
fun FolderIcon(f: FolderItem, apps: Map<String, AppInfo>, size: Dp, glass: Boolean) {
    val mini = (size - 14.dp) / 3
    Column(
        Modifier.size(size).glass(size * 0.225f, .20f).padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        f.pkgs.take(9).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { p ->
                    val a = apps[p]
                    if (a != null) Image(bitmap = a.pick(glass), contentDescription = null, modifier = Modifier.size(mini))
                    else Spacer(Modifier.size(mini))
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
    val st = LocalSettings.current
    val key = item.key
    val iconDp = st.iconSize.value.dp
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
        ItemVisual(item, apps, iconDp, st.iconGlass.value)
        if (showLabel && st.labels.value) {
            val label = when (item) {
                is AppItem -> apps[item.pkg]?.label ?: ""
                is FolderItem -> item.name
            }
            Text(
                label, style = LabelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).width(iconDp + 14.dp)
            )
        }
    }
}

@Composable
fun FolderPanel(
    folder: FolderItem, apps: Map<String, AppInfo>, anim: Int,
    onLaunch: (String) -> Unit, onPullOut: (String) -> Unit, onClose: (String) -> Unit
) {
    val st = LocalSettings.current
    val iconDp = st.iconSize.value.dp
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    val appear = remember { Animatable(if (anim == 2) 0f else 1f) }
    LaunchedEffect(Unit) { if (anim == 2) appear.animateTo(1f, tween(170)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(.38f))
            .pointerInput(name) { detectTapGestures { onClose(name) } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(horizontal = 26.dp).fillMaxWidth()
                .graphicsLayer { val s = 0.9f + 0.1f * appear.value; scaleX = s; scaleY = s }
                .frosted(32.dp)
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
                                Image(bitmap = a.pick(st.iconGlass.value), contentDescription = null, modifier = Modifier.size(iconDp))
                                Text(a.label, style = LabelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp).width(iconDp + 14.dp))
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
    apps: List<AppInfo>, ui: UiState, level: Int,
    onLaunch: (String) -> Unit, onClose: () -> Unit,
    onHandleDrag: (Float) -> Unit, onHandleRelease: () -> Unit, onWebSearch: (String) -> Unit
) {
    val st = LocalSettings.current
    val iconDp = st.iconSize.value.dp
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

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        // The backdrop stays fixed on the screen and fades in: the home screen itself blurs (no sliding sticker)
        FrostedBackdrop(Modifier.fillMaxSize(), 0.5f) { ui.drawerP }
        Column(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    translationY = (1f - ui.drawerP) * size.height * 0.28f
                    if (level >= 2) alpha = ui.drawerP
                }
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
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
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(18.dp, .18f)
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
                            Image(bitmap = app.pick(st.iconGlass.value), contentDescription = null, modifier = Modifier.size(iconDp))
                            Text(app.label, style = LabelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp).width(iconDp + 14.dp))
                        }
                    }
                    if (q.isNotBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "Search the web for \"" + q.trim() + "\"", color = Color.White, fontSize = 15.sp,
                                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).glass(16.dp, .16f)
                                    .pointerInput(q) { detectTapGestures { onWebSearch(q.trim()) } }
                                    .padding(vertical = 14.dp)
                            )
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
    val st = LocalSettings.current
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
                pair.forEach { g -> LibraryFolder(g.first, g.second, st.iconGlass.value, onLaunch, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun LibraryFolder(name: String, list: List<AppInfo>, glass: Boolean, onLaunch: (String) -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().frosted(28.dp).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            list.take(4).chunked(2).forEach { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    r.forEach { a ->
                        Image(
                            bitmap = a.pick(glass), contentDescription = null,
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
