package org.isoron.uhabits.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.preference.PreferenceManager
import java.util.Calendar

/** Offline weather icon renderer shared by the detail page and RemoteViews widgets. */
object WeatherIconRenderer {
    const val PREF_LIBRARY = "weather_icon_library"
    const val LIB_EMOJI = "emoji"
    const val LIB_HILL_AND_GLEN = "hill_and_glen"
    const val LIB_CHINA_CODES = "china_codes"

    private val cache = linkedMapOf<String, Bitmap>()

    /** The original Emoji rendering is deliberately the default and migration target. */
    fun selectedLibrary(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val saved = prefs.getString(PREF_LIBRARY, LIB_EMOJI)
        val normalized = when (saved) {
            LIB_HILL_AND_GLEN -> LIB_HILL_AND_GLEN
            LIB_CHINA_CODES -> LIB_CHINA_CODES
            else -> LIB_EMOJI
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
        val library = when (libraryOverride) {
            LIB_HILL_AND_GLEN -> LIB_HILL_AND_GLEN
            LIB_CHINA_CODES -> LIB_CHINA_CODES
            LIB_EMOJI, null -> if (libraryOverride == null) selectedLibrary(context) else LIB_EMOJI
            else -> LIB_EMOJI
        }
        val night = isNightNow()
        val cacheKey = "$library:$code:$size:$darkTheme:$night"
        synchronized(cache) { cache[cacheKey]?.let { return it } }

        val rendered = if (library == LIB_EMOJI) {
            emojiBitmap(code, size)
        } else {
            val assetLibrary: String
            val fileName: String
            when (library) {
                LIB_HILL_AND_GLEN -> {
                    assetLibrary = "hill_and_glen"
                    fileName = hillAndGlenFile(code, night) + ".png"
                }
                else -> {
                    assetLibrary = "china_codes"
                    fileName = chinaWeatherFile(code) + if (darkTheme) "_dark.png" else ".png"
                }
            }
            val relativePath = "weather_icons/$assetLibrary/$fileName"
            try {
                val decoded = context.assets.open(relativePath).use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalStateException("Unable to decode $relativePath")
                Bitmap.createScaledBitmap(decoded, size, size, true)
            } catch (_: Exception) {
                emojiBitmap(code, size)
            }
        }

        synchronized(cache) {
            if (cache.size >= 96) cache.clear()
            cache[cacheKey] = rendered
        }
        return rendered
    }

    private fun emojiBitmap(code: Int, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = size * 0.78f
            typeface = Typeface.DEFAULT
        }
        val emoji = WeatherRepository.weatherIcon(code)
        val metrics = paint.fontMetrics
        canvas.drawText(
            emoji,
            size / 2f,
            size / 2f - (metrics.ascent + metrics.descent) / 2f,
            paint
        )
        return bitmap
    }

    private fun isNightNow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour < 6 || hour >= 18
    }

    /** Maps Open-Meteo WMO codes to the matching Hill and Glen v4 artwork. */
    fun hillAndGlenFile(code: Int, night: Boolean): String = when (code) {
        0 -> if (night) "night_half_moon_clear" else "day_clear"
        1 -> if (night) "night_half_moon_mainly_clear" else "day_mainly_clear"
        2 -> if (night) "night_half_moon_partial_cloud" else "day_partial_cloud"
        3 -> "overcast"
        45 -> "fog"
        48 -> "freezing_fog"
        51, 53, 55 -> "drizzle"
        56, 57, 66, 67 -> "freezing_rain"
        61 -> if (night) "night_half_moon_rain" else "rain_light"
        63 -> if (night) "night_half_moon_rain" else "rain"
        65 -> if (night) "night_half_moon_rain" else "rain_heavy"
        71 -> if (night) "night_half_moon_snow" else "snow_light"
        73 -> if (night) "night_half_moon_snow" else "snow"
        75 -> if (night) "night_half_moon_snow" else "snow_heavy"
        77 -> "snow"
        80 -> if (night) "night_half_moon_rain" else "day_rain"
        81, 82 -> if (night) "night_half_moon_rain" else "rain_heavy"
        85, 86 -> if (night) "night_half_moon_snow" else "day_snow"
        95, 96, 99 -> if (night) "night_half_moon_rain_thunder" else "day_rain_thunder"
        else -> "overcast"
    }

    /** Maps Open-Meteo WMO codes to the closest matching China weather-code artwork. */
    fun chinaWeatherFile(code: Int): String = when (code) {
        0 -> "00"                 // 晴
        1, 2 -> "01"              // 多云
        3 -> "02"                 // 阴
        45 -> "18"                // 雾
        48 -> "32"                // 浓雾
        51, 61 -> "07"            // 小雨
        53, 63, 81 -> "08"        // 中雨
        55, 65, 82 -> "09"        // 大雨
        56, 57, 66, 67 -> "19"    // 冻雨
        71 -> "14"                // 小雪
        73 -> "15"                // 中雪
        75 -> "16"                // 大雪
        77, 85 -> "13"            // 阵雪
        80 -> "03"                // 阵雨
        86 -> "17"                // 暴雪
        95 -> "04"                // 雷阵雨
        96, 99 -> "05"            // 雷暴伴冰雹
        else -> "99"
    }
}
