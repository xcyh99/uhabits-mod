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

/**
 * Offline weather icon renderer shared by the detail page and RemoteViews widgets.
 * SVG source assets are rasterized to PNG during the build; the app uses Android's
 * built-in Bitmap APIs only and carries no additional runtime graphics dependency.
 */
object WeatherIconRenderer {
    const val PREF_LIBRARY = "weather_icon_library"
    const val LIB_QWEATHER = "qweather"
    const val LIB_METEOCONS = "meteocons"

    private val cache = linkedMapOf<String, Bitmap>()

    fun selectedLibrary(context: Context): String =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getString(PREF_LIBRARY, LIB_QWEATHER) ?: LIB_QWEATHER

    fun bitmap(
        context: Context,
        code: Int,
        sizePx: Int,
        darkTheme: Boolean = false,
        libraryOverride: String? = null
    ): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val library = libraryOverride ?: selectedLibrary(context)
        val cacheKey = "$library:$code:$size:$darkTheme"
        synchronized(cache) { cache[cacheKey]?.let { return it } }

        val fileName = if (library == LIB_METEOCONS) meteoconsFile(code) else qweatherFile(code)
        val relativePath = "weather_icons/$library/$fileName.png"
        val rendered = try {
            val decoded = context.assets.open(relativePath).use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalStateException("Unable to decode $relativePath")
            val styled = if (library == LIB_QWEATHER) {
                val tinted = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
                val tintColor = if (darkTheme) Color.WHITE else Color.rgb(38, 52, 66)
                Canvas(tinted).drawBitmap(
                    decoded, 0f, 0f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN)
                    }
                )
                tinted
            } else decoded
            Bitmap.createScaledBitmap(styled, size, size, true)
        } catch (_: Exception) {
            val fallback = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(fallback)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = size * 0.78f
            }
            val emoji = WeatherRepository.weatherIcon(code)
            val metrics = paint.fontMetrics
            canvas.drawText(
                emoji, size / 2f,
                size / 2f - (metrics.ascent + metrics.descent) / 2f,
                paint
            )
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
}
