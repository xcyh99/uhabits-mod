package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.graphics.drawable.GradientDrawable
import android.widget.EditText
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
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import java.util.Locale
import java.util.TimeZone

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

    private val ticker = object : Runnable {
        override fun run() {
            refreshSelectionFromSharedState()
            render()
            handler.postDelayed(this, 1000L)
        }
    }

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
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(5) })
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
        root.addView(clock, LinearLayout.LayoutParams(-1, dp(108)))
        root.addView(value, LinearLayout.LayoutParams(-1, dp(108)))
        root.addView(details, LinearLayout.LayoutParams(-1, -2))

        editor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(editor, LinearLayout.LayoutParams(-1, -2))

        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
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

        editor.addView(button("全屏") {
            startActivity(android.content.Intent(this, BigClockFullscreenActivity::class.java)
                .putExtra(BigClockFullscreenActivity.EXTRA_MODE, mode)
                .putExtra(BigClockFullscreenActivity.EXTRA_GROUP, group))
        })

        if (mode == "clock" || mode == "up" || mode == "down") {
            editor.addView(label("悬浮时钟", secondary))
            val floatingPrefs = getSharedPreferences("floating_timer_multi", MODE_PRIVATE)
            val matchingId = floatingPrefs.getStringSet("ids", emptySet())?.firstOrNull {
                floatingPrefs.getString("clock_" + it + "_mode", "down") == mode &&
                    floatingPrefs.getInt("clock_" + it + "_group", 0) == group
            }
            var visible = matchingId?.let { floatingPrefs.getBoolean("clock_" + it + "_visible", false) } ?: false
            lateinit var visibilityButton: Button
            visibilityButton = button(if (visible) "隐藏本组悬浮时钟" else "显示本组悬浮时钟") {
                val intent = android.content.Intent(this, FloatingTimerService::class.java)
                    .setAction(FloatingTimerService.ACTION_TOGGLE_VISIBILITY)
                    .putExtra(FloatingTimerService.EXTRA_MODE, mode)
                    .putExtra(FloatingTimerService.EXTRA_GROUP, group)
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                visible = !visible
                visibilityButton.text = if (visible) "隐藏本组悬浮时钟" else "显示本组悬浮时钟"
            }
            editor.addView(visibilityButton)
            editor.addView(button("设置本组悬浮时钟") {
                startActivity(android.content.Intent(this, FloatingTimerManagementActivity::class.java)
                    .putExtra(FloatingTimerService.EXTRA_MODE, mode)
                    .putExtra(FloatingTimerService.EXTRA_GROUP, group))
            })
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
        editor.addView(cityName)
        editor.addView(TextView(this).apply {
            text = "选择城市后自动匹配当地时区，无需填写时区。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(4), dp(3), dp(4), dp(6))
        })
        editor.addView(button("保存第${group + 1}组城市") {
            val typedName = cityName?.text?.toString()?.trim().orEmpty()
            if (typedName.isBlank()) {
                Toast.makeText(this, "请输入城市名称", Toast.LENGTH_SHORT).show()
                return@button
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
                return@button
            }
            val displayName = option?.name ?: typedName
            state.edit().putString(key("city_name"), displayName).putString(key("city_zone"), zone).apply()
            sync()
            Toast.makeText(this, "已保存：$displayName", Toast.LENGTH_SHORT).show()
        })
    }

    private fun buildStopwatchEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组正计时", primary))
        editor.addView(button(timePointButtonText("start_at", "选择起始时间")) { chooseDateTime("start_at", "正计时起始时间") })
        editor.addView(label("从设定的时间点累计到现在", secondary))
        editor.addView(button(if (state.getBoolean(key("running"), false)) "暂停" else "开始 / 继续") { toggleStopwatch() })
        editor.addView(button("校准（按当前时间重新计算）") { calibrateTimePoint("start_at", false) })
        editor.addView(button("重置") { resetStopwatch() })
    }

    private fun buildCountdownEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组倒计时", primary))
        editor.addView(button(timePointButtonText("target_at", "选择目标时间")) { chooseDateTime("target_at", "倒计时目标时间") })
        editor.addView(label("自动计算距离目标时间还剩多久", secondary))
        editor.addView(button(if (state.getBoolean(key("running"), false)) "暂停" else "开始 / 继续") { toggleCountdown() })
        editor.addView(button("校准（按当前时间重新计算）") { calibrateTimePoint("target_at", true) })
        editor.addView(button("重置") { resetCountdown() })
    }

    private fun timePointButtonText(field: String, emptyText: String): String {
        val timestamp = state.getLong(key(field), 0L)
        return if (timestamp <= 0L) emptyText else "设定时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(java.util.Date(timestamp))}"
    }

    private fun chooseDateTime(field: String, title: String) {
        val now = java.util.Calendar.getInstance()
        val selected = java.util.Calendar.getInstance().apply {
            val saved = state.getLong(key(field), 0L)
            timeInMillis = if (saved > 0L) saved else now.timeInMillis
        }
        android.app.DatePickerDialog(this, { _, year, month, day ->
            selected.set(java.util.Calendar.YEAR, year)
            selected.set(java.util.Calendar.MONTH, month)
            selected.set(java.util.Calendar.DAY_OF_MONTH, day)
            android.app.TimePickerDialog(this, { _, hour, minute ->
                selected.set(java.util.Calendar.HOUR_OF_DAY, hour)
                selected.set(java.util.Calendar.MINUTE, minute)
                selected.set(java.util.Calendar.SECOND, 0)
                selected.set(java.util.Calendar.MILLISECOND, 0)
                val timestamp = selected.timeInMillis
                val anchor = SystemClock.elapsedRealtime() +
                    if (field == "start_at") (timestamp - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
                state.edit().putLong(key(field), timestamp).putBoolean(key("running"), false)
                    .putLong(key("base"), calculateFromTimePoint(field, timestamp))
                    .putLong(key("anchor"), anchor).apply()
                if (mode == "down") state.edit().putLong(key("duration"), calculateFromTimePoint(field, timestamp)).apply()
                sync()
                rebuildEditor()
            }, selected.get(java.util.Calendar.HOUR_OF_DAY), selected.get(java.util.Calendar.MINUTE), true).show()
        }, selected.get(java.util.Calendar.YEAR), selected.get(java.util.Calendar.MONTH),
            selected.get(java.util.Calendar.DAY_OF_MONTH)).apply { setTitle(title) }.show()
    }

    private fun calculateFromTimePoint(field: String, timestamp: Long): Long {
        val difference = if (field == "start_at") System.currentTimeMillis() - timestamp
            else timestamp - System.currentTimeMillis()
        return difference.coerceIn(0L, 999L * 60L * 60L * 1000L)
    }

    private fun startAnchorForTimePoint(field: String): Long {
        val timestamp = state.getLong(key(field), 0L)
        val delay = if (field == "start_at") (timestamp - System.currentTimeMillis()).coerceAtLeast(0L) else 0L
        return SystemClock.elapsedRealtime() + delay
    }

    private fun calibrateTimePoint(field: String, down: Boolean) {
        val timestamp = state.getLong(key(field), 0L)
        if (timestamp <= 0L) {
            Toast.makeText(this, "请先选择具体时间点", Toast.LENGTH_SHORT).show()
            return
        }
        val running = state.getBoolean(key("running"), false)
        val base = calculateFromTimePoint(field, timestamp)
        state.edit().putLong(key("base"), base).putLong(key("anchor"), if (down) SystemClock.elapsedRealtime() else startAnchorForTimePoint(field))
            .putBoolean(key("running"), running && (!down || base > 0L))
            .apply()
        if (down) state.edit().putLong(key("duration"), base).apply()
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
        return (base + if (state.getBoolean(key("running"), false)) (SystemClock.elapsedRealtime() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0) else 0).coerceAtLeast(0)
    }

    private fun remaining(): Long {
        val base = state.getLong(key("base"), state.getLong(key("duration"), 0L))
        return (base - if (state.getBoolean(key("running"), false)) (SystemClock.elapsedRealtime() - state.getLong(key("anchor"), 0L)).coerceAtLeast(0) else 0).coerceAtLeast(0)
    }

    private fun toggleStopwatch() {
        if (state.getBoolean(key("running"), false)) {
            state.edit().putLong(key("base"), elapsed()).putBoolean(key("running"), false).apply()
        } else {
            if (state.getLong(key("start_at"), 0L) <= 0L) {
                val now = System.currentTimeMillis()
                state.edit().putLong(key("start_at"), now).putLong(key("base"), 0L).apply()
            }
            val startAt = state.getLong(key("start_at"), 0L)
            val base = state.getLong(key("base"), 0L)
            val resumedBase = if (base == 0L && startAt > 0L) calculateFromTimePoint("start_at", startAt) else base
            state.edit().putLong(key("base"), resumedBase).putLong(key("anchor"), startAnchorForTimePoint("start_at"))
                .putBoolean(key("running"), true).apply()
        }
        sync()
        rebuildEditor()
    }

    private fun resetStopwatch() {
        val startAt = state.getLong(key("start_at"), 0L)
        val base = if (startAt > 0L) calculateFromTimePoint("start_at", startAt) else 0L
        state.edit().putLong(key("base"), base).putLong(key("anchor"), SystemClock.elapsedRealtime())
            .putBoolean(key("running"), false).apply()
        sync()
        rebuildEditor()
    }

    private fun toggleCountdown() {
        if (state.getBoolean(key("running"), false)) {
            state.edit().putLong(key("base"), remaining()).putBoolean(key("running"), false).apply()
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
            if (start <= 0L) {
                Toast.makeText(this, "目标时间已到或已过，请重新选择或校准", Toast.LENGTH_SHORT).show()
                return
            }
            state.edit().putLong(key("anchor"), SystemClock.elapsedRealtime()).putBoolean(key("running"), true).apply()
        }
        sync()
        rebuildEditor()
    }

    private fun resetCountdown() {
        val targetAt = state.getLong(key("target_at"), 0L)
        val base = if (targetAt > 0L) calculateFromTimePoint("target_at", targetAt) else 0L
        state.edit().putLong(key("duration"), base).putLong(key("base"), base)
            .putLong(key("anchor"), SystemClock.elapsedRealtime()).putBoolean(key("running"), false).apply()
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
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
    }

    private fun render() {
        val clockMode = mode == "clock"
        clock.visibility = if (clockMode) View.VISIBLE else View.GONE
        value.visibility = if (clockMode) View.GONE else View.VISIBLE
        when (mode) {
            "clock" -> {
                val zone = state.getString(key("city_zone"), TimeZone.getDefault().id) ?: TimeZone.getDefault().id
                clock.timeZone = zone
                details.text = state.getString(key("city_name"), "本地时间") ?: "本地时间"
            }
            "up" -> {
                value.text = format(elapsed())
                details.text = if (state.getBoolean(key("running"), false)) "第${group + 1}组 · 正在计时" else "第${group + 1}组 · 已暂停"
            }
            else -> {
                val ms = remaining()
                value.text = format(ms)
                details.text = if (state.getBoolean(key("running"), false)) "第${group + 1}组 · 倒计时中" else if (ms == 0L) "第${group + 1}组 · 已结束" else "第${group + 1}组 · 已暂停"
                val finishKey = "down_${group + 1}"
                if (state.getBoolean(key("running"), false) && ms == 0L && lastFinishedKey != finishKey) {
                    lastFinishedKey = finishKey
                    state.edit().putBoolean(key("running"), false).putLong(key("base"), 0L).apply()
                    Toast.makeText(this, "第${group + 1}组倒计时结束", Toast.LENGTH_LONG).show()
                    BigClockWidgetProvider.updateAll(this)
                }
            }
        }
    }

    private fun sync() {
        render()
        BigClockWidgetProvider.updateAll(this)
    }

    override fun onResume() {
        super.onResume()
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
