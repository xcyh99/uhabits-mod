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
import org.isoron.uhabits.widgets.calculateDigitFitScale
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
    private lateinit var firstDigits: FullscreenDigitTextView
    private lateinit var secondDigits: FullscreenDigitTextView
    private lateinit var smartFirstDigits: DigitTextView
    private lateinit var smartSecondDigits: DigitTextView
    private lateinit var smartSeconds: DigitTextView
    private lateinit var firstRowContainer: FrameLayout
    private lateinit var secondRowContainer: FrameLayout
    private lateinit var thirdRowContainer: FrameLayout
    private lateinit var firstUnitLabel: TextView
    private lateinit var secondUnitLabel: TextView
    private lateinit var thirdUnitLabel: TextView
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

        // Native TextViews, each centered in its own clipped half of the display.
        val digitArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            clipChildren = true
            clipToPadding = true
        }
        firstRowContainer = FrameLayout(this).apply { clipChildren = true; clipToPadding = true }
        secondRowContainer = FrameLayout(this).apply { clipChildren = true; clipToPadding = true }
        thirdRowContainer = FrameLayout(this).apply { clipChildren = true; clipToPadding = true }
        firstUnitLabel = unitWatermarkLabel()
        secondUnitLabel = unitWatermarkLabel()
        thirdUnitLabel = unitWatermarkLabel()
        firstDigits = digitRow(false)
        secondDigits = digitRow(false)
        // Reuse the exact DigitTextView drawing path already proven by the visible
        // third smart row. The native rows remain untouched and independently layered.
        smartFirstDigits = smartDigitRow(0)
        smartSecondDigits = smartDigitRow(1)
        // Add watermark labels first so digits are drawn above them. They are
        // independent overlay children and never participate in digit measurement.
        firstRowContainer.addView(firstUnitLabel, watermarkLayoutParams())
        secondRowContainer.addView(secondUnitLabel, watermarkLayoutParams())
        thirdRowContainer.addView(thirdUnitLabel, watermarkLayoutParams())
        firstRowContainer.addView(firstDigits, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        secondRowContainer.addView(secondDigits, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        firstRowContainer.addView(smartFirstDigits, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        secondRowContainer.addView(smartSecondDigits, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        secondDigits.smartRowIndex = 1
        smartFirstDigits.smartRowIndex = 0
        smartSecondDigits.smartRowIndex = 1
        firstDigits.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateNativeDigitTransform(firstDigits, true)
        }
        secondDigits.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateNativeDigitTransform(secondDigits, false)
        }
        digitArea.addView(firstRowContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        digitArea.addView(secondRowContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(digitArea, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(2), 0, dp(2), 0)
        }
        seconds = DigitTextView(false).apply {
            text = "00"
            textSize = 17f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFE0E0E0.toInt())
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            maxLines = 1
        }
        // The third row is a compact value strip, not a full-width smart digit row.
        // Keep its own independent smart-layer view, but render it with the exact
        // third-row style (size/color/typeface/opacity) without first/second-row
        // smart spacing and width-scaling rules.
        smartSeconds = DigitTextView(true).apply {
            smartRowIndex = 2
            text = "00"
            textSize = 17f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFE0E0E0.toInt())
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            maxLines = 1
        }
        thirdRowContainer.addView(seconds, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        thirdRowContainer.addView(smartSeconds, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        bottom.addView(thirdRowContainer, LinearLayout.LayoutParams(0, dp(52), 1f))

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

        // Smart mode uses the full row container as the drawing viewport. Native mode
        // keeps the original natural-size TextView geometry.
        updateSmartDigitLayoutMode()
        // Apply the user's exact font sizes and colors. No automatic fitting or safety clamp.
        applyDigitStyle(firstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(secondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
        applyDigitStyle(smartFirstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(smartSecondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
        applyThirdStyle(seconds)
        applyThirdStyle(smartSeconds)
        applyRowBoundsAndMargins()
    }

    private inner class DigitTextView(private val smartLayer: Boolean) : TextView(this@BigClockFullscreenActivity) {
        var displayMode: Int = 0
        var rowCenterOffsetFraction: Float = 0f
        var verticalOffsetPx: Float = 0f
        var rowHeightFraction: Float = 0.5f
        var outlineEnabled: Boolean = false
        var outlineColor: Int = Color.WHITE
        var outlineWidthPx: Float = 0f
        var smartRowIndex: Int = 2

        override fun onDraw(canvas: android.graphics.Canvas) {
            if (smartLayer && !text.isNullOrEmpty()) {
                drawSmartDigits(canvas, this, smartRowIndex, outlineEnabled, outlineColor, outlineWidthPx)
                return
            }
            val value = text?.toString().orEmpty()
            if (value.isEmpty() || width <= 0 || height <= 0) return

            val centerX = (paddingLeft + width - paddingRight) / 2f
            val clipCenterY = height / 2f + height * rowCenterOffsetFraction
            val rowHeight = (height * rowHeightFraction).coerceAtLeast(1f)
            val centerY = clipCenterY + verticalOffsetPx
            val availableWidth = (width - paddingLeft - paddingRight).toFloat().coerceAtLeast(1f)
            val availableHeight = (rowHeight - paddingTop - paddingBottom).coerceAtLeast(1f)

            // Measure with the same TextPaint that TextView uses to lay out and draw text.
            val textPaint = paint
            val spacingExtra = (value.length - 1).coerceAtLeast(0) * textPaint.textSize * letterSpacing
            val textWidth = (textPaint.measureText(value) + spacingExtra).coerceAtLeast(1f)
            val metrics = textPaint.fontMetrics
            val textHeight = (metrics.descent - metrics.ascent).coerceAtLeast(1f)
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
            // Keep clipping in screen coordinates, then move the native TextView line
            // into its own half of the display area.
            canvas.clipRect(
                paddingLeft.toFloat(),
                (clipCenterY - rowHeight / 2f).coerceAtLeast(0f),
                (width - paddingRight).toFloat(),
                (clipCenterY + rowHeight / 2f).coerceAtMost(height.toFloat())
            )
            canvas.translate(0f, centerY - height / 2f)
            canvas.scale(scaleX, scaleY, centerX, height / 2f)

            if (outlineEnabled && outlineWidthPx > 0f) {
                val originalColor = textPaint.color
                val originalStyle = textPaint.style
                val originalStrokeWidth = textPaint.strokeWidth
                val originalStrokeJoin = textPaint.strokeJoin
                val alpha = Color.alpha(outlineColor) * Color.alpha(originalColor) / 255
                textPaint.color = Color.argb(
                    alpha,
                    Color.red(outlineColor),
                    Color.green(outlineColor),
                    Color.blue(outlineColor)
                )
                textPaint.style = android.graphics.Paint.Style.STROKE
                textPaint.strokeJoin = android.graphics.Paint.Join.ROUND
                textPaint.strokeWidth = outlineWidthPx
                super.onDraw(canvas)

                textPaint.color = originalColor
                textPaint.style = android.graphics.Paint.Style.FILL
                super.onDraw(canvas)

                textPaint.style = originalStyle
                textPaint.strokeWidth = originalStrokeWidth
                textPaint.strokeJoin = originalStrokeJoin
                textPaint.color = originalColor
            } else {
                super.onDraw(canvas)
            }
            canvas.restoreToCount(save)
        }
    }

    /**
     * Main digits use TextView's native text layout and glyph renderer.
     * Outline is a second native TextView draw pass using the same TextPaint.
     */
    private inner class FullscreenDigitTextView(val smartLayer: Boolean) : TextView(this@BigClockFullscreenActivity) {
        var outlineEnabled = false
        var outlineColor: Int = Color.WHITE
        var outlineWidthPx: Float = 0f
        var smartRowIndex: Int = 0

        // Keep the TextView's own drawing area at the glyph's natural size.
        // FrameLayout remains responsible for clipping to the visible row bounds.
        // If AT_MOST were honored here, TextView would clip the glyph internally;
        // translating the view could never reveal the already-clipped portion.
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (smartLayer) {
                // In smart mode the child is MATCH_PARENT, so these specs are the
                // already-measured row container bounds. Do not read the parent's
                // measured size during its own child-measure pass.
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                return
            }
            val value = text?.toString().orEmpty()
            val metrics = paint.fontMetrics
            val spacingExtra = (value.length - 1).coerceAtLeast(0) * paint.textSize * letterSpacing
            val desiredWidth = kotlin.math.ceil((paint.measureText(value) + spacingExtra).toDouble()).toInt()
                .plus(paddingLeft + paddingRight)
                .coerceAtLeast(suggestedMinimumWidth)
            val desiredHeight = kotlin.math.ceil((metrics.descent - metrics.ascent).toDouble()).toInt()
                .plus(paddingTop + paddingBottom)
                .coerceAtLeast(suggestedMinimumHeight)
            // Keep native glyph bounds and initialize TextView's internal text Layout.
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(desiredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(desiredHeight, MeasureSpec.EXACTLY)
            )
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            if (smartLayer && !text.isNullOrEmpty()) {
                drawSmartDigits(canvas, this, smartRowIndex, outlineEnabled, outlineColor, outlineWidthPx)
                return
            }
            if (outlineEnabled && outlineWidthPx > 0f && !text.isNullOrEmpty()) {
                val p = paint
                val oldColor = p.color
                val oldStyle = p.style
                val oldWidth = p.strokeWidth
                val oldJoin = p.strokeJoin
                val alpha = Color.alpha(outlineColor) * Color.alpha(oldColor) / 255
                p.color = Color.argb(alpha, Color.red(outlineColor), Color.green(outlineColor), Color.blue(outlineColor))
                p.style = android.graphics.Paint.Style.STROKE
                p.strokeJoin = android.graphics.Paint.Join.ROUND
                p.strokeWidth = outlineWidthPx
                super.onDraw(canvas)
                p.color = oldColor
                p.style = android.graphics.Paint.Style.FILL
                super.onDraw(canvas)
                p.style = oldStyle
                p.strokeWidth = oldWidth
                p.strokeJoin = oldJoin
                p.color = oldColor
            } else {
                super.onDraw(canvas)
            }
        }
    }

    /**
     * Smart digit renderer ported from DaysSinceLastCheckinView's proven
     * second-row fitting algorithm. Each fullscreen row supplies its own
     * measured viewport and row-specific preferences; no widget-size
     * assumptions are carried over.
     */
    private fun drawSmartDigits(
        canvas: android.graphics.Canvas,
        view: TextView,
        rowIndex: Int,
        outlineEnabled: Boolean,
        outlineColor: Int,
        outlineWidthPx: Float
    ) {
        val value = view.text?.toString().orEmpty()
        if (value.isEmpty() || view.width <= 0 || view.height <= 0) return

        val density = resources.displayMetrics.density
        val prefix = when (rowIndex) { 0 -> "first"; 1 -> "second"; else -> "third" }
        val verticalPercent = state.getInt(
            "fullscreen_" + prefix + "_smart_vertical_padding", 0
        ).coerceIn(0, 25)
        val spacingWeight = state.getInt(
            "fullscreen_" + prefix + "_smart_digit_spacing_weight", 100
        ).coerceIn(-20, 100) / 100f
        val widthRatio = state.getInt(
            "fullscreen_" + prefix + "_smart_digit_width_scale", 118
        ).coerceIn(50, 500) / 100f
        val horizontalPadding = state.getInt(KEY_SMART_HORIZONTAL_PADDING, 7)
            .coerceIn(-20, 20) * density

        val availableWidth = (view.width - 2f * horizontalPadding).coerceAtLeast(1f)
        val availableHeight = (view.height * (1f - verticalPercent / 100f)).coerceAtLeast(1f)
        val safeInkHeight = (availableHeight - 4f * density).coerceAtLeast(1f)

        // Keep the independently selected row font size as its ceiling. The
        // widget's binary-search fitting logic then reduces it only when this
        // particular fullscreen row's measured height requires it.
        val p = android.graphics.Paint(view.paint).apply {
            textAlign = android.graphics.Paint.Align.LEFT
            style = android.graphics.Paint.Style.FILL
            textScaleX = 1f
        }
        val preferredTextSize = p.textSize.coerceAtLeast(1f)
        var low = 1f
        var high = minOf(preferredTextSize, (safeInkHeight * 3f).coerceAtLeast(2f))
            .coerceAtLeast(1f)
        val inkBoundsForFit = android.graphics.Rect()
        repeat(24) {
            val candidate = (low + high) / 2f
            p.textSize = candidate
            p.getTextBounds(value, 0, value.length, inkBoundsForFit)
            if (inkBoundsForFit.height() <= safeInkHeight) low = candidate else high = candidate
        }
        p.textSize = low

        val baseGapDp = when (value.length) {
            2 -> 0.4f
            3 -> 0.3f
            4 -> 0.2f
            else -> 0f
        }
        fun glyphWidths(): List<Float> =
            value.map { p.measureText(it.toString()) }
        fun digitGaps(widths: List<Float>): List<Float> =
            (0 until (widths.size - 1).coerceAtLeast(0)).map { index ->
                if (spacingWeight >= 0f) {
                    baseGapDp * spacingWeight * density
                } else {
                    -((widths[index] + widths[index + 1]) / 2f) * -spacingWeight
                }
            }

        p.textScaleX = widthRatio
        var widths = glyphWidths()
        var gaps = digitGaps(widths)
        var totalWidth = widths.sum() + gaps.sum()

        // Match the source widget: negative side padding expands the target
        // advance width; the row's own clip trims the outer side bearings.
        if (horizontalPadding < 0f && totalWidth < availableWidth) {
            var lowScale = p.textScaleX
            var highScale = 5f
            repeat(24) {
                val candidate = (lowScale + highScale) / 2f
                p.textScaleX = candidate
                val candidateWidths = glyphWidths()
                val candidateTotal = candidateWidths.sum() + digitGaps(candidateWidths).sum()
                if (candidateTotal <= availableWidth) lowScale = candidate else highScale = candidate
            }
            p.textScaleX = lowScale
            widths = glyphWidths()
            gaps = digitGaps(widths)
            totalWidth = widths.sum() + gaps.sum()
        }

        if (horizontalPadding >= 0f && totalWidth > availableWidth) {
            val fitScale = calculateDigitFitScale(widths, gaps, availableWidth)
            p.textScaleX *= fitScale
            widths = glyphWidths()
            gaps = digitGaps(widths)
            totalWidth = widths.sum() + gaps.sum()
        }

        val strokePaint = android.graphics.Paint(p).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeJoin = android.graphics.Paint.Join.ROUND
            strokeWidth = outlineWidthPx
            color = Color.argb(
                Color.alpha(outlineColor) * Color.alpha(p.color) / 255,
                Color.red(outlineColor),
                Color.green(outlineColor),
                Color.blue(outlineColor)
            )
        }
        val inkBounds = android.graphics.Rect()
        p.getTextBounds(value, 0, value.length, inkBounds)
        val baseline = view.height / 2f - (inkBounds.top + inkBounds.bottom) / 2f
        var x = (view.width - totalWidth) / 2f

        val save = canvas.save()
        canvas.clipRect(0f, 0f, view.width.toFloat(), view.height.toFloat())
        value.forEachIndexed { index, character ->
            val glyph = character.toString()
            if (outlineEnabled && outlineWidthPx > 0f) {
                canvas.drawText(glyph, x, baseline, strokePaint)
            }
            val glowColor = (p.color and 0x00FFFFFF) or (96 shl 24)
            p.setShadowLayer(2.2f * density, 0f, 0f, glowColor)
            canvas.drawText(glyph, x, baseline, p)
            p.clearShadowLayer()
            x += widths[index] + gaps.getOrElse(index) { 0f }
        }
        canvas.restoreToCount(save)
    }

    private fun watermarkLayoutParams() = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
        marginEnd = dp(6)
        bottomMargin = dp(3)
    }

    private fun unitWatermarkLabel() = TextView(this).apply {
        textSize = 24f
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun updateSmartDigitLayoutMode() {
        if (!::firstDigits.isInitialized || !::secondDigits.isInitialized) return
        val smart = state.getBoolean(KEY_SMART_ADAPT, true)
        firstDigits.visibility = if (smart) View.GONE else View.VISIBLE
        secondDigits.visibility = if (smart) View.GONE else View.VISIBLE
        smartFirstDigits.visibility = if (smart) View.VISIBLE else View.GONE
        smartSecondDigits.visibility = if (smart) View.VISIBLE else View.GONE
    }

    private fun digitRow(smartLayer: Boolean) = FullscreenDigitTextView(smartLayer).apply {
        text = "00"
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        setSingleLine(true)
        setTextColor(0xFFBDBDBD.toInt())
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        setPadding(0, 0, 0, 0)
    }

    private fun smartDigitRow(rowIndex: Int) = DigitTextView(true).apply {
        text = "00"
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        setSingleLine(true)
        setTextColor(0xFFBDBDBD.toInt())
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        setPadding(0, 0, 0, 0)
        smartRowIndex = rowIndex
    }

    private fun applyDigitStyle(view: TextView, sizeKey: String, colorKey: String) {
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
        val modeKey = if (firstRow) KEY_FIRST_WEIGHT_MODE else KEY_SECOND_WEIGHT_MODE
        val spacingKey = if (firstRow) KEY_FIRST_LETTER_SPACING else KEY_SECOND_LETTER_SPACING
        applyTypeface(view, familyKey, weightKey, modeKey, 700)
        view.letterSpacing = state.getFloat(spacingKey, 0f).coerceIn(-0.5f, 0.5f)
        val outlineEnabled = state.getBoolean(
            if (firstRow) KEY_FIRST_OUTLINE_ENABLED else KEY_SECOND_OUTLINE_ENABLED, false
        )
        val outlineColor = state.getInt(
            if (firstRow) KEY_FIRST_OUTLINE_COLOR else KEY_SECOND_OUTLINE_COLOR, Color.WHITE
        )
        val outlineWidth = state.getInt(
            if (firstRow) KEY_FIRST_OUTLINE_WIDTH else KEY_SECOND_OUTLINE_WIDTH, 2
        ).coerceIn(0, 20) * resources.displayMetrics.density
        when (view) {
            is FullscreenDigitTextView -> {
                view.outlineEnabled = outlineEnabled
                view.outlineColor = outlineColor
                view.outlineWidthPx = outlineWidth
                view.invalidate()
                if (!view.smartLayer) view.post { updateNativeDigitTransform(view, firstRow) }
            }
            is DigitTextView -> {
                view.outlineEnabled = outlineEnabled
                view.outlineColor = outlineColor
                view.outlineWidthPx = outlineWidth
                view.invalidate()
            }
        }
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
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                Typeface.create(Typeface.create(family, Typeface.NORMAL), 400, false)
            } else {
                Typeface.create(family, Typeface.NORMAL)
            }
        } else {
            val weight = state.getInt(weightKey, defaultWeight).coerceIn(100, 900)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                Typeface.create(Typeface.create(family, Typeface.NORMAL), weight, false)
            } else {
                Typeface.create(family, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }

    private fun updateNativeDigitTransform(view: FullscreenDigitTextView, firstRow: Boolean) {
        if (!view.isLaidOut || view.width <= 0 || view.height <= 0) return
        val container = if (firstRow) firstRowContainer else secondRowContainer
        if (container.width <= 0 || container.height <= 0) return
        val availableWidth = (container.width - container.paddingLeft - container.paddingRight).toFloat().coerceAtLeast(1f)
        val availableHeight = (container.height - container.paddingTop - container.paddingBottom).toFloat().coerceAtLeast(1f)
        val sx = availableWidth / view.width.toFloat()
        val sy = availableHeight / view.height.toFloat()
        if (state.getBoolean(KEY_SMART_ADAPT, true)) {
            view.scaleX = 1f
            view.scaleY = 1f
        } else {
            view.scaleX = 1f
            view.scaleY = 1f
        }
        val offsetKey = if (firstRow) KEY_FIRST_OFFSET else KEY_SECOND_OFFSET
        view.translationY = state.getInt(offsetKey, 0) * resources.displayMetrics.density
    }

    private fun applyRowBoundsAndMargins() {
        fun border(enabled: Boolean) = if (enabled) GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dp(1), Color.WHITE)
        } else null
        firstRowContainer.background = border(state.getBoolean(KEY_FIRST_BOUNDS_DEBUG, false))
        secondRowContainer.background = border(state.getBoolean(KEY_SECOND_BOUNDS_DEBUG, false))
        thirdRowContainer.background = border(state.getBoolean(KEY_THIRD_BOUNDS_DEBUG, false))

        firstRowContainer.requestLayout()
        secondRowContainer.requestLayout()
        seconds.requestLayout()
        firstDigits.post { updateNativeDigitTransform(firstDigits, true) }
        secondDigits.post { updateNativeDigitTransform(secondDigits, false) }
    }

    private fun applyUnitWatermarkStyle(units: List<String>) {
        val enabled = state.getBoolean(KEY_UNIT_WATERMARK_ENABLED, true)
        val language = state.getString(KEY_UNIT_WATERMARK_LANGUAGE, "en") ?: "en"
        val baseColor = state.getInt(KEY_UNIT_WATERMARK_COLOR, 0xFFBDBDBD.toInt())
        val opacity = state.getInt(KEY_UNIT_WATERMARK_OPACITY, 28).coerceIn(0, 100)
        val color = Color.argb(
            opacity * 255 / 100,
            Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)
        )
        // Keep the equal-sized first and second frames linked; the smaller third frame is independent.
        val legacySize = state.getInt(KEY_UNIT_WATERMARK_SIZE, 24).coerceIn(10, 100)
        val firstSecondSize = state.getInt(KEY_UNIT_WATERMARK_SIZE_FIRST_SECOND, legacySize)
            .coerceIn(10, 100).toFloat()
        val thirdSize = state.getInt(KEY_UNIT_WATERMARK_SIZE_THIRD, legacySize)
            .coerceIn(10, 100).toFloat()
        val labels = listOf(firstUnitLabel, secondUnitLabel, thirdUnitLabel)
        val sizes = listOf(firstSecondSize, firstSecondSize, thirdSize)
        val segmentKeys = listOf(KEY_FIRST_SEGMENT, KEY_SECOND_SEGMENT, KEY_THIRD_SEGMENT)
        labels.forEachIndexed { index, label ->
            val selected = state.getInt(segmentKeys[index], index).coerceIn(0, 2)
            val unit = units.getOrNull(selected).orEmpty()
            label.text = if (language == "zh") when (unit) {
                "H" -> "时"
                "M" -> "分"
                "S" -> "秒"
                else -> unit
            } else unit
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sizes[index])
            label.setTextColor(color)
            label.visibility = if (enabled && unit.isNotEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun applyThirdStyle(view: DigitTextView) {
        view.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            state.getInt(KEY_THIRD_SIZE, 17).coerceIn(10, 100).toFloat()
        )
        val baseColor = state.getInt(KEY_THIRD_COLOR, 0xFFE0E0E0.toInt())
        val opacity = state.getInt(KEY_THIRD_OPACITY, 100).coerceIn(0, 100)
        val alpha = opacity * 255 / 100
        view.setTextColor(Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))
        applyTypeface(view, KEY_THIRD_FONT_FAMILY, KEY_THIRD_FONT_WEIGHT, KEY_THIRD_WEIGHT_MODE, 400)
        view.letterSpacing = state.getFloat(KEY_THIRD_LETTER_SPACING, 0f).coerceIn(-0.5f, 0.5f)
        view.displayMode = 0
        view.rowHeightFraction = 1f
        view.verticalOffsetPx = state.getInt(KEY_THIRD_OFFSET, 0) * resources.displayMetrics.density
        view.outlineEnabled = state.getBoolean(KEY_THIRD_OUTLINE_ENABLED, false)
        view.outlineColor = state.getInt(KEY_THIRD_OUTLINE_COLOR, Color.WHITE)
        view.outlineWidthPx = state.getInt(KEY_THIRD_OUTLINE_WIDTH, 2).coerceIn(0, 20) * resources.displayMetrics.density
        view.invalidate()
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
        val units = when (mode) {
            "clock", "down" -> listOf("H", "M", "S")
            else -> if (third == null) listOf("M", "S", "") else listOf("H", "M", "S")
        }
        fun selectedPart(segmentKey: String, defaultIndex: Int): String =
            parts.getOrNull(state.getInt(segmentKey, defaultIndex).coerceIn(0, 2)).orEmpty()
        firstDigits.text = selectedPart(KEY_FIRST_SEGMENT, 0)
        secondDigits.text = selectedPart(KEY_SECOND_SEGMENT, 1)
        smartFirstDigits.text = firstDigits.text
        smartSecondDigits.text = secondDigits.text
        seconds.text = selectedPart(KEY_THIRD_SEGMENT, 2)
        smartSeconds.text = seconds.text
        applyUnitWatermarkStyle(units)
        // "00" is a valid displayed value; hide only a genuinely absent segment.
        val hasThird = !seconds.text.isNullOrEmpty()
        val smartMode = state.getBoolean(KEY_SMART_ADAPT, true)
        seconds.visibility = if (!smartMode && hasThird) View.VISIBLE else View.GONE
        smartSeconds.visibility = if (smartMode && hasThird) View.VISIBLE else View.GONE
        updateSmartDigitLayoutMode()
        applyDigitStyle(firstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(secondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
        applyDigitStyle(smartFirstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(smartSecondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
        applyThirdStyle(seconds)
        applyThirdStyle(smartSeconds)
    }

    override fun onResume() {
        super.onResume()
        if (::firstDigits.isInitialized && ::secondDigits.isInitialized) {
            updateSmartDigitLayoutMode()
            applyDigitStyle(firstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
            applyDigitStyle(secondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
            applyDigitStyle(smartFirstDigits, KEY_FIRST_SIZE, KEY_FIRST_COLOR)
            applyDigitStyle(smartSecondDigits, KEY_SECOND_SIZE, KEY_SECOND_COLOR)
            applyThirdStyle(seconds)
            applyThirdStyle(smartSeconds)
            applyRowBoundsAndMargins()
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
        const val KEY_FIRST_LETTER_SPACING = "fullscreen_first_letter_spacing"
        const val KEY_FIRST_OUTLINE_ENABLED = "fullscreen_first_outline_enabled"
        const val KEY_FIRST_OUTLINE_COLOR = "fullscreen_first_outline_color"
        const val KEY_FIRST_OUTLINE_WIDTH = "fullscreen_first_outline_width"
        const val KEY_SECOND_COLOR = "fullscreen_second_font_color"
        const val KEY_SECOND_OPACITY = "fullscreen_second_font_opacity"
        const val KEY_SECOND_FONT_FAMILY = "fullscreen_second_font_family"
        const val KEY_SECOND_FONT_WEIGHT = "fullscreen_second_font_weight"
        const val KEY_SECOND_WEIGHT_MODE = "fullscreen_second_weight_mode"
        const val KEY_SECOND_LETTER_SPACING = "fullscreen_second_letter_spacing"
        const val KEY_SECOND_OUTLINE_ENABLED = "fullscreen_second_outline_enabled"
        const val KEY_SECOND_OUTLINE_COLOR = "fullscreen_second_outline_color"
        const val KEY_SECOND_OUTLINE_WIDTH = "fullscreen_second_outline_width"
        const val KEY_SYNC_SIZE = "fullscreen_sync_font_size"
        const val KEY_FIRST_OFFSET = "fullscreen_first_vertical_offset_dp"
        const val KEY_SECOND_OFFSET = "fullscreen_second_vertical_offset_dp"
        const val KEY_THIRD_OFFSET = "fullscreen_third_vertical_offset_dp"
        const val KEY_THIRD_SIZE = "fullscreen_third_font_sp"
        const val KEY_THIRD_COLOR = "fullscreen_third_font_color"
        const val KEY_THIRD_OPACITY = "fullscreen_third_font_opacity"
        const val KEY_THIRD_FONT_FAMILY = "fullscreen_third_font_family"
        const val KEY_THIRD_FONT_WEIGHT = "fullscreen_third_font_weight"
        const val KEY_THIRD_WEIGHT_MODE = "fullscreen_third_weight_mode"
        const val KEY_THIRD_LETTER_SPACING = "fullscreen_third_letter_spacing"
        const val KEY_THIRD_OUTLINE_ENABLED = "fullscreen_third_outline_enabled"
        const val KEY_THIRD_OUTLINE_COLOR = "fullscreen_third_outline_color"
        const val KEY_THIRD_OUTLINE_WIDTH = "fullscreen_third_outline_width"
        const val KEY_FIRST_SEGMENT = "fullscreen_first_segment"
        const val KEY_SECOND_SEGMENT = "fullscreen_second_segment"
        const val KEY_THIRD_SEGMENT = "fullscreen_third_segment"
        const val KEY_SMART_ADAPT = "fullscreen_smart_adapt_enabled"
        const val KEY_SMART_HORIZONTAL_PADDING = "fullscreen_smart_horizontal_padding_dp"
        const val KEY_FIRST_BOUNDS_DEBUG = "fullscreen_first_bounds_debug"
        const val KEY_SECOND_BOUNDS_DEBUG = "fullscreen_second_bounds_debug"
        const val KEY_THIRD_BOUNDS_DEBUG = "fullscreen_third_bounds_debug"
        const val KEY_UNIT_WATERMARK_ENABLED = "fullscreen_unit_watermark_enabled"
        const val KEY_UNIT_WATERMARK_LANGUAGE = "fullscreen_unit_watermark_language"
        const val KEY_UNIT_WATERMARK_OPACITY = "fullscreen_unit_watermark_opacity"
        // Legacy shared size retained as a fallback for existing saved profiles.
        const val KEY_UNIT_WATERMARK_SIZE = "fullscreen_unit_watermark_size"
        const val KEY_UNIT_WATERMARK_SIZE_FIRST_SECOND = "fullscreen_unit_watermark_size_first_second"
        const val KEY_UNIT_WATERMARK_SIZE_THIRD = "fullscreen_unit_watermark_size_third"
        const val KEY_UNIT_WATERMARK_COLOR = "fullscreen_unit_watermark_color"
        const val KEY_FIRST_SMART_VERTICAL_PADDING = "fullscreen_first_smart_vertical_padding"
        const val KEY_SECOND_SMART_VERTICAL_PADDING = "fullscreen_second_smart_vertical_padding"
        const val KEY_THIRD_SMART_VERTICAL_PADDING = "fullscreen_third_smart_vertical_padding"
        const val KEY_FIRST_SMART_DIGIT_SPACING_WEIGHT = "fullscreen_first_smart_digit_spacing_weight"
        const val KEY_SECOND_SMART_DIGIT_SPACING_WEIGHT = "fullscreen_second_smart_digit_spacing_weight"
        const val KEY_THIRD_SMART_DIGIT_SPACING_WEIGHT = "fullscreen_third_smart_digit_spacing_weight"
        const val KEY_FIRST_SMART_DIGIT_WIDTH_SCALE = "fullscreen_first_smart_digit_width_scale"
        const val KEY_SECOND_SMART_DIGIT_WIDTH_SCALE = "fullscreen_second_smart_digit_width_scale"
        const val KEY_THIRD_SMART_DIGIT_WIDTH_SCALE = "fullscreen_third_smart_digit_width_scale"
    }
}
