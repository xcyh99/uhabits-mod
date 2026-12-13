package org.isoron.uhabits.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.preference.PreferenceManager
import org.isoron.uhabits.R

/**
 * Shared weather-icon selection and rendering for the detail page and RemoteViews widget.
 * Weather condition codes remain Open-Meteo WMO codes; only their visual representation changes.
 */
object WeatherIconRenderer {
    const val PREF_ICON_PACK = "weather_icon_pack"
    const val PREF_QWEATHER_STYLE = "weather_qweather_style"
    const val PACK_QWEATHER = "qweather"
    const val PACK_WEATHER_ICONS = "weather_icons"
    const val STYLE_LINE = "line"
    const val STYLE_FILL = "fill"

    private val qWeatherCodes = mapOf(
        0 to 100, 1 to 101, 2 to 102, 3 to 104,
        45 to 500, 48 to 501,
        51 to 309, 53 to 310, 55 to 311, 56 to 313, 57 to 314,
        61 to 305, 63 to 306, 65 to 307, 66 to 456, 67 to 457,
        71 to 400, 73 to 401, 75 to 402, 77 to 499,
        80 to 300, 81 to 301, 82 to 302, 85 to 407, 86 to 408,
        95 to 302, 96 to 304, 99 to 304
    )

    private val qWeatherLine = mapOf(
        100 to 0xF101, 101 to 0xF102, 102 to 0xF103, 104 to 0xF105,
        300 to 0xF10A, 301 to 0xF10B, 302 to 0xF10C, 304 to 0xF10E,
        305 to 0xF10F, 306 to 0xF110, 307 to 0xF111,
        309 to 0xF113, 310 to 0xF114, 311 to 0xF115, 313 to 0xF117, 314 to 0xF118,
        400 to 0xF120, 401 to 0xF121, 402 to 0xF122, 403 to 0xF123,
        407 to 0xF127, 408 to 0xF128, 456 to 0xF12B, 457 to 0xF12C, 499 to 0xF12D,
        500 to 0xF12E, 501 to 0xF12F
    )

    private val qWeatherFill = mapOf(
        100 to 0xF1CC, 101 to 0xF1CD, 102 to 0xF1CE, 104 to 0xF1D0,
        300 to 0xF1D5, 301 to 0xF1D6, 302 to 0xF1D7, 304 to 0xF1D9,
        305 to 0xF1DA, 306 to 0xF1DB, 307 to 0xF1DC,
        309 to 0xF1DE, 310 to 0xF1DF, 311 to 0xF1E0, 313 to 0xF1E2, 314 to 0xF1E3,
        400 to 0xF1EB, 401 to 0xF1EC, 402 to 0xF1ED, 403 to 0xF1EE,
        407 to 0xF1F2, 408 to 0xF1F3, 456 to 0xF1F6, 457 to 0xF1F7, 499 to 0xF1F8,
        500 to 0xF1F9, 501 to 0xF1FA
    )

    // Erik Flowers' Weather Icons font code points. The three snow levels deliberately
    // use distinct snowflake / snow / wind-driven-snow glyphs where the set permits it.
    private val weatherIconsCodes = mapOf(
        0 to 0xF00D, 1 to 0xF002, 2 to 0xF013, 3 to 0xF041,
        45 to 0xF014, 48 to 0xF014,
        51 to 0xF01C, 53 to 0xF01A, 55 to 0xF01A, 56 to 0xF0B5, 57 to 0xF0B5,
        61 to 0xF019, 63 to 0xF019, 65 to 0xF019, 66 to 0xF0B5, 67 to 0xF0B5,
        71 to 0xF076, 73 to 0xF01B, 75 to 0xF064, 77 to 0xF0B5,
        80 to 0xF01A, 81 to 0xF01A, 82 to 0xF01A, 85 to 0xF00A, 86 to 0xF064,
        95 to 0xF01E, 96 to 0xF015, 99 to 0xF015
    )

    fun selectedPack(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return prefs.getString(PREF_ICON_PACK, PACK_QWEATHER)
            ?.takeIf { it == PACK_WEATHER_ICONS } ?: PACK_QWEATHER
    }

    fun selectedStyle(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return prefs.getString(PREF_QWEATHER_STYLE, STYLE_LINE)
            ?.takeIf { it == STYLE_FILL } ?: STYLE_LINE
    }

    fun typeface(context: Context, pack: String = selectedPack(context)): Typeface {
        val resource = if (pack == PACK_WEATHER_ICONS) R.font.weather_icons else R.font.qweather_icons
        return ResourcesCompat.getFont(context, resource) ?: Typeface.DEFAULT
    }

    fun glyph(context: Context, weatherCode: Int): String {
        val pack = selectedPack(context)
        val codePoint = if (pack == PACK_WEATHER_ICONS) {
            weatherIconsCodes[weatherCode] ?: 0xF09E
        } else {
            val qCode = qWeatherCodes[weatherCode] ?: 999
            val map = if (selectedStyle(context) == STYLE_FILL) qWeatherFill else qWeatherLine
            map[qCode] ?: qWeatherLine[999] ?: 0xF146
        }
        return String(Character.toChars(codePoint))
    }

    fun applyTypeface(view: android.widget.TextView, context: Context) {
        view.typeface = typeface(context)
    }

    /** Renders an icon to a bitmap so Android RemoteViews can display either selected font. */
    fun bitmap(
        context: Context,
        weatherCode: Int,
        sizePx: Int,
        color: Int = Color.WHITE
    ): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = typeface(context)
            textAlign = Paint.Align.CENTER
            textSize = size * 0.78f
            this.color = color
        }
        val metrics = paint.fontMetrics
        val baseline = (size - metrics.ascent - metrics.descent) / 2f
        canvas.drawText(glyph(context, weatherCode), size / 2f, baseline, paint)
        return bitmap
    }

    fun emptyBitmap(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}
