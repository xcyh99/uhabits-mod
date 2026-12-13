package org.isoron.uhabits.weather

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.SeekBar
import android.widget.ScrollView
import android.view.ViewGroup
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog

/** Settings that affect only opening and displaying the weather detail page. */
class WeatherPageSettingsActivity : AppCompatActivity() {
    companion object {
        const val PREF_AUTO_UPDATE_ON_OPEN = "weather_detail_auto_update_on_open"
        const val PREF_FORECAST_DAYS = "weather_detail_forecast_days"
        const val PREF_CITY_AUTO_PACK = "weather_detail_city_auto_pack"
        const val PREF_SUBCARD_COLOR = "weather_detail_subcard_color"
        const val PREF_SUBCARD_ALPHA = "weather_detail_subcard_alpha"
        const val PREF_DEFAULT_OPEN_SECTION = "weather_detail_default_open_section"
        const val PREF_CURRENT_TIME_AUTO_LOCATE = "weather_detail_current_time_auto_locate"
        const val PREF_MIDNIGHT_AUTO_SWITCH = "weather_detail_midnight_auto_switch"
        const val PREF_SHOW_CROSS_DAY_MIDNIGHT = "weather_detail_show_cross_day_midnight"
        const val PREF_SHOW_MERGED_INFO_CARD = "weather_detail_show_merged_info_card"
        const val SECTION_ADDRESS = "address"
        const val SECTION_FORECAST = "forecast"
        const val SECTION_HOURLY = "hourly"
        const val SECTION_COMBINED = "combined"
        const val DEFAULT_SUBCARD_COLOR = 0xFF2D76B8.toInt()
        const val DEFAULT_SUBCARD_ALPHA = 88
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

        // One shared offline icon-library choice is used by both the detail page
        // and the desktop widget. The weather codes and forecast data stay untouched.
        val iconPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val iconLibraryCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        iconLibraryCard.addView(TextView(this).apply {
            text = "天气图标库"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(4))
        })
        iconLibraryCard.addView(TextView(this).apply {
            text = "统一应用于桌面天气组件、天气详情、七天预报和24小时预报。离线显示，不改变天气数据。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(5))
        })
        val iconLibraryValues = listOf(WeatherIconRenderer.LIB_QWEATHER, WeatherIconRenderer.LIB_METEOCONS)
        val iconLibrarySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                listOf("和风天气 QWeather", "Meteocons")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(
                iconLibraryValues.indexOf(WeatherIconRenderer.selectedLibrary(this@WeatherPageSettingsActivity))
                    .coerceAtLeast(0), false
            )
        }
        val iconPreviewScroll = HorizontalScrollView(this).apply {
            isFillViewport = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val iconPreviewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        iconPreviewScroll.addView(iconPreviewRow, HorizontalScrollView.LayoutParams(-2, -2))
        val previewCodes = listOf(
            0 to "晴", 2 to "多云", 3 to "阴", 61 to "小雨",
            71 to "小雪", 73 to "中雪", 75 to "大雪", 95 to "雷暴", 45 to "雾"
        )
        fun renderIconPreviews(library: String) {
            iconPreviewRow.removeAllViews()
            previewCodes.forEach { (code, labelText) ->
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(5), dp(4), dp(5), dp(2))
                    addView(ImageView(this@WeatherPageSettingsActivity).apply {
                        setImageBitmap(WeatherIconRenderer.bitmap(
                            this@WeatherPageSettingsActivity, code, dp(36), dark, library
                        ))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }, LinearLayout.LayoutParams(dp(42), dp(42)))
                    addView(TextView(this@WeatherPageSettingsActivity).apply {
                        text = labelText
                        textSize = 10f
                        setTextColor(secondary)
                        gravity = Gravity.CENTER
                    })
                }
                iconPreviewRow.addView(item, LinearLayout.LayoutParams(dp(52), -2))
            }
        }
        renderIconPreviews(WeatherIconRenderer.selectedLibrary(this))
        var firstIconLibrarySelection = true
        iconLibrarySpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (firstIconLibrarySelection) {
                    firstIconLibrarySelection = false
                    return
                }
                val library = iconLibraryValues[position.coerceIn(iconLibraryValues.indices)]
                iconPrefs.edit().putString(WeatherIconRenderer.PREF_LIBRARY, library).apply()
                renderIconPreviews(library)
                sendBroadcast(Intent(this@WeatherPageSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction(WeatherWidgetProvider.ACTION_SHARED_CACHE_UPDATED))
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        iconLibraryCard.addView(iconLibrarySpinner)
        iconLibraryCard.addView(iconPreviewScroll, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })
        root.addView(iconLibraryCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val defaultSectionCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        defaultSectionCard.addView(TextView(this).apply {
            text = "打开天气详情页时默认显示"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(5))
        })
        val sectionPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val sectionOptions = listOf("地址更新", "七天天气", "24小时天气", "七天天气 + 24小时天气合并版")
        val sectionValues = listOf(SECTION_ADDRESS, SECTION_FORECAST, SECTION_HOURLY, SECTION_COMBINED)
        val sectionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                sectionOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val current = sectionValues.indexOf(
                sectionPrefs.getString(PREF_DEFAULT_OPEN_SECTION, SECTION_ADDRESS)
            ).coerceAtLeast(0)
            setSelection(current, false)
        }
        var firstSectionSelection = true
        sectionSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: android.view.View?,
                position: Int, id: Long
            ) {
                if (firstSectionSelection) {
                    firstSectionSelection = false
                    return
                }
                sectionPrefs.edit().putString(
                    PREF_DEFAULT_OPEN_SECTION, sectionValues[position.coerceIn(sectionValues.indices)]
                ).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        defaultSectionCard.addView(sectionSpinner)
        defaultSectionCard.addView(TextView(this).apply {
            text = "打开页面后，自动定位到所选板块的起始位置；受页面底部滚动范围限制时，以实际可滚动位置为准。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, 0)
        })
        root.addView(defaultSectionCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val forecastRangeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        forecastRangeCard.addView(TextView(this).apply {
            text = "天气预报天数"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(5))
        })
        val forecastRangePrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val forecastRangeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                (7..16).map { "未来${it}天" }
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection((forecastRangePrefs.getInt(PREF_FORECAST_DAYS, 7).coerceIn(7, 16) - 7), false)
        }
        var firstForecastRangeSelection = true
        forecastRangeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (firstForecastRangeSelection) {
                    firstForecastRangeSelection = false
                    return
                }
                val days = (position + 7).coerceIn(7, 16)
                if (forecastRangePrefs.getInt(PREF_FORECAST_DAYS, 7) != days) {
                    forecastRangePrefs.edit().putInt(PREF_FORECAST_DAYS, days).apply()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        forecastRangeCard.addView(forecastRangeSpinner)
        forecastRangeCard.addView(TextView(this).apply {
            text = "可按需要选择未来7～16天。天数越多，逐日及逐小时预报数据越多；切换后在天气页面刷新即可按新范围重新获取数据。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, 0)
        })
        root.addView(forecastRangeCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val cityCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val cityHeader = TextView(this).apply {
            text = "常用城市管理  ▾"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 0)
            minHeight = dp(42)
        }
        cityCard.addView(cityHeader)
        val cityList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val cityDaysOptions = listOf("跟随全局") + (7..16).map { "未来${it}天" }
        WeatherCityStore.cities(this).forEach { city ->
            val cityRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            cityRow.addView(TextView(this).apply {
                text = city.displayName
                textSize = 13f
                setTextColor(primary)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            val override = WeatherCityStore.forecastDaysOverride(this, city)
            val cityDaysSpinner = Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@WeatherPageSettingsActivity,
                    android.R.layout.simple_spinner_item,
                    cityDaysOptions
                ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                setSelection(if (override == null) 0 else override - 6, false)
            }
            var firstCityDaysSelection = true
            cityDaysSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (firstCityDaysSelection) {
                        firstCityDaysSelection = false
                        return
                    }
                    WeatherCityStore.setForecastDaysOverride(
                        this@WeatherPageSettingsActivity, city,
                        if (position == 0) null else (position + 6).coerceIn(7, 16)
                    )
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            }
            cityRow.addView(cityDaysSpinner, LinearLayout.LayoutParams(dp(144), dp(44)))
            cityRow.addView(TextView(this).apply {
                text = "删除"
                textSize = 12f
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(if (dark) Color.rgb(255, 160, 160) else Color.rgb(180, 40, 40))
                setPadding(0, 0, 0, 0)
                setOnClickListener {
                    val dialog = android.app.AlertDialog.Builder(
                        this@WeatherPageSettingsActivity,
                        if (dark) R.style.DarkWeatherDialogWithTitle else R.style.DialogWithTitle
                    ).setTitle("删除常用城市")
                        .setMessage("确定删除「${city.displayName}」吗？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ ->
                            WeatherCityStore.remove(this@WeatherPageSettingsActivity, city)
                            recreate()
                        }.create()
                    dialog.setOnShowListener {
                        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(primary)
                        dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.setTextColor(primary)
                        dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(primary)
                        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(
                            if (dark) Color.rgb(255, 160, 160) else Color.rgb(180, 40, 40)
                        )
                    }
                    dialog.show()
                }
            }, LinearLayout.LayoutParams(dp(56), dp(42)).apply {
                gravity = Gravity.END
            })
            cityList.addView(cityRow, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(2)
            })
        }
        cityCard.addView(cityList)
        cityHeader.setOnClickListener {
            val expanded = cityList.visibility != View.VISIBLE
            cityList.visibility = if (expanded) View.VISIBLE else View.GONE
            cityHeader.text = if (expanded) "常用城市管理  ▴" else "常用城市管理  ▾"
        }
        root.addView(cityCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val currentTimeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        currentTimeCard.addView(TextView(this).apply {
            text = "当前时间自动定位"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(5))
        })
        val currentTimeOptions = listOf(
            "始终不改变",
            "页面关闭后重开定位当前时间",
            "页面重开或后台返回均定位当前时间"
        )
        val currentTimeValues = listOf(0, 1, 2)
        val currentTimeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                currentTimeOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(
                currentTimeValues.indexOf(sectionPrefs.getInt(PREF_CURRENT_TIME_AUTO_LOCATE, 0))
                    .coerceAtLeast(0), false
            )
        }
        var firstCurrentTimeSelection = true
        currentTimeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: android.view.View?,
                position: Int, id: Long
            ) {
                if (firstCurrentTimeSelection) {
                    firstCurrentTimeSelection = false
                    return
                }
                sectionPrefs.edit().putInt(
                    PREF_CURRENT_TIME_AUTO_LOCATE, currentTimeValues[position.coerceIn(currentTimeValues.indices)]
                ).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        currentTimeCard.addView(currentTimeSpinner)
        currentTimeCard.addView(TextView(this).apply {
            text = "自动定位时同步选中今天、当前小时，并将24小时天气区域滚动到当前时刻。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, 0)
        })
        root.addView(currentTimeCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val crossDayCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val crossDayRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        crossDayRow.addView(TextView(this).apply {
            text = "螺旋时钟跨日补点"
            textSize = 15f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        crossDayRow.addView(Switch(this).apply {
            isChecked = sectionPrefs.getBoolean(PREF_SHOW_CROSS_DAY_MIDNIGHT, false)
            setOnCheckedChangeListener { _, checked ->
                sectionPrefs.edit().putBoolean(PREF_SHOW_CROSS_DAY_MIDNIGHT, checked).apply()
            }
            contentDescription = "螺旋时钟跨日补点"
        })
        crossDayCard.addView(crossDayRow)
        crossDayCard.addView(TextView(this).apply {
            text = "默认关闭。开启后，只有天气数据中存在所选日期次日00:00的真实预报时，才在螺旋时钟、时间滑动条和逐小时卡片中增加次日零点；选中后，下方详细卡片同步显示该时刻数据。返回天气详情页后立即按现有缓存更新显示，无需刷新数据源。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(3), 0, dp(2))
        })
        root.addView(crossDayCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val mergedInfoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val mergedInfoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mergedInfoRow.addView(TextView(this).apply {
            text = "合并布局双栏天气信息卡片"
            textSize = 15f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        mergedInfoRow.addView(Switch(this).apply {
            isChecked = sectionPrefs.getBoolean(PREF_SHOW_MERGED_INFO_CARD, true)
            setOnCheckedChangeListener { _, checked ->
                sectionPrefs.edit().putBoolean(PREF_SHOW_MERGED_INFO_CARD, checked).apply()
            }
            contentDescription = "合并布局双栏天气信息卡片"
        })
        mergedInfoCard.addView(mergedInfoRow)
        mergedInfoCard.addView(TextView(this).apply {
            text = "仅控制合并布局中双栏天气信息卡片的显示。关闭后合并布局仍可正常使用，七天天气卡片直接显示；完整布局始终隐藏此卡片。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(3), 0, dp(2))
        })
        root.addView(mergedInfoCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val midnightCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val midnightRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        midnightRow.addView(TextView(this).apply {
            text = "零点自动切换日期"
            textSize = 15f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        midnightRow.addView(Switch(this).apply {
            isChecked = sectionPrefs.getBoolean(PREF_MIDNIGHT_AUTO_SWITCH, false)
            setOnCheckedChangeListener { _, checked ->
                sectionPrefs.edit().putBoolean(PREF_MIDNIGHT_AUTO_SWITCH, checked).apply()
            }
            contentDescription = "零点自动切换日期"
        })
        midnightCard.addView(midnightRow)
        midnightCard.addView(TextView(this).apply {
            text = "默认关闭。开启后，仅当当前查看日期仍是当天时，跨越零点才自动切换到新一天；手动选择的历史或未来日期不会被覆盖。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(3), 0, dp(2))
        })
        root.addView(midnightCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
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
            text = "开启时：打开页面直接请求天气数据源。关闭时：优先读取本地缓存；如果没有缓存，则自动请求数据源获取天气。此选项只控制打开页面时的即时更新；定时更新由下方统一设置管理。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(4))
        })
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        // This is the same global schedule configuration shown in widget settings.
        val autoUpdateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        autoUpdateCard.addView(TextView(this).apply {
            text = "统一定时更新"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(5))
        })
        autoUpdateCard.addView(TextView(this).apply {
            text = "与桌面组件设置页面共用同一份配置；在任一页面修改，另一页面同步生效。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(3))
        })
        val autoPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val enabledRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        enabledRow.addView(TextView(this).apply {
            text = "定时自动更新"
            textSize = 14f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        enabledRow.addView(Switch(this).apply {
            isChecked = autoPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_ENABLED, false)
            setOnCheckedChangeListener { _, checked ->
                autoPrefs.edit().putBoolean(WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_ENABLED, checked).apply()
                sendBroadcast(Intent(this@WeatherPageSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"))
            }
        })
        autoUpdateCard.addView(enabledRow)

        val updateOptions = listOf(1, 2, 3, 4, 6, 8, 12, 24)
        val currentHours = autoPrefs.getInt(
            WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_HOURS,
            WeatherWidgetSettingsActivity.DEFAULT_AUTO_UPDATE_HOURS
        ).coerceIn(1, 168)
        val intervalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        intervalRow.addView(TextView(this).apply {
            text = "更新间隔"
            textSize = 13f
            setTextColor(secondary)
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        val intervalSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                updateOptions.map { "$it 小时" } + "自定义"
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val selected = updateOptions.indexOf(currentHours)
            setSelection(if (selected >= 0) selected else updateOptions.size, false)
        }
        intervalRow.addView(intervalSpinner, LinearLayout.LayoutParams(dp(124), dp(40)))
        autoUpdateCard.addView(intervalRow)
        val customHours = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            textSize = 13f
            setTextColor(primary)
            hint = "自定义小时数（1～168）"
            setText(if (currentHours in updateOptions) "" else currentHours.toString())
            visibility = if (currentHours in updateOptions) View.GONE else View.VISIBLE
        }
        autoUpdateCard.addView(customHours, LinearLayout.LayoutParams(-1, dp(38)))
        fun saveHours(value: Int) {
            if (value !in 1..168) return
            if (autoPrefs.getInt(
                    WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_HOURS,
                    WeatherWidgetSettingsActivity.DEFAULT_AUTO_UPDATE_HOURS
                ) != value
            ) {
                autoPrefs.edit().putInt(WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_HOURS, value).apply()
                sendBroadcast(Intent(this@WeatherPageSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"))
            }
        }
        var firstIntervalSelection = true
        intervalSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (firstIntervalSelection) {
                    firstIntervalSelection = false
                    return
                }
                if (position < updateOptions.size) {
                    customHours.visibility = View.GONE
                    saveHours(updateOptions[position])
                } else {
                    customHours.visibility = View.VISIBLE
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        customHours.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = customHours.text.toString().toIntOrNull()
                if (value == null || value !in 1..168) {
                    customHours.error = "请输入 1～168 小时"
                } else {
                    customHours.error = null
                    saveHours(value)
                }
            }
        }

        val scopeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        scopeRow.addView(TextView(this).apply {
            text = "更新城市范围"
            textSize = 13f
            setTextColor(secondary)
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        val scopeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherPageSettingsActivity,
                android.R.layout.simple_spinner_item,
                listOf("当前使用城市", "所有城市")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(
                if (autoPrefs.getString(
                    WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_SCOPE,
                    WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_CURRENT
                ) == WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_ALL) 1 else 0,
                false
            )
        }
        scopeRow.addView(scopeSpinner, LinearLayout.LayoutParams(dp(150), dp(40)))
        autoUpdateCard.addView(scopeRow)
        autoUpdateCard.addView(TextView(this).apply {
            text = "当前使用城市：桌面组件城市与详情页当前城市，重复城市只更新一次；所有城市：更新天气城市列表中的全部城市。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, dp(2), 0, dp(4))
        })
        var firstScopeSelection = true
        scopeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (firstScopeSelection) {
                    firstScopeSelection = false
                    return
                }
                autoPrefs.edit().putString(
                    WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_SCOPE,
                    if (position == 1) WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_ALL
                    else WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_CURRENT
                ).apply()
                sendBroadcast(Intent(this@WeatherPageSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"))
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        root.addView(autoUpdateCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val layoutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val autoPackRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        autoPackRow.addView(TextView(this).apply {
            text = "城市地址自动补位"
            textSize = 15f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        autoPackRow.addView(Switch(this).apply {
            isChecked = prefs.getBoolean(PREF_CITY_AUTO_PACK, true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(PREF_CITY_AUTO_PACK, checked).apply()
            }
            contentDescription = "城市地址自动补位"
        })
        layoutCard.addView(autoPackRow)
        layoutCard.addView(TextView(this).apply {
            text = "开启：尽量利用每行剩余空间，让后面的短地址提前补位；关闭：严格按照手动排序顺序逐个换行。此选项只改变显示排布，不改写保存的城市顺序。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, dp(2))
        })
        root.addView(layoutCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        // B24 supplement-card appearance: custom RGB color plus independent opacity.
        val subcardAppearance = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        subcardAppearance.addView(TextView(this).apply {
            text = "天气卡片统一外观"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(8))
        })
        val subcardColor = prefs.getInt(PREF_SUBCARD_COLOR, DEFAULT_SUBCARD_COLOR)
        val subcardAlpha = prefs.getInt(PREF_SUBCARD_ALPHA, DEFAULT_SUBCARD_ALPHA).coerceIn(0, 100)
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val colorPreview = TextView(this).apply {
            text = "预览"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(if (dark) Color.WHITE else Color.rgb(35, 43, 54))
            background = GradientDrawable().apply {
                setColor(Color.argb(subcardAlpha * 255 / 100, Color.red(subcardColor),
                    Color.green(subcardColor), Color.blue(subcardColor)))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(100, 110, 125) else Color.rgb(205, 212, 220))
            }
        }
        colorRow.addView(colorPreview, LinearLayout.LayoutParams(dp(68), dp(36)).apply {
            marginEnd = dp(10)
        })
        colorRow.addView(TextView(this).apply {
            text = "选择背景颜色"
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                val initial = prefs.getInt(PREF_SUBCARD_COLOR, DEFAULT_SUBCARD_COLOR)
                // Reuse the app-wide HSV + HEX color picker used by habit colors.
                ColorPickerDialog().apply {
                    setInitialColor(initial)
                    setDialogTitle("选择天气卡片背景颜色")
                    setListener { paletteColor ->
                        val selected = paletteColor.argb
                        prefs.edit().putInt(PREF_SUBCARD_COLOR, selected).apply()
                        val alpha = prefs.getInt(PREF_SUBCARD_ALPHA, DEFAULT_SUBCARD_ALPHA)
                            .coerceIn(0, 100)
                        colorPreview.background = GradientDrawable().apply {
                            setColor(Color.argb(alpha * 255 / 100, Color.red(selected),
                                Color.green(selected), Color.blue(selected)))
                            cornerRadius = dp(8).toFloat()
                            setStroke(dp(1), if (dark) Color.rgb(100, 110, 125)
                                else Color.rgb(205, 212, 220))
                        }
                    }
                    show(supportFragmentManager, "weatherSubcardColorPicker")
                }
            }
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        subcardAppearance.addView(colorRow)
        val alphaLabel = TextView(this).apply {
            text = "背景透明度：$subcardAlpha%"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(8), 0, dp(2))
        }
        subcardAppearance.addView(alphaLabel)
        subcardAppearance.addView(SeekBar(this).apply {
            max = 100
            progress = subcardAlpha
            contentDescription = "天气卡片背景透明度"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    alphaLabel.text = "背景透明度：$value%"
                    val selected = prefs.getInt(PREF_SUBCARD_COLOR, DEFAULT_SUBCARD_COLOR)
                    colorPreview.background = GradientDrawable().apply {
                        setColor(Color.argb(value * 255 / 100, Color.red(selected),
                            Color.green(selected), Color.blue(selected)))
                        cornerRadius = dp(8).toFloat()
                        setStroke(dp(1), if (dark) Color.rgb(100, 110, 125) else Color.rgb(205, 212, 220))
                    }
                    if (fromUser) prefs.edit().putInt(PREF_SUBCARD_ALPHA, value).apply()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        })
        subcardAppearance.addView(TextView(this).apply {
            text = "主天气卡片、未来七天天气卡片与气象补充副卡片共用此背景颜色和透明度设置，三张卡片同步变化，不影响桌面天气组件。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(3), 0, 0)
        })
        root.addView(subcardAppearance, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })



        // Independent offline icon-library selector. Preview rows always show
        // their own library, while the saved choice is shared by widgets and details.
        val weatherIconLibraryCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        weatherIconLibraryCard.addView(TextView(this).apply {
            text = "天气图标库"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        weatherIconLibraryCard.addView(TextView(this).apply {
            text = "只改变图标外观，不改变天气数据和天气文字。桌面组件、天气详情、七天与24小时预报共用同一选择。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, dp(8))
        })
        val iconPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val previewCodes = listOf(0, 3, 61, 71, 73, 75, 86, 95, 45)
        val previewNames = listOf("晴", "阴", "雨", "小雪", "中雪", "大雪", "暴雪", "雷暴", "雾")
        val iconLibraryRadios = mutableMapOf<String, android.widget.RadioButton>()
        fun addIconLibraryOption(library: String, displayName: String, attribution: String) {
            val option = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(5), 0, dp(5))
            }
            val radio = android.widget.RadioButton(this).apply {
                text = displayName
                textSize = 14f
                setTextColor(primary)
                isChecked = iconPrefs.getString(WeatherIconRenderer.PREF_LIBRARY, WeatherIconRenderer.LIB_QWEATHER) == library
            }
            iconLibraryRadios[library] = radio
            option.addView(radio)
            val preview = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            previewCodes.forEachIndexed { index, code ->
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                val image = android.widget.ImageView(this).apply {
                    setImageBitmap(WeatherIconRenderer.bitmap(this@WeatherPageSettingsActivity, code, dp(25), dark, library))
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    contentDescription = previewNames[index]
                }
                cell.addView(image, LinearLayout.LayoutParams(dp(27), dp(27)))
                cell.addView(TextView(this).apply {
                    text = previewNames[index]
                    textSize = 8f
                    gravity = Gravity.CENTER
                    setTextColor(secondary)
                    includeFontPadding = false
                })
                preview.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            option.addView(preview)
            option.addView(TextView(this).apply {
                text = attribution
                textSize = 10f
                setTextColor(secondary)
                setPadding(dp(2), dp(3), 0, 0)
            })
            radio.setOnClickListener {
                iconPrefs.edit().putString(WeatherIconRenderer.PREF_LIBRARY, library).apply()
                iconLibraryRadios.forEach { (key, button) -> button.isChecked = key == library }
                // Re-render widgets from their cached forecast without starting a network refresh.
                sendBroadcast(
                    Intent(this, WeatherWidgetProvider::class.java)
                        .setAction(WeatherWidgetProvider.ACTION_SHARED_CACHE_UPDATED)
                )
            }
            option.setOnClickListener { radio.performClick() }
            weatherIconLibraryCard.addView(option)
        }
        addIconLibraryOption(
            WeatherIconRenderer.LIB_QWEATHER,
            "QWeather Icons（和风天气）",
            "来源：QWeather Icons，图标采用 CC BY 4.0 许可。"
        )
        addIconLibraryOption(
            WeatherIconRenderer.LIB_METEOCONS,
            "Meteocons（静态彩色版）",
            "来源：Meteocons，静态 SVG 图标采用 MIT 许可。"
        )
        root.addView(weatherIconLibraryCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(page)
            addView(root, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        setContentView(scrollView)
    }
}
