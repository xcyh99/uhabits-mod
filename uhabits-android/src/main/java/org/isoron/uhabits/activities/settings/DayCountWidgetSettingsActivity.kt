package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.EditText
import android.widget.Button
import android.text.Editable
import android.text.TextWatcher
import android.text.InputType
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.Spinner
import android.widget.ArrayAdapter
import java.io.File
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
    private val positiveFontPath = "widget_positive_number_font_path"
    private val unmarkedFontPath = "widget_unmarked_number_font_path"
    private val positiveOutlineEnabled = "widget_positive_number_outline_enabled"
    private val unmarkedOutlineEnabled = "widget_unmarked_number_outline_enabled"
    private val positiveOutlineColor = "widget_positive_number_outline_color"
    private val unmarkedOutlineColor = "widget_unmarked_number_outline_color"
    private val positiveOutlineWidth = "widget_positive_number_outline_width_dp"
    private val unmarkedOutlineWidth = "widget_unmarked_number_outline_width_dp"
    private val livePreviews = mutableListOf<DaysSinceLastCheckinView>()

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
            setPadding(dp(12), dp(8), dp(12), dp(12))
            setBackgroundColor(pageBackground)
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = titleText
                textSize = 20f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(dp(2), dp(4), dp(2), dp(8))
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
                        .putBoolean(unmarkedOutlineEnabled, preferences.getBoolean(positiveOutlineEnabled, false))
                        .putInt(unmarkedOutlineColor, preferences.getInt(positiveOutlineColor, Color.WHITE))
                        .putFloat(unmarkedOutlineWidth, preferences.getFloat(positiveOutlineWidth, 0.8f))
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
                refreshLivePreviews()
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
        addLivePreview(content, isPositive)
        addNumberFontControls(content, isPositive)
        addNumberOutlineControls(
            content,
            if (isPositive) positiveOutlineEnabled else unmarkedOutlineEnabled,
            if (isPositive) unmarkedOutlineEnabled else positiveOutlineEnabled,
            if (isPositive) positiveOutlineColor else unmarkedOutlineColor,
            if (isPositive) unmarkedOutlineColor else positiveOutlineColor,
            if (isPositive) positiveOutlineWidth else unmarkedOutlineWidth,
            if (isPositive) unmarkedOutlineWidth else positiveOutlineWidth,
            isPositive
        )
        addHorizontalPaddingControl(
            content,
            if (isPositive) positiveHorizontalPadding else unmarkedHorizontalPadding,
            if (isPositive) unmarkedHorizontalPadding else positiveHorizontalPadding
        )
        addDigitSpacingWeightControl(
            content,
            if (isPositive) positiveWeight else unmarkedWeight,
            if (isPositive) unmarkedWeight else positiveWeight
        )
        addDigitWidthScaleControl(
            content,
            if (isPositive) positiveWidthScale else unmarkedWidthScale,
            if (isPositive) unmarkedWidthScale else positiveWidthScale
        )
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }


    private fun addNumberOutlineControls(
        parent: LinearLayout,
        enabledKey: String,
        mirroredEnabledKey: String,
        colorKey: String,
        mirroredColorKey: String,
        widthKey: String,
        mirroredWidthKey: String,
        isPositive: Boolean
    ) {
        parent.addView(TextView(this).apply {
            text = "第二行数字描边"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(18), dp(2), dp(4))
        })
        parent.addView(TextView(this).apply {
            text = "仅为第二行数字字形增加外描边，不改变字体本身的原生字重。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(6))
        })

        val initialColor = preferences.getInt(colorKey, Color.WHITE)
        val colorButton = Button(this).apply {
            text = "选择描边颜色"
            setTextColor(primary)
            background = GradientDrawable().apply {
                setColor(initialColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.LTGRAY else Color.DKGRAY)
            }
        }
        val initialWidth = preferences.getFloat(widthKey, 0.8f).coerceIn(0.1f, 4f)
        val widthLabel = TextView(this).apply {
            text = String.format(java.util.Locale.US, "描边宽度：%.1f dp", initialWidth)
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), dp(8), 0, 0)
        }
        val widthSeek = SeekBar(this).apply {
            max = 39
            progress = (initialWidth * 10f).toInt().coerceIn(1, 40) - 1
        }

        fun saveColor(color: Int) {
            val editor = preferences.edit().putInt(colorKey, color)
            if (preferences.getBoolean(syncKey, false)) editor.putInt(mirroredColorKey, color)
            editor.apply()
            colorButton.background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.LTGRAY else Color.DKGRAY)
            }
            refreshLivePreviews { it.numberOutlineColorOverride = color }
            updateDayCountWidgets()
        }

        colorButton.setOnClickListener {
            showNumberOutlineColorPicker(
                preferences.getInt(colorKey, Color.WHITE),
                ::saveColor
            )
        }

        widthSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private fun save(progress: Int) {
                val value = (progress + 1) / 10f
                val editor = preferences.edit().putFloat(widthKey, value)
                if (preferences.getBoolean(syncKey, false)) editor.putFloat(mirroredWidthKey, value)
                editor.apply()
                widthLabel.text = String.format(java.util.Locale.US, "描边宽度：%.1f dp", value)
                refreshLivePreviews { it.numberOutlineWidthOverride = value }
            }
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) save(progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) { updateDayCountWidgets() }
        })

        val enabledSwitch = Switch(this).apply {
            text = "开启描边"
            textSize = 15f
            setTextColor(primary)
            isChecked = preferences.getBoolean(enabledKey, false)
        }
        fun updateControlEnabled(enabled: Boolean) {
            colorButton.isEnabled = enabled
            widthSeek.isEnabled = enabled
            widthLabel.alpha = if (enabled) 1f else 0.45f
            colorButton.alpha = if (enabled) 1f else 0.45f
            widthSeek.alpha = if (enabled) 1f else 0.45f
        }
        updateControlEnabled(enabledSwitch.isChecked)
        enabledSwitch.setOnCheckedChangeListener { _, checked ->
            val editor = preferences.edit().putBoolean(enabledKey, checked)
            if (preferences.getBoolean(syncKey, false)) editor.putBoolean(mirroredEnabledKey, checked)
            editor.apply()
            updateControlEnabled(checked)
            refreshLivePreviews { it.numberOutlineEnabledOverride = checked }
            updateDayCountWidgets()
        }

        parent.addView(enabledSwitch)
        parent.addView(colorButton, LinearLayout.LayoutParams(-1, dp(44)).apply {
            topMargin = dp(4)
        })
        parent.addView(widthLabel)
        parent.addView(widthSeek, LinearLayout.LayoutParams(-1, -2))
        parent.addView(TextView(this).apply {
            text = "描边宽度范围 0.1–4.0 dp，默认 0.8 dp。关闭描边时，颜色和宽度设置会保留。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(4))
        })
    }

    private fun showNumberOutlineColorPicker(initialColor: Int, onSelected: (Int) -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val preview = android.view.View(this).apply {
            background = GradientDrawable().apply {
                setColor(initialColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.LTGRAY else Color.DKGRAY)
            }
        }
        content.addView(preview, LinearLayout.LayoutParams(-1, dp(42)))
        val labels = listOf("色相", "饱和度", "亮度")
        val values = floatArrayOf(hsv[0], hsv[1] * 100f, hsv[2] * 100f)
        val bars = mutableListOf<SeekBar>()
        fun updatePreview() {
            val color = Color.HSVToColor(floatArrayOf(
                values[0],
                values[1] / 100f,
                values[2] / 100f
            ))
            preview.background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.LTGRAY else Color.DKGRAY)
            }
        }
        labels.forEachIndexed { index, label ->
            content.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(primary)
                setPadding(0, dp(10), 0, 0)
            })
            val max = if (index == 0) 360 else 100
            val bar = SeekBar(this).apply {
                this.max = max
                progress = values[index].toInt().coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        values[index] = progress.toFloat()
                        updatePreview()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            bars.add(bar)
            content.addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("选择描边颜色")
            .setView(content)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                onSelected(Color.HSVToColor(floatArrayOf(
                    values[0],
                    values[1] / 100f,
                    values[2] / 100f
                )))
            }
            .show()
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
            refreshLivePreviews { it.digitSpacingWeightOverride = bounded / 100f }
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
        val stored = preferences.getFloat(key, 7f)
        val initial = stored.coerceIn(-10f, 20f)
        if (stored != initial) preferences.edit().putFloat(key, initial).apply()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(2), dp(2), 0) }
        row.addView(TextView(this).apply {
            text = "左右留白"; textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(primary)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val valueLabel = TextView(this).apply { text = formatPadding(initial); textSize = 14f; setTextColor(secondary) }
        row.addView(valueLabel)
        row.addView(TextView(this).apply { text = " dp"; textSize = 12f; setTextColor(secondary) })
        parent.addView(row)
        parent.addView(SeekBar(this).apply {
            max = 60; progress = ((initial + 10f) * 2f).toInt().coerceIn(0, 60)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private fun save(value: Float) {
                    val bounded = value.coerceIn(-10f, 20f)
                    val editor = preferences.edit().putFloat(key, bounded)
                    if (preferences.getBoolean(syncKey, false)) editor.putFloat(mirroredKey, bounded)
                    editor.apply(); valueLabel.text = formatPadding(bounded)
                    refreshLivePreviews { it.horizontalPaddingOverride = bounded }
                }
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) save(-10f + progress / 2f) }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) { updateDayCountWidgets() }
            })
        })
        parent.addView(TextView(this).apply { text = "范围 -10–20dp，默认 7dp。"; textSize = 11f; setTextColor(secondary); setPadding(dp(2), 0, dp(2), dp(2)) })
    }

    private fun formatPadding(value: Float): String =
        if (value == value.toInt().toFloat()) value.toInt().toString()
        else String.format(java.util.Locale.US, "%.1f", value)

    private fun addDigitWidthScaleControl(parent: LinearLayout, key: String, mirroredKey: String) {
        val initial = (preferences.getFloat(key, 1.18f) * 100f).toInt().coerceIn(50, 500)
        val seek = SeekBar(this).apply { max = 450; progress = initial - 50 }
        val valueLabel = TextView(this).apply { text = "$initial%"; textSize = 13f; setTextColor(secondary); setPadding(0, 0, dp(8), 0) }
        fun saveScale(value: Int) {
            val bounded = value.coerceIn(50, 500); val scale = bounded / 100f
            val editor = preferences.edit().putFloat(key, scale)
            if (preferences.getBoolean(syncKey, false)) editor.putFloat(mirroredKey, scale)
            editor.apply(); valueLabel.text = "$bounded%"
            refreshLivePreviews { it.digitWidthScaleOverride = scale }; updateDayCountWidgets()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(12), dp(2), dp(2))
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = "数字字形横向比例"; textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(primary)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(valueLabel)
            addView(Button(this@DayCountWidgetSettingsActivity).apply { text = "恢复默认值"; setOnClickListener { seek.progress = 68; saveScale(118) } })
        }
        parent.addView(header)
        parent.addView(TextView(this).apply {
            text = "范围 50%–500%，默认 118%；低于 100% 更瘦，高于 100% 更宽。"
            textSize = 12f; setTextColor(secondary); setPadding(dp(2), 0, dp(2), dp(2))
        })
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + 50; valueLabel.text = "$value%"
                if (fromUser) saveScale(value)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        parent.addView(seek, LinearLayout.LayoutParams(-1, -2))
    }

    private fun addLivePreview(parent: LinearLayout, isPositive: Boolean) {
        parent.addView(TextView(this).apply {
            text = "实时组件预览"; textSize = 14f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(primary); setPadding(dp(2), dp(8), dp(2), dp(2))
        })
        parent.addView(TextView(this).apply {
            text = "可输入数字，也可滑动调整位数；滑动补位时使用数字 8。"; textSize = 11f; setTextColor(secondary); setPadding(dp(2), 0, dp(2), dp(4))
        })
        livePreviews.clear()
        val columns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val initialValues = listOf("8", "888888")
        initialValues.forEachIndexed { index, initialValue ->
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            var originalDigits = initialValue
            var displayedDigits = initialValue
            val heading = TextView(this).apply {
                text = "预览" + (if (index == 0) "一" else "二") + "（" + initialValue.length + "位）"
                textSize = 12f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(primary); gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(2))
            }
            column.addView(heading)
            val preview = DaysSinceLastCheckinView(this).apply {
                habitName = "习惯名称"; dayCount = initialValue.toInt()
                activeColor = Color.rgb(174, 120, 255)
                footerColor = if (isPositive) Color.rgb(0, 230, 118) else Color.rgb(184, 184, 184)
                footerText = if (isPositive) "2026-12-03" else "天未打卡"
                cardBackgroundColor = if (dark) Color.rgb(45, 48, 55) else Color.rgb(70, 70, 78); backgroundAlpha = 255
                defaultFootprintWidth = 80f; defaultFootprintHeight = 80f
                upperSpacingPreferenceKey = if (isPositive) positiveUpper else unmarkedUpper
                lowerSpacingPreferenceKey = if (isPositive) positiveLower else unmarkedLower
                digitSpacingWeightPreferenceKey = if (isPositive) positiveWeight else unmarkedWeight
                digitWidthScalePreferenceKey = if (isPositive) positiveWidthScale else unmarkedWidthScale
                horizontalPaddingPreferenceKey = if (isPositive) positiveHorizontalPadding else unmarkedHorizontalPadding
                horizontalPaddingOverride = preferences.getFloat(if (isPositive) positiveHorizontalPadding else unmarkedHorizontalPadding, 7f).coerceIn(-10f, 20f)
                digitSpacingWeightOverride = preferences.getFloat(if (isPositive) positiveWeight else unmarkedWeight, 1f)
                digitWidthScaleOverride = preferences.getFloat(if (isPositive) positiveWidthScale else unmarkedWidthScale, 1.18f)
                numberTypefacePreferenceKey = if (isPositive) positiveFontPath else unmarkedFontPath
                numberOutlineEnabledPreferenceKey = if (isPositive) positiveOutlineEnabled else unmarkedOutlineEnabled
                numberOutlineColorPreferenceKey = if (isPositive) positiveOutlineColor else unmarkedOutlineColor
                numberOutlineWidthPreferenceKey = if (isPositive) positiveOutlineWidth else unmarkedOutlineWidth
                numberOutlineEnabledOverride = preferences.getBoolean(if (isPositive) positiveOutlineEnabled else unmarkedOutlineEnabled, false)
                numberOutlineColorOverride = preferences.getInt(if (isPositive) positiveOutlineColor else unmarkedOutlineColor, Color.WHITE)
                numberOutlineWidthOverride = preferences.getFloat(if (isPositive) positiveOutlineWidth else unmarkedOutlineWidth, 0.8f)
                numberTypefaceOverride = try {
                    preferences.getString(if (isPositive) positiveFontPath else unmarkedFontPath, "")
                        ?.takeIf { it.isNotBlank() }?.let { android.graphics.Typeface.createFromFile(it) }
                } catch (_: Exception) { null }
            }
            livePreviews.add(preview)

            // Keep the preview card square, matching the widget's 1:1 footprint.
            val previewFrame = object : FrameLayout(this@DayCountWidgetSettingsActivity) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val measuredWidth = MeasureSpec.getSize(widthMeasureSpec)
                    val squareSpec = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
                    super.onMeasure(widthMeasureSpec, squareSpec)
                }
            }
            previewFrame.addView(preview, FrameLayout.LayoutParams(-1, -1))
            column.addView(previewFrame, LinearLayout.LayoutParams(-1, -2))

            lateinit var digitSeek: SeekBar
            val inputRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                    text = "数字"; textSize = 11f; setTextColor(secondary)
                })
                addView(EditText(this@DayCountWidgetSettingsActivity).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setSingleLine(true)
                    filters = arrayOf(android.text.InputFilter.LengthFilter(9))
                    setText(initialValue)
                    textSize = 13f
                    setPadding(dp(4), 0, dp(4), 0)
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            val value = s?.toString().orEmpty()
                            if (value.isEmpty()) return
                            originalDigits = value
                            displayedDigits = value
                            val countNow = value.length.coerceIn(1, 9)
                            heading.text = "预览" + (if (index == 0) "一" else "二") + "（" + countNow + "位）"
                            preview.dayCount = value.toIntOrNull()
                            preview.invalidate()
                            digitSeek.progress = countNow - 1
                        }
                        override fun afterTextChanged(s: Editable?) = Unit
                    })
                }, LinearLayout.LayoutParams(0, dp(38), 1f))
            }
            digitSeek = SeekBar(this).apply {
                max = 8; progress = initialValue.length - 1
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val targetLength = progress + 1
                        displayedDigits = if (targetLength <= originalDigits.length) {
                            originalDigits.take(targetLength)
                        } else {
                            originalDigits + "8".repeat(targetLength - originalDigits.length)
                        }
                        heading.text = "预览" + (if (index == 0) "一" else "二") + "（" + targetLength + "位）"
                        preview.dayCount = displayedDigits.toIntOrNull()
                        preview.invalidate()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            column.addView(inputRow)
            column.addView(digitSeek, LinearLayout.LayoutParams(-1, -2))
            columns.addView(column, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index == 0) rightMargin = dp(4) else leftMargin = dp(4)
            })
        }
        parent.addView(columns, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
    }

    private fun refreshLivePreviews(update: (DaysSinceLastCheckinView) -> Unit = {}) {
        livePreviews.forEach { update(it); it.invalidate() }
    }

    private data class NativeFontFace(val file: File, val weight: Int)

    private data class NativeFontFamily(val name: String, val faces: List<NativeFontFace>)

    private fun loadNativeFontFamilies(): List<NativeFontFamily> {
        if (android.os.Build.VERSION.SDK_INT < 29) return emptyList()
        val groups = linkedMapOf<String, MutableList<NativeFontFace>>()
        val suffix = Regex("(?i)([-_ ](thin|extralight|ultralight|light|regular|normal|medium|semibold|demibold|bold|extrabold|ultrabold|black|heavy|italic|oblique))+$")
        listOf("/system/fonts", "/product/fonts", "/system_ext/fonts").map(::File)
            .filter { it.isDirectory }.forEach { directory ->
                directory.listFiles()?.filter { it.isFile && it.extension.lowercase() in setOf("ttf", "otf", "ttc") }?.forEach { file ->
                    try {
                        val font = android.graphics.fonts.Font.Builder(file).build()
                        // Only expose upright faces. Never relabel an italic/oblique face as normal.
                        if (font.style.slant == android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT) {
                            val rawName = file.nameWithoutExtension
                            val family = rawName.replace(suffix, "").ifBlank { rawName }
                            val faces = groups.getOrPut(family) { mutableListOf() }
                            if (faces.none { it.weight == font.style.weight }) faces.add(NativeFontFace(file, font.style.weight))
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        return groups.map { (name, faces) -> NativeFontFamily(name, faces.sortedBy { it.weight }) }
            .sortedBy { it.name.lowercase() }
    }

    private fun addNumberFontControls(parent: LinearLayout, isPositive: Boolean) {
        val key = if (isPositive) positiveFontPath else unmarkedFontPath
        val mirroredKey = if (isPositive) unmarkedFontPath else positiveFontPath
        val families = loadNativeFontFamilies()
        parent.addView(TextView(this).apply {
            text = "第二行数字字体"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(16), dp(2), dp(4))
        })
        if (families.isEmpty()) {
            parent.addView(TextView(this).apply {
                text = "当前系统未能读取可用的正常体字体文件，字体选择暂不可用。"
                textSize = 12f
                setTextColor(secondary)
            })
            return
        }

        val savedPath = preferences.getString(key, "").orEmpty()
        val savedFamily = families.indexOfFirst { family -> family.faces.any { it.file.absolutePath == savedPath } }
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("系统默认字体") + families.map { it.name }
        )
        spinner.setSelection(if (savedFamily >= 0 && savedPath.isNotBlank()) savedFamily + 1 else 0)
        parent.addView(spinner, LinearLayout.LayoutParams(-1, dp(44)))

        val weightLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary); visibility = android.view.View.GONE }
        val weightSeek = SeekBar(this).apply { visibility = android.view.View.GONE }
        parent.addView(weightLabel)
        parent.addView(weightSeek, LinearLayout.LayoutParams(-1, -2))

        fun resetToDefault() {
            val editor = preferences.edit().remove(key)
            if (preferences.getBoolean(syncKey, false)) editor.remove(mirroredKey)
            editor.apply()
            weightLabel.visibility = android.view.View.GONE
            weightSeek.visibility = android.view.View.GONE
            spinner.setSelection(0)
            refreshLivePreviews { it.numberTypefaceOverride = null }
            updateDayCountWidgets()
        }

        fun applyFace(familyIndex: Int, preferredPath: String = "") {
            val faces = families[familyIndex.coerceIn(0, families.lastIndex)].faces
            val faceIndex = faces.indexOfFirst { it.file.absolutePath == preferredPath }
                .let { if (it >= 0) it else faces.indexOfFirst { face -> face.weight == 400 }.let { if (it >= 0) it else 0 } }
            weightSeek.max = (faces.size - 1).coerceAtLeast(0)
            weightSeek.progress = faceIndex
            weightSeek.visibility = if (faces.size > 1) android.view.View.VISIBLE else android.view.View.GONE
            weightLabel.visibility = if (faces.size > 1) android.view.View.VISIBLE else android.view.View.GONE
            weightLabel.text = if (faces.size > 1) "原生字重 " + faces[faceIndex].weight else "该字体只有一种可检测字重"
            val path = faces[faceIndex].file.absolutePath
            val editor = preferences.edit().putString(key, path)
            if (preferences.getBoolean(syncKey, false)) editor.putString(mirroredKey, path)
            editor.apply()
            val selected = try { android.graphics.Typeface.createFromFile(path) } catch (_: Exception) { null }
            refreshLivePreviews { it.numberTypefaceOverride = selected }
            updateDayCountWidgets()
        }

        var initializing = true
        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parentView: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parentView: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (initializing) {
                    initializing = false
                    return
                }
                if (position == 0) {
                    resetToDefault()
                } else {
                    applyFace(position - 1)
                }
            }
        }
        weightSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val faces = families[(spinner.selectedItemPosition - 1).coerceIn(0, families.lastIndex)].faces
                val face = faces[progress.coerceIn(0, faces.lastIndex)]
                weightLabel.text = "原生字重 " + face.weight
                val path = face.file.absolutePath
                val editor = preferences.edit().putString(key, path)
                if (preferences.getBoolean(syncKey, false)) editor.putString(mirroredKey, path)
                editor.apply()
                val selected = try { android.graphics.Typeface.createFromFile(path) } catch (_: Exception) { null }
                refreshLivePreviews { it.numberTypefaceOverride = selected }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) { updateDayCountWidgets() }
        })

        if (savedPath.isNotBlank() && savedFamily >= 0) {
            applyFace(savedFamily, savedPath)
        }

        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@DayCountWidgetSettingsActivity).apply {
                text = "恢复默认字体"; textSize = 12f; setTextColor(secondary)
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            addView(Button(this@DayCountWidgetSettingsActivity).apply {
                text = "恢复默认"
                setOnClickListener { resetToDefault() }
            })
        })
        parent.addView(TextView(this).apply {
            text = "仅显示正常体字体；同一字体存在多个原生字重时，才显示粗细滑动条。"
            textSize = 11f
            setTextColor(secondary)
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
                        refreshLivePreviews()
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
