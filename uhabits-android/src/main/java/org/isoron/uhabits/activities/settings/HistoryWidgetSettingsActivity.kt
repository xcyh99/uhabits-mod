package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.HistoryWidgetColumns
import org.isoron.uhabits.widgets.HistoryWidgetBorder
import org.isoron.uhabits.widgets.HistoryWidgetProvider

class HistoryWidgetSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let {
            AndroidThemeSwitcher(this, it).apply()
        }
        super.onCreate(savedInstanceState)
        title = "历史组件设置"

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val textColor = if (dark) Color.WHITE else Color.BLACK
        val secondaryColor = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }

        root.addView(TextView(this).apply {
            text = "历史组件设置"
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(dp(2), dp(8), dp(2), dp(8))
        })
        root.addView(TextView(this).apply {
            text = "设置历史日历横向显示的周数。普通历史组件和组合历史组件共用此设置。"
            textSize = 13f
            setTextColor(secondaryColor)
            setPadding(dp(2), 0, dp(2), dp(14))
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        card.addView(TextView(this).apply {
            text = "历史显示列数"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
        })
        val choices = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val six = RadioButton(this).apply {
            id = 6
            text = "6列（默认）"
            textSize = 15f
            setTextColor(textColor)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        val seven = RadioButton(this).apply {
            id = 7
            text = "7列"
            textSize = 15f
            setTextColor(textColor)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        choices.addView(six)
        choices.addView(seven)
        choices.check(HistoryWidgetColumns.get(this))
        choices.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId != 6 && checkedId != 7) return@setOnCheckedChangeListener
            HistoryWidgetColumns.set(this, checkedId)
            refreshHistoryWidgets()
            Toast.makeText(this, "历史组件已切换为${checkedId}列", Toast.LENGTH_SHORT).show()
        }
        card.addView(choices)

        val borderTitle = TextView(this).apply {
            text = "组件边框"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, dp(16), 0, dp(2))
        }
        card.addView(borderTitle)
        val borderToggle = android.widget.CheckBox(this).apply {
            text = "显示白色边框"
            textSize = 15f
            setTextColor(textColor)
            isChecked = HistoryWidgetBorder.isEnabled(this@HistoryWidgetSettingsActivity)
            setPadding(dp(4), dp(6), dp(4), dp(4))
            setOnCheckedChangeListener { _, checked ->
                HistoryWidgetBorder.setEnabled(this@HistoryWidgetSettingsActivity, checked)
                refreshHistoryWidgets()
                Toast.makeText(
                    this@HistoryWidgetSettingsActivity,
                    if (checked) "已显示历史组件白色边框" else "已隐藏历史组件白色边框",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        card.addView(borderToggle)
        root.addView(card, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "7列模式会优先利用组件现有空间，日期格子不主动缩放；实际可见范围仍受桌面组件尺寸影响。"
            textSize = 12f
            setTextColor(secondaryColor)
            setPadding(dp(4), dp(12), dp(4), 0)
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun refreshHistoryWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(
            ComponentName(this, HistoryWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return
        sendBroadcast(
            Intent(this, HistoryWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
        )
    }
}
