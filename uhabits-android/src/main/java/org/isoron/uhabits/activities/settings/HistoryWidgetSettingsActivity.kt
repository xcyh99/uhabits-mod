package org.isoron.uhabits.activities.settings

import android.app.Activity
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
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.preference.PreferenceManager

/**
 * Standalone history-widget settings screen.
 *
 * This screen deliberately uses the platform Activity and standard Android
 * views. It does not initialize the application's AppCompat theme switcher.
 * Values are stored only as settings and are not applied to widget rendering.
 */
class HistoryWidgetSettingsActivity : Activity() {
    private val preferences by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val modeKey = "history_widget_width_mode"
    private val manualWidthKey = "history_widget_manual_width_grids"
    private val weekKeys = (1..5).map { "history_widget_weeks_${it}_grids" }
    private val defaultWeeks = listOf(1, 6, 10, 15, 19)

    private val density get() = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density + 0.5f).toInt()
    private val dark get() =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val primary get() = if (dark) Color.WHITE else Color.rgb(28, 31, 36)
    private val secondary get() = if (dark) Color.LTGRAY else Color.rgb(92, 98, 108)
    private val pageBackground get() = if (dark) Color.rgb(18, 20, 24) else Color.rgb(245, 247, 250)
    private val cardBackground get() = if (dark) Color.rgb(38, 41, 47) else Color.WHITE
    private val accent = Color.rgb(238, 145, 20)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = if (dark) Color.BLACK else Color.rgb(35, 38, 44)
        window.navigationBarColor = if (dark) Color.BLACK else Color.rgb(35, 38, 44)
        window.decorView.systemUiVisibility = 0
        renderPage()
    }

    private fun renderPage() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBackground)
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(16), 0)
            setBackgroundColor(if (dark) Color.rgb(25, 27, 32) else Color.WHITE)
        }
        toolbar.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(primary)
            setOnClickListener { finish() }
            contentDescription = "返回"
        }, LinearLayout.LayoutParams(dp(48), dp(56)))
        toolbar.addView(TextView(this).apply {
            text = "历史组件设置"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(toolbar)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        val modeCard = createCard()
        modeCard.addView(sectionTitle("宽度模式"))
        val modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        val adaptive = createRadio("自适应宽度")
        val manual = createRadio("手动宽度")
        modeGroup.addView(adaptive)
        modeGroup.addView(manual)
        modeCard.addView(modeGroup)
        content.addView(modeCard, cardLayoutParams())

        val manualCard = createCard()
        manualCard.addView(sectionTitle("手动宽度设置"))
        manualCard.addView(description("设置历史组件的目标宽度格数，并分别设置不同宽度下显示的周数。"))

        manualCard.addView(label("组件宽度"))
        val widthSpinner = Spinner(this)
        widthSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            (1..5).map { "${it}格" }
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        val savedWidth = preferences.getInt(manualWidthKey, 5).coerceIn(1, 5)
        widthSpinner.setSelection(savedWidth - 1)
        manualCard.addView(widthSpinner, LinearLayout.LayoutParams(-1, dp(48)))

        manualCard.addView(label("各格数对应的周数"))
        val weekInputs = mutableListOf<EditText>()
        (1..5).forEach { grids ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(3), 0, dp(3))
            }
            row.addView(TextView(this).apply {
                text = "${grids}格"
                textSize = 14f
                setTextColor(primary)
            }, LinearLayout.LayoutParams(dp(56), dp(44)))

            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                setSingleLine(true)
                textSize = 15f
                setText(preferences.getInt(weekKeys[grids - 1], defaultWeeks[grids - 1]).coerceIn(1, 999).toString())
                hint = "周数"
                setTextColor(primary)
                setHintTextColor(secondary)
                setPadding(dp(10), 0, dp(10), 0)
                background = inputBackground()
            }
            weekInputs.add(input)
            row.addView(input, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(TextView(this).apply {
                text = "周"
                textSize = 13f
                setTextColor(secondary)
                setPadding(dp(8), 0, 0, 0)
            })
            manualCard.addView(row)
        }

        val restoreButton = Button(this).apply {
            text = "恢复默认周数"
            setOnClickListener {
                preferences.edit().apply {
                    defaultWeeks.forEachIndexed { index, weeks -> putInt(weekKeys[index], weeks) }
                }.apply()
                weekInputs.forEachIndexed { index, input ->
                    input.setText(defaultWeeks[index].toString())
                }
            }
        }
        manualCard.addView(restoreButton, LinearLayout.LayoutParams(-1, dp(46)).apply {
            topMargin = dp(10)
        })
        manualCard.addView(description("自适应宽度保持桌面原生宽度。本页面只保存设置参数，不改变当前历史组件的显示和布局。"))
        content.addView(manualCard, cardLayoutParams())

        fun refreshMode() {
            manualCard.visibility =
                if (preferences.getString(modeKey, MODE_ADAPTIVE) == MODE_MANUAL) View.VISIBLE else View.GONE
        }

        val savedMode = preferences.getString(modeKey, MODE_ADAPTIVE)
        adaptive.isChecked = savedMode != MODE_MANUAL
        manual.isChecked = savedMode == MODE_MANUAL
        refreshMode()

        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == manual.id) MODE_MANUAL else MODE_ADAPTIVE
            preferences.edit().putString(modeKey, mode).apply()
            refreshMode()
        }

        var initializingSpinner = true
        widthSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (initializingSpinner) {
                    initializingSpinner = false
                    return
                }
                preferences.edit().putInt(manualWidthKey, position + 1).apply()
            }
        }

        weekInputs.forEachIndexed { index, input ->
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val value = s?.toString()?.toIntOrNull()
                    if (value != null && value in 1..999) {
                        preferences.edit().putInt(weekKeys[index], value).apply()
                    }
                }
            })
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(page)
    }

    private fun createCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(14))
        background = GradientDrawable().apply {
            setColor(cardBackground)
            cornerRadius = dp(13).toFloat()
            setStroke(dp(1), if (dark) Color.rgb(67, 71, 80) else Color.rgb(228, 231, 236))
        }
    }

    private fun cardLayoutParams() = LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = dp(14)
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 17f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(primary)
        setPadding(0, 0, 0, dp(8))
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(primary)
        setPadding(dp(2), dp(10), dp(2), dp(4))
    }

    private fun description(value: String) = TextView(this).apply {
        text = value
        textSize = 12f
        setTextColor(secondary)
        setPadding(dp(2), dp(4), dp(2), dp(8))
    }

    private fun createRadio(value: String) = RadioButton(this).apply {
        id = View.generateViewId()
        text = value
        textSize = 15f
        setTextColor(primary)
        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        setPadding(dp(2), dp(5), dp(2), dp(5))
    }

    private fun inputBackground() = GradientDrawable().apply {
        setColor(if (dark) Color.rgb(27, 29, 34) else Color.rgb(249, 250, 252))
        cornerRadius = dp(8).toFloat()
        setStroke(dp(1), if (dark) Color.rgb(75, 80, 90) else Color.rgb(218, 223, 230))
    }

    companion object {
        private const val MODE_ADAPTIVE = "adaptive"
        private const val MODE_MANUAL = "manual"
    }
}
