package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import org.isoron.uhabits.widgets.BigClockWidgetProvider

/** Settings for the Big Clock detail page and its shared countdown behavior. */
class BigClockPageSettingsActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(BigClockActivity.PREFS, MODE_PRIVATE) }

    private fun refreshPauseSymbolTargets() {
        BigClockWidgetProvider.updateAll(this)
        try {
            startService(android.content.Intent(this, FloatingTimerService::class.java)
                .setAction(FloatingTimerService.ACTION_REFRESH))
        } catch (_: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "大字钟页面设置"
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        fun label(text: String, size: Float = 13f, top: Int = 5) {
            root.addView(TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(primary)
                setPadding(0, dp(top), 0, dp(2))
            })
        }

        // Subtle full-width separators between independent settings sections.
        fun sectionDivider() {
            root.addView(android.view.View(this).apply {
                setBackgroundColor(if (dark) Color.rgb(76, 79, 86) else Color.rgb(214, 218, 224))
            }, LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(8)
                bottomMargin = dp(3)
            })
        }
        fun themedSpinnerAdapter(items: List<String>) = object : ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item, items
        ) {
            private fun row(position: Int): TextView = TextView(this@BigClockPageSettingsActivity).apply {
                text = getItem(position)
                textSize = 13f
                setTextColor(primary)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                setBackgroundColor(if (dark) Color.rgb(48, 50, 56) else Color.WHITE)
            }
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View = row(position)
            override fun getDropDownView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View = row(position)
        }

        label("大字钟页面参数", 17f, 3)
        root.addView(TextView(this).apply {
            text = "这里管理页面默认显示方式，以及所有倒计时共用的到点行为。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(5))
        })
        label("默认打开功能", 13f, 2)
        val modes = listOf("当前时间", "正计时", "倒计时")
        val modeKeys = listOf("clock", "up", "down")
        val modeSpinner = Spinner(this).apply {
            adapter = themedSpinnerAdapter(modes)
            setSelection(modeKeys.indexOf(state.getString("page_default_mode", "clock")).coerceAtLeast(0), false)
        }
        root.addView(modeSpinner, LinearLayout.LayoutParams(-1, dp(38)))
        label("默认组")
        val groupSpinner = Spinner(this).apply {
            adapter = themedSpinnerAdapter((1..3).map { "第" + it + "组" })
            setSelection(state.getInt("page_default_group", 0).coerceIn(0, 2), false)
        }
        root.addView(groupSpinner, LinearLayout.LayoutParams(-1, dp(38)))
        modeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                state.edit().putString("page_default_mode", modeKeys[position]).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        groupSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                state.edit().putInt("page_default_group", position).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }

        sectionDivider()
        label("小时为零时的显示方式", 13f, 8)
        root.addView(TextView(this).apply {
            text = "以下三项分别独立设置，互不影响。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(3))
        })
        val hourModes = listOf("显示 00（两位）", "显示 0（一位）", "隐藏小时")
        fun addHourDisplaySetting(title: String, key: String, defaultValue: Int) {
            label(title, 12f, 4)
            val spinner = Spinner(this).apply {
                adapter = themedSpinnerAdapter(hourModes)
                setSelection(state.getInt(key, defaultValue).coerceIn(0, 2), false)
            }
            root.addView(spinner, LinearLayout.LayoutParams(-1, dp(36)))
            spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    state.edit().putInt(key, position.coerceIn(0, 2)).apply()
                    if (key == "hour_display_widget") {
                        BigClockWidgetProvider.updateAll(this@BigClockPageSettingsActivity)
                    }
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            }
        }
        addHourDisplaySetting("大字桌面组件", "hour_display_widget", 2)
        addHourDisplaySetting("大字详情页", "hour_display_detail", 1)
        addHourDisplaySetting("大字悬浮菜单", "hour_display_floating", 1)

        sectionDivider()
        label("倒计时到点设置", 13f, 8)
        root.addView(TextView(this).apply {
            text = "以下设置对三组倒计时统一生效，桌面组件、全屏钟和悬浮钟共用。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(4))
        })
        val vibrationSwitch = Switch(this).apply {
            text = "到点震动提醒"
            textSize = 13f
            setTextColor(primary)
            isChecked = state.getBoolean(BigClockAlarmReceiver.KEY_VIBRATION_ENABLED, true)
        }
        root.addView(vibrationSwitch, LinearLayout.LayoutParams(-1, dp(36)))
        vibrationSwitch.setOnCheckedChangeListener { _, checked ->
            state.edit().putBoolean(BigClockAlarmReceiver.KEY_VIBRATION_ENABLED, checked).apply()
        }

        val durationLabel = TextView(this).apply { setTextColor(primary); textSize = 12f }
        label("震动时长", 13f, 4)
        root.addView(durationLabel)
        val duration = state.getInt(BigClockAlarmReceiver.KEY_VIBRATION_DURATION, 1000).coerceIn(200, 5000)
        val durationBar = SeekBar(this).apply { max = 48; progress = ((duration - 200) / 100).coerceIn(0, 48) }
        root.addView(durationBar, LinearLayout.LayoutParams(-1, dp(32)))
        fun updateDurationLabel(value: Int) { durationLabel.text = value.toString() + " 毫秒" }
        updateDurationLabel(200 + durationBar.progress * 100)
        durationBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = 200 + progress * 100
                updateDurationLabel(value)
                state.edit().putInt(BigClockAlarmReceiver.KEY_VIBRATION_DURATION, value).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        val strengthLabel = TextView(this).apply { setTextColor(primary); textSize = 12f }
        label("震动强度", 13f, 4)
        root.addView(strengthLabel)
        val strength = state.getInt(BigClockAlarmReceiver.KEY_VIBRATION_AMPLITUDE, 128).coerceIn(1, 255)
        val strengthBar = SeekBar(this).apply { max = 254; progress = strength - 1 }
        root.addView(strengthBar, LinearLayout.LayoutParams(-1, dp(32)))
        fun updateStrengthLabel(value: Int) { strengthLabel.text = value.toString() + " / 255" }
        updateStrengthLabel(strengthBar.progress + 1)
        strengthBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + 1
                updateStrengthLabel(value)
                state.edit().putInt(BigClockAlarmReceiver.KEY_VIBRATION_AMPLITUDE, value).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        root.addView(Button(this).apply {
            text = "测试震动"
            textSize = 13f
            isAllCaps = false
            minHeight = dp(34)
            setTextColor(Color.DKGRAY)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(232, 236, 242))
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                BigClockAlarmReceiver.vibrateNow(
                    this@BigClockPageSettingsActivity,
                    state.getInt(BigClockAlarmReceiver.KEY_VIBRATION_DURATION, 1000),
                    state.getInt(BigClockAlarmReceiver.KEY_VIBRATION_AMPLITUDE, 128)
                )
            }
        }, LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin = dp(2) })

        label("倒计时到零后的行为", 13f, 8)
        val afterZeroSpinner = Spinner(this).apply {
            adapter = themedSpinnerAdapter(listOf("归零停止", "继续计时（显示 + 超时）"))
            setSelection(state.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0).coerceIn(0, 1), false)
        }
        root.addView(afterZeroSpinner, LinearLayout.LayoutParams(-1, dp(36)))
        afterZeroSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                state.edit().putInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, position.coerceIn(0, 1)).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        root.addView(TextView(this).apply {
            text = "继续计时会在归零后显示 +00:00:01，表示已经超时 1 秒。震动时长和强度受设备振动能力限制。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, 0)
        })
        root.addView(TextView(this).apply {
            text = "以上为全局倒计时参数，不会改变桌面组件的外观设置。"
            textSize = 11f
            setTextColor(secondary)
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        })

        // Compact pause-symbol editor at the bottom of Big Clock page settings.
        sectionDivider()
        label("暂停符号", 13f, 8)
        root.addView(TextView(this).apply {
            text = "可自行输入；勾选的项目同步使用同一符号。"
            textSize = 10f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(2))
        })
        val pauseTargets = listOf(
            Triple("桌面", "pause_symbol_widget", "pause_symbol_sync_widget"),
            Triple("详情", "pause_symbol_detail", "pause_symbol_sync_detail"),
            Triple("悬浮", "pause_symbol_floating", "pause_symbol_sync_floating")
        )
        val pauseInputs = mutableListOf<android.widget.EditText>()
        val pauseChecks = mutableListOf<android.widget.CheckBox>()
        val pauseSizeInputs = mutableListOf<android.widget.EditText>()
        val pauseFollowChecks = mutableListOf<android.widget.CheckBox>()
        val defaultPauseSizes = listOf(
            if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) 80 else 88,
            58,
            getSharedPreferences("floating_timer_multi", MODE_PRIVATE).getInt("global_font_size", 18).coerceIn(10, 80)
        )
        pauseTargets.forEachIndexed { index, target ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = target.first
                textSize = 11f
                setTextColor(primary)
            }, LinearLayout.LayoutParams(dp(36), dp(32)))
            val input = android.widget.EditText(this).apply {
                setSingleLine(true)
                textSize = 13f
                setTextColor(primary)
                setPadding(dp(4), 0, dp(4), 0)
                minHeight = dp(32)
                setText(state.getString(target.second, "") ?: "")
                hint = "符号"
            }
            row.addView(input, LinearLayout.LayoutParams(0, dp(32), 1f))
            val check = android.widget.CheckBox(this).apply {
                text = "同步"
                textSize = 10f
                setTextColor(primary)
                minHeight = dp(32)
                isChecked = state.getBoolean(target.third, false)
                setPadding(0, 0, 0, 0)
            }
            row.addView(check, LinearLayout.LayoutParams(dp(48), dp(32)))
            val sizeInput = android.widget.EditText(this).apply {
                setSingleLine(true)
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                textSize = 12f
                gravity = android.view.Gravity.CENTER
                setTextColor(primary)
                setPadding(dp(2), 0, dp(2), 0)
                minHeight = dp(32)
                val stored = state.getInt("pause_symbol_size_" + listOf("widget", "detail", "floating")[index], 0)
                setText((if (stored > 0) stored else defaultPauseSizes[index]).toString())
            }
            row.addView(sizeInput, LinearLayout.LayoutParams(dp(42), dp(32)))
            val follow = android.widget.CheckBox(this).apply {
                text = "跟随"
                textSize = 10f
                setTextColor(primary)
                minHeight = dp(32)
                isChecked = state.getBoolean("pause_symbol_follow_" + listOf("widget", "detail", "floating")[index], true)
                setPadding(0, 0, 0, 0)
                sizeInput.isEnabled = !isChecked
                sizeInput.alpha = if (isChecked) 0.55f else 1f
            }
            row.addView(follow, LinearLayout.LayoutParams(dp(56), dp(32)))
            root.addView(row, LinearLayout.LayoutParams(-1, dp(34)))
            pauseInputs.add(input)
            pauseChecks.add(check)
            pauseSizeInputs.add(sizeInput)
            pauseFollowChecks.add(follow)
        }
        pauseTargets.forEachIndexed { index, target ->
            pauseInputs[index].addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val value = s?.toString() ?: ""
                    state.edit().putString(target.second, value).apply()
                    if (pauseChecks[index].isChecked) {
                        pauseTargets.indices.filter { it != index && pauseChecks[it].isChecked }.forEach { peer ->
                            if (pauseInputs[peer].text.toString() != value) pauseInputs[peer].setText(value)
                        }
                    }
                    BigClockWidgetProvider.updateAll(this@BigClockPageSettingsActivity)
                    try {
                        startService(android.content.Intent(this@BigClockPageSettingsActivity, FloatingTimerService::class.java)
                            .setAction(FloatingTimerService.ACTION_REFRESH))
                    } catch (_: Exception) {}
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            pauseChecks[index].setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean(target.third, checked).apply()
                if (checked) {
                    val peer = pauseTargets.indices.firstOrNull { it != index && pauseChecks[it].isChecked }
                    if (peer != null) pauseInputs[index].setText(pauseInputs[peer].text.toString())
                }
            }
            val sizeKey = "pause_symbol_size_" + listOf("widget", "detail", "floating")[index]
            pauseSizeInputs[index].addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val size = s?.toString()?.toIntOrNull()?.coerceIn(1, 200) ?: 0
                    if (size > 0) state.edit().putInt(sizeKey, size).apply()
                    refreshPauseSymbolTargets()
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            pauseFollowChecks[index].setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean("pause_symbol_follow_" + listOf("widget", "detail", "floating")[index], checked).apply()
                pauseSizeInputs[index].isEnabled = !checked
                pauseSizeInputs[index].alpha = if (checked) 0.55f else 1f
                refreshPauseSymbolTargets()
            }
        }
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
}
