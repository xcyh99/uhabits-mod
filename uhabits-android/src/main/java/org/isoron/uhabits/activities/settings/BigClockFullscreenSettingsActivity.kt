package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog

/** Independent appearance controls for the two main rows in fullscreen mode. */
class BigClockFullscreenSettingsActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(BigClockActivity.PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "全屏设置"
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val surface = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(surface)
        }
        root.addView(TextView(this).apply {
            text = "全屏数字显示"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(6), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "第一行、第二行和底部第三行都可选择显示哪一段，并分别设置字号、颜色。前两行字号可同步；字号按设定值显示，不自动缩小。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(14))
        })

        root.addView(CheckBox(this).apply {
            text = "第一行、第二行字号同步"
            textSize = 14f
            setTextColor(primary)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_SYNC_SIZE, false)
            setOnCheckedChangeListener { _, checked ->
                val edit = state.edit().putBoolean(BigClockFullscreenActivity.KEY_SYNC_SIZE, checked)
                if (checked) edit.putInt(
                    BigClockFullscreenActivity.KEY_SECOND_SIZE,
                    state.getInt(BigClockFullscreenActivity.KEY_FIRST_SIZE, 220)
                )
                edit.apply()
                recreate()
            }
        })

        val fontSeekBars = mutableMapOf<String, SeekBar>()
        val fontLabels = mutableMapOf<String, TextView>()
        fun addFontControl(title: String, sizeKey: String, otherSizeKey: String) {
            root.addView(TextView(this).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, dp(10), 0, dp(4))
            })
            val sizeLabel = TextView(this).apply {
                textSize = 14f
                setTextColor(secondary)
            }
            val seek = SeekBar(this).apply {
                max = 760
                progress = (state.getInt(sizeKey, 220).coerceIn(40, 800) - 40)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val sp = progress + 40
                        val edit = state.edit().putInt(sizeKey, sp)
                        if (state.getBoolean(BigClockFullscreenActivity.KEY_SYNC_SIZE, false)) {
                            edit.putInt(otherSizeKey, sp)
                            fontLabels[otherSizeKey]?.text = "字体大小：${sp} sp"
                            fontSeekBars[otherSizeKey]?.let { otherSeek ->
                                if (otherSeek.progress != progress) otherSeek.progress = progress
                            }
                        }
                        edit.apply()
                        sizeLabel.text = "字体大小：${sp} sp"
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            fontSeekBars[sizeKey] = seek
            fontLabels[sizeKey] = sizeLabel
            sizeLabel.text = "字体大小：${seek.progress + 40} sp"
            root.addView(sizeLabel)
            root.addView(seek, LinearLayout.LayoutParams(-1, dp(44)))
        }

        fun addVerticalControl(title: String, offsetKey: String) {
            root.addView(TextView(this).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, dp(10), 0, dp(4))
            })
            val valueLabel = TextView(this).apply { textSize = 14f; setTextColor(secondary) }
            val seek = SeekBar(this).apply {
                max = 400
                progress = state.getInt(offsetKey, 0).coerceIn(-200, 200) + 200
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val offset = progress - 200
                        valueLabel.text = "垂直位置：${offset} dp（负数上移，正数下移）"
                        state.edit().putInt(offsetKey, offset).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            valueLabel.text = "垂直位置：${seek.progress - 200} dp（负数上移，正数下移）"
            root.addView(valueLabel)
            root.addView(seek, LinearLayout.LayoutParams(-1, dp(44)))
        }

        fun addSegmentControl(title: String, segmentKey: String, defaultSegment: Int) {
            root.addView(TextView(this).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, dp(12), 0, dp(4))
            })
            val choices = listOf("第一段", "第二段", "第三段")
            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(this@BigClockFullscreenSettingsActivity,
                    android.R.layout.simple_spinner_item, choices).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                setSelection(state.getInt(segmentKey, defaultSegment).coerceIn(0, 2))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(segmentKey, position).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }
            root.addView(spinner, LinearLayout.LayoutParams(-1, dp(48)))
        }

        fun addDisplayModeControl(title: String, modeKey: String) {
            root.addView(TextView(this).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, dp(12), 0, dp(4))
            })
            val choices = listOf("原始尺寸", "拉伸铺满", "完全适应", "居中剪裁")
            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(this@BigClockFullscreenSettingsActivity,
                    android.R.layout.simple_spinner_item, choices).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                setSelection(state.getInt(modeKey, 0).coerceIn(0, 3))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(modeKey, position).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }
            root.addView(spinner, LinearLayout.LayoutParams(-1, dp(48)))
        }

        fun addColorControl(title: String, colorKey: String) {
            val defaultColor = 0xFFBDBDBD.toInt()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = GradientDrawable().apply {
                    setColor(if (dark) 0xFF303238.toInt() else Color.WHITE)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), if (dark) 0xFF50545C.toInt() else 0xFFD8DADF.toInt())
                }
            }
            val name = TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(primary)
            }
            val code = TextView(this).apply {
                textSize = 12f
                setTextColor(secondary)
                gravity = Gravity.CENTER_VERTICAL
            }
            val swatch = android.view.View(this)
            fun update(color: Int) {
                code.text = String.format("#%06X", 0xFFFFFF and color)
                swatch.background = GradientDrawable().apply {
                    setColor(color)
                    cornerRadius = dp(5).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
            }
            update(state.getInt(colorKey, defaultColor))
            row.addView(name, LinearLayout.LayoutParams(0, dp(40), 1f))
            row.addView(code, LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(10) })
            row.addView(swatch, LinearLayout.LayoutParams(dp(28), dp(28)))
            row.setOnClickListener {
                val tag = "fullscreen_color_$colorKey"
                if (supportFragmentManager.isStateSaved) return@setOnClickListener
                if (supportFragmentManager.fragments.any { it is ColorPickerDialog && it.dialog?.isShowing == true }) return@setOnClickListener
                if (supportFragmentManager.findFragmentByTag(tag) != null) return@setOnClickListener
                ColorPickerDialog().apply {
                    setInitialColor(state.getInt(colorKey, defaultColor))
                    setDialogTitle("$title 颜色")
                    setListener { picked ->
                        state.edit().putInt(colorKey, picked.argb).apply()
                        update(picked.argb)
                    }
                }.showNow(supportFragmentManager, tag)
            }
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }

        addSegmentControl("第一行显示内容", BigClockFullscreenActivity.KEY_FIRST_SEGMENT, 0)
        addDisplayModeControl("第一行显示方式", BigClockFullscreenActivity.KEY_FIRST_DISPLAY_MODE)
        addFontControl("第一行字体大小", BigClockFullscreenActivity.KEY_FIRST_SIZE, BigClockFullscreenActivity.KEY_SECOND_SIZE)
        addVerticalControl("第一行垂直位置", BigClockFullscreenActivity.KEY_FIRST_OFFSET)
        addColorControl("第一行字体颜色", BigClockFullscreenActivity.KEY_FIRST_COLOR)
        addSegmentControl("第二行显示内容", BigClockFullscreenActivity.KEY_SECOND_SEGMENT, 1)
        addDisplayModeControl("第二行显示方式", BigClockFullscreenActivity.KEY_SECOND_DISPLAY_MODE)
        addFontControl("第二行字体大小", BigClockFullscreenActivity.KEY_SECOND_SIZE, BigClockFullscreenActivity.KEY_FIRST_SIZE)
        addVerticalControl("第二行垂直位置", BigClockFullscreenActivity.KEY_SECOND_OFFSET)
        addColorControl("第二行字体颜色", BigClockFullscreenActivity.KEY_SECOND_COLOR)
        addSegmentControl("底部第三行显示内容", BigClockFullscreenActivity.KEY_THIRD_SEGMENT, 2)
        addDisplayModeControl("底部第三行显示方式", BigClockFullscreenActivity.KEY_THIRD_DISPLAY_MODE)
        root.addView(TextView(this).apply {
            text = "第三行字体大小（10–100 sp）"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(12), 0, dp(4))
        })
        val thirdSizeLabel = TextView(this).apply { textSize = 14f; setTextColor(secondary) }
        val thirdSizeSeek = SeekBar(this).apply {
            max = 90
            progress = state.getInt(BigClockFullscreenActivity.KEY_THIRD_SIZE, 17).coerceIn(10, 100) - 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val size = progress + 10
                    thirdSizeLabel.text = "字体大小：${size} sp"
                    state.edit().putInt(BigClockFullscreenActivity.KEY_THIRD_SIZE, size).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        thirdSizeLabel.text = "字体大小：${thirdSizeSeek.progress + 10} sp"
        root.addView(thirdSizeLabel)
        root.addView(thirdSizeSeek, LinearLayout.LayoutParams(-1, dp(44)))
        addColorControl("第三行字体颜色", BigClockFullscreenActivity.KEY_THIRD_COLOR)

        root.addView(Button(this).apply {
            text = "恢复默认字号和颜色"
            isAllCaps = false
            setOnClickListener {
                state.edit()
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_SYNC_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SEGMENT)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SEGMENT)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SEGMENT)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_DISPLAY_MODE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_DISPLAY_MODE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_DISPLAY_MODE)
                    .apply()
                recreate()
            }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(18) })
        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }
}
