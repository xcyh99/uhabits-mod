package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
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
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.DaysSinceLastCheckinWidgetProvider
import org.isoron.uhabits.widgets.FrequencyWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.ScoreWidgetProvider
import org.isoron.uhabits.widgets.StreakWidgetProvider
import org.isoron.uhabits.widgets.TargetWidgetProvider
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
        root.addView(note("直接选择一种刷新模式并执行。故障刷新最彻底、耗时最长，会逐个检查组件注册、实例归属和更新过程；不会删除组件实例或改变桌面位置、尺寸及有效配置。"))
        val refreshModeOptions = listOf(
            DesktopWidgetRefreshSettings.MODE_SIMPLE to "简易刷新",
            DesktopWidgetRefreshSettings.MODE_FULL to "完整刷新",
            DesktopWidgetRefreshSettings.MODE_RESET to "重置刷新",
            DesktopWidgetRefreshSettings.MODE_FAULT to "故障刷新"
        )
        val selectedRefreshMode = DesktopWidgetRefreshSettings.mode(this, DesktopWidgetRefreshSettings.KEY_MANUAL_MODE, true)
        val refreshModeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            refreshModeOptions.forEachIndexed { index, pair ->
                addView(RadioButton(this@DesktopWidgetMaintenanceActivity).apply {
                    id = 4100 + index
                    text = pair.second
                    textSize = 14f
                    setTextColor(primary())
                    setPadding(dp(4), dp(5), dp(4), dp(5))
                    isChecked = pair.first == selectedRefreshMode
                }, LinearLayout.LayoutParams(-1, dp(42)))
            }
            setOnCheckedChangeListener { _, checkedId ->
                val mode = refreshModeOptions.getOrNull(checkedId - 4100)?.first
                if (mode != null) getSharedPreferences(DesktopWidgetRefreshSettings.PREFS_NAME, MODE_PRIVATE)
                    .edit().putString(DesktopWidgetRefreshSettings.KEY_MANUAL_MODE, mode).apply()
            }
        }
        root.addView(refreshModeGroup, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        root.addView(actionButton("执行所选刷新") { refreshAllWidgets() },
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
        when (DesktopWidgetDesktopWidgetRefreshSettings.mode(this, DesktopWidgetDesktopWidgetRefreshSettings.KEY_MANUAL_MODE, true)) {
            DesktopWidgetDesktopWidgetRefreshSettings.MODE_FAULT -> {
                faultRefreshWidgets()
                return
            }
            DesktopWidgetDesktopWidgetRefreshSettings.MODE_RESET -> {
                resetAllWidgets()
                return
            }
        }
        val app = application as HabitsApplication
        val manager = AppWidgetManager.getInstance(this)
        ComboWidgetTrace.log(this, "MANUAL_REFRESH start")
        val counts = mutableListOf<String>()
        runCatching {
            val fullRefresh = DesktopWidgetDesktopWidgetRefreshSettings.isFullRefresh(
                this, DesktopWidgetDesktopWidgetRefreshSettings.KEY_MANUAL_MODE, defaultFull = true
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

    /**
     * Deep manual recovery. Keep existing widget IDs and ask each provider to
     * rebuild its views in sequence. Launcher final rendering cannot be queried.
     */
    private fun resetAllWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val handler = Handler(Looper.getMainLooper())
        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(primary())
            setPadding(dp(20), dp(12), dp(20), dp(12))
            text = "正在准备重置刷新…"
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("重置刷新")
            .setView(status)
            .setCancelable(false)
            .setNegativeButton("后台继续", null)
            .create()
        dialog.show()

        data class Step(val label: String, val action: () -> Int)
        fun providerStep(provider: Class<*>, label: String) = Step(label) {
            val ids = manager.getAppWidgetIds(android.content.ComponentName(this, provider))
            if (ids.isNotEmpty()) sendBroadcast(Intent(this, provider).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
            ComboWidgetTrace.log(this, "RESET_REFRESH " + label + " ids=" + ids.contentToString() + " request_submitted")
            ids.size
        }
        val steps = listOf(
            providerStep(CheckmarkWidgetProvider::class.java, "打卡组件"),
            providerStep(DaysSinceLastCheckinWidgetProvider::class.java, "距上次打卡"),
            providerStep(HistoryWidgetProvider::class.java, "历史组件"),
            providerStep(ScoreWidgetProvider::class.java, "分数组件"),
            providerStep(StreakWidgetProvider::class.java, "连续组件"),
            providerStep(FrequencyWidgetProvider::class.java, "频率组件"),
            providerStep(TargetWidgetProvider::class.java, "目标组件"),
            providerStep(BatchAddWidgetProvider::class.java, "批量添加"),
            providerStep(PictureShortcutWidgetProvider::class.java, "图片快捷"),
            providerStep(UnmarkedStreakWidgetProvider::class.java, "未打卡最长"),
            // Use each provider's standard Android APPWIDGET_UPDATE path so
            // the launcher and provider rebuild the same RemoteViews lifecycle.
            providerStep(BigClockWidgetProvider::class.java, "大字钟"),
            providerStep(DigitalClockWidgetProvider::class.java, "快捷时钟"),
            Step("时间记录") {
                val ids = manager.getAppWidgetIds(android.content.ComponentName(this, TimeRecordWidgetProvider::class.java))
                TimeRecordWidgetProvider.updateAll(this)
                ids.size
            },
            Step("天气组件") {
                val ids = manager.getAppWidgetIds(android.content.ComponentName(this, WeatherWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    // First render cached content through onUpdate, then request
                    // a forced fetch without leaving the widget on its loading view.
                    sendBroadcast(Intent(this, WeatherWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    })
                }
                ComboWidgetTrace.log(this, "RESET_REFRESH 天气组件 ids=" + ids.contentToString() + " standard_update_submitted")
                ids.size
            }
        )
        val failures = mutableListOf<String>()
        var count = 0
        var index = 0
        ComboWidgetTrace.log(this, "RESET_REFRESH started providers=" + steps.size)
        fun next() {
            if (index >= steps.size) {
                ComboWidgetTrace.log(this, "RESET_REFRESH requests_finished instances=" + count + " errors=" + failures.size)
                status.text = "重置刷新请求已处理。\n涉及组件实例：" + count +
                    "\n执行异常：" + failures.size +
                    (if (failures.isEmpty()) "" else "\n异常项目：\n" + failures.joinToString("\n")) +
                    "\n\n注意：Android 不提供桌面启动器最终绘制成功的可靠回执，请返回桌面检查显示结果。"
                dialog.setCancelable(true)
                return
            }
            val step = steps[index]
            index += 1
            status.text = "重置刷新中（" + index + "/" + steps.size + "）\n正在处理：" + step.label +
                "\n\n逐类恢复中，请稍候…"
            try {
                count += step.action()
            } catch (firstError: Exception) {
                ComboWidgetTrace.logError(this, "RESET_REFRESH first attempt " + step.label, firstError)
                try {
                    count += step.action()
                    ComboWidgetTrace.log(this, "RESET_REFRESH retry succeeded " + step.label)
                } catch (retryError: Exception) {
                    failures.add(step.label + "：" + (retryError.message ?: retryError.javaClass.simpleName))
                    ComboWidgetTrace.logError(this, "RESET_REFRESH retry failed " + step.label, retryError)
                }
            }
            handler.postDelayed({ next() }, 900L)
        }
        next()
    }

    /**
     * Deep fault recovery: inspect this app's registered providers and every known
     * widget instance, then rebuild each provider in sequence without deleting IDs.
     * Android does not expose launcher-side final rendering acknowledgements.
     */
    private fun faultRefreshWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val handler = Handler(Looper.getMainLooper())
        val installedComponents = runCatching {
            manager.installedProviders.mapNotNull { it.provider }
                .filter { it.packageName == packageName }.toSet()
        }.getOrElse {
            ComboWidgetTrace.logError(this, "FAULT_REFRESH provider registry scan", it)
            emptySet()
        }

        data class ProviderEntry(
            val type: Class<*>,
            val label: String,
            val update: (IntArray) -> Unit
        )
        fun broadcast(type: Class<*>, ids: IntArray) {
            if (ids.isNotEmpty()) sendBroadcast(Intent(this, type).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }
        val entries = listOf(
            ProviderEntry(CheckmarkWidgetProvider::class.java, "打卡组件") { ids -> broadcast(CheckmarkWidgetProvider::class.java, ids) },
            ProviderEntry(DaysSinceLastCheckinWidgetProvider::class.java, "距上次打卡") { ids -> broadcast(DaysSinceLastCheckinWidgetProvider::class.java, ids) },
            ProviderEntry(HistoryWidgetProvider::class.java, "历史组件") { ids -> broadcast(HistoryWidgetProvider::class.java, ids) },
            ProviderEntry(ScoreWidgetProvider::class.java, "分数组件") { ids -> broadcast(ScoreWidgetProvider::class.java, ids) },
            ProviderEntry(StreakWidgetProvider::class.java, "连续组件") { ids -> broadcast(StreakWidgetProvider::class.java, ids) },
            ProviderEntry(FrequencyWidgetProvider::class.java, "频率组件") { ids -> broadcast(FrequencyWidgetProvider::class.java, ids) },
            ProviderEntry(TargetWidgetProvider::class.java, "目标组件") { ids -> broadcast(TargetWidgetProvider::class.java, ids) },
            ProviderEntry(BatchAddWidgetProvider::class.java, "批量添加") { ids -> broadcast(BatchAddWidgetProvider::class.java, ids) },
            ProviderEntry(PictureShortcutWidgetProvider::class.java, "图片快捷") { ids -> broadcast(PictureShortcutWidgetProvider::class.java, ids) },
            ProviderEntry(UnmarkedStreakWidgetProvider::class.java, "未打卡最长") { ids -> broadcast(UnmarkedStreakWidgetProvider::class.java, ids) },
            ProviderEntry(BigClockWidgetProvider::class.java, "大字钟") { ids ->
                if (ids.isNotEmpty()) BigClockWidgetProvider.updateAll(this)
            },
            ProviderEntry(DigitalClockWidgetProvider::class.java, "快捷时钟") { ids ->
                if (ids.isNotEmpty()) DigitalClockWidgetProvider.updateAll(this, manager, ids)
            },
            ProviderEntry(TimeRecordWidgetProvider::class.java, "时间记录") { ids ->
                if (ids.isNotEmpty()) TimeRecordWidgetProvider.updateAll(this)
            },
            ProviderEntry(WeatherWidgetProvider::class.java, "天气组件") { ids ->
                if (ids.isNotEmpty()) {
                    broadcast(WeatherWidgetProvider::class.java, ids)
                    sendBroadcast(Intent(this, WeatherWidgetProvider::class.java)
                        .setAction("org.isoron.habits.action.REFRESH_WEATHER"))
                }
            }
        )

        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(primary())
            setPadding(dp(20), dp(12), dp(20), dp(12))
            text = "正在扫描组件注册信息和实例…"
        }
        val reportHolder = mutableListOf<String>()
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("故障刷新")
            .setView(status)
            .setCancelable(false)
            .setPositiveButton("查看报告") { _, _ ->
                reportHolder.firstOrNull()?.let { showFaultRefreshReport(it) }
            }
            .setNeutralButton("分享报告") { _, _ ->
                reportHolder.firstOrNull()?.let { shareFaultRefreshReport(it) }
            }
            .setNegativeButton("关闭", null)
            .create()
        dialog.show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).isEnabled = false
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).isEnabled = false

        val findings = mutableListOf<String>()
        val updateResults = mutableListOf<String>()
        val failures = mutableListOf<String>()
        var totalInstances = 0
        var index = 0
        ComboWidgetTrace.log(this, "FAULT_REFRESH started providers=${entries.size} registered=${installedComponents.size}")
        entries.forEach { entry ->
            val component = android.content.ComponentName(this, entry.type)
            val registered = component in installedComponents
            val ids = runCatching { manager.getAppWidgetIds(component) }.getOrElse {
                failures.add("${entry.label}：读取实例失败（${it.message ?: it.javaClass.simpleName}）")
                ComboWidgetTrace.logError(this, "FAULT_REFRESH list ids ${entry.label}", it)
                intArrayOf()
            }
            totalInstances += ids.size
            val ownershipErrors = ids.filter { id ->
                runCatching { manager.getAppWidgetInfo(id)?.provider != component }.getOrDefault(true)
            }
            val receiverMetadata = runCatching {
                packageManager.getReceiverInfo(component, android.content.pm.PackageManager.GET_META_DATA)
            }
            val metadataOk = receiverMetadata.getOrNull()?.metaData
                ?.getInt("android.appwidget.provider", 0)?.let { it != 0 } ?: false
            val scanLine = "${entry.label}：注册=${if (registered) "正常" else "未发现"}，实例=${ids.size}，归属异常=${ownershipErrors.size}，配置元数据=${if (metadataOk) "存在" else "未确认"}"
            findings.add(scanLine)
            ComboWidgetTrace.log(this, "FAULT_REFRESH scan ${entry.label} registered=$registered ids=${ids.contentToString()} ownershipErrors=${ownershipErrors} metadataOk=$metadataOk")
        }

        fun next() {
            if (index >= entries.size) {
                ComboWidgetTrace.log(this, "FAULT_REFRESH finished instances=$totalInstances failures=${failures.size}")
                val report = buildString {
                    appendLine("十字习惯｜桌面组件故障刷新报告")
                    appendLine("生成时间：" + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                    appendLine("应用版本：${BuildConfig.INTERNAL_VERSION}")
                    appendLine("设备：${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                    appendLine("系统：Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
                    appendLine("扫描组件类型：${entries.size}")
                    appendLine("涉及组件实例：$totalInstances")
                    appendLine("执行异常：${failures.size}")
                    appendLine()
                    appendLine("一、注册与实例扫描")
                    findings.forEach { appendLine(it) }
                    appendLine()
                    appendLine("二、刷新执行结果")
                    updateResults.forEach { appendLine(it) }
                    appendLine()
                    appendLine("三、未完成项目")
                    if (failures.isEmpty()) appendLine("无") else failures.forEach { appendLine(it) }
                    appendLine()
                    appendLine("四、说明")
                    appendLine("本报告记录应用可观测到的注册、实例归属检查及刷新请求提交情况。Android 不向普通应用提供桌面启动器最终绘制成功回执，因此“请求已提交”不等于桌面已成功显示。")
                }
                reportHolder.clear()
                reportHolder.add(report)
                status.text = "故障刷新处理完毕。\n扫描组件类型：${entries.size}\n涉及组件实例：$totalInstances\n执行异常：${failures.size}\n\n报告已生成。你可以查看报告、分享报告，或直接关闭。"
                dialog.setCancelable(true)
                dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).isEnabled = true
                dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).isEnabled = true
                return
            }
            val entry = entries[index++]
            status.text = "故障刷新中（$index/${entries.size}）\n正在检查并恢复：${entry.label}\n\n逐类扫描、重建视图并等待系统接收…"
            val component = android.content.ComponentName(this, entry.type)
            try {
                val currentIds = manager.getAppWidgetIds(component)
                entry.update(currentIds)
                updateResults.add("${entry.label}：刷新请求已提交（${currentIds.size} 个实例）")
                ComboWidgetTrace.log(this, "FAULT_REFRESH update submitted ${entry.label} ids=${currentIds.contentToString()}")
            } catch (first: Exception) {
                ComboWidgetTrace.logError(this, "FAULT_REFRESH first attempt ${entry.label}", first)
                try {
                    val retryIds = manager.getAppWidgetIds(component)
                    entry.update(retryIds)
                    updateResults.add("${entry.label}：首次执行异常，重试后刷新请求已提交（${retryIds.size} 个实例）")
                    ComboWidgetTrace.log(this, "FAULT_REFRESH retry submitted ${entry.label}")
                } catch (second: Exception) {
                    val reason = second.message ?: second.javaClass.simpleName
                    failures.add("${entry.label}：重试后仍失败（$reason）")
                    updateResults.add("${entry.label}：刷新请求失败")
                    ComboWidgetTrace.logError(this, "FAULT_REFRESH retry failed ${entry.label}", second)
                }
            }
            handler.postDelayed({ next() }, 1400L)
        }
        next()
    }

    private fun showFaultRefreshReport(report: String) {
        val content = TextView(this).apply {
            text = report
            textSize = 12f
            setTextColor(primary())
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("故障刷新报告")
            .setView(android.widget.ScrollView(this).apply {
                addView(content)
                isFillViewport = true
            })
            .setPositiveButton("关闭", null)
            .setNeutralButton("分享报告") { _, _ -> shareFaultRefreshReport(report) }
            .show()
    }

    private fun shareFaultRefreshReport(report: String) {
        runCatching {
            val file = File(cacheDir, "shizi-fault-refresh-report.txt")
            file.writeText(report)
            val uri: Uri = FileProvider.getUriForFile(this, packageName, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "十字习惯桌面组件故障刷新报告")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(contentResolver, "故障刷新报告", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享故障刷新报告"))
        }.onFailure {
            Toast.makeText(this, "生成报告文件失败：${it.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
        }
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
