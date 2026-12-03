package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.EditText
import android.widget.Button
import android.text.Editable
import android.text.TextWatcher
import android.text.InputType
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.DaysSinceLastCheckinWidgetProvider
import org.isoron.uhabits.widgets.DaysSinceLastCheckinView

class DayCountWidgetSettingsActivity : AppCompatActivity() {
    private val positiveUpper = "widget_positive_upper_spacing_ratio"
    private val positiveLower = "widget_positive_lower_spacing_ratio"
    private val unmarkedUpper = "widget_unmarked_upper_spacing_ratio"
    private val unmarkedLower = "widget_unmarked_lower_spacing_ratio"
    private val positiveEqual = "widget_positive_spacing_equal"
    private val unmarkedEqual = "widget_unmarked_spacing_equal"
    private val syncKey = "widget_day_count_spacing_sync"
    private val positiveWeight = "widget_positive_digit_spacing_weight"
    private val unmarkedWeight = "widget_unmarked_digit_spacing_weight"
    private val positiveWidthScale = "widget_positive_digit_width_scale"
    private val unmarkedWidthScale = "widget_unmarked_digit_width_scale"
    private val positiveHorizontalPadding = "widget_positive_horizontal_padding_dp"
    private val unmarkedHorizontalPadding = "widget_unmarked_horizontal_padding_dp"
    private var livePreview: DaysSinceLastCheckinView? = null

    private val preferences by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val density by lazy { resources.displayMetrics.density }
    private fun dp(value: Int) = (value * density).toInt()
    private val dark: Boolean
        get() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val primary: Int get() = if (dark) Color.WHITE else Color.BLACK
    private val secondary: Int get() = if (dark) Color.LTGRAY else Color.DKGRAY
    private val pageBackground: Int get() = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)

    override fun onCreate(savedInstanceState: Bundle?) {
        val appPreferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, appPreferences).apply()
        super.onCreate(savedInstanceState)
        val group = intent.getStringExtra(EXTRA_GROUP)
        if (group == null) showGroupMenu() else showGroupSettings(group)
    }

    private fun root(titleText: String): LinearLayout {
        title = titleText
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(pageBackground)
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = titleText
                textSize = 20f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(dp(2), dp(8), dp(2), dp(14))
            })
        }
    }

    private fun card(parent: LinearLayout, titleText: String, summary: String, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(14), dp(16))
            background = GradientDrawable().apply {
                setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(TextView(this).apply {
            text = titleText
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        labels.addView(TextView(this).apply {
            text = summary
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 26f
            setTextColor(secondary)
        })
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }

    private fun showGroupMenu() {
        val content = root("天数组件参数")
        content.addView(TextView(this).apply {
            text = "上下间距分别按组件内部可用高度的比例计算。两个数值设为相同，即为上下对称。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(14))
        })
        content.addView(Switch(this).apply {
            text = "正计天/倒计天 = 未打卡天"
            textSize = 15f
            setTextColor(primary)
            isChecked = preferences.getBoolean(syncKey, false)
            setPadding(dp(2), dp(8), dp(2), dp(12))
            setOnCheckedChangeListener { _, checked ->
                preferences.edit().putBoolean(syncKey, checked).apply()
                if (checked) {
                    preferences.edit()
                        .putFloat(unmarkedUpper, preferences.getFloat(positiveUpper, 0f))
                        .putFloat(unmarkedLower, preferences.getFloat(positiveLower, 0f))
                        .putBoolean(unmarkedEqual, preferences.getBoolean(positiveEqual, false))
                        .putFloat(unmarkedWeight, preferences.getFloat(positiveWeight, 1f))
                        .putFloat(unmarkedWidthScale, preferences.getFloat(positiveWidthScale, 1.18f))
                        .putFloat(unmarkedHorizontalPadding, preferences.getFloat(positiveHorizontalPadding, 7f))
                        .apply()
                }
                updateDayCountWidgets()
            }
        })
        content.addView(TextView(this).apply {
            text = "开启后，任一组参数发生变化，另一组会同步为相同数值。首次开启时以正计天和倒计天组件参数为准。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(14))
        })
        card(content, "正计天和倒计天组件参数", "分别调整第二行数字的上间距与下间距") {
            startActivity(Intent(this, DayCountWidgetSettingsActivity::class.java).putExtra(EXTRA_GROUP, GROUP_POSITIVE))
        }
        card(content, "未打卡天数组件参数", "分别调整第二行数字的上间距与下间距") {
            startActivity(Intent(this, DayCountWidgetSettingsActivity::class.java).putExtra(EXTRA_GROUP, GROUP_UNMARKED))
        }
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun showGroupSettings(group: String) {
        val isPositive = group == GROUP_POSITIVE
        val upperKey = if (isPositive) positiveUpper else unmarkedUpper
        val lowerKey = if (isPositive) positiveLower else unmarkedLower
        val equalKey = if (isPositive) positiveEqual else unmarkedEqual
        val mirroredEqualKey = if (isPositive) unmarkedEqual else positiveEqual
        val content = root(if (isPositive) "正计天和倒计天组件参数" else "未打卡天数组件参数")
        content.addView(TextView(this).apply {
            text = "数值范围：0%–25%。比例越大，第二行数字与对应文字行之间的留白越大，数字可用高度越小。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(14))
        })
        val mirroredUpperKey = if (isPositive) unmarkedUpper else positiveUpper
        val mirroredLowerKey = if (isPositive) unmarkedLower else positiveLower
        lateinit var upperSeek: SeekBar
        var lowerSeek: SeekBar? = null
        val equalSwitch = Switch(this).apply {
            text = "上间距 = 下间距"
            textSize = 15f
            setTextColor(primary)
            isChecked = preferences.getBoolean(equalKey, false)
            setPadding(dp(2), dp(8), dp(2), dp(10))
            setOnCheckedChangeListener { _, checked ->
                val upper = preferences.getFloat(upperKey, 0f)
                val editor = preferences.edit().putBoolean(equalKey, checked)
                if (checked) editor.putFloat(lowerKey, upper)
                if (preferences.getBoolean(syncKey, false)) {
                    editor.putBoolean(mirroredEqualKey, checked)
                    if (checked) {
                        editor.putFloat(mirroredUpperKey, upper)
                        editor.putFloat(mirroredLowerKey, upper)
                    }
                }
                editor.apply()
                if (checked) lowerSeek?.progress = (upper * 100f).toInt().coerceIn(0, 25)
                livePreview?.invalidate()
                updateDayCountWidgets()
            }
        }
        content.addView(equalSwitch)
        content.addView(TextView(this).apply {
            text = "勾选后，调整任一侧间距，另一侧会自动保持相同数值。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(10))
        })
        upperSeek = addSpacingControl(content, "第二行上间距", upperKey, mirroredUpperKey,
            equalKey, lowerKey, mirroredLowerKey, { lowerSeek })
        lowerSeek = addSpacingControl(content, "第二行下间距", lowerKey, mirroredLowerKey,
            equalKey, upperKey, mirroredUpperKey, { upperSeek })
        addDigitSpacingWeightControl(
            content,
            if (isPositive) positiveWeight else unmarkedWeight,
            if (isPositive) unmarkedWeight else positiveWeight
        )
        addHorizontalPaddingControl(
            content,
            if (isPositive) positiveHorizontalPadding else unmarkedHorizontalPadding,
            if (isPositive) unmarkedHorizontalPadding else positiveHorizontalPadding
        )
        addDigitWidthScaleControl(
            content,
            if (isPositive) positiveWidthScale else unmarkedWidthScale,
            if (isPositive) unmarkedWidthScale else positiveWidthScale
        )
        addLivePreview(content, isPositive)
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun addDigitSpacingWeightControl(parent: LinearLayout, key: String, mirroredKey: String) {
        parent.addView(TextView(this).apply {
            text = "数字字间距权重"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(18), dp(2), dp(4))
        })
        parent.addView(TextView(this).apply {
            text = "默认 100% 保持原有间距；0%取消额外间距；负值进一步压缩数字间距。范围 -20%–100%。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(6))
        })
        val initial = (preferences.getFloat(key, 1f) * 100f).toInt().coerceIn(-20, 100)
        val valueLabel = TextView(this).apply {
            text = "$initial%"
            textSize = 13f
            setTextColor(secondary)
        }
        parent.addView(valueLabel)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            setSingleLine(true)
            setText(initial.toString())
            setSelectAllOnFocus(true)
            setEms(5)
        }
        var updatingInput = false
        val seek = SeekBar(this).apply {
            max = 120
            progress = initial + 20
        }
        fun saveWeight(value: Int) {
            val bounded = value.coerceIn(-20, 100)
            val editor = preferences.edit().putFloat(key, bounded / 100f)
            if (preferences.getBoolean(syncKey, false)) editor.putFloat(mirroredKey, bounded / 100f)
            editor.apply()
            valueLabel.text = "$bounded%"
            livePreview?.digitSpacingWeightOverride = bounded / 100f
            livePreview?.invalidate()
            updateDayCountWidgets()
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress - 20
                valueLabel.text = "$value%"
                if (fromUser) {
                    saveWeight(value)
                    if (!input.hasFocus()) {
                        updatingInput = true
                        input.setText(value.toString())
                        updatingInput = false
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (updatingInput) return
                val value = s?.toString()?.toIntOrNull() ?: return
                val bounded = value.coerceIn(-20, 100)
                if (seek.progress != bounded + 20) seek.progress = bounded + 20
                saveWeight(bounded)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        parent.addView(seek, LinearLayout.LayoutParams(-1, -2))
        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = "%"
                setTextColor(secondary)
                setPadding(dp(6), 0, dp(12), 0)
            })
            addView(Button(this@DayCountWidgetSettingsActivity).apply {
                text = "恢复默认"
                setOnClickListener {
                    updatingInput = true
                    input.setText("100")
                    updatingInput = false
                    seek.progress = 120
                    saveWeight(100)
                }
            })
        })
    }



    private fun addHorizontalPaddingControl(parent: LinearLayout, key: String, mirroredKey: String) {
        parent.addView(TextView(this).apply {
            text = "左右留白（dp）"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(18), dp(2), dp(4))
        })
        parent.addView(TextView(this).apply {
            text = "左右始终使用相同数值。正值向内留白；0 不额外留白；负值扩展数字墨迹范围，超出组件的部分由边界裁切。范围 -20dp–20dp，默认 7dp。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(6))
        })
        val initial = preferences.getFloat(key, 7f).coerceIn(-20f, 20f)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
            setText(if (initial == initial.toInt().toFloat()) initial.toInt().toString() else initial.toString())
            setSelectAllOnFocus(true)
            setEms(7)
        }
        var updatingInput = false
        fun savePadding(value: Float) {
            val bounded = value.coerceIn(-20f, 20f)
            val editor = preferences.edit().putFloat(key, bounded)
            if (preferences.getBoolean(syncKey, false)) editor.putFloat(mirroredKey, bounded)
            editor.apply()
            livePreview?.horizontalPaddingOverride = bounded
            livePreview?.invalidate()
            updateDayCountWidgets()
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (updatingInput) return
                val value = s?.toString()?.toFloatOrNull() ?: return
                if (value.isFinite()) savePadding(value)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = "dp"
                setTextColor(secondary)
                setPadding(dp(8), 0, dp(12), 0)
            })
            addView(Button(this@DayCountWidgetSettingsActivity).apply {
                text = "恢复默认"
                setOnClickListener {
                    updatingInput = true
                    input.setText("7")
                    updatingInput = false
                    savePadding(7f)
                }
            })
        })
    }

    private fun addDigitWidthScaleControl(parent: LinearLayout, key: String, mirroredKey: String) {
        parent.addView(TextView(this).apply {
            text = "数字字形横向比例"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(18), dp(2), dp(4))
        })
        parent.addView(TextView(this).apply {
            text = "默认 118%（1.18f）；低于 100% 更瘦，高于 100% 更宽。范围 50%–500%。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(6))
        })
        val initial = (preferences.getFloat(key, 1.18f) * 100f).toInt().coerceIn(50, 500)
        val valueLabel = TextView(this).apply {
            text = "$initial%"
            textSize = 13f
            setTextColor(secondary)
        }
        parent.addView(valueLabel)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setText(initial.toString())
            setSelectAllOnFocus(true)
            setEms(5)
        }
        var updatingInput = false
        val seek = SeekBar(this).apply {
            max = 450
            progress = initial - 50
        }
        fun saveScale(value: Int) {
            val bounded = value.coerceIn(50, 500)
            val scale = bounded / 100f
            val editor = preferences.edit().putFloat(key, scale)
            if (preferences.getBoolean(syncKey, false)) editor.putFloat(mirroredKey, scale)
            editor.apply()
            valueLabel.text = "$bounded%"
            livePreview?.digitWidthScaleOverride = scale
            livePreview?.invalidate()
            updateDayCountWidgets()
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + 50
                valueLabel.text = "$value%"
                if (fromUser) {
                    saveScale(value)
                    if (!input.hasFocus()) {
                        updatingInput = true
                        input.setText(value.toString())
                        updatingInput = false
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (updatingInput) return
                val value = s?.toString()?.toIntOrNull() ?: return
                val bounded = value.coerceIn(50, 500)
                if (seek.progress != bounded - 50) seek.progress = bounded - 50
                saveScale(bounded)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        parent.addView(seek, LinearLayout.LayoutParams(-1, -2))
        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = "%"
                setTextColor(secondary)
                setPadding(dp(6), 0, dp(12), 0)
            })
            addView(Button(this@DayCountWidgetSettingsActivity).apply {
                text = "恢复默认"
                setOnClickListener {
                    updatingInput = true
                    input.setText("118")
                    updatingInput = false
                    seek.progress = 68
                    saveScale(118)
                }
            })
        })
    }

    private fun addLivePreview(parent: LinearLayout, isPositive: Boolean) {
        parent.addView(TextView(this).apply {
            text = "实时组件预览"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(20), dp(2), dp(6))
        })
        parent.addView(TextView(this).apply {
            text = "预览直接使用桌面组件的 Canvas 绘制视图与当前参数。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(8))
        })
        val preview = DaysSinceLastCheckinView(this).apply {
            habitName = "习惯名称"
            dayCount = 8888
            activeColor = Color.rgb(174, 120, 255)
            footerColor = if (isPositive) Color.rgb(0, 230, 118) else Color.rgb(184, 184, 184)
            footerText = if (isPositive) "2026-12-03" else "天未打卡"
            cardBackgroundColor = if (dark) Color.rgb(45, 48, 55) else Color.rgb(70, 70, 78)
            backgroundAlpha = 255
            defaultFootprintWidth = 80f
            defaultFootprintHeight = 80f
            upperSpacingPreferenceKey = if (isPositive) positiveUpper else unmarkedUpper
            lowerSpacingPreferenceKey = if (isPositive) positiveLower else unmarkedLower
            digitSpacingWeightPreferenceKey = if (isPositive) positiveWeight else unmarkedWeight
            digitWidthScalePreferenceKey = if (isPositive) positiveWidthScale else unmarkedWidthScale
            horizontalPaddingPreferenceKey = if (isPositive) positiveHorizontalPadding else unmarkedHorizontalPadding
            horizontalPaddingOverride = preferences.getFloat(
                if (isPositive) positiveHorizontalPadding else unmarkedHorizontalPadding, 7f
            )
            digitSpacingWeightOverride = preferences.getFloat(
                if (isPositive) positiveWeight else unmarkedWeight, 1f
            )
            digitWidthScaleOverride = preferences.getFloat(
                if (isPositive) positiveWidthScale else unmarkedWidthScale, 1.18f
            )
        }
        livePreview = preview
        parent.addView(preview, LinearLayout.LayoutParams(dp(180), dp(180)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(16)
        })
    }

    private fun addSpacingControl(
        parent: LinearLayout,
        label: String,
        key: String,
        otherKey: String,
        equalKey: String,
        peerKey: String,
        peerOtherKey: String,
        peerSeek: () -> SeekBar?
    ): SeekBar {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(16), dp(2), dp(4))
        })
        val value = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, 0, dp(4))
        }
        parent.addView(value)
        val seek = SeekBar(this).apply {
            max = 25
            progress = (preferences.getFloat(key, 0f) * 100f).toInt().coerceIn(0, 25)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    value.text = progress.toString() + "%"
                    if (fromUser) {
                        val ratio = progress / 100f
                        val equal = preferences.getBoolean(equalKey, false)
                        val sync = preferences.getBoolean(syncKey, false)
                        val editor = preferences.edit().putFloat(key, ratio)
                        if (equal) {
                            editor.putFloat(peerKey, ratio)
                            peerSeek()?.progress = progress
                        }
                        if (sync) {
                            editor.putFloat(otherKey, ratio)
                            if (equal) editor.putFloat(peerOtherKey, ratio)
                        }
                        editor.apply()
                        livePreview?.invalidate()
                        updateDayCountWidgets()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        value.text = seek.progress.toString() + "%"
        parent.addView(seek, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(2)
            bottomMargin = dp(12)
        })
        return seek
    }

    private fun updateDayCountWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, DaysSinceLastCheckinWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                component = ComponentName(this@DayCountWidgetSettingsActivity, DaysSinceLastCheckinWidgetProvider::class.java)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }
        org.isoron.uhabits.widgets.TimeRecordWidgetProvider.updateAll(this)
    }

    companion object {
        const val EXTRA_GROUP = "day_count_widget_parameter_group"
        const val GROUP_POSITIVE = "positive_negative"
        const val GROUP_UNMARKED = "unmarked"
    }
}
