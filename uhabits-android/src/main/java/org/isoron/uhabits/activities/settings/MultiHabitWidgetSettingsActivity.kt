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
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.widgets.BaseWidgetProvider
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.FrequencyWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.ScoreWidgetProvider
import org.isoron.uhabits.widgets.StreakWidgetProvider
import org.isoron.uhabits.widgets.TargetWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider

class MultiHabitWidgetSettingsActivity : AppCompatActivity() {
    private val preferences by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val density by lazy { resources.displayMetrics.density }
    private fun dp(value: Int) = (value * density).toInt()
    private val dark: Boolean
        get() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val primary: Int get() = if (dark) Color.WHITE else Color.BLACK
    private val secondary: Int get() = if (dark) Color.LTGRAY else Color.DKGRAY

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        showSettings()
    }

    private fun showSettings() {
        title = "组合组件设置"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "手动切换模式的左右箭头"
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(5), dp(2), dp(8))
        })
        root.addView(TextView(this).apply {
            text = "以下三个参数只作用于第三种“手动点击切换模式”，左右箭头共用设置；不会改变箭头大小、上下位置、点击区域或翻页方式。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(14))
        })

        val marginValue = TextView(this).apply { textSize = 14f; setTextColor(primary) }
        val marginSeek = SeekBar(this).apply {
            max = 28
            progress = (preferences.getInt(KEY_MARGIN, 0) + 8).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = progress - 8
                    marginValue.text = "箭头左右边距：$value dp"
                    if (fromUser) {
                        preferences.edit().putInt(KEY_MARGIN, value).apply()
                        refreshCombinationWidgets()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        marginValue.text = "箭头左右边距：${preferences.getInt(KEY_MARGIN, 0)} dp"
        addSection(root, "左右边距", marginValue, marginSeek)
        root.addView(TextView(this).apply {
            text = "范围 -8 至 20 dp。0 dp 表示箭头贴近组件左右边缘；负值可向外微调，正值向内收。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(12))
        })

        lateinit var colorButton: Button
        colorButton = Button(this).apply {
            text = arrowColorLabel()
            setOnClickListener {
                val initial = preferences.getInt(KEY_COLOR, Color.TRANSPARENT)
                    .takeIf { it != Color.TRANSPARENT } ?: Color.WHITE
                ColorPickerDialog().apply {
                    setInitialColor(initial)
                    setDialogTitle("选择左右箭头颜色")
                    setListener { picked ->
                        preferences.edit().putInt(KEY_COLOR, picked.argb).apply()
                        colorButton.text = arrowColorLabel()
                        refreshCombinationWidgets()
                    }
                }.show(supportFragmentManager, "multi_widget_arrow_color_picker")
            }
        }
        root.addView(TextView(this).apply {
            text = "箭头颜色"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(10), dp(2), dp(3))
        })
        root.addView(colorButton, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(4) })
        root.addView(TextView(this).apply {
            text = "默认跟随当前卡片标题颜色。选择颜色后，左右箭头统一使用该颜色。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(12))
        })

        val alphaValue = TextView(this).apply { textSize = 14f; setTextColor(primary) }
        val alphaSeek = SeekBar(this).apply {
            max = 100
            progress = preferences.getInt(KEY_ALPHA, 100).coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    alphaValue.text = "箭头透明度：$progress%"
                    if (fromUser) {
                        preferences.edit().putInt(KEY_ALPHA, progress).apply()
                        refreshCombinationWidgets()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        alphaValue.text = "箭头透明度：${preferences.getInt(KEY_ALPHA, 100)}%"
        addSection(root, "透明度", alphaValue, alphaSeek)

        val managerButton = Button(this).apply {
            text = "桌面组合组件管理"
            setOnClickListener {
                startActivity(Intent(this@MultiHabitWidgetSettingsActivity, MultiHabitWidgetManagementActivity::class.java))
            }
        }
        root.addView(managerButton, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(22) })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun addSection(root: LinearLayout, heading: String, value: TextView, seek: SeekBar) {
        root.addView(TextView(this).apply {
            text = heading
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(8), dp(2), dp(3))
        })
        root.addView(value)
        root.addView(seek, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
    }

    private fun arrowColorLabel(): String {
        val color = preferences.getInt(KEY_COLOR, Color.TRANSPARENT)
        return if (color == Color.TRANSPARENT) {
            "跟随卡片标题颜色"
        } else {
            "当前颜色：#%06X".format(color and 0xFFFFFF)
        }
    }

    private fun refreshCombinationWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val providers = listOf(
            CheckmarkWidgetProvider::class.java,
            FrequencyWidgetProvider::class.java,
            ScoreWidgetProvider::class.java,
            HistoryWidgetProvider::class.java,
            StreakWidgetProvider::class.java,
            TargetWidgetProvider::class.java,
            UnmarkedStreakWidgetProvider::class.java
        )
        providers.forEach { provider ->
            val ids = manager.getAppWidgetIds(ComponentName(this, provider))
            if (ids.isNotEmpty()) {
                sendBroadcast(Intent(this, provider).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                })
            }
        }
    }

    companion object {
        private const val KEY_MARGIN = "multi_widget_arrow_margin_dp"
        private const val KEY_COLOR = "multi_widget_arrow_color"
        private const val KEY_ALPHA = "multi_widget_arrow_alpha"
    }
}
