package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.HistoryWidget
import org.isoron.uhabits.widgets.HistoryWidgetProvider

class HistoryWidgetSettingsActivity : AppCompatActivity() {
    private val preferences by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val dark: Boolean
        get() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val primary: Int get() = if (dark) Color.WHITE else Color.BLACK
    private val secondary: Int get() = if (dark) Color.LTGRAY else Color.DKGRAY
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidThemeSwitcher(this, (application as HabitsApplication).component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "历史组件设置"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "历史组件分段导航"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(4), dp(2), dp(12))
        })
        root.addView(TextView(this).apply {
            text = "日历下方显示一条连续轨道，分段独立点击，不支持拖动。蓝色表示当前查看位置，灰色表示其他位置。普通历史组件和组合历史组件共用这组显示参数，各习惯的历史位置分别保存。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(16))
        })

        fun addSetting(titleText: String, description: String, key: String, defaultValue: Int, min: Int, max: Int, suffix: String) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(12))
                background = GradientDrawable().apply {
                    setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
                }
            }
            card.addView(TextView(this).apply {
                text = titleText
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
            })
            card.addView(TextView(this).apply {
                text = description
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, dp(4), 0, dp(10))
            })
            val valueLabel = TextView(this).apply {
                textSize = 17f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                gravity = Gravity.CENTER
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            fun render() {
                val value = preferences.getInt(key, defaultValue).coerceIn(min, max)
                valueLabel.text = "$value$suffix"
            }
            val minus = Button(this).apply {
                text = "−"
                setOnClickListener {
                    val value = (preferences.getInt(key, defaultValue) - 1).coerceAtLeast(min)
                    preferences.edit().putInt(key, value).apply()
                    render()
                    refreshHistoryWidgets()
                }
            }
            val plus = Button(this).apply {
                text = "+"
                setOnClickListener {
                    val value = (preferences.getInt(key, defaultValue) + 1).coerceAtMost(max)
                    preferences.edit().putInt(key, value).apply()
                    render()
                    refreshHistoryWidgets()
                }
            }
            row.addView(minus, LinearLayout.LayoutParams(dp(64), dp(44)))
            row.addView(valueLabel, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(plus, LinearLayout.LayoutParams(dp(64), dp(44)))
            card.addView(row)
            render()
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }

        addSetting(
            "分段数量",
            "控制轨道分成几段。默认 6 段，可设置 4–12 段。",
            HistoryWidget.PREF_SEGMENT_COUNT, 6, 4, 12, " 段"
        )
        addSetting(
            "每段代表周数",
            "控制点击相邻分段时跨越多少周。默认 1 周，可设置 1–5 周。",
            HistoryWidget.PREF_WEEKS_PER_SEGMENT, 1, 1, 5, " 周"
        )
        root.addView(TextView(this).apply {
            text = "例如：6 段 × 每段 5 周，轨道覆盖 30 周。点击最右段回到今天；点击左侧分段查看更早历史，连续点击最左段可继续向更早时间延伸。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(2), dp(2), 0)
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun refreshHistoryWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, HistoryWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            sendBroadcast(Intent(this, HistoryWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }
    }
}
