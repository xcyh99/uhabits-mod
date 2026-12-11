package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.view.ContextThemeWrapper
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.widgets.BaseWidgetProvider
import org.isoron.uhabits.widgets.ComboWidgetTrace
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.FrequencyWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.MultiWidgetDisplayMode
import org.isoron.uhabits.widgets.StackWidgetType
import org.isoron.uhabits.widgets.ScoreWidgetProvider
import org.isoron.uhabits.widgets.StreakWidgetProvider
import org.isoron.uhabits.widgets.TargetWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider

class MultiHabitWidgetManagementActivity : AppCompatActivity() {
    private data class ProviderEntry(val title: String, val provider: Class<out BaseWidgetProvider>)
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
        ProviderEntry("历史记录组件", HistoryWidgetProvider::class.java),
        ProviderEntry("频率组件", FrequencyWidgetProvider::class.java),
        ProviderEntry("习惯强度组件", ScoreWidgetProvider::class.java),
        ProviderEntry("连续记录组件", StreakWidgetProvider::class.java),
        ProviderEntry("目标组件", TargetWidgetProvider::class.java),
        ProviderEntry("未打卡组件", UnmarkedStreakWidgetProvider::class.java)
    )
    private val expandedWidgetIds = mutableSetOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "桌面组合组件管理"
        render()
    }

    override fun onResume() {
        super.onResume()
        if (findViewById<LinearLayout>(ROOT_ID) != null) render()
    }

    private fun render() {
        val previousScrollY = (findViewById<View>(SCROLL_ID) as? ScrollView)?.scrollY ?: 0
        val app = application as HabitsApplication
        val widgetPreferences = app.component.widgetPreferences
        val habitList = app.component.habitList
        val manager = AppWidgetManager.getInstance(this)
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY

        val root = LinearLayout(this).apply {
            id = ROOT_ID
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "桌面组合组件"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(4), dp(2), dp(8))
        })
        root.addView(TextView(this).apply {
            text = "点击某个组合组件标题，展开查看其中的全部项目及显示模式。再次点击标题可收起。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(14))
        })

        val entries = mutableListOf<WidgetEntry>()
        providers.forEach { providerEntry ->
            manager.getAppWidgetIds(ComponentName(this, providerEntry.provider)).forEach { id ->
                val habitIds = widgetPreferences.getHabitIdsFromWidgetId(id)
                if (habitIds.size > 1) {
                    val names = mutableListOf<String>()
                    for (habitIndex in 0 until habitIds.size) {
                        val habitId = habitIds[habitIndex]
                        val habitName = habitList.getById(habitId)?.name
                        if (habitName != null) names.add(habitName)
                    }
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
                setTextColor(secondary)
                setPadding(dp(14), dp(18), dp(14), dp(18))
                background = cardBackground(dark, dp(12))
            })
        } else {
            entries.forEachIndexed { index, entry ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = cardBackground(dark, dp(12))
                }
                val isExpanded = entry.id in expandedWidgetIds
                val header = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (!expandedWidgetIds.add(entry.id)) expandedWidgetIds.remove(entry.id)
                        render()
                    }
                }
                header.addView(TextView(this).apply {
                    text = "${entry.title} · 组合组件 ${index + 1}"
                    textSize = 16f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(primary)
                    setPadding(0, dp(3), 0, dp(3))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                header.addView(TextView(this).apply {
                    text = if (isExpanded) "⌃" else "⌄"
                    textSize = 22f
                    setTextColor(secondary)
                })
                card.addView(header)
                card.addView(TextView(this).apply {
                    text = "包含习惯：${entry.habitNames.joinToString("、")}"
                    textSize = 12f
                    setTextColor(secondary)
                    setPadding(0, dp(5), 0, dp(2))
                })
                card.addView(TextView(this).apply {
                    text = "桌面尺寸：约 ${entry.minWidthDp} × ${entry.minHeightDp} dp  ·  模式：${modeSummaryLabel(entry.mode)}"
                    textSize = 11f
                    setTextColor(secondary)
                    setPadding(0, 0, 0, dp(3))
                })

                if (isExpanded) {
                    card.addView(TextView(this).apply {
                        text = "包含项目（${entry.habitNames.size}）"
                        textSize = 13f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(secondary)
                        setPadding(0, dp(12), 0, dp(5))
                    })
                    entry.habitNames.forEachIndexed { itemIndex, name ->
                        val item = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(10), dp(9), dp(8), dp(9))
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(if (dark) Color.rgb(36, 39, 45) else Color.rgb(246, 247, 249))
                                cornerRadius = dp(8).toFloat()
                            }
                        }
                        item.addView(TextView(this).apply {
                            text = "${itemIndex + 1}.  $name"
                            textSize = 14f
                            setTextColor(primary)
                        })
                        card.addView(item, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                    }
                    card.addView(TextView(this).apply {
                        text = "显示模式"
                        textSize = 13f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(secondary)
                        setPadding(0, dp(13), 0, dp(4))
                    })
                    val spinner = Spinner(this).apply {
                        adapter = ArrayAdapter(
                            this@MultiHabitWidgetManagementActivity,
                            android.R.layout.simple_spinner_dropdown_item,
                            listOf("层叠模式", "幻灯片模式", "手动点击切换模式")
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
                                refreshWidgetLayout(entry.id, entry.provider, selected)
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
                    if (entry.provider == CheckmarkWidgetProvider::class.java) {
                        card.addView(TextView(this).apply {
                            text = "未打卡卡片背景"
                            textSize = 13f
                            setTypeface(typeface, android.graphics.Typeface.BOLD)
                            setTextColor(secondary)
                            setPadding(0, dp(14), 0, dp(5))
                        })
                        val currentColor = widgetPreferences.getUnmarkedCardBackgroundColor(entry.id)
                        val defaultColor = StyledResources(ContextThemeWrapper(this, R.style.WidgetTheme)).getColor(R.attr.cardBgColor)
                        val colorButton = Button(this).apply {
                            text = "背景颜色：" + String.format("#%06X", 0xFFFFFF and (currentColor ?: defaultColor))
                            setOnClickListener {
                                ColorPickerDialog().apply {
                                    setInitialColor(currentColor ?: defaultColor)
                                    setDefaultColor(defaultColor)
                                    setDialogTitle("未打卡卡片背景颜色")
                                    setListener { picked ->
                                        widgetPreferences.setUnmarkedCardBackgroundColor(entry.id, picked.argb)
                                        ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "UnmarkedStyle SAVE color widgetId=${entry.id} color=${String.format("#%08X", picked.argb)} alpha=${widgetPreferences.getUnmarkedCardBackgroundAlpha(entry.id)}")
                                        refreshCheckmarkCollection(entry.id)
                                        render()
                                    }
                                }.show(supportFragmentManager, "unmarked-bg-${entry.id}")
                            }
                        }
                        card.addView(colorButton, LinearLayout.LayoutParams(-1, dp(48)))

                        val alphaLabel = TextView(this).apply {
                            text = "背景透明度：${widgetPreferences.getUnmarkedCardBackgroundAlpha(entry.id) * 100 / 255}%"
                            textSize = 13f
                            setTextColor(secondary)
                            setPadding(0, dp(8), 0, 0)
                        }
                        card.addView(alphaLabel)
                        val alphaSeekBar = android.widget.SeekBar(this).apply {
                            max = 255
                            progress = widgetPreferences.getUnmarkedCardBackgroundAlpha(entry.id)
                            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                                    alphaLabel.text = "背景透明度：${progress * 100 / 255}%"
                                    if (fromUser) {
                                        widgetPreferences.setUnmarkedCardBackgroundAlpha(entry.id, progress)
                                        ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "UnmarkedStyle SAVE alpha widgetId=${entry.id} alpha=$progress color=${widgetPreferences.getUnmarkedCardBackgroundColor(entry.id)?.let { String.format("#%08X", it) } ?: "default"}")

                                    }
                                }
                                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                                    refreshCheckmarkCollection(entry.id)
                                }
                            })
                        }
                        card.addView(alphaSeekBar)

                        val resetButton = Button(this).apply {
                            text = "恢复未打卡背景默认值"
                            setOnClickListener {
                                widgetPreferences.setUnmarkedCardBackgroundColor(entry.id, null)
                                widgetPreferences.setUnmarkedCardBackgroundAlpha(entry.id, 255)
                                ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "UnmarkedStyle RESET widgetId=${entry.id}")
                                refreshCheckmarkCollection(entry.id)
                                render()
                            }
                        }
                        card.addView(resetButton, LinearLayout.LayoutParams(-1, dp(46)))
                    }

                    if (entry.provider == HistoryWidgetProvider::class.java) {
                        card.addView(TextView(this).apply {
                            text = "历史记录卡片背景"
                            textSize = 13f
                            setTypeface(typeface, android.graphics.Typeface.BOLD)
                            setTextColor(secondary)
                            setPadding(0, dp(14), 0, dp(5))
                        })
                        val currentColor = widgetPreferences.getHistoryCardBackgroundColor(entry.id)
                        val defaultColor = StyledResources(ContextThemeWrapper(this, R.style.WidgetTheme)).getColor(R.attr.cardBgColor)
                        val colorButton = Button(this).apply {
                            text = "背景颜色：" + String.format("#%06X", 0xFFFFFF and (currentColor ?: defaultColor))
                            setOnClickListener {
                                ColorPickerDialog().apply {
                                    setInitialColor(currentColor ?: defaultColor)
                                    setDefaultColor(defaultColor)
                                    setDialogTitle("历史记录卡片背景颜色")
                                    setListener { picked ->
                                        widgetPreferences.setHistoryCardBackgroundColor(entry.id, picked.argb)
                                        ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "HistoryStyle SAVE color widgetId=${entry.id} color=${String.format("#%08X", picked.argb)} alpha=${widgetPreferences.getHistoryCardBackgroundAlpha(entry.id)}")
                                        refreshHistoryCollection(entry.id)
                                        render()
                                    }
                                }.show(supportFragmentManager, "history-bg-${entry.id}")
                            }
                        }
                        card.addView(colorButton, LinearLayout.LayoutParams(-1, dp(48)))

                        val alphaLabel = TextView(this).apply {
                            text = "背景透明度：${widgetPreferences.getHistoryCardBackgroundAlpha(entry.id) * 100 / 255}%"
                            textSize = 13f
                            setTextColor(secondary)
                            setPadding(0, dp(8), 0, 0)
                        }
                        card.addView(alphaLabel)
                        val alphaSeekBar = android.widget.SeekBar(this).apply {
                            max = 255
                            progress = widgetPreferences.getHistoryCardBackgroundAlpha(entry.id)
                            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                                    alphaLabel.text = "背景透明度：${progress * 100 / 255}%"
                                    if (fromUser) {
                                        widgetPreferences.setHistoryCardBackgroundAlpha(entry.id, progress)
                                        ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "HistoryStyle SAVE alpha widgetId=${entry.id} alpha=$progress")
                                    }
                                }
                                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                                    refreshHistoryCollection(entry.id)
                                }
                            })
                        }
                        card.addView(alphaSeekBar)

                        card.addView(Button(this).apply {
                            text = "恢复历史记录背景默认值"
                            setOnClickListener {
                                widgetPreferences.setHistoryCardBackgroundColor(entry.id, null)
                                widgetPreferences.setHistoryCardBackgroundAlpha(entry.id, 255)
                                ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "HistoryStyle RESET widgetId=${entry.id}")
                                refreshHistoryCollection(entry.id)
                                render()
                            }
                        }, LinearLayout.LayoutParams(-1, dp(46)))
                    }

                    card.addView(TextView(this).apply {
                        text = "桌面尺寸：约 ${entry.minWidthDp} × ${entry.minHeightDp} dp"
                        textSize = 11f
                        setTextColor(secondary)
                        setPadding(0, dp(7), 0, 0)
                    })
                }
                root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
            }
        }
        val checkmarkEntries = entries.filter { it.provider == CheckmarkWidgetProvider::class.java }
        if (checkmarkEntries.isNotEmpty()) {
            val bulkResetCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = cardBackground(dark, dp(12))
            }
            bulkResetCard.addView(TextView(this).apply {
                text = "打卡组件 · 批量操作"
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, 0, 0, dp(5))
            })
            bulkResetCard.addView(TextView(this).apply {
                text = "恢复所有打卡组合组件的未打卡卡片背景颜色和透明度；不影响历史记录组件及其他设置。"
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, 0, 0, dp(8))
            })
            bulkResetCard.addView(Button(this).apply {
                text = "全部恢复默认"
                setOnClickListener {
                    AlertDialog.Builder(this@MultiHabitWidgetManagementActivity)
                        .setTitle("全部恢复默认")
                        .setMessage("确定恢复所有打卡组合组件的未打卡卡片背景颜色和透明度吗？其他设置不会改变。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确定") { _, _ ->
                            checkmarkEntries.forEach { entry ->
                                widgetPreferences.setUnmarkedCardBackgroundColor(entry.id, null)
                                widgetPreferences.setUnmarkedCardBackgroundAlpha(entry.id, 255)
                                ComboWidgetTrace.log(
                                    this@MultiHabitWidgetManagementActivity,
                                    "UnmarkedStyle RESET_ALL widgetId=${entry.id}"
                                )
                                refreshCheckmarkCollection(entry.id)
                            }
                            Toast.makeText(
                                this@MultiHabitWidgetManagementActivity,
                                "所有组合组件的未打卡背景已恢复默认",
                                Toast.LENGTH_SHORT
                            ).show()
                            render()
                        }
                        .show()
                }
            }, LinearLayout.LayoutParams(-1, dp(48)))
            bulkResetCard.addView(Button(this).apply {
                text = "全部修改背景颜色和透明度"
                setOnClickListener {
                    showBulkBackgroundEditor(checkmarkEntries, isHistory = false)
                }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
            root.addView(bulkResetCard, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(4)
                bottomMargin = dp(9)
            })
        }

        val historyEntries = entries.filter { it.provider == HistoryWidgetProvider::class.java }
        if (historyEntries.isNotEmpty()) {
            val historyBulkResetCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = cardBackground(dark, dp(12))
            }
            historyBulkResetCard.addView(TextView(this).apply {
                text = "历史记录组件 · 批量操作"
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, 0, 0, dp(5))
            })
            historyBulkResetCard.addView(TextView(this).apply {
                text = "恢复所有历史记录组合组件的背景颜色和透明度；不影响打卡组件及其他设置。"
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, 0, 0, dp(8))
            })
            historyBulkResetCard.addView(Button(this).apply {
                text = "全部恢复默认"
                setOnClickListener {
                    AlertDialog.Builder(this@MultiHabitWidgetManagementActivity)
                        .setTitle("全部恢复默认")
                        .setMessage("确定恢复所有历史记录组合组件的背景颜色和透明度吗？打卡组件及其他设置不会改变。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确定") { _, _ ->
                            historyEntries.forEach { entry ->
                                widgetPreferences.setHistoryCardBackgroundColor(entry.id, null)
                                widgetPreferences.setHistoryCardBackgroundAlpha(entry.id, 255)
                                ComboWidgetTrace.log(this@MultiHabitWidgetManagementActivity, "HistoryStyle RESET_ALL widgetId=${entry.id}")
                                refreshHistoryCollection(entry.id)
                            }
                            Toast.makeText(
                                this@MultiHabitWidgetManagementActivity,
                                "所有历史记录组合组件背景已恢复默认",
                                Toast.LENGTH_SHORT
                            ).show()
                            render()
                        }
                        .show()
                }
            }, LinearLayout.LayoutParams(-1, dp(48)))
            historyBulkResetCard.addView(Button(this).apply {
                text = "全部修改背景颜色和透明度"
                setOnClickListener {
                    showBulkBackgroundEditor(historyEntries, isHistory = true)
                }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
            root.addView(historyBulkResetCard, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(4)
                bottomMargin = dp(9)
            })
        }

        val scrollView = ScrollView(this).apply {
            id = SCROLL_ID
            isFillViewport = true
            addView(root)
        }
        setContentView(scrollView)
        scrollView.post { scrollView.scrollTo(0, previousScrollY) }
    }

    /**
     * Applies one chosen background color and alpha to every widget in the
     * selected category. The settings are written only after both values are
     * confirmed, and each widget refreshes through its collection-only path.
     */
    private fun showBulkBackgroundEditor(entries: List<WidgetEntry>, isHistory: Boolean) {
        if (entries.isEmpty()) return
        val widgetPreferences = (application as HabitsApplication).component.widgetPreferences
        val defaultColor = StyledResources(
            ContextThemeWrapper(this, R.style.WidgetTheme)
        ).getColor(R.attr.cardBgColor)
        val firstId = entries.first().id
        val initialColor = if (isHistory) {
            widgetPreferences.getHistoryCardBackgroundColor(firstId) ?: defaultColor
        } else {
            widgetPreferences.getUnmarkedCardBackgroundColor(firstId) ?: defaultColor
        }
        val initialAlpha = if (isHistory) {
            widgetPreferences.getHistoryCardBackgroundAlpha(firstId)
        } else {
            widgetPreferences.getUnmarkedCardBackgroundAlpha(firstId)
        }
        val category = if (isHistory) "历史记录" else "打卡"
        val targetName = if (isHistory) "历史记录卡片" else "未打卡卡片"
        ColorPickerDialog().apply {
            setInitialColor(initialColor)
            setDefaultColor(defaultColor)
            setDialogTitle("批量设置${targetName}背景颜色")
            setListener { picked ->
                val density = resources.displayMetrics.density
                fun dp(value: Int) = (value * density + 0.5f).toInt()
                val panel = LinearLayout(this@MultiHabitWidgetManagementActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(24), dp(12), dp(24), dp(4))
                }
                val alphaLabel = TextView(this@MultiHabitWidgetManagementActivity).apply {
                    text = "背景透明度：${initialAlpha * 100 / 255}%"
                    textSize = 14f
                }
                val alphaSeekBar = android.widget.SeekBar(this@MultiHabitWidgetManagementActivity).apply {
                    max = 255
                    progress = initialAlpha
                    setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            seekBar: android.widget.SeekBar?,
                            progress: Int,
                            fromUser: Boolean
                        ) {
                            alphaLabel.text = "背景透明度：${progress * 100 / 255}%"
                        }
                        override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                        override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                    })
                }
                panel.addView(alphaLabel)
                panel.addView(alphaSeekBar)
                AlertDialog.Builder(this@MultiHabitWidgetManagementActivity)
                    .setTitle("批量设置${targetName}背景透明度")
                    .setMessage("所选颜色和透明度将应用到全部 ${entries.size} 个组合组件的${targetName}。")
                    .setView(panel)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("应用到全部") { _, _ ->
                        val alpha = alphaSeekBar.progress
                        entries.forEach { entry ->
                            if (isHistory) {
                                widgetPreferences.setHistoryCardBackgroundColor(entry.id, picked.argb)
                                widgetPreferences.setHistoryCardBackgroundAlpha(entry.id, alpha)
                                ComboWidgetTrace.log(
                                    this@MultiHabitWidgetManagementActivity,
                                    "HistoryStyle BULK_APPLY widgetId=${entry.id} color=${String.format("#%08X", picked.argb)} alpha=$alpha"
                                )
                                refreshHistoryCollection(entry.id)
                            } else {
                                widgetPreferences.setUnmarkedCardBackgroundColor(entry.id, picked.argb)
                                widgetPreferences.setUnmarkedCardBackgroundAlpha(entry.id, alpha)
                                ComboWidgetTrace.log(
                                    this@MultiHabitWidgetManagementActivity,
                                    "UnmarkedStyle BULK_APPLY widgetId=${entry.id} color=${String.format("#%08X", picked.argb)} alpha=$alpha"
                                )
                                refreshCheckmarkCollection(entry.id)
                            }
                        }
                        Toast.makeText(
                            this@MultiHabitWidgetManagementActivity,
                            "已统一修改全部${category}组合组件的背景颜色和透明度",
                            Toast.LENGTH_SHORT
                        ).show()
                        render()
                    }
                    .show()
            }
        }.show(supportFragmentManager, "bulk-bg-${if (isHistory) "history" else "checkmark"}")
    }

    /**
     * A display-mode change alters the outer widget layout, not just collection
     * data. Rebuild only the selected widget through its owning provider so the
     * launcher receives the new RemoteViews immediately. This is intentionally
     * limited to explicit mode changes; routine data refreshes keep the
     * non-rebinding path that avoids combo-widget flashing.
     */
    private fun refreshWidgetLayout(
        widgetId: Int,
        provider: Class<out BaseWidgetProvider>,
        mode: MultiWidgetDisplayMode
    ) {
        ComboWidgetTrace.log(
            this,
            "ComboMode REFRESH_REQUEST widgetId=$widgetId provider=${provider.simpleName} mode=$mode"
        )
        sendBroadcast(
            Intent(this, provider).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
            }
        )
    }

    /**
     * Refresh only the collection data for this combo widget. Rebuilding the
     * outer RemoteViews would rebind the adapter and can make the cards flash.
     */
    private fun refreshCheckmarkCollection(widgetId: Int) {
        val widgetPreferences = (application as HabitsApplication).component.widgetPreferences
        val mode = MultiWidgetDisplayMode.fromValue(widgetPreferences.getWidgetDisplayMode(widgetId))
        val adapterViewId = StackWidgetType.getCollectionAdapterViewId(mode, StackWidgetType.CHECKMARK)
        ComboWidgetTrace.log(this, "UnmarkedStyle NOTIFY widgetId=$widgetId mode=$mode adapterViewId=$adapterViewId color=${widgetPreferences.getUnmarkedCardBackgroundColor(widgetId)?.let { String.format("#%08X", it) } ?: "default"} alpha=${widgetPreferences.getUnmarkedCardBackgroundAlpha(widgetId)}")
        AppWidgetManager.getInstance(this).notifyAppWidgetViewDataChanged(widgetId, adapterViewId)
    }

    private fun refreshHistoryCollection(widgetId: Int) {
        val widgetPreferences = (application as HabitsApplication).component.widgetPreferences
        val mode = MultiWidgetDisplayMode.fromValue(widgetPreferences.getWidgetDisplayMode(widgetId))
        val adapterViewId = StackWidgetType.getCollectionAdapterViewId(mode, StackWidgetType.HISTORY)
        ComboWidgetTrace.log(this, "HistoryStyle NOTIFY widgetId=$widgetId mode=$mode adapterViewId=$adapterViewId color=${widgetPreferences.getHistoryCardBackgroundColor(widgetId)?.let { String.format("#%08X", it) } ?: "default"} alpha=${widgetPreferences.getHistoryCardBackgroundAlpha(widgetId)}")
        AppWidgetManager.getInstance(this).notifyAppWidgetViewDataChanged(widgetId, adapterViewId)
    }

    private fun modeLabel(mode: MultiWidgetDisplayMode): String = when (mode) {
        MultiWidgetDisplayMode.STACK -> "层叠模式"
        MultiWidgetDisplayMode.FLIPPER -> "幻灯片模式"
        MultiWidgetDisplayMode.MANUAL -> "手动点击切换模式"
    }

    private fun modeSummaryLabel(mode: MultiWidgetDisplayMode): String = when (mode) {
        MultiWidgetDisplayMode.STACK -> "层叠"
        MultiWidgetDisplayMode.FLIPPER -> "幻灯片"
        MultiWidgetDisplayMode.MANUAL -> "手动"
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
        private const val SCROLL_ID = 0x0B100002
    }
}
