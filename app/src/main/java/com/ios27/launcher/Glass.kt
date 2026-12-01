package com.ios27.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import java.io.FileOutputStream

/** Shared "frosted picture": a tiny pre-blurred copy of the wallpaper. No GPU blur at runtime. */
@Immutable
class GlassEnv(val blur: Bitmap?, val image: ImageBitmap?, val w: Float, val h: Float)

val LocalGlass = compositionLocalOf { GlassEnv(null, null, 1f, 1f) }

/** Pager scroll offset (-0.5..0.5). Liquid glass reads it so the glass "flows" while you swipe. */
class ScrollHolder {
    var x by mutableFloatStateOf(0f)
}
val LocalScroll = compositionLocalOf { ScrollHolder() }

// ---------------------------------------------------------------- wallpaper

fun makeDefaultWallpaper(w: Int, h: Int): Bitmap {
    val bw = (w / 2).coerceAtLeast(2)
    val bh = (h / 2).coerceAtLeast(2)
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(0xFF03060C.toInt())
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun glow(cx: Float, cy: Float, r: Float, color: Int) {
        p.shader = RadialGradient(cx, cy, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
    }
    glow(bw * 0.15f, bh * 0.12f, bw * 0.75f, 0xAA1E8CFF.toInt())
    glow(bw * 0.95f, bh * 0.35f, bw * 0.60f, 0x992BB8FF.toInt())
    glow(bw * 0.40f, bh * 0.64f, bw * 0.80f, 0x881476E8.toInt())
    glow(bw * 0.80f, bh * 0.96f, bw * 0.70f, 0xAA2FC0FF.toInt())
    p.shader = LinearGradient(
        0f, bh * 0.75f, bw.toFloat(), bh * 0.35f,
        intArrayOf(0x00000000, 0x6636C6FF, 0x00000000), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
    )
    c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), p)
    return bmp
}

private fun cropToScreen(src: Bitmap, w: Int, h: Int): Bitmap {
    val sc = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
    val cw = (w / sc).toInt().coerceIn(1, src.width)
    val ch = (h / sc).toInt().coerceIn(1, src.height)
    val x = ((src.width - cw) / 2).coerceAtLeast(0)
    val y = ((src.height - ch) / 2).coerceAtLeast(0)
    val crop = Bitmap.createBitmap(src, x, y, cw, ch)
    return Bitmap.createScaledBitmap(crop, w, h, true)
}

fun loadWallpaperFile(ctx: android.content.Context, w: Int, h: Int): Bitmap? {
    val f = File(ctx.filesDir, "wallpaper.jpg")
    if (!f.exists()) return null
    return try {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = s
        val src = BitmapFactory.decodeFile(f.path, o2)
        if (src == null) null else cropToScreen(src, w, h)
    } catch (e: Throwable) {
        null
    }
}

/** Copies the picked photo into the app (downscaled) so it survives restarts. */
fun saveWallpaper(ctx: android.content.Context, uri: Uri): Boolean {
    return try {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 1600) s *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = s
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
        if (bmp == null) {
            false
        } else {
            FileOutputStream(File(ctx.filesDir, "wallpaper.jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            true
        }
    } catch (e: Throwable) {
        false
    }
}

// ---------------------------------------------------------------- blur (tiny bitmap, box blur)

private fun boxPass(inp: IntArray, out: IntArray, w: Int, h: Int, r: Int, horiz: Boolean) {
    val len = if (horiz) w else h
    val lines = if (horiz) h else w
    val div = 2 * r + 1
    for (l in 0 until lines) {
        var rr = 0
        var g = 0
        var b = 0
        for (i in -r..r) {
            val k = i.coerceIn(0, len - 1)
            val p = inp[if (horiz) l * w + k else k * w + l]
            rr += (p shr 16) and 255
            g += (p shr 8) and 255
            b += p and 255
        }
        for (i in 0 until len) {
            out[if (horiz) l * w + i else i * w + l] =
                (0xFF shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
            val ia = (i + r + 1).coerceAtMost(len - 1)
            val isub = (i - r).coerceAtLeast(0)
            val add = inp[if (horiz) l * w + ia else ia * w + l]
            val sub = inp[if (horiz) l * w + isub else isub * w + l]
            rr += ((add shr 16) and 255) - ((sub shr 16) and 255)
            g += ((add shr 8) and 255) - ((sub shr 8) and 255)
            b += (add and 255) - (sub and 255)
        }
    }
}

fun makeBlur(src: Bitmap, radius: Int, div: Int): Bitmap {
    val bw = (src.width / div).coerceAtLeast(16)
    val bh = (src.height / div).coerceAtLeast(16)
    val small = Bitmap.createScaledBitmap(src, bw, bh, true)
    val a = IntArray(bw * bh)
    val b = IntArray(bw * bh)
    small.getPixels(a, 0, bw, 0, 0, bw, bh)
    repeat(2) {
        boxPass(a, b, bw, bh, radius, true)
        boxPass(b, a, bw, bh, radius, false)
    }
    val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    out.setPixels(a, 0, bw, 0, 0, bw, bh)
    return out
}

// ---------------------------------------------------------------- drawing

/** Cheap flat glass for small things (pills, mini folders). */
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

/**
 * Liquid glass.
 *  Low    : frosted picture (pre-blurred wallpaper sampled at this position) + tint + rim. Lightest.
 *  Medium : + lens (the glass magnifies what is behind it) that flows with the pager swipe, depth, highlight.
 *  High   : + smooth edge refraction (magnification grows gradually toward the rim - no visible seam),
 *           colour-split rim and sheen.
 * [follow] = false keeps the glass still while you swipe (used for the dock).
 * Brushes are cached; only a few numbers change per frame.
 */
@Composable
fun Modifier.frosted(radius: Dp, follow: Boolean = true): Modifier {
    val st = LocalSettings.current
    val env = LocalGlass.current
    val scroll = LocalScroll.current
    val pos = remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { pos.value = it.positionInRoot() }
        .drawWithCache {
            val r = radius.toPx()
            val corner = CornerRadius(r)
            val bmp = env.blur
            val high = st.level() >= 3
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.isFilterBitmap = true
            val shader = if (bmp != null) BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) else null
            if (shader != null) paint.shader = shader

            // Edge refraction = nested strokes; each narrower one is magnified a bit more, so the
            // magnification rises smoothly toward the rim (a single hard ring looked like a separate frame).
            val rings = 8
            val ringW = minOf(r * 0.9f, 20.dp.toPx())
            val ringPaints = ArrayList<Paint>()
            val ringShaders = ArrayList<BitmapShader>()
            if (high && bmp != null) {
                for (i in 0 until rings) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    p.isFilterBitmap = true
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = ringW * (rings - i) / rings
                    p.alpha = 170   // overlapping soft rings blend into each other: no visible seam
                    val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    p.shader = sh
                    ringPaints.add(p)
                    ringShaders.add(sh)
                }
            }
            val m = Matrix()
            val sw = 0.8.dp.toPx()
            val depthBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))
            val topBrush = Brush.verticalGradient(
                colors = listOf(Color.White, Color.Transparent), startY = 0f, endY = size.height * 0.55f
            )
            val sheenBrush = Brush.linearGradient(
                colors = listOf(Color.White, Color.Transparent),
                start = Offset.Zero, end = Offset(size.width * 0.7f, size.height * 0.7f)
            )
            val rimBrush = Brush.verticalGradient(
                listOf(Color.White, Color.White.copy(.18f), Color.White.copy(.5f))
            )
            val cyan = Color(0xFF55E1FF)
            val magenta = Color(0xFFFF6EE7)
            onDrawBehind {
                val lvl = st.level()
                if (shader != null && bmp != null) {
                    val sx = env.w / bmp.width
                    val sy = env.h / bmp.height
                    val cx = pos.value.x + size.width / 2f
                    val cy = pos.value.y + size.height / 2f
                    // lens: magnify around the centre, plus a sideways flow while the pager moves
                    val flow = if (lvl >= 2 && follow) scroll.x else 0f
                    val lens = if (lvl >= 2) st.lens.value else 0f
                    val z = 1f + 0.10f * lens + 0.35f * lens * abs(flow)
                    val shiftX = -flow * env.w * 0.30f * lens
                    m.setScale(z * sx, z * sy)
                    m.postTranslate(cx * (1f - z) - z * shiftX - pos.value.x, cy * (1f - z) - pos.value.y)
                    shader.setLocalMatrix(m)
                    drawIntoCanvas { c ->
                        c.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
                    }
                    if (lvl >= 3 && ringPaints.size == rings) {
                        val zEdge = z * (1.20f + 0.45f * lens)
                        for (i in 0 until rings) {
                            val t = (i + 1).toFloat() / rings
                            val zi = z + (zEdge - z) * t * t
                            m.setScale(zi * sx, zi * sy)
                            m.postTranslate(cx * (1f - zi) - zi * shiftX - pos.value.x, cy * (1f - zi) - pos.value.y)
                            ringShaders[i].setLocalMatrix(m)
                            val h = ringPaints[i].strokeWidth / 2f
                            val rr = (r - h).coerceAtLeast(0f)
                            drawIntoCanvas { c ->
                                c.nativeCanvas.drawRoundRect(h, h, size.width - h, size.height - h, rr, rr, ringPaints[i])
                            }
                        }
                    }
                }
                val base = if (st.tintDark.value) Color.Black else Color.White
                val a = (0.62f - 0.5f * st.transparency.value).coerceIn(0.04f, 0.7f)
                drawRoundRect(base.copy(alpha = a), cornerRadius = corner)
                val edge = st.edgeLight.value
                if (lvl >= 2) {
                    drawRoundRect(brush = depthBrush, cornerRadius = corner, alpha = 0.35f * st.depth.value)
                    drawRoundRect(brush = topBrush, cornerRadius = corner, alpha = 0.18f * edge)
                }
                if (lvl >= 3) {
                    drawRoundRect(brush = sheenBrush, cornerRadius = corner, alpha = 0.20f * edge)
                    // colour split on the rim
                    val o = 1.2.dp.toPx()
                    drawRoundRect(
                        color = cyan, topLeft = Offset(sw / 2 + o, sw / 2), size = Size(size.width - sw, size.height - sw),
                        cornerRadius = corner, alpha = 0.30f * edge, style = Stroke(sw)
                    )
                    drawRoundRect(
                        color = magenta, topLeft = Offset(sw / 2 - o, sw / 2), size = Size(size.width - sw, size.height - sw),
                        cornerRadius = corner, alpha = 0.30f * edge, style = Stroke(sw)
                    )
                }
                drawRoundRect(
                    brush = rimBrush, topLeft = Offset(sw / 2, sw / 2),
                    size = Size(size.width - sw, size.height - sw), cornerRadius = corner,
                    alpha = 0.20f + 0.80f * edge, style = Stroke(sw)
                )
            }
        }
}

/**
 * Full-screen frosted backdrop (drawer, settings). Drawn in SCREEN coordinates, so when it fades in with
 * [progress] it feels like the home screen itself is blurring, not a sticker sliding over it.
 */
@Composable
fun FrostedBackdrop(modifier: Modifier = Modifier, tint: Float = 0.45f, progress: (() -> Float)? = null) {
    val env = LocalGlass.current
    val img = env.image
    Box(
        modifier.drawBehind {
            val a = if (progress != null) progress().coerceIn(0f, 1f) else 1f
            if (img != null) {
                drawImage(
                    image = img, dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                    alpha = a
                )
                drawRect(Color.Black.copy(alpha = tint * a))
            } else {
                drawRect(Color.Black.copy(alpha = 0.85f * a))
            }
        }
    )
}

