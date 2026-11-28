package org.isoron.uhabits.weather

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/**
 * Draws both seven-day temperature curves into one small bitmap for an
 * ImageView hosted by AppWidget RemoteViews.
 *
 * Coordinates share one temperature range so the high/low relationship is
 * preserved. The bitmap is recreated at the requested pixel dimensions.
 */
internal object WeatherLineBitmapRenderer {
    private const val HIGH_COLOR = 0xFFF6B65D.toInt()
    private const val LOW_COLOR = 0xFF78BCEB.toInt()

    fun render(
        highs: List<Int>,
        lows: List<Int>,
        widthPx: Int,
        heightPx: Int,
        density: Float
    ): Bitmap {
        require(highs.size == 7 && lows.size == 7) {
            "Weather chart requires seven high and seven low temperatures"
        }
        val width = widthPx.coerceAtLeast(1)
        val height = heightPx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val all = highs + lows
        val minTemperature = all.minOrNull()!!
        val maxTemperature = all.maxOrNull()!!
        val range = (maxTemperature - minTemperature).toFloat()

        val insetX = min(width / 14f, 3f * density)
        val insetY = min(height / 2f, 4f * density)
        val plot = RectF(
            insetX,
            insetY,
            max(insetX, width - insetX),
            max(insetY, height - insetY)
        )
        val strokeWidth = (2f * density).coerceAtLeast(1f)

        fun drawCurve(values: List<Int>, color: Int) {
            val path = Path()
            values.forEachIndexed { index, temperature ->
                val x = width * (index + 0.5f) / 7f
                val normalized = if (range == 0f) 0.5f
                else (maxTemperature - temperature).toFloat() / range
                val y = plot.top + normalized * plot.height()
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, paint)
        }

        drawCurve(highs, HIGH_COLOR)
        drawCurve(lows, LOW_COLOR)
        return bitmap
    }

    fun empty(widthPx: Int, heightPx: Int): Bitmap =
        Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
}
