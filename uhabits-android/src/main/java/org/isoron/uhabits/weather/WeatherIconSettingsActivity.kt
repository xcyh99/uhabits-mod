package org.isoron.uhabits.weather

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/** Global weather icon library selection shared by the widget and detail page. */
class WeatherIconSettingsActivity : AppCompatActivity() {
    private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private lateinit var preview: LinearLayout
    private lateinit var qweatherCard: LinearLayout
    private lateinit var weatherIconsCard: LinearLayout
    private lateinit var styleRow: LinearLayout
    private var primary = Color.WHITE
    private var secondary = Color.LTGRAY
    private var cardColor = Color.DKGRAY
    private var pageColor = Color.BLACK
    private var strokeColor = Color.GRAY
    private var selectedStroke = Color.rgb(65, 145, 220)

    override fun onCreate(savedInstanceState: Bundle?) {
        val appPreferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, appPreferences).apply()
        super.onCreate(savedInstanceState)
        title = "天气图标库"

        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        primary = if (dark) Color.WHITE else Color.rgb(35, 43, 54)
        secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        cardColor = if (dark) Color.rgb(45, 48, 55) else Color.WHITE
        pageColor = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        strokeColor = if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238)

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(pageColor)
        }
        root.addView(TextView(this).apply {
            text = "选择天气图标库"
            textSize = 21f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(4), dp(2), dp(5))
        })
        root.addView(TextView(this).apply {
            text = "切换后会同步应用到桌面天气组件、七天天气、24小时天气和螺旋天气钟。天气数据及预报判断不会改变。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(14))
        })

        qweatherCard = createLibraryCard(
            title = "和风天气 · QWeather",
            subtitle = "天气分类细致，晴、多云、雨雪及不同强度均有对应图标。",
            pack = WeatherIconRenderer.PACK_QWEATHER,
            dp = ::dp
        )
        weatherIconsCard = createLibraryCard(
            title = "Weather Icons",
            subtitle = "经典气象图标字体，线条清晰、简洁，适合偏传统的显示风格。",
            pack = WeatherIconRenderer.PACK_WEATHER_ICONS,
            dp = ::dp
        )
        root.addView(qweatherCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        root.addView(weatherIconsCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        styleRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundedCard(dp(12), cardColor, strokeColor)
        }
        styleRow.addView(TextView(this).apply {
            text = "和风图标样式"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primary)
        })
        styleRow.addView(TextView(this).apply {
            text = "线条版轮廓更轻；填充版视觉更醒目。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, dp(6))
        })
        val styleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@WeatherIconSettingsActivity,
                android.R.layout.simple_spinner_item,
                listOf("线条版", "填充版")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(if (WeatherIconRenderer.selectedStyle(this@WeatherIconSettingsActivity) ==
                WeatherIconRenderer.STYLE_FILL) 1 else 0, false)
        }
        var firstStyleSelection = true
        styleSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (firstStyleSelection) {
                    firstStyleSelection = false
                    return
                }
                prefs.edit().putString(
                    WeatherIconRenderer.PREF_QWEATHER_STYLE,
                    if (position == 1) WeatherIconRenderer.STYLE_FILL else WeatherIconRenderer.STYLE_LINE
                ).apply()
                updatePreview()
                refreshWidgets()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        styleRow.addView(styleSpinner, LinearLayout.LayoutParams(-1, dp(44)))
        root.addView(styleRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedCard(dp(12), cardColor, strokeColor)
        }
        previewCard.addView(TextView(this).apply {
            text = "天气图标预览"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(5))
        })
        previewCard.addView(TextView(this).apply {
            text = "同一组天气条件在不同图标库中的表现。小雪、中雪、大雪会尽量使用不同图形。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(8))
        })
        preview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        previewCard.addView(preview)
        root.addView(previewCard)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(scroll)
        updateSelectionCards()
        updatePreview()
    }

    private fun createLibraryCard(
        title: String,
        subtitle: String,
        pack: String,
        dp: (Int) -> Int
    ): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                prefs.edit().putString(WeatherIconRenderer.PREF_ICON_PACK, pack).apply()
                updateSelectionCards()
                updatePreview()
                refreshWidgets()
            }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primary)
        })
        card.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(4), 0, dp(8))
        })
        card.addView(TextView(this).apply {
            text = "点击选择"
            textSize = 12f
            setTextColor(selectedStroke)
            gravity = Gravity.END
        })
        card.tag = pack
        return card
    }

    private fun roundedCard(radius: Int, fill: Int, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius.toFloat()
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
        }

    private fun updateSelectionCards() {
        val selected = WeatherIconRenderer.selectedPack(this)
        listOf(qweatherCard, weatherIconsCard).forEach { card ->
            val active = card.tag == selected
            card.background = roundedCard(
                (12 * resources.displayMetrics.density).toInt(),
                cardColor,
                if (active) selectedStroke else strokeColor
            )
            card.alpha = if (active) 1f else 0.86f
        }
        styleRow.visibility = if (selected == WeatherIconRenderer.PACK_QWEATHER) View.VISIBLE else View.GONE
    }

    private fun updatePreview() {
        if (!::preview.isInitialized) return
        preview.removeAllViews()
        val samples = listOf(
            0 to "晴", 1 to "少云", 3 to "阴", 61 to "小雨",
            71 to "小雪", 73 to "中雪", 75 to "大雪", 95 to "雷暴"
        )
        samples.chunked(4).forEach { group ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            group.forEach { (code, label) ->
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(0, (4 * resources.displayMetrics.density).toInt(), 0,
                        (5 * resources.displayMetrics.density).toInt())
                }
                cell.addView(TextView(this).apply {
                    text = WeatherIconRenderer.glyph(this@WeatherIconSettingsActivity, code)
                    typeface = WeatherIconRenderer.typeface(this@WeatherIconSettingsActivity)
                    textSize = 27f
                    setTextColor(primary)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                }, LinearLayout.LayoutParams(-1, (40 * resources.displayMetrics.density).toInt()))
                cell.addView(TextView(this).apply {
                    text = label
                    textSize = 11f
                    setTextColor(secondary)
                    gravity = Gravity.CENTER
                })
                row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            preview.addView(row)
        }
        updateSelectionCards()
    }

    private fun refreshWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, WeatherWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            sendBroadcast(
                Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setComponent(ComponentName(this, WeatherWidgetProvider::class.java))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }
    }
}
