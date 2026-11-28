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
        curveGain: Float = DEFAULT_CURVE_GAIN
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

        data class Label(
            val point: PointF,
            val text: String,
            val color: Int,
            val preferAbove: Boolean
        )
        data class Candidate(val baseline: Float, val rect: RectF, val above: Boolean)

        val labels = mutableListOf<Label>()
        for (index in 0 until 7) {
            labels += Label(highPoints[index], "${highs[index]}°", HIGH_COLOR, true)
            labels += Label(lowPoints[index], "${lows[index]}°", LOW_COLOR, false)
        }

        fun makeCandidate(label: Label, above: Boolean): Candidate {
            textPaint.textSize = 9f * density
            val textWidth = textPaint.measureText(label.text)
            val baseline = if (above) {
                label.point.y - gap - metrics.descent
            } else {
                label.point.y + gap - metrics.ascent
            }
            return Candidate(
                baseline,
                RectF(
                    label.point.x - textWidth / 2f,
                    baseline + metrics.ascent,
                    label.point.x + textWidth / 2f,
                    baseline + metrics.descent
                ),
                above
            )
        }

        fun lineCrossesLabel(points: List<PointF>, rect: RectF): Boolean {
            val expandedTop = rect.top - collisionPadding - strokeWidth / 2f
            val expandedBottom = rect.bottom + collisionPadding + strokeWidth / 2f
            for (segment in 0 until points.lastIndex) {
                val a = points[segment]
                val b = points[segment + 1]
                val left = max(rect.left - collisionPadding, a.x)
                val right = min(rect.right + collisionPadding, b.x)
                if (left > right) continue
                for (sample in 0..12) {
                    val x = left + (right - left) * sample / 12f
                    val fraction = if (b.x == a.x) 0f else (x - a.x) / (b.x - a.x)
                    val y = a.y + (b.y - a.y) * fraction
                    if (y in expandedTop..expandedBottom) return true
                }
            }
            return false
        }

        fun score(index: Int, candidate: Candidate, current: List<Candidate>): Float {
            val rect = candidate.rect
            var result = 0f
            // Strongly discourage clipping beyond the bitmap.
            val overflow = max(0f, -rect.left) + max(0f, rect.right - width) +
                max(0f, -rect.top) + max(0f, rect.bottom - height)
            result += overflow * 1000f
            // Both curves are obstacles for every label, regardless of label color.
            if (lineCrossesLabel(highPoints, rect) || lineCrossesLabel(lowPoints, rect)) {
                result += 10000f
            }
            // Compare against every other label, including labels of the opposite color.
            current.forEachIndexed { otherIndex, other ->
                if (otherIndex == index) return@forEachIndexed
                val expanded = RectF(
                    rect.left - collisionPadding,
                    rect.top - collisionPadding,
                    rect.right + collisionPadding,
                    rect.bottom + collisionPadding
                )
                if (RectF.intersects(expanded, other.rect)) {
                    val overlapWidth = min(expanded.right, other.rect.right) -
                        max(expanded.left, other.rect.left)
                    val overlapHeight = min(expanded.bottom, other.rect.bottom) -
                        max(expanded.top, other.rect.top)
                    result += 5000f + max(0f, overlapWidth) * max(0f, overlapHeight) * 100f
                }
            }
            if (candidate.above != labels[index].preferAbove) result += 0.25f
            return result
        }

        // Start with the preferred side, then repeatedly optimize every label against
        // all 13 others. Blue and orange labels use exactly the same two-sided logic.
        val selected = labels.map { makeCandidate(it, it.preferAbove) }.toMutableList()
        repeat(6) {
            labels.indices.forEach { index ->
                val above = makeCandidate(labels[index], true)
                val below = makeCandidate(labels[index], false)
                val aboveScore = score(index, above, selected)
                val belowScore = score(index, below, selected)
                selected[index] = if (aboveScore < belowScore) above else below
            }
        }

        labels.forEachIndexed { index, label ->
            textPaint.color = label.color
            canvas.drawText(label.text, label.point.x, selected[index].baseline, textPaint)
        }
    }

    fun empty(widthPx: Int, heightPx: Int): Bitmap =
        Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
}
