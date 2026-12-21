package cn.xcyh.wubi98

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.google.mlkit.vision.digitalink.recognition.Ink

class InkCanvasView(context: Context) : View(context) {
    private val strokes = mutableListOf<MutableList<Ink.Point>>()
    private val paths = mutableListOf<Path>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(35, 45, 60)
        style = Paint.Style.STROKE
        strokeWidth = 9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    init { setBackgroundColor(Color.WHITE); isFocusable = true }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paths.forEach { canvas.drawPath(it, paint) }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val points = mutableListOf<Ink.Point>()
                points.add(Ink.Point.create(event.x, event.y, event.eventTime))
                strokes.add(points)
                paths.add(Path().apply { moveTo(event.x, event.y) })
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val index = strokes.lastIndex
                if (index >= 0) {
                    for (h in 0 until event.historySize) {
                        val x = event.getHistoricalX(h)
                        val y = event.getHistoricalY(h)
                        strokes[index].add(Ink.Point.create(x, y, event.getHistoricalEventTime(h)))
                        paths.last().lineTo(x, y)
                    }
                    strokes[index].add(Ink.Point.create(event.x, event.y, event.eventTime))
                    paths.last().lineTo(event.x, event.y)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }
    fun clearInk() { strokes.clear(); paths.clear(); invalidate() }
    fun toInk(): Ink {
        val builder = Ink.builder()
        strokes.filter { it.isNotEmpty() }.forEach { points ->
            val strokeBuilder = Ink.Stroke.builder()
            points.forEach { strokeBuilder.addPoint(it) }
            builder.addStroke(strokeBuilder.build())
        }
        return builder.build()
    }
    fun hasInk(): Boolean = strokes.any { it.isNotEmpty() }
}
