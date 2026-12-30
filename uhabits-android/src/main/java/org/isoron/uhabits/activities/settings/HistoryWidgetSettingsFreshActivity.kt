package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/**
 * Independently rebuilt history-widget settings screen.
 * Keeps the established preference keys and values; it does not change
 * calendar rendering or widget sizing behavior.
 */
class HistoryWidgetSettingsFreshActivity : AppCompatActivity() {
    private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val modeKey = "history_widget_width_mode"
    private val widthKey = "history_widget_manual_width_grids"
    private val weekKeys = (1..5).map { "history_widget_weeks_${it}_grids" }
    private val defaultWeeks = intArrayOf(1, 6, 10, 15, 19)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
    private val dark: Boolean
        get() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val primaryTextColor: Int get() = if (dark) Color.WHITE else Color.BLACK
    private val secondary: Int get() = if (dark) Color.LTGRAY else Color.DKGRAY
    private val pageColor: Int get() = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
    private val panelColor: Int get() = if (dark) Color.rgb(45, 48, 55) else Color.WHITE

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidThemeSwitcher(this, (application as HabitsApplication).component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "历史组件设置"

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
            setBackgroundColor(pageColor)
        }
        content.addView(TextView(this).apply {
            text = "历史组件设置"
            textSize = 21f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primaryTextColor)
            setPadding(dp(2), dp(4), dp(2), dp(16))
        })

        val modePanel = panel()
        modePanel.addView(heading("宽度模式"))
        val modeOptions = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        val adaptiveOption = radio("自适应宽度")
        val manualOption = radio("手动宽度")
        modeOptions.addView(adaptiveOption)
        modeOptions.addView(manualOption)
        modePanel.addView(modeOptions)
        content.addView(modePanel, panelParams())

        val manualPanel = panel()
        manualPanel.addView(heading("手动宽度设置"))
        manualPanel.addView(note("选择组件宽度格数，并分别设置1至5格宽度对应显示的周数。"))
        manualPanel.addView(fieldLabel("组件宽度"))
        val widthPicker = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@HistoryWidgetSettingsFreshActivity,
                android.R.layout.simple_spinner_item,
                (1..5).map { "${it}格" }
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection((prefs.getInt(widthKey, 5) - 1).coerceIn(0, 4))
        }
        manualPanel.addView(widthPicker, LinearLayout.LayoutParams(-1, dp(48)))
        manualPanel.addView(fieldLabel("各格数对应的周数"))

        val weekEditors = ArrayList<EditText>(5)
        for (gridCount in 1..5) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(3), 0, dp(3))
            }
            line.addView(TextView(this).apply {
                text = "${gridCount}格"
                textSize = 14f
                setTextColor(primaryTextColor)
            }, LinearLayout.LayoutParams(dp(58), dp(46)))
            val editor = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                setSingleLine(true)
                textSize = 15f
                setText(prefs.getInt(weekKeys[gridCount - 1], defaultWeeks[gridCount - 1]).toString())
                hint = "输入周数"
                setTextColor(primaryTextColor)
                setPadding(dp(12), 0, dp(12), 0)
                background = inputBackground()
            }
            weekEditors.add(editor)
            line.addView(editor, LinearLayout.LayoutParams(0, dp(46), 1f))
            line.addView(TextView(this).apply {
                text = "周"
                textSize = 13f
                setTextColor(secondary)
                setPadding(dp(10), 0, dp(4), 0)
            })
            manualPanel.addView(line)
        }

        manualPanel.addView(Button(this).apply {
            text = "恢复默认周数"
            setOnClickListener {
                weekEditors.forEachIndexed { index, edit -> edit.setText(defaultWeeks[index].toString()) }
                prefs.edit().apply {
                    defaultWeeks.forEachIndexed { index, value -> putInt(weekKeys[index], value) }
                }.apply()
            }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(12) })
        manualPanel.addView(note("自适应宽度使用桌面提供的原生宽度。当前版本保存宽度模式、格数和周数设置，不改变历史组件现有的绘制与尺寸算法。"))
        content.addView(manualPanel, panelParams())

        val savedMode = prefs.getString(modeKey, MODE_ADAPTIVE) ?: MODE_ADAPTIVE
        adaptiveOption.isChecked = savedMode == MODE_ADAPTIVE
        manualOption.isChecked = savedMode == MODE_MANUAL
        fun updateModeVisibility() {
            manualPanel.visibility = if (prefs.getString(modeKey, MODE_ADAPTIVE) == MODE_MANUAL) View.VISIBLE else View.GONE
        }
        modeOptions.setOnCheckedChangeListener { _, checked ->
            val selected = if (checked == manualOption.id) MODE_MANUAL else MODE_ADAPTIVE
            prefs.edit().putString(modeKey, selected).apply()
            updateModeVisibility()
        }
        widthPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.edit().putInt(widthKey, position + 1).apply()
            }
        }
        weekEditors.forEachIndexed { index, editor ->
            editor.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(value: Editable?) {
                    value?.toString()?.toIntOrNull()?.takeIf { it in 1..999 }?.let {
                        prefs.edit().putInt(weekKeys[index], it).apply()
                    }
                }
            })
        }
        updateModeVisibility()
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        })
    }

    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(13), dp(15), dp(15))
        background = GradientDrawable().apply {
            setColor(panelColor)
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
        }
    }

    private fun panelParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(13) }

    private fun heading(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(primaryTextColor)
        setPadding(0, 0, 0, dp(7))
    }

    private fun fieldLabel(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(primaryTextColor)
        setPadding(dp(2), dp(11), dp(2), dp(5))
    }

    private fun note(value: String) = TextView(this).apply {
        text = value
        textSize = 12f
        setTextColor(secondary)
        setPadding(dp(2), dp(4), dp(2), dp(8))
    }

    private fun radio(value: String) = RadioButton(this).apply {
        id = View.generateViewId()
        text = value
        textSize = 15f
        setTextColor(primaryTextColor)
        setPadding(dp(4), dp(5), dp(4), dp(5))
    }

    private fun inputBackground() = GradientDrawable().apply {
        setColor(if (dark) Color.rgb(32, 34, 39) else Color.rgb(248, 249, 251))
        cornerRadius = dp(8).toFloat()
        setStroke(dp(1), if (dark) Color.rgb(75, 79, 88) else Color.rgb(220, 224, 230))
    }

    companion object {
        private const val MODE_ADAPTIVE = "adaptive"
        private const val MODE_MANUAL = "manual"
    }
}
