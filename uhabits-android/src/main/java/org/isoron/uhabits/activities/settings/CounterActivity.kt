package org.isoron.uhabits.activities.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast
import kotlin.math.min

/** A tactile, full-screen counter inspired by the user's supplied mechanical-counter references. */
class CounterActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("click_counter_v1", Context.MODE_PRIVATE) }
    private var counterView: CounterView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        counterView = CounterView(this)
        setContentView(counterView)
    }

    private fun editTitle() {
        val input = EditText(this).apply {
            setSingleLine(true)
            setText(prefs.getString("title", "计数器"))
            selectAll()
        }
        AlertDialog.Builder(this)
            .setTitle("修改标题")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                prefs.edit().putString("title", input.text.toString().trim().ifBlank { "计数器" }).apply()
                counterView?.invalidate()
            }.show()
    }

    private fun changeTheme() {
        val next = (prefs.getInt("theme", 0) + 1) % 4
        prefs.edit().putInt("theme", next).apply()
        counterView?.invalidate()
        updateSystemBars()
    }

    private fun updateSystemBars() {
        val colors = intArrayOf(Color.rgb(48, 0, 83), Color.rgb(0, 65, 43), Color.rgb(0, 48, 86), Color.rgb(91, 24, 24))
        val color = colors[prefs.getInt("theme", 0).coerceIn(0, 3)]
        window.statusBarColor = color
        window.navigationBarColor = color
    }

    private fun vibrateAtLimit() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
            else vibrator.vibrate(180)
        }
    }

    private fun increment() {
        val count = prefs.getInt("count", 0).coerceIn(0, 1000)
        if (count >= 1000) return
        val next = count + 1
        prefs.edit().putInt("count", next).apply()
        counterView?.invalidate()
        if (next == 1000) {
            Toast.makeText(this, "已达到计数上限 1000", Toast.LENGTH_LONG).show()
            vibrateAtLimit()
        }
    }

    private fun decrement() {
        val count = prefs.getInt("count", 0).coerceAtLeast(0)
        if (count > 0) prefs.edit().putInt("count", count - 1).apply()
        counterView?.invalidate()
    }

    private fun reset() {
        AlertDialog.Builder(this)
            .setTitle("清零")
            .setMessage("确定将当前计数清零吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("清零") { _, _ ->
                prefs.edit().putInt("count", 0).apply()
                counterView?.invalidate()
            }.show()
    }

    private inner class CounterView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var pressed = false
        private val themes = arrayOf(
            intArrayOf(Color.rgb(55, 0, 105), Color.rgb(132, 0, 210), Color.rgb(35, 0, 78)),
            intArrayOf(Color.rgb(0, 65, 43), Color.rgb(0, 180, 70), Color.rgb(0, 52, 34)),
            intArrayOf(Color.rgb(0, 48, 86), Color.rgb(0, 145, 220), Color.rgb(0, 34, 67)),
            intArrayOf(Color.rgb(91, 24, 24), Color.rgb(210, 65, 40), Color.rgb(70, 12, 18))
        )

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // Keep the original 740:1920 design canvas proportional. Independent X/Y
            // scaling distorted every circular button into an oval on most phone screens.
            val scale = min(width / 740f, height / 1920f)
            val offsetX = (width - 740f * scale) / 2f
            val offsetY = (height - 1920f * scale) / 2f
            canvas.save()
            canvas.translate(offsetX, offsetY)
            canvas.scale(scale, scale)
            val theme = themes[prefs.getInt("theme", 0).coerceIn(0, 3)]
            drawBackground(canvas, theme)
            drawTitle(canvas)
            drawTopControls(canvas)
            drawNumberPanel(canvas)
            drawLimit(canvas)
            drawMainButton(canvas, theme)
            drawBottomControls(canvas, theme)
            canvas.restore()
        }

        private fun fill(canvas: Canvas, color: Int) {
            p.shader = null; p.style = Paint.Style.FILL; p.color = color
            canvas.drawRect(0f, 0f, 740f, 1920f, p)
        }

        private fun drawBackground(canvas: Canvas, theme: IntArray) {
            p.shader = LinearGradient(0f, 0f, 0f, 1920f, intArrayOf(theme[0], theme[1], theme[2]), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, 740f, 1920f, p)
            p.shader = null
            p.color = Color.argb(42, 0, 0, 0); p.strokeWidth = 3f
            for (y in 76..1910 step 9) canvas.drawLine(0f, y.toFloat(), 740f, y.toFloat(), p)
            p.color = Color.argb(25, 255, 255, 255); p.strokeWidth = 1.5f
            for (y in 80..1910 step 9) canvas.drawLine(0f, y.toFloat(), 740f, y.toFloat(), p)
            p.shader = null
        }

        private fun rounded(canvas: Canvas, rect: RectF, radius: Float, colors: IntArray, stroke: Int = Color.TRANSPARENT, strokeWidth: Float = 0f) {
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(rect.left, rect.top, rect.left, rect.bottom, colors, null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, radius, radius, p)
            p.shader = null
            if (strokeWidth > 0f) {
                p.style = Paint.Style.STROKE; p.strokeWidth = strokeWidth; p.color = stroke
                canvas.drawRoundRect(rect, radius, radius, p)
            }
            p.style = Paint.Style.FILL
        }

        private fun text(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, center: Boolean = true) {
            p.shader = null; p.color = color; p.textSize = size
            p.typeface = if (bold) android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD) else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
            canvas.drawText(value, x, y, p)
        }

        private fun drawTitle(canvas: Canvas) {
            rounded(canvas, RectF(14f, 82f, 726f, 180f), 9f, intArrayOf(Color.rgb(35, 35, 35), Color.rgb(5, 5, 5), Color.rgb(28, 28, 28)), Color.rgb(95, 95, 95), 3f)
            text(canvas, prefs.getString("title", "计数器") ?: "计数器", 370f, 150f, 48f, Color.LTGRAY, true)
        }

        private fun drawSmallButton(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, symbol: String, active: Boolean = false) {
            p.shader = null; p.setShadowLayer(5f, 0f, 4f, Color.BLACK); p.color = Color.rgb(25, 25, 25)
            canvas.drawCircle(cx, cy, radius + 5f, p); p.clearShadowLayer()
            p.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, intArrayOf(Color.WHITE, Color.rgb(105, 105, 105), Color.rgb(20, 20, 20)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius + 3f, p); p.shader = null
            p.shader = RadialGradient(cx - radius * .35f, cy - radius * .48f, radius * 1.7f,
                intArrayOf(if (active) color else Color.WHITE, color, Color.rgb(65, 35, 15)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius - 2f, p); p.shader = null
            text(canvas, symbol, cx, cy + radius * .32f, radius * 1.05f, Color.WHITE, true)
        }

        private fun drawTopControls(canvas: Canvas) {
            drawSmallButton(canvas, 118f, 243f, 27f, Color.rgb(255, 164, 35), "−")
            drawSmallButton(canvas, 370f, 230f, 45f, Color.rgb(220, 20, 25), "●")
            drawSmallButton(canvas, 620f, 243f, 27f, Color.rgb(255, 145, 25), "×")
        }

        private fun drawNumberPanel(canvas: Canvas) {
            rounded(canvas, RectF(22f, 285f, 718f, 560f), 54f, intArrayOf(Color.rgb(90, 90, 90), Color.rgb(20, 20, 20), Color.rgb(90, 90, 90)), Color.rgb(180, 180, 180), 4f)
            rounded(canvas, RectF(40f, 307f, 700f, 538f), 42f, intArrayOf(Color.rgb(255, 255, 177), Color.rgb(210, 205, 95), Color.rgb(244, 235, 145)), Color.rgb(70, 70, 45), 3f)
            val count = prefs.getInt("count", 0).coerceIn(0, 1000)
            val digits = count.toString().padStart(4, '0')
            p.shader = null; p.color = Color.rgb(0, 82, 53); p.textSize = 194f
            p.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD)
            p.textAlign = Paint.Align.CENTER
            val widths = floatArrayOf(130f, 270f, 430f, 570f)
            digits.forEachIndexed { index, ch ->
                p.setShadowLayer(3f, 2f, 4f, Color.rgb(0, 35, 24))
                canvas.drawText(ch.toString(), widths[index], 492f, p)
                p.clearShadowLayer()
            }
        }

        private fun drawLimit(canvas: Canvas) {
            rounded(canvas, RectF(296f, 575f, 444f, 632f), 8f, intArrayOf(Color.argb(100, 40, 40, 40), Color.argb(70, 15, 15, 15)), Color.argb(90, 230, 230, 230), 2f)
            text(canvas, "⌖  1000", 370f, 614f, 27f, Color.LTGRAY)
        }

        private fun drawMainButton(canvas: Canvas, theme: IntArray) {
            val cx = 370f; val cy = 930f; val r = 270f
            p.shader = null; p.setShadowLayer(15f, 0f, 14f, Color.BLACK); p.color = Color.rgb(8, 8, 12)
            canvas.drawCircle(cx, cy, r + 9f, p); p.clearShadowLayer()
            p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, intArrayOf(Color.WHITE, Color.rgb(100, 110, 125), Color.rgb(15, 20, 35), Color.rgb(215, 220, 230)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, p); p.shader = null
            canvas.drawCircle(cx, cy, r - 13f, p.apply { color = Color.rgb(10, 12, 20) })
            val buttonColors = if (pressed) intArrayOf(Color.rgb(15, 15, 15), theme[0], theme[2]) else intArrayOf(
                Color.rgb(min(255, Color.red(theme[1]) + 70), min(255, Color.green(theme[1]) + 70), min(255, Color.blue(theme[1]) + 70)),
                theme[1], theme[0]
            )
            p.shader = RadialGradient(cx - 85f, cy - 115f, r * 1.5f, buttonColors, floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r - 20f, p); p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.color = Color.argb(160, 255, 255, 255)
            canvas.drawCircle(cx, cy, r - 24f, p); p.style = Paint.Style.FILL
            // Use a circular specular highlight. An oval highlight made the round
            // button look like an elliptical button even though its body was circular.
            p.shader = RadialGradient(cx - 82f, cy - 132f, 128f,
                intArrayOf(Color.argb(if (pressed) 42 else 92, 255, 255, 255), Color.argb(0, 255, 255, 255)),
                null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx - 82f, cy - 132f, 128f, p)
            p.shader = null
        }

        private fun drawBottomControls(canvas: Canvas, theme: IntArray) {
            drawSmallButton(canvas, 148f, 1350f, 45f, Color.rgb(20, 20, 20), "")
            drawSmallButton(canvas, 296f, 1350f, 45f, theme[1], "")
            drawSmallButton(canvas, 444f, 1350f, 45f, Color.rgb(20, 20, 20), "▯")
            drawSmallButton(canvas, 592f, 1350f, 45f, Color.rgb(20, 20, 20), "♧")
        }

        private fun insideCircle(x: Float, y: Float, cx: Float, cy: Float, radius: Float): Boolean {
            val dx = x - cx
            val dy = y - cy
            return dx * dx + dy * dy <= radius * radius
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val scale = min(width / 740f, height / 1920f)
            val offsetX = (width - 740f * scale) / 2f
            val offsetY = (height - 1920f * scale) / 2f
            val x = (event.x - offsetX) / scale
            val y = (event.y - offsetY) / scale
            val onMainButton = insideCircle(x, y, 370f, 930f, 250f)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressed = onMainButton
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nextPressed = onMainButton
                    if (pressed != nextPressed) {
                        pressed = nextPressed
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val wasPressed = pressed
                    pressed = false
                    invalidate()
                    if (wasPressed && onMainButton) increment()
                    else if (insideCircle(x, y, 118f, 243f, 32f)) decrement()
                    else if (insideCircle(x, y, 370f, 230f, 49f)) reset()
                    else if (insideCircle(x, y, 296f, 1350f, 49f)) changeTheme()
                    else if (x in 30f..710f && y in 85f..180f) editTitle()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    pressed = false
                    invalidate()
                    return true
                }
            }
            return true
        }
    }
}
