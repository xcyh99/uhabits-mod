package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources

/** Manager for multiple independently styled floating clocks. */
class FloatingTimerManagementActivity : AppCompatActivity() {
    private val multi by lazy { getSharedPreferences("floating_timer_multi", MODE_PRIVATE) }
    private val big by lazy { getSharedPreferences("big_clock_state", MODE_PRIVATE) }
    private val ids: List<String> get() = multi.getStringSet("ids", emptySet())?.toList()?.sorted() ?: emptyList()
    private fun key(id: String, field: String) = "clock_${id}_${field}"
    private val templates = intArrayOf(
        0xFF59417D.toInt(), 0xFF315C88.toInt(), 0xFF315D50.toInt(), 0xFF55545B.toInt(),
        0xFF855C43.toInt(), 0xFF8B4050.toInt(), 0xFF252525.toInt(), 0xFFE5E1D8.toInt()
    )
    private val templateNames = arrayOf("紫色", "蓝色", "绿色", "灰色", "棕色", "红色", "黑色", "浅色")

    override fun onCreate(savedInstanceState: Bundle?) {
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "悬浮时钟管理"
        if (ids.isEmpty()) createConfig(
            if (org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedMode(this, -1) == "down") "down" else "up",
            org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedGroup(
                this, -1, org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedMode(this, -1)
            )
        )
        renderPage()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun primary() = if (androidx.core.graphics.ColorUtils.calculateLuminance(
        StyledResources(this).getColor(R.attr.contrast0)) < .5) Color.WHITE else Color.BLACK
    private fun secondary() = if (primary() == Color.WHITE) Color.LTGRAY else Color.DKGRAY

    private fun createConfig(mode: String, group: Int): String {
        val id = "fc_${System.currentTimeMillis()}_${(1000..9999).random()}"
        multi.edit()
            .putStringSet("ids", (ids + id).toMutableSet())
            .putString(key(id, "mode"), mode)
            .putInt(key(id, "group"), group.coerceIn(0, 2))
            .putInt(key(id, "background"), templates[0])
            .putInt(key(id, "alpha"), 220)
            .putInt(key(id, "text_color"), Color.WHITE)
            .putInt(key(id, "x"), 80 + ids.size * 18)
            .putInt(key(id, "y"), 240 + ids.size * 24)
            .putBoolean(key(id, "visible"), false)
            .apply()
        return id
    }

    private fun renderPage() {
        val bg = StyledResources(this).getColor(R.attr.contrast0)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(bg)
        }
        root.addView(TextView(this).apply {
            text = "悬浮时钟管理"
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary())
        })
        root.addView(TextView(this).apply {
            text = "每个悬浮时钟单独绑定一组计时数据，外观和位置互不影响；同一组允许创建多个悬浮时钟。"
            textSize = 13f
            setTextColor(secondary())
            setPadding(0, dp(6), 0, dp(12))
        })
        root.addView(Button(this).apply {
            text = "＋ 添加悬浮时钟"
            setOnClickListener {
                val selectedMode = org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedMode(this@FloatingTimerManagementActivity, -1)
                val mode = if (selectedMode == "down") "down" else "up"
                val group = org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedGroup(this@FloatingTimerManagementActivity, -1, selectedMode)
                createConfig(mode, group)
                renderPage()
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        ids.forEachIndexed { index, id ->
            val mode = multi.getString(key(id, "mode"), "down") ?: "down"
            val group = multi.getInt(key(id, "group"), 0).coerceIn(0, 2)
            val down = mode == "down"
            val color = multi.getInt(key(id, "background"), templates[0])
            val alpha = multi.getInt(key(id, "alpha"), 220)
            val textColor = multi.getInt(key(id, "text_color"), Color.WHITE)
            val visible = multi.getBoolean(key(id, "visible"), false)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(12))
                background = GradientDrawable().apply {
                    setColor(if (androidx.core.graphics.ColorUtils.calculateLuminance(bg) < .5) 0xFF303238.toInt() else Color.WHITE)
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (androidx.core.graphics.ColorUtils.calculateLuminance(bg) < .5) 0xFF555963.toInt() else 0xFFE0E0E0.toInt())
                }
            }
            card.addView(TextView(this).apply {
                text = "悬浮时钟 ${index + 1}   ·   ${if (visible) "显示中" else "未显示"}"
                textSize = 17f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary())
            })
            card.addView(TextView(this).apply {
                text = "${if (down) "倒计时" else "正计时"} · 第${group + 1}组"
                textSize = 13f
                setTextColor(secondary())
                setPadding(0, dp(3), 0, dp(8))
            })
            val bindButton = Button(this).apply {
                text = "绑定数据组"
                setOnClickListener { chooseBinding(id) }
            }
            card.addView(bindButton)
            val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            styleRow.addView(Button(this).apply {
                text = "背景模板"
                setOnClickListener { chooseBackground(id) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            styleRow.addView(Button(this).apply {
                text = "字体颜色"
                setOnClickListener { chooseTextColor(id) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(styleRow)
            card.addView(TextView(this).apply {
                text = "背景透明度：${(alpha * 100 / 255)}%"
                textSize = 13f
                setTextColor(secondary())
            })
            card.addView(SeekBar(this).apply {
                max = 255
                progress = alpha
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) multi.edit().putInt(key(id, "alpha"), progress).apply()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) { refreshOverlay() }
                })
            })
            val colors = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            colors.addView(TextView(this).apply { text = "背景"; setTextColor(secondary()); textSize = 12f })
            colors.addView(android.view.View(this).apply { setBackgroundColor(color) }, LinearLayout.LayoutParams(dp(28), dp(22)).apply { marginStart = dp(6); marginEnd = dp(16) })
            colors.addView(TextView(this).apply { text = "字体"; setTextColor(secondary()); textSize = 12f })
            colors.addView(android.view.View(this).apply { setBackgroundColor(textColor) }, LinearLayout.LayoutParams(dp(28), dp(22)).apply { marginStart = dp(6) })
            card.addView(colors)

            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(this).apply {
                text = if (visible) "隐藏" else "显示"
                setOnClickListener { sendService(if (visible) FloatingTimerService.ACTION_HIDE else FloatingTimerService.ACTION_SHOW, id); renderPage() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            actions.addView(Button(this).apply {
                text = "删除"
                setOnClickListener {
                    android.app.AlertDialog.Builder(this@FloatingTimerManagementActivity)
                        .setTitle("删除悬浮时钟")
                        .setMessage("只删除这个悬浮窗口配置，不会删除大字钟的计时数据。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ ->
                            sendService(FloatingTimerService.ACTION_REMOVE, id)
                            val edit = multi.edit().putStringSet("ids", (ids - id).toMutableSet())
                            listOf("mode", "group", "background", "alpha", "text_color", "x", "y", "visible").forEach { edit.remove(key(id, it)) }
                            edit.apply()
                            renderPage()
                        }.show()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(actions)
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }

        root.addView(Button(this).apply {
            text = "允许显示在其他应用上层"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@FloatingTimerManagementActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else Toast.makeText(this@FloatingTimerManagementActivity, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show()
            }
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun chooseBinding(id: String) {
        val choices = arrayOf("正计时 · 第1组", "正计时 · 第2组", "正计时 · 第3组", "倒计时 · 第1组", "倒计时 · 第2组", "倒计时 · 第3组")
        val currentMode = multi.getString(key(id, "mode"), "down")
        val currentGroup = multi.getInt(key(id, "group"), 0)
        val selected = (if (currentMode == "down") 3 else 0) + currentGroup
        android.app.AlertDialog.Builder(this).setTitle("选择联动的数据组")
            .setSingleChoiceItems(choices, selected) { dialog, which ->
                multi.edit().putString(key(id, "mode"), if (which >= 3) "down" else "up")
                    .putInt(key(id, "group"), which % 3).apply()
                dialog.dismiss()
                refreshOverlay()
                renderPage()
            }.setNegativeButton("取消", null).show()
    }

    private fun chooseBackground(id: String) {
        val choices = templateNames + "自定义颜色（HEX）"
        android.app.AlertDialog.Builder(this).setTitle("背景颜色模板")
            .setItems(choices) { _, which ->
                if (which < templates.size) {
                    multi.edit().putInt(key(id, "background"), templates[which]).apply()
                    refreshOverlay()
                    renderPage()
                } else chooseCustomColor(id, "background", "自定义背景颜色")
            }.show()
    }

    private fun chooseTextColor(id: String) {
        val labels = arrayOf("白色", "黑色", "黄色", "青色", "浅灰色", "自定义颜色（HEX）")
        val values = intArrayOf(Color.WHITE, Color.BLACK, Color.YELLOW, Color.CYAN, Color.LTGRAY)
        android.app.AlertDialog.Builder(this).setTitle("字体颜色")
            .setItems(labels) { _, which ->
                if (which < values.size) {
                    multi.edit().putInt(key(id, "text_color"), values[which]).apply()
                    refreshOverlay()
                    renderPage()
                } else chooseCustomColor(id, "text_color", "自定义字体颜色")
            }.show()
    }

    private fun chooseCustomColor(id: String, field: String, title: String) {
        val input = EditText(this).apply {
            hint = "#RRGGBB"
            setSingleLine(true)
        }
        android.app.AlertDialog.Builder(this).setTitle(title).setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                try {
                    val parsed = Color.parseColor(input.text.toString().trim())
                    multi.edit().putInt(key(id, field), parsed).apply()
                    refreshOverlay()
                    renderPage()
                } catch (_: Exception) {
                    Toast.makeText(this, "颜色格式不正确，请输入 #RRGGBB", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun refreshOverlay() {
        ids.forEach { id ->
            if (multi.getBoolean(key(id, "visible"), false)) {
                sendService(FloatingTimerService.ACTION_REFRESH, null)
                return
            }
        }
    }

    private fun sendService(action: String, id: String?) {
        val intent = Intent(this, FloatingTimerService::class.java).setAction(action)
        if (id != null) intent.putExtra(FloatingTimerService.EXTRA_ID, id)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }
}
