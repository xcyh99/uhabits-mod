package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
            setPadding(dp(12), dp(6), dp(12), dp(12))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        fun sectionDivider() {
            root.addView(View(this).apply {
                setBackgroundColor(if (dark) 0x55444444 else 0x22333333)
            }, LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(5)
                bottomMargin = dp(3)
            })
        }
        root.addView(TextView(this).apply {
            text = "大字钟组件参数"
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(8), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "这里只调整桌面大字钟组件的外观，不影响大字钟详细页面。修改后自动应用到已添加的组件。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = "点击区域动作"
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(2), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "数字区域和最下面的说明文字区域分别设置，所有桌面大字钟组件统一生效。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })
        val displayActions = arrayOf("不执行操作", "大字钟详情页", "全屏时钟")
        fun displayActionLabel(action: Int) = displayActions[action.coerceIn(0, 2)]
        fun addDisplayActionRow(label: String, key: String, defaultAction: Int) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(2), 0, dp(2)) }
            row.addView(TextView(this).apply { text = label; textSize = 14f; setTextColor(primary) }, LinearLayout.LayoutParams(0, dp(42), 1f))
            val actionButton = Button(this).apply {
                text = displayActionLabel(state.getInt(key, defaultAction))
                textSize = 12f; isAllCaps = false; minHeight = dp(32)
                setOnClickListener {
                    val selected = state.getInt(key, defaultAction).coerceIn(0, 2)
                    AlertDialog.Builder(this@BigClockWidgetSettingsActivity)
                        .setTitle("${label}点击动作")
                        .setSingleChoiceItems(displayActions, selected) { dialog, which ->
                            state.edit().putInt(key, which).apply()
                            text = displayActionLabel(which)
                            BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
                            dialog.dismiss()
                        }.setNegativeButton("取消", null).show()
                }
            }
            row.addView(actionButton, LinearLayout.LayoutParams(dp(150), dp(42)))
            root.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        addDisplayActionRow("数字显示区域", BigClockWidgetProvider.KEY_DISPLAY_NUMBER_ACTION, BigClockWidgetProvider.DISPLAY_ACTION_DETAIL)
        addDisplayActionRow("最下面说明文字", BigClockWidgetProvider.KEY_DISPLAY_LABEL_ACTION, BigClockWidgetProvider.DISPLAY_ACTION_FULLSCREEN)
        root.addView(View(this).apply {
            setBackgroundColor(if (dark) 0x33444444 else 0x22333333)
        }, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(8)
            bottomMargin = dp(10)
        })
        sectionDivider()
        root.addView(TextView(this).apply {
            text = "显示联动"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(4), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "联动：所有大字钟同步显示同一模式和组别。不联动：每个大字钟分别记住自己的显示选择。切换模式不会清除各组件原有选择。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })
        val linkModeGroup = android.widget.RadioGroup(this).apply {
            orientation = android.widget.RadioGroup.HORIZONTAL
        }
        val linkedOption = android.widget.RadioButton(this).apply {
            id = android.view.View.generateViewId()
            text = "联动"
            setTextColor(primary)
        }
        val independentOption = android.widget.RadioButton(this).apply {
            id = android.view.View.generateViewId()
            text = "不联动"
            setTextColor(primary)
        }
        linkModeGroup.addView(linkedOption)
        linkModeGroup.addView(independentOption)
        linkedOption.isChecked = state.getBoolean("display_linked", true)
        independentOption.isChecked = !linkedOption.isChecked
        linkModeGroup.setOnCheckedChangeListener { _, checkedId ->
            val linked = checkedId == linkedOption.id
            state.edit().putBoolean("display_linked", linked).apply()
            BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
        }
        root.addView(linkModeGroup, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })
        sectionDivider()
        root.addView(TextView(this).apply {
            text = "选中边框颜色"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(8), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "只改变当前选中框的边框颜色；未选中的框保持透明。六个颜色分别保存。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })
        val borderSettings = listOf(
            Triple("时", "selection_border_clock", Color.WHITE),
            Triple("正", "selection_border_up", 0xFF4CAF50.toInt()),
            Triple("倒", "selection_border_down", 0xFFF44336.toInt()),
            Triple("1", "selection_border_group_1", Color.WHITE),
            Triple("2", "selection_border_group_2", 0xFF4CAF50.toInt()),
            Triple("3", "selection_border_group_3", 0xFFF44336.toInt())
        )
        val colorResetters = mutableListOf<() -> Unit>()
        borderSettings.forEach { (name, key, defaultColor) ->
            fun colorCode(color: Int) = String.format("#%06X", 0xFFFFFF and color)
            val currentColor = state.getInt(key, defaultColor)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                background = android.util.TypedValue().let {
                    theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
                    getDrawable(it.resourceId)
                }
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }
            val nameView = TextView(this).apply {
                text = name
                textSize = 13f
                setTextColor(primary)
            }
            val codeView = TextView(this).apply {
                text = colorCode(currentColor)
                textSize = 13f
                setTextColor(secondary)
                gravity = Gravity.CENTER_VERTICAL
            }
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(currentColor)
                    cornerRadius = dp(4).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
            }
            row.addView(nameView, LinearLayout.LayoutParams(0, dp(38), 1f))
            row.addView(codeView, LinearLayout.LayoutParams(-2, dp(38)).apply {
                marginEnd = dp(10)
            })
            row.addView(swatch, LinearLayout.LayoutParams(dp(26), dp(26)))
            colorResetters.add {
                codeView.text = colorCode(defaultColor)
                swatch.background = GradientDrawable().apply {
                    setColor(defaultColor)
                    cornerRadius = dp(4).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
            }
            row.setOnClickListener {
                val dialogTag = "big_clock_border_$key"
                if (supportFragmentManager.isStateSaved) return@setOnClickListener
                // Only one ColorPickerDialog may exist at a time, regardless of row/tag.
                if (supportFragmentManager.fragments.any {
                    it is ColorPickerDialog && it.dialog?.isShowing == true
                }) return@setOnClickListener
                if (supportFragmentManager.findFragmentByTag(dialogTag) != null) return@setOnClickListener
                ColorPickerDialog().apply {
                    setInitialColor(state.getInt(key, defaultColor))
                    setDialogTitle("$name 选中边框颜色")
                    setListener { picked ->
                        state.edit().putInt(key, picked.argb).apply()
                        codeView.text = colorCode(picked.argb)
                        swatch.background = GradientDrawable().apply {
                            setColor(picked.argb)
                            cornerRadius = dp(4).toFloat()
                            setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                        }
                        BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
                    }
                }.showNow(supportFragmentManager, dialogTag)
            }
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }
        sectionDivider()
        root.addView(TextView(this).apply {
            text = "选中边框宽度"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(6), 0, dp(2))
        })
        val borderWidthLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
        }
        val borderWidthSeek = SeekBar(this).apply {
            max = 6
            val width = state.getFloat("selection_border_width_dp", 2f).coerceIn(1f, 4f)
            progress = ((width - 1f) * 2f + 0.5f).toInt()
        }
        fun updateBorderWidthLabel() {
            val width = 1f + borderWidthSeek.progress * 0.5f
            borderWidthLabel.text = "边框宽度：${String.format("%.1f", width)} dp"
        }
        updateBorderWidthLabel()
        borderWidthSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateBorderWidthLabel()
                if (fromUser) {
                    state.edit().putFloat("selection_border_width_dp", 1f + progress * 0.5f).apply()
                    BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
                }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        root.addView(borderWidthLabel)
        root.addView(borderWidthSeek, LinearLayout.LayoutParams(-1, -2))
        root.addView(TextView(this).apply {
            text = "六个选中按钮共用此宽度；未选中的按钮仍不显示边框。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(2), 0, dp(4))
        })
        root.addView(Button(this).apply {
            text = "恢复默认（六种颜色＋边框宽度）"
            setOnClickListener {
                val edit = state.edit()
                borderSettings.forEach { (_, key, _) -> edit.remove(key) }
                edit.remove("selection_border_width_dp")
                edit.apply()
                colorResetters.forEach { it() }
                borderWidthSeek.progress = 2
                updateBorderWidthLabel()
                BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(10) })

        // Nine independent text-color templates for the desktop widget only.
        sectionDivider()
        root.addView(TextView(this).apply {
            text = "九组时间文字颜色"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(8), 0, dp(2))
        })
        root.addView(TextView(this).apply {
            text = "分别设置时钟、正计时、倒计时的三组数字颜色。每组在所有桌面大字钟组件中统一生效；默认均为白色，不影响大字钟详情页。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })
        val groupTextColors = listOf(
            Triple("时钟 · 第1组", "widget_text_color_clock_1", Color.WHITE),
            Triple("时钟 · 第2组", "widget_text_color_clock_2", Color.WHITE),
            Triple("时钟 · 第3组", "widget_text_color_clock_3", Color.WHITE),
            Triple("正计时 · 第1组", "widget_text_color_up_1", Color.WHITE),
            Triple("正计时 · 第2组", "widget_text_color_up_2", Color.WHITE),
            Triple("正计时 · 第3组", "widget_text_color_up_3", Color.WHITE),
            Triple("倒计时 · 第1组", "widget_text_color_down_1", Color.WHITE),
            Triple("倒计时 · 第2组", "widget_text_color_down_2", Color.WHITE),
            Triple("倒计时 · 第3组", "widget_text_color_down_3", Color.WHITE)
        )
        val groupColorResetters = mutableListOf<() -> Unit>()
        fun colorCode(color: Int) = String.format("#%06X", 0xFFFFFF and color)
        groupTextColors.forEach { (name, key, defaultColor) ->
            val selectedColor = state.getInt(key, defaultColor)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = android.util.TypedValue().let {
                    theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
                    getDrawable(it.resourceId)
                }
            }
            val nameView = TextView(this).apply {
                text = name
                textSize = 14f
                setTextColor(primary)
            }
            val codeView = TextView(this).apply {
                text = colorCode(selectedColor)
                textSize = 12f
                setTextColor(secondary)
                gravity = Gravity.CENTER_VERTICAL
            }
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(selectedColor)
                    cornerRadius = dp(4).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
            }
            row.addView(nameView, LinearLayout.LayoutParams(0, dp(38), 1f))
            row.addView(codeView, LinearLayout.LayoutParams(-2, dp(38)).apply {
                marginEnd = dp(10)
            })
            row.addView(swatch, LinearLayout.LayoutParams(dp(26), dp(26)))
            groupColorResetters.add {
                codeView.text = colorCode(defaultColor)
                swatch.background = GradientDrawable().apply {
                    setColor(defaultColor)
                    cornerRadius = dp(4).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
            }
            row.setOnClickListener {
                val dialogTag = "big_clock_widget_text_$key"
                if (supportFragmentManager.isStateSaved) return@setOnClickListener
                if (supportFragmentManager.fragments.any {
                    it is ColorPickerDialog && it.dialog?.isShowing == true
                }) return@setOnClickListener
                if (supportFragmentManager.findFragmentByTag(dialogTag) != null) return@setOnClickListener
                ColorPickerDialog().apply {
                    setInitialColor(state.getInt(key, defaultColor))
                    setDialogTitle("$name 文字颜色")
                    setListener { picked ->
                        state.edit().putInt(key, picked.argb).apply()
                        codeView.text = colorCode(picked.argb)
                        swatch.background = GradientDrawable().apply {
                            setColor(picked.argb)
                            cornerRadius = dp(4).toFloat()
                            setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                        }
                        BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
                    }
                }.showNow(supportFragmentManager, dialogTag)
            }
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(1) })
        }
        root.addView(Button(this).apply {
            text = "九组文字颜色全部恢复白色"
            setOnClickListener {
                val edit = state.edit()
                groupTextColors.forEach { (_, key, _) -> edit.remove(key) }
                edit.apply()
                groupColorResetters.forEach { it() }
                BigClockWidgetProvider.updateAll(this@BigClockWidgetSettingsActivity)
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5); bottomMargin = dp(8) })

        sectionDivider()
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

        sectionDivider()
        root.addView(TextView(this).apply {
            text = "背景透明度"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(10), 0, dp(2))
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
