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

        // Keep this coordinate calculation identical for both curves.
        fun coordinates(values: List<Int>): List<PointF> =
            values.mapIndexed { index, temperature ->
                val x = width * (index + 0.5f) / 7f
                val normalized = if (range == 0f) 0.5f
                else (maxTemperature - temperature).toFloat() / range
                val y = plot.top + normalized * plot.height()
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
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            style = Paint.Style.FILL
        }
        val metrics = textPaint.fontMetrics
        val gap = 2.5f * density
        val collisionPadding = 1.5f * density
        val placedLabels = mutableListOf<RectF>()

        fun lineCrossesLabel(points: List<PointF>, rect: RectF): Boolean {
            val expandedTop = rect.top - collisionPadding - strokeWidth / 2f
            val expandedBottom = rect.bottom + collisionPadding + strokeWidth / 2f
            for (segment in 0 until points.lastIndex) {
                val a = points[segment]
                val b = points[segment + 1]
                val left = max(rect.left - collisionPadding, a.x)
                val right = min(rect.right + collisionPadding, b.x)
                if (left > right) continue
                // Sample the line segment across the label's horizontal span.
                for (sample in 0..8) {
                    val x = left + (right - left) * sample / 8f
                    val fraction = if (b.x == a.x) 0f else (x - a.x) / (b.x - a.x)
                    val y = a.y + (b.y - a.y) * fraction
                    if (y in expandedTop..expandedBottom) return true
                }
            }
            return false
        }

        fun makeCandidate(point: PointF, label: String, above: Boolean): Pair<Float, RectF> {
            val textWidth = textPaint.measureText(label)
            val left = point.x - textWidth / 2f
            val right = point.x + textWidth / 2f
            val baseline = if (above) {
                point.y - gap - metrics.descent
            } else {
                point.y + gap - metrics.ascent
            }
            val rect = RectF(left, baseline + metrics.ascent, right, baseline + metrics.descent)
            return baseline to rect
        }

        fun placeLabel(
            point: PointF,
            label: String,
            color: Int,
            preferAbove: Boolean
        ) {
            textPaint.color = color
            val preferred = makeCandidate(point, label, preferAbove)
            val alternate = makeCandidate(point, label, !preferAbove)

            fun fits(candidate: Pair<Float, RectF>): Boolean {
                val rect = candidate.second
                if (rect.left < 0f || rect.right > width.toFloat() ||
                    rect.top < 0f || rect.bottom > height.toFloat()
                ) return false
                if (lineCrossesLabel(highPoints, rect) || lineCrossesLabel(lowPoints, rect)) return false
                return placedLabels.none { previous ->
                    RectF.intersects(
                        RectF(
                            rect.left - collisionPadding,
                            rect.top - collisionPadding,
                            rect.right + collisionPadding,
                            rect.bottom + collisionPadding
                        ),
                        previous
                    )
                }
            }

            val selected = when {
                fits(preferred) -> preferred
                fits(alternate) -> alternate
                else -> preferred
            }
            canvas.drawText(label, point.x, selected.first, textPaint)
            placedLabels.add(RectF(selected.second))
        }

        for (index in 0 until 7) {
            // High: above first, then below if the upper side has no room.
            placeLabel(highPoints[index], "${highs[index]}°", HIGH_COLOR, preferAbove = true)
            // Low: below first, then above if the lower side has no room.
            placeLabel(lowPoints[index], "${lows[index]}°", LOW_COLOR, preferAbove = false)
        }
    }

    fun empty(widthPx: Int, heightPx: Int): Bitmap =
        Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
}
