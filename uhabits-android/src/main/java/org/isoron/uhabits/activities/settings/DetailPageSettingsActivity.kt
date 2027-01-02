package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.common.dialogs.SpecialDateMarkerColorSettings
import org.isoron.uhabits.utils.SpecialDateMarkerStore
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/** Unified settings page for the habit detail screen. */
class DetailPageSettingsActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("detail_habit_navigation", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val appComponent = (application as HabitsApplication).component
        val appPreferences = appComponent.preferences
        AndroidThemeSwitcher(this, appPreferences).apply()
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val surface = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val card = if (dark) Color.rgb(42, 45, 51) else Color.WHITE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(12))
            setBackgroundColor(surface)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "‹"
            textSize = 30f
            setTextColor(primary)
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(48)))
        header.addView(TextView(this).apply {
            text = "项目详情页设置"
            textSize = 19f
            setTextColor(primary)
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(header)

        fun divider() {
            root.addView(android.view.View(this).apply {
                setBackgroundColor(if (dark) Color.rgb(75, 78, 85) else Color.rgb(218, 221, 226))
            }, LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(8)
                bottomMargin = dp(6)
            })
        }
        fun sectionTitle(text: String) {
            root.addView(TextView(this).apply {
                this.text = text
                textSize = 14f
                setTextColor(if (dark) 0xFF80CBC4.toInt() else 0xFF00897B.toInt())
                setPadding(0, dp(2), 0, dp(4))
            })
        }
        fun settingSwitch(text: String, key: String, defaultValue: Boolean) {
            root.addView(Switch(this).apply {
                this.text = text
                textSize = 14f
                setTextColor(primary)
                isChecked = prefs.getBoolean(key, defaultValue)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                }
            }, LinearLayout.LayoutParams(-1, dp(40)))
        }

        divider()
        sectionTitle("历史日历")
        root.addView(TextView(this).apply {
            text = "日历最多显示行数"
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(3), 0, dp(2))
        })
        val currentMaxCalendarRows = prefs.getInt(KEY_MAX_CALENDAR_ROWS, 3).coerceIn(1, MAX_CALENDAR_ROWS)
        val calendarRowsLabel = TextView(this).apply {
            text = "${currentMaxCalendarRows} 行"
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.END
        }
        root.addView(calendarRowsLabel, LinearLayout.LayoutParams(-1, dp(24)))
        root.addView(SeekBar(this).apply {
            max = MAX_CALENDAR_ROWS - 1
            progress = currentMaxCalendarRows - 1
            contentDescription = "日历最多显示行数"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val rows = progress + 1
                    calendarRowsLabel.text = "${rows} 行"
                    prefs.edit().putInt(KEY_MAX_CALENDAR_ROWS, rows).apply()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }, LinearLayout.LayoutParams(-1, dp(42)))
        root.addView(TextView(this).apply {
            text = "默认最多显示 3 行，可调整为 1–58 行；日历标题位于9、10上方，其余各行每行10个位置均匀排列。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(1), 0, dp(6))
        })
        settingSwitch("自动隐藏空白行", KEY_AUTO_HIDE_EMPTY_CALENDAR_ROWS, false)
        settingSwitch("日历序号合并一排", KEY_COMPACT_SELECTOR_SINGLE_ROW, false)

        divider()
        sectionTitle("特殊日期角标")
        val habitId = intent.getLongExtra(EXTRA_HABIT_ID, -1L)
        val isNumericalHabit = habitId > 0L &&
            appComponent.habitList.getById(habitId)?.isNumerical == true
        if (habitId > 0L) {
            val current = SpecialDateMarkerStore.getUnifiedSettings(this, habitId)
            val markerModeGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
            val individualId = View.generateViewId()
            val unifiedId = View.generateViewId()
            markerModeGroup.addView(RadioButton(this).apply {
                id = individualId
                text = "单独角标颜色"
                textSize = 14f
                // Match the blue used by the "single setting" project-mode indicator.
                setTextColor(0xFF64B5F6.toInt())
                isChecked = !current.enabled
            }, LinearLayout.LayoutParams(-1, dp(40)))
            markerModeGroup.addView(RadioButton(this).apply {
                id = unifiedId
                text = "统一角标颜色"
                textSize = 14f
                // Match the gold used by the "unified setting" project-mode indicator.
                setTextColor(0xFFFFC247.toInt())
                isChecked = current.enabled
            }, LinearLayout.LayoutParams(-1, dp(40)))
            lateinit var unifiedColorButton: TextView
            markerModeGroup.setOnCheckedChangeListener { _, checkedId ->
                val enabled = checkedId == unifiedId
                SpecialDateMarkerStore.setUnifiedEnabled(this, habitId, enabled)
                unifiedColorButton.visibility = if (enabled) View.VISIBLE else View.GONE
                if (enabled) showUnifiedMarkerColorMenu(habitId)
                (application as HabitsApplication).component.widgetUpdater.updateWidgets()
            }
            root.addView(markerModeGroup)
            unifiedColorButton = TextView(this).apply {
                text = "设置统一角标颜色规则  ›"
                textSize = 14f
                setTextColor(primary)
                setPadding(dp(8), dp(8), 0, dp(8))
                isClickable = true
                isFocusable = true
                visibility = if (current.enabled) View.VISIBLE else View.GONE
                setOnClickListener { showUnifiedMarkerColorMenu(habitId) }
            }
            root.addView(unifiedColorButton, LinearLayout.LayoutParams(-1, dp(42)))
        } else {
            root.addView(TextView(this).apply {
                text = "当前项目未识别，无法设置角标颜色。"
                textSize = 12f
                setTextColor(secondary)
            })
        }


        divider()
        sectionTitle("标签栏")
        root.addView(TextView(this).apply {
            text = "未选中标签颜色透明度"
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(3), 0, dp(2))
        })
        val currentTransparency = prefs.getInt(KEY_UNSELECTED_TRANSPARENCY, 70).coerceIn(0, 100)
        val valueLabel = TextView(this).apply {
            text = "$currentTransparency%"
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.END
        }
        root.addView(valueLabel, LinearLayout.LayoutParams(-1, dp(20)))
        root.addView(SeekBar(this).apply {
            max = 100
            progress = currentTransparency
            contentDescription = "未选中标签颜色透明度"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    valueLabel.text = "$progress%"
                    prefs.edit().putInt(KEY_UNSELECTED_TRANSPARENCY, progress).apply()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }, LinearLayout.LayoutParams(-1, dp(38)))
        root.addView(TextView(this).apply {
            text = "100%：项目颜色完全透明，保留原底色；0%：项目颜色完全覆盖原底色。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(1), 0, dp(6))
        })

        root.addView(TextView(this).apply {
            text = "未选中卡片边框粗细"
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(6), 0, dp(2))
        })
        val currentBorderWidth = prefs.getInt(KEY_UNSELECTED_BORDER_WIDTH, 1).coerceIn(1, 6)
        val borderWidthLabel = TextView(this).apply {
            text = "$currentBorderWidth dp"
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.END
        }
        root.addView(borderWidthLabel, LinearLayout.LayoutParams(-1, dp(24)))
        root.addView(SeekBar(this).apply {
            max = 5
            progress = currentBorderWidth - 1
            contentDescription = "未选中卡片边框粗细"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val widthDp = progress + 1
                    borderWidthLabel.text = "$widthDp dp"
                    prefs.edit().putInt(KEY_UNSELECTED_BORDER_WIDTH, widthDp).apply()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }, LinearLayout.LayoutParams(-1, dp(42)))
        root.addView(TextView(this).apply {
            text = "只调整未选中标签的边框；选中标签保持原样。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(1), 0, dp(6))
        })


        divider()
        sectionTitle("标题显示")
        settingSwitch("隐藏大字标题", KEY_HIDE_PROJECT_TITLE, false)

        val hiddenTitleSpaceTitle = TextView(this).apply {
            text = "隐藏标题后的空间处理"
            textSize = 14f
            setTextColor(primary)
            setPadding(dp(6), dp(4), 0, dp(2))
        }
        root.addView(hiddenTitleSpaceTitle)
        val hiddenTitleSpaceGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val normalMoveId = View.generateViewId()
        val halfMoveId = View.generateViewId()
        val noMoveId = View.generateViewId()
        val hiddenTitleSpaceMode = prefs.getInt(KEY_HIDDEN_TITLE_SPACE_MODE, MODE_TITLE_SPACE_NORMAL)
            .coerceIn(MODE_TITLE_SPACE_NORMAL, MODE_TITLE_SPACE_NONE)
        hiddenTitleSpaceGroup.addView(RadioButton(this).apply {
            id = normalMoveId
            text = "正常上移"
            textSize = 14f
            setTextColor(primary)
            isChecked = hiddenTitleSpaceMode == MODE_TITLE_SPACE_NORMAL
        }, LinearLayout.LayoutParams(-1, dp(36)))
        hiddenTitleSpaceGroup.addView(RadioButton(this).apply {
            id = halfMoveId
            text = "空间上移一半"
            textSize = 14f
            setTextColor(primary)
            isChecked = hiddenTitleSpaceMode == MODE_TITLE_SPACE_HALF
        }, LinearLayout.LayoutParams(-1, dp(36)))
        hiddenTitleSpaceGroup.addView(RadioButton(this).apply {
            id = noMoveId
            text = "空间不上移"
            textSize = 14f
            setTextColor(primary)
            isChecked = hiddenTitleSpaceMode == MODE_TITLE_SPACE_NONE
        }, LinearLayout.LayoutParams(-1, dp(36)))
        hiddenTitleSpaceGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                halfMoveId -> MODE_TITLE_SPACE_HALF
                noMoveId -> MODE_TITLE_SPACE_NONE
                else -> MODE_TITLE_SPACE_NORMAL
            }
            prefs.edit().putInt(KEY_HIDDEN_TITLE_SPACE_MODE, mode).apply()
        }
        root.addView(hiddenTitleSpaceGroup)

        val refreshScopeTitle = TextView(this).apply {
            text = "标题点击刷新范围"
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(6), 0, dp(2))
        }
        root.addView(refreshScopeTitle)
        val refreshScopeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val calendarOnlyId = View.generateViewId()
        val allSectionsId = View.generateViewId()
        val noActionId = View.generateViewId()
        val refreshMode = if (prefs.contains(KEY_TITLE_REFRESH_MODE)) {
            prefs.getInt(KEY_TITLE_REFRESH_MODE, MODE_REFRESH_ALL)
        } else if (prefs.getBoolean(KEY_TITLE_REFRESH_ALL, true)) {
            MODE_REFRESH_ALL
        } else {
            MODE_REFRESH_CALENDAR
        }
        refreshScopeGroup.addView(RadioButton(this).apply {
            id = calendarOnlyId
            text = "仅刷新日历"
            textSize = 14f
            setTextColor(primary)
            isChecked = refreshMode == MODE_REFRESH_CALENDAR
        }, LinearLayout.LayoutParams(-1, dp(38)))
        refreshScopeGroup.addView(RadioButton(this).apply {
            id = allSectionsId
            text = "刷新全部栏目"
            textSize = 14f
            setTextColor(primary)
            isChecked = refreshMode == MODE_REFRESH_ALL
        }, LinearLayout.LayoutParams(-1, dp(38)))
        refreshScopeGroup.addView(RadioButton(this).apply {
            id = noActionId
            text = "不操作"
            textSize = 14f
            setTextColor(primary)
            isChecked = refreshMode == MODE_NO_ACTION
        }, LinearLayout.LayoutParams(-1, dp(38)))
        refreshScopeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                calendarOnlyId -> MODE_REFRESH_CALENDAR
                noActionId -> MODE_NO_ACTION
                else -> MODE_REFRESH_ALL
            }
            prefs.edit().putInt(KEY_TITLE_REFRESH_MODE, mode).apply()
        }
        root.addView(refreshScopeGroup)

        divider()
        sectionTitle("切换方式")
        settingSwitch("滑动到中间自动切换详情", KEY_AUTO_SWITCH, true)
        settingSwitch("点击标签切换详情", KEY_CLICK_SWITCH, true)
        settingSwitch("点击标签后自动居中", KEY_CLICK_AUTO_CENTER, true)

        divider()
        sectionTitle("顶部锁定范围")
        val selectedFreezeRows = prefs.getInt(KEY_HEADER_FREEZE_ROWS, 2).coerceIn(2, 3)
        val freezeRowsGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val twoRowsId = View.generateViewId()
        val threeRowsId = View.generateViewId()
        freezeRowsGroup.addView(RadioButton(this).apply {
            id = twoRowsId
            text = "锁定上两行"
            textSize = 14f
            setTextColor(primary)
            isChecked = selectedFreezeRows == 2
        }, LinearLayout.LayoutParams(-1, dp(42)))
        freezeRowsGroup.addView(RadioButton(this).apply {
            id = threeRowsId
            text = "锁定上三行"
            textSize = 14f
            setTextColor(primary)
            isChecked = selectedFreezeRows == 3
        }, LinearLayout.LayoutParams(-1, dp(42)))
        freezeRowsGroup.setOnCheckedChangeListener { _, checkedId ->
            val rows = if (checkedId == threeRowsId) 3 else 2
            prefs.edit().putInt(KEY_HEADER_FREEZE_ROWS, rows).apply()
        }
        root.addView(freezeRowsGroup)
        root.addView(TextView(this).apply {
            text = "锁定开关位于详情页第一行；这里选择固定前两行或前三行。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(1), 0, dp(6))
        })

        divider()
        sectionTitle("详情页板块管理")
        root.addView(TextView(this).apply {
            text = "管理板块显示与顺序  ›"
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { DetailPageSectionSettingsDialog.show(this@DetailPageSettingsActivity, habitId, isNumericalHabit) }
        }, LinearLayout.LayoutParams(-1, dp(44)))
        root.addView(TextView(this).apply {
            text = if (isNumericalHabit) "板块顺序和显示开关为总体设置；数值型项目不支持反向显示。" else "板块顺序和显示开关为总体设置；显示方式可统一设置，也可单独设置当前项目，未单独设置的项目继承总体规则。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(4))
        })

        setContentView(android.widget.ScrollView(this).apply {
            addView(root)
            isFillViewport = true
            setBackgroundColor(surface)
        })
    }

    private fun showUnifiedMarkerColorMenu(habitId: Long) {
        val current = SpecialDateMarkerStore.getUnifiedSettings(this, habitId)
        SpecialDateMarkerColorSettings.show(
            this,
            supportFragmentManager,
            intent.getIntExtra(EXTRA_HABIT_COLOR, android.graphics.Color.YELLOW),
            current.followJournalColor,
            current.color,
            projectUsesUnifiedColor = current.enabled,
            isUnifiedSettingsEntry = true
        ) { follows, selectedColor ->
            SpecialDateMarkerStore.setUnifiedColor(this, habitId, follows, selectedColor)
            (application as HabitsApplication).component.widgetUpdater.updateWidgets()
        }
    }

    companion object {
        const val EXTRA_HABIT_ID = "detail_settings_habit_id"
        const val EXTRA_HABIT_COLOR = "detail_settings_habit_color"
        private const val KEY_UNSELECTED_TRANSPARENCY = "unselected_color_transparency"
        private const val KEY_UNSELECTED_BORDER_WIDTH = "unselected_border_width_dp"
        private const val KEY_AUTO_SWITCH = "auto_switch_to_center"
        private const val KEY_CLICK_SWITCH = "click_to_switch"
        private const val KEY_CLICK_AUTO_CENTER = "click_auto_center"
        private const val KEY_HEADER_FREEZE_ROWS = "detail_header_freeze_rows"
        private const val KEY_MAX_CALENDAR_ROWS = "max_calendar_rows"
        private const val KEY_AUTO_HIDE_EMPTY_CALENDAR_ROWS = "auto_hide_empty_calendar_rows"
        private const val KEY_COMPACT_SELECTOR_SINGLE_ROW = "calendar_selector_compact_single_row"
        private const val MAX_CALENDAR_ROWS = 58
        private const val KEY_HIDE_PROJECT_TITLE = "hide_project_title"
        private const val KEY_HIDDEN_TITLE_SPACE_MODE = "hidden_title_space_mode"
        private const val MODE_TITLE_SPACE_NORMAL = 0
        private const val MODE_TITLE_SPACE_HALF = 1
        private const val MODE_TITLE_SPACE_NONE = 2
        private const val KEY_TITLE_REFRESH_ALL = "title_click_refresh_all"
        private const val KEY_TITLE_REFRESH_MODE = "title_click_refresh_mode"
        private const val MODE_REFRESH_CALENDAR = 0
        private const val MODE_REFRESH_ALL = 1
        private const val MODE_NO_ACTION = 2

    }
}
