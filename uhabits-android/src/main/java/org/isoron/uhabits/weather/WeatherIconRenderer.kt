package org.isoron.uhabits.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.preference.PreferenceManager
import kotlin.math.cos
import kotlin.math.sin

/** Lightweight Canvas-rendered weather icons shared by the homepage and RemoteViews widget. */
object WeatherIconRenderer {
    const val PREF_STYLE = "weather_icon_style"
    const val STYLE_EMOJI = 0
    const val STYLE_FLAT = 1
    const val STYLE_LINE = 2
    const val STYLE_SOFT = 3

    fun selectedStyle(context: Context): Int =
        PreferenceManager.getDefaultSharedPreferences(context).getInt(PREF_STYLE, STYLE_EMOJI)
            .coerceIn(STYLE_EMOJI, STYLE_SOFT)

    fun render(context: Context, code: Int, sizeDp: Int = 36): Bitmap =
        render(code, selectedStyle(context), (sizeDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(24))

    fun render(code: Int, style: Int, sizePx: Int): Bitmap {
        val size = sizePx.coerceAtLeast(24)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (style == STYLE_EMOJI) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = size * 0.78f
            }
            val emoji = when (code) {
                0 -> "☀️"
                1, 2 -> "🌤"
                3 -> "☁️"
                45, 48 -> "🌫"
                in 51..67 -> "🌦"
                in 71..77, 85, 86 -> "❄️"
                in 80..82 -> "🌧"
                in 95..99 -> "⛈"
                else -> "🌡"
            }
            canvas.drawText(emoji, size / 2f, size * 0.76f, paint)
            return bitmap
        }

        val scale = size / 64f
        canvas.save()
        canvas.scale(scale, scale)
        val soft = style == STYLE_SOFT
        val line = style == STYLE_LINE
        val sun = if (line) 0xFFFFB64D.toInt() else 0xFFFFB52E.toInt()
        val cloud = if (line) 0xFF8A9AAA.toInt() else if (soft) 0xFFE5EDF5.toInt() else 0xFF8BC5E8.toInt()
        val rain = 0xFF3998D8.toInt()
        val stroke = if (line) 3.2f else 1.2f

        fun paint(color: Int, fill: Boolean = true, width: Float = stroke) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            if (soft && fill) setShadowLayer(2.5f, 0f, 2f, 0x55334455)
        }
        fun cloudShape(color: Int) {
            val p = paint(color, !line)
            val path = Path().apply {
                moveTo(13f, 42f)
                cubicTo(7f, 42f, 5f, 37f, 7f, 32f)
                cubicTo(8f, 27f, 13f, 25f, 18f, 26f)
                cubicTo(19f, 17f, 27f, 12f, 35f, 15f)
                cubicTo(41f, 17f, 44f, 22f, 44f, 27f)
                cubicTo(53f, 25f, 59f, 31f, 57f, 37f)
                cubicTo(56f, 41f, 52f, 43f, 47f, 43f)
                close()
            }
            canvas.drawPath(path, p)
            if (line) canvas.drawPath(path, paint(cloud, false, 3.2f))
        }
        fun sunShape(cx: Float = 22f, cy: Float = 22f, radius: Float = 10f) {
            val p = paint(sun, !line, 2.8f)
            canvas.drawCircle(cx, cy, radius, p)
            for (i in 0 until 8) {
                val a = i * Math.PI / 4
                val x1 = cx + cos(a).toFloat() * (radius + 4f)
                val y1 = cy + sin(a).toFloat() * (radius + 4f)
                val x2 = cx + cos(a).toFloat() * (radius + 8f)
                val y2 = cy + sin(a).toFloat() * (radius + 8f)
                canvas.drawLine(x1, y1, x2, y2, paint(sun, false, 2.8f))
            }
        }
        fun rainDrops(count: Int = 3, snow: Boolean = false) {
            for (i in 0 until count) {
                val x = 18f + i * (28f / (count - 1).coerceAtLeast(1))
                if (snow) {
                    canvas.drawCircle(x, 51f, 2.2f, paint(0xFF62B9E8.toInt()))
                    canvas.drawLine(x - 3f, 51f, x + 3f, 51f, paint(0xFF62B9E8.toInt(), false, 1.3f))
                    canvas.drawLine(x, 48f, x, 54f, paint(0xFF62B9E8.toInt(), false, 1.3f))
                } else {
                    val path = Path().apply { moveTo(x, 46f); lineTo(x - 3f, 54f); lineTo(x + 1f, 54f) }
                    canvas.drawPath(path, paint(rain, false, 2.8f))
                }
            }
        }

        fun lightning() {
            val bolt = Path().apply {
                moveTo(34f, 43f); lineTo(25f, 55f); lineTo(32f, 55f)
                lineTo(28f, 63f); lineTo(42f, 49f); lineTo(35f, 49f); close()
            }
            canvas.drawPath(bolt, paint(0xFFFFC247.toInt()))
        }
        when (code) {
            0 -> sunShape(32f, 32f, 15f)
            1 -> { sunShape(23f, 23f, 10f); cloudShape(cloud) }
            2 -> { sunShape(23f, 23f, 10f); cloudShape(cloud) }
            3 -> cloudShape(cloud)
            45, 48 -> {
                cloudShape(cloud)
                for (y in listOf(49f, 55f)) canvas.drawLine(13f, y, 50f, y, paint(0xFF9AA8B5.toInt(), false, 2.5f))
            }
            in 51..55 -> {
                cloudShape(cloud)
                for (x in listOf(21f, 32f, 43f)) canvas.drawCircle(x, 51f, 1.8f, paint(rain))
            }
            56, 57 -> {
                cloudShape(cloud)
                rainDrops(2, true)
                canvas.drawCircle(47f, 51f, 2f, paint(rain))
            }
            in 61..65 -> { cloudShape(cloud); rainDrops(3) }
            66, 67 -> {
                cloudShape(cloud)
                rainDrops(2)
                canvas.drawCircle(43f, 53f, 2.1f, paint(0xFFB9E4F8.toInt()))
            }
            in 71..77 -> { cloudShape(cloud); rainDrops(3, true) }
            in 80..82 -> { cloudShape(cloud); rainDrops(4) }
            85, 86 -> { cloudShape(cloud); rainDrops(4, true) }
            in 95..99 -> {
                cloudShape(cloud)
                lightning()
                if (code == 96 || code == 99) rainDrops(2)
            }
            else -> { sunShape(32f, 32f, 12f); cloudShape(cloud) }
        }
        canvas.restore()
        return bitmap
    }
}
