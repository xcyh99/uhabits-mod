package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources

class ParameterCenterActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "参数中心"

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val background = StyledResources(this).getColor(R.attr.contrast0)
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(background) < 0.5
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val dialogBackground = if (dark) Color.rgb(38, 40, 46) else Color.WHITE
        fun styleTraceDialog(dialog: androidx.appcompat.app.AlertDialog) {
            dialog.window?.setBackgroundDrawable(GradientDrawable().apply {
                setColor(dialogBackground)
                cornerRadius = dp(16).toFloat()
            })
            dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.setTextColor(primary)
            dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(primary)
            dialog.listView?.setBackgroundColor(dialogBackground)
            listOf(
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL
            ).forEach { which ->
                dialog.getButton(which)?.setTextColor(if (dark) Color.rgb(190, 170, 255) else Color.rgb(88, 55, 150))
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(background)
        }
        root.addView(TextView(this).apply {
            text = "参数中心"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(8), dp(2), dp(6))
        })
        root.addView(TextView(this).apply {
            text = "集中管理显示效果与启动行为参数"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), 0, dp(2), dp(16))
        })

        fun item(name: String, summary: String, key: String) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(14), dp(16))
                setBackground(GradientDrawable().apply {
                    setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                    cornerRadius = dp(13).toFloat()
                    setStroke(dp(1), if (dark) Color.rgb(75, 78, 86) else Color.rgb(225, 228, 233))
                })
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (key == "weatherForecast") {
                        startActivity(Intent(this@ParameterCenterActivity, org.isoron.uhabits.weather.WeatherDetailActivity::class.java))
                    } else if (key == "desktopWidgetMaintenance") {
                        startActivity(Intent(this@ParameterCenterActivity, DesktopWidgetMaintenanceActivity::class.java))
                    } else if (key == "comboWidgetTrace") {
                        val traceTool = org.isoron.uhabits.widgets.ComboWidgetTrace
                        val recordingEnabled = traceTool.isEnabled(this@ParameterCenterActivity)
                        val traceOptions = arrayOf(
                            if (recordingEnabled) "停止记录" else "开始记录",
                            "导出诊断日志",
                            "清空日志并重新开始"
                        )
                        val traceOptionsAdapter = object : ArrayAdapter<String>(
                            this@ParameterCenterActivity,
                            android.R.layout.simple_list_item_1,
                            traceOptions
                        ) {
                            override fun getView(
                                position: Int,
                                convertView: android.view.View?,
                                parent: android.view.ViewGroup
                            ): android.view.View {
                                val optionView = super.getView(position, convertView, parent) as TextView
                                optionView.setTextColor(primary)
                                optionView.textSize = 16f
                                optionView.setPadding(dp(24), dp(14), dp(24), dp(14))
                                optionView.minHeight = dp(48)
                                return optionView
                            }
                        }
                        val optionsDialog = androidx.appcompat.app.AlertDialog.Builder(this@ParameterCenterActivity)
                            .setTitle("诊断日志")
                            .setAdapter(traceOptionsAdapter) { _, which ->
                                if (which == 0) {
                                    traceTool.setEnabled(this@ParameterCenterActivity, !recordingEnabled)
                                    android.widget.Toast.makeText(
                                        this@ParameterCenterActivity,
                                        if (recordingEnabled) "已停止记录，现有日志保留" else "已开始记录",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                } else if (which == 1) {
                                    val trace = traceTool.read(this@ParameterCenterActivity)
                                    if (trace.isBlank()) {
                                        val emptyDialog = androidx.appcompat.app.AlertDialog.Builder(this@ParameterCenterActivity)
                                            .setMessage("还没有诊断记录。请先复现需要排查的问题，再回来导出日志。")
                                            .setPositiveButton("知道了", null)
                                            .create()
                                        emptyDialog.show()
                                        styleTraceDialog(emptyDialog)
                                    } else {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "十字习惯诊断日志")
                                            putExtra(Intent.EXTRA_TEXT, trace)
                                        }
                                        startActivity(Intent.createChooser(shareIntent, "导出十字习惯诊断日志"))
                                    }
                                } else {
                                    val clearDialog = androidx.appcompat.app.AlertDialog.Builder(this@ParameterCenterActivity)
                                        .setMessage("确定清空以前的全部诊断日志吗？清空后将从零开始记录。")
                                        .setNegativeButton("取消", null)
                                        .setPositiveButton("清空") { _, _ ->
                                            try {
                                                traceTool.clear(this@ParameterCenterActivity)
                                                traceTool.setEnabled(this@ParameterCenterActivity, true)
                                                android.widget.Toast.makeText(this@ParameterCenterActivity, "旧日志已清空，已重新开始记录", android.widget.Toast.LENGTH_LONG).show()
                                            } catch (_: Exception) {
                                                android.widget.Toast.makeText(this@ParameterCenterActivity, "清空失败，请重试", android.widget.Toast.LENGTH_LONG).show()
                                            }
                                        }
                                        .create()
                                    clearDialog.show()
                                    styleTraceDialog(clearDialog)
                                }
                            }
                            .setNegativeButton("取消", null)
                            .create()
                        optionsDialog.show()
                        styleTraceDialog(optionsDialog)
                    } else {
                        startActivity(Intent(this@ParameterCenterActivity, SettingsActivity::class.java)
                            .putExtra("open_preference_key", key))
                    }
                }
            }
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            labels.addView(TextView(this@ParameterCenterActivity).apply {
                text = name
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
            })
            labels.addView(TextView(this@ParameterCenterActivity).apply {
                text = summary
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, dp(4), 0, 0)
            })
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = "›"
                textSize = 26f
                setTextColor(secondary)
            })
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }

        item("白色数字权重", "调整历史组件与标记组件的白色数字显示权重", "whiteTextWeightTargets")
        item("白边参数", "设置 APP 与桌面组件的白边阈值和宽度", "whiteOutline")
        item("启动首页设置", "选择每次打开 APP 时首先显示的页面", "startupPage")
        item("桌面组件维护", "手动刷新桌面组件；管理诊断记录、复制或分享", "desktopWidgetMaintenance")
        item("诊断日志", "记录组件刷新与设置过程；可导出日志或清空旧记录", "comboWidgetTrace")

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(background)
            addView(root)
        })
    }
}
