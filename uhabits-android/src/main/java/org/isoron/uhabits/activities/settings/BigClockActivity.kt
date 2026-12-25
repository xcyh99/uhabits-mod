package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.net.Uri
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.TouchDelegate
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.graphics.drawable.GradientDrawable
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.callbacks.OnColorPickedCallback
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

/** One desktop widget containing three modes, each with three independent groups. */
class BigClockActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    // A widget-launched detail page must retain that widget's independent selection.
    // The provider itself resolves linked widgets to the shared selection.
    private fun selectionWidgetId() = appWidgetId
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var clock: TextClock
    private lateinit var value: TextView
    private lateinit var musicIndicator: TextView
    private lateinit var details: TextView
    private lateinit var editor: LinearLayout
    private lateinit var modeButtons: List<TextView>
    private lateinit var groupButtons: List<TextView>
    private var mode = "clock"
    private var group = 0
    private var appWidgetId = -1
    private var cityName: AutoCompleteTextView? = null
    private var durationFields: List<EditText> = emptyList()
    private var lastFinishedKey = ""
    private var lastMasterSoundEnabled: Boolean? = null
    private var lastCycleMasterEnabled: Boolean? = null
    private var lastRenderedCycleCount: Int = -1

    private val ticker = object : Runnable {
        override fun run() {
            refreshSelectionFromSharedState()
            render()
            handler.postDelayed(this, nextTickerDelay())
        }
    }

    private fun nextTickerDelay(): Long =
        (1000L - (System.currentTimeMillis() % 1000L)).coerceAtLeast(1L)

    /** Bright, saturated complementary hue for the countdown sound indicator colon. */
    private fun refreshSelectionFromSharedState() {
        val nextMode = BigClockWidgetProvider.getSelectedMode(this, selectionWidgetId())
        val nextGroup = BigClockWidgetProvider.getSelectedGroup(this, selectionWidgetId(), nextMode)
        if (nextMode != mode || nextGroup != group) {
            mode = nextMode
            group = nextGroup
            rebuildEditor()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "大字钟"
        migrateLegacyState()
        org.isoron.uhabits.notifications.BigClockTimebase.migrateLegacyAnchors(this)
        applyWidgetSelection(intent)
        buildPage()
        rebuildEditor()
        render()
    }

    private fun applyWidgetSelection(openIntent: android.content.Intent) {
        appWidgetId = openIntent.getIntExtra(BigClockWidgetProvider.EXTRA_APPWIDGET_ID, -1)
        val requestedMode = openIntent.getStringExtra(EXTRA_OPEN_MODE)?.takeIf { it in setOf("clock", "up", "down") }
        mode = requestedMode ?: BigClockWidgetProvider.getSelectedMode(this, selectionWidgetId())
        val requestedGroup = openIntent.getIntExtra(EXTRA_OPEN_GROUP, -1)
        group = if (requestedGroup in 0..2) requestedGroup
            else BigClockWidgetProvider.getSelectedGroup(this, selectionWidgetId(), mode)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyWidgetSelection(intent)
        rebuildEditor()
        render()
    }

    private fun isDarkTheme() =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun primaryColor(): Int = if (androidx.core.graphics.ColorUtils.calculateLuminance(
        org.isoron.uhabits.utils.StyledResources(this).getColor(R.attr.contrast0)) < .5) Color.WHITE else Color.BLACK
    private fun secondaryColor(): Int = if (primaryColor() == Color.WHITE) Color.LTGRAY else Color.DKGRAY

    private fun buildPage() {
        val primary = primaryColor()
        val secondary = secondaryColor()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
            setBackgroundColor(org.isoron.uhabits.utils.StyledResources(this@BigClockActivity).getColor(R.attr.contrast0))
        }
        root.addView(TextView(this).apply {
            text = "大字钟"
            textSize = 24f
            setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD))
            setTextColor(primary)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(2))
        })
        root.addView(TextView(this).apply {
            text = "世界时间 · 正计时 · 倒计时"
            textSize = 12f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(10))
        })
        val settingsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        settingsRow.addView(Button(this).apply {
            text = "组件设置"
            setOnClickListener { startActivity(android.content.Intent(this@BigClockActivity, BigClockWidgetSettingsActivity::class.java)) }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(5) })
        settingsRow.addView(Button(this).apply {
            text = "页面设置"
            setOnClickListener { startActivity(android.content.Intent(this@BigClockActivity, BigClockPageSettingsActivity::class.java)) }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
        settingsRow.addView(Button(this).apply {
            text = "全屏设置"
            isAllCaps = false
            setOnClickListener {
                startActivity(android.content.Intent(this@BigClockActivity, BigClockFullscreenSettingsActivity::class.java))
            }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(3) })
        root.addView(settingsRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        modeButtons = listOf("时" to "clock", "正" to "up", "倒" to "down").map { (label, key) ->
            TextView(this).apply {
                text = label
                textSize = 17f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener { selectMode(key) }
                setOnLongClickListener {
                    if (key == "up" || key == "down") {
                        startActivity(android.content.Intent(this@BigClockActivity, FloatingTimerManagementActivity::class.java)
                            .putExtra(FloatingTimerService.EXTRA_MODE, key)
                            .putExtra(FloatingTimerService.EXTRA_GROUP, group))
                        true
                    } else false
                }
            }.also { modes.addView(it, LinearLayout.LayoutParams(0, dp(46), 1f)) }
        }
        root.addView(modes)

        val groupRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        groupButtons = (0..2).map { index ->
            TextView(this).apply {
                text = (index + 1).toString()
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(5), dp(5), dp(5))
                setOnClickListener { selectGroup(index) }
            }.also { groupRow.addView(it, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginStart = dp(3); marginEnd = dp(3) }) }
        }
        root.addView(groupRow)

        clock = TextClock(this).apply {
            format12Hour = "h:mm:ss a"
            format24Hour = "HH:mm:ss"
            textSize = 58f
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
            setTextColor(primary)
            maxLines = 1
        }
        value = TextView(this).apply {
            textSize = 58f
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
            setTextColor(primary)
            maxLines = 1
        }
        details = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(secondary)
            setPadding(0, dp(4), 0, dp(14))
        }
        musicIndicator = TextView(this).apply {
            text = "♫"
            textSize = 30f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
            isClickable = false
            isFocusable = false
            setOnClickListener {
                if (state.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)) {
                    BigClockAlarmReceiver.stopAlert(this@BigClockActivity)
                    setTextColor(state.getInt("big_clock_alarm_music_color", 0xFF00C853.toInt()))
                }
            }
        }
        val valueFrame = FrameLayout(this).apply {
            addView(value, FrameLayout.LayoutParams(-1, dp(108)))
            addView(musicIndicator, FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT or Gravity.CENTER_VERTICAL))
        }
        root.addView(clock, LinearLayout.LayoutParams(-1, dp(108)))
        root.addView(valueFrame, LinearLayout.LayoutParams(-1, dp(108)))
        root.addView(details, LinearLayout.LayoutParams(-1, -2))

        editor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(editor, LinearLayout.LayoutParams(-1, -2))

        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
        valueFrame.post {
            val iconRect = Rect()
            musicIndicator.getHitRect(iconRect)
            val hitRect = Rect(iconRect)
            // Double both dimensions: add half the original width/height on each side.
            hitRect.inset(-iconRect.width() / 2, -iconRect.height() / 2)

            // Keep the enlarged target centered on the glyph, but never let it
            // steal a tap on the actual time digits.
            valueFrame.touchDelegate = object : TouchDelegate(hitRect, musicIndicator) {
                private var tracking = false
                private var downX = 0f
                private var downY = 0f

                private fun isOnDigits(x: Float, y: Float): Boolean {
                    val textWidth = value.paint.measureText(value.text?.toString().orEmpty())
                        .coerceAtMost(value.width.toFloat())
                    val metrics = value.paint.fontMetrics
                    val textHeight = metrics.descent - metrics.ascent
                    val left = value.left + (value.width - textWidth) / 2f
                    val top = value.top + (value.height - textHeight) / 2f
                    return x >= left && x <= left + textWidth &&
                        y >= top && y <= top + textHeight
                }

                override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
                    if (!state.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)) {
                        tracking = false
                        return false
                    }
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            tracking = hitRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !iconRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !isOnDigits(event.x, event.y)
                            return false
                        }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            if (tracking && (kotlin.math.abs(event.x - downX) > dp(8) ||
                                    kotlin.math.abs(event.y - downY) > dp(8))) tracking = false
                            return false
                        }
                        android.view.MotionEvent.ACTION_UP -> {
                            val shouldClick = tracking &&
                                hitRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !isOnDigits(event.x, event.y)
                            tracking = false
                            if (shouldClick) {
                                musicIndicator.performClick()
                                return true
                            }
                        }
                        android.view.MotionEvent.ACTION_CANCEL -> tracking = false
                    }
                    return false
                }
            }
        }
    }

    private fun selectMode(next: String) {
        mode = next
        BigClockWidgetProvider.saveSelectedMode(this, selectionWidgetId(), mode)
        group = BigClockWidgetProvider.getSelectedGroup(this, selectionWidgetId(), mode)
        rebuildEditor()
        render()
        BigClockWidgetProvider.updateAll(this)
    }

    private fun selectGroup(index: Int) {
        group = index.coerceIn(0, 2)
        BigClockWidgetProvider.saveSelectedGroup(this, selectionWidgetId(), mode, group)
        rebuildEditor()
        render()
        BigClockWidgetProvider.updateAll(this)
    }

    private fun rebuildEditor() {
        val primary = primaryColor()
        val secondary = secondaryColor()
        lastMasterSoundEnabled = state.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false)
        modeButtons.forEachIndexed { index, button ->
            val active = listOf("clock", "up", "down")[index] == mode
            button.setTextColor(if (active) primary else secondary)
            button.background = if (active) selectionOutline() else null
        }
        groupButtons.forEachIndexed { index, button ->
            val active = index == group
            button.setTextColor(if (active) primary else secondary)
            button.background = if (active) selectionOutline() else null
        }
        editor.removeAllViews()
        when (mode) {
            "clock" -> buildCityEditor(primary, secondary)
            "up" -> buildStopwatchEditor(primary, secondary)
            else -> buildCountdownEditor(primary, secondary)
        }

        if (mode == "clock") {
            addCompactButtonRow(
                "全屏", { openFullscreen() },
                "保存第${group + 1}组城市", { saveCity() },
                firstEmphasisColor = 0xFF2878D0.toInt(),
                rowHeightDp = 48
            )
        }

        if (mode == "clock" || mode == "up" || mode == "down") {
            val floatingPrefs = getSharedPreferences("floating_timer_multi", MODE_PRIVATE)
            val matchingId = floatingPrefs.getStringSet("ids", emptySet())?.firstOrNull {
                floatingPrefs.getString("clock_" + it + "_mode", "down") == mode &&
                    floatingPrefs.getInt("clock_" + it + "_group", 0) == group
            }
            var visible = matchingId?.let { floatingPrefs.getBoolean("clock_" + it + "_visible", false) } ?: false
            val afterZero = state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0).coerceIn(0, 1)
            val activeModeColor = 0xFF35C759.toInt()
            val inactiveModeColor = 0xFF888888.toInt()
            val buttonRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            // Row 1: floating-clock settings on the left; visibility toggle on the right.
            val firstButtonRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            firstButtonRow.addView(compactButton("设置本组悬浮时钟") {
                startActivity(android.content.Intent(this, FloatingTimerManagementActivity::class.java)
                    .putExtra(FloatingTimerService.EXTRA_MODE, mode)
                    .putExtra(FloatingTimerService.EXTRA_GROUP, group))
            }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(4) })

            lateinit var visibilityButton: Button
            fun updateVisibilityButtonStyle() {
                visibilityButton.text = if (visible) "已显示本组悬浮时钟" else "已隐藏本组悬浮时钟"
                visibilityButton.background = GradientDrawable().apply {
                    setColor(
                        if (visible) Color.argb(if (isDarkTheme()) 48 else 28, 0, 200, 83)
                        else if (isDarkTheme()) 0xFF29262F.toInt() else 0xFFF5F2F8.toInt()
                    )
                    cornerRadius = dp(7).toFloat()
                    setStroke(
                        dp(if (visible) 2 else 2),
                        if (visible) 0xFF00C853.toInt() else 0xFF999999.toInt()
                    )
                }
                visibilityButton.setTextColor(if (visible) 0xFF00C853.toInt() else primaryColor())
                visibilityButton.highlightColor = Color.TRANSPARENT
            }
            visibilityButton = compactButton(if (visible) "已显示本组悬浮时钟" else "已隐藏本组悬浮时钟") {
                // Overlay permission must be checked before starting the service. On devices
                // that deny TYPE_APPLICATION_OVERLAY, starting the service alone only leaves
                // the user on this app page with no visible floating clock.
                if (!Settings.canDrawOverlays(this@BigClockActivity)) {
                    Toast.makeText(this@BigClockActivity, "请先允许十字习惯显示悬浮窗", Toast.LENGTH_LONG).show()
                    runCatching {
                        startActivity(android.content.Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        ))
                    }
                    return@compactButton
                }
                val action = if (visible) FloatingTimerService.ACTION_HIDE else FloatingTimerService.ACTION_SHOW
                val intent = android.content.Intent(this@BigClockActivity, FloatingTimerService::class.java)
                    .setAction(action)
                    .putExtra(FloatingTimerService.EXTRA_ID, matchingId)
                    .putExtra(FloatingTimerService.EXTRA_MODE, mode)
                    .putExtra(FloatingTimerService.EXTRA_GROUP, group)
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                    visible = !visible
                    updateVisibilityButtonStyle()
                } catch (error: Exception) {
                    Toast.makeText(this@BigClockActivity, "悬浮时钟启动失败：" + (error.message ?: "请检查系统权限"), Toast.LENGTH_LONG).show()
                }
            }
            updateVisibilityButtonStyle()
            firstButtonRow.addView(visibilityButton, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                marginStart = dp(4)
            })
            buttonRows.addView(firstButtonRow, LinearLayout.LayoutParams(-1, dp(40)).apply {
                topMargin = dp(3)
                bottomMargin = dp(3)
            })

            // Row 2: after-zero behavior stays left-aligned; the right cell is reserved.
            val secondButtonRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val afterZeroButton = compactButton("归零停止继续运行") {
                state.edit().putInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, if (afterZero == 0) 1 else 0).apply()
                rebuildEditor()
                render()
                BigClockWidgetProvider.updateAll(this@BigClockActivity)
            }
            // Keep the two four-character actions adjacent and color each complete label.
            val afterZeroLabels = android.text.SpannableString("归零停止继续运行")
            afterZeroLabels.setSpan(
                android.text.style.ForegroundColorSpan(if (afterZero == 0) activeModeColor else inactiveModeColor),
                0, 4, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            afterZeroLabels.setSpan(
                android.text.style.ForegroundColorSpan(if (afterZero == 1) activeModeColor else inactiveModeColor),
                4, 8, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            afterZeroButton.text = afterZeroLabels
            secondButtonRow.addView(afterZeroButton, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                marginEnd = dp(4)
            })
            if (mode == "down") {
                val soundKey = BigClockAlarmReceiver.soundEnabledKey(group)
                var soundEnabled = state.getBoolean(soundKey, false)
                val masterSoundEnabled = state.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false)
                lateinit var soundButton: Button
                fun refreshSoundButton() {
                    soundButton.text = "倒${group + 1} 闹钟声音：${if (soundEnabled) "开启" else "关闭"}"
                    soundButton.isEnabled = masterSoundEnabled
                    soundButton.alpha = if (masterSoundEnabled) 1f else 0.45f
                    soundButton.background = GradientDrawable().apply {
                        setColor(if (masterSoundEnabled && soundEnabled) Color.argb(if (isDarkTheme()) 48 else 28, 0, 200, 83)
                            else if (isDarkTheme()) 0xFF29262F.toInt() else 0xFFF5F2F8.toInt())
                        cornerRadius = dp(7).toFloat()
                        setStroke(dp(if (masterSoundEnabled && soundEnabled) 2 else 1),
                            if (!masterSoundEnabled) 0xFF888888.toInt()
                            else if (soundEnabled) 0xFF00C853.toInt()
                            else if (isDarkTheme()) 0xFF514B5B.toInt() else 0xFFD9D1E2.toInt())
                    }
                    soundButton.setTextColor(if (!masterSoundEnabled) 0xFF888888.toInt()
                        else if (soundEnabled) 0xFF00C853.toInt() else primaryColor())
                }
                soundButton = compactButton("倒${group + 1} 闹钟声音：关闭") {
                    if (!masterSoundEnabled) return@compactButton
                    soundEnabled = !soundEnabled
                    state.edit().putBoolean(soundKey, soundEnabled).apply()
                    refreshSoundButton()
                    render()
                    BigClockWidgetProvider.updateAll(this@BigClockActivity)
                    try {
                        val refreshIntent = android.content.Intent(this@BigClockActivity, FloatingTimerService::class.java)
                            .setAction(FloatingTimerService.ACTION_REFRESH)
                        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(refreshIntent) else startService(refreshIntent)
                    } catch (_: Exception) {}
                }
                refreshSoundButton()
                secondButtonRow.addView(soundButton, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    marginStart = dp(4)
                })
            } else {
                secondButtonRow.addView(View(this), LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    marginStart = dp(4)
                })
            }
            buttonRows.addView(secondButtonRow, LinearLayout.LayoutParams(-1, dp(40)).apply {
                topMargin = dp(3)
                bottomMargin = dp(3)
            })
            editor.addView(buttonRows, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun buildCityEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组城市时间", primary))
        cityName = AutoCompleteTextView(this).apply {
            hint = "输入城市名称，例如：旧金山"
            setTextColor(primary)
            setHintTextColor(secondary)
            threshold = 1
            setSingleLine(true)
            setText(state.getString(key("city_name"), if (group == 0) "本地时间" else ""))
            val cities = CITY_OPTIONS.map { it.name }
            setAdapter(object : ArrayAdapter<String>(
                this@BigClockActivity, android.R.layout.simple_dropdown_item_1line, cities
            ) {
                private fun row(position: Int): TextView = TextView(this@BigClockActivity).apply {
                    text = getItem(position)
                    textSize = 16f
                    setTextColor(primary)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setBackgroundColor(if (isDarkTheme()) 0xFF303238.toInt() else Color.WHITE)
                }
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                    row(position)
                override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                    row(position)
            })
        }
        val cityInputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        cityInputRow.addView(cityName, LinearLayout.LayoutParams(0, dp(48), 1f))
        cityInputRow.addView(compactButton("历史", action = { showCityHistory() }),
            LinearLayout.LayoutParams(dp(58), dp(48)).apply { marginStart = dp(4) })
        editor.addView(cityInputRow, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(3); bottomMargin = dp(3) })
        editor.addView(TextView(this).apply {
            text = "选择城市后自动匹配当地时区，无需填写时区。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(4), dp(3), dp(4), dp(6))
        })
    }

    private fun saveCity() {
        val typedName = cityName?.text?.toString()?.trim().orEmpty()
        if (typedName.isBlank()) {
            Toast.makeText(this, "请输入城市名称", Toast.LENGTH_SHORT).show()
            return
        }
        val option = CITY_OPTIONS.firstOrNull { it.name.equals(typedName, true) }
            ?: CITY_OPTIONS.firstOrNull { it.name.startsWith(typedName, true) }
        val oldName = state.getString(key("city_name"), "") ?: ""
        val oldZone = state.getString(key("city_zone"), "") ?: ""
        val zone = when {
            typedName == "本地时间" -> TimeZone.getDefault().id
            option != null -> option.zone
            typedName == oldName && oldZone.isNotBlank() -> oldZone
            else -> null
        }
        if (zone == null) {
            cityName?.showDropDown()
            Toast.makeText(this, "请从自动补全列表中选择一个城市", Toast.LENGTH_LONG).show()
            return
        }
        val displayName = option?.name ?: typedName
        state.edit().putString(key("city_name"), displayName).putString(key("city_zone"), zone).apply()
        addCityHistory(displayName, zone)
        sync()
        Toast.makeText(this, "已保存：$displayName", Toast.LENGTH_SHORT).show()
    }

    private fun buildStopwatchEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组正计时", primary))
        addTimePointButtonWithHistory(
            timePointButtonText("start_at", "选择起始时间"),
            { chooseDateTime("start_at", "正计时起始时间") },
            { showTargetHistory() }
        )
        editor.addView(label("从设定的时间点累计到现在", secondary))
        addCompactButtonRowWithButton(
            "全屏", { openFullscreen() },
            runPauseButton { toggleStopwatch() },
            rowHeightDp = 48
        )
        addCompactButtonRow(
            "重置", { resetStopwatch() },
            "校准", { calibrateTimePoint("start_at", false) }
        )
    }

    private fun buildCountdownEditor(primary: Int, secondary: Int) {
        val suffix = group + 1
        val cycleModeKey = "down_cycle_mode_" + suffix
        val cycleCountKey = "down_cycle_count_" + suffix
        val cycleMode = state.getString(cycleModeKey, "off") ?: "off"
        val cycleFeatureEnabled = state.getBoolean("down_cycle_master_enabled", true)
        val cycleCount = state.getInt(cycleCountKey, 0).coerceAtLeast(0)
        val durationCycleCount = if (cycleMode == "duration") cycleCount else 0
        val pointCycleCount = if (cycleMode == "point") cycleCount else 0
        val cycleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun cycleControl(text: String, selected: Boolean, action: () -> Unit): TextView =
            TextView(this).apply {
                this.text = text
                textSize = 11f
                includeFontPadding = false
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(if (cycleFeatureEnabled && selected) 0xFFFF5722.toInt() else 0xFF888888.toInt())
                alpha = if (cycleFeatureEnabled) 1f else 0.38f
                setPadding(dp(2), dp(8), dp(2), dp(4))
                isEnabled = cycleFeatureEnabled
                isClickable = cycleFeatureEnabled
                isFocusable = cycleFeatureEnabled
                setOnClickListener { if (cycleFeatureEnabled) action() }
            }
        cycleRow.addView(cycleControl("定时循环 " + durationCycleCount, cycleMode == "duration") {
            val next = if (cycleMode == "duration") "off" else "duration"
            state.edit().putString(cycleModeKey, next).putInt(cycleCountKey, 0).apply()
            refreshCycleDisplays()
            rebuildEditor()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val groupNumber = if (cycleFeatureEnabled && cycleMode != "off") arrayOf("①", "②", "③")[group] else (group + 1).toString()
        cycleRow.addView(label("第${groupNumber}组倒计时", primary), LinearLayout.LayoutParams(0, -2, 2f))
        cycleRow.addView(cycleControl(pointCycleCount.toString() + " 定点循环", cycleMode == "point") {
            val next = if (cycleMode == "point") "off" else "point"
            state.edit().putString(cycleModeKey, next).putInt(cycleCountKey, 0).apply()
            refreshCycleDisplays()
            rebuildEditor()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        editor.addView(cycleRow, LinearLayout.LayoutParams(-1, -2))
        addCompactButtonRowWithHistory(
            cycleFieldText(durationButtonText(), cycleFeatureEnabled && cycleMode == "duration"), { chooseCountdownDuration() },
            cycleFieldText(timePointButtonText("target_at", "设定时间"), cycleFeatureEnabled && cycleMode == "point"), { chooseDateTime("target_at", "倒计时目标时间") },
            { showTargetHistory() }, 48
        )
        editor.addView(label("可直接设置持续时长，也可指定具体结束日期和时间", secondary))
        addCompactButtonRowWithButton(
            "全屏", { openFullscreen() },
            runPauseButton { toggleCountdown() },
            rowHeightDp = 48
        )
        addCompactButtonRow(
            "重置", { resetCountdown() },
            "校准", { calibrateTimePoint("target_at", true) }
        )
    }

    private fun refreshCycleDisplays() {
        BigClockWidgetProvider.updateAll(this)
        runCatching {
            startService(android.content.Intent(this, FloatingTimerService::class.java)
                .setAction(FloatingTimerService.ACTION_REFRESH))
        }
    }

    private fun openFullscreen() {
        startActivity(android.content.Intent(this, BigClockFullscreenActivity::class.java)
            .putExtra(BigClockFullscreenActivity.EXTRA_MODE, mode)
            .putExtra(BigClockFullscreenActivity.EXTRA_GROUP, group))
    }

    private fun addCompactButtonRow(
        firstText: String,
        firstAction: () -> Unit,
        secondText: String,
        secondAction: () -> Unit,
        firstEmphasized: Boolean = false,
        secondEmphasisColor: Int? = null,
        firstEmphasisColor: Int? = null,
        secondEmphasized: Boolean = false,
        rowHeightDp: Int = 40
    ): Button {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val firstButton = compactButton(firstText, emphasized = firstEmphasized, emphasisColor = firstEmphasisColor, action = firstAction)
        row.addView(firstButton,
            LinearLayout.LayoutParams(0, dp(rowHeightDp), 1f).apply { marginEnd = dp(4) })
        row.addView(compactButton(secondText, emphasized = secondEmphasized, emphasisColor = secondEmphasisColor, action = secondAction),
            LinearLayout.LayoutParams(0, dp(rowHeightDp), 1f).apply { marginStart = dp(4) })
        editor.addView(row, LinearLayout.LayoutParams(-1, dp(rowHeightDp)).apply {
            topMargin = dp(3)
            bottomMargin = dp(3)
        })
        return firstButton
    }

    private fun compactButton(
        text: CharSequence,
        emphasized: Boolean = false,
        emphasisColor: Int? = null,
        action: () -> Unit
    ) = Button(this).apply {
        val highlighted = emphasized || emphasisColor != null
        val highlightColor = emphasisColor ?: 0xFF514078.toInt()
        this.text = text
        textSize = 13f
        isAllCaps = false
        gravity = Gravity.CENTER
        setTextColor(if (highlighted) Color.WHITE else primaryColor())
        setPadding(dp(8), dp(2), dp(8), dp(2))
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        stateListAnimator = null
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            if (highlighted) {
                setColor(highlightColor)
                setStroke(dp(1), highlightColor)
            } else {
                setColor(if (isDarkTheme()) 0xFF29262F.toInt() else 0xFFF5F2F8.toInt())
                setStroke(dp(1), if (isDarkTheme()) 0xFF514B5B.toInt() else 0xFFD9D1E2.toInt())
            }
        }
        setOnClickListener { action() }
    }

    private fun cycleFieldText(text: String, highlighted: Boolean): CharSequence {
        if (!highlighted || text.isEmpty()) return text
        return android.text.SpannableString(text).apply {
            setSpan(ForegroundColorSpan(0xFFFF5722.toInt()), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun durationButtonText(): String {
        val duration = state.getLong(key("duration"), state.getLong(key("base"), 0L))
        return if (duration > 0L) "计时时长：${format(duration)}（点击修改）" else "设置计时时长（例如10分钟、20分钟）"
    }

    private fun chooseCountdownDuration() {
        val context = android.view.ContextThemeWrapper(this, android.R.style.Theme_Material_Dialog_Alert)
        val white = Color.WHITE
        val muted = 0xFFBDBDBD.toInt()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
            setBackgroundColor(0xFF171717.toInt())
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val inputs = mutableListOf<EditText>()
        val current = state.getLong(key("duration"), state.getLong(key("base"), 0L)).coerceAtLeast(0L) / 1000L
        val initial = listOf(
            (current / 3600L).toString(),
            ((current % 3600L) / 60L).toString(),
            (current % 60L).toString()
        )
        val units = listOf("小时", "分钟", "秒")
        for (index in 0..2) {
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), 0, dp(4), 0)
            }
            val edit = EditText(context).apply {
                setSingleLine(true)
                gravity = Gravity.CENTER
                textSize = 22f
                setTextColor(white)
                setHintTextColor(muted)
                hint = "0"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(initial[index])
                background = GradientDrawable().apply {
                    setColor(0xFF303030.toInt())
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), 0xFF555555.toInt())
                }
            }
            inputs.add(edit)
            cell.addView(edit, LinearLayout.LayoutParams(-1, dp(54)))
            cell.addView(TextView(context).apply {
                text = units[index]
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(muted)
                setPadding(0, dp(5), 0, 0)
            })
            row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
        content.addView(TextView(context).apply {
            text = "输入时长：小时、分钟、秒"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(8))
        })
        content.addView(row)
        content.addView(TextView(context).apply {
            text = "快捷选择"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(16), 0, dp(7))
        })
        val presets = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf(1, 5, 10, 30, 60).forEach { minutes ->
            presets.addView(Button(context).apply {
                text = "${minutes}分"
                textSize = 12f
                setTextColor(white)
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    // Each tap adds the selected minutes to the value currently shown.
                    val hoursNow = inputs[0].text.toString().toLongOrNull() ?: 0L
                    val minutesNow = inputs[1].text.toString().toLongOrNull() ?: 0L
                    val secondsNow = inputs[2].text.toString().toLongOrNull() ?: 0L
                    val totalSeconds = (hoursNow * 3600L + minutesNow * 60L + secondsNow) +
                        minutes.toLong() * 60L
                    if (totalSeconds > 999L * 3600L) {
                        Toast.makeText(context, "倒计时时长不能超过999小时", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    inputs[0].setText((totalSeconds / 3600L).toString())
                    inputs[1].setText(((totalSeconds % 3600L) / 60L).toString())
                    inputs[2].setText((totalSeconds % 60L).toString())
                }
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(2) })
        }
        content.addView(presets)

        // Clear only the three editable fields. Do not touch the saved timer or close this dialog.
        val clearRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        clearRow.addView(Button(context).apply {
            text = "清零"
            textSize = 13f
            setTextColor(white)
            setOnClickListener {
                inputs.forEach { it.setText("0") }
                inputs[0].requestFocus()
                inputs[0].setSelection(inputs[0].text.length)
            }
        }, LinearLayout.LayoutParams(dp(112), dp(40)))
        content.addView(clearRow)
        val dialog = android.app.AlertDialog.Builder(context)
            .setTitle("设置倒计时时长")
            .setView(content)
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.apply {
                setTextColor(white)
                setOnClickListener {
                    try {
                        val hours = inputs[0].text.toString().toLongOrNull() ?: 0L
                        val minutes = inputs[1].text.toString().toLongOrNull() ?: 0L
                        val seconds = inputs[2].text.toString().toLongOrNull() ?: 0L
                        val totalSeconds = hours * 3600L + minutes * 60L + seconds
                        if (totalSeconds <= 0L || totalSeconds > 999L * 3600L) {
                            Toast.makeText(this@BigClockActivity, "时长须大于0，且不超过999小时", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val duration = totalSeconds * 1000L
                        val target = System.currentTimeMillis() + duration
                        val previousTarget = state.getLong(key("target_at"), 0L)
                        if (previousTarget > 0L && previousTarget != target) addTargetHistory("down", group, previousTarget)
                        state.edit().putLong(key("target_at"), target)
                            .putLong(key("duration"), duration)
                            .putLong(key("base"), duration)
                            .putLong(key("anchor"), System.currentTimeMillis())
                            .putLong(key("alert_token"), Long.MIN_VALUE)
                            .putBoolean(key("running"), false).apply()
                        addTargetHistory("down", group, target)
                        sync()
                        rebuildEditor()
                        dialog.dismiss()
                    } catch (_: Exception) {
                        Toast.makeText(this@BigClockActivity, "请输入有效的时长", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(white)
        }
        dialog.show()
    }

    private fun timePointButtonText(field: String, emptyText: String): String {
        val timestamp = state.getLong(key(field), 0L)
        return if (timestamp <= 0L) emptyText else "设定时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(java.util.Date(timestamp))}"
    }

    private fun chooseDateTime(field: String, title: String) {
        val dialogContext = android.view.ContextThemeWrapper(this, android.R.style.Theme_Material_Dialog_Alert)
        val selected = java.util.Calendar.getInstance().apply {
            val saved = state.getLong(key(field), 0L)
            timeInMillis = if (saved > 0L) saved else System.currentTimeMillis()
            if (saved <= 0L) {
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
        }
        val white = Color.WHITE
        val muted = 0xFFBDBDBD.toInt()
        val panel = 0xFF171717.toInt()
        val fieldBg = GradientDrawable().apply {
            setColor(0xFF303030.toInt())
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), 0xFF555555.toInt())
        }

        fun dateText() = java.text.SimpleDateFormat("yyyy年MM月dd日", Locale.getDefault()).format(selected.time)
        fun timeText() = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(selected.time)
        fun persistSelection() {
            val timestamp = selected.timeInMillis
            val anchor = System.currentTimeMillis() +
                if (field == "start_at") (timestamp - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
            val previous = state.getLong(key(field), 0L)
            if (previous > 0L && previous != timestamp) addTargetHistory(mode, group, previous)
            state.edit().putLong(key(field), timestamp).putBoolean(key("running"), false)
                .putLong(key("base"), calculateFromTimePoint(field, timestamp))
                .putLong(key("anchor"), anchor).apply()
            if (mode == "down") state.edit()
                .putLong(key("duration"), calculateFromTimePoint(field, timestamp)).apply()
            addTargetHistory(mode, group, timestamp)
            sync()
            rebuildEditor()
        }

        val content = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            setBackgroundColor(panel)
        }
        val tabs = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val calendarPanel = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(4))
        }
        val inputPanel = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(14), 0, dp(4))
        }
        fun makeTab(label: String, active: Boolean, action: () -> Unit) = Button(dialogContext).apply {
            text = label
            textSize = 14f
            setTextColor(if (active) white else muted)
            setBackgroundColor(if (active) 0xFF514078.toInt() else 0xFF292929.toInt())
            setOnClickListener { action() }
        }
        lateinit var calendarTab: Button
        lateinit var inputTab: Button
        fun showTab(manual: Boolean) {
            calendarPanel.visibility = if (manual) View.GONE else View.VISIBLE
            inputPanel.visibility = if (manual) View.VISIBLE else View.GONE
            calendarTab.setTextColor(if (manual) muted else white)
            inputTab.setTextColor(if (manual) white else muted)
            calendarTab.setBackgroundColor(if (manual) 0xFF292929.toInt() else 0xFF514078.toInt())
            inputTab.setBackgroundColor(if (manual) 0xFF514078.toInt() else 0xFF292929.toInt())
        }
        calendarTab = makeTab("日历选择", true) { showTab(false) }
        inputTab = makeTab("直接输入", false) { showTab(true) }
        tabs.addView(calendarTab, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(5) })
        tabs.addView(inputTab, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(5) })
        content.addView(tabs)

        fun makeValueButton(initial: String, onClick: () -> Unit) = Button(dialogContext).apply {
            text = initial
            textSize = 16f
            setTextColor(white)
            setBackgroundColor(0xFF303030.toInt())
            setOnClickListener { onClick() }
        }
        lateinit var dateButton: Button
        dateButton = makeValueButton(dateText()) {
            android.app.DatePickerDialog(dialogContext, { _, year, month, day ->
                selected.set(java.util.Calendar.YEAR, year)
                selected.set(java.util.Calendar.MONTH, month)
                selected.set(java.util.Calendar.DAY_OF_MONTH, day)
                dateButton.text = dateText()
            }, selected.get(java.util.Calendar.YEAR), selected.get(java.util.Calendar.MONTH),
                selected.get(java.util.Calendar.DAY_OF_MONTH)).apply {
                setTitle("选择目标日期")
                setOnShowListener {
                    getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(white)
                    getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(white)
                }
            }.show()
        }
        lateinit var timeButton: Button
        timeButton = makeValueButton(timeText()) {
            android.app.TimePickerDialog(dialogContext, { _, hour, minute ->
                // Calendar time selection includes seconds; start at 00 by default.
                val secondsPicker = android.widget.NumberPicker(dialogContext).apply {
                    minValue = 0
                    maxValue = 59
                    value = 0
                    setFormatter { value -> value.toString().padStart(2, '0') }
                    wrapSelectorWheel = true
                }
                val secondsDialog = android.app.AlertDialog.Builder(dialogContext)
                    .setTitle("选择秒（默认00）")
                    .setView(secondsPicker)
                    .setPositiveButton("确定") { _, _ ->
                        selected.set(java.util.Calendar.HOUR_OF_DAY, hour)
                        selected.set(java.util.Calendar.MINUTE, minute)
                        selected.set(java.util.Calendar.SECOND, secondsPicker.value)
                        selected.set(java.util.Calendar.MILLISECOND, 0)
                        timeButton.text = timeText()
                    }
                    .setNegativeButton("取消", null)
                    .create()
                secondsDialog.setOnShowListener {
                    secondsDialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(white)
                    secondsDialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(white)
                }
                secondsDialog.show()
            }, selected.get(java.util.Calendar.HOUR_OF_DAY), selected.get(java.util.Calendar.MINUTE), true).apply {
                setTitle("选择目标时间")
                setOnShowListener {
                    getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(white)
                    getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(white)
                }
            }.show()
        }
        calendarPanel.addView(TextView(dialogContext).apply {
            text = "目标日期"
            textSize = 13f
            setTextColor(muted)
        })
        calendarPanel.addView(dateButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(5) })
        calendarPanel.addView(TextView(dialogContext).apply {
            text = "目标时间"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(12), 0, 0)
        })
        calendarPanel.addView(timeButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(5) })
        content.addView(calendarPanel)

        val fields = listOf(
            "年" to java.util.Calendar.YEAR,
            "月" to java.util.Calendar.MONTH,
            "日" to java.util.Calendar.DAY_OF_MONTH,
            "时" to java.util.Calendar.HOUR_OF_DAY,
            "分" to java.util.Calendar.MINUTE,
            "秒" to java.util.Calendar.SECOND
        )
        val inputs = mutableListOf<EditText>()
        val values = listOf(
            selected.get(java.util.Calendar.YEAR).toString(),
            (selected.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0'),
            selected.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0'),
            selected.get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0'),
            selected.get(java.util.Calendar.MINUTE).toString().padStart(2, '0'),
            selected.get(java.util.Calendar.SECOND).toString().padStart(2, '0')
        )
        val row1 = LinearLayout(dialogContext).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(dialogContext).apply { orientation = LinearLayout.HORIZONTAL }
        fields.forEachIndexed { index, item ->
            val cell = LinearLayout(dialogContext).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(3), dp(3), dp(3), dp(8))
            }
            val edit = EditText(dialogContext).apply {
                setSingleLine(true)
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(white)
                setHintTextColor(muted)
                background = fieldBg
                inputType = if (index == 0) android.text.InputType.TYPE_CLASS_NUMBER
                    else android.text.InputType.TYPE_CLASS_NUMBER
                setText(values[index])
                filters = arrayOf(android.text.InputFilter.LengthFilter(if (index == 0) 4 else 2))
                selectAll()
            }
            inputs.add(edit)
            cell.addView(edit, LinearLayout.LayoutParams(-1, dp(48)))
            cell.addView(TextView(dialogContext).apply {
                text = item.first
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(muted)
                setPadding(0, dp(4), 0, 0)
            })
            (if (index < 3) row1 else row2).addView(cell,
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        inputPanel.addView(TextView(dialogContext).apply {
            text = "日期"
            textSize = 13f
            setTextColor(muted)
        })
        inputPanel.addView(row1)
        inputPanel.addView(TextView(dialogContext).apply {
            text = "时间"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(8), 0, 0)
        })
        inputPanel.addView(row2)
        content.addView(inputPanel)
        calendarTab.setOnClickListener { showTab(false) }
        inputTab.setOnClickListener {
            inputs[0].setText(selected.get(java.util.Calendar.YEAR).toString())
            inputs[1].setText((selected.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0'))
            inputs[2].setText(selected.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0'))
            inputs[3].setText(selected.get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0'))
            inputs[4].setText(selected.get(java.util.Calendar.MINUTE).toString().padStart(2, '0'))
            inputs[5].setText(selected.get(java.util.Calendar.SECOND).toString().padStart(2, '0'))
            showTab(true)
        }

        val dialog = android.app.AlertDialog.Builder(dialogContext)
            .setTitle(title)
            .setView(content)
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(white)
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(white)
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                if (inputPanel.visibility == View.VISIBLE) {
                    try {
                        val year = inputs[0].text.toString().toInt()
                        val month = inputs[1].text.toString().toInt()
                        val day = inputs[2].text.toString().toInt()
                        val hour = inputs[3].text.toString().toInt()
                        val minute = inputs[4].text.toString().toInt()
                        val second = inputs[5].text.toString().toInt()
                        val validated = java.util.GregorianCalendar().apply {
                            isLenient = false
                            set(year, month - 1, day, hour, minute, second)
                            set(java.util.Calendar.MILLISECOND, 0)
                        }
                        selected.timeInMillis = validated.timeInMillis
                    } catch (_: Exception) {
                        Toast.makeText(this, "日期或时间格式不正确，请检查输入", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                }
                persistSelection()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun readHistory(name: String): JSONArray = try { JSONArray(state.getString(name, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }

    private fun addCityHistory(name: String, zone: String) {
        val old = readHistory("city_history"); val next = JSONArray().put(JSONObject().put("name", name).put("zone", zone))
        for (i in 0 until old.length()) { val item = old.optJSONObject(i) ?: continue; if (item.optString("name") == name && item.optString("zone") == zone) continue; if (next.length() < 20) next.put(item) }
        state.edit().putString("city_history", next.toString()).apply()
    }

    private fun showCityHistory() {
        val history = readHistory("city_history")
        if (history.length() == 0) { Toast.makeText(this, "还没有城市选择记录", Toast.LENGTH_SHORT).show(); return }
        val labels = (0 until history.length()).map { i -> val item = history.getJSONObject(i); item.optString("name") + " · " + item.optString("zone") }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("城市历史（最近20个）").setItems(labels) { _, which ->
            val item = history.optJSONObject(which) ?: return@setItems; val name = item.optString("name"); val zone = item.optString("zone")
            state.edit().putString(key("city_name"), name).putString(key("city_zone"), zone).apply(); addCityHistory(name, zone); cityName?.setText(name); sync()
            Toast.makeText(this, "已恢复：" + name, Toast.LENGTH_SHORT).show()
        }.setNegativeButton("关闭", null).show()
    }

    /**
     * One shared history of absolute target moments. The stored mode/group are the
     * original source; the usable mode is recalculated from the moment's relation
     * to the current wall clock whenever the history is opened.
     */
    private fun addTargetHistory(sourceMode: String, sourceGroup: Int, timestamp: Long) {
        if (timestamp <= 0L) return
        val old = readHistory("target_time_history")
        val existing = (0 until old.length()).mapNotNull { old.optJSONObject(it) }
            .firstOrNull { it.optLong("timestamp") == timestamp }
        val originalMode = existing?.optString("mode")?.takeIf { it == "up" || it == "down" } ?: sourceMode
        val originalGroup = existing?.optInt("group", sourceGroup) ?: sourceGroup
        val next = JSONArray().put(
            JSONObject().put("timestamp", timestamp)
                .put("mode", originalMode)
                .put("group", originalGroup.coerceIn(0, 2))
        )
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optLong("timestamp") == timestamp) continue
            if (next.length() >= 100) break
            next.put(item)
        }
        state.edit().putString("target_time_history", next.toString()).apply()
    }

    private fun targetModeFor(timestamp: Long): String =
        if (timestamp > System.currentTimeMillis()) "down" else "up"

    private fun groupName(mode: String, group: Int): String {
        val index = group.coerceIn(0, 2)
        val cycleActive = mode == "down" &&
            state.getBoolean("down_cycle_master_enabled", true) &&
            (state.getString("down_cycle_mode_${index + 1}", "off") ?: "off") != "off"
        val number = if (cycleActive) arrayOf("①", "②", "③")[index] else arrayOf("一", "二", "三")[index]
        return (if (mode == "down") "倒" else "正") + number
    }

    private fun showTargetHistory() {
        val history = readHistory("target_time_history")
        if (history.length() == 0) {
            Toast.makeText(this, "还没有目标时刻历史记录", Toast.LENGTH_SHORT).show()
            return
        }

        val formatter = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        val scroll = ScrollView(this).apply {
            addView(list)
            isFillViewport = false
        }

        fun refreshRows() {
            list.removeAllViews()
            for (i in 0 until history.length()) {
                val item = history.optJSONObject(i) ?: continue
                val timestamp = item.optLong("timestamp")
                if (timestamp <= 0L) continue
                val originalMode = item.optString("mode", "down").let { if (it == "up") "up" else "down" }
                val originalGroup = item.optInt("group", 0).coerceIn(0, 2)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(28)
                    setPadding(0, 0, 0, 0)
                }
                val moment = TextView(this).apply {
                    text = formatter.format(java.util.Date(timestamp)) + "  " +
                        groupName(originalMode, originalGroup)
                    textSize = 14f
                    // Past target times are green; future target times are red.
                    setTextColor(if (timestamp < System.currentTimeMillis()) 0xFF2EAD68.toInt() else 0xFFE05252.toInt())
                    setPadding(dp(5), 0, dp(3), 0)
                    includeFontPadding = false
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER_VERTICAL
                    setOnClickListener { showTargetHistoryGroupChoice(timestamp, originalMode, originalGroup) }
                }
                row.addView(moment, LinearLayout.LayoutParams(0, dp(28), 1f))
                val delete = Button(this).apply {
                    text = "删除"
                    textSize = 11f
                    minHeight = 0
                    minimumHeight = 0
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(0, 0, 0, 0)
                    includeFontPadding = false
                    background = null
                    setTextColor(0xFFE05252.toInt())
                    setOnClickListener {
                        history.remove(i)
                        state.edit().putString("target_time_history", history.toString()).apply()
                        refreshRows()
                        if (history.length() == 0) {
                            Toast.makeText(this@BigClockActivity, "历史记录已清空", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                row.addView(delete, LinearLayout.LayoutParams(dp(52), dp(28)))
                list.addView(row, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
                if (i < history.length() - 1) {
                    list.addView(View(this).apply {
                        setBackgroundColor(if (isDarkTheme()) 0xFF777F8A.toInt() else 0xFFADB5C0.toInt())
                    }, LinearLayout.LayoutParams(-1, dp(2)))
                }
            }
        }
        refreshRows()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("目标时刻历史")
            .setView(scroll)
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showTargetHistoryGroupChoice(timestamp: Long, originalMode: String, originalGroup: Int) {
        val targetMode = targetModeFor(timestamp)
        val targetGroup = originalGroup.coerceIn(0, 2)
        val targetField = if (targetMode == "up") "start_at" else "target_at"
        val originalLabel = groupName(originalMode, originalGroup)
        val defaultLabel = groupName(targetMode, targetGroup)
        val availableGroups = listOf(targetGroup) + (0..2).filter { it != targetGroup }
        val choices = availableGroups.mapIndexed { index, groupIndex ->
            if (index == 0) {
                if (targetMode == originalMode) "★ 放回原组：$defaultLabel（原始组别）"
                else "★ 默认组：$defaultLabel（原始组别 $originalLabel）"
            } else {
                groupName(targetMode, groupIndex) + "（选择此组）"
            }
        }.toTypedArray()

        val choiceAdapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_1, choices
        ) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val row = (convertView as? TextView) ?: TextView(this@BigClockActivity)
                row.text = getItem(position)
                row.textSize = 15f
                row.setTextColor(primaryColor())
                row.setPadding(dp(18), dp(11), dp(18), dp(11))
                if (position == 0) {
                    val label = "★ 放回原组"
                    val full = row.text.toString()
                    val start = full.indexOf(label)
                    if (start >= 0) {
                        val styled = android.text.SpannableString(full)
                        styled.setSpan(
                            android.text.style.ForegroundColorSpan(0xFF2E9D65.toInt()),
                            start, start + label.length,
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        row.text = styled
                    }
                }
                return row
            }
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(
                formatterForTarget(timestamp) + "\n" +
                    (if (targetMode == "down") "未来时刻 · 只匹配倒计时" else "已到/过去时刻 · 只匹配正计时")
            )
            .setAdapter(choiceAdapter) { _, index ->
                val chosenGroup = if (index == 0) targetGroup else availableGroups[index]
                applyHistoricalTarget(timestamp, targetMode, chosenGroup, originalMode, originalGroup)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun formatterForTarget(timestamp: Long): String =
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(java.util.Date(timestamp))

    private fun applyHistoricalTarget(
        timestamp: Long,
        targetMode: String,
        targetGroup: Int,
        originalMode: String,
        originalGroup: Int
    ) {
        // Re-evaluate at the moment of application in case the target crossed "now"
        // while the chooser was open.
        val resolvedMode = targetModeFor(timestamp)
        if (resolvedMode != targetMode) {
            showTargetHistoryGroupChoice(timestamp, originalMode, originalGroup)
            return
        }
        val field = if (resolvedMode == "up") "start_at" else "target_at"
        val suffix = (targetGroup + 1).toString()
        val previous = state.getLong("${resolvedMode}_${field}_${suffix}", 0L)
        if (previous > 0L && previous != timestamp) addTargetHistory(resolvedMode, targetGroup, previous)

        val base = calculateFromTimePoint(field, timestamp)
        val edit = state.edit()
            .putLong("${resolvedMode}_${field}_${suffix}", timestamp)
            .putLong("${resolvedMode}_base_${suffix}", base)
            .putLong(
                "${resolvedMode}_anchor_${suffix}",
                if (resolvedMode == "up") System.currentTimeMillis() +
                    (timestamp - System.currentTimeMillis()).coerceAtLeast(0L)
                else System.currentTimeMillis()
            )
            .putBoolean("${resolvedMode}_running_${suffix}", false)
        if (resolvedMode == "down") edit.putLong("${resolvedMode}_duration_${suffix}", base)
        if (resolvedMode == "down") edit.putLong("down_alert_token_" + suffix, Long.MIN_VALUE)
        edit.apply()

        mode = resolvedMode
        group = targetGroup
        BigClockWidgetProvider.saveSelectedMode(this, selectionWidgetId(), mode)
        BigClockWidgetProvider.saveSelectedGroup(this, selectionWidgetId(), mode, group)
        rebuildEditor()
        sync()
    }

    private fun addCompactButtonRowWithButton(
        firstText: String,
        firstAction: () -> Unit,
        secondButton: Button,
        rowHeightDp: Int = 48
    ) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val fullscreenColor = 0xFF2878D0.toInt()
        row.addView(compactButton(firstText, emphasized = true, emphasisColor = fullscreenColor, action = firstAction),
            LinearLayout.LayoutParams(0, dp(rowHeightDp), 1f).apply { marginEnd = dp(4) })
        row.addView(secondButton, LinearLayout.LayoutParams(0, dp(rowHeightDp), 1f).apply {
            marginStart = dp(4)
        })
        editor.addView(row, LinearLayout.LayoutParams(-1, dp(rowHeightDp)).apply {
            topMargin = dp(3)
            bottomMargin = dp(3)
        })
    }

    private fun runPauseButton(action: () -> Unit) = Button(this).apply {
        val running = state.getBoolean(key("running"), false)
        text = if (running) "运行中" else "已暂停"
        setTextColor(Color.WHITE)
        textSize = 13f
        isAllCaps = false
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(2), dp(8), dp(2))
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        stateListAnimator = null
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(if (isDarkTheme()) 0xFF29262F.toInt() else 0xFFF5F2F8.toInt())
            setStroke(dp(3), if (running) 0xFF00FF00.toInt() else 0xFFFF0000.toInt())
        }
        setOnClickListener { action() }
    }

    private fun addCompactButtonRowWithHistory(firstText: CharSequence, firstAction: () -> Unit, secondText: CharSequence, secondAction: () -> Unit, historyAction: () -> Unit, height: Int) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(compactButton(firstText, action = firstAction), LinearLayout.LayoutParams(0, dp(height), 1f).apply { marginEnd = dp(4) })
        val right = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        right.addView(compactButton(secondText, action = secondAction), LinearLayout.LayoutParams(0, dp(height), 1f))
        right.addView(compactButton("历史", action = historyAction), LinearLayout.LayoutParams(dp(58), dp(height)).apply { marginStart = dp(4) })
        row.addView(right, LinearLayout.LayoutParams(0, dp(height), 1f).apply { marginStart = dp(4) })
        editor.addView(row, LinearLayout.LayoutParams(-1, dp(height)).apply { topMargin = dp(3); bottomMargin = dp(3) })
    }

    private fun addTimePointButtonWithHistory(text: String, action: () -> Unit, historyAction: () -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(compactButton(text, action = action), LinearLayout.LayoutParams(0, dp(48), 1f))
        row.addView(compactButton("历史", action = historyAction), LinearLayout.LayoutParams(dp(58), dp(48)).apply { marginStart = dp(4) })
        editor.addView(row, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(3); bottomMargin = dp(3) })
    }

    private fun calculateFromTimePoint(field: String, timestamp: Long): Long {
        val difference = if (field == "start_at") System.currentTimeMillis() - timestamp
            else timestamp - System.currentTimeMillis()
        return difference.coerceIn(0L, 999L * 60L * 60L * 1000L)
    }

    private fun startAnchorForTimePoint(field: String): Long {
        val timestamp = state.getLong(key(field), 0L)
        val delay = if (field == "start_at") (timestamp - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
        return System.currentTimeMillis() + delay
    }

    private fun calibrateTimePoint(field: String, down: Boolean) {
        val timestamp = state.getLong(key(field), 0L)
        if (timestamp <= 0L) {
            Toast.makeText(this, "请先选择具体时间点", Toast.LENGTH_SHORT).show()
            return
        }
        val running = state.getBoolean(key("running"), false)
        val base = calculateFromTimePoint(field, timestamp)
        state.edit().putLong(key("base"), base).putLong(key("anchor"), if (down) System.currentTimeMillis() else startAnchorForTimePoint(field))
            .putBoolean(key("running"), running && (!down || base > 0L))
            .putLong(key("alert_token"), Long.MIN_VALUE)
            .putBoolean(key("reset_zero"), false)
            .apply()
        // Calibration changes the live remaining/elapsed base, but must not
        // overwrite the original countdown duration used by Reset.
        sync()
        rebuildEditor()
        Toast.makeText(this, "已按当前时间校准", Toast.LENGTH_SHORT).show()
    }

    private fun selectionOutline() = GradientDrawable().apply {
        setColor(Color.TRANSPARENT)
        setStroke(dp(1), primaryColor())
        cornerRadius = dp(4).toFloat()
    }

    private fun label(text: String, color: Int) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(4))
    }

    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        setOnClickListener { action() }
    }

    private fun key(field: String) = "${mode}_${field}_${group + 1}"
    private fun elapsed(): Long {
        val base = state.getLong(key("base"), 0L)
        return (base + if (state.getBoolean(key("running"), false)) (System.currentTimeMillis() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0) else 0).coerceAtLeast(0)
    }

    private fun remainingRaw(): Long {
        val base = state.getLong(key("base"), state.getLong(key("duration"), 0L))
        return base - if (state.getBoolean(key("running"), false)) (System.currentTimeMillis() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0) else 0L
    }

    private fun remaining(): Long = remainingRaw().coerceAtLeast(0L)

    private fun countdownCompleted(): Boolean {
        val suffix = group + 1
        val targetAt = state.getLong("down_target_at_" + suffix, 0L)
        val anchor = state.getLong("down_anchor_" + suffix, 0L)
        val token = if (targetAt > 0L) targetAt else anchor
        return state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0) == 0 &&
            !state.getBoolean("down_running_" + suffix, false) &&
            state.getLong("down_base_" + suffix, 0L) <= 0L &&
            token > 0L &&
            state.getLong("down_alert_token_" + suffix, Long.MIN_VALUE) == token
    }

    private fun syncCountdownAlarms() {
        for (index in 0..2) {
            val suffix = index + 1
            if (state.getBoolean("down_running_" + suffix, false)) {
                val base = state.getLong("down_base_" + suffix, state.getLong("down_duration_" + suffix, 0L))
                val elapsed = (System.currentTimeMillis() - state.getLong("down_anchor_" + suffix, 0L)).coerceAtLeast(0L)
                BigClockAlarmReceiver.schedule(this, index, base - elapsed)
            } else {
                BigClockAlarmReceiver.cancel(this, index)
            }
        }
    }

    private fun toggleStopwatch() {
        if (state.getBoolean(key("running"), false)) {
            state.edit().putLong(key("base"), elapsed()).putBoolean(key("running"), false).apply()
        } else {
            if (state.getLong(key("start_at"), 0L) <= 0L) {
                val now = System.currentTimeMillis()
                state.edit().putLong(key("start_at"), now).putLong(key("base"), 0L).putBoolean(key("reset_zero"), false).apply()
            }
            val startAt = state.getLong(key("start_at"), 0L)
            val base = state.getLong(key("base"), 0L)
            val resetZero = state.getBoolean(key("reset_zero"), false)
            val resumedBase = if (resetZero) 0L else if (base == 0L && startAt > 0L) calculateFromTimePoint("start_at", startAt) else base
            state.edit().putLong(key("base"), resumedBase)
                .putLong(key("anchor"), if (resetZero) System.currentTimeMillis() else startAnchorForTimePoint("start_at"))
                .putBoolean(key("reset_zero"), false)
                .putBoolean(key("running"), true).apply()
        }
        sync()
        rebuildEditor()
    }

    private fun resetStopwatch() {
        // Reset means clear the elapsed display, not recalibrate from start_at.
        // Keep start_at intact so the user can still use Calibrate later.
        state.edit().putLong(key("base"), 0L).putLong(key("anchor"), System.currentTimeMillis())
            .putBoolean(key("reset_zero"), true)
            .putBoolean(key("running"), false).apply()
        sync()
        rebuildEditor()
    }

    private fun toggleCountdown() {
        if (state.getBoolean(key("running"), false)) {
            state.edit().putLong(key("base"), remainingRaw()).putBoolean(key("running"), false).apply()
        } else {
            if (state.getLong(key("target_at"), 0L) <= 0L) {
                val legacyBase = state.getLong(key("base"), state.getLong(key("duration"), 0L))
                if (legacyBase > 0L) {
                    val target = System.currentTimeMillis() + legacyBase
                    state.edit().putLong(key("target_at"), target).apply()
                } else {
                    Toast.makeText(this, "请先选择倒计时目标时间", Toast.LENGTH_SHORT).show()
                    return
                }
            }
            val start = state.getLong(key("base"), 0L)
            val allowOvertimeResume = state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0) == 1 && start < 0L
            if (start <= 0L && !allowOvertimeResume) {
                Toast.makeText(this, "目标时间已到或已过，请重新选择或校准", Toast.LENGTH_SHORT).show()
                return
            }
            state.edit().putLong(key("anchor"), System.currentTimeMillis()).putBoolean(key("running"), true).apply()
        }
        sync()
        rebuildEditor()
    }

    private fun resetCountdown() {
        // Restore the originally configured duration. Calibration must not replace it.
        val originalDuration = state.getLong(key("duration"), state.getLong(key("base"), 0L))
        state.edit().putLong(key("base"), originalDuration)
            .putLong(key("anchor"), System.currentTimeMillis())
            .putLong(key("alert_token"), Long.MIN_VALUE)
            .putInt("down_cycle_count_" + (group + 1), 0)
            .putBoolean(key("running"), false).apply()
        sync()
        rebuildEditor()
    }

    private fun migrateLegacyState() {
        if (state.getBoolean("five_groups_migrated", false)) return
        val edit = state.edit()
        edit.putLong("up_base_1", state.getLong("up_base", 0L))
        edit.putBoolean("up_running_1", state.getBoolean("up_running", false))
        edit.putLong("up_anchor_1", state.getLong("up_anchor", 0L))
        edit.putLong("down_duration_1", state.getLong("down_duration", 0L))
        edit.putLong("down_base_1", state.getLong("down_base", state.getLong("down_duration", 0L)))
        edit.putBoolean("down_running_1", state.getBoolean("down_running", false))
        edit.putLong("down_anchor_1", state.getLong("down_anchor", 0L))
        edit.putString("city_name_1", "本地时间")
        edit.putString("city_zone_1", TimeZone.getDefault().id)
        edit.putBoolean("five_groups_migrated", true)
        edit.apply()
    }

    private fun format(ms: Long): String {
        val total = ms / 1000L
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        val style = state.getInt("hour_display_detail", 1).coerceIn(0, 2)
        val pattern = if (hours > 0L) { if (style == 0) "%02d:%02d:%02d" else "%d:%02d:%02d" } else when (style) {
            0 -> "00:%02d:%02d"
            1 -> "0:%02d:%02d"
            else -> "%02d:%02d"
        }
        return if (hours > 0L) String.format(Locale.getDefault(), pattern, hours, minutes, seconds)
        else String.format(Locale.getDefault(), pattern, minutes, seconds)
    }

    private fun render() {
        if (mode == "down") {
            val cycleCount = state.getInt("down_cycle_count_" + (group + 1), 0)
            if (cycleCount != lastRenderedCycleCount) {
                lastRenderedCycleCount = cycleCount
                if (::editor.isInitialized) rebuildEditor()
            }
        }
        val clockMode = mode == "clock"
        clock.visibility = if (clockMode) View.VISIBLE else View.GONE
        value.visibility = if (clockMode) View.GONE else View.VISIBLE
        val musicOn = mode == "down" &&
            state.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false) &&
            state.getBoolean(BigClockAlarmReceiver.soundEnabledKey(group), false)
        musicIndicator.visibility = if (musicOn) View.VISIBLE else View.INVISIBLE
        val alertActive = state.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)
        // The marker must not consume the area's original click when no alarm is ringing.
        musicIndicator.isClickable = musicOn && alertActive
        musicIndicator.isFocusable = musicOn && alertActive
        val originalMusicColor = state.getInt("big_clock_alarm_music_color", 0xFF00C853.toInt())
        val orangePhase = (SystemClock.elapsedRealtime() / 1000L) % 2L == 0L
        musicIndicator.setTextColor(if (alertActive && orangePhase) 0xFFFF6A00.toInt() else originalMusicColor)
        when (mode) {
            "clock" -> {
                val zone = state.getString(key("city_zone"), TimeZone.getDefault().id) ?: TimeZone.getDefault().id
                clock.timeZone = zone
                clock.format12Hour = "hh:mm:ss a"
                clock.format24Hour = "HH:mm:ss"
                details.text = state.getString(key("city_name"), "本地时间") ?: "本地时间"
            }
            "up" -> {
                val running = state.getBoolean(key("running"), false)
                val pauseSymbol = state.getString("pause_symbol_detail", "") ?: ""
                val display = android.text.SpannableStringBuilder(format(elapsed()))
                if (!running && pauseSymbol.isNotEmpty()) {
                    val start = display.length
                    display.append(pauseSymbol)
                    display.setSpan(
                        android.text.style.StyleSpan(android.graphics.Typeface.NORMAL),
                        start,
                        display.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    if (!state.getBoolean("pause_symbol_follow_detail", true)) {
                        val symbolSize = state.getInt("pause_symbol_size_detail", 58).coerceIn(1, 200)
                        display.setSpan(android.text.style.RelativeSizeSpan(symbolSize / 58f), start, display.length,
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                value.text = display
                details.text = if (running) "第${group + 1}组 · 正在计时" else "第${group + 1}组 · 已暂停"
            }
            else -> {
                BigClockAlarmReceiver.checkCountdown(this, group)
                val raw = remainingRaw()
                val overrun = raw < 0L &&
                    state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0) == 1
                val ms = if (overrun) -raw else raw.coerceAtLeast(0L)
                val running = state.getBoolean(key("running"), false)
                val symbol = when {
                    overrun -> "+"
                    !running -> (state.getString("pause_symbol_detail", "") ?: "")
                    else -> ""
                }
                // Round overtime upward so the first second after zero reads 1+.
                val displayMs = if (overrun) ((ms + 999L) / 1000L) * 1000L else ms
                val display = android.text.SpannableStringBuilder(format(displayMs))
                if (symbol.isNotEmpty()) {
                    val start = display.length
                    display.append(symbol)
                    if (!overrun) {
                        display.setSpan(
                            android.text.style.StyleSpan(android.graphics.Typeface.NORMAL),
                            start,
                            display.length,
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        if (!state.getBoolean("pause_symbol_follow_detail", true)) {
                            val symbolSize = state.getInt("pause_symbol_size_detail", 58).coerceIn(1, 200)
                            display.setSpan(android.text.style.RelativeSizeSpan(symbolSize / 58f), start, display.length,
                                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
                value.text = display
                details.text = when {
                    overrun -> "第${group + 1}组 · 已超时"
                    state.getBoolean(key("running"), false) -> "第${group + 1}组 · 倒计时中"
                    ms == 0L -> "第${group + 1}组 · 已结束"
                    else -> "第${group + 1}组 · 已暂停"
                }
            }
        }
    }

    private fun sync() {
        syncCountdownAlarms()
        render()
        BigClockWidgetProvider.updateAll(this)
    }

    override fun onResume() {
        super.onResume()
        syncCountdownAlarms()
        val masterSoundEnabled = state.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false)
        val cycleMasterEnabled = state.getBoolean("down_cycle_master_enabled", true)
        if (lastMasterSoundEnabled != masterSoundEnabled || lastCycleMasterEnabled != cycleMasterEnabled) {
            lastMasterSoundEnabled = masterSoundEnabled
            lastCycleMasterEnabled = cycleMasterEnabled
            rebuildEditor()
        }
        render()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    companion object {
        private data class CityOption(val name: String, val zone: String)
        private val CITY_OPTIONS = listOf(
            CityOption("北京", "Asia/Shanghai"), CityOption("上海", "Asia/Shanghai"),
            CityOption("广州", "Asia/Shanghai"), CityOption("深圳", "Asia/Shanghai"),
            CityOption("香港", "Asia/Hong_Kong"), CityOption("台北", "Asia/Taipei"),
            CityOption("东京", "Asia/Tokyo"), CityOption("大阪", "Asia/Tokyo"),
            CityOption("首尔", "Asia/Seoul"), CityOption("新加坡", "Asia/Singapore"),
            CityOption("曼谷", "Asia/Bangkok"), CityOption("河内", "Asia/Ho_Chi_Minh"),
            CityOption("雅加达", "Asia/Jakarta"), CityOption("迪拜", "Asia/Dubai"),
            CityOption("孟买", "Asia/Kolkata"), CityOption("悉尼", "Australia/Sydney"),
            CityOption("墨尔本", "Australia/Melbourne"), CityOption("奥克兰", "Pacific/Auckland"),
            CityOption("旧金山", "America/Los_Angeles"), CityOption("洛杉矶", "America/Los_Angeles"),
            CityOption("西雅图", "America/Los_Angeles"), CityOption("温哥华", "America/Vancouver"),
            CityOption("纽约", "America/New_York"), CityOption("华盛顿", "America/New_York"),
            CityOption("芝加哥", "America/Chicago"), CityOption("多伦多", "America/Toronto"),
            CityOption("伦敦", "Europe/London"), CityOption("巴黎", "Europe/Paris"),
            CityOption("柏林", "Europe/Berlin"), CityOption("罗马", "Europe/Rome"),
            CityOption("莫斯科", "Europe/Moscow"), CityOption("开罗", "Africa/Cairo"),
            CityOption("约翰内斯堡", "Africa/Johannesburg"), CityOption("圣保罗", "America/Sao_Paulo")
        )
        const val EXTRA_OPEN_MODE = "big_clock_open_mode"
        const val EXTRA_OPEN_GROUP = "big_clock_open_group"
        const val PREFS = "big_clock_state"
    }
}
