package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.HistoryWidgetProvider

/** Per-width week-count settings for the history home-screen widget. */
class HistoryWidgetSettingsActivity : AppCompatActivity() {
    private val keys = (1..5).map { "history_widget_weeks_$it" }
    private val defaults = listOf(1, 6, 10, 15, 19)
    private val inputs = mutableListOf<EditText>()

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitsApplication
        AndroidThemeSwitcher(this, app.component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "历史组件设置"

        val store = PreferenceManager.getDefaultSharedPreferences(this)
        val dark = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.rgb(30, 32, 36)
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "设置不同宽度下，历史日历每一行显示的周数。每种宽度独立保存。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(12))
        })

        for (width in 1..5) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
                }
            }
            row.addView(TextView(this).apply {
                text = "宽度 $width 格"
                textSize = 14f
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                setEms(4)
                textSize = 16f
                setText(store.getInt(keys[width - 1], defaults[width - 1]).coerceAtLeast(1).toString())
                setSelection(text.length)
                hint = "周数"
            }
            inputs.add(input)
            row.addView(input, LinearLayout.LayoutParams(dp(76), dp(46)))
            row.addView(TextView(this).apply {
                text = "周"
                textSize = 13f
                setTextColor(secondary)
                setPadding(dp(8), 0, 0, 0)
            })
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            })
        }

        root.addView(TextView(this).apply {
            text = "默认值：1格1周、2格6周、3格10周、4格15周、5格19周。修改后保存并刷新历史桌面组件。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(4), dp(2), dp(12))
        })

        root.addView(Button(this).apply {
            text = "保存并刷新历史组件"
            setOnClickListener {
                val values = inputs.map { it.text.toString().toIntOrNull() }
                if (values.any { it == null || it <= 0 }) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "每项请输入大于0的整数周数", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val editor = store.edit()
                values.forEachIndexed { index, value -> editor.putInt(keys[index], value!!) }
                editor.apply()
                refreshHistoryWidgets()
                Toast.makeText(this@HistoryWidgetSettingsActivity, "历史组件周数已保存并刷新", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })

        root.addView(Button(this).apply {
            text = "还原默认周数"
            setOnClickListener {
                val editor = store.edit()
                defaults.forEachIndexed { index, value ->
                    editor.putInt(keys[index], value)
                    inputs[index].setText(value.toString())
                }
                editor.apply()
                refreshHistoryWidgets()
                Toast.makeText(this@HistoryWidgetSettingsActivity, "已恢复默认周数", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun refreshHistoryWidgets() {
        val component = ComponentName(this, HistoryWidgetProvider::class.java)
        val ids = AppWidgetManager.getInstance(this).getAppWidgetIds(component)
        if (ids.isEmpty()) return
        sendBroadcast(
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .setComponent(component)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        )
    }
}
