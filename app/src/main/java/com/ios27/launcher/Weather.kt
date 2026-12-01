package com.ios27.launcher

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

@Immutable
class Weather(val city: String, val temp: Int, val hi: Int, val lo: Int, val code: Int, val time: Long)

private fun httpGet(u: String): String {
    val c = URL(u).openConnection() as HttpURLConnection
    c.connectTimeout = 6000
    c.readTimeout = 6000
    try {
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

private class Loc(val lat: Double, val lon: Double, val city: String)

/** Rough location from the IP address. Tries several free services; returns null when all fail. */
private fun ipLocation(): Loc? {
    try {
        val o = JSONObject(httpGet("https://ipwho.is/"))
        if (o.optBoolean("success", true) && o.has("latitude")) {
            return Loc(o.getDouble("latitude"), o.getDouble("longitude"), o.optString("city", ""))
        }
    } catch (e: Exception) { }
    try {
        val o = JSONObject(httpGet("https://get.geojs.io/v1/ip/geo.json"))
        return Loc(o.getString("latitude").toDouble(), o.getString("longitude").toDouble(), o.optString("city", ""))
    } catch (e: Exception) { }
    try {
        val o = JSONObject(httpGet("https://ipapi.co/json/"))
        return Loc(o.getDouble("latitude"), o.getDouble("longitude"), o.optString("city", ""))
    } catch (e: Exception) { }
    return null
}

private fun forecast(lat: Double, lon: Double, city: String): Weather? {
    return try {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=1"
        val w = JSONObject(httpGet(url))
        val cur = w.getJSONObject("current")
        val daily = w.getJSONObject("daily")
        Weather(
            city,
            cur.getDouble("temperature_2m").roundToInt(),
            daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
            daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
            cur.getInt("weather_code"),
            System.currentTimeMillis()
        )
    } catch (e: Exception) {
        null
    }
}

/**
 * Free, key-less services (Open-Meteo). If [city] is set it is looked up by name,
 * otherwise the location is guessed from the IP. Returns null on any failure.
 */
fun fetchWeather(city: String): Weather? {
    return try {
        var lat = 0.0
        var lon = 0.0
        var name = city
        var found = false
        if (city.isNotBlank()) {
            try {
                val g = JSONObject(
                    httpGet("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(city, "UTF-8"))
                )
                val arr = g.optJSONArray("results")
                if (arr != null && arr.length() > 0) {
                    val o = arr.getJSONObject(0)
                    lat = o.getDouble("latitude")
                    lon = o.getDouble("longitude")
                    name = o.optString("name", city)
                    found = true
                }
            } catch (e: Exception) { }
        }
        if (!found) {
            val loc = ipLocation()
            if (loc == null) {
                null
            } else {
                forecast(loc.lat, loc.lon, if (loc.city.isNotBlank()) loc.city else city)
            }
        } else {
            forecast(lat, lon, name)
        }
    } catch (e: Exception) {
        null
    }
}

fun saveWeather(ctx: Context, w: Weather) {
    val s = "${w.city.replace("|", " ")}|${w.temp}|${w.hi}|${w.lo}|${w.code}|${w.time}"
    ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).edit().putString("w", s).apply()
}

fun loadCachedWeather(ctx: Context): Weather? {
    return try {
        val s = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).getString("w", null) ?: return null
        val p = s.split("|")
        if (p.size < 6) null else Weather(p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5].toLong())
    } catch (e: Exception) {
        null
    }
}

fun weatherDesc(code: Int): String = when (code) {
    0 -> "Clear"
    1, 2 -> "Partly cloudy"
    3 -> "Cloudy"
    45, 48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67 -> "Rain"
    in 71..77 -> "Snow"
    in 80..82 -> "Showers"
    in 85..86 -> "Snow showers"
    in 95..99 -> "Thunderstorm"
    else -> "Weather"
}

fun weatherGlyph(code: Int): String = when (code) {
    0 -> "\u2600"
    1, 2 -> "\u26C5"
    3, 45, 48 -> "\u2601"
    in 51..67 -> "\u2614"
    in 80..82 -> "\u2614"
    in 71..77 -> "\u2744"
    in 85..86 -> "\u2744"
    in 95..99 -> "\u26C8"
    else -> "\u2601"
}
