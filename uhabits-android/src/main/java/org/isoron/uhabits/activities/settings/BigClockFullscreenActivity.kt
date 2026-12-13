package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Live, Giant Stopwatch-inspired full-screen presentation.
 * The selected mode/group is read from the same preferences as BigClockActivity.
 */
class BigClockFullscreenActivity : AppCompatActivity() {

    private val state by lazy { getSharedPreferences("big_clock_state", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private var mode = "clock"
    private var group = 0
    private lateinit var firstDigits: DigitTextView
    private lateinit var secondDigits: DigitTextView
    private lateinit var seconds: DigitTextView
    private lateinit var pauseButton: TextView
    private lateinit var resetButton: TextView
    private lateinit var root: LinearLayout

    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 200L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )

        mode = intent.getStringExtra(EXTRA_MODE)?.takeIf { it in setOf("clock", "up", "down") } ?: "clock"
        group = intent.getIntExtra(EXTRA_GROUP, 0).coerceIn(0, 2)
        buildLayout()
        render()
    }

    private fun buildLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(0, 0, 0, 0)
        }

        firstDigits = digitRow().apply { rowCenterOffsetFraction = -0.25f; rowHeightFraction = 0.5f }
        secondDigits = digitRow().apply { rowCenterOffsetFraction = 0.25f; rowHeightFraction = 0.5f }
        val digitArea = FrameLayout(this).apply {
            clipChildren = true
            clipToPadding = true
            addView(firstDigits, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            addView(secondDigits, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }
        root.addView(digitArea, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(2), 0, dp(2), 0)
        }
        seconds = DigitTextView().apply {
            text = "00"
            textSize = 17f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFE0E0E0.toInt())
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            maxLines = 1
        }
        bottom.addView(seconds, LinearLayout.LayoutParams(0, dp(52), 1f))

        pauseButton = bottomButton("暂停") { toggleRunning() }
        resetButton = bottomButton("重置") { resetTimer() }
        bottom.addView(pauseButton, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        bottom.addView(resetButton, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        bottom.addView(bottomButton("设置") {
            startActivity(Intent(this, BigClockFullscreenSettingsActivity::class.java))
        }, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        bottom.addView(bottomButton("退出") { finish() }, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        root.addView(bottom, LinearLayout.LayoutParams(-1, dp(56)))
        setContentView(root)

        // Apply the user's exact font sizes and colors. No automatic fitting or safety clamp.
        applyDigitStyle(firstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(secondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
        applyThirdStyle()
    }

    private inner class DigitTextView : TextView(this@BigClockFullscreenActivity) {
        var displayMode: Int = 0
        var rowCenterOffsetFraction: Float = 0f
        var verticalOffsetPx: Float = 0f
        var rowHeightFraction: Float = 0.5f
        var outlineEnabled: Boolean = false
        var outlineColor: Int = Color.WHITE
        var outlineWidthPx: Float = 0f

        override fun onDraw(canvas: android.graphics.Canvas) {
            val value = text?.toString().orEmpty()
            if (value.isEmpty() || width <= 0 || height <= 0) return

            val centerX = (paddingLeft + width - paddingRight) / 2f
            val clipCenterY = height / 2f + height * rowCenterOffsetFraction
            val rowHeight = (height * rowHeightFraction).coerceAtLeast(1f)
            val centerY = clipCenterY + verticalOffsetPx
            val availableWidth = (width - paddingLeft - paddingRight).toFloat().coerceAtLeast(1f)
            val availableHeight = (rowHeight - paddingTop - paddingBottom).coerceAtLeast(1f)

            // Do not rely on TextView.onDraw() to prepare its internal Paint.
            // This view draws the glyphs itself, so explicitly copy the visible text
            // properties; otherwise some Android builds can leave the custom canvas
            // paint with an unset/stale color or size and render every digit invisible.
            val fillPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = this@DigitTextView.textSize
                typeface = this@DigitTextView.typeface
                color = this@DigitTextView.currentTextColor
                textScaleX = this@DigitTextView.textScaleX
                textAlign = android.graphics.Paint.Align.CENTER
                style = android.graphics.Paint.Style.FILL
                isAntiAlias = true
            }
            val bounds = android.graphics.Rect()
            fillPaint.getTextBounds(value, 0, value.length, bounds)
            val textWidth = fillPaint.measureText(value).coerceAtLeast(1f)
            val textHeight = bounds.height().toFloat().coerceAtLeast(1f)

            val sx = availableWidth / textWidth
            val sy = availableHeight / textHeight
            val scaleX: Float
            val scaleY: Float
            when (displayMode) {
                1 -> { // 拉伸铺满：横纵分别缩放
                    scaleX = sx
                    scaleY = sy
                }
                2 -> { // 完全适应：保持比例，完整显示
                    val scale = minOf(sx, sy)
                    scaleX = scale
                    scaleY = scale
                }
                3 -> { // 居中剪裁：保持比例，填满后裁掉边缘
                    val scale = maxOf(sx, sy)
                    scaleX = scale
                    scaleY = scale
                }
                else -> { // 原始尺寸：不缩放
                    scaleX = 1f
                    scaleY = 1f
                }
            }

            val save = canvas.save()
            canvas.clipRect(
                paddingLeft.toFloat(),
                (clipCenterY - rowHeight / 2f).coerceAtLeast(0f),
                (width - paddingRight).toFloat(),
                (clipCenterY + rowHeight / 2f).coerceAtMost(height.toFloat())
            )
            canvas.scale(scaleX, scaleY, centerX, centerY)
            val baseline = centerY - (bounds.top + bounds.bottom) / 2f

            if (outlineEnabled && outlineWidthPx > 0f) {
                val alpha = Color.alpha(outlineColor) * Color.alpha(fillPaint.color) / 255
                val effectiveOutlineColor = Color.argb(
                    alpha,
                    Color.red(outlineColor),
                    Color.green(outlineColor),
                    Color.blue(outlineColor)
                )
                val strokePaint = android.graphics.Paint(fillPaint).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeJoin = android.graphics.Paint.Join.ROUND
                    strokeCap = android.graphics.Paint.Cap.ROUND
                    strokeWidth = outlineWidthPx
                    color = effectiveOutlineColor
                }
                canvas.drawText(value, centerX, baseline, strokePaint)
            }
            canvas.drawText(value, centerX, baseline, fillPaint)
            canvas.restoreToCount(save)
        }
    }

    private fun digitRow() = DigitTextView().apply {
        text = "00"
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        setSingleLine(true)
        setTextColor(0xFFBDBDBD.toInt())
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        setPadding(0, 0, 0, 0)
    }

    private fun applyDigitStyle(view: DigitTextView, sizeKey: String, colorKey: String) {
        val configuredSp = state.getInt(sizeKey, 220).coerceAtLeast(1)
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, configuredSp.toFloat())
        val baseColor = state.getInt(colorKey, 0xFFBDBDBD.toInt())
        val opacityKey = if (sizeKey == KEY_FIRST_SIZE) KEY_FIRST_OPACITY else KEY_SECOND_OPACITY
        val opacity = state.getInt(opacityKey, 100).coerceIn(0, 100)
        val alpha = opacity * 255 / 100
        view.setTextColor(Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))

        val firstRow = sizeKey == KEY_FIRST_SIZE
        val familyKey = if (firstRow) KEY_FIRST_FONT_FAMILY else KEY_SECOND_FONT_FAMILY
        val weightKey = if (firstRow) KEY_FIRST_FONT_WEIGHT else KEY_SECOND_FONT_WEIGHT
        val weightModeKey = if (firstRow) KEY_FIRST_WEIGHT_MODE else KEY_SECOND_WEIGHT_MODE
        applyTypeface(view, familyKey, weightKey, weightModeKey, 700)

        view.displayMode = state.getInt(
            if (firstRow) KEY_FIRST_DISPLAY_MODE else KEY_SECOND_DISPLAY_MODE, 0
        ).coerceIn(0, 3)
        view.verticalOffsetPx = state.getInt(
            if (firstRow) KEY_FIRST_OFFSET else KEY_SECOND_OFFSET, 0
        ).toFloat() * resources.displayMetrics.density
        view.outlineEnabled = state.getBoolean(
            if (firstRow) KEY_FIRST_OUTLINE_ENABLED else KEY_SECOND_OUTLINE_ENABLED, false
        )
        view.outlineColor = state.getInt(
            if (firstRow) KEY_FIRST_OUTLINE_COLOR else KEY_SECOND_OUTLINE_COLOR, Color.WHITE
        )
        view.outlineWidthPx = state.getInt(
            if (firstRow) KEY_FIRST_OUTLINE_WIDTH else KEY_SECOND_OUTLINE_WIDTH, 2
        ).coerceIn(0, 20) * resources.displayMetrics.density
        view.invalidate()
    }

    private fun applyThirdStyle() {
        seconds.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            state.getInt(KEY_THIRD_SIZE, 17).coerceIn(10, 100).toFloat()
        )
        val baseColor = state.getInt(KEY_THIRD_COLOR, 0xFFE0E0E0.toInt())
        val opacity = state.getInt(KEY_THIRD_OPACITY, 100).coerceIn(0, 100)
        val alpha = opacity * 255 / 100
        seconds.setTextColor(Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))
        applyTypeface(seconds, KEY_THIRD_FONT_FAMILY, KEY_THIRD_FONT_WEIGHT, KEY_THIRD_WEIGHT_MODE, 400)
        seconds.displayMode = state.getInt(KEY_THIRD_DISPLAY_MODE, 0).coerceIn(0, 3)
        seconds.rowHeightFraction = 1f
        seconds.outlineEnabled = state.getBoolean(KEY_THIRD_OUTLINE_ENABLED, false)
        seconds.outlineColor = state.getInt(KEY_THIRD_OUTLINE_COLOR, Color.WHITE)
        seconds.outlineWidthPx = state.getInt(KEY_THIRD_OUTLINE_WIDTH, 2).coerceIn(0, 20) * resources.displayMetrics.density
        seconds.invalidate()
    }

    private fun applyTypeface(
        view: TextView,
        familyKey: String,
        weightKey: String,
        modeKey: String,
        defaultWeight: Int
    ) {
        val family = state.getString(familyKey, "sans-serif-condensed") ?: "sans-serif-condensed"
        val mode = state.getInt(modeKey, 1).coerceIn(0, 1)
        view.typeface = if (mode == 0) {
            // 原生字重：使用字体家族的常规原生字形，不额外请求加粗。
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                Typeface.create(Typeface.create(family, Typeface.NORMAL), 400, false)
            } else {
                Typeface.create(family, Typeface.NORMAL)
            }
        } else {
            // 统一字重：请求同一数值；系统按字体实际提供的字重选择最接近的原生字形。
            val weight = state.getInt(weightKey, defaultWeight).coerceIn(100, 900)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                Typeface.create(Typeface.create(family, Typeface.NORMAL), weight, false)
            } else {
                Typeface.create(family, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }
    private fun bottomButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 17f
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(Color.BLACK)
            setStroke(dp(1), Color.WHITE)
            cornerRadius = dp(24).toFloat()
        }
        setOnClickListener { action() }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun key(field: String) = "${mode}_${field}_${group + 1}"

    private fun elapsed(): Long {
        val base = state.getLong(key("base"), 0L)
        val extra = if (state.getBoolean(key("running"), false))
            (SystemClock.elapsedRealtime() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0L) else 0L
        return (base + extra).coerceAtLeast(0L)
    }

    private fun remaining(): Long {
        val base = state.getLong(key("base"), state.getLong(key("duration"), 0L))
        val extra = if (state.getBoolean(key("running"), false))
            (SystemClock.elapsedRealtime() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0L) else 0L
        return (base - extra).coerceAtLeast(0L)
    }

    private fun startAnchorForTimePoint(field: String): Long {
        val timestamp = state.getLong(key(field), 0L)
        val delay = if (field == "start_at") (timestamp - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
        return SystemClock.elapsedRealtime() + delay
    }

    private fun calculateFromTimePoint(field: String): Long {
        val timestamp = state.getLong(key(field), 0L)
        if (timestamp <= 0L) return 0L
        val difference = if (field == "start_at") System.currentTimeMillis() - timestamp
            else timestamp - System.currentTimeMillis()
        return difference.coerceIn(0L, 999L * 60L * 60L * 1000L)
    }

    private fun toggleRunning() {
        val running = state.getBoolean(key("running"), false)
        if (running) {
            val current = if (mode == "up") elapsed() else remaining()
            state.edit().putLong(key("base"), current).putBoolean(key("running"), false).apply()
        } else if (mode == "up") {
            var startAt = state.getLong(key("start_at"), 0L)
            if (startAt <= 0L) {
                startAt = System.currentTimeMillis()
                state.edit().putLong(key("start_at"), startAt).putLong(key("base"), 0L).apply()
            }
            val base = state.getLong(key("base"), 0L)
            val resetZero = state.getBoolean(key("reset_zero"), false)
            val resumedBase = if (resetZero) 0L else if (base == 0L) calculateFromTimePoint("start_at") else base
            state.edit().putLong(key("base"), resumedBase)
                .putLong(key("anchor"), if (resetZero) SystemClock.elapsedRealtime() else startAnchorForTimePoint("start_at"))
                .putBoolean(key("reset_zero"), false)
                .putBoolean(key("running"), true).apply()
        } else {
            var targetAt = state.getLong(key("target_at"), 0L)
            if (targetAt <= 0L) {
                // Match the detail page: a saved duration can recreate a target
                // when the absolute target was cleared by legacy state or migration.
                val savedDuration = state.getLong(key("base"), state.getLong(key("duration"), 0L))
                if (savedDuration > 0L) {
                    targetAt = System.currentTimeMillis() + savedDuration
                    state.edit().putLong(key("target_at"), targetAt).apply()
                } else {
                    Toast.makeText(this, "请先设置倒计时时长或目标时间", Toast.LENGTH_SHORT).show()
                    return
                }
            }
            val savedBase = state.getLong(key("base"), state.getLong(key("duration"), 0L))
            val base = if (savedBase > 0L) savedBase else calculateFromTimePoint("target_at")
            if (base <= 0L) {
                Toast.makeText(this, "目标时间已到，请重新设置或校准", Toast.LENGTH_SHORT).show()
                return
            }
            state.edit().putLong(key("base"), base)
                .putLong(key("anchor"), SystemClock.elapsedRealtime())
                .putBoolean(key("running"), true).apply()
        }
        syncTimer()
    }

    private fun resetTimer() {
        if (mode == "up") {
            // Reset elapsed display to zero while preserving the original start_at.
            state.edit().putLong(key("base"), 0L)
                .putLong(key("anchor"), SystemClock.elapsedRealtime())
                .putBoolean(key("reset_zero"), true)
                .putBoolean(key("running"), false).apply()
        } else if (mode == "down") {
            // Restore the original configured duration; keep target_at for Calibrate.
            val originalDuration = state.getLong(key("duration"), state.getLong(key("base"), 0L))
            state.edit().putLong(key("base"), originalDuration)
                .putLong(key("anchor"), SystemClock.elapsedRealtime())
                .putBoolean(key("running"), false).apply()
        }
        syncTimer()
    }

    private fun syncTimer() {
        BigClockWidgetProvider.updateAll(this)
        render()
    }

    private fun render() {
        val first: String
        val second: String
        val third: String?
        when (mode) {
            "clock" -> {
                val zone = state.getString("clock_city_zone_${group + 1}", TimeZone.getDefault().id)
                    ?: TimeZone.getDefault().id
                val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).apply {
                    timeZone = TimeZone.getTimeZone(zone)
                }
                val parts = formatter.format(Date()).split(":")
                first = parts.getOrElse(0) { "00" }
                second = parts.getOrElse(1) { "00" }
                third = parts.getOrNull(2)
                pauseButton.visibility = View.GONE
                resetButton.visibility = View.GONE
            }
            "up" -> {
                val totalSeconds = elapsed() / 1000L
                if (totalSeconds >= 3600L) {
                    first = String.format(Locale.getDefault(), "%02d", totalSeconds / 3600L)
                    second = String.format(Locale.getDefault(), "%02d", (totalSeconds % 3600L) / 60L)
                    third = String.format(Locale.getDefault(), "%02d", totalSeconds % 60L)
                } else {
                    first = String.format(Locale.getDefault(), "%02d", totalSeconds / 60L)
                    second = String.format(Locale.getDefault(), "%02d", totalSeconds % 60L)
                    third = null
                }
                pauseButton.visibility = View.VISIBLE
                resetButton.visibility = View.VISIBLE
                pauseButton.text = if (state.getBoolean(key("running"), false)) "暂停" else "继续"
            }
            else -> {
                val ms = remaining()
                val totalSeconds = ms / 1000L
                first = String.format(Locale.getDefault(), "%02d", totalSeconds / 3600L)
                second = String.format(Locale.getDefault(), "%02d", (totalSeconds % 3600L) / 60L)
                third = String.format(Locale.getDefault(), "%02d", totalSeconds % 60L)
                pauseButton.visibility = View.VISIBLE
                resetButton.visibility = View.VISIBLE
                pauseButton.text = if (state.getBoolean(key("running"), false)) "暂停" else "继续"
                if (state.getBoolean(key("running"), false) && ms <= 0L) {
                    state.edit().putBoolean(key("running"), false).putLong(key("base"), 0L).apply()
                    pauseButton.text = "继续"
                    Toast.makeText(this, "倒计时结束", Toast.LENGTH_SHORT).show()
                    BigClockWidgetProvider.updateAll(this)
                }
            }
        }
        val parts = listOf(first, second, third)
        fun selectedPart(segmentKey: String, defaultIndex: Int): String =
            parts.getOrNull(state.getInt(segmentKey, defaultIndex).coerceIn(0, 2)).orEmpty()
        firstDigits.text = selectedPart(KEY_FIRST_SEGMENT, 0)
        secondDigits.text = selectedPart(KEY_SECOND_SEGMENT, 1)
        seconds.text = selectedPart(KEY_THIRD_SEGMENT, 2)
        seconds.visibility = if (seconds.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        applyDigitStyle(firstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(secondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
        applyThirdStyle()
    }

    override fun onResume() {
        super.onResume()
        if (::firstDigits.isInitialized && ::secondDigits.isInitialized) {
            applyDigitStyle(firstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
            applyDigitStyle(secondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
            applyThirdStyle()
        }
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    companion object {
        const val EXTRA_MODE = "fullscreen_mode"
        const val EXTRA_GROUP = "fullscreen_group"
        const val KEY_FIRST_SIZE = "fullscreen_first_font_sp"
        const val KEY_SECOND_SIZE = "fullscreen_second_font_sp"
        const val KEY_FIRST_COLOR = "fullscreen_first_font_color"
        const val KEY_FIRST_OPACITY = "fullscreen_first_font_opacity"
        const val KEY_FIRST_FONT_FAMILY = "fullscreen_first_font_family"
        const val KEY_FIRST_FONT_WEIGHT = "fullscreen_first_font_weight"
        const val KEY_FIRST_WEIGHT_MODE = "fullscreen_first_weight_mode"
        const val KEY_FIRST_OUTLINE_ENABLED = "fullscreen_first_outline_enabled"
        const val KEY_FIRST_OUTLINE_COLOR = "fullscreen_first_outline_color"
        const val KEY_FIRST_OUTLINE_WIDTH = "fullscreen_first_outline_width"
        const val KEY_SECOND_COLOR = "fullscreen_second_font_color"
        const val KEY_SECOND_OPACITY = "fullscreen_second_font_opacity"
        const val KEY_SECOND_FONT_FAMILY = "fullscreen_second_font_family"
        const val KEY_SECOND_FONT_WEIGHT = "fullscreen_second_font_weight"
        const val KEY_SECOND_WEIGHT_MODE = "fullscreen_second_weight_mode"
        const val KEY_SECOND_OUTLINE_ENABLED = "fullscreen_second_outline_enabled"
        const val KEY_SECOND_OUTLINE_COLOR = "fullscreen_second_outline_color"
        const val KEY_SECOND_OUTLINE_WIDTH = "fullscreen_second_outline_width"
        const val KEY_SYNC_SIZE = "fullscreen_sync_font_size"
        const val KEY_FIRST_OFFSET = "fullscreen_first_vertical_offset_dp"
        const val KEY_SECOND_OFFSET = "fullscreen_second_vertical_offset_dp"
        const val KEY_THIRD_SIZE = "fullscreen_third_font_sp"
        const val KEY_THIRD_COLOR = "fullscreen_third_font_color"
        const val KEY_THIRD_OPACITY = "fullscreen_third_font_opacity"
        const val KEY_THIRD_FONT_FAMILY = "fullscreen_third_font_family"
        const val KEY_THIRD_FONT_WEIGHT = "fullscreen_third_font_weight"
        const val KEY_THIRD_WEIGHT_MODE = "fullscreen_third_weight_mode"
        const val KEY_THIRD_OUTLINE_ENABLED = "fullscreen_third_outline_enabled"
        const val KEY_THIRD_OUTLINE_COLOR = "fullscreen_third_outline_color"
        const val KEY_THIRD_OUTLINE_WIDTH = "fullscreen_third_outline_width"
        const val KEY_FIRST_SEGMENT = "fullscreen_first_segment"
        const val KEY_SECOND_SEGMENT = "fullscreen_second_segment"
        const val KEY_THIRD_SEGMENT = "fullscreen_third_segment"
        const val KEY_FIRST_DISPLAY_MODE = "fullscreen_first_display_mode"
        const val KEY_SECOND_DISPLAY_MODE = "fullscreen_second_display_mode"
        const val KEY_THIRD_DISPLAY_MODE = "fullscreen_third_display_mode"
    }
}
