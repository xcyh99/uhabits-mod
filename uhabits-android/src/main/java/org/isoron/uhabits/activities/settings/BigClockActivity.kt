package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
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

/** One desktop widget containing three modes, each with five independent groups. */
class BigClockActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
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
    private var cityName: EditText? = null
    private var cityZone: EditText? = null
    private var durationFields: List<EditText> = emptyList()
    private var lastFinishedKey = ""

    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "大字钟"
        migrateLegacyState()
        mode = state.getString("mode", "clock") ?: "clock"
        group = state.getInt(groupSelectionKey(mode), 0).coerceIn(0, 4)
        buildPage()
        render()
    }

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
            setPadding(dp(16), dp(14), dp(16), dp(22))
            setBackgroundColor(org.isoron.uhabits.utils.StyledResources(this@BigClockActivity).getColor(R.attr.contrast0))
        }
        root.addView(TextView(this).apply {
            text = "大字钟"
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "每种功能独立管理五组"
            textSize = 12f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        })

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        modeButtons = listOf("时" to "clock", "正" to "up", "倒" to "down").map { (label, key) ->
            TextView(this).apply {
                text = label
                textSize = 17f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener { selectMode(key) }
            }.also { modes.addView(it, LinearLayout.LayoutParams(0, dp(46), 1f)) }
        }
        root.addView(modes)

        val groupRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        groupButtons = (0..4).map { index ->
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

        root.addView(TextView(this).apply {
            text = "桌面背景"
            textSize = 15f
            setTextColor(primary)
            setPadding(0, dp(18), 0, dp(6))
        })
        val colorButton = Button(this).apply {
            text = "背景颜色（通用调色板）"
            setOnClickListener { openColorPicker() }
        }
        root.addView(colorButton, LinearLayout.LayoutParams(-1, -2))
        val opacityLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, dp(8), 0, 0)
        }
        val opacity = SeekBar(this).apply {
            max = 255
            progress = state.getInt("background_alpha", 190)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    opacityLabel.text = "背景透明度：${progress * 100 / 255}%"
                    if (fromUser) {
                        state.edit().putInt("background_alpha", progress).apply()
                        BigClockWidgetProvider.updateAll(this@BigClockActivity)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        opacityLabel.text = "背景透明度：${opacity.progress * 100 / 255}%"
        root.addView(opacityLabel)
        root.addView(opacity, LinearLayout.LayoutParams(-1, -2))
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun selectMode(next: String) {
        mode = next
        group = state.getInt(groupSelectionKey(mode), 0).coerceIn(0, 4)
        state.edit().putString("mode", mode).apply()
        rebuildEditor()
        render()
        BigClockWidgetProvider.updateAll(this)
    }

    private fun selectGroup(index: Int) {
        group = index.coerceIn(0, 4)
        state.edit().putInt(groupSelectionKey(mode), group).apply()
        rebuildEditor()
        render()
        BigClockWidgetProvider.updateAll(this)
    }

    private fun rebuildEditor() {
        val primary = primaryColor()
        val secondary = secondaryColor()
        modeButtons.forEachIndexed { index, button ->
            val active = listOf("clock", "up", "down")[index] == mode
            button.setTextColor(if (active) Color.WHITE else secondary)
            button.setBackgroundColor(if (active) 0xFF7650C8.toInt() else Color.TRANSPARENT)
        }
        groupButtons.forEachIndexed { index, button ->
            val active = index == group
            button.setTextColor(if (active) Color.WHITE else secondary)
            button.setBackgroundColor(if (active) 0xFF7650C8.toInt() else Color.TRANSPARENT)
        }
        editor.removeAllViews()
        when (mode) {
            "clock" -> buildCityEditor(primary, secondary)
            "up" -> buildStopwatchEditor(primary, secondary)
            else -> buildCountdownEditor(primary, secondary)
        }
    }

    private fun buildCityEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组城市时间", primary))
        cityName = EditText(this).apply {
            hint = "城市名称，例如：东京"
            setSingleLine(true)
            setText(state.getString(key("city_name"), if (group == 0) "本地时间" else ""))
        }
        cityZone = EditText(this).apply {
            hint = "时区，例如：Asia/Tokyo"
            setSingleLine(true)
            setText(state.getString(key("city_zone"), if (group == 0) TimeZone.getDefault().id else ""))
        }
        editor.addView(cityName)
        editor.addView(cityZone)
        editor.addView(button("保存第${group + 1}组城市") {
            val name = cityName?.text?.toString()?.trim().orEmpty()
            val zone = cityZone?.text?.toString()?.trim().orEmpty()
            if (name.isBlank() || zone.isBlank() || TimeZone.getTimeZone(zone).id == "GMT" && zone != "GMT") {
                Toast.makeText(this, "请填写城市名称和有效时区，例如 Asia/Tokyo", Toast.LENGTH_LONG).show()
                return@button
            }
            state.edit().putString(key("city_name"), name).putString(key("city_zone"), zone).apply()
            sync()
            Toast.makeText(this, "已保存第${group + 1}组", Toast.LENGTH_SHORT).show()
        })
    }

    private fun buildStopwatchEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组正计时", primary))
        editor.addView(button(if (state.getBoolean(key("running"), false)) "暂停" else "开始") { toggleStopwatch() })
        editor.addView(button("重置") { resetStopwatch() })
    }

    private fun buildCountdownEditor(primary: Int, secondary: Int) {
        editor.addView(label("第${group + 1}组倒计时", primary))
        val duration = state.getLong(key("duration"), 0L) / 1000L
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun field(hint: String, number: Long) = EditText(this).apply {
            this.hint = hint
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            gravity = Gravity.CENTER
            textSize = 18f
            setText(number.toString().padStart(2, '0'))
        }
        durationFields = listOf(field("时", duration / 3600), field("分", duration % 3600 / 60), field("秒", duration % 60))
        durationFields.forEachIndexed { index, edit ->
            row.addView(edit, LinearLayout.LayoutParams(0, dp(52), 1f))
            if (index < 2) row.addView(TextView(this).apply { text = ":"; textSize = 20f; setTextColor(primary) })
        }
        editor.addView(row)
        editor.addView(button("保存倒计时时长") { saveCountdownDuration() })
        editor.addView(button(if (state.getBoolean(key("running"), false)) "暂停" else "开始") { toggleCountdown() })
        editor.addView(button("重置") { resetCountdown() })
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
    private fun groupSelectionKey(which: String) = "${which}_selected_group"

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
            state.edit().putLong(key("anchor"), SystemClock.elapsedRealtime()).putBoolean(key("running"), true).apply()
        }
        sync()
        rebuildEditor()
    }

    private fun resetStopwatch() {
        state.edit().putLong(key("base"), 0L).putLong(key("anchor"), SystemClock.elapsedRealtime()).putBoolean(key("running"), false).apply()
        sync()
        rebuildEditor()
    }

    private fun readDuration(): Long {
        val h = durationFields.getOrNull(0)?.text?.toString()?.toLongOrNull() ?: 0L
        val m = durationFields.getOrNull(1)?.text?.toString()?.toLongOrNull() ?: 0L
        val s = durationFields.getOrNull(2)?.text?.toString()?.toLongOrNull() ?: 0L
        return ((h.coerceAtMost(999) * 3600 + m.coerceAtMost(59) * 60 + s.coerceAtMost(59)) * 1000L)
    }

    private fun saveCountdownDuration() {
        val duration = readDuration()
        state.edit().putLong(key("duration"), duration).putLong(key("base"), duration).putBoolean(key("running"), false).apply()
        sync()
        rebuildEditor()
    }

    private fun toggleCountdown() {
        if (state.getBoolean(key("running"), false)) {
            state.edit().putLong(key("base"), remaining()).putBoolean(key("running"), false).apply()
        } else {
            val start = state.getLong(key("base"), state.getLong(key("duration"), 0L)).takeIf { it > 0L } ?: readDuration()
            if (start <= 0L) {
                Toast.makeText(this, "请先设置倒计时时长", Toast.LENGTH_SHORT).show()
                return
            }
            state.edit().putLong(key("base"), start).putLong(key("duration"), start).putLong(key("anchor"), SystemClock.elapsedRealtime()).putBoolean(key("running"), true).apply()
        }
        sync()
        rebuildEditor()
    }

    private fun resetCountdown() {
        val duration = state.getLong(key("duration"), 0L)
        state.edit().putLong(key("base"), duration).putBoolean(key("running"), false).apply()
        sync()
        rebuildEditor()
    }

    private fun openColorPicker() {
        val current = state.getInt("background_color", 0xFF33343A.toInt())
        val dialog = ColorPickerDialog().apply {
            setInitialColor(current)
            setDialogTitle("大字钟背景颜色")
            setListener(OnColorPickedCallback { picked: PaletteColor ->
                state.edit().putInt("background_color", picked.toInt()).apply()
                BigClockWidgetProvider.updateAll(this@BigClockActivity)
            })
        }
        dialog.show(supportFragmentManager, "big-clock-color")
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
        rebuildEditor()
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
        const val PREFS = "big_clock_state"
    }
}
