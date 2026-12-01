package org.isoron.uhabits.weather

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/** Settings that affect only opening and displaying the weather detail page. */
class WeatherPageSettingsActivity : AppCompatActivity() {
    companion object {
        const val PREF_AUTO_UPDATE_ON_OPEN = "weather_detail_auto_update_on_open"
        const val PREF_CITY_AUTO_PACK = "weather_detail_city_auto_pack"
        const val PREF_SUBCARD_COLOR = "weather_detail_subcard_color"
        const val PREF_SUBCARD_ALPHA = "weather_detail_subcard_alpha"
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
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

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
            text = "副卡片外观"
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
                val picker = LinearLayout(this@WeatherPageSettingsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(8), dp(20), dp(8))
                }
                val channels = intArrayOf(Color.red(initial), Color.green(initial), Color.blue(initial))
                val channelNames = listOf("红色", "绿色", "蓝色")
                val bars = mutableListOf<SeekBar>()
                val preview = TextView(this@WeatherPageSettingsActivity).apply {
                    text = "颜色预览"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(if (dark) Color.WHITE else Color.rgb(35, 43, 54))
                }
                picker.addView(preview, LinearLayout.LayoutParams(-1, dp(42)).apply {
                    bottomMargin = dp(8)
                })
                fun selectedColor(): Int = Color.rgb(
                    bars.getOrNull(0)?.progress ?: channels[0],
                    bars.getOrNull(1)?.progress ?: channels[1],
                    bars.getOrNull(2)?.progress ?: channels[2]
                )
                fun updatePickerPreview() {
                    preview.background = GradientDrawable().apply {
                        setColor(selectedColor())
                        cornerRadius = dp(8).toFloat()
                    }
                }
                channelNames.forEachIndexed { index, name ->
                    picker.addView(TextView(this@WeatherPageSettingsActivity).apply {
                        text = name
                        textSize = 12f
                        setTextColor(primary)
                    })
                    val seek = SeekBar(this@WeatherPageSettingsActivity).apply {
                        max = 255
                        progress = channels[index]
                        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                            override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                                updatePickerPreview()
                            }
                            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                        })
                    }
                    bars.add(seek)
                    picker.addView(seek, LinearLayout.LayoutParams(-1, dp(34)))
                }
                updatePickerPreview()
                android.app.AlertDialog.Builder(
                    this@WeatherPageSettingsActivity,
                    if (dark) R.style.DarkDialogWithTitle else R.style.DialogWithTitle
                ).setTitle("选择副卡片背景颜色")
                    .setView(picker)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确定") { _, _ ->
                        prefs.edit().putInt(PREF_SUBCARD_COLOR, selectedColor()).apply()
                        val alpha = prefs.getInt(PREF_SUBCARD_ALPHA, DEFAULT_SUBCARD_ALPHA).coerceIn(0, 100)
                        colorPreview.background = GradientDrawable().apply {
                            setColor(Color.argb(alpha * 255 / 100, Color.red(selectedColor()),
                                Color.green(selectedColor()), Color.blue(selectedColor())))
                            cornerRadius = dp(8).toFloat()
                            setStroke(dp(1), if (dark) Color.rgb(100, 110, 125) else Color.rgb(205, 212, 220))
                        }
                    }.show()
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
            contentDescription = "副卡片背景透明度"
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
            text = "颜色可自定义调整；透明度单独控制，只影响天气详情页的副卡片背景，不改变主卡片和桌面天气组件。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(3), 0, 0)
        })
        root.addView(subcardAppearance, LinearLayout.LayoutParams(-1, -2).apply {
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
        cityCard.addView(TextView(this).apply {
            text = "常用城市管理"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(6))
        })
        WeatherCityStore.cities(this).forEach { city ->
            val cityRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            cityRow.addView(TextView(this).apply {
                text = city.name
                textSize = 14f
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, dp(42), 1f))
            cityRow.addView(TextView(this).apply {
                text = "删除"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (dark) Color.rgb(255, 160, 160) else Color.rgb(180, 40, 40))
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener {
                    val dialog = android.app.AlertDialog.Builder(
                        this@WeatherPageSettingsActivity,
                        if (dark) R.style.DarkDialogWithTitle else R.style.DialogWithTitle
                    ).setTitle("删除常用城市")
                        .setMessage("确定删除「${city.name}」吗？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ ->
                            WeatherCityStore.remove(this@WeatherPageSettingsActivity, city)
                            recreate()
                        }.create()
                    dialog.setOnShowListener {
                        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(secondary)
                        dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(primary)
                        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(
                            if (dark) Color.rgb(255, 160, 160) else Color.rgb(180, 40, 40)
                        )
                    }
                    dialog.show()
                }
            }, LinearLayout.LayoutParams(-2, dp(42)))
            cityCard.addView(cityRow)
        }
        root.addView(cityCard, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }
}
