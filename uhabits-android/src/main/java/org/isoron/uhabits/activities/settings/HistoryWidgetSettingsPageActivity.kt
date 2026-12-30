package org.isoron.uhabits.activities.settings

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView

/**
 * Fresh, self-contained settings page for the history widget.
 * It intentionally stores configuration only; widget rendering is unchanged.
 */
class HistoryWidgetSettingsPageActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("${packageName}_preferences", MODE_PRIVATE) }
    private val defaults = intArrayOf(1, 6, 10, 15, 19)
    private val weekKeys = (1..5).map { "history_widget_weeks_${it}_grids" }
    private val modeKey = "history_widget_width_mode"
    private val widthKey = "history_widget_manual_width_grids"

    private val dark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val ink get() = if (dark) Color.WHITE else Color.rgb(32, 35, 40)
    private val muted get() = if (dark) Color.LTGRAY else Color.rgb(105, 110, 118)
    private val pageColor get() = if (dark) Color.rgb(20, 22, 26) else Color.rgb(246, 247, 249)
    private val panelColor get() = if (dark) Color.rgb(39, 42, 48) else Color.WHITE
    private val accent = Color.rgb(238, 158, 34)
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = if (dark) Color.rgb(20, 22, 26) else Color.rgb(43, 47, 54)
        window.navigationBarColor = window.statusBarColor
        window.decorView.systemUiVisibility = 0
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageColor)
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(16), 0)
            setBackgroundColor(panelColor)
        }
        toolbar.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(ink)
            contentDescription = "返回"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(48), dp(56)))
        toolbar.addView(TextView(this).apply {
            text = "历史组件设置"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        })
        root.addView(toolbar)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        val modePanel = panel()
        modePanel.addView(heading("宽度模式"))
        val modes = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val adaptive = radio("自适应宽度")
        val manual = radio("手动宽度")
        modes.addView(adaptive)
        modes.addView(manual)
        modePanel.addView(modes)
        body.addView(modePanel, panelParams())

        val manualPanel = panel()
        manualPanel.addView(heading("手动宽度设置"))
        manualPanel.addView(note("选择历史组件的宽度格数，并分别设置不同宽度下显示的周数。"))
        manualPanel.addView(fieldLabel("组件宽度"))
        val widthPicker = Spinner(this)
        widthPicker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, (1..5).map { "${it}格" }).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        widthPicker.setSelection((prefs.getInt(widthKey, 5).coerceIn(1, 5)) - 1)
        manualPanel.addView(widthPicker, LinearLayout.LayoutParams(-1, dp(48)))

        manualPanel.addView(fieldLabel("各格数对应的周数"))
        val editors = ArrayList<EditText>(5)
        for (grid in 1..5) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(3), 0, dp(3))
            }
            row.addView(TextView(this).apply {
                text = "${grid}格"
                textSize = 14f
                setTextColor(ink)
            }, LinearLayout.LayoutParams(dp(54), dp(44)))
            val editor = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                setSingleLine(true)
                textSize = 15f
                setText(prefs.getInt(weekKeys[grid - 1], defaults[grid - 1]).coerceIn(1, 999).toString())
                hint = "周数"
                setTextColor(ink)
                setHintTextColor(muted)
                setPadding(dp(10), 0, dp(10), 0)
                background = inputShape()
            }
            editors.add(editor)
            row.addView(editor, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(TextView(this).apply {
                text = "周"
                textSize = 13f
                setTextColor(muted)
                setPadding(dp(8), 0, 0, 0)
            })
            manualPanel.addView(row)
        }

        manualPanel.addView(Button(this).apply {
            text = "恢复默认周数"
            setOnClickListener {
                val edit = prefs.edit()
                defaults.forEachIndexed { index, value -> edit.putInt(weekKeys[index], value) }
                edit.apply()
                editors.forEachIndexed { index, view -> view.setText(defaults[index].toString()) }
            }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        manualPanel.addView(note("自适应宽度使用桌面组件原生宽度。本页面仅保存设置参数，不改变当前历史组件的显示和布局。"))
        body.addView(manualPanel, panelParams())

        val savedMode = prefs.getString(modeKey, "adaptive")
        adaptive.isChecked = savedMode != "manual"
        manual.isChecked = savedMode == "manual"
        fun updateModeVisibility() {
            manualPanel.visibility = if (manual.isChecked) View.VISIBLE else View.GONE
        }
        updateModeVisibility()
        modes.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putString(modeKey, if (checked == manual.id) "manual" else "adaptive").apply()
            updateModeVisibility()
        }

        var firstSelection = true
        widthPicker.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (firstSelection) { firstSelection = false; return }
                prefs.edit().putInt(widthKey, position + 1).apply()
            }
        }
        editors.forEachIndexed { index, editor ->
            editor.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val value = s?.toString()?.toIntOrNull()
                    if (value != null && value in 1..999) prefs.edit().putInt(weekKeys[index], value).apply()
                }
            })
        }

        root.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(body)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(14))
        background = GradientDrawable().apply {
            setColor(panelColor)
            cornerRadius = dp(13).toFloat()
            setStroke(dp(1), if (dark) Color.rgb(68, 72, 80) else Color.rgb(229, 232, 237))
        }
    }
    private fun panelParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
    private fun heading(value: String) = TextView(this).apply {
        text = value; textSize = 17f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(ink); setPadding(0, 0, 0, dp(8))
    }
    private fun fieldLabel(value: String) = TextView(this).apply {
        text = value; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(ink); setPadding(dp(2), dp(10), dp(2), dp(4))
    }
    private fun note(value: String) = TextView(this).apply {
        text = value; textSize = 12f; setTextColor(muted)
        setPadding(dp(2), dp(4), dp(2), dp(8))
    }
    private fun radio(value: String) = RadioButton(this).apply {
        id = View.generateViewId(); text = value; textSize = 15f
        setTextColor(ink); buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        setPadding(dp(2), dp(5), dp(2), dp(5))
    }
    private fun inputShape() = GradientDrawable().apply {
        setColor(if (dark) Color.rgb(27, 29, 34) else Color.rgb(249, 250, 252))
        cornerRadius = dp(8).toFloat()
        setStroke(dp(1), if (dark) Color.rgb(76, 80, 89) else Color.rgb(218, 223, 230))
    }
}
