package org.isoron.uhabits.activities.settings

import android.os.Bundle
import android.text.InputType
import android.graphics.Typeface
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.widgets.DesktopWidgetRefreshSettings as RefreshSettings

/** User-configurable refresh mode and startup delay for each widget lifecycle scenario. */
class DesktopWidgetRefreshSettingsActivity : AppCompatActivity() {
    private val store by lazy {
        getSharedPreferences(RefreshSettings.PREFS_NAME, MODE_PRIVATE)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun primary() = StyledResources(this).getColor(R.attr.contrast100)
    private fun secondary() = StyledResources(this).getColor(R.attr.contrast80)

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitsApplication
        AndroidThemeSwitcher(this, app.component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "组件刷新设置"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(StyledResources(this@DesktopWidgetRefreshSettingsActivity).getColor(R.attr.contrast0))
        }
        fun heading(value: String) = TextView(this).apply {
            text = value
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primary())
            setPadding(0, dp(12), 0, dp(4))
        }
        fun note(value: String) = TextView(this).apply {
            text = value
            textSize = 12f
            setTextColor(secondary())
            setPadding(0, 0, 0, dp(8))
        }
        fun row(title: String, description: String, current: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(StyledResources(this@DesktopWidgetRefreshSettingsActivity).getColor(R.attr.contrast20))
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }
            item.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(primary())
            })
            item.addView(TextView(this).apply {
                text = description
                textSize = 11f
                setTextColor(secondary())
                setPadding(0, dp(3), 0, dp(3))
            })
            item.addView(TextView(this).apply {
                text = "当前：$current   ›"
                textSize = 13f
                setTextColor(primary())
            })
            root.addView(item, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        fun modeLabel(key: String, defaultFull: Boolean): String = when (RefreshSettings.mode(this, key, defaultFull)) {
            RefreshSettings.MODE_RESET, RefreshSettings.MODE_SIMULATED_RESTART -> "重启刷新（最慢）"
            RefreshSettings.MODE_FAULT -> "故障刷新（稍慢）"
            RefreshSettings.MODE_FULL -> "完整刷新（快速）"
            else -> "简易刷新（最快速）"
        }
        fun chooseMode(title: String, key: String, defaultFull: Boolean, allowReset: Boolean = false) {
            val options = arrayOf(
                "简易刷新（最快速）",
                "完整刷新（快速）",
                "故障刷新（稍慢）",
                "重启刷新（最慢）"
            )
            val currentMode = RefreshSettings.mode(this, key, defaultFull)
            val selected = when (currentMode) {
                RefreshSettings.MODE_FAULT -> 2
                RefreshSettings.MODE_SIMULATED_RESTART, RefreshSettings.MODE_RESET -> 3
                RefreshSettings.MODE_FULL -> 1
                else -> 0
            }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(options, selected) { dialog, which ->
                    val selectedMode = when (which) {
                        3 -> RefreshSettings.MODE_SIMULATED_RESTART
                        2 -> RefreshSettings.MODE_FAULT
                        1 -> RefreshSettings.MODE_FULL
                        else -> RefreshSettings.MODE_SIMPLE
                    }
                    store.edit().putString(key, selectedMode).apply()
                    dialog.dismiss()
                    recreate()
                }
                .setNegativeButton("取消", null)
                .show()
        }
        fun delayLabel(key: String, defaultSeconds: Int): String =
            "${store.getInt(key, defaultSeconds).coerceIn(5, 300)} 秒"
        fun editDelay(title: String, key: String, defaultSeconds: Int) {
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(store.getInt(key, defaultSeconds).coerceIn(5, 300).toString())
                setSelection(text.length)
                hint = "5–300 秒"
            }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("请输入延迟时间（5–300秒）。系统会先等待桌面启动，再发出组件刷新请求。")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存") { _, _ ->
                    val seconds = input.text.toString().toIntOrNull()
                    if (seconds == null || seconds !in 5..300) {
                        Toast.makeText(this, "请输入 5 到 300 秒之间的整数", Toast.LENGTH_LONG).show()
                    } else {
                        store.edit().putInt(key, seconds).apply()
                        recreate()
                    }
                }
                .show()
        }

        root.addView(heading("自动刷新方式"))
        root.addView(note("日常自动刷新、安装新版后恢复、手机重启后恢复均提供四种模式。速度从快到慢依次为：简易刷新、完整刷新、故障刷新、重启刷新；四种模式都会刷新组合组件。"))
        row("日常自动刷新", "日常数据更新时使用；四种模式均会刷新组合组件", modeLabel(RefreshSettings.KEY_DAILY_MODE, false)) {
            chooseMode("日常自动刷新方式", RefreshSettings.KEY_DAILY_MODE, false)
        }
        row("安装新版后恢复", "按所选模式恢复组件；四种模式均包含组合组件、时钟、天气和长亮等", modeLabel(RefreshSettings.KEY_INSTALL_MODE, true)) {
            chooseMode("安装新版后的刷新方式", RefreshSettings.KEY_INSTALL_MODE, true)
        }
        row("手机重启后恢复", "等待桌面启动后按所选模式恢复；不再强制覆盖为完整刷新", modeLabel(RefreshSettings.KEY_BOOT_MODE, true)) {
            chooseMode("手机重启后的刷新方式", RefreshSettings.KEY_BOOT_MODE, true)
        }

        root.addView(heading("自动恢复延迟"))
        root.addView(note("延迟是给手机桌面留出加载时间，不是组件刷新本身需要这么久。"))
        row("安装新版后延迟", "等待桌面接管新版组件后再开始刷新", delayLabel(RefreshSettings.KEY_INSTALL_DELAY_SECONDS, 15)) {
            editDelay("安装新版后延迟", RefreshSettings.KEY_INSTALL_DELAY_SECONDS, 15)
        }
        row("手机重启后延迟", "等待手机桌面启动完成后再开始刷新", delayLabel(RefreshSettings.KEY_BOOT_DELAY_SECONDS, 30)) {
            editDelay("手机重启后延迟", RefreshSettings.KEY_BOOT_DELAY_SECONDS, 30)
        }

        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }
}
