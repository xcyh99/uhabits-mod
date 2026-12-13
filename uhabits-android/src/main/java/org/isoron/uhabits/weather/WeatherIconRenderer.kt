package org.isoron.uhabits.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.preference.PreferenceManager

/** Offline weather icon renderer shared by the detail page and RemoteViews widgets. */
object WeatherIconRenderer {
    const val PREF_LIBRARY = "weather_icon_library"
    const val LIB_QWEATHER = "qweather" // Legacy preference value; migrated to Meteocons Fill.
    const val LIB_METEOCONS = "meteocons_fill"
    const val LIB_METEOCONS_FILL = LIB_METEOCONS
    const val LIB_METEOCONS_FLAT = "meteocons_flat"
    const val LIB_WEATHER_ICONIC = "weather_iconic"

    private val cache = linkedMapOf<String, Bitmap>()

    fun selectedLibrary(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val saved = prefs.getString(PREF_LIBRARY, LIB_METEOCONS_FILL)
        val normalized = when (saved) {
            LIB_METEOCONS_FLAT -> LIB_METEOCONS_FLAT
            LIB_WEATHER_ICONIC -> LIB_WEATHER_ICONIC
            else -> LIB_METEOCONS_FILL
        }
        if (saved != normalized) prefs.edit().putString(PREF_LIBRARY, normalized).apply()
        return normalized
    }

    fun bitmap(
        context: Context,
        code: Int,
        sizePx: Int,
        darkTheme: Boolean = false,
        libraryOverride: String? = null
    ): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val library = libraryOverride?.let {
            if (it == LIB_METEOCONS_FLAT || it == LIB_WEATHER_ICONIC) it else LIB_METEOCONS_FILL
        } ?: selectedLibrary(context)
        val cacheKey = "$library:$code:$size:$darkTheme"
        synchronized(cache) { cache[cacheKey]?.let { return it } }

        val fileName = when (library) {
            LIB_METEOCONS_FLAT -> meteoconsFlatFile(code)
            LIB_WEATHER_ICONIC -> weatherIconicFile(code)
            else -> meteoconsFile(code)
        }
        val assetLibrary = if (library == LIB_METEOCONS_FILL) "meteocons" else library
        val relativePath = "weather_icons/$assetLibrary/$fileName.png"
        val rendered = try {
            val decoded = context.assets.open(relativePath).use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalStateException("Unable to decode $relativePath")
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

    fun meteoconsFile(code: Int): String = when (code) {
        0 -> "clear-day"
        1, 2 -> "partly-cloudy-day"
        3 -> "overcast"
        45, 48 -> "fog"
        51, 53, 55 -> "drizzle"
        56, 57, 66, 67 -> "sleet"
        61, 63, 80, 81 -> "rain"
        65, 82 -> "extreme-rain"
        71, 85 -> "partly-cloudy-day-snow"
        73, 77 -> "snow"
        75 -> "extreme-snow"
        86 -> "overcast-snow"
        95, 96, 99 -> "thunderstorms-day"
        else -> "overcast"
    }

    fun meteoconsFlatFile(code: Int): String = when (code) {
        0 -> "clear-day"
        1, 2 -> "partly-cloudy-day"
        3 -> "overcast"
        45, 48 -> "fog"
        in 51..67, in 80..82 -> "rain"
        in 71..77, 85, 86 -> "snow"
        95, 96, 99 -> "thunderstorms-day"
        else -> "overcast"
    }

    fun weatherIconicFile(code: Int): String = when (code) {
        0 -> "sun"
        1, 2 -> "sun-cloud"
        3 -> "clouds"
        45, 48 -> "fog"
        in 51..67, in 80..82 -> "cloud-rain"
        in 71..77, 85, 86 -> "cloud-snow"
        95, 96, 99 -> "sun-cloud-lightning"
        else -> "clouds"
    }
}
