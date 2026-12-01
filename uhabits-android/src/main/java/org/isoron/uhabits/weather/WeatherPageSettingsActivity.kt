package org.isoron.uhabits.weather

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Button
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.content.Intent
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
        const val PREF_WIDGET_SETTINGS_SOURCE = "weather_detail_widget_settings_source"
        const val SOURCE_DESKTOP = "desktop"
        const val SOURCE_PAGE = "page"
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
            text = "关闭时：打开页面先读取上次缓存，不主动请求网络；首次没有缓存时仍会获取一次数据。页面右侧刷新按钮始终可以手动更新。此选项不影响桌面天气组件原有的定时自动刷新设置。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(4))
        })
        val sourceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        sourceCard.addView(TextView(this).apply {
            text = "页面天气组件设置依据"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        sourceCard.addView(TextView(this).apply {
            text = "选择页面天气组件使用哪一套设置。以桌面组件为准时，页面完全采用桌面设置；以页面组件为准时，页面拥有独立设置。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val sourceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                listOf("以桌面天气组件设置为准", "以页面天气组件设置为准")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(
                if (prefs.getString(PREF_WIDGET_SETTINGS_SOURCE, SOURCE_DESKTOP) == SOURCE_PAGE) 1 else 0,
                false
            )
        }
        sourceCard.addView(sourceSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        if (sourceSpinner.selectedItemPosition == 1) {
            WeatherPagePreferencesContext.ensureInitialized(this)
        }
        val configurePageSettings = Button(this).apply {
            text = "配置页面天气组件"
            visibility = if (sourceSpinner.selectedItemPosition == 1) android.view.View.VISIBLE else android.view.View.GONE
            setOnClickListener {
                WeatherPagePreferencesContext.ensureInitialized(this@WeatherPageSettingsActivity)
                startActivity(Intent(this@WeatherPageSettingsActivity, WeatherWidgetSettingsActivity::class.java)
                    .putExtra(WeatherWidgetSettingsActivity.EXTRA_PAGE_SETTINGS, true))
            }
        }
        sourceCard.addView(configurePageSettings, LinearLayout.LayoutParams(-1, dp(48)))
        var firstSourceSelection = true
        sourceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                val source = if (position == 1) SOURCE_PAGE else SOURCE_DESKTOP
                if (firstSourceSelection) {
                    firstSourceSelection = false
                } else {
                    if (source == SOURCE_PAGE) {
                        WeatherPagePreferencesContext.ensureInitialized(this@WeatherPageSettingsActivity)
                    }
                    prefs.edit().putString(PREF_WIDGET_SETTINGS_SOURCE, source).apply()
                    sendBroadcast(Intent(WeatherWidgetProvider.ACTION_EMBEDDED_INVALIDATE).setPackage(packageName))
                }
                configurePageSettings.visibility = if (position == 1) android.view.View.VISIBLE else android.view.View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        root.addView(sourceCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        root.addView(card, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }
}
