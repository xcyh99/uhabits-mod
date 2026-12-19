package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.media.RingtoneManager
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
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import org.isoron.uhabits.widgets.BigClockWidgetProvider

/** Settings for the Big Clock detail page and its shared countdown behavior. */
class BigClockPageSettingsActivity : AppCompatActivity() {
    private var alarmSoundSummary: TextView? = null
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

        sectionDivider()
        label("闹钟声音设置", 13f, 8)
        root.addView(TextView(this).apply {
            text = "这里统一设置声音来源、时长和音量。声音总开关开启后，还需在大字钟主界面分别开启倒1、倒2或倒3；震动提醒独立运行。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(4))
        })
        val soundSwitch = Switch(this).apply {
            text = "闹钟声音总开关"
            textSize = 13f
            setTextColor(primary)
            isChecked = state.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false)
        }
        root.addView(soundSwitch, LinearLayout.LayoutParams(-1, dp(36)))
        soundSwitch.setOnCheckedChangeListener { _, checked ->
            state.edit().putBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, checked).apply()
        }

        alarmSoundSummary = TextView(this).apply {
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, dp(3))
        }
        root.addView(alarmSoundSummary)
        refreshAlarmSoundSummary()
        val soundButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        soundButtons.addView(Button(this).apply {
            text = "系统铃声"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val pick = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,
                        RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION or RingtoneManager.TYPE_RINGTONE)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "选择倒计时提醒声音")
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    val current = state.getString(BigClockAlarmReceiver.KEY_SOUND_URI, null)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        current?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                }
                startActivityForResult(pick, REQUEST_PICK_SYSTEM_SOUND)
            }
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        soundButtons.addView(Button(this).apply {
            text = "选择声音文件"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "audio/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                startActivityForResult(pick, REQUEST_PICK_AUDIO_FILE)
            }
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        root.addView(soundButtons)

        val soundDurationLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(primary)
            text = "播放时长（秒，0为持续播放）"
            setPadding(0, dp(5), 0, dp(2))
        }
        root.addView(soundDurationLabel)
        val soundDurationInput = android.widget.EditText(this).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            textSize = 13f
            setTextColor(primary)
            setPadding(dp(8), 0, dp(8), 0)
            setText(state.getInt(BigClockAlarmReceiver.KEY_SOUND_DURATION_SECONDS, 30).toString())
            hint = "秒数，0表示持续播放"
        }
        root.addView(soundDurationInput, LinearLayout.LayoutParams(-1, dp(38)))
        soundDurationInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                s?.toString()?.toIntOrNull()?.let {
                    state.edit().putInt(BigClockAlarmReceiver.KEY_SOUND_DURATION_SECONDS, it.coerceIn(0, 3600)).apply()
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        soundDurationInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = soundDurationInput.text.toString().toIntOrNull()?.coerceIn(0, 3600) ?: 30
                soundDurationInput.setText(value.toString())
                state.edit().putInt(BigClockAlarmReceiver.KEY_SOUND_DURATION_SECONDS, value).apply()
            }
        }

        val soundVolumeLabel = TextView(this).apply { textSize = 12f; setTextColor(primary) }
        label("声音大小", 13f, 4)
        root.addView(soundVolumeLabel)
        val soundVolume = state.getInt(BigClockAlarmReceiver.KEY_SOUND_VOLUME, 70).coerceIn(0, 100)
        val soundVolumeBar = SeekBar(this).apply { max = 100; progress = soundVolume }
        root.addView(soundVolumeBar, LinearLayout.LayoutParams(-1, dp(32)))
        fun updateSoundVolumeLabel(value: Int) { soundVolumeLabel.text = "$value%" }
        updateSoundVolumeLabel(soundVolume)
        soundVolumeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateSoundVolumeLabel(progress)
                state.edit().putInt(BigClockAlarmReceiver.KEY_SOUND_VOLUME, progress).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        val soundTestButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        soundTestButtons.addView(Button(this).apply {
            text = "试听声音"
            textSize = 13f
            isAllCaps = false
            setOnClickListener {
                val seconds = soundDurationInput.text.toString().toIntOrNull()?.coerceIn(0, 3600) ?: 30
                state.edit().putInt(BigClockAlarmReceiver.KEY_SOUND_DURATION_SECONDS, seconds).apply()
                BigClockAlarmReceiver.playSound(this@BigClockPageSettingsActivity, seconds, soundVolumeBar.progress)
            }
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        soundTestButtons.addView(Button(this).apply {
            text = "停止声音"
            textSize = 13f
            isAllCaps = false
            setOnClickListener { BigClockAlarmReceiver.stopSound(this@BigClockPageSettingsActivity) }
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        root.addView(soundTestButtons)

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
            text = "声音参数由三组倒计时共用；每组是否播放声音，在大字钟主界面单独控制。不会改变桌面组件的外观设置。"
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

        // Shared custom alarm marker settings for widget, detail, floating and fullscreen surfaces.
        sectionDivider()
        label("闹钟标识设置", 13f, 8)
        root.addView(TextView(this).apply {
            text = "当前倒计时组启用了闹钟声音时显示；四个显示位置共用此设置。"
            textSize = 10f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(3))
        })
        fun refreshAlarmMarkerTargets() {
            BigClockWidgetProvider.updateAll(this@BigClockPageSettingsActivity)
            try {
                startService(Intent(this@BigClockPageSettingsActivity, FloatingTimerService::class.java)
                    .setAction(FloatingTimerService.ACTION_REFRESH))
            } catch (_: Exception) {}
        }
        val markerEnabled = Switch(this).apply {
            text = "显示闹钟标识"
            textSize = 13f
            setTextColor(primary)
            isChecked = state.getBoolean(BigClockAlarmReceiver.KEY_MARKER_ENABLED, true)
        }
        root.addView(markerEnabled, LinearLayout.LayoutParams(-1, dp(36)))
        markerEnabled.setOnCheckedChangeListener { _, checked ->
            state.edit().putBoolean(BigClockAlarmReceiver.KEY_MARKER_ENABLED, checked).apply()
            refreshAlarmMarkerTargets()
        }
        label("自定义标识符号", 12f, 4)
        val markerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val markerInput = android.widget.EditText(this).apply {
            setSingleLine(true)
            textSize = 18f
            setTextColor(primary)
            setPadding(dp(8), 0, dp(8), 0)
            minHeight = dp(38)
            setText(state.getString(BigClockAlarmReceiver.KEY_MARKER_SYMBOL, "♫") ?: "♫")
            hint = "输入符号"
        }
        markerRow.addView(markerInput, LinearLayout.LayoutParams(0, dp(38), 1f))
        markerRow.addView(Button(this).apply {
            text = "恢复默认"
            textSize = 11f
            isAllCaps = false
            setOnClickListener { markerInput.setText("♫") }
        }, LinearLayout.LayoutParams(dp(92), dp(36)).apply { marginStart = dp(6) })
        root.addView(markerRow)
        markerInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                state.edit().putString(BigClockAlarmReceiver.KEY_MARKER_SYMBOL, s?.toString() ?: "").apply()
                refreshAlarmMarkerTargets()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        label("标识颜色", 12f, 5)
        val markerColorButton = Button(this).apply {
            textSize = 12f
            isAllCaps = false
            minHeight = dp(36)
            fun refreshColor(color: Int) {
                text = String.format("#%06X", 0xFFFFFF and color)
                backgroundTintList = android.content.res.ColorStateList.valueOf(color)
                setTextColor(if (androidx.core.graphics.ColorUtils.calculateLuminance(color) < 0.45) Color.WHITE else Color.BLACK)
            }
            refreshColor(state.getInt(BigClockAlarmReceiver.KEY_MARKER_COLOR, 0xFF20C55A.toInt()))
            setOnClickListener {
                val tag = "big_clock_alarm_marker_color"
                if (supportFragmentManager.isStateSaved) return@setOnClickListener
                if (supportFragmentManager.fragments.any { it is ColorPickerDialog && it.dialog?.isShowing == true }) return@setOnClickListener
                if (supportFragmentManager.findFragmentByTag(tag) != null) return@setOnClickListener
                ColorPickerDialog().apply {
                    setInitialColor(state.getInt(BigClockAlarmReceiver.KEY_MARKER_COLOR, 0xFF20C55A.toInt()))
                    setDialogTitle("闹钟标识颜色")
                    setListener { picked ->
                        state.edit().putInt(BigClockAlarmReceiver.KEY_MARKER_COLOR, picked.argb).apply()
                        refreshColor(picked.argb)
                        refreshAlarmMarkerTargets()
                    }
                }.showNow(supportFragmentManager, tag)
            }
        }
        root.addView(markerColorButton, LinearLayout.LayoutParams(-1, dp(36)))

        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
    private fun refreshAlarmSoundSummary() {
        val uriText = state.getString(BigClockAlarmReceiver.KEY_SOUND_URI, null)
        val description = if (uriText.isNullOrBlank()) {
            "当前声音：系统默认闹钟铃声"
        } else {
            val title = runCatching { RingtoneManager.getRingtone(this, Uri.parse(uriText))?.getTitle(this) }.getOrNull()
            "当前声音：" + (title?.takeIf { it.isNotBlank() } ?: "已选择的音频文件")
        }
        alarmSoundSummary?.text = description
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_PICK_SYSTEM_SOUND -> {
                val uri = data.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                state.edit().putString(BigClockAlarmReceiver.KEY_SOUND_URI, uri?.toString()).apply()
                refreshAlarmSoundSummary()
            }
            REQUEST_PICK_AUDIO_FILE -> {
                val uri = data.data ?: return
                runCatching {
                    contentResolver.takePersistableUriPermission(uri,
                        data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                state.edit().putString(BigClockAlarmReceiver.KEY_SOUND_URI, uri.toString()).apply()
                refreshAlarmSoundSummary()
            }
        }
    }

    companion object {
        private const val REQUEST_PICK_SYSTEM_SOUND = 5301
        private const val REQUEST_PICK_AUDIO_FILE = 5302
    }
}
