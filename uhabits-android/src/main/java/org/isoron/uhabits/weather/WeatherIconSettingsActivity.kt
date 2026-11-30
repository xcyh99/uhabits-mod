package org.isoron.uhabits.weather

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.R

/** Standalone weather icon style picker, launched from the weather page toolbar. */
class WeatherIconSettingsActivity : AppCompatActivity() {
    private val density by lazy { resources.displayMetrics.density }
    private fun dp(value: Int) = (value * density).toInt()
    private lateinit var root: LinearLayout
    private var dark = false

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "天气图标"
        dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val page = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(page)
        }
        root.addView(TextView(this).apply {
            text = "选择天气图标风格"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
        })
        root.addView(TextView(this).apply {
            text = "选择后立即应用到天气页面、桌面天气组件、七天预报和24小时预报。"
            textSize = 13f
            setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, dp(6), 0, dp(14))
        })
        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
        renderOptions()
    }

    private fun renderOptions() {
        root.removeViews(2, root.childCount - 2)
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val selected = WeatherIconRenderer.selectedStyle(this)
        val names = listOf("系统 Emoji", "彩色扁平", "简约线条", "柔和立体")
        val descriptions = listOf(
            "保留当前系统天气 Emoji 显示效果",
            "清晰的彩色天气图形，色彩明快",
            "轻量线条轮廓，视觉简洁",
            "柔和配色与轻微层次，观感温和"
        )
        names.indices.forEach { style ->
            val active = selected == style
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = GradientDrawable().apply {
                    setColor(if (dark) Color.rgb(43, 47, 55) else Color.WHITE)
                    cornerRadius = dp(13).toFloat()
                    setStroke(dp(if (active) 2 else 1), if (active) Color.rgb(65, 160, 111)
                        else if (dark) Color.rgb(70, 74, 82) else Color.rgb(226, 230, 236))
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    prefs.edit().putInt(WeatherIconRenderer.PREF_STYLE, style).apply()
                    refreshWeatherWidgets()
                    Toast.makeText(this@WeatherIconSettingsActivity, "已应用：${names[style]}", Toast.LENGTH_SHORT).show()
                    renderOptions()
                }
            }
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            heading.addView(TextView(this).apply {
                text = names[style]
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (dark) Color.WHITE else Color.rgb(35, 43, 54))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            heading.addView(TextView(this).apply {
                text = if (active) "✓ 已选用" else "点击选择"
                textSize = 12f
                setTextColor(if (active) Color.rgb(65, 175, 120) else if (dark) Color.LTGRAY else Color.GRAY)
            })
            card.addView(heading)
            card.addView(TextView(this).apply {
                text = descriptions[style]
                textSize = 12f
                setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                setPadding(0, dp(4), 0, dp(8))
            })
            val preview = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val previewCodes = listOf(0, 2, 3, 45, 51, 56, 61, 66, 71, 77, 80, 85, 95, 96, 99)
            previewCodes.chunked(5).forEach { codes ->
                val previewRow = LinearLayout(this@WeatherIconSettingsActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                codes.forEach { code ->
                    val sample = LinearLayout(this@WeatherIconSettingsActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                    }
                    sample.addView(android.widget.ImageView(this@WeatherIconSettingsActivity).apply {
                        setImageBitmap(WeatherIconRenderer.render(code, style, dp(38)))
                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        contentDescription = WeatherRepository.weatherText(code)
                    }, LinearLayout.LayoutParams(dp(42), dp(40)))
                    sample.addView(TextView(this@WeatherIconSettingsActivity).apply {
                        text = WeatherRepository.weatherText(code)
                        textSize = 9f
                        gravity = Gravity.CENTER
                        maxLines = 1
                        setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                    })
                    previewRow.addView(sample, LinearLayout.LayoutParams(0, dp(54), 1f))
                }
                preview.addView(previewRow, LinearLayout.LayoutParams(-1, -2))
            }
            card.addView(preview)
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }
    }

    private fun refreshWeatherWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, WeatherWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .setComponent(ComponentName(this, WeatherWidgetProvider::class.java))
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
