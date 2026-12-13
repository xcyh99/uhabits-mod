package org.isoron.uhabits.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import androidx.preference.PreferenceManager
import java.util.Calendar

/** Offline weather icon renderer shared by the detail page and RemoteViews widgets. */
object WeatherIconRenderer {
    const val PREF_LIBRARY = "weather_icon_library"
    const val LIB_ORIGINAL = "original"
    const val LIB_QWEATHER = LIB_ORIGINAL
    const val LIB_OPEN_METEO = "open_meteo"
    const val LIB_MATERIAL = "material_weather"
    private val cache = linkedMapOf<String, Bitmap>()

    fun selectedLibrary(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val saved = prefs.getString(PREF_LIBRARY, LIB_ORIGINAL)
        val normalized = when (saved) {
            LIB_OPEN_METEO -> LIB_OPEN_METEO
            LIB_MATERIAL -> LIB_MATERIAL
            else -> LIB_ORIGINAL
        }
        if (saved != normalized) prefs.edit().putString(PREF_LIBRARY, normalized).apply()
        return normalized
    }

    fun bitmap(context: Context, code: Int, sizePx: Int, darkTheme: Boolean = false,
               libraryOverride: String? = null): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val library = when (libraryOverride) {
            LIB_OPEN_METEO -> LIB_OPEN_METEO
            LIB_MATERIAL -> LIB_MATERIAL
            LIB_ORIGINAL -> LIB_ORIGINAL
            null -> selectedLibrary(context)
            else -> LIB_ORIGINAL
        }
        val night = isNightNow()
        val cacheKey = library + ":" + code + ":" + size + ":" + darkTheme + ":" + night
        synchronized(cache) { cache[cacheKey]?.let { return it } }
        val assetLibrary: String
        val fileName: String
        when (library) {
            LIB_OPEN_METEO -> {
                assetLibrary = "open_meteo"
                fileName = openMeteoFile(code, night)
            }
            LIB_MATERIAL -> {
                assetLibrary = "material_weather"
                fileName = materialWeatherFile(code, night) + ".png"
            }
            else -> {
                assetLibrary = "qweather"
                fileName = qweatherFile(code) + ".png"
            }
        }
        val relativePath = "weather_icons/" + assetLibrary + "/" + fileName
        val rendered = try {
            val decoded = context.assets.open(relativePath).use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalStateException("Unable to decode " + relativePath)
            Bitmap.createScaledBitmap(decoded, size, size, true)
        } catch (_: Exception) {
            val fallback = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(fallback)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = size * 0.78f
            }
            val emoji = WeatherRepository.weatherIcon(code)
            val metrics = paint.fontMetrics
            canvas.drawText(emoji, size / 2f,
                size / 2f - (metrics.ascent + metrics.descent) / 2f, paint)
            fallback
        }
        synchronized(cache) {
            if (cache.size >= 96) cache.clear()
            cache[cacheKey] = rendered
        }
        return rendered
    }

    private fun isNightNow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour < 6 || hour >= 18
    }

    fun openMeteoFile(code: Int, night: Boolean): String {
        val supported = setOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67,
            71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)
        val safeCode = if (code in supported) code else 3
        return safeCode.toString() + (if (night) "n" else "d") + ".png"
    }

    fun qweatherFile(code: Int): String = when (code) {
        0 -> "100"
        1, 2 -> "101"
        3 -> "104"
        45, 48 -> "500"
        in 51..53 -> "305"
        in 55..57 -> "306"
        61 -> "305"
        63, 66, 67 -> "306"
        65, 82 -> "307"
        71, 85 -> "400"
        73 -> "401"
        75 -> "402"
        77, 86 -> "403"
        80 -> "305"
        81 -> "306"
        95, 96, 99 -> "302"
        else -> "104"
    }

    fun materialWeatherFile(code: Int, night: Boolean): String {
        val suffix = if (night) "_night" else "_day"
        return when (code) {
            0, 1 -> "clear" + suffix
            2 -> "partly_cloudy" + suffix
            3 -> "cloudy_day_night"
            45, 48 -> "fog_day_night"
            51, 53, 55 -> "drizzle_day_night"
            56, 57, 66, 67, 77 -> "sleet_day_night"
            61, 63, 65, 80, 81, 82 -> "rain_day_night"
            71, 73, 75, 85, 86 -> "snow_day_night"
            95 -> "thunderstorm_day_night"
            96, 99 -> "hail_day_night"
            else -> "cloudy_day_night"
        }
    }
}
