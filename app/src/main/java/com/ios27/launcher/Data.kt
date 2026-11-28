package com.ios27.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppInfo(val pkg: String, val label: String, val icon: ImageBitmap, val group: String)

fun groupOf(cat: Int): String = when (cat) {
    ApplicationInfo.CATEGORY_SOCIAL -> "Social"
    ApplicationInfo.CATEGORY_GAME -> "Games"
    ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> "Media"
    ApplicationInfo.CATEGORY_PRODUCTIVITY, ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_MAPS -> "Productivity"
    else -> "Utilities"
}

fun loadApps(ctx: Context): List<AppInfo> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .distinctBy { it.activityInfo.packageName }
        .map {
            AppInfo(
                pkg = it.activityInfo.packageName,
                label = it.loadLabel(pm).toString(),
                icon = it.loadIcon(pm).toBitmap(160, 160).asImageBitmap(),
                group = groupOf(it.activityInfo.applicationInfo.category)
            )
        }
        .sortedBy { it.label.lowercase() }
}

/** Home order with iOS 27-style Undo / Redo for layout edits. First 4 entries = dock. */
class HomeModel {
    var order by mutableStateOf(listOf<String>())
    var undoStack by mutableStateOf(listOf<List<String>>())
    var redoStack by mutableStateOf(listOf<List<String>>())

    private fun commit(new: List<String>) {
        undoStack = undoStack + listOf(order); redoStack = emptyList(); order = new
    }
    fun swap(a: Int, b: Int) {
        if (a == b || a !in order.indices || b !in order.indices) return
        val m = order.toMutableList(); java.util.Collections.swap(m, a, b); commit(m)
    }
    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack = redoStack + listOf(order); order = undoStack.last(); undoStack = undoStack.dropLast(1)
    }
    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack = undoStack + listOf(order); order = redoStack.last(); redoStack = redoStack.dropLast(1)
    }
}

const val DOCK = 4
const val FIRST_CAP = 16   // page 1: widgets + 4x4 icons
const val PAGE_CAP = 24    // other pages: 4x6 icons

fun paginate(list: List<String>): List<List<String>> {
    val out = mutableListOf<List<String>>()
    var i = 0; var cap = FIRST_CAP
    while (i < list.size) { out += list.subList(i, minOf(i + cap, list.size)); i += cap; cap = PAGE_CAP }
    if (out.isEmpty()) out += emptyList<String>()
    return out
}

fun globalIndex(page: Int, j: Int) = DOCK + if (page == 0) j else FIRST_CAP + (page - 1) * PAGE_CAP + j
