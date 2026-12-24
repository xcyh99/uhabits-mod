package org.isoron.uhabits.longlight

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

class ColorPickerView(
    context: Context,
    initialColor: Int,
    private val onColorChanged: (Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hsv = FloatArray(3)
    private val square = RectF()
    private val hueBar = RectF()
    private var sat = 0.82f
    private var value = 0.34f
    private var hue = 218f
    private val density = resources.displayMetrics.density

    init {
        Color.colorToHSV(initialColor, hsv)
        hue = hsv[0]
        sat = hsv[1]
        value = hsv[2]
        isFocusable = true
        contentDescription = "颜色选择图谱，拖动圆点选择颜色"
    }

    fun selectedColor(): Int = Color.HSVToColor(floatArrayOf(hue, sat, value))

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val desiredH = (190f * density).toInt()
        setMeasuredDimension(w, resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 2f * density
        val barW = 22f * density
        val gap = 12f * density
        square.set(pad, pad, width - barW - gap - pad, height - pad)
        hueBar.set(square.right + gap, pad, width - pad, height - pad)

        paint.shader = LinearGradient(square.left, square.top, square.right, square.top,
            Color.WHITE, Color.HSVToColor(floatArrayOf(hue, 1f, 1f)), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(square, 8f * density, 8f * density, paint)
        paint.shader = LinearGradient(square.left, square.top, square.left, square.bottom,
            0x00000000, Color.BLACK, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(square, 8f * density, 8f * density, paint)
        paint.shader = null

        paint.shader = LinearGradient(0f, hueBar.top, 0f, hueBar.bottom,
            intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED),
            null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(hueBar, 7f * density, 7f * density, paint)
        paint.shader = null

        val cx = square.left + sat * square.width()
        val cy = square.top + (1f - value) * square.height()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 9f * density, paint)
        paint.strokeWidth = 1.5f * density
        paint.color = Color.BLACK
        canvas.drawCircle(cx, cy, 11f * density, paint)

        val hy = hueBar.top + (hue / 360f) * hueBar.height()
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawRoundRect(hueBar.left - 3f * density, hy - 3f * density,
            hueBar.right + 3f * density, hy + 3f * density, 4f * density, 4f * density, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * density
        paint.color = Color.BLACK
        canvas.drawRoundRect(hueBar.left - 3f * density, hy - 3f * density,
            hueBar.right + 3f * density, hy + 3f * density, 4f * density, 4f * density, paint)
        paint.style = Paint.Style.FILL
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (event.x >= hueBar.left - 8f * density) {
                    hue = ((event.y - hueBar.top) / max(1f, hueBar.height()) * 360f).coerceIn(0f, 360f)
                } else {
                    sat = ((event.x - square.left) / max(1f, square.width())).coerceIn(0f, 1f)
                    value = (1f - (event.y - square.top) / max(1f, square.height())).coerceIn(0f, 1f)
                }
                invalidate()
                onColorChanged(selectedColor())
                return true
            }
            MotionEvent.ACTION_UP -> {
                performClick()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
