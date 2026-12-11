package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.widgets.BigClockWidgetProvider

/** Settings that affect the big clock home-screen widget itself. */
class BigClockWidgetSettingsActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(BigClockActivity.PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "大字钟组件设置"
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "大字钟组件参数"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(8), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "这里只调整桌面大字钟组件的外观，不影响大字钟详细页面。修改后自动应用到已添加的组件。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(16))
        })
        root.addView(TextView(this).apply {
            text = "背景颜色"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        root.addView(Button(this).apply {
            text = "打开通用调色板"
            setOnClickListener {
                ColorPickerDialog().apply {
                    setInitialColor(state.getInt("background_color", 0xFF33343A.toInt()))
                    setDialogTitle("大字钟组件背景颜色")
                    setListener { picked ->
                        state.edit().putInt("background_color", picked.argb).apply()
                        BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
                    }
                }.show(supportFragmentManager, "big_clock_widget_color")
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        root.addView(TextView(this).apply {
            text = "背景透明度"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(22), 0, dp(4))
        })
        val label = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
        }
        val seek = SeekBar(this).apply {
            max = 255
            progress = state.getInt("background_alpha", 190).coerceIn(0, 255)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    label.text = "透明度：${progress * 100 / 255}%"
                    if (fromUser) {
                        state.edit().putInt("background_alpha", progress).apply()
                        BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        label.text = "透明度：${seek.progress * 100 / 255}%"
        root.addView(label)
        root.addView(seek, LinearLayout.LayoutParams(-1, -2))
        root.addView(TextView(this).apply {
            text = "颜色与透明度分别保存；透明度为 0% 时背景完全透明，100% 时完全不透明。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(8), 0, 0)
        })
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
}
