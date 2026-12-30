package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.HistoryWidget
import org.isoron.uhabits.widgets.HistoryWidgetProvider

class HistoryWidgetSettingsActivity : AppCompatActivity() {
    private data class WeekInput(val span: Int, val input: EditText)
    private val weekInputs = mutableListOf<WeekInput>()
    private var selectedMode = HistoryWidget.WIDTH_MODE_ADAPTIVE
    private lateinit var widthRows: LinearLayout

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun defaultWeeks(span: Int): Int {
        val defaults = listOf(1, 6, 10, 15, 19)
        return if (span <= defaults.size) defaults[span - 1] else defaults.last() + (span - defaults.size) * 4
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitsApplication
        AndroidThemeSwitcher(this, app.component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "历史组件设置"
        val store = PreferenceManager.getDefaultSharedPreferences(this)
        selectedMode = store.getInt(HistoryWidget.KEY_WIDTH_MODE, HistoryWidget.WIDTH_MODE_ADAPTIVE)
        val maxSpan = store.getInt(HistoryWidget.KEY_MAX_WIDTH_SPAN, 5).coerceAtLeast(5)
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.rgb(30, 32, 36)
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "选择历史日历每行周数的决定方式。自适应按组件实际可用宽度自动安排；手动模式按组件宽度格数分别设置。"
            textSize = 13f; setTextColor(secondary); setPadding(0, 0, 0, dp(10))
        })

        val modeGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        val adaptive = RadioButton(this).apply {
            id = View.generateViewId(); text = "自适应（系统决定）"; textSize = 14f
            setTextColor(primary); setPadding(dp(4), dp(5), dp(4), dp(5))
        }
        val manual = RadioButton(this).apply {
            id = View.generateViewId(); text = "手动决定（按宽度格数）"; textSize = 14f
            setTextColor(primary); setPadding(dp(4), dp(5), dp(4), dp(5))
        }
        modeGroup.addView(adaptive); modeGroup.addView(manual)
        modeGroup.check(if (selectedMode == HistoryWidget.WIDTH_MODE_MANUAL) manual.id else adaptive.id)
        root.addView(modeGroup, LinearLayout.LayoutParams(-1, -2))

        widthRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (selectedMode == HistoryWidget.WIDTH_MODE_MANUAL) View.VISIBLE else View.GONE
        }
        widthRows.addView(TextView(this).apply {
            text = "每种宽度独立设置每行显示的周数。组件首次使用更宽档位后，这里会自动增加对应设置项。"
            textSize = 12f; setTextColor(secondary); setPadding(dp(2), dp(5), dp(2), dp(10))
        })
        for (span in 1..maxSpan) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
                }
            }
            row.addView(TextView(this).apply {
                text = "宽度 $span 格"; textSize = 14f; setTextColor(primary)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER; setSingleLine(true); setEms(4); textSize = 16f
                setText(store.getInt("history_widget_weeks_$span", defaultWeeks(span)).coerceAtLeast(1).toString())
                setSelection(text.length); hint = "周数"
            }
            weekInputs.add(WeekInput(span, input))
            row.addView(input, LinearLayout.LayoutParams(dp(76), dp(44)))
            row.addView(TextView(this).apply {
                text = "周"; textSize = 13f; setTextColor(secondary); setPadding(dp(8), 0, 0, 0)
            })
            widthRows.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }
        root.addView(widthRows, LinearLayout.LayoutParams(-1, -2))
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            selectedMode = if (checkedId == manual.id) HistoryWidget.WIDTH_MODE_MANUAL else HistoryWidget.WIDTH_MODE_ADAPTIVE
            widthRows.visibility = if (selectedMode == HistoryWidget.WIDTH_MODE_MANUAL) View.VISIBLE else View.GONE
        }

        root.addView(TextView(this).apply {
            text = "手动档位以历史组件声明的最小宽度（2格）为设备基准估算格数；不同桌面可能存在边距差异。默认周数：1格1周、2格6周、3格10周、4格15周、5格19周。"
            textSize = 12f; setTextColor(secondary); setPadding(dp(2), dp(8), dp(2), dp(12))
        })
        root.addView(Button(this).apply {
            text = "保存并刷新历史组件"
            setOnClickListener {
                val values = weekInputs.map { it.span to it.input.text.toString().toIntOrNull() }
                if (values.any { it.second == null || it.second!! <= 0 }) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "每项请输入大于0的整数周数", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val editor = store.edit().putInt(HistoryWidget.KEY_WIDTH_MODE, selectedMode)
                values.forEach { (span, value) -> editor.putInt("history_widget_weeks_$span", value!!) }
                editor.apply(); refreshHistoryWidgets()
                Toast.makeText(this@HistoryWidgetSettingsActivity, "历史组件设置已保存并刷新", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        root.addView(Button(this).apply {
            text = "还原默认周数"
            setOnClickListener {
                val editor = store.edit()
                weekInputs.forEach { item ->
                    val value = defaultWeeks(item.span)
                    editor.putInt("history_widget_weeks_${item.span}", value)
                    item.input.setText(value.toString())
                }
                editor.apply(); refreshHistoryWidgets()
                Toast.makeText(this@HistoryWidgetSettingsActivity, "已恢复默认周数", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun refreshHistoryWidgets() {
        val component = ComponentName(this, HistoryWidgetProvider::class.java)
        val ids = AppWidgetManager.getInstance(this).getAppWidgetIds(component)
        if (ids.isEmpty()) return
        sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .setComponent(component)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
    }
}
