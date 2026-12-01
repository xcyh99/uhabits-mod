package org.isoron.uhabits.weather

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/** Settings that affect only opening and displaying the weather detail page. */
class WeatherPageSettingsActivity : AppCompatActivity() {
    companion object {
        const val PREF_AUTO_UPDATE_ON_OPEN = "weather_detail_auto_update_on_open"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "天气页面设置"

        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.rgb(35, 43, 54)
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val page = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val cardColor = if (dark) Color.rgb(45, 48, 55) else Color.WHITE
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(page)
        }
        root.addView(TextView(this).apply {
            text = "页面数据更新"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(4), dp(2), dp(12))
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = "打开页面时自动更新"
            textSize = 15f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        row.addView(Switch(this).apply {
            isChecked = prefs.getBoolean(PREF_AUTO_UPDATE_ON_OPEN, false)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(PREF_AUTO_UPDATE_ON_OPEN, checked).apply()
            }
            contentDescription = "打开天气页面时自动更新"
        })
        card.addView(row)
        card.addView(TextView(this).apply {
            text = "开启时：打开页面直接请求天气数据源。关闭时：优先读取本地缓存；如果没有缓存，则自动请求数据源获取天气。页面右侧刷新按钮始终可以手动更新。此选项不影响桌面天气组件原有的定时自动刷新设置。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(4))
        })
        root.addView(card, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }
}
