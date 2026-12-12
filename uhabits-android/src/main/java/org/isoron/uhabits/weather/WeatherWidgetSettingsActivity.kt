package org.isoron.uhabits.weather

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.text.InputType
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import kotlin.math.pow
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog

/** User-adjustable appearance parameters for the weather home-screen widget. */
class WeatherWidgetSettingsActivity : AppCompatActivity() {
    companion object {
        const val PREF_LOCATION_MODE = "weather_location_mode"
        const val LOCATION_MODE_AUTO = "auto"
        const val LOCATION_MODE_MANUAL = "manual"
        private const val LOCATION_PERMISSION_REQUEST = 8102
        const val PREF_SHOW_HEADER_DIVIDERS = "weather_widget_show_header_dividers"
        const val PREF_SHOW_ALL_BORDERS = "weather_widget_show_all_borders"
        const val PREF_CURVE_GAIN = "weather_widget_curve_gain"
        const val PREF_SHOW_HEADER_BORDER = "weather_widget_show_header_border"
        const val PREF_SHOW_FORECAST_BORDER = "weather_widget_show_forecast_border"
        const val PREF_SHOW_PLOT_BOUNDS = "weather_widget_show_plot_bounds"
        const val PREF_USE_WEEKDAY_LABELS = "weather_widget_use_weekday_labels"
        const val PREF_BACKGROUND_COLOR = "weather_widget_background_color"
        const val PREF_BACKGROUND_ALPHA = "weather_widget_background_alpha"
        const val PREF_SHOW_TODAY_BORDER = "weather_widget_show_today_border"
        const val PREF_HIDE_TODAY_BORDER_WHEN_FIRST = "weather_widget_hide_today_border_when_first"
        const val PREF_TODAY_BORDER_COLOR = "weather_widget_today_border_color"
        const val PREF_TODAY_BORDER_WIDTH = "weather_widget_today_border_width"
        const val DEFAULT_TODAY_BORDER_COLOR = 0xFFFF4D4D.toInt()
        const val DEFAULT_TODAY_BORDER_WIDTH = 1.5f
        const val PREF_SHOW_HEADER = "weather_widget_show_header"
        const val PREF_SHOW_FORECAST = "weather_widget_show_forecast"
        const val PREF_SHOW_CHART = "weather_widget_show_chart"
        const val PREF_SHOW_HOURLY = "weather_widget_show_hourly"
        const val PREF_SHOW_HOURLY_CONTINUATION = "weather_widget_show_hourly_continuation"
        const val PREF_SHOW_HOURLY_CONTINUATION_BORDER = "weather_widget_show_hourly_continuation_border"
        const val PREF_HEADER_HEIGHT = "weather_widget_header_height"
        const val PREF_FORECAST_HEIGHT = "weather_widget_forecast_height"
        const val PREF_CHART_HEIGHT = "weather_widget_chart_height"
        const val PREF_HOURLY_HEIGHT = "weather_widget_hourly_height"
        const val PREF_HOURLY_CONTINUATION_HEIGHT = "weather_widget_hourly_continuation_height"
        const val PREF_CHART_AUTO_HEIGHT = "weather_widget_chart_auto_height"
        const val PREF_SHOW_HOURLY_BORDER = "weather_widget_show_hourly_border"
        const val PREF_READ_HISTORY = "weather_widget_read_history"
        const val PREF_HISTORY_START_DAYS = "weather_widget_history_start_days"
        const val PREF_AUTO_RESET_MINUTES = "weather_widget_auto_reset_minutes"
        const val PREF_STALE_HOURS = "weather_widget_stale_hours"
        const val PREF_AUTO_UPDATE_ENABLED = "weather_widget_auto_update_enabled"
        const val PREF_AUTO_UPDATE_HOURS = "weather_widget_auto_update_hours"
        const val PREF_AUTO_UPDATE_SCOPE = "weather_widget_auto_update_scope"
        const val AUTO_UPDATE_SCOPE_CURRENT = "current"
        const val AUTO_UPDATE_SCOPE_ALL = "all"
        const val DEFAULT_AUTO_UPDATE_HOURS = 3
        const val DEFAULT_STALE_HOURS = 3
        const val DEFAULT_HEADER_HEIGHT = 36
        const val DEFAULT_FORECAST_HEIGHT = 58
        const val DEFAULT_CHART_HEIGHT = 80
        const val DEFAULT_HOURLY_HEIGHT = 52
        const val DEFAULT_HOURLY_CONTINUATION_HEIGHT = DEFAULT_HOURLY_HEIGHT
        const val DEFAULT_BACKGROUND_ALPHA = 91
        const val DEFAULT_CURVE_GAIN = 1.45f
        const val MIN_GAIN = 0.8f
        const val SLIDER_MAX_GAIN = 10.0f
        private const val STEPS = 100
    }

    private val store by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private var valueLabel: TextView? = null
    private var gainInput: EditText? = null
    private var locationModeSpinner: Spinner? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "天气组件设置"

        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val page = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val cardColor = if (dark) Color.rgb(45, 48, 55) else Color.WHITE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(page)
        }
        root.addView(TextView(this).apply {
            text = "天气组件参数"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(8), dp(2), dp(8))
        })
        root.addView(TextView(this).apply {
            text = "调整桌面天气组件的显示与提醒参数。修改后会自动应用到已添加的天气组件。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(16))
        })

        // Location mode is the first weather setting. Manual mode uses a saved city;
        // automatic mode uses the phone's last known GPS/network location.
        val locationCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(11).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        locationCard.addView(TextView(this).apply {
            text = "位置获取方式"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        locationCard.addView(TextView(this).apply {
            text = "自动定位会按手机当前位置获取天气；手动模式使用下方指定的城市，不跟随手机移动。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val locationModeOptions = listOf("自动定位", "手动选择城市")
        val savedMode = store.getString(PREF_LOCATION_MODE, LOCATION_MODE_MANUAL) ?: LOCATION_MODE_MANUAL
        val modeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                locationModeOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(if (savedMode == LOCATION_MODE_AUTO) 0 else 1, false)
        }
        locationModeSpinner = modeSpinner
        locationCard.addView(modeSpinner, LinearLayout.LayoutParams(-1, dp(44)))

        val cityRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (savedMode == LOCATION_MODE_MANUAL) View.VISIBLE else View.GONE
        }
        cityRow.addView(TextView(this).apply {
            text = "手动城市"
            textSize = 13f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        val savedCities = WeatherCityStore.cities(this)
        val manualCity = WeatherCityStore.manualDefault(this)
        val citySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                savedCities.map { it.displayName }
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(savedCities.indexOfFirst { it.name == manualCity.name }.coerceAtLeast(0), false)
        }
        cityRow.addView(citySpinner, LinearLayout.LayoutParams(dp(170), dp(44)))
        locationCard.addView(cityRow)

        var firstModeSelection = true
        modeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (firstModeSelection) {
                    firstModeSelection = false
                    return
                }
                if (position == 0) {
                    val granted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED ||
                        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        store.edit().putString(PREF_LOCATION_MODE, LOCATION_MODE_AUTO).apply()
                        cityRow.visibility = View.GONE
                        refreshWeatherWidgets()
                    } else {
                        modeSpinner.setSelection(1)
                        requestPermissions(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            ),
                            LOCATION_PERMISSION_REQUEST
                        )
                    }
                } else {
                    store.edit().putString(PREF_LOCATION_MODE, LOCATION_MODE_MANUAL).apply()
                    cityRow.visibility = View.VISIBLE
                    refreshWeatherWidgets()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        var firstCitySelection = true
        citySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (firstCitySelection) {
                    firstCitySelection = false
                    return
                }
                val city = savedCities.getOrNull(position) ?: return
                WeatherCityStore.setManualDefault(this@WeatherWidgetSettingsActivity, city)
                WeatherRepository.setManualCity(this@WeatherWidgetSettingsActivity, city)
                if (store.getString(PREF_LOCATION_MODE, LOCATION_MODE_MANUAL) == LOCATION_MODE_MANUAL) {
                    refreshWeatherWidgets()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        root.addView(locationCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        // Automatic weather refresh controls are placed first on this settings page.
        val autoUpdateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(11).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        val autoUpdateTitleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        autoUpdateTitleRow.addView(TextView(this).apply {
            text = "定时自动更新"
            textSize = 14f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        autoUpdateTitleRow.addView(Switch(this).apply {
            isChecked = store.getBoolean(PREF_AUTO_UPDATE_ENABLED, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_AUTO_UPDATE_ENABLED, checked).apply()
                sendBroadcast(Intent(this@WeatherWidgetSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"))
            }
        }, LinearLayout.LayoutParams(-2, dp(38)))
        autoUpdateCard.addView(autoUpdateTitleRow)
        autoUpdateCard.addView(TextView(this).apply {
            text = "天气设置页面与桌面组件设置页面共用同一份定时更新配置。"
            textSize = 11f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(3))
        })

        val autoUpdateIntervalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        autoUpdateIntervalRow.addView(TextView(this).apply {
            text = "更新间隔"
            textSize = 13f
            setTextColor(secondary)
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        val updateOptions = listOf(1, 2, 3, 4, 6, 8, 12, 24)
        val updateLabels = updateOptions.map { "$it 小时" } + "自定义"
        val currentUpdateHours = store.getInt(PREF_AUTO_UPDATE_HOURS, DEFAULT_AUTO_UPDATE_HOURS).coerceIn(1, 168)
        val updateSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                updateLabels
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val selected = updateOptions.indexOf(currentUpdateHours)
            setSelection(if (selected >= 0) selected else updateOptions.size, false)
        }
        autoUpdateIntervalRow.addView(updateSpinner, LinearLayout.LayoutParams(dp(124), dp(40)))
        autoUpdateCard.addView(autoUpdateIntervalRow)

        val customUpdateHours = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            textSize = 13f
            setTextColor(primary)
            hint = "自定义小时数（1～168）"
            setText(if (currentUpdateHours in updateOptions) "" else currentUpdateHours.toString())
            visibility = if (currentUpdateHours in updateOptions) View.GONE else View.VISIBLE
        }
        autoUpdateCard.addView(customUpdateHours, LinearLayout.LayoutParams(-1, dp(38)))
        fun saveAutoUpdateHours(value: Int) {
            if (value !in 1..168) return
            if (store.getInt(PREF_AUTO_UPDATE_HOURS, DEFAULT_AUTO_UPDATE_HOURS) != value) {
                store.edit().putInt(PREF_AUTO_UPDATE_HOURS, value).apply()
                sendBroadcast(Intent(this@WeatherWidgetSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"))
            }
        }
        updateSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position < updateOptions.size) {
                    customUpdateHours.visibility = View.GONE
                    saveAutoUpdateHours(updateOptions[position])
                } else {
                    customUpdateHours.visibility = View.VISIBLE
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        customUpdateHours.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = customUpdateHours.text.toString().toIntOrNull()
                if (value == null || value !in 1..168) {
                    customUpdateHours.error = "请输入 1～168 小时"
                } else {
                    customUpdateHours.error = null
                    saveAutoUpdateHours(value)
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
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                listOf("当前使用城市", "所有城市")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(
                if (store.getString(PREF_AUTO_UPDATE_SCOPE, AUTO_UPDATE_SCOPE_CURRENT) == AUTO_UPDATE_SCOPE_ALL) 1 else 0,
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
        scopeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (firstScopeSelection) {
                    firstScopeSelection = false
                    return
                }
                store.edit().putString(
                    PREF_AUTO_UPDATE_SCOPE,
                    if (position == 1) AUTO_UPDATE_SCOPE_ALL else AUTO_UPDATE_SCOPE_CURRENT
                ).apply()
                sendBroadcast(Intent(this@WeatherWidgetSettingsActivity, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"))
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        root.addView(autoUpdateCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        val freshnessCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        freshnessCard.addView(TextView(this).apply {
            text = "更新时间变色提醒"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        freshnessCard.addView(TextView(this).apply {
            text = "天气数据超过设定时长未成功更新，更新时间和刷新图标同时变红；正常状态保持白色。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val staleHourValues = (1..24).toList()
        val staleHourSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                staleHourValues.map { "$it 小时" }
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val current = store.getInt(PREF_STALE_HOURS, DEFAULT_STALE_HOURS).coerceIn(1, 24)
            setSelection(current - 1, false)
        }
        freshnessCard.addView(staleHourSpinner, LinearLayout.LayoutParams(-1, dp(44)))
        staleHourSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val hours = staleHourValues[position]
                if (store.getInt(PREF_STALE_HOURS, DEFAULT_STALE_HOURS) != hours) {
                    store.edit().putInt(PREF_STALE_HOURS, hours).apply()
                    refreshWeatherWidgets()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        root.addView(freshnessCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        card.addView(TextView(this).apply {
            text = "温度曲线起伏幅度"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        card.addView(TextView(this).apply {
            text = "数值越大，升温和降温的折线起伏越明显；只改变曲线纵向幅度，不改变实际温度数字、线宽和字号。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(10))
        })
        valueLabel = TextView(this).apply {
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        }
        card.addView(valueLabel)
        val seek = SeekBar(this).apply {
            max = STEPS
            progress = gainToProgress(store.getFloat(PREF_CURVE_GAIN, DEFAULT_CURVE_GAIN))
        }
        card.addView(seek, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        gainInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setSingleLine(true)
            textSize = 14f
            setTextColor(primary)
            hint = "输入倍数，如 3.5（最大 10）"
            setText(String.format(java.util.Locale.US, "%.2f", store.getFloat(PREF_CURVE_GAIN, DEFAULT_CURVE_GAIN)))
            setSelectAllOnFocus(true)
        }
        inputRow.addView(gainInput, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            rightMargin = dp(8)
        })
        inputRow.addView(Button(this).apply {
            text = "应用数值"
            setOnClickListener {
                val typed = gainInput?.text?.toString()?.trim()?.toDoubleOrNull()
                if (typed == null || !typed.isFinite() || typed < MIN_GAIN.toDouble() ||
                    typed > SLIDER_MAX_GAIN.toDouble()) {
                    gainInput?.error = "请输入 0.8～10 之间的数值"
                } else {
                    val gain = typed.toFloat()
                    seek.progress = gainToProgress(gain)
                    valueLabel?.text = formatGain(gain)
                    saveGain(gain)
                    gainInput?.setText(typed.toString())
                }
            }
        }, LinearLayout.LayoutParams(-2, dp(48)))
        card.addView(inputRow)
        card.addView(Button(this).apply {
            text = "恢复默认幅度"
            setOnClickListener {
                seek.progress = gainToProgress(DEFAULT_CURVE_GAIN)
                valueLabel?.text = String.format(java.util.Locale.CHINA, "%.2f 倍", DEFAULT_CURVE_GAIN)
                gainInput?.setText(String.format(java.util.Locale.US, "%.2f", DEFAULT_CURVE_GAIN))
                saveGain(DEFAULT_CURVE_GAIN)
            }
        }, LinearLayout.LayoutParams(-1, dp(44)).apply {
            topMargin = dp(8)
        })
        card.addView(TextView(this).apply {
            text = "默认值：1.45 倍，可调范围：0.8～10 倍。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(6), 0, 0)
        })
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(TextView(this@WeatherWidgetSettingsActivity).apply {
                text = "较平缓"
                textSize = 11f
                setTextColor(secondary)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(this@WeatherWidgetSettingsActivity).apply {
                text = "最大 10 倍"
                textSize = 11f
                gravity = Gravity.END
                setTextColor(secondary)
            })
        })
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })


        val rowBorderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        rowBorderCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@WeatherWidgetSettingsActivity).apply {
                text = "天气区域白边与分割线"
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Switch(this@WeatherWidgetSettingsActivity).apply {
                contentDescription = "显示所有白边与分割线"
                isChecked = store.getBoolean(PREF_SHOW_ALL_BORDERS, true)
                setOnCheckedChangeListener { _, checked ->
                    store.edit().putBoolean(PREF_SHOW_ALL_BORDERS, checked).apply()
                    refreshWeatherWidgets()
                }
            })
        })
        rowBorderCard.addView(TextView(this).apply {
            text = "总开关统一控制所有行白边和第一行单元分割线；下方各项仍可分别设置，关闭总开关时全部隐藏。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val headerBorderSwitch = Switch(this).apply {
            text = "第一行：天气概况白边"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_HEADER_BORDER, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_SHOW_HEADER_BORDER, checked).apply()
                refreshWeatherWidgets()
            }
        }
        rowBorderCard.addView(headerBorderSwitch)
        rowBorderCard.addView(Switch(this).apply {
            text = "第一行：单元分割线"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_HEADER_DIVIDERS, true)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_SHOW_HEADER_DIVIDERS, checked).apply()
                refreshWeatherWidgets()
            }
        })
        val forecastBorderSwitch = Switch(this).apply {
            text = "第二行：七天预报白边"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_FORECAST_BORDER, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_SHOW_FORECAST_BORDER, checked).apply()
                refreshWeatherWidgets()
            }
        }
        rowBorderCard.addView(forecastBorderSwitch)
        val plotBorderSwitch = Switch(this).apply {
            text = "第三行：折线区域白边"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_PLOT_BOUNDS, false)
            setOnCheckedChangeListener { _, checked -> savePlotBounds(checked) }
        }
        rowBorderCard.addView(plotBorderSwitch)
        rowBorderCard.addView(Switch(this).apply {
            text = "第四行：逐小时天气白边"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_HOURLY_BORDER, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_SHOW_HOURLY_BORDER, checked).apply()
                refreshWeatherWidgets()
            }
        })
        rowBorderCard.addView(Switch(this).apply {
            text = "第五行：逐小时天气延伸白边"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_HOURLY_CONTINUATION_BORDER, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_SHOW_HOURLY_CONTINUATION_BORDER, checked).apply()
                refreshWeatherWidgets()
            }
        })
        root.addView(rowBorderCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val rowLayoutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        rowLayoutCard.addView(TextView(this).apply {
            text = "五行显示与高度"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        rowLayoutCard.addView(TextView(this).apply {
            text = "各行可独立控制显示与高度；第三行可自动占用剩余空间，也可使用固定高度。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        var chartAutoSwitch: Switch? = null
        fun addCompactWeatherRow(
            label: String,
            visibleKey: String,
            heightKey: String,
            defaultHeight: Int,
            resetChartAuto: Boolean = false
        ) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(2))
            }
            // 固定行标题宽度，确保窄屏上也能清楚看到“第一行/第二行”等名称。
            line.addView(TextView(this@WeatherWidgetSettingsActivity).apply {
                text = label
                textSize = 12f
                setTextColor(primary)
                maxLines = 1
                includeFontPadding = false
            }, LinearLayout.LayoutParams(dp(48), dp(40)))
            val heightInput = EditText(this@WeatherWidgetSettingsActivity).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                textSize = 12f
                setTextColor(primary)
                gravity = Gravity.CENTER
                setPadding(dp(1), 0, dp(1), 0)
                setText(store.getInt(heightKey, defaultHeight).toString())
            }
            line.addView(heightInput, LinearLayout.LayoutParams(dp(46), dp(38)).apply {
                rightMargin = dp(4)
            })
            line.addView(TextView(this@WeatherWidgetSettingsActivity).apply {
                text = "dp"
                textSize = 10f
                setTextColor(secondary)
            }, LinearLayout.LayoutParams(-2, dp(38)).apply {
                rightMargin = dp(4)
            })
            line.addView(Button(this@WeatherWidgetSettingsActivity).apply {
                text = "保存"
                textSize = 10f
                minHeight = 0
                minWidth = 0
                includeFontPadding = false
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    val value = heightInput.text.toString().trim().toIntOrNull()
                    if (value == null || value !in 24..300) {
                        heightInput.error = "请输入24～300"
                    } else {
                        heightInput.error = null
                        if (store.getInt(heightKey, defaultHeight) != value) {
                            store.edit().putInt(heightKey, value).apply()
                            refreshWeatherWidgets()
                        }
                    }
                }
            }, LinearLayout.LayoutParams(dp(48), dp(36)).apply {
                rightMargin = dp(4)
            })
            var rowVisibilitySwitch: Switch? = null
            line.addView(Button(this@WeatherWidgetSettingsActivity).apply {
                text = "恢复默认"
                textSize = 10f
                minHeight = 0
                minWidth = 0
                includeFontPadding = false
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener {
                    store.edit()
                        .putInt(heightKey, defaultHeight)
                        .putBoolean(visibleKey, true)
                        .apply()
                    if (resetChartAuto) {
                        store.edit().putBoolean(PREF_CHART_AUTO_HEIGHT, true).apply()
                        chartAutoSwitch?.isChecked = true
                    }
                    heightInput.setText(defaultHeight.toString())
                    heightInput.error = null
                    rowVisibilitySwitch?.isChecked = true
                    refreshWeatherWidgets()
                }
            }, LinearLayout.LayoutParams(dp(72), dp(36)).apply {
                rightMargin = dp(4)
            })
            rowVisibilitySwitch = Switch(this@WeatherWidgetSettingsActivity).apply {
                isChecked = store.getBoolean(visibleKey, true)
                setOnCheckedChangeListener { _, checked ->
                    store.edit().putBoolean(visibleKey, checked).apply()
                    refreshWeatherWidgets()
                }
            }
            line.addView(rowVisibilitySwitch, LinearLayout.LayoutParams(-2, dp(38)))
            rowLayoutCard.addView(line)
        }

        addCompactWeatherRow("第一行", PREF_SHOW_HEADER, PREF_HEADER_HEIGHT, DEFAULT_HEADER_HEIGHT)
        addCompactWeatherRow("第二行", PREF_SHOW_FORECAST, PREF_FORECAST_HEIGHT, DEFAULT_FORECAST_HEIGHT)
        addCompactWeatherRow(
            "第三行", PREF_SHOW_CHART, PREF_CHART_HEIGHT, DEFAULT_CHART_HEIGHT,
            resetChartAuto = true
        )
        val chartAutoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(2))
        }
        chartAutoRow.addView(TextView(this).apply {
            text = "自动占用剩余空间"
            textSize = 12f
            setTextColor(secondary)
        }, LinearLayout.LayoutParams(0, dp(34), 1f))
        chartAutoSwitch = Switch(this).apply {
            isChecked = store.getBoolean(PREF_CHART_AUTO_HEIGHT, true)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_CHART_AUTO_HEIGHT, checked).apply()
                refreshWeatherWidgets()
            }
        }
        chartAutoRow.addView(chartAutoSwitch, LinearLayout.LayoutParams(-2, dp(36)))
        rowLayoutCard.addView(chartAutoRow)
        addCompactWeatherRow("第四行", PREF_SHOW_HOURLY, PREF_HOURLY_HEIGHT, DEFAULT_HOURLY_HEIGHT)
        addCompactWeatherRow(
            "第五行", PREF_SHOW_HOURLY_CONTINUATION,
            PREF_HOURLY_CONTINUATION_HEIGHT, DEFAULT_HOURLY_CONTINUATION_HEIGHT
        )
        root.addView(rowLayoutCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val autoResetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        autoResetCard.addView(TextView(this).apply {
            text = "日期自动恢复"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        autoResetCard.addView(TextView(this).apply {
            text = "选择非今天日期后，超过设定时间没有再次操作，天气组件自动回到今天。手机重新亮屏或重启后也会回到今天。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val autoResetOptions = arrayOf("1分钟", "3分钟", "5分钟（默认）", "10分钟", "15分钟", "30分钟", "永不恢复")
        val autoResetValues = intArrayOf(1, 3, 5, 10, 15, 30, 0)
        val autoResetSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                autoResetOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val current = store.getInt(PREF_AUTO_RESET_MINUTES, 5)
            setSelection(autoResetValues.indexOf(current).takeIf { it >= 0 } ?: 2, false)
        }
        autoResetCard.addView(autoResetSpinner, LinearLayout.LayoutParams(-1, dp(44)))
        autoResetSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val minutes = autoResetValues[position]
                if (store.getInt(PREF_AUTO_RESET_MINUTES, 5) != minutes) {
                    store.edit().putInt(PREF_AUTO_RESET_MINUTES, minutes).apply()
                    sendBroadcast(Intent(this@WeatherWidgetSettingsActivity, WeatherWidgetProvider::class.java)
                        .setAction("org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_RESET"))
                    refreshWeatherWidgets()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        root.addView(autoResetCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val historyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        historyCard.addView(TextView(this).apply {
            text = "历史天气"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        historyCard.addView(TextView(this).apply {
            text = "关闭时不读取历史天气，七天预报和温度折线从今天开始。开启后读取过去7天数据，默认从昨天开始，可调整七天显示的起始日期。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val historyStartRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(2))
        }
        historyStartRow.addView(TextView(this).apply {
            text = "七天天气起始日"
            textSize = 13f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val historyOptions = arrayOf(
            "昨天（默认）", "前天", "过去3天", "过去4天",
            "过去5天", "过去6天", "过去7天"
        )
        val historySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherWidgetSettingsActivity,
                android.R.layout.simple_spinner_item,
                historyOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(
                (store.getInt(PREF_HISTORY_START_DAYS, 1) - 1).coerceIn(0, historyOptions.lastIndex),
                false
            )
        }
        historyStartRow.addView(historySpinner, LinearLayout.LayoutParams(dp(142), dp(44)))
        historyCard.addView(Switch(this).apply {
            text = "读取历史天气"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_READ_HISTORY, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_READ_HISTORY, checked).apply()
                historyStartRow.visibility = if (checked) View.VISIBLE else View.GONE
                refreshWeatherWidgets()
            }
        })
        historyStartRow.visibility = if (store.getBoolean(PREF_READ_HISTORY, false)) View.VISIBLE else View.GONE
        historyCard.addView(historyStartRow)
        historySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val daysAgo = position + 1
                if (store.getInt(PREF_HISTORY_START_DAYS, 1) != daysAgo) {
                    store.edit().putInt(PREF_HISTORY_START_DAYS, daysAgo).apply()
                    refreshWeatherWidgets()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        root.addView(historyCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val weekdayCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        weekdayCard.addView(TextView(this).apply {
            text = "天气日期显示"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        weekdayCard.addView(TextView(this).apply {
            text = "开启后，七天图标上方依次显示“今、明、一、二、三、四、五”，后面的汉字代表星期几；关闭后恢复日期数字。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        val weekdaySwitch = Switch(this).apply {
            text = "使用星期显示（今、明、一、二……）"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_USE_WEEKDAY_LABELS, false)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_USE_WEEKDAY_LABELS, checked).apply()
                refreshWeatherWidgets()
            }
        }
        weekdayCard.addView(weekdaySwitch)
        root.addView(weekdayCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })



        val todayBorderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        todayBorderCard.addView(TextView(this).apply {
            text = "今天边框"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        todayBorderCard.addView(TextView(this).apply {
            text = "只调整今天日期格的边框，不改变背景和其他日期的绿色选中标记。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(8))
        })
        todayBorderCard.addView(Switch(this).apply {
            text = "显示今天边框"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_SHOW_TODAY_BORDER, true)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_SHOW_TODAY_BORDER, checked).apply()
                refreshWeatherWidgets()
            }
        })
        todayBorderCard.addView(Switch(this).apply {
            text = "首日为今天时隐藏边框"
            setTextColor(primary)
            isChecked = store.getBoolean(PREF_HIDE_TODAY_BORDER_WHEN_FIRST, true)
            setOnCheckedChangeListener { _, checked ->
                store.edit().putBoolean(PREF_HIDE_TODAY_BORDER_WHEN_FIRST, checked).apply()
                refreshWeatherWidgets()
            }
        })
        val todayBorderColor = store.getInt(PREF_TODAY_BORDER_COLOR, DEFAULT_TODAY_BORDER_COLOR)
        val todayBorderColorPreview = TextView(this).apply {
            text = String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and todayBorderColor)
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(2), todayBorderColor)
            }
            contentDescription = "点击选择今天边框颜色"
            isClickable = true
            isFocusable = true
        }
        todayBorderCard.addView(TextView(this).apply {
            text = "边框颜色"
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(8), 0, dp(5))
        })
        todayBorderCard.addView(todayBorderColorPreview, LinearLayout.LayoutParams(-1, dp(40)))
        todayBorderColorPreview.setOnClickListener {
            ColorPickerDialog().apply {
                setInitialColor(store.getInt(PREF_TODAY_BORDER_COLOR, DEFAULT_TODAY_BORDER_COLOR))
                setDialogTitle("选择今天边框颜色")
                setListener { picked ->
                    store.edit().putInt(PREF_TODAY_BORDER_COLOR, picked.argb).apply()
                    todayBorderColorPreview.text = String.format(
                        java.util.Locale.US, "#%06X", 0xFFFFFF and picked.argb
                    )
                    todayBorderColorPreview.background = GradientDrawable().apply {
                        setColor(cardColor)
                        cornerRadius = dp(8).toFloat()
                        setStroke(dp(2), picked.argb)
                    }
                    refreshWeatherWidgets()
                }
            }.show(supportFragmentManager, "weather_today_border_color_picker")
        }
        val todayBorderWidthLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(10), 0, 0)
        }
        todayBorderCard.addView(todayBorderWidthLabel)
        val todayBorderWidthSeek = SeekBar(this).apply {
            max = 45
            progress = (((store.getFloat(PREF_TODAY_BORDER_WIDTH, DEFAULT_TODAY_BORDER_WIDTH)
                .coerceIn(0.5f, 5.0f) - 0.5f) * 10f).toInt()).coerceIn(0, 45)
        }
        fun updateTodayBorderWidthLabel(progress: Int) {
            val width = 0.5f + progress.coerceIn(0, 45) / 10f
            todayBorderWidthLabel.text = String.format(java.util.Locale.CHINA, "边框粗细：%.1f dp", width)
        }
        updateTodayBorderWidthLabel(todayBorderWidthSeek.progress)
        todayBorderCard.addView(todayBorderWidthSeek)
        todayBorderWidthSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateTodayBorderWidthLabel(progress)
                if (fromUser) {
                    store.edit().putFloat(PREF_TODAY_BORDER_WIDTH, 0.5f + progress / 10f).apply()
                    refreshWeatherWidgets()
                }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        todayBorderCard.addView(Button(this).apply {
            text = "恢复默认颜色和粗细"
            setOnClickListener {
                store.edit()
                    .putInt(PREF_TODAY_BORDER_COLOR, DEFAULT_TODAY_BORDER_COLOR)
                    .putFloat(PREF_TODAY_BORDER_WIDTH, DEFAULT_TODAY_BORDER_WIDTH)
                    .apply()
                todayBorderColorPreview.text = String.format(
                    java.util.Locale.US, "#%06X", 0xFFFFFF and DEFAULT_TODAY_BORDER_COLOR
                )
                todayBorderColorPreview.background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(2), DEFAULT_TODAY_BORDER_COLOR)
                }
                todayBorderWidthSeek.progress = 10
                updateTodayBorderWidthLabel(10)
                refreshWeatherWidgets()
            }
        })
        root.addView(todayBorderCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })


        val backgroundCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        backgroundCard.addView(TextView(this).apply {
            text = "背景外观"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        backgroundCard.addView(TextView(this).apply {
            text = "可直接点选常用颜色，也可输入十六进制色值；透明度可单独调节，修改后自动刷新。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(5), 0, dp(10))
        })
        val defaultWidgetColor = Color.rgb(34, 41, 53)
        val initialWidgetColor = store.getInt(PREF_BACKGROUND_COLOR, defaultWidgetColor)
        val colorPreview = TextView(this).apply {
            text = String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and initialWidgetColor)
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply {
                setColor(initialWidgetColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
            }
        }
        backgroundCard.addView(colorPreview, LinearLayout.LayoutParams(-1, dp(42)).apply {
            bottomMargin = dp(8)
        })
        val colorInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            textSize = 14f
            setTextColor(primary)
            hint = "#RRGGBB，例如 #334455"
            setText(String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and initialWidgetColor))
            setSelectAllOnFocus(true)
        }
        fun applyWidgetColor(color: Int) {
            store.edit().putInt(PREF_BACKGROUND_COLOR, color).apply()
            val hex = String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and color)
            colorPreview.text = hex
            colorPreview.background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
            }
            colorInput.setText(hex)
            refreshWeatherWidgets()
        }
        colorPreview.isClickable = true
        colorPreview.isFocusable = true
        colorPreview.contentDescription = "点击打开调色面板"
        colorPreview.setOnClickListener {
            val hsvDialog = ColorPickerDialog().apply {
                setInitialColor(store.getInt(PREF_BACKGROUND_COLOR, defaultWidgetColor))
                setDialogTitle("选择背景颜色")
                setListener { picked ->
                    applyWidgetColor(picked.argb)
                }
            }
            hsvDialog.show(supportFragmentManager, "weather_background_color_picker")
        }
        backgroundCard.addView(TextView(this).apply {
            text = "点击上方颜色预览块，打开大面积调色面板；也可输入 HEX 色值。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(2), 0, dp(6))
        })
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(colorInput, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                rightMargin = dp(8)
            })
            addView(Button(this@WeatherWidgetSettingsActivity).apply {
                text = "应用颜色"
                setOnClickListener {
                    val raw = colorInput.text.toString().trim().removePrefix("#")
                    val parsed = raw.toLongOrNull(16)
                    if (parsed == null || raw.length != 6) {
                        colorInput.error = "请输入有效的六位颜色值，例如 #334455"
                    } else {
                        val color = Color.rgb(
                            ((parsed shr 16) and 0xFF).toInt(),
                            ((parsed shr 8) and 0xFF).toInt(),
                            (parsed and 0xFF).toInt()
                        )
                        applyWidgetColor(color)
                    }
                }
            }, LinearLayout.LayoutParams(-2, dp(48)))
        }
        backgroundCard.addView(colorRow)
        val alphaLabel = TextView(this).apply {
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        }
        backgroundCard.addView(alphaLabel)
        val alphaSeek = SeekBar(this).apply {
            max = 100
            progress = store.getInt(PREF_BACKGROUND_ALPHA, DEFAULT_BACKGROUND_ALPHA).coerceIn(0, 100)
        }
        backgroundCard.addView(alphaSeek)
        alphaLabel.text = "背景透明度：${alphaSeek.progress}%"
        alphaSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                alphaLabel.text = "背景透明度：${progress}%"
                if (fromUser) {
                    store.edit().putInt(PREF_BACKGROUND_ALPHA, progress).apply()
                    refreshWeatherWidgets()
                }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        backgroundCard.addView(Button(this).apply {
            text = "恢复默认背景"
            setOnClickListener {
                store.edit().remove(PREF_BACKGROUND_COLOR).remove(PREF_BACKGROUND_ALPHA).apply()
                colorInput.setText(String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and defaultWidgetColor))
                colorPreview.text = String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and defaultWidgetColor)
                colorPreview.background = GradientDrawable().apply {
                    setColor(defaultWidgetColor)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
                alphaSeek.progress = DEFAULT_BACKGROUND_ALPHA
                refreshWeatherWidgets()
            }
        })
        root.addView(backgroundCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })


        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val gain = progressToGain(progress)
                valueLabel?.text = formatGain(gain)
                if (fromUser && gainInput?.hasFocus() != true) {
                    gainInput?.setText(String.format(java.util.Locale.US, "%.2f", gain))
                }
                if (fromUser) store.edit().putFloat(PREF_CURVE_GAIN, gain).apply()
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) {
                saveGain(progressToGain(seek.progress))
            }
        })
        valueLabel?.text = String.format(
            java.util.Locale.CHINA, "%.2f 倍",
            store.getFloat(PREF_CURVE_GAIN, DEFAULT_CURVE_GAIN).coerceAtLeast(MIN_GAIN)
        )
        // Normalize the settings page after all controls have been created.
        // This is presentation-only: preferences, listeners and widget behavior stay unchanged.
        root.setPadding(dp(14), dp(10), dp(14), dp(12))
        (root.getChildAt(0) as? TextView)?.setPadding(dp(2), dp(4), dp(2), dp(4))
        (root.getChildAt(1) as? TextView)?.setPadding(dp(2), 0, dp(2), dp(8))

        fun normalizeSettingsControls(view: View) {
            when (view) {
                is Button -> {
                    view.setAllCaps(false)
                    view.textSize = 12f
                    view.includeFontPadding = false
                    view.minHeight = dp(36)
                    val params = view.layoutParams
                    if (params != null) {
                        params.height = dp(38)
                        if (params.width == -2) view.minWidth = dp(72)
                        view.layoutParams = params
                    }
                }
                is EditText -> {
                    view.textSize = if (view.inputType == InputType.TYPE_CLASS_NUMBER) 12f else 13f
                    val params = view.layoutParams
                    if (params != null) {
                        params.height = dp(40)
                        view.layoutParams = params
                    }
                }
                is Spinner -> {
                    val params = view.layoutParams
                    if (params != null) {
                        params.height = dp(40)
                        view.layoutParams = params
                    }
                }
                is Switch -> {
                    view.textSize = 12f
                    view.minHeight = dp(36)
                }
                is SeekBar -> view.minimumHeight = dp(28)
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    normalizeSettingsControls(view.getChildAt(index))
                }
            }
        }

        // Every top-level settings group uses the same compact card treatment.
        for (index in 2 until root.childCount) {
            val cardView = root.getChildAt(index)
            if (cardView is LinearLayout) {
                cardView.setPadding(dp(12), dp(9), dp(12), dp(9))
                cardView.background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
                }
                (cardView.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                    params.bottomMargin = dp(8)
                    cardView.layoutParams = params
                }
                if (cardView.childCount > 1) {
                    val description = cardView.getChildAt(1)
                    if (description is TextView && description.textSize / density <= 13f) {
                        description.setPadding(0, dp(3), 0, dp(6))
                    }
                }
            }
            normalizeSettingsControls(cardView)
        }

        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun gainToProgress(gain: Float): Int {
        val safeGain = gain.coerceIn(MIN_GAIN, SLIDER_MAX_GAIN)
        val ratio = kotlin.math.ln(safeGain.toDouble() / MIN_GAIN.toDouble()) /
            kotlin.math.ln(SLIDER_MAX_GAIN.toDouble() / MIN_GAIN.toDouble())
        return (ratio * STEPS).toInt().coerceIn(0, STEPS)
    }

    private fun progressToGain(progress: Int): Float {
        val fraction = progress.coerceIn(0, STEPS).toDouble() / STEPS
        return (MIN_GAIN.toDouble() *
            (SLIDER_MAX_GAIN.toDouble() / MIN_GAIN.toDouble()).pow(fraction)).toFloat()
    }

    private fun formatGain(gain: Float): String =
        if (gain >= 1000f) String.format(java.util.Locale.CHINA, "%.2e 倍", gain)
        else String.format(java.util.Locale.CHINA, "%.2f 倍", gain)

    private fun saveGain(gain: Float) {
        store.edit().putFloat(PREF_CURVE_GAIN, gain.coerceIn(MIN_GAIN, SLIDER_MAX_GAIN)).apply()
        refreshWeatherWidgets()
    }

    private fun savePlotBounds(enabled: Boolean) {
        store.edit().putBoolean(PREF_SHOW_PLOT_BOUNDS, enabled).apply()
        refreshWeatherWidgets()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            val granted = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
            if (granted) {
                store.edit().putString(PREF_LOCATION_MODE, LOCATION_MODE_AUTO).apply()
                locationModeSpinner?.setSelection(0)
                refreshWeatherWidgets()
            } else {
                store.edit().putString(PREF_LOCATION_MODE, LOCATION_MODE_MANUAL).apply()
                locationModeSpinner?.setSelection(1)
                Toast.makeText(this, "未授予定位权限，已保留手动城市模式", Toast.LENGTH_LONG).show()
            }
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
