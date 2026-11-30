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

        // Use the measured centers of the seven forecast columns when supplied.
        // This makes the weekday, icon, high/low values, and both curve nodes share
        // the exact same horizontal coordinates, including any pixel-rounding effects.
        require(columnCentersPx == null || (
            columnCentersPx.size == 7 &&
                columnCentersPx.all { it >= 0f && it <= width.toFloat() }
            )
        ) { "Weather chart requires seven measured column centers within its width" }
        val columnCenters = columnCentersPx ?: List(7) { index ->
            width * (index + 0.5f) / 7f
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
        selectedIndex?.takeIf { it in 0..6 }?.let { index ->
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

        // Exact segment/rectangle vertical-range test. Since each curve's x
        // coordinates increase monotonically, its y range over the intersecting
        // x interval is sufficient to detect a crossing without coarse sampling.
        fun lineCrossesLabel(points: List<PointF>, rect: RectF): Boolean {
            val top = rect.top - collisionPadding - strokeWidth / 2f
            val bottom = rect.bottom + collisionPadding + strokeWidth / 2f
            val left = rect.left - collisionPadding
            val right = rect.right + collisionPadding
            for (segment in 0 until points.lastIndex) {
                val a = points[segment]
                val b = points[segment + 1]
                val x1 = max(left, a.x)
                val x2 = min(right, b.x)
                if (x1 > x2 || b.x == a.x) continue
                val t1 = (x1 - a.x) / (b.x - a.x)
                val t2 = (x2 - a.x) / (b.x - a.x)
                val y1 = a.y + (b.y - a.y) * t1
                val y2 = a.y + (b.y - a.y) * t2
                val lineTop = min(y1, y2) - strokeWidth / 2f
                val lineBottom = max(y1, y2) + strokeWidth / 2f
                if (lineBottom >= top && lineTop <= bottom) return true
            }
            return false
        }

        // Build both possible positions for every label first. The final choice
        // is made globally, not greedily, so an early orange label cannot reserve
        // a bad position that forces a later blue label into a collision.
        val candidates = labels.map { label ->
            listOf(makeCandidate(label, true), makeCandidate(label, false))
        }

        val unaryCosts = candidates.mapIndexed { index, pair ->
            pair.map { candidate ->
                val rect = candidate.rect
                val overflow = max(0f, -rect.left) + max(0f, rect.right - width) +
                    max(0f, -rect.top) + max(0f, rect.bottom - height)
                var cost = overflow * 1000f
                if (lineCrossesLabel(highPoints, rect)) cost += 10000f
                if (lineCrossesLabel(lowPoints, rect)) cost += 10000f
                if (candidate.above != labels[index].preferAbove) cost += 0.2f
                cost
            }
        }

        val pairCosts = Array(labels.size) { Array(labels.size) { Array(2) { FloatArray(2) } } }
        for (i in labels.indices) {
            for (j in i + 1 until labels.size) {
                for (sideI in 0..1) {
                    for (sideJ in 0..1) {
                        val a = candidates[i][sideI].rect
                        val b = candidates[j][sideJ].rect
                        val expandedA = RectF(
                            a.left - collisionPadding,
                            a.top - collisionPadding,
                            a.right + collisionPadding,
                            a.bottom + collisionPadding
                        )
                        if (RectF.intersects(expandedA, b)) {
                            val overlapWidth = min(expandedA.right, b.right) -
                                max(expandedA.left, b.left)
                            val overlapHeight = min(expandedA.bottom, b.bottom) -
                                max(expandedA.top, b.top)
                            pairCosts[i][j][sideI][sideJ] =
                                5000f + max(0f, overlapWidth) * max(0f, overlapHeight) * 100f
                        }
                    }
                }
            }
        }

        // There are only 14 labels, so evaluating all 2^14 side assignments is
        // inexpensive and guarantees the lowest-cost overall arrangement.
        var bestMask = 0
        var bestCost = Float.POSITIVE_INFINITY
        val combinations = 1 shl labels.size
        for (mask in 0 until combinations) {
            var cost = 0f
            for (i in labels.indices) {
                val sideI = (mask shr i) and 1
                cost += unaryCosts[i][sideI]
                for (j in i + 1 until labels.size) {
                    val sideJ = (mask shr j) and 1
                    cost += pairCosts[i][j][sideI][sideJ]
                }
                if (cost >= bestCost) break
            }
            if (cost < bestCost) {
                bestCost = cost
                bestMask = mask
            }
        }

        labels.forEachIndexed { index, label ->
            val side = (bestMask shr index) and 1
            textPaint.color = label.color
            canvas.drawText(label.text, label.point.x, candidates[index][side].baseline, textPaint)
        }
    }

    fun empty(widthPx: Int, heightPx: Int): Bitmap =
        Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
}
