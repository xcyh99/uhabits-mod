package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.TouchDelegate
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import org.isoron.uhabits.widgets.DaysSinceLastCheckinView
import org.isoron.uhabits.widgets.SharedDigitLayout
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

    // Each visible segment learns its own update cadence (hours/minutes/seconds).
    private val digitStabilityTrackers = Array(3) { DigitStabilityTracker() }

    private class DigitStabilityTracker {
        private var lastText: String? = null
        private var lastChangeAt = 0L
        private var dynamic = false

        fun update(value: String, now: Long, strategy: Int): Boolean {
            if (lastText == null) {
                lastText = value
                lastChangeAt = now
            } else if (value != lastText) {
                val interval = (now - lastChangeAt).coerceAtLeast(0L)
                // Fast, repeated changes are dynamic; slow changes remain eligible
                // for per-glyph static refinement. The middle band preserves state.
                if (interval <= 5_000L) dynamic = true
                else if (interval >= 15_000L) dynamic = false
                lastText = value
                lastChangeAt = now
            } else if (dynamic && now - lastChangeAt >= 30_000L) {
                // A paused/stopped timer can return to static refinement.
                dynamic = false
            }
            return when (strategy.coerceIn(0, 2)) {
                1 -> false // Always static refinement
                2 -> true  // Always stable dynamic slots
                else -> dynamic
            }
        }
    }

    private var mode = "clock"
    private var group = 0
    private lateinit var firstDigits: FullscreenDigitTextView
    private lateinit var secondDigits: FullscreenDigitTextView
    private lateinit var smartFirstDigits: DaysSinceLastCheckinView
    private lateinit var smartSecondDigits: DaysSinceLastCheckinView
    private lateinit var smartSeconds: DaysSinceLastCheckinView
    private lateinit var firstRowContainer: FrameLayout
    private lateinit var secondRowContainer: FrameLayout
    private lateinit var thirdRowContainer: FrameLayout
    private lateinit var firstUnitLabel: TextView
    private lateinit var secondUnitLabel: TextView
    private lateinit var thirdUnitLabel: TextView
    private lateinit var pauseIndicatorTop: TextView
    private lateinit var pauseIndicatorBottom: TextView
    private lateinit var statusIndicator: TextView
    private lateinit var musicIndicator: TextView
    private lateinit var seconds: FullscreenDigitTextView
    private lateinit var pauseButton: TextView
    private lateinit var resetButton: TextView
    private lateinit var root: FrameLayout
    private lateinit var groupTitle: TextView
    private lateinit var digitArea: LinearLayout
    private lateinit var bottomControls: LinearLayout
    private var immersiveFullScreen = false
    private var bottomControlsVisibilityInitialized = false

    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000L - (System.currentTimeMillis() % 1000L))
        }
    }

    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        // A desktop widget can launch another mode/group while this activity is
        // already on top. Recreate from the new extras so the requested timer is shown.
        setIntent(newIntent)
        recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        org.isoron.uhabits.notifications.BigClockTimebase.migrateLegacyAnchors(this)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        mode = intent.getStringExtra(EXTRA_MODE)?.takeIf { it in setOf("clock", "up", "down") } ?: "clock"
        group = intent.getIntExtra(EXTRA_GROUP, 0).coerceIn(0, 2)
        migrateLegacyModeSettings()
        // Configure edge-to-edge before attaching the content view. Applying
        // decor fitting only after setContentView can leave the original status-bar
        // inset baked into the first layout pass on some Android/OEM builds.
        configureViewportBeforeContent()
        buildLayout()
        render()
        applyImmersiveMode()
        // Some OEM builds dispatch the initial system-bar insets after the first
        // content layout. Re-assert edge-to-edge on the attached decor and request
        // a fresh inset pass so the first status-bar inset cannot remain as a gap.
        window.decorView.post {
            applyViewportWindowMode()
            ViewCompat.requestApplyInsets(window.decorView)
        }
    }

    private fun touchAction(actionKey: String, legacyRowKey: String, defaultPause: Boolean): Int {
        val legacyPause = if (state.contains(legacyRowKey)) {
            state.getBoolean(legacyRowKey, defaultPause)
        } else {
            state.getBoolean(KEY_TAP_TO_TOGGLE, defaultPause)
        }
        val fallback = if (legacyPause) ACTION_PAUSE else ACTION_NONE
        return state.getInt(actionKey, fallback).coerceIn(ACTION_NONE, ACTION_IMMERSIVE)
    }

    private fun performTouchAction(action: Int) {
        when (action) {
            ACTION_PAUSE -> if (mode != "clock") toggleRunning()
            ACTION_IMMERSIVE -> {
                immersiveFullScreen = !immersiveFullScreen
                applyImmersiveMode()
            }
        }
    }

    private fun configureViewportBeforeContent() {
        applyViewportWindowMode()
    }

    /**
     * Fill mode deliberately lets the app use the physical display bounds,
     * including a display cutout. The notch itself may cover content; it must
     * not cause Android/HarmonyOS to inset the whole viewport below it.
     */
    private fun applyViewportWindowMode(immersiveViewport: Boolean = immersiveFullScreen) {
        // Immersive modes use the physical viewport. Secondary full screen keeps
        // the status bar and lets Android reserve its normal top inset.
        WindowCompat.setDecorFitsSystemWindows(window, !immersiveViewport)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (immersiveViewport) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        }
        if (::root.isInitialized) root.fitsSystemWindows = false
    }

    private fun setDigitAreaBottomInset(insetDp: Int) {
        if (!::digitArea.isInitialized) return
        val params = digitArea.layoutParams as? FrameLayout.LayoutParams ?: return
        val target = dp(insetDp)
        if (params.bottomMargin != target) {
            params.bottomMargin = target
            digitArea.layoutParams = params
        }
    }

    /**
     * In proportional fill mode, reserve the former status-bar height inside
     * the app's own black viewport. The window itself remains immersive, so
     * hiding system bars cannot trigger a second inset/layout pass.
     */
    private fun statusBarGapPx(): Int {
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resourceId != 0) resources.getDimensionPixelSize(resourceId) else dp(24)
    }

    private fun setDigitAreaTopGap(enabled: Boolean) {
        if (!::digitArea.isInitialized) return
        val params = digitArea.layoutParams as? FrameLayout.LayoutParams ?: return
        val target = if (enabled) statusBarGapPx() else 0
        if (params.topMargin != target) {
            params.topMargin = target
            digitArea.layoutParams = params
        }
    }

    private fun applyImmersiveMode() {
        // Stored values remain backward-compatible: 0 = full, 1 = super full,
        // 2 = secondary full (status bar visible, bottom edge filled).
        val displayMode = state.getInt(KEY_FULLSCREEN_SCALE_MODE, 0).coerceIn(0, 2)
        val immersiveViewport = immersiveFullScreen && displayMode != 2
        val proportionalFill = displayMode == 0
        val hideStatusBar = immersiveViewport
        val hideBottomControls = immersiveFullScreen

        // Full mode reserves the former status-bar height inside the app.
        // Super full uses the entire viewport. Secondary full keeps the real
        // status bar and only removes the bottom content inset.
        setDigitAreaTopGap(immersiveViewport && proportionalFill)
        setDigitAreaBottomInset(if (immersiveFullScreen) 0 else 56)
        applyViewportWindowMode(immersiveViewport)
        val decor = window.decorView
        var systemUiFlags = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        if (immersiveViewport) {
            systemUiFlags = systemUiFlags or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
        if (hideStatusBar) {
            systemUiFlags = systemUiFlags or View.SYSTEM_UI_FLAG_FULLSCREEN
        }
        decor.systemUiVisibility = systemUiFlags

        // Only the explicit immersive-mode toggle retracts the app-owned controls.
        if (!bottomControlsVisibilityInitialized) {
            bottomControlsVisibilityInitialized = true
            bottomControls.visibility = View.VISIBLE
            bottomControls.alpha = 1f
            bottomControls.translationY = 0f
            if (hideBottomControls) {
                bottomControls.post {
                    val distance = bottomControls.height.toFloat().coerceAtLeast(dp(48).toFloat())
                    bottomControls.animate()
                        .translationY(distance)
                        .alpha(0f)
                        .setDuration(220L)
                        .withEndAction {
                            bottomControls.visibility = View.GONE
                        }
                        .start()
                }
            }
        } else if (hideBottomControls) {
            if (bottomControls.visibility == View.VISIBLE) {
                val distance = bottomControls.height.toFloat().coerceAtLeast(dp(48).toFloat())
                bottomControls.animate().cancel()
                bottomControls.animate()
                    .translationY(distance)
                    .alpha(0f)
                    .setDuration(220L)
                    .withEndAction {
                        bottomControls.visibility = View.GONE
                    }
                    .start()
            }
        } else if (bottomControls.visibility != View.VISIBLE) {
            setDigitAreaBottomInset(56)
            bottomControls.animate().cancel()
            bottomControls.visibility = View.VISIBLE
            val distance = bottomControls.height.toFloat().coerceAtLeast(dp(48).toFloat())
            bottomControls.translationY = distance
            bottomControls.alpha = 0f
            bottomControls.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(220L)
                .start()
        }
    }

    private fun migrateLegacyModeSettings() {
        val edit = state.edit()
        fun copyInt(oldKey: String, nativeKey: String, smartKey: String, defaultValue: Int) {
            val oldValue = state.getInt(oldKey, defaultValue)
            if (!state.contains(nativeKey)) edit.putInt(nativeKey, oldValue)
            if (!state.contains(smartKey)) edit.putInt(smartKey, oldValue)
        }
        fun copyFloat(oldKey: String, nativeKey: String, smartKey: String) {
            val oldValue = state.getFloat(oldKey, 0f)
            if (!state.contains(nativeKey)) edit.putFloat(nativeKey, oldValue)
            if (!state.contains(smartKey)) edit.putFloat(smartKey, oldValue)
        }
        copyInt(KEY_FIRST_SIZE, KEY_FIRST_NATIVE_SIZE, KEY_FIRST_SMART_SIZE, 220)
        copyInt(KEY_SECOND_SIZE, KEY_SECOND_NATIVE_SIZE, KEY_SECOND_SMART_SIZE, 220)
        copyInt(KEY_THIRD_SIZE, KEY_THIRD_NATIVE_SIZE, KEY_THIRD_SMART_SIZE, 17)
        copyInt(KEY_FIRST_OFFSET, KEY_FIRST_NATIVE_OFFSET, KEY_FIRST_NATIVE_OFFSET, 0)
        copyInt(KEY_SECOND_OFFSET, KEY_SECOND_NATIVE_OFFSET, KEY_SECOND_NATIVE_OFFSET, 0)
        copyInt(KEY_THIRD_OFFSET, KEY_THIRD_NATIVE_OFFSET, KEY_THIRD_NATIVE_OFFSET, 0)
        copyFloat(KEY_FIRST_LETTER_SPACING, KEY_FIRST_NATIVE_LETTER_SPACING, KEY_FIRST_SMART_LETTER_SPACING)
        copyFloat(KEY_SECOND_LETTER_SPACING, KEY_SECOND_NATIVE_LETTER_SPACING, KEY_SECOND_SMART_LETTER_SPACING)
        copyFloat(KEY_THIRD_LETTER_SPACING, KEY_THIRD_NATIVE_LETTER_SPACING, KEY_THIRD_SMART_LETTER_SPACING)
        edit.apply()
    }

    private fun buildLayout() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            clipChildren = false
            clipToPadding = false
        }

        // Native TextViews, each centered in its own clipped half of the display.
        digitArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            clipChildren = true
            clipToPadding = true
        }
        firstRowContainer = FrameLayout(this).apply {
            clipChildren = true; clipToPadding = true
            isClickable = true
            setOnTouchListener { view, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> true
                    android.view.MotionEvent.ACTION_UP -> {
                        val actionKey = if (event.y < view.height / 2f) KEY_TOUCH_FIRST_UPPER_ACTION else KEY_TOUCH_FIRST_LOWER_ACTION
                        performTouchAction(touchAction(actionKey, KEY_TAP_FIRST_ROW, true))
                        true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
        secondRowContainer = FrameLayout(this).apply {
            clipChildren = false; clipToPadding = false
            isClickable = true
            setOnTouchListener { view, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> true
                    android.view.MotionEvent.ACTION_UP -> {
                        val actionKey = if (event.y < view.height / 2f) {
                            KEY_TOUCH_SECOND_ACTION
                        } else {
                            KEY_TOUCH_SECOND_LOWER_ACTION
                        }
                        performTouchAction(touchAction(actionKey, KEY_TAP_SECOND_ROW, true))
                        true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
        thirdRowContainer = FrameLayout(this).apply {
            clipChildren = true
            clipToPadding = true
            isClickable = true
            setOnClickListener {
                performTouchAction(touchAction(KEY_TOUCH_THIRD_ACTION, KEY_TAP_THIRD_ROW, false))
            }
        }
        firstUnitLabel = unitWatermarkLabel()
        secondUnitLabel = unitWatermarkLabel()
        thirdUnitLabel = unitWatermarkLabel()
        fun pauseTriangle(symbol: String) = TextView(this).apply {
            text = symbol
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            setTextColor(0xFFF59E0B.toInt())
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }
        pauseIndicatorTop = pauseTriangle("▲")
        pauseIndicatorBottom = pauseTriangle("▼")
        musicIndicator = TextView(this).apply {
            text = "♫"
            includeFontPadding = false
            gravity = Gravity.LEFT or Gravity.BOTTOM
            textSize = 28f
            setTextColor(0xFF00C853.toInt())
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.INVISIBLE
            setOnClickListener {
                if (state.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)) {
                    BigClockAlarmReceiver.stopAlert(this@BigClockFullscreenActivity)
                    setTextColor(state.getInt("big_clock_alarm_music_color", 0xFF00C853.toInt()))
                }
            }
        }
        statusIndicator = TextView(this).apply {
            includeFontPadding = false
            gravity = Gravity.TOP or Gravity.LEFT
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            maxLines = 1
            setPadding(0, 0, 0, 0)
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }
        firstDigits = digitRow()
        secondDigits = digitRow()
        // Smart rows directly reuse the same DaysSinceLastCheckinView renderer
        // used by the positive/negative day-count widget's second-row digits.
        smartFirstDigits = smartDigitView()
        smartSecondDigits = smartDigitView()
        // All watermark elements are inserted before digit views, so they remain
        // on the back layer and never participate in digit measurement.
        groupTitle = TextView(this).apply {
            includeFontPadding = false
            gravity = Gravity.TOP or Gravity.LEFT
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setPadding(0, 0, 0, 0)
            isClickable = false
            isFocusable = false
        }
        firstRowContainer.addView(firstUnitLabel, watermarkLayoutParams())
        // The vertical title belongs to the same back-most watermark layer.
        firstRowContainer.addView(
            groupTitle,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = 0
                topMargin = 0
            }
        )
        // The two orange pause markers live on the watermark layer. Their base edges
        // meet at the boundary between row one and row two; digits are drawn above them.
        firstRowContainer.addView(
            pauseIndicatorTop,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = -dp(12)
            }
        )
        secondRowContainer.addView(secondUnitLabel, watermarkLayoutParams())
        // Alarm sound marker at the second row's exact lower-left edge.
        secondRowContainer.addView(musicIndicator, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.LEFT))
        secondRowContainer.post {
            val iconRect = Rect()
            musicIndicator.getHitRect(iconRect)
            val hitRect = Rect(iconRect)
            // Double both dimensions: add half the original width/height on each side.
            hitRect.inset(-iconRect.width() / 2, -iconRect.height() / 2)
            secondRowContainer.touchDelegate = object : TouchDelegate(hitRect, musicIndicator) {
                override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
                    if (!state.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)) return false
                    return super.onTouchEvent(event)
                }
            }
        }
        // Keep the overrun plus on the watermark layer at the second row's top-left edge.
        secondRowContainer.addView(
            statusIndicator,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = 0
                topMargin = 0
            }
        )
        secondRowContainer.addView(
            pauseIndicatorBottom,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = -dp(12)
            }
        )
        thirdRowContainer.addView(thirdUnitLabel, watermarkLayoutParams())
        firstRowContainer.addView(firstDigits, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        secondRowContainer.addView(secondDigits, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        firstRowContainer.addView(smartFirstDigits, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        secondRowContainer.addView(smartSecondDigits, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        firstDigits.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateNativeDigitTransform(firstDigits, true)
        }
        secondDigits.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateNativeDigitTransform(secondDigits, false)
        }
        digitArea.addView(firstRowContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        digitArea.addView(secondRowContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(digitArea, FrameLayout.LayoutParams(-1, -1).apply {
            bottomMargin = dp(56)
        })


        bottomControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(2), 0, dp(2), 0)
        }
        seconds = digitRow().apply {
            text = "00"
            textSize = 17f
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        }
        // Third row uses the same renderer, with its own independent parameters.
        smartSeconds = smartDigitView()
        thirdRowContainer.addView(seconds, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        thirdRowContainer.addView(smartSeconds, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        bottomControls.addView(thirdRowContainer, LinearLayout.LayoutParams(0, dp(52), 1f))

        pauseButton = bottomButton("暂停") { toggleRunning() }
        resetButton = bottomButton("重置") { resetTimer() }
        bottomControls.addView(pauseButton, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        bottomControls.addView(resetButton, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        bottomControls.addView(bottomButton("设置") {
            startActivity(Intent(this, BigClockFullscreenSettingsActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_GROUP, group)
            })
        }, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        bottomControls.addView(bottomButton("退出") { finish() }, LinearLayout.LayoutParams(0, dp(48), 1.05f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
        root.addView(bottomControls, FrameLayout.LayoutParams(-1, dp(56), Gravity.BOTTOM))
        setContentView(root)

        // Smart mode uses the full row container as the drawing viewport. Native mode
        // keeps the original natural-size TextView geometry.
        updateSmartDigitLayoutMode()
        // Apply the user's exact font sizes and colors. No automatic fitting or safety clamp.
        applyDigitStyle(firstDigits, KEY_FIRST_NATIVE_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(secondDigits, KEY_SECOND_NATIVE_SIZE, KEY_SECOND_COLOR)
        applySmartDigitStyle(smartFirstDigits, 0, KEY_FIRST_SMART_SIZE, KEY_FIRST_COLOR)
        applySmartDigitStyle(smartSecondDigits, 1, KEY_SECOND_SMART_SIZE, KEY_SECOND_COLOR)
        applyThirdStyle(seconds)
        applySmartDigitStyle(smartSeconds, 2, KEY_THIRD_SMART_SIZE, KEY_THIRD_COLOR)
        applyRowBoundsAndMargins()
    }

    /**
     * Main digits use TextView's native text layout and glyph renderer.
     * Outline is a second native TextView draw pass using the same TextPaint.
     */
    private inner class FullscreenDigitTextView : TextView(this@BigClockFullscreenActivity) {
        var outlineEnabled = false
        var outlineColor: Int = Color.WHITE
        var outlineWidthPx: Float = 0f

        // Keep the TextView's own drawing area at the glyph's natural size.
        // FrameLayout remains responsible for clipping to the visible row bounds.
        // If AT_MOST were honored here, TextView would clip the glyph internally;
        // translating the view could never reveal the already-clipped portion.
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val value = text?.toString().orEmpty()
            val metrics = paint.fontMetrics
            // TextView's TextPaint.measureText() already includes letterSpacing (EM).
            // Do not add tracking a second time: that double-counts positive spacing
            // and makes negative spacing under-measure the line, clipping the last glyph.
            val desiredWidth = kotlin.math.ceil(SharedDigitLayout.measureNativeRunWidth(paint, value).toDouble()).toInt()
                .plus(paddingLeft + paddingRight)
                .coerceAtLeast(1)
            val desiredHeight = kotlin.math.ceil((metrics.descent - metrics.ascent).toDouble()).toInt()
                .plus(paddingTop + paddingBottom)
                .coerceAtLeast(1)
            // Keep native glyph bounds and initialize TextView's internal text Layout.
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(desiredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(desiredHeight, MeasureSpec.EXACTLY)
            )
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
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


    // Unit labels (分、秒、时) sit exactly on each row's lower-right edge.
    private fun watermarkLayoutParams() = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT).apply {
        rightMargin = 0
        bottomMargin = 0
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

    private fun digitRow() = FullscreenDigitTextView().apply {
        text = "00"
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        setSingleLine(true)
        setTextColor(0xFFBDBDBD.toInt())
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        setPadding(0, 0, 0, 0)
    }

    private fun smartDigitView() = DaysSinceLastCheckinView(this).apply {
        stableDigitHeightOverride = true
        digitOnlyLayoutOverride = true
        boundedHorizontalPaddingExpansionOverride = true
        habitName = ""
        footerText = ""
        cardBackgroundColor = Color.TRANSPARENT
        backgroundAlpha = 0
        footerColor = Color.TRANSPARENT
        activeColor = 0xFFBDBDBD.toInt()
        numberTextOverride = "00"
    }


    private fun applyDigitStyle(view: TextView, sizeKey: String, colorKey: String) {
        val configuredSp = state.getInt(sizeKey, 220).coerceAtLeast(1)
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, configuredSp.toFloat())
        val baseColor = state.getInt(colorKey, 0xFFBDBDBD.toInt())
        val opacityKey = if (sizeKey == KEY_FIRST_NATIVE_SIZE) KEY_FIRST_OPACITY else KEY_SECOND_OPACITY
        val opacity = state.getInt(opacityKey, 100).coerceIn(0, 100)
        val alpha = opacity * 255 / 100
        view.setTextColor(Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))

        val firstRow = sizeKey == KEY_FIRST_NATIVE_SIZE
        val familyKey = if (firstRow) KEY_FIRST_NATIVE_FONT_FAMILY else KEY_SECOND_NATIVE_FONT_FAMILY
        val weightKey = if (firstRow) KEY_FIRST_NATIVE_FONT_WEIGHT else KEY_SECOND_NATIVE_FONT_WEIGHT
        val modeKey = if (firstRow) KEY_FIRST_NATIVE_WEIGHT_MODE else KEY_SECOND_NATIVE_WEIGHT_MODE
        val spacingKey = if (firstRow) KEY_FIRST_NATIVE_LETTER_SPACING else KEY_SECOND_NATIVE_LETTER_SPACING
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
                view.post { updateNativeDigitTransform(view, firstRow) }
            }

        }
    }

    private fun resolveTypeface(
        familyKey: String,
        weightKey: String,
        modeKey: String,
        defaultWeight: Int
    ): Typeface {
        val family = state.getString(familyKey, "sans-serif-condensed") ?: "sans-serif-condensed"
        val mode = state.getInt(modeKey, 1).coerceIn(0, 1)
        return if (mode == 0) {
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

    private fun applyTypeface(
        view: TextView,
        familyKey: String,
        weightKey: String,
        modeKey: String,
        defaultWeight: Int
    ) {
        view.typeface = resolveTypeface(familyKey, weightKey, modeKey, defaultWeight)
    }

    private fun updateNativeDigitTransform(view: FullscreenDigitTextView, firstRow: Boolean) {
        if (!view.isLaidOut || view.width <= 0 || view.height <= 0) return
        // Fixed user-selected vertical scale; independent of changing digit content.
        val scaleKey = if (firstRow) KEY_FIRST_NATIVE_VERTICAL_SCALE else KEY_SECOND_NATIVE_VERTICAL_SCALE
        view.scaleX = 1f
        view.scaleY = state.getInt(scaleKey, 100).coerceIn(50, 150) / 100f
        val offsetKey = if (firstRow) KEY_FIRST_NATIVE_OFFSET else KEY_SECOND_NATIVE_OFFSET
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
        smartFirstDigits.requestLayout()
        smartSecondDigits.requestLayout()
        smartSeconds.requestLayout()
        firstDigits.post { updateNativeDigitTransform(firstDigits, true) }
        secondDigits.post { updateNativeDigitTransform(secondDigits, false) }
    }

    private fun applyGroupTitle() {
        val enabled = state.getBoolean(KEY_GROUP_TITLE_ENABLED, true)
        val cycleActive = mode == "down" &&
            state.getBoolean("down_cycle_master_enabled", false) &&
            (state.getString("down_cycle_mode_${group + 1}", "off") ?: "off") != "off"
        val downGroupNumber = if (cycleActive) arrayOf("①", "②", "③")[group] else arrayOf("一", "二", "三")[group]
        val label = when (mode) {
            "down" -> "倒" + downGroupNumber
            "up" -> "正" + arrayOf("一", "二", "三")[group]
            else -> state.getString("clock_city_name_${group + 1}", if (group == 0) "本地时间" else "") ?: ""
        }
        groupTitle.text = label.toCharArray().joinToString("\n")
        val size = state.getInt(KEY_GROUP_TITLE_SIZE, 24).coerceIn(10, 80)
        groupTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size.toFloat())
        val baseColor = state.getInt(KEY_GROUP_TITLE_COLOR, Color.WHITE)
        val opacity = state.getInt(KEY_GROUP_TITLE_OPACITY, 100).coerceIn(0, 100)
        groupTitle.setTextColor(Color.argb(opacity * 255 / 100, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))
        groupTitle.visibility = if (enabled && label.isNotBlank()) View.VISIBLE else View.GONE
        groupTitle.requestLayout()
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
        val displayOrder = if (state.getInt(KEY_TIME_ORDER, 0) == 1) listOf(0, 1, 2) else listOf(1, 2, 0)
        labels.forEachIndexed { index, label ->
            val unit = units.getOrNull(displayOrder[index]).orEmpty()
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

    private fun applyThirdStyle(view: FullscreenDigitTextView) {
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
            state.getInt(KEY_THIRD_NATIVE_SIZE, 17).coerceIn(10, 100).toFloat())
        val baseColor = state.getInt(KEY_THIRD_COLOR, 0xFFE0E0E0.toInt())
        val opacity = state.getInt(KEY_THIRD_OPACITY, 100).coerceIn(0, 100)
        view.setTextColor(Color.argb(opacity * 255 / 100, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))
        applyTypeface(view, KEY_THIRD_NATIVE_FONT_FAMILY, KEY_THIRD_NATIVE_FONT_WEIGHT, KEY_THIRD_NATIVE_WEIGHT_MODE, 400)
        view.letterSpacing = state.getFloat(KEY_THIRD_NATIVE_LETTER_SPACING, 0f).coerceIn(-0.5f, 0.5f)
        view.outlineEnabled = state.getBoolean(KEY_THIRD_OUTLINE_ENABLED, false)
        view.outlineColor = state.getInt(KEY_THIRD_OUTLINE_COLOR, Color.WHITE)
        view.outlineWidthPx = state.getInt(KEY_THIRD_OUTLINE_WIDTH, 2).coerceIn(0, 20) * resources.displayMetrics.density
        view.scaleY = state.getInt(KEY_THIRD_NATIVE_VERTICAL_SCALE, 100).coerceIn(50, 150) / 100f
        view.translationY = state.getInt(KEY_THIRD_NATIVE_OFFSET, 0) * resources.displayMetrics.density
        view.invalidate()
    }    

    private fun applySmartDigitStyle(
        view: DaysSinceLastCheckinView,
        rowIndex: Int,
        sizeKey: String,
        colorKey: String
    ) {
        val prefix = when (rowIndex) { 0 -> "first"; 1 -> "second"; else -> "third" }
        val defaultSize = if (rowIndex == 2) 17 else 220
        val configuredSp = state.getInt(sizeKey, defaultSize).coerceAtLeast(1)
        view.numberSizeLimitOverride = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            configuredSp.toFloat(),
            resources.displayMetrics
        )

        val defaultColor = if (rowIndex == 2) 0xFFE0E0E0.toInt() else 0xFFBDBDBD.toInt()
        val baseColor = state.getInt(colorKey, defaultColor)
        val opacityKey = when (rowIndex) {
            0 -> KEY_FIRST_OPACITY
            1 -> KEY_SECOND_OPACITY
            else -> KEY_THIRD_OPACITY
        }
        val opacity = state.getInt(opacityKey, 100).coerceIn(0, 100)
        view.activeColor = Color.argb(
            opacity * 255 / 100,
            Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)
        )

        val familyKey = when (rowIndex) {
            0 -> KEY_FIRST_SMART_FONT_FAMILY
            1 -> KEY_SECOND_SMART_FONT_FAMILY
            else -> KEY_THIRD_SMART_FONT_FAMILY
        }
        val weightKey = when (rowIndex) {
            0 -> KEY_FIRST_SMART_FONT_WEIGHT
            1 -> KEY_SECOND_SMART_FONT_WEIGHT
            else -> KEY_THIRD_SMART_FONT_WEIGHT
        }
        val modeKey = when (rowIndex) {
            0 -> KEY_FIRST_SMART_WEIGHT_MODE
            1 -> KEY_SECOND_SMART_WEIGHT_MODE
            else -> KEY_THIRD_SMART_WEIGHT_MODE
        }
        view.numberTypefaceOverride = resolveTypeface(
            familyKey, weightKey, modeKey, if (rowIndex == 2) 400 else 700
        )

        // This controls actual digit-ink padding in dp, not title/footer spacing.
        // A separate key preserves older saved profiles without reinterpreting percent values.
        view.digitOnlyLayoutOverride = true
        view.numberVerticalPaddingOverride = state.getInt(
            "fullscreen_" + prefix + "_smart_digit_vertical_padding_dp", 0
        ).coerceIn(-12, 12).toFloat()
        view.digitOnlyUpperPaddingPercentOverride = state.getInt(
            "fullscreen_" + prefix + "_smart_vertical_spacing_top_percent",
            state.getInt("fullscreen_" + prefix + "_smart_vertical_spacing_percent", 0)
        ).coerceIn(-30, 30) / 100f
        view.digitOnlyLowerPaddingPercentOverride = state.getInt(
            "fullscreen_" + prefix + "_smart_vertical_spacing_bottom_percent",
            state.getInt("fullscreen_" + prefix + "_smart_vertical_spacing_percent", 0)
        ).coerceIn(-30, 30) / 100f
        view.digitSpacingWeightOverride = state.getInt(
            "fullscreen_" + prefix + "_smart_digit_spacing_weight", 100
        ).coerceIn(-20, 100) / 100f
        view.digitWidthScaleOverride = state.getInt(
            "fullscreen_" + prefix + "_smart_digit_width_scale", 118
        ).coerceIn(50, 500) / 100f
        val letterSpacingKey = when (rowIndex) {
            0 -> KEY_FIRST_SMART_LETTER_SPACING
            1 -> KEY_SECOND_SMART_LETTER_SPACING
            else -> KEY_THIRD_SMART_LETTER_SPACING
        }
        view.letterSpacingOverride = state.getFloat(letterSpacingKey, 0f).coerceIn(-0.5f, 0.5f)
        view.horizontalPaddingOverride = state.getInt(
            KEY_SMART_HORIZONTAL_PADDING, 7
        ).coerceIn(-20, 20).toFloat()

        val outlineEnabledKey = when (rowIndex) {
            0 -> KEY_FIRST_OUTLINE_ENABLED
            1 -> KEY_SECOND_OUTLINE_ENABLED
            else -> KEY_THIRD_OUTLINE_ENABLED
        }
        val outlineColorKey = when (rowIndex) {
            0 -> KEY_FIRST_OUTLINE_COLOR
            1 -> KEY_SECOND_OUTLINE_COLOR
            else -> KEY_THIRD_OUTLINE_COLOR
        }
        val outlineWidthKey = when (rowIndex) {
            0 -> KEY_FIRST_OUTLINE_WIDTH
            1 -> KEY_SECOND_OUTLINE_WIDTH
            else -> KEY_THIRD_OUTLINE_WIDTH
        }
        view.numberOutlineEnabledOverride = state.getBoolean(outlineEnabledKey, false)
        view.numberOutlineColorOverride = state.getInt(outlineColorKey, Color.WHITE)
        view.numberOutlineWidthOverride = state.getInt(outlineWidthKey, 2).coerceIn(0, 20).toFloat()
        view.habitName = ""
        view.footerText = ""
        view.cardBackgroundColor = Color.TRANSPARENT
        view.backgroundAlpha = 0
        view.footerColor = Color.TRANSPARENT
        view.refresh()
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
            (System.currentTimeMillis() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0L) else 0L
        return (base + extra).coerceAtLeast(0L)
    }

    private fun remainingRaw(): Long {
        val base = state.getLong(key("base"), state.getLong(key("duration"), 0L))
        val extra = if (state.getBoolean(key("running"), false))
            (System.currentTimeMillis() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0L) else 0L
        return base - extra
    }

    private fun remaining(): Long = remainingRaw().coerceAtLeast(0L)

    private fun syncCountdownAlarm() {
        if (mode != "down") return
        if (state.getBoolean(key("running"), false)) {
            BigClockAlarmReceiver.schedule(this, group, remainingRaw())
        } else {
            BigClockAlarmReceiver.cancel(this, group)
        }
    }

    private fun startAnchorForTimePoint(field: String): Long {
        val timestamp = state.getLong(key(field), 0L)
        val delay = if (field == "start_at") (timestamp - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
        return System.currentTimeMillis() + delay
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
            val current = if (mode == "up") elapsed() else remainingRaw()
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
                .putLong(key("anchor"), if (resetZero) System.currentTimeMillis() else startAnchorForTimePoint("start_at"))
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
            val allowOvertimeResume = state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0) == 1 && savedBase < 0L
            val base = if (savedBase > 0L || allowOvertimeResume) savedBase else calculateFromTimePoint("target_at")
            if (base <= 0L && !allowOvertimeResume) {
                Toast.makeText(this, "目标时间已到，请重新设置或校准", Toast.LENGTH_SHORT).show()
                return
            }
            state.edit().putLong(key("base"), base)
                .putLong(key("anchor"), System.currentTimeMillis())
                .putBoolean(key("running"), true).apply()
        }
        syncTimer()
    }

    private fun resetTimer() {
        if (mode == "up") {
            // Reset elapsed display to zero while preserving the original start_at.
            state.edit().putLong(key("base"), 0L)
                .putLong(key("anchor"), System.currentTimeMillis())
                .putBoolean(key("reset_zero"), true)
                .putBoolean(key("running"), false).apply()
        } else if (mode == "down") {
            // Restore the original configured duration; keep target_at for Calibrate.
            val originalDuration = state.getLong(key("duration"), state.getLong(key("base"), 0L))
            state.edit().putLong(key("base"), originalDuration)
                .putLong(key("anchor"), System.currentTimeMillis())
                .putLong(key("alert_token"), Long.MIN_VALUE)
                .putBoolean(key("running"), false).apply()
        }
        syncTimer()
    }

    private fun syncTimer() {
        syncCountdownAlarm()
        BigClockWidgetProvider.updateAll(this)
        render()
    }

    private fun render() {
        val first: String
        val second: String
        val third: String?
        var overrun = false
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
                // Full-screen count-up always reserves H:M:S. Keep the hour field
                // visible as "00" below one hour so the two large rows never shift.
                first = String.format(Locale.getDefault(), "%02d", totalSeconds / 3600L)
                second = String.format(Locale.getDefault(), "%02d", (totalSeconds % 3600L) / 60L)
                third = String.format(Locale.getDefault(), "%02d", totalSeconds % 60L)
                pauseButton.visibility = View.VISIBLE
                resetButton.visibility = View.VISIBLE
                pauseButton.text = if (state.getBoolean(key("running"), false)) "暂停" else "继续"
            }
            else -> {
                BigClockAlarmReceiver.checkCountdown(this, group)
                val raw = remainingRaw()
                overrun = raw < 0L
                val ms = if (overrun) -raw else raw
                // Start overtime at 1+ immediately after zero; do not hold at 0+ for a second.
                val totalSeconds = if (overrun) (ms + 999L) / 1000L else ms / 1000L
                first = String.format(Locale.getDefault(), "%02d", totalSeconds / 3600L)
                second = String.format(Locale.getDefault(), "%02d", (totalSeconds % 3600L) / 60L)
                third = String.format(Locale.getDefault(), "%02d", totalSeconds % 60L)
                pauseButton.visibility = View.VISIBLE
                resetButton.visibility = View.VISIBLE
                pauseButton.text = if (state.getBoolean(key("running"), false)) "暂停" else "继续"
            }
        }
        val parts = listOf(first, second, third)
        val units = listOf("H", "M", "S")
        // The two supported layouts keep the H:M:S order intact and rotate its starting point.
        // Default is M:S:H; the alternative is H:M:S.
        val timeOrder = state.getInt(KEY_TIME_ORDER, 0)
        val displayOrder = if (timeOrder == 1) listOf(0, 1, 2) else listOf(1, 2, 0)
        val mergeHoursIntoMinutes = timeOrder == 0 &&
            state.getInt(KEY_FULLSCREEN_SCALE_MODE, 0) == 0 &&
            state.getBoolean(KEY_MERGE_HOUR_INTO_MINUTES, false)
        fun selectedPart(position: Int): String {
            if (mergeHoursIntoMinutes && position == 0) {
                val hours = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                val minutes = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                return String.format(Locale.getDefault(), "%02d", hours * 60L + minutes)
            }
            // Keep the third row in place, but clear the separate hour value
            // because it has already been included in the first-row total minutes.
            if (mergeHoursIntoMinutes && position == 2) return "00"
            return parts.getOrNull(displayOrder[position]).orEmpty()
        }
        firstDigits.text = selectedPart(0)
        secondDigits.text = selectedPart(1)
        smartFirstDigits.numberTextOverride = firstDigits.text?.toString().orEmpty()
        smartSecondDigits.numberTextOverride = secondDigits.text?.toString().orEmpty()
        // Full-screen pause/resume is represented by its existing center control; do not append a pause glyph.
        seconds.text = selectedPart(2)
        smartSeconds.numberTextOverride = seconds.text?.toString().orEmpty()

        // Smart adaptation is evaluated independently for each displayed segment.
        // Auto mode uses observed cadence; manual modes override all three trackers.
        val stabilityStrategy = state.getInt(KEY_SMART_ADAPT_STRATEGY, 0)
        val stabilityNow = System.currentTimeMillis()
        smartFirstDigits.stableDynamicLayoutOverride = digitStabilityTrackers[0].update(
            smartFirstDigits.numberTextOverride.orEmpty(), stabilityNow, stabilityStrategy
        )
        smartSecondDigits.stableDynamicLayoutOverride = digitStabilityTrackers[1].update(
            smartSecondDigits.numberTextOverride.orEmpty(), stabilityNow, stabilityStrategy
        )
        smartSeconds.stableDynamicLayoutOverride = digitStabilityTrackers[2].update(
            smartSeconds.numberTextOverride.orEmpty(), stabilityNow, stabilityStrategy
        )
        applyUnitWatermarkStyle(units)
        applyGroupTitle()
        val timerRunning = state.getBoolean(key("running"), false)
        val musicOn = mode == "down" &&
            state.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false) &&
            state.getBoolean(BigClockAlarmReceiver.soundEnabledKey(group), false)
        musicIndicator.visibility = if (musicOn) View.VISIBLE else View.INVISIBLE
        val alertActive = state.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)
        // When idle, let the second-row container receive the same taps as before.
        musicIndicator.isClickable = musicOn && alertActive
        musicIndicator.isFocusable = musicOn && alertActive
        val originalMusicColor = state.getInt("big_clock_alarm_music_color", 0xFF00C853.toInt())
        val orangePhase = (SystemClock.elapsedRealtime() / 1000L) % 2L == 0L
        musicIndicator.setTextColor(if (alertActive && orangePhase) 0xFFFF6A00.toInt() else originalMusicColor)
        musicIndicator.bringToFront()
        val watermarkSize = state.getInt(
            KEY_UNIT_WATERMARK_SIZE_FIRST_SECOND,
            state.getInt(KEY_UNIT_WATERMARK_SIZE, 24)
        ).coerceIn(10, 100).toFloat()
        fun stylePauseMarker(view: TextView, visibleKey: String, symbolKey: String, sizeKey: String, colorKey: String, opacityKey: String, offsetKey: String, defaultSymbol: String, defaultColor: Int, defaultOffset: Int) {
            view.text = state.getString(symbolKey, defaultSymbol) ?: defaultSymbol
            view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, state.getInt(sizeKey, 40).coerceIn(8, 160).toFloat())
            val color = state.getInt(colorKey, defaultColor)
            val alpha = state.getInt(opacityKey, 100).coerceIn(0, 100) * 255 / 100
            view.setTextColor(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)))
            view.translationY = dp(state.getInt(offsetKey, defaultOffset).coerceIn(-100, 100)).toFloat()
            val visible = state.getBoolean(KEY_PAUSE_MARKERS_ENABLED, true) &&
                state.getBoolean(visibleKey, true) && mode != "clock" && !timerRunning
            view.visibility = if (visible) View.VISIBLE else View.GONE
        }
        stylePauseMarker(pauseIndicatorTop, KEY_PAUSE_TOP_VISIBLE, KEY_PAUSE_TOP_SYMBOL, KEY_PAUSE_TOP_SIZE, KEY_PAUSE_TOP_COLOR, KEY_PAUSE_TOP_OPACITY, KEY_PAUSE_TOP_OFFSET, "▲", 0xFFF59E0B.toInt(), 0)
        stylePauseMarker(pauseIndicatorBottom, KEY_PAUSE_BOTTOM_VISIBLE, KEY_PAUSE_BOTTOM_SYMBOL, KEY_PAUSE_BOTTOM_SIZE, KEY_PAUSE_BOTTOM_COLOR, KEY_PAUSE_BOTTOM_OPACITY, KEY_PAUSE_BOTTOM_OFFSET, "▼", 0xFFF59E0B.toInt(), 0)

        val displayMode = state.getInt(KEY_FULLSCREEN_SCALE_MODE, 0).coerceIn(0, 2)
        val afterZeroMode = state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0)
        val targetAt = state.getLong("down_target_at_${group + 1}", 0L)
        val completionToken = if (targetAt > 0L) targetAt
            else state.getLong("down_anchor_${group + 1}", 0L)
        // Keep the original overtime plus marker; it is independent of pause-symbol settings.
        val statusSymbol = if (mode == "down" && overrun && afterZeroMode == 1) "+" else ""
        statusIndicator.text = statusSymbol
        statusIndicator.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            state.getInt(KEY_OVERRUN_PLUS_SIZE, 24).coerceIn(8, 160).toFloat()
        )
        val plusColor = state.getInt(KEY_OVERRUN_PLUS_COLOR, 0xFFBDBDBD.toInt())
        val plusAlpha = state.getInt(KEY_OVERRUN_PLUS_OPACITY, 100).coerceIn(0, 100) * 255 / 100
        statusIndicator.setTextColor(Color.argb(plusAlpha, Color.red(plusColor), Color.green(plusColor), Color.blue(plusColor)))
        val plusEnabled = state.getBoolean(KEY_OVERRUN_PLUS_VISIBLE, true)
        statusIndicator.visibility = if (statusSymbol.isNotEmpty() && plusEnabled) View.VISIBLE else View.GONE

        // "00" is a valid displayed value; hide only a genuinely absent segment.
        val hasThird = !seconds.text.isNullOrEmpty()
        val smartMode = state.getBoolean(KEY_SMART_ADAPT, true)
        seconds.visibility = if (!smartMode && hasThird) View.VISIBLE else View.GONE
        smartSeconds.visibility = if (smartMode && hasThird) View.VISIBLE else View.GONE
        updateSmartDigitLayoutMode()
        applyDigitStyle(firstDigits, KEY_FIRST_NATIVE_SIZE, KEY_FIRST_COLOR)
        applyDigitStyle(secondDigits, KEY_SECOND_NATIVE_SIZE, KEY_SECOND_COLOR)
        applySmartDigitStyle(smartFirstDigits, 0, KEY_FIRST_SMART_SIZE, KEY_FIRST_COLOR)
        applySmartDigitStyle(smartSecondDigits, 1, KEY_SECOND_SMART_SIZE, KEY_SECOND_COLOR)
        applyThirdStyle(seconds)
        applySmartDigitStyle(smartSeconds, 2, KEY_THIRD_SMART_SIZE, KEY_THIRD_COLOR)
        val dimPausedDigits = state.getBoolean(KEY_DIM_DIGITS_WHEN_PAUSED, false) && mode != "clock" && !timerRunning
        val digitAlpha = if (dimPausedDigits) 0.42f else 1f
        firstDigits.alpha = digitAlpha
        secondDigits.alpha = digitAlpha
        smartFirstDigits.alpha = digitAlpha
        smartSecondDigits.alpha = digitAlpha
        seconds.alpha = digitAlpha
        smartSeconds.alpha = digitAlpha
    }

    override fun onResume() {
        super.onResume()
        if (::bottomControls.isInitialized) applyImmersiveMode()
        if (::firstDigits.isInitialized && ::secondDigits.isInitialized) {
            // Re-render from the active native/smart preference set when returning
            // from settings. Avoid applying the legacy shared font keys here.
            render()
            applyRowBoundsAndMargins()
        }
        syncCountdownAlarm()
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
        const val KEY_TAP_TO_TOGGLE = "fullscreen_tap_first_second_toggle" // Legacy setting; retained for migration.
        const val KEY_TAP_FIRST_ROW = "fullscreen_tap_first_row_toggle"
        const val KEY_TAP_SECOND_ROW = "fullscreen_tap_second_row_toggle"
        const val KEY_TAP_THIRD_ROW = "fullscreen_tap_third_row_toggle"
        const val KEY_TOUCH_FIRST_UPPER_ACTION = "fullscreen_touch_first_upper_action"
        const val KEY_TOUCH_FIRST_LOWER_ACTION = "fullscreen_touch_first_lower_action"
        const val KEY_TOUCH_SECOND_ACTION = "fullscreen_touch_second_action"
        const val KEY_TOUCH_SECOND_LOWER_ACTION = "fullscreen_touch_second_lower_action"
        const val KEY_TOUCH_THIRD_ACTION = "fullscreen_touch_third_action"
        const val KEY_PAUSE_MARKERS_ENABLED = "fullscreen_pause_markers_enabled"
        const val KEY_PAUSE_TOP_VISIBLE = "fullscreen_pause_top_visible"
        const val KEY_PAUSE_TOP_SYMBOL = "fullscreen_pause_top_symbol"
        const val KEY_PAUSE_TOP_SIZE = "fullscreen_pause_top_size"
        const val KEY_PAUSE_TOP_COLOR = "fullscreen_pause_top_color"
        const val KEY_PAUSE_TOP_OPACITY = "fullscreen_pause_top_opacity"
        const val KEY_PAUSE_TOP_OFFSET = "fullscreen_pause_top_offset"
        const val KEY_PAUSE_BOTTOM_VISIBLE = "fullscreen_pause_bottom_visible"
        const val KEY_PAUSE_BOTTOM_SYMBOL = "fullscreen_pause_bottom_symbol"
        const val KEY_PAUSE_BOTTOM_SIZE = "fullscreen_pause_bottom_size"
        const val KEY_PAUSE_BOTTOM_COLOR = "fullscreen_pause_bottom_color"
        const val KEY_PAUSE_BOTTOM_OPACITY = "fullscreen_pause_bottom_opacity"
        const val KEY_PAUSE_BOTTOM_OFFSET = "fullscreen_pause_bottom_offset"
        const val KEY_DIM_DIGITS_WHEN_PAUSED = "fullscreen_dim_digits_when_paused"
        const val ACTION_NONE = 0
        const val ACTION_PAUSE = 1
        const val ACTION_IMMERSIVE = 2
        const val KEY_FIRST_SIZE = "fullscreen_first_font_sp"
        const val KEY_FIRST_NATIVE_SIZE = "fullscreen_first_native_font_sp"
        const val KEY_SECOND_NATIVE_SIZE = "fullscreen_second_native_font_sp"
        const val KEY_THIRD_NATIVE_SIZE = "fullscreen_third_native_font_sp"
        const val KEY_FIRST_SMART_SIZE = "fullscreen_first_smart_font_sp"
        const val KEY_SECOND_SMART_SIZE = "fullscreen_second_smart_font_sp"
        const val KEY_THIRD_SMART_SIZE = "fullscreen_third_smart_font_sp"
        const val KEY_FIRST_NATIVE_OFFSET = "fullscreen_first_native_vertical_offset_dp"
        const val KEY_SECOND_NATIVE_OFFSET = "fullscreen_second_native_vertical_offset_dp"
        const val KEY_THIRD_NATIVE_OFFSET = "fullscreen_third_native_vertical_offset_dp"
        const val KEY_FIRST_SMART_LETTER_SPACING = "fullscreen_first_smart_letter_spacing"
        const val KEY_SECOND_SMART_LETTER_SPACING = "fullscreen_second_smart_letter_spacing"
        const val KEY_THIRD_SMART_LETTER_SPACING = "fullscreen_third_smart_letter_spacing"
        const val KEY_FIRST_NATIVE_LETTER_SPACING = "fullscreen_first_native_letter_spacing"
        const val KEY_SECOND_NATIVE_LETTER_SPACING = "fullscreen_second_native_letter_spacing"
        const val KEY_THIRD_NATIVE_LETTER_SPACING = "fullscreen_third_native_letter_spacing"
        const val KEY_FIRST_NATIVE_DISPLAY_MODE = "fullscreen_first_native_display_mode"
        const val KEY_SECOND_NATIVE_DISPLAY_MODE = "fullscreen_second_native_display_mode"
        const val KEY_THIRD_NATIVE_DISPLAY_MODE = "fullscreen_third_native_display_mode"
        const val KEY_FIRST_NATIVE_VERTICAL_SCALE = "fullscreen_first_native_vertical_scale"
        const val KEY_SECOND_NATIVE_VERTICAL_SCALE = "fullscreen_second_native_vertical_scale"
        const val KEY_THIRD_NATIVE_VERTICAL_SCALE = "fullscreen_third_native_vertical_scale"
        const val KEY_SECOND_SIZE = "fullscreen_second_font_sp"
        const val KEY_FIRST_COLOR = "fullscreen_first_font_color"
        const val KEY_FIRST_OPACITY = "fullscreen_first_font_opacity"
        const val KEY_FIRST_NATIVE_FONT_FAMILY = "fullscreen_first_native_font_family"
        const val KEY_FIRST_SMART_FONT_FAMILY = "fullscreen_first_smart_font_family"
        const val KEY_FIRST_NATIVE_FONT_WEIGHT = "fullscreen_first_native_font_weight"
        const val KEY_FIRST_SMART_FONT_WEIGHT = "fullscreen_first_smart_font_weight"
        const val KEY_FIRST_NATIVE_WEIGHT_MODE = "fullscreen_first_native_weight_mode"
        const val KEY_FIRST_SMART_WEIGHT_MODE = "fullscreen_first_smart_weight_mode"
        const val KEY_FIRST_FONT_FAMILY = "fullscreen_first_font_family"
        const val KEY_FIRST_FONT_WEIGHT = "fullscreen_first_font_weight"
        const val KEY_FIRST_WEIGHT_MODE = "fullscreen_first_weight_mode"
        const val KEY_FIRST_LETTER_SPACING = "fullscreen_first_letter_spacing"
        const val KEY_FIRST_OUTLINE_ENABLED = "fullscreen_first_outline_enabled"
        const val KEY_FIRST_OUTLINE_COLOR = "fullscreen_first_outline_color"
        const val KEY_FIRST_OUTLINE_WIDTH = "fullscreen_first_outline_width"
        const val KEY_SECOND_COLOR = "fullscreen_second_font_color"
        const val KEY_SECOND_OPACITY = "fullscreen_second_font_opacity"
        const val KEY_SECOND_NATIVE_FONT_FAMILY = "fullscreen_second_native_font_family"
        const val KEY_SECOND_SMART_FONT_FAMILY = "fullscreen_second_smart_font_family"
        const val KEY_SECOND_NATIVE_FONT_WEIGHT = "fullscreen_second_native_font_weight"
        const val KEY_SECOND_SMART_FONT_WEIGHT = "fullscreen_second_smart_font_weight"
        const val KEY_SECOND_NATIVE_WEIGHT_MODE = "fullscreen_second_native_weight_mode"
        const val KEY_SECOND_SMART_WEIGHT_MODE = "fullscreen_second_smart_weight_mode"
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
        const val KEY_THIRD_NATIVE_FONT_FAMILY = "fullscreen_third_native_font_family"
        const val KEY_THIRD_SMART_FONT_FAMILY = "fullscreen_third_smart_font_family"
        const val KEY_THIRD_NATIVE_FONT_WEIGHT = "fullscreen_third_native_font_weight"
        const val KEY_THIRD_SMART_FONT_WEIGHT = "fullscreen_third_smart_font_weight"
        const val KEY_THIRD_NATIVE_WEIGHT_MODE = "fullscreen_third_native_weight_mode"
        const val KEY_THIRD_SMART_WEIGHT_MODE = "fullscreen_third_smart_weight_mode"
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
        const val KEY_TIME_ORDER = "fullscreen_time_order" // 0 = M:S:H (default), 1 = H:M:S
        const val KEY_MERGE_HOUR_INTO_MINUTES = "fullscreen_merge_hour_into_minutes"
        const val KEY_SMART_ADAPT = "fullscreen_smart_adapt_enabled"
        const val KEY_FULLSCREEN_SCALE_MODE = "fullscreen_scale_mode" // 0 = 满屏, 1 = 超满屏, 2 = 次满屏
        const val KEY_OVERRUN_PLUS_VISIBLE = "fullscreen_overrun_plus_visible"
        const val KEY_OVERRUN_PLUS_COLOR = "fullscreen_overrun_plus_color"
        const val KEY_OVERRUN_PLUS_SIZE = "fullscreen_overrun_plus_size"
        const val KEY_OVERRUN_PLUS_OPACITY = "fullscreen_overrun_plus_opacity"
        const val KEY_SMART_ADAPT_STRATEGY = "fullscreen_smart_adapt_strategy"
        const val KEY_SMART_HORIZONTAL_PADDING = "fullscreen_smart_horizontal_padding_dp"
        const val KEY_FIRST_BOUNDS_DEBUG = "fullscreen_first_bounds_debug"
        const val KEY_SECOND_BOUNDS_DEBUG = "fullscreen_second_bounds_debug"
        const val KEY_THIRD_BOUNDS_DEBUG = "fullscreen_third_bounds_debug"
        const val KEY_GROUP_TITLE_ENABLED = "fullscreen_group_title_enabled"
        const val KEY_GROUP_TITLE_SIZE = "fullscreen_group_title_size"
        const val KEY_GROUP_TITLE_OPACITY = "fullscreen_group_title_opacity"
        const val KEY_GROUP_TITLE_COLOR = "fullscreen_group_title_color"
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
