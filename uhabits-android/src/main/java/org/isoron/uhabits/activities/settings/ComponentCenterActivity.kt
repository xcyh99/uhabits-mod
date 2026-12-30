package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.ShortcutManager
import org.json.JSONArray
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.WidgetCatalog
import org.isoron.uhabits.widgets.PictureWidgetRestoreActivity

class ComponentCenterActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "组件中心"
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "组件中心"; textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            setPadding(dp(2), dp(8), dp(2), dp(14))
        })
        fun card(title: String, summary: String, action: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(14), dp(16))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                    cornerRadius = dp(13).toFloat()
                    setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
                }
                isClickable = true; isFocusable = true; setOnClickListener { action() }
            }
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            labels.addView(TextView(this@ComponentCenterActivity).apply {
                text = title; textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (dark) Color.WHITE else Color.BLACK)
            })
            labels.addView(TextView(this@ComponentCenterActivity).apply {
                text = summary; textSize = 12f; setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                setPadding(0, dp(4), 0, 0)
            })
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply { text = "›"; textSize = 26f; setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY) })
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        card("批量添加", "选择并添加桌面组件") {
            startActivity(Intent(this, ComponentAddActivity::class.java))
        }

        card("组件恢复向导", "从完全备份恢复组件设置，并重新添加到桌面") {
            startActivity(Intent(this, PictureWidgetRestoreActivity::class.java))
        }

        root.addView(TextView(this).apply {
            text = "组件板块"
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            setPadding(dp(2), dp(12), dp(2), dp(10))
        })

        card("桌面测量组件设置", "管理当前设备测量进度、设备配置及测量数据") {
            startActivity(Intent(this, DesktopMeasurementActivity::class.java))
        }

        card("组合组件设置", "设置手动切换箭头，并管理桌面上的组合组件") {
            startActivity(Intent(this, MultiHabitWidgetSettingsActivity::class.java))
        }

        card("天数组件设置", "分别设置正计天和倒计天组件、未打卡天数组件的数字间距") {
            startActivity(Intent(this, DayCountWidgetSettingsActivity::class.java))
        }
        card("历史组件设置", "自适应恢复原有布局；手动填写桌面横向总格数并分别设置每档周数") {
            startActivity(Intent(this, HistoryWidgetSettingsActivity::class.java))
        }
        card("大字钟组件设置", "设置大字钟桌面组件的背景颜色、透明度及显示参数") {
            startActivity(Intent(this, BigClockWidgetSettingsActivity::class.java))
        }
        card("快捷时钟组件设置", "快捷时钟的显示、布局、字体、颜色和点击区域") {
            startActivity(
                Intent(this, DesktopWidgetSettingsActivity::class.java)
                    .putExtra("open_time_widget_control_page", true)
            )
        }
        card("图片组件设置", "管理图片、左右点击区域及显示方式") {
            startActivity(Intent(this, PictureShortcutWidgetSettingsActivity::class.java))
        }
        card("长亮组件设置", "设置屏幕常亮、定时关闭及长亮桌面组件") {
            startActivity(Intent(this, LongLightActivity::class.java))
        }

        card("天气组件设置", "调整桌面天气组件的曲线起伏幅度等显示参数") {
            startActivity(Intent(this, org.isoron.uhabits.weather.WeatherWidgetSettingsActivity::class.java))
        }
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
}

class ComponentAddActivity : AppCompatActivity() {
    private lateinit var shortcutCountLabel: TextView

    override fun onResume() {
        super.onResume()
        if (::shortcutCountLabel.isInitialized) updateShortcutCount()
    }

    private fun updateShortcutCount() {
        val preferences = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
        val raw = preferences.getString("desktop_shortcut_entries_v1", null)
        val savedIds = runCatching {
            val array = JSONArray(raw ?: "[]")
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.optString("id")?.takeIf { it.isNotBlank() }
            }.toSet()
        }.getOrDefault(emptySet())
        val pinnedIds = runCatching {
            getSystemService(ShortcutManager::class.java)?.pinnedShortcuts
                ?.map { it.id }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        val count = savedIds.count { it in pinnedIds }
        shortcutCountLabel.text = "桌面已有 $count 个"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "批量添加"
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val entries = WidgetCatalog.discover(this).sortedWith(compareByDescending<WidgetCatalog.Entry> { it.installedCount }.thenBy { it.title })
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "按已添加数量从多到少排列。选择要添加的桌面组件，最终由手机桌面确认。"
            textSize = 13f; setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
            setPadding(dp(2), dp(4), dp(2), dp(12))
        })

        root.addView(TextView(this).apply {
            text = "桌面组件"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            setPadding(dp(2), dp(8), dp(2), dp(6))
        })
        val checks = entries.map { entry ->
            android.widget.CheckBox(this).apply {
                text = "${entry.title}（已添加 ${entry.installedCount} 个）"
                textSize = 15f; setTextColor(if (dark) Color.WHITE else Color.BLACK)
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }.also { root.addView(it) }
        }
        root.addView(android.widget.Button(this).apply {
            text = "添加所选组件"
            setOnClickListener {
                val manager = AppWidgetManager.getInstance(this@ComponentAddActivity)
                if (!manager.isRequestPinAppWidgetSupported) {
                    Toast.makeText(this@ComponentAddActivity, "当前桌面不支持应用内添加，请到桌面长按空白处添加。", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val selected = entries.indices.filter { checks[it].isChecked }
                if (selected.isEmpty()) {
                    Toast.makeText(this@ComponentAddActivity, "请先选择组件", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val accepted = selected.count { index ->
                    runCatching { manager.requestPinAppWidget(entries[index].provider, null, null) }.getOrDefault(false)
                }
                Toast.makeText(this@ComponentAddActivity, "已向桌面发送 $accepted 个添加请求，请逐一确认。", Toast.LENGTH_LONG).show()
                if (accepted > 0) window.decorView.post { moveTaskToBack(true) }
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        if (entries.isEmpty()) root.addView(TextView(this).apply {
            text = "暂未发现已注册的桌面组件。"; setTextColor(if (dark) Color.WHITE else Color.BLACK)
        })
        root.addView(TextView(this).apply {
            text = "桌面快捷"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            setPadding(dp(2), dp(10), dp(2), dp(6))
        })
        val shortcutEntry = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@ComponentAddActivity, DesktopShortcutActivity::class.java))
            }
        }
        shortcutEntry.addView(TextView(this).apply {
            text = "桌面快捷"
            textSize = 15f
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        shortcutCountLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
        }
        shortcutEntry.addView(shortcutCountLabel)
        shortcutEntry.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setPadding(dp(10), 0, 0, 0)
            setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
        })
        root.addView(shortcutEntry, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
        updateShortcutCount()

        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
}
