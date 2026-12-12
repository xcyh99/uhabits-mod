package org.isoron.uhabits.weather

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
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
    private const val DEFAULT_CURVE_GAIN = 1.45f

    fun render(
        highs: List<Int>,
        lows: List<Int>,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        curveGain: Float = DEFAULT_CURVE_GAIN,
        showPlotBounds: Boolean = false,
        selectedIndex: Int? = null,
        columnCentersPx: List<Float>? = null
    ): Bitmap {
        require(highs.isNotEmpty() && highs.size == lows.size) {
            "Weather chart requires matching non-empty high and low temperature lists"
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

        // Use measured centers when supplied. The full-page forecast can contain
        // up to 16 days, while the widget continues to pass its original seven.
        require(columnCentersPx == null || (
            columnCentersPx.size == highs.size &&
                columnCentersPx.all { it >= 0f && it <= width.toFloat() }
            )
        ) { "Weather chart column centers must match the forecast day count" }
        val columnCenters = columnCentersPx ?: List(highs.size) { index ->
            width * (index + 0.5f) / highs.size
        }

        // Both curves use the same measured center for each forecast day.
        fun coordinates(values: List<Int>): List<PointF> =
            values.mapIndexed { index, temperature ->
                val x = columnCenters[index]
                val normalized = if (range == 0f) 0.5f
                else (maxTemperature - temperature).toFloat() / range
                // Apply the user's amplitude setting around the chart's vertical center.
                // Clamp only the resulting display coordinate; temperature values stay unchanged.
                val adjusted = (0.5f + (normalized - 0.5f) * curveGain.coerceAtLeast(0.8f))
                    .coerceIn(0f, 1f)
                val y = plot.top + adjusted * plot.height()
                PointF(x, y)
            }

        val highPoints = coordinates(highs)
        val lowPoints = coordinates(lows)

        fun drawCurve(points: List<PointF>, color: Int) {
            val path = Path()
            points.forEachIndexed { index, point ->
                if (index == 0) path.moveTo(point.x, point.y)
                else path.lineTo(point.x, point.y)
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

        // Draw the curves first. Label placement must never alter these paths.
        drawCurve(highPoints, HIGH_COLOR)
        drawCurve(lowPoints, LOW_COLOR)

        // Optional selected-day rings are used by the full weather page.
        // With selectedIndex=null the desktop widget rendering remains unchanged.
        selectedIndex?.takeIf { it in highPoints.indices }?.let { index ->
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.STROKE
                setStrokeWidth((2f * density).coerceAtLeast(1f))
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x553F8FE8
                style = Paint.Style.FILL
            }
            val radius = 5f * density
            listOf(highPoints[index], lowPoints[index]).forEach { point ->
                canvas.drawCircle(point.x, point.y, radius, fillPaint)
                canvas.drawCircle(point.x, point.y, radius, ringPaint)
            }
        }

        // Optional diagnostic boundary: stroke is drawn inward so the plot's
        // geometry and curve coordinates remain exactly unchanged.
        if (showPlotBounds) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.STROKE
                setStrokeWidth(density.coerceAtLeast(1f))
            }
            val halfStroke = borderPaint.strokeWidth / 2f
            canvas.drawRect(
                RectF(
                    plot.left + halfStroke,
                    plot.top + halfStroke,
                    plot.right - halfStroke,
                    plot.bottom - halfStroke
                ),
                borderPaint
            )
        }

        drawTemperatureLabels(
            canvas = canvas,
            width = width,
            height = height,
            highPoints = highPoints,
            lowPoints = lowPoints,
            highs = highs,
            lows = lows,
            density = density,
            strokeWidth = strokeWidth
        )
        return bitmap
    }

    private fun drawTemperatureLabels(
        canvas: Canvas,
        width: Int,
        height: Int,
        highPoints: List<PointF>,
        lowPoints: List<PointF>,
        highs: List<Int>,
        lows: List<Int>,
        density: Float,
        strokeWidth: Float
    ) {
        // The chart now supports both seven-day widgets and the 16-day detail page.
        // Keep labels deterministic and linear-time: the previous exhaustive
        // 2^14 placement solver was designed only for seven days and cannot scale
        // to 32 labels. Highs sit above their points; lows sit below theirs.
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            style = Paint.Style.FILL
        }
        val metrics = textPaint.fontMetrics
        val gap = 2.5f * density
        val minBaseline = -metrics.ascent
        val maxBaseline = height - metrics.descent

        highs.indices.forEach { index ->
            textPaint.color = HIGH_COLOR
            val highPoint = highPoints[index]
            val highBaseline = (highPoint.y - gap - metrics.descent)
                .coerceIn(minBaseline, maxBaseline)
            canvas.drawText("${highs[index]}°", highPoint.x, highBaseline, textPaint)

            textPaint.color = LOW_COLOR
            val lowPoint = lowPoints[index]
            val lowBaseline = (lowPoint.y + gap - metrics.ascent)
                .coerceIn(minBaseline, maxBaseline)
            canvas.drawText("${lows[index]}°", lowPoint.x, lowBaseline, textPaint)
        }
    }

    fun empty(widthPx: Int, heightPx: Int): Bitmap =
        Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
}
