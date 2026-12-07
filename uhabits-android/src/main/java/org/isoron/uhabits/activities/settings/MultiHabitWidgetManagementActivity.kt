package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.BaseWidgetProvider
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.FrequencyWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.MultiWidgetDisplayMode
import org.isoron.uhabits.widgets.ScoreWidgetProvider
import org.isoron.uhabits.widgets.StreakWidgetProvider
import org.isoron.uhabits.widgets.TargetWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider

class MultiHabitWidgetManagementActivity : AppCompatActivity() {
    private data class ProviderEntry(
        val title: String,
        val provider: Class<out BaseWidgetProvider>
    )
    private data class WidgetEntry(
        val id: Int,
        val provider: Class<out BaseWidgetProvider>,
        val title: String,
        val habitNames: List<String>,
        val mode: MultiWidgetDisplayMode,
        val minWidthDp: Int,
        val minHeightDp: Int
    )

    private val providers = listOf(
        ProviderEntry("打卡组件", CheckmarkWidgetProvider::class.java),
        ProviderEntry("频率组件", FrequencyWidgetProvider::class.java),
        ProviderEntry("习惯强度组件", ScoreWidgetProvider::class.java),
        ProviderEntry("历史记录组件", HistoryWidgetProvider::class.java),
        ProviderEntry("连续记录组件", StreakWidgetProvider::class.java),
        ProviderEntry("目标组件", TargetWidgetProvider::class.java),
        ProviderEntry("未打卡组件", UnmarkedStreakWidgetProvider::class.java)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let {
            AndroidThemeSwitcher(this, it).apply()
        }
        super.onCreate(savedInstanceState)
        title = "组合组件管理"
        render()
    }

    override fun onResume() {
        super.onResume()
        if (findViewById<LinearLayout>(ROOT_ID) != null) render()
    }

    private fun render() {
        val app = application as HabitsApplication
        val widgetPreferences = app.component.widgetPreferences
        val habitList = app.component.habitList
        val manager = AppWidgetManager.getInstance(this)
        val dark = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply {
            id = ROOT_ID
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "桌面上已添加的多习惯组合组件"
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            setPadding(0, dp(4), 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = "每个组件单独设置。修改后刷新桌面上的对应组件，不删除或重新添加。"
            textSize = 13f
            setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
            setPadding(0, 0, 0, dp(14))
        })

        val entries = mutableListOf<WidgetEntry>()
        providers.forEach { providerEntry ->
            manager.getAppWidgetIds(ComponentName(this, providerEntry.provider)).forEach { id ->
                val habitIds = widgetPreferences.getHabitIdsFromWidgetId(id)
                if (habitIds.size > 1) {
                    val names = habitIds.map { habitId ->
                        habitList.getById(habitId)?.name
                    }.filterNotNull()
                    entries.add(
                        WidgetEntry(
                            id, providerEntry.provider, providerEntry.title, names,
                            MultiWidgetDisplayMode.fromValue(widgetPreferences.getWidgetDisplayMode(id)),
                            manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                            manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        )
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            root.addView(TextView(this).apply {
                text = "目前没有检测到已添加的多习惯组合组件。\n\n先在桌面添加一个包含两个或更多习惯的组合组件，它就会出现在这里。"
                textSize = 15f
                setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                setPadding(dp(14), dp(18), dp(14), dp(18))
                background = cardBackground(dark, dp(12))
            })
        } else {
            entries.forEachIndexed { index, entry ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(13), dp(14), dp(13))
                    background = cardBackground(dark, dp(12))
                }
                card.addView(TextView(this).apply {
                    text = "${entry.title} · 组合组件 ${index + 1}"
                    textSize = 16f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(if (dark) Color.WHITE else Color.BLACK)
                })
                card.addView(TextView(this).apply {
                    text = if (entry.habitNames.isEmpty()) "包含的习惯暂不可读取"
                    else "包含习惯：\n" + entry.habitNames.joinToString("、")
                    textSize = 13f
                    setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                    setPadding(0, dp(7), 0, dp(8))
                })
                card.addView(TextView(this).apply {
                    text = "桌面占用尺寸：约 ${entry.minWidthDp} × ${entry.minHeightDp} dp（最小尺寸）"
                    textSize = 11f
                    setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                    setPadding(0, 0, 0, dp(3))
                })
                card.addView(TextView(this).apply {
                    text = "组件编号：${entry.id}"
                    textSize = 11f
                    setTextColor(Color.GRAY)
                })
                val spinner = Spinner(this).apply {
                    adapter = ArrayAdapter(
                        this@MultiHabitWidgetManagementActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        listOf("层叠模式", "单卡自动轮播", "纵向列表", "双列网格", "增强轮播模式")
                    )
                    setSelection(entry.mode.value, false)
                    var initialized = false
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, itemId: Long) {
                            if (!initialized) {
                                initialized = true
                                return
                            }
                            val selected = MultiWidgetDisplayMode.fromValue(position)
                            if (selected == entry.mode) return
                            widgetPreferences.setWidgetDisplayMode(entry.id, selected.value)
                            sendBroadcast(Intent(this@MultiHabitWidgetManagementActivity, entry.provider).apply {
                                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(entry.id))
                            })
                            Toast.makeText(
                                this@MultiHabitWidgetManagementActivity,
                                "已切换为${modeLabel(selected)}，正在刷新桌面组件",
                                Toast.LENGTH_SHORT
                            ).show()
                            render()
                        }
                    }
                }
                card.addView(spinner)
                if (entry.mode == MultiWidgetDisplayMode.ENHANCED_FLIPPER) {
                    val carouselPrefs = getSharedPreferences(
                        org.isoron.uhabits.widgets.CarouselControlReceiver.PREFS,
                        MODE_PRIVATE
                    )
                    fun refreshCarouselWidget() {
                        sendBroadcast(Intent(this@MultiHabitWidgetManagementActivity, entry.provider).apply {
                            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(entry.id))
                        })
                    }
                    val intervalRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(0, dp(8), 0, 0)
                    }
                    intervalRow.addView(TextView(this).apply {
                        text = "自动轮播间隔"
                        textSize = 13f
                        setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    val intervalValues = listOf(3, 5, 8, 10, 15, 30)
                    val intervalSpinner = Spinner(this).apply {
                        adapter = ArrayAdapter(
                            this@MultiHabitWidgetManagementActivity,
                            android.R.layout.simple_spinner_dropdown_item,
                            intervalValues.map { "${it} 秒" }
                        )
                        val saved = carouselPrefs.getInt(
                            org.isoron.uhabits.widgets.CarouselControlReceiver.intervalKey(entry.id), 5
                        )
                        setSelection(intervalValues.indexOf(saved).takeIf { it >= 0 } ?: 1, false)
                        var initialized = false
                        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, itemId: Long) {
                                if (!initialized) {
                                    initialized = true
                                    return
                                }
                                carouselPrefs.edit().putInt(
                                    org.isoron.uhabits.widgets.CarouselControlReceiver.intervalKey(entry.id),
                                    intervalValues[position]
                                ).apply()
                                refreshCarouselWidget()
                            }
                        }
                    }
                    intervalRow.addView(intervalSpinner, LinearLayout.LayoutParams(dp(112), -2))
                    card.addView(intervalRow)

                    val arrowsSwitch = android.widget.Switch(this).apply {
                        text = "显示左右翻页箭头"
                        textSize = 13f
                        setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                        isChecked = carouselPrefs.getBoolean(
                            org.isoron.uhabits.widgets.CarouselControlReceiver.arrowsKey(entry.id), true
                        )
                        setOnCheckedChangeListener { _, checked ->
                            carouselPrefs.edit().putBoolean(
                                org.isoron.uhabits.widgets.CarouselControlReceiver.arrowsKey(entry.id), checked
                            ).apply()
                            refreshCarouselWidget()
                        }
                    }
                    card.addView(arrowsSwitch)
                    val navigationSwitch = android.widget.Switch(this).apply {
                        text = "导航栏独立占用一行（关闭则叠加）"
                        textSize = 13f
                        setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                        isChecked = carouselPrefs.getBoolean(
                            org.isoron.uhabits.widgets.CarouselControlReceiver.separateNavigationKey(entry.id), true
                        )
                        setOnCheckedChangeListener { _, checked ->
                            carouselPrefs.edit().putBoolean(
                                org.isoron.uhabits.widgets.CarouselControlReceiver.separateNavigationKey(entry.id), checked
                            ).apply()
                            refreshCarouselWidget()
                        }
                    }
                    card.addView(navigationSwitch)
                }
                root.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = dp(10)
                })
            }
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun modeLabel(mode: MultiWidgetDisplayMode): String = when (mode) {
        MultiWidgetDisplayMode.STACK -> "层叠模式"
        MultiWidgetDisplayMode.FLIPPER -> "单卡自动轮播"
        MultiWidgetDisplayMode.LIST -> "纵向列表"
        MultiWidgetDisplayMode.GRID -> "双列网格"
        MultiWidgetDisplayMode.ENHANCED_FLIPPER -> "增强轮播模式"
    }

    private fun cardBackground(dark: Boolean, radius: Int) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
            cornerRadius = radius.toFloat()
            setStroke(
                resources.displayMetrics.density.toInt().coerceAtLeast(1),
                if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238)
            )
        }

    companion object {
        private const val ROOT_ID = 0x0B100001
    }
}
