package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.widgets.BatchAddWidgetProvider
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import org.isoron.uhabits.widgets.PictureShortcutWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider
import org.isoron.uhabits.widgets.ComboWidgetTrace
import org.isoron.uhabits.widgets.DesktopWidgetRefreshSettings
import org.isoron.uhabits.widgets.DigitalClockWidgetProvider
import org.isoron.uhabits.widgets.TimeRecordWidgetProvider
import org.isoron.uhabits.weather.WeatherWidgetProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Manual desktop-widget recovery and bounded diagnostics. */
class DesktopWidgetMaintenanceActivity : AppCompatActivity() {
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun primary() = StyledResources(this).getColor(R.attr.contrast100)
    private fun secondary() = StyledResources(this).getColor(R.attr.contrast80)

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitsApplication
        AndroidThemeSwitcher(this, app.component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "桌面组件维护"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(StyledResources(this@DesktopWidgetMaintenanceActivity).getColor(R.attr.contrast0))
        }
        fun heading(text: String) = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primary())
            setPadding(0, dp(10), 0, dp(6))
        }
        fun note(text: String) = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(secondary())
            setPadding(0, 0, 0, dp(8))
        }
        fun actionButton(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text
            minHeight = dp(46)
            setOnClickListener { action() }
        }
        root.addView(heading("桌面组件刷新"))
        root.addView(note("桌面组件无法显示时，手动尝试重新提交组件视图；不重建组件或配置。"))
        root.addView(actionButton("刷新全部桌面组件") { refreshAllWidgets() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(10) })

        root.addView(heading("诊断记录"))
        root.addView(note("最多保留最近 300 条相关事件；达到上限后自动覆盖最旧记录。"))
        val recordSwitch = Switch(this).apply {
            text = "开启诊断记录"
            textSize = 14f
            setTextColor(primary())
            isChecked = ComboWidgetTrace.isEnabled(this@DesktopWidgetMaintenanceActivity)
            setOnCheckedChangeListener { _, enabled ->
                ComboWidgetTrace.setEnabled(this@DesktopWidgetMaintenanceActivity, enabled)
                Toast.makeText(this@DesktopWidgetMaintenanceActivity,
                    if (enabled) "已开启记录" else "已关闭记录，现有记录保留",
                    Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(recordSwitch, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(actionButton("清空并重新开始") {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("清空并重新开始")
                .setMessage("确定清空现有诊断记录，并立即重新开启记录吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空") { _, _ ->
                    runCatching {
                        ComboWidgetTrace.clear(this)
                        ComboWidgetTrace.setEnabled(this, true)
                        recordSwitch.isChecked = true
                    }.onSuccess {
                        Toast.makeText(this, "记录已清空，已重新开始", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(this, "清空失败：${it.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                    }
                }.show()
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(10) })

        root.addView(heading("诊断记录导出"))
        root.addView(note("复制文字或分享 TXT 文件，内容相同；不包含习惯名称或打卡内容。"))
        root.addView(actionButton("复制诊断内容") { copyDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(6) })
        root.addView(actionButton("分享诊断文件（TXT）") { shareDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(46)))
        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun refreshAllWidgets() {
        val app = application as HabitsApplication
        val manager = AppWidgetManager.getInstance(this)
        ComboWidgetTrace.log(this, "MANUAL_REFRESH start")
        val counts = mutableListOf<String>()
        runCatching {
            val fullRefresh = DesktopWidgetRefreshSettings.isFullRefresh(
                this, DesktopWidgetRefreshSettings.KEY_MANUAL_MODE, defaultFull = true
            )
            app.component.widgetUpdater.updateWidgetsWithRefreshMode(
                null, "manual_desktop_refresh", fullRefresh
            ) {
                ComboWidgetTrace.log(this, "MANUAL_REFRESH core_widget_requests_submitted fullRebind=$fullRefresh")
            }
        }.onFailure { ComboWidgetTrace.logError(this, "manual core widget refresh", it) }
        runCatching {
            val ids = manager.getAppWidgetIds(android.content.ComponentName(this, BigClockWidgetProvider::class.java))
            BigClockWidgetProvider.updateAll(this)
            counts.add("大字钟 ${ids.size}")
            ComboWidgetTrace.log(this, "MANUAL_REFRESH BigClock ids=${ids.contentToString()} submitted")
        }.onFailure { ComboWidgetTrace.logError(this, "manual BigClock refresh", it) }
        runCatching {
            val ids = manager.getAppWidgetIds(android.content.ComponentName(this, DigitalClockWidgetProvider::class.java))
            DigitalClockWidgetProvider.updateAll(this, manager, ids)
            counts.add("快捷时钟 ${ids.size}")
            ComboWidgetTrace.log(this, "MANUAL_REFRESH DigitalClock ids=${ids.contentToString()} submitted")
        }.onFailure { ComboWidgetTrace.logError(this, "manual DigitalClock refresh", it) }
        runCatching {
            val ids = manager.getAppWidgetIds(android.content.ComponentName(this, TimeRecordWidgetProvider::class.java))
            TimeRecordWidgetProvider.updateAll(this)
            counts.add("时间记录 ${ids.size}")
            ComboWidgetTrace.log(this, "MANUAL_REFRESH TimeRecord ids=${ids.contentToString()} submitted")
        }.onFailure { ComboWidgetTrace.logError(this, "manual TimeRecord refresh", it) }
        runCatching { refreshProvider(BatchAddWidgetProvider::class.java, "批量添加") }
            .onFailure { ComboWidgetTrace.logError(this, "manual BatchAdd refresh", it) }
        runCatching { refreshProvider(PictureShortcutWidgetProvider::class.java, "图片快捷") }
            .onFailure { ComboWidgetTrace.logError(this, "manual PictureShortcut refresh", it) }
        runCatching { refreshProvider(UnmarkedStreakWidgetProvider::class.java, "未打卡最长") }
            .onFailure { ComboWidgetTrace.logError(this, "manual UnmarkedStreak refresh", it) }
        runCatching {
            val ids = manager.getAppWidgetIds(android.content.ComponentName(this, WeatherWidgetProvider::class.java))
            sendBroadcast(Intent(this, WeatherWidgetProvider::class.java)
                .setAction("org.isoron.habits.action.REFRESH_WEATHER"))
            counts.add("天气 ${ids.size}")
            ComboWidgetTrace.log(this, "MANUAL_REFRESH Weather ids=${ids.contentToString()} refresh_requested")
        }.onFailure { ComboWidgetTrace.logError(this, "manual Weather refresh", it) }
        Toast.makeText(this,
            "已发出刷新请求。组件最终显示仍取决于桌面启动器。\n" + counts.joinToString(" · "),
            Toast.LENGTH_LONG).show()
    }

    private fun refreshProvider(provider: Class<*>, label: String) {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(android.content.ComponentName(this, provider))
        if (ids.isNotEmpty()) {
            sendBroadcast(Intent(this, provider).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }
        ComboWidgetTrace.log(this, "MANUAL_REFRESH $label provider=${provider.simpleName} ids=${ids.contentToString()} update_broadcast_sent")
    }

    private fun diagnosticReport(): String {
        val trace = ComboWidgetTrace.read(this)
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        return buildString {
            appendLine("十字习惯桌面组件诊断记录")
            appendLine("生成时间：$date")
            appendLine("功能版本：${BuildConfig.INTERNAL_VERSION}")
            appendLine("设备：${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("系统：Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
            appendLine("记录条数：${trace.lineSequence().count { it.isNotBlank() }} / 300")
            appendLine("说明：只能记录 APP 可观测到的事件，不能直接确认桌面启动器最终是否完成渲染。")
            appendLine("--------------------------------------------------")
            append(trace)
        }
    }

    private fun copyDiagnostics() {
        val trace = ComboWidgetTrace.read(this)
        if (trace.isBlank()) {
            Toast.makeText(this, "目前没有诊断记录", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("十字习惯诊断记录", diagnosticReport()))
        Toast.makeText(this, "诊断内容已复制，可以直接粘贴到聊天里", Toast.LENGTH_LONG).show()
    }

    private fun shareDiagnostics() {
        if (ComboWidgetTrace.read(this).isBlank()) {
            Toast.makeText(this, "目前没有诊断记录", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val file = File(cacheDir, "shizi-desktop-widget-diagnostics.txt")
            file.writeText(diagnosticReport())
            val uri: Uri = FileProvider.getUriForFile(this, packageName, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "十字习惯桌面组件诊断记录")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(contentResolver, "诊断记录", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享桌面组件诊断记录"))
        }.onFailure {
            Toast.makeText(this, "生成诊断文件失败：${it.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
        }
    }
}
