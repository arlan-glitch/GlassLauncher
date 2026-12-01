package com.ios27.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

const val DOCK = 4
const val FIRST_CAP = 16   // page 1: clock widget + 4 rows
const val PAGE_CAP = 24

@Immutable
class AppInfo(val pkg: String, val label: String, val icon: ImageBitmap, val tile: ImageBitmap, val group: String)

fun AppInfo.pick(glass: Boolean): ImageBitmap = if (glass) tile else icon

fun groupOf(cat: Int): String = when (cat) {
    android.content.pm.ApplicationInfo.CATEGORY_SOCIAL -> "Social"
    android.content.pm.ApplicationInfo.CATEGORY_GAME -> "Games"
    android.content.pm.ApplicationInfo.CATEGORY_AUDIO,
    android.content.pm.ApplicationInfo.CATEGORY_VIDEO,
    android.content.pm.ApplicationInfo.CATEGORY_IMAGE -> "Media"
    android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY,
    android.content.pm.ApplicationInfo.CATEGORY_NEWS,
    android.content.pm.ApplicationInfo.CATEGORY_MAPS -> "Productivity"
    else -> "Utilities"
}

sealed class Item { abstract val key: String }
data class AppItem(val pkg: String) : Item() {
    override val key: String get() = pkg
}
@Immutable
data class FolderItem(val id: String, val name: String, val pkgs: List<String>) : Item() {
    override val key: String get() = "f:$id"
}
@Immutable
data class WidgetItem(
    val id: String,
    val kind: String,          // weather | battery | media | clock | ext
    val appWidgetId: Int,      // only for kind == "ext"
    val provider: String,      // flattened ComponentName for kind == "ext"
    val page: Int,
    val col: Int,
    val row: Int,
    val spanC: Int,
    val spanR: Int
)

@Immutable
data class Layout(val dock: List<Item>, val grid: List<Item>, val widgets: List<WidgetItem> = emptyList())

// ---------- Icons: pre-masked to a squircle once, so no clipping at draw time ----------
private fun roundIcon(src: Bitmap, px: Int): Bitmap {
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = px * 0.225f
    c.drawRoundRect(0f, 0f, px.toFloat(), px.toFloat(), r, r, p)
    p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    c.drawBitmap(src, 0f, 0f, p)
    return out
}

private val MONO = ColorMatrixColorFilter(ColorMatrix().apply {
    setSaturation(0f)
    postConcat(
        ColorMatrix(
            floatArrayOf(
                1.15f, 0f, 0f, 0f, 55f,
                0f, 1.15f, 0f, 0f, 55f,
                0f, 0f, 1.15f, 0f, 55f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
})

/** iOS-26/27 style "glass" icon: translucent tile + light monochrome glyph. */
private fun glassTile(d: Drawable, px: Int): Bitmap {
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val s = px.toFloat()
    val r = s * 0.225f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, 0f, s, 0x70FFFFFF, 0x30FFFFFF, Shader.TileMode.CLAMP)
    c.drawRoundRect(0f, 0f, s, s, r, r, p)
    val q = Paint(Paint.ANTI_ALIAS_FLAG)
    q.style = Paint.Style.STROKE
    q.strokeWidth = s * 0.014f
    q.color = 0x77FFFFFF
    val h = q.strokeWidth / 2f
    c.drawRoundRect(h, h, s - h, s - h, r, r, q)
    if (d is AdaptiveIconDrawable) {
        val fg: Drawable = d.foreground ?: d
        val gs = (s * 0.99f).toInt()
        val off = ((s - gs) / 2f).toInt()
        fg.setBounds(off, off, off + gs, off + gs)
        fg.colorFilter = MONO
        fg.draw(c)
    } else {
        val gs = (s * 0.62f).toInt().coerceAtLeast(8)
        val off = ((s - gs) / 2f).toInt()
        val tmp = roundIcon(d.toBitmap(gs, gs), gs)
        val pp = Paint(Paint.ANTI_ALIAS_FLAG)
        pp.colorFilter = MONO
        c.drawBitmap(tmp, off.toFloat(), off.toFloat(), pp)
    }
    return out
}

fun loadApps(ctx: Context): List<AppInfo> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val px = (ctx.resources.displayMetrics.density * 60).toInt().coerceIn(72, 120)
    return pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .distinctBy { it.activityInfo.packageName }
        .mapNotNull {
            // One broken icon must never crash the whole launcher
            try {
                val d = it.loadIcon(pm)
                val original = roundIcon(d.toBitmap(px, px), px)
                val tile = try { glassTile(d, px) } catch (e: Throwable) { original }
                AppInfo(
                    it.activityInfo.packageName,
                    it.loadLabel(pm).toString(),
                    original.asImageBitmap(),
                    tile.asImageBitmap(),
                    groupOf(it.activityInfo.applicationInfo.category)
                )
            } catch (e: Throwable) {
                null
            }
        }
        .sortedBy { it.label.lowercase() }
}

fun defaultLite(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return am.isLowRamDevice || Build.VERSION.SDK_INT < 31 || am.memoryClass < 192
}

// ---------- Persistence ----------
private fun enc(list: List<Item>): String = list.joinToString("\n") {
    when (it) {
        is AppItem -> "A|${it.pkg}"
        is FolderItem -> "F|${it.id}|${it.name.replace("|", " ").replace("\n", " ")}|${it.pkgs.joinToString(",")}"
    }
}

private fun dec(s: String): List<Item> = s.lines().mapNotNull { line ->
    val p = line.split("|")
    when (p.firstOrNull()) {
        "A" -> p.getOrNull(1)?.let { AppItem(it) }
        "F" -> if (p.size >= 4) FolderItem(p[1], p[2], p[3].split(",").filter { x -> x.isNotEmpty() }) else null
        else -> null
    }
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("layout", Context.MODE_PRIVATE)
    fun save(c: Context, l: Layout) {
        sp(c).edit().putString("dock", enc(l.dock)).putString("grid", enc(l.grid))
            .putString("widgets", encW(l.widgets)).apply()
    }
    fun load(c: Context): Layout? {
        val s = sp(c)
        val d = s.getString("dock", null)
        val g = s.getString("grid", null)
        if (d == null || g == null) return null
        val w = s.getString("widgets", null)
        return Layout(dec(d), dec(g), if (w == null) defaultWidgets() else decW(w))
    }
    fun recents(c: Context): List<String> =
        (sp(c).getString("recents", "") ?: "").split(",").filter { it.isNotEmpty() }
    fun pushRecent(c: Context, pkg: String): List<String> {
        val l = (listOf(pkg) + recents(c).filter { it != pkg }).take(8)
        sp(c).edit().putString("recents", l.joinToString(",")).apply()
        return l
    }
    fun clearLayout(c: Context) { sp(c).edit().remove("dock").remove("grid").remove("widgets").apply() }
    fun lite(c: Context): Boolean = sp(c).getBoolean("lite", defaultLite(c))
    fun setLite(c: Context, v: Boolean) { sp(c).edit().putBoolean("lite", v).apply() }
}

private fun defaultDock(ctx: Context, installed: Set<String>): List<String> {
    val pm = ctx.packageManager
    val intents = listOf(
        Intent(Intent.ACTION_DIAL),
        Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
        Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
        Intent(MediaStore.ACTION_IMAGE_CAPTURE)
    )
    val out = mutableListOf<String>()
    for (i in intents) {
        val p = try { pm.resolveActivity(i, 0)?.activityInfo?.packageName } catch (e: Exception) { null }
        if (p != null && p in installed && p !in out) out += p
    }
    return out
}

/** Merge saved layout with what is actually installed. */
fun reconcile(ctx: Context, apps: List<AppInfo>): Layout {
    val installed = apps.map { it.pkg }.toSet()
    val saved = Prefs.load(ctx)
    val used = HashSet<String>()

    fun clean(list: List<Item>): List<Item> = list.mapNotNull { item ->
        when (item) {
            is AppItem -> if (item.pkg in installed && used.add(item.pkg)) item else null
            is FolderItem -> {
                val p = item.pkgs.filter { x -> x in installed && used.add(x) }
                when {
                    p.isEmpty() -> null
                    p.size == 1 -> AppItem(p[0])
                    else -> item.copy(pkgs = p)
                }
            }
        }
    }

    if (saved == null) {
        val dockPk = defaultDock(ctx, installed).toMutableList()
        for (a in apps) if (dockPk.size < DOCK && a.pkg !in dockPk) dockPk += a.pkg
        used.addAll(dockPk)
        val grid = apps.filter { it.pkg !in used }.map { AppItem(it.pkg) }
        return Layout(dockPk.map { AppItem(it) }, grid, defaultWidgets())
    }
    val dock = clean(saved.dock).take(DOCK)
    val grid = clean(saved.grid)
    val missing = apps.filter { it.pkg !in used }.map { AppItem(it.pkg) }
    return Layout(dock, grid + missing, saved.widgets)
}

private fun encW(list: List<WidgetItem>): String = list.joinToString("\n") {
    "W|${it.id}|${it.kind}|${it.appWidgetId}|${it.provider}|${it.page}|${it.col}|${it.row}|${it.spanC}|${it.spanR}"
}

private fun decW(s: String): List<WidgetItem> = s.lines().mapNotNull { line ->
    try {
        val p = line.split("|")
        if (p.size >= 10 && p[0] == "W") {
            WidgetItem(p[1], p[2], p[3].toInt(), p[4], p[5].toInt(), p[6].toInt(), p[7].toInt(), p[8].toInt(), p[9].toInt())
        } else null
    } catch (e: Exception) {
        null
    }
}

fun defaultWidgets(): List<WidgetItem> = listOf(
    WidgetItem("w_weather", "weather", 0, "", 0, 0, 0, 2, 2),
    WidgetItem("w_battery", "battery", 0, "", 0, 2, 0, 2, 2),
    WidgetItem("w_media", "media", 0, "", 0, 0, 2, 4, 1)
)

// ---------- Layout operations ----------
fun Layout.find(key: String): Triple<Boolean, Int, Item>? {
    val di = dock.indexOfFirst { it.key == key }
    if (di >= 0) return Triple(true, di, dock[di])
    val gi = grid.indexOfFirst { it.key == key }
    if (gi >= 0) return Triple(false, gi, grid[gi])
    return null
}

fun Layout.move(dragKey: String, targetKey: String): Layout {
    if (dragKey == targetKey) return this
    val src = find(dragKey) ?: return this
    val dst = find(targetKey) ?: return this
    val d = dock.toMutableList()
    val g = grid.toMutableList()
    if (src.first) d.removeAt(src.second) else g.removeAt(src.second)
    val list = if (dst.first) d else g
    val at = if (src.first == dst.first) dst.second else list.indexOfFirst { it.key == targetKey }
    list.add(at.coerceIn(0, list.size), src.third)
    if (d.size > DOCK) {
        val idx = if (d[d.lastIndex].key == dragKey) d.lastIndex - 1 else d.lastIndex
        val ov = d.removeAt(idx)
        g.add(if (!src.first) src.second.coerceIn(0, g.size) else g.size, ov)
    }
    return copy(dock = d, grid = g)
}

fun Layout.merge(dragKey: String, targetKey: String): Layout {
    val src = find(dragKey) ?: return this
    val dst = find(targetKey) ?: return this
    val dragged = src.third
    val target = dst.third
    if (dragged !is AppItem || dragKey == targetKey) return this
    val newTarget: Item = when (target) {
        is AppItem -> FolderItem(System.nanoTime().toString(), "Folder", listOf(target.pkg, dragged.pkg))
        is FolderItem -> if (target.pkgs.size >= 9) return this else target.copy(pkgs = target.pkgs + dragged.pkg)
    }
    val d = dock.toMutableList()
    val g = grid.toMutableList()
    if (dst.first) d[dst.second] = newTarget else g[dst.second] = newTarget
    if (src.first) d.removeAt(src.second) else g.removeAt(src.second)
    return copy(dock = d, grid = g)
}

fun Layout.ungroup(folderKey: String, pkg: String): Layout {
    val f = find(folderKey) ?: return this
    val fol = f.third as? FolderItem ?: return this
    val rest = fol.pkgs - pkg
    val repl: List<Item> = when {
        rest.isEmpty() -> emptyList()
        rest.size == 1 -> listOf(AppItem(rest[0]))
        else -> listOf(fol.copy(pkgs = rest))
    }
    val d = dock.toMutableList()
    val g = grid.toMutableList()
    if (f.first) { d.removeAt(f.second); d.addAll(f.second, repl) } else { g.removeAt(f.second); g.addAll(f.second, repl) }
    g.add(AppItem(pkg))
    return copy(dock = d, grid = g)
}

fun Layout.rename(key: String, name: String): Layout {
    fun fix(l: List<Item>): List<Item> = l.map { if (it is FolderItem && it.key == key) it.copy(name = name.ifBlank { "Folder" }) else it }
    return copy(dock = fix(dock), grid = fix(grid))
}

// ---------- Free widget placement (any cell, any size) ----------
const val GRID_C = 4
const val GRID_R = 6

fun Layout.canPlace(page: Int, col: Int, row: Int, sc: Int, sr: Int, ignoreId: String?): Boolean {
    if (col < 0 || row < 0 || sc < 1 || sr < 1 || col + sc > GRID_C || row + sr > GRID_R) return false
    for (w in widgets) {
        if (w.page != page || w.id == ignoreId) continue
        val apart = col >= w.col + w.spanC || col + sc <= w.col || row >= w.row + w.spanR || row + sr <= w.row
        if (!apart) return false
    }
    return true
}

/** First free rectangle on [page] (or later pages). Returns page, col, row or null. */
fun Layout.findFree(page: Int, sc: Int, sr: Int): Triple<Int, Int, Int>? {
    for (p in page..(page + 6)) {
        for (r in 0..(GRID_R - sr)) {
            for (c in 0..(GRID_C - sc)) {
                if (canPlace(p, c, r, sc, sr, null)) return Triple(p, c, r)
            }
        }
    }
    return null
}

fun Layout.withWidget(w: WidgetItem): Layout = copy(widgets = widgets + w)
fun Layout.withoutWidget(id: String): Layout = copy(widgets = widgets.filter { it.id != id })
fun Layout.updateWidget(w: WidgetItem): Layout = copy(widgets = widgets.map { if (it.id == w.id) w else it })

/** Splits icons into pages; each page loses the cells that widgets occupy. */
fun paginate(list: List<Item>, widgets: List<WidgetItem>): List<List<Item>> {
    val out = mutableListOf<List<Item>>()
    var i = 0
    var p = 0
    val maxW = widgets.maxOfOrNull { it.page } ?: 0
    while ((i < list.size || p <= maxW) && p < 60) {
        val used = widgets.filter { it.page == p }.sumOf { it.spanC * it.spanR }
        val cap = (GRID_C * GRID_R - used).coerceAtLeast(0)
        val end = minOf(i + cap, list.size)
        out += list.subList(i, end)
        i = end
        p++
    }
    if (out.isEmpty()) out += emptyList<Item>()
    return out
}

/** Home layout with Undo / Redo history. */
class HomeModel {
    var layout by mutableStateOf(Layout(emptyList(), emptyList()))
    var undoStack by mutableStateOf(listOf<Layout>())
    var redoStack by mutableStateOf(listOf<Layout>())

    fun commit(n: Layout) {
        if (n == layout) return
        undoStack = (undoStack + layout).takeLast(30)
        redoStack = emptyList()
        layout = n
    }
    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack = redoStack + layout
        layout = undoStack.last()
        undoStack = undoStack.dropLast(1)
    }
    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack = undoStack + layout
        layout = redoStack.last()
        redoStack = redoStack.dropLast(1)
    }
}
