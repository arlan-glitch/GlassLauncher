package com.ios27.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

class FloatPref(private val sp: SharedPreferences, private val key: String, def: Float) {
    private val st = mutableFloatStateOf(sp.getFloat(key, def))
    var value: Float
        get() = st.floatValue
        set(v) {
            st.floatValue = v
            sp.edit().putFloat(key, v).apply()
        }
}

class StrPref(private val sp: SharedPreferences, private val key: String, def: String) {
    private val st = mutableStateOf(sp.getString(key, def) ?: def)
    var value: String
        get() = st.value
        set(v) {
            st.value = v
            sp.edit().putString(key, v).apply()
        }
}

class IntPref(private val sp: SharedPreferences, private val key: String, def: Int) {
    private val st = mutableIntStateOf(sp.getInt(key, def))
    var value: Int
        get() = st.intValue
        set(v) {
            st.intValue = v
            sp.edit().putInt(key, v).apply()
        }
}

class BoolPref(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    private val st = mutableStateOf(sp.getBoolean(key, def))
    var value: Boolean
        get() = st.value
        set(v) {
            st.value = v
            sp.edit().putBoolean(key, v).apply()
        }
}

/** Every user-tunable option. All values are Compose state, so changes apply live. */
class Settings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val autoLow: Boolean = defaultLite(ctx)

    // Glass
    val glassLevel = IntPref(sp, "glassLevel", 0)          // 0 auto, 1 low, 2 medium, 3 high
    val transparency = FloatPref(sp, "transparency", 0.5f)
    val blur = FloatPref(sp, "blur", 0.6f)
    val depth = FloatPref(sp, "depth", 0.5f)
    val edgeLight = FloatPref(sp, "edgeLight", 0.6f)
    val lens = FloatPref(sp, "lens", 0.5f)
    val tintDark = BoolPref(sp, "tintDark", true)

    // Home screen
    val iconGlass = BoolPref(sp, "iconGlass", true)
    val iconSize = FloatPref(sp, "iconSize", 60f)
    val labels = BoolPref(sp, "labels", true)
    val showSearch = BoolPref(sp, "showSearch", true)
    val showAi = BoolPref(sp, "showAi", true)

    // Widgets
    val wWeather = BoolPref(sp, "wWeather", true)
    val wBattery = BoolPref(sp, "wBattery", true)
    val wMedia = BoolPref(sp, "wMedia", true)
    val tempF = BoolPref(sp, "tempF", false)

    val dockFlow = BoolPref(sp, "dockFlow", false)    // does the dock glass flow with the swipe?
    val weatherCity = StrPref(sp, "weatherCity", "")

    // Wallpaper
    val wallBlur = FloatPref(sp, "wallBlur", 0f)
    val dim = FloatPref(sp, "dim", 0.12f)
    val wallVer = IntPref(sp, "wallVer", 0)

    // App open / close animation
    val openStyle = IntPref(sp, "openStyle", 1)        // 0 zoom from icon (system), 1 smooth fade-zoom (exact speed)
    val openSpeed = FloatPref(sp, "openSpeed", 1f)     // 0.5x .. 2x
    val closeSpeed = FloatPref(sp, "closeSpeed", 1f)

    // Performance: 0 off, 1 reduced, 2 full
    val animations = IntPref(sp, "animations", if (autoLow) 1 else 2)

    /** 1 = Low (frosted picture), 2 = Medium, 3 = High */
    fun level(): Int = if (glassLevel.value == 0) (if (autoLow) 1 else 2) else glassLevel.value

    /** How many of the 6 home rows the widgets take on page 1. */
    fun widgetRows(): Int =
        (if (wWeather.value || wBattery.value) 2 else 0) + (if (wMedia.value) 1 else 0)
}

val LocalSettings = compositionLocalOf<Settings> { error("Settings not provided") }
