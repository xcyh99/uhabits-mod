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
import org.isoron.uhabits.activities.settings.WidgetFaultRefreshKeepAliveService
import org.isoron.uhabits.widgets.ComboWidgetTrace
import org.isoron.uhabits.widgets.DesktopWidgetRefreshSettings
import org.isoron.uhabits.widgets.StackWidgetType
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
            DesktopWidgetRefreshSettings.MODE_FAULT to "故障刷新",
            DesktopWidgetRefreshSettings.MODE_SIMULATED_RESTART to "模拟重启刷新"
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
        root.addView(actionButton("查看上次故障刷新报告") {
            val savedReport = File(filesDir, "last-fault-refresh-report.txt")
            if (savedReport.isFile) showFaultRefreshReport(savedReport.readText())
            else Toast.makeText(this, "还没有故障刷新报告", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(10) })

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
        when (DesktopWidgetRefreshSettings.mode(this, DesktopWidgetRefreshSettings.KEY_MANUAL_MODE, true)) {
            DesktopWidgetRefreshSettings.MODE_FAULT -> {
                faultRefreshWidgets()
                return
            }
            DesktopWidgetRefreshSettings.MODE_SIMULATED_RESTART, DesktopWidgetRefreshSettings.MODE_RESET -> {
                simulateRestartRefresh()
                return
            }
        }
        val app = application as HabitsApplication
        val manager = AppWidgetManager.getInstance(this)
        ComboWidgetTrace.log(this, "MANUAL_REFRESH start")
        val counts = mutableListOf<String>()
        runCatching {
            val fullRefresh = DesktopWidgetRefreshSettings.isFullRefresh(
                this, DesktopWidgetRefreshSettings.KEY_MANUAL_MODE, defaultFull = true
            )
            // Keep the selected simple/full behavior for ordinary widgets, but always
            // apply the proven boot-restore rebind path to multi-habit collections.
            // A data-only notify can refresh rows but cannot recreate a lost adapter
            // or its click-intent template.
            app.component.widgetUpdater.updateWidgetsWithRefreshMode(
                null, "manual_desktop_refresh", fullRefresh
            ) {
                ComboWidgetTrace.log(
                    this,
                    "MANUAL_REFRESH core_widget_refresh_finished selectedFullMode=$fullRefresh forceCollectionRebind=$fullRefresh"
                )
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
    /**
     * Simulate the app-side portion of a device restart without touching launcher
     * state: synchronously rebuild provider RemoteViews, then reload collection data.
     * Android does not expose an API to restart the launcher or system AppWidgetService.
     * Existing widget IDs, options, positions, images and preferences are preserved.
     */
    private fun simulateRestartRefresh() {
        val manager = AppWidgetManager.getInstance(this)
        val handler = Handler(Looper.getMainLooper())
        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(primary())
            setPadding(dp(20), dp(12), dp(20), dp(12))
            text = "正在准备模拟重启刷新…"
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("模拟重启刷新")
            .setView(status)
            .setCancelable(false)
            .setNegativeButton("后台继续", null)
            .create()
        dialog.show()

        data class Step(val label: String, val action: () -> Int)

        fun providerStep(provider: Class<*>, label: String) = Step(label) {
            val ids = manager.getAppWidgetIds(android.content.ComponentName(this, provider))
            if (ids.isEmpty()) {
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH $label no_instances")
                return@Step 0
            }
            if (org.isoron.uhabits.widgets.BaseWidgetProvider::class.java.isAssignableFrom(provider)) {
                // Wait for app-side RemoteViews construction and updateAppWidget submission.
                val instance = provider.getDeclaredConstructor().newInstance()
                    as org.isoron.uhabits.widgets.BaseWidgetProvider
                val failedIds = instance.refreshNow(this, manager, ids)
                if (failedIds.isNotEmpty()) {
                    throw IllegalStateException("视图重建失败的实例：" + failedIds.joinToString(","))
                }
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH $label ids=" +
                    ids.contentToString() + " synchronous_views_submitted")
            } else {
                sendBroadcast(Intent(this, provider).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                })
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH $label ids=" +
                    ids.contentToString() + " provider_update_broadcast_sent")
            }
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
            providerStep(BigClockWidgetProvider::class.java, "大字钟"),
            providerStep(DigitalClockWidgetProvider::class.java, "快捷时钟"),
            Step("时间记录") {
                val ids = manager.getAppWidgetIds(android.content.ComponentName(this, TimeRecordWidgetProvider::class.java))
                TimeRecordWidgetProvider.updateAll(this)
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH 时间记录 ids=" +
                    ids.contentToString() + " synchronous_update_submitted")
                ids.size
            },
            Step("天气组件") {
                val ids = manager.getAppWidgetIds(android.content.ComponentName(this, WeatherWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    sendBroadcast(Intent(this, WeatherWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    })
                    sendBroadcast(Intent(this, WeatherWidgetProvider::class.java)
                        .setAction("org.isoron.habits.action.REFRESH_WEATHER"))
                }
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH 天气组件 ids=" +
                    ids.contentToString() + " cached_and_forced_refresh_requested")
                ids.size
            },
            Step("组合组件数据服务重载") {
                val adapters = listOf(
                    CheckmarkWidgetProvider::class.java to StackWidgetType.CHECKMARK,
                    FrequencyWidgetProvider::class.java to StackWidgetType.FREQUENCY,
                    ScoreWidgetProvider::class.java to StackWidgetType.SCORE,
                    HistoryWidgetProvider::class.java to StackWidgetType.HISTORY,
                    StreakWidgetProvider::class.java to StackWidgetType.STREAKS,
                    UnmarkedStreakWidgetProvider::class.java to StackWidgetType.UNMARKED_STREAKS,
                    TargetWidgetProvider::class.java to StackWidgetType.TARGET
                )
                val widgetPreferences = (application as HabitsApplication).component.widgetPreferences
                var rebound = 0
                adapters.forEach { (providerClass, widgetType) ->
                    val ids = manager.getAppWidgetIds(android.content.ComponentName(this, providerClass))
                    ids.forEach idLoop@ { id ->
                        if (widgetPreferences.getHabitIdsFromWidgetId(id).size <= 1) return@idLoop
                        val mode = org.isoron.uhabits.widgets.MultiWidgetDisplayMode.fromValue(
                            widgetPreferences.getWidgetDisplayMode(id)
                        )
                        val provider = providerClass.getDeclaredConstructor().newInstance()
                            as org.isoron.uhabits.widgets.BaseWidgetProvider
                        val failedIds = provider.refreshNow(this, manager, intArrayOf(id))
                        if (failedIds.isNotEmpty()) {
                            throw IllegalStateException("${providerClass.simpleName} 组合组件 ${id} 视图重建失败")
                        }
                        val adapterId = StackWidgetType.getCollectionAdapterViewId(mode, widgetType)
                        manager.notifyAppWidgetViewDataChanged(id, adapterId)
                        rebound++
                        ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH collection_rebound widgetId=${id} provider=${providerClass.simpleName} mode=${mode} adapterViewId=${adapterId}")
                    }
                }
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH collection_rebinds=${rebound}")
                rebound
            }
        )

        val failures = mutableListOf<String>()
        var count = 0
        var index = 0
        ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH started phases=provider_rebuild+collection_reload providers=" + steps.size)

        fun next() {
            if (index >= steps.size) {
                ComboWidgetTrace.log(this, "SIMULATED_RESTART_REFRESH completed instances=$count errors=${failures.size}")
                status.text = "模拟重启刷新流程已处理。\n涉及组件实例：" + count +
                    "\n执行异常：" + failures.size +
                    (if (failures.isEmpty()) "" else "\n异常项目：\n" + failures.joinToString("\n")) +
                    "\n\n本流程已完成应用侧视图重建和组合组件数据重载请求；Android/华为桌面不允许普通应用强制重启桌面进程，也不提供最终绘制回执。请返回桌面检查显示结果。"
                dialog.setCancelable(true)
                return
            }
            val step = steps[index]
            index += 1
            status.text = "模拟重启刷新中（" + index + "/" + steps.size + "）\n正在处理：" + step.label +
                "\n\n正在重新提交视图并恢复数据加载…"
            Thread {
                try {
                    val affected = step.action()
                    handler.post {
                        count += affected
                        handler.postDelayed({ next() }, 900L)
                    }
                } catch (firstError: Exception) {
                    ComboWidgetTrace.logError(this, "SIMULATED_RESTART_REFRESH " + step.label, firstError)
                    handler.post {
                        failures.add(step.label + "：" + (firstError.message ?: firstError.javaClass.simpleName))
                        handler.postDelayed({ next() }, 900L)
                    }
                }
            }.start()
        }
        next()
    }

    /**
     * Deep fault recovery: inspect this app's registered providers and every known
     * widget instance, then rebuild each provider in sequence without deleting IDs.
     * Android does not expose launcher-side final rendering acknowledgements.
     */
    /**
     * Discover every AppWidgetProvider in the installed app manifest, inspect
     * every instance, rebuild each provider's views and collection adapters,
     * and retry failures. Existing widget IDs, positions, sizes and settings stay.
     */
    private fun faultRefreshWidgets() {
        // Keep the process alive with a visible foreground-service notification while the user switches apps.
        val keepAliveIntent = Intent(this, WidgetFaultRefreshKeepAliveService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(keepAliveIntent) else startService(keepAliveIntent)
        val manager = AppWidgetManager.getInstance(this)
        val handler = Handler(Looper.getMainLooper())
        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(primary())
            setPadding(dp(20), dp(12), dp(20), dp(12))
            text = "正在全面扫描本应用的桌面组件…"
        }
        val reportHolder = mutableListOf<String>()
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("全量故障刷新")
            .setView(status)
            .setCancelable(false)
            .setPositiveButton("查看报告") { _, _ ->
                reportHolder.firstOrNull()?.let { showFaultRefreshReport(it) }
            }
            .setNeutralButton("分享报告") { _, _ ->
                reportHolder.firstOrNull()?.let { shareFaultRefreshReport(it) }
            }
            .setNegativeButton("后台运行", null)
            .create()
        dialog.show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).isEnabled = false
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).isEnabled = false

        data class ProviderEntry(
            val type: Class<out android.appwidget.AppWidgetProvider>,
            val label: String,
            val component: android.content.ComponentName,
            val metadataResource: Int,
            val registeredWithManager: Boolean,
            val ids: IntArray
        )

        val installedComponents = runCatching {
            manager.installedProviders.mapNotNull { it.provider }
                .filter { it.packageName == packageName }.toSet()
        }.getOrElse {
            ComboWidgetTrace.logError(this, "FAULT_REFRESH installed provider registry", it)
            emptySet()
        }

        val discovered = runCatching {
            packageManager.getPackageInfo(
                packageName,
                android.content.pm.PackageManager.GET_RECEIVERS or
                    android.content.pm.PackageManager.GET_META_DATA
            ).receivers?.toList() ?: emptyList()
        }.onFailure {
            ComboWidgetTrace.logError(this, "FAULT_REFRESH manifest receiver discovery", it)
        }.getOrDefault(emptyList())

        val labels = mapOf(
            "CheckmarkWidgetProvider" to "打卡组件",
            "DaysSinceLastCheckinWidgetProvider" to "距上次打卡",
            "HistoryWidgetProvider" to "历史组件",
            "ScoreWidgetProvider" to "分数组件",
            "StreakWidgetProvider" to "连续组件",
            "FrequencyWidgetProvider" to "频率组件",
            "TargetWidgetProvider" to "目标组件",
            "UnmarkedStreakWidgetProvider" to "未打卡最长",
            "PictureShortcutWidgetProvider" to "图片组件",
            "BatchAddWidgetProvider" to "批量添加组件",
            "BigClockWidgetProvider" to "大字钟",
            "DigitalClockWidgetProvider" to "快捷时间",
            "TimeRecordWidgetProvider" to "时间记录",
            "WeatherWidgetProvider" to "天气组件"
        )

        val entries = discovered.mapNotNull { resolved ->
            val receiver = resolved ?: return@mapNotNull null
            if (receiver.packageName != packageName) return@mapNotNull null
            val metadataResource = receiver.metaData?.getInt("android.appwidget.provider", 0) ?: 0
            if (metadataResource == 0) return@mapNotNull null
            val providerClass = runCatching {
                Class.forName(receiver.name).asSubclass(android.appwidget.AppWidgetProvider::class.java)
            }.getOrElse {
                ComboWidgetTrace.logError(this, "FAULT_REFRESH provider class " + receiver.name, it)
                return@mapNotNull null
            }
            val component = android.content.ComponentName(packageName, receiver.name)
            val ids = runCatching { manager.getAppWidgetIds(component) }.getOrElse {
                ComboWidgetTrace.logError(this, "FAULT_REFRESH get ids " + receiver.name, it)
                intArrayOf()
            }
            ProviderEntry(
                type = providerClass,
                label = labels[providerClass.simpleName] ?: providerClass.simpleName,
                component = component,
                metadataResource = metadataResource,
                registeredWithManager = component in installedComponents,
                ids = ids
            )
        }.distinctBy { it.component.flattenToString() }.sortedBy { it.component.className }

        val manifestComponents = entries.map { it.component }.toSet()
        val systemOnlyComponents = installedComponents.filter { it !in manifestComponents }
        val findings = mutableListOf<String>()
        val updateResults = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val instanceChecks = mutableListOf<String>()
        val instanceFailures = mutableListOf<String>()
        val failedWidgetIds = mutableMapOf<String, IntArray>()
        var totalInstances = 0
        var index = 0

        val serviceOk = runCatching {
            packageManager.getServiceInfo(
                android.content.ComponentName(this, org.isoron.uhabits.widgets.StackWidgetService::class.java),
                0
            )
        }.isSuccess
        findings.add("组合组件数据服务 StackWidgetService：" + if (serviceOk) "已注册" else "未确认")
        if (!serviceOk) failures.add("组合组件数据服务：未能确认 StackWidgetService 注册状态")
        findings.add("系统登记但未匹配到 Manifest Provider 的组件：" +
            if (systemOnlyComponents.isEmpty()) "无" else systemOnlyComponents.joinToString())
        if (systemOnlyComponents.isNotEmpty()) {
            failures.add("系统仍登记有未匹配 Manifest 的 Provider，需进一步检查系统缓存")
        }

        entries.forEach { entry ->
            totalInstances += entry.ids.size
            val metadataOk = runCatching {
                val info = packageManager.getReceiverInfo(
                    entry.component,
                    android.content.pm.PackageManager.GET_META_DATA
                )
                val resourceId = info.metaData?.getInt("android.appwidget.provider", 0) ?: 0
                resourceId == entry.metadataResource && resources.getResourceTypeName(resourceId) == "xml"
            }.getOrDefault(false)
            val ownershipErrors = entry.ids.filter { id ->
                runCatching { manager.getAppWidgetInfo(id)?.provider != entry.component }.getOrDefault(true)
            }
            val sizeProblems = entry.ids.filter { id ->
                runCatching {
                    val options = manager.getAppWidgetOptions(id)
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) <= 0 ||
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) <= 0
                }.getOrDefault(true)
            }
            findings.add(
                entry.label + "：Manifest元数据=" + (if (metadataOk) "正常" else "异常") +
                    "，系统已安装=" + (if (entry.registeredWithManager) "是" else "否") +
                    "，实例=" + entry.ids.size + "，归属异常=" + ownershipErrors.size +
                    "，尺寸异常=" + sizeProblems.size
            )
            if (!metadataOk) failures.add(entry.label + "：AppWidgetProvider 元数据检查异常")
            if (ownershipErrors.isNotEmpty()) failures.add(entry.label + "：" + ownershipErrors.size + " 个实例归属异常")
            if (sizeProblems.isNotEmpty()) failures.add(entry.label + "：" + sizeProblems.size + " 个实例尺寸信息异常")

            when (entry.type) {
                PictureShortcutWidgetProvider::class.java -> {
                    val prefs = getSharedPreferences(PictureShortcutWidgetProvider.PREFS, MODE_PRIVATE)
                    entry.ids.forEach { id ->
                        val imageName = prefs.getString(id.toString() + "_image", null)
                        val imageFile = imageName?.let { File(filesDir, it) }
                        val imageOk = imageFile?.let { file ->
                            file.isFile && file.canRead() && runCatching {
                                val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
                                options.outWidth > 0 && options.outHeight > 0
                            }.getOrDefault(false)
                        } ?: false
                        instanceChecks.add("图片组件实例 " + id + "：图片" +
                            (if (imageOk) "可读取" else if (imageName.isNullOrBlank()) "未配置" else "缺失或无法解码"))
                        if (!imageName.isNullOrBlank() && !imageOk) {
                            failures.add("图片组件实例 " + id + "：已保存的图片文件不存在、不可读或无法解码；原配置保留")
                        }
                    }
                }
                DigitalClockWidgetProvider::class.java -> {
                    val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                    instanceChecks.add("快捷时间：布局模式=" + prefs.getInt("digital_clock_layout_mode", 0) +
                        "；字体及尺寸参数会重新读取")
                }
                BigClockWidgetProvider::class.java -> {
                    entry.ids.forEach { id ->
                        val mode = BigClockWidgetProvider.getSelectedMode(this, id)
                        val group = BigClockWidgetProvider.getSelectedGroup(this, id, mode)
                        instanceChecks.add("大字钟实例 " + id + "：模式=" + mode +
                            "，当前组=" + (group + 1) + "；刷新时执行时间基准迁移并重建显示与闹钟格式任务")
                    }
                }
                WeatherWidgetProvider::class.java -> instanceChecks.add("天气组件：先重建缓存视图，再触发强制数据刷新")
            }
        }

        ComboWidgetTrace.log(this, "FAULT_REFRESH full_scan providers=" + entries.size +
            " installed=" + installedComponents.size + " instances=" + totalInstances)

        fun updateEntry(entry: ProviderEntry): String {
            if (entry.ids.isEmpty()) return "无桌面实例；注册与元数据已检查"
            val provider = entry.type.getDeclaredConstructor().newInstance()
            if (entry.type == WeatherWidgetProvider::class.java) {
                provider.onUpdate(this, manager, entry.ids)
                provider.onReceive(this, Intent(this, WeatherWidgetProvider::class.java)
                    .setAction("org.isoron.habits.action.REFRESH_WEATHER"))
                return "批量重建全部缓存视图，并触发一次全组件强制天气刷新；实例=" + entry.ids.size
            }

            val failed = mutableListOf<Int>()
            var submitted = 0
            entry.ids.forEach { id ->
                try {
                    when (entry.type) {
                        BigClockWidgetProvider::class.java ->
                            provider.onUpdate(this, manager, intArrayOf(id))
                        DigitalClockWidgetProvider::class.java ->
                            DigitalClockWidgetProvider.updateAll(this, manager, intArrayOf(id))
                        PictureShortcutWidgetProvider::class.java ->
                            PictureShortcutWidgetProvider.updateWidget(this, id)
                        TimeRecordWidgetProvider::class.java ->
                            TimeRecordWidgetProvider.updateWidget(this, id)
                        else -> {
                            if (provider is org.isoron.uhabits.widgets.BaseWidgetProvider) {
                                val failedIds = provider.refreshNow(this, manager, intArrayOf(id))
                                if (failedIds.isNotEmpty()) throw IllegalStateException("内部视图生成或提交失败")
                            } else {
                                provider.onUpdate(this, manager, intArrayOf(id))
                            }
                        }
                    }
                    submitted++
                } catch (error: Throwable) {
                    failed.add(id)
                    instanceFailures.add(entry.label + " 实例 " + id + "：" +
                        (error.message ?: error.javaClass.simpleName))
                    ComboWidgetTrace.logError(this, "FAULT_REFRESH instance " + entry.label + " id=" + id, error)
                }
            }


            failedWidgetIds[entry.component.className] = failed.toIntArray()
            if (failed.isNotEmpty()) {
                throw IllegalStateException("实例更新失败 " + failed.joinToString(",") +
                    "；已完成 " + submitted + "/" + entry.ids.size)
            }
            return "逐实例视图重建与更新调用完成，实例=" + submitted
        }

        fun submitFallback(entry: ProviderEntry, reason: String) {
            var submitted = 0
            val targetIds = failedWidgetIds[entry.component.className]
                ?.takeIf { it.isNotEmpty() } ?: entry.ids
            targetIds.forEach { id ->
                runCatching {
                    val isCollection = (application as HabitsApplication)
                        .component.widgetPreferences.getHabitIdsFromWidgetId(id).size > 1
                    if (isCollection) {
                        // Never replace a collection root with widget_error: it drops
                        // the RemoteAdapter and click-intent template. The final rebind
                        // pass below retries the collection without destroying its layout.
                        ComboWidgetTrace.log(this, "FAULT_REFRESH preserve_collection_surface provider=${entry.type.simpleName} widgetId=${id}")
                    } else {
                        val fallback = android.widget.RemoteViews(packageName, R.layout.widget_error)
                        fallback.setTextViewText(R.id.label, "组件暂时无法显示，请打开十字习惯检查")
                        manager.updateAppWidget(id, fallback)
                        submitted++
                    }
                }.onFailure {
                    ComboWidgetTrace.logError(this, "FAULT_REFRESH fallback " + entry.label + " widgetId=" + id, it)
                }
            }
            if (submitted > 0) updateResults.add(entry.label + "：已提交 " + submitted +
                " 个失败实例的安全备用视图；异常：" + reason)
        }

        fun finishReport() {
            val report = buildString {
                appendLine("十字习惯｜全量桌面组件故障刷新报告")
                appendLine("生成时间：" + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                appendLine("应用版本：" + BuildConfig.INTERNAL_VERSION)
                appendLine("设备：" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
                appendLine("系统：Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")")
                appendLine("发现的本应用组件类型：" + entries.size)
                appendLine("组件实例总数：" + totalInstances)
                appendLine("异常/未完成项目：" + failures.size)
                appendLine()
                appendLine("一、全量注册与实例检查")
                findings.forEach { appendLine(it) }
                appendLine()
                appendLine("二、逐实例数据检查")
                if (instanceChecks.isEmpty()) appendLine("无额外专项检查项") else instanceChecks.forEach { appendLine(it) }
                if (instanceFailures.isNotEmpty()) {
                    appendLine()
                    appendLine("逐实例异常明细")
                    instanceFailures.forEach { appendLine(it) }
                }
                appendLine()
                appendLine("三、全量刷新执行结果")
                updateResults.forEach { appendLine(it) }
                appendLine()
                appendLine("四、未完成项目")
                if (failures.isEmpty()) appendLine("应用侧未捕获到执行异常") else failures.forEach { appendLine(it) }
                appendLine()
                appendLine("五、验证边界")
                appendLine("扫描当前安装包 Manifest 声明的全部 AppWidgetProvider，并检查每个已登记实例。应用侧可确认数据检查、视图构建及更新调用；Android/华为桌面不向普通应用提供最终绘制成功回执，仍需回到桌面核对显示。")
                appendLine("不会删除组件 ID、桌面位置、尺寸、图片文件、快捷入口、计时参数或用户配置。")
            }
            reportHolder.clear()
            reportHolder.add(report)
            runCatching { File(filesDir, "last-fault-refresh-report.txt").writeText(report) }
            stopService(Intent(this, WidgetFaultRefreshKeepAliveService::class.java))
            status.text = "全量故障刷新处理完毕。\n组件类型：" + entries.size +
                "\n组件实例：" + totalInstances + "\n异常/未完成：" + failures.size +
                "\n\n报告已生成。可以查看、分享，或直接关闭。"
            dialog.setCancelable(true)
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).isEnabled = true
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).isEnabled = true
            ComboWidgetTrace.log(this, "FAULT_REFRESH completed types=" + entries.size +
                " instances=" + totalInstances + " errors=" + failures.size)
        }

        fun next() {
            if (index >= entries.size) {
                status.text = "故障扫描已完成，正在重新连接组合组件…"
                Thread {
                    val adapterTypes = mapOf(
                        "CheckmarkWidgetProvider" to StackWidgetType.CHECKMARK,
                        "FrequencyWidgetProvider" to StackWidgetType.FREQUENCY,
                        "ScoreWidgetProvider" to StackWidgetType.SCORE,
                        "HistoryWidgetProvider" to StackWidgetType.HISTORY,
                        "StreakWidgetProvider" to StackWidgetType.STREAKS,
                        "UnmarkedStreakWidgetProvider" to StackWidgetType.UNMARKED_STREAKS,
                        "TargetWidgetProvider" to StackWidgetType.TARGET
                    )
                    val widgetPreferences = (application as HabitsApplication).component.widgetPreferences
                    var rebound = 0
                    entries.filter { it.ids.isNotEmpty() && it.type.simpleName in adapterTypes }.forEach { entry ->
                        val widgetType = adapterTypes.getValue(entry.type.simpleName)
                        val provider = entry.type.getDeclaredConstructor().newInstance()
                            as org.isoron.uhabits.widgets.BaseWidgetProvider
                        entry.ids.forEach idLoop@ { id ->
                            if (widgetPreferences.getHabitIdsFromWidgetId(id).size <= 1) return@idLoop
                            runCatching {
                                // Re-submit the collection RemoteViews (adapter + click template)
                                // after the diagnostic scan, then notify the adapter for its mode.
                                val failedIds = provider.refreshNow(this, manager, intArrayOf(id))
                                if (failedIds.isNotEmpty()) throw IllegalStateException("组合视图重建失败")
                                val mode = org.isoron.uhabits.widgets.MultiWidgetDisplayMode.fromValue(
                                    widgetPreferences.getWidgetDisplayMode(id)
                                )
                                val adapterId = StackWidgetType.getCollectionAdapterViewId(mode, widgetType)
                                manager.notifyAppWidgetViewDataChanged(id, adapterId)
                                rebound++
                                ComboWidgetTrace.log(this, "FAULT_REFRESH collection_rebound widgetId=${id} provider=${entry.type.simpleName} mode=${mode} adapterViewId=${adapterId}")
                            }.onFailure {
                                failures.add(entry.label + " 组合实例 " + id + "：最终适配器重建失败（" +
                                    (it.message ?: it.javaClass.simpleName) + "）")
                                ComboWidgetTrace.logError(this, "FAULT_REFRESH final collection rebind widgetId=" + id, it)
                            }
                        }
                    }
                    handler.post {
                        updateResults.add("组合组件：重新提交视图/点击模板并按实际显示模式重建适配器 " +
                            rebound + " 个")
                        finishReport()
                    }
                }.start()
                return
            }

            val entry = entries[index++]
            status.text = "全量故障刷新（" + index + "/" + entries.size + "）\n正在检查并重建：" +
                entry.label + "\n实例数：" + entry.ids.size + "\n\n逐个处理，请耐心等待…"
            Thread {
                try {
                    val result = updateEntry(entry)
                    updateResults.add(entry.label + "：" + result)
                    ComboWidgetTrace.log(this, "FAULT_REFRESH update " + entry.label + ": " + result)
                } catch (first: Throwable) {
                    ComboWidgetTrace.logError(this, "FAULT_REFRESH first pass " + entry.label, first)
                    try {
                        val retryResult = updateEntry(entry)
                        updateResults.add(entry.label + "：首次异常，完整重试后完成；" + retryResult)
                        ComboWidgetTrace.log(this, "FAULT_REFRESH retry " + entry.label + ": " + retryResult)
                    } catch (second: Throwable) {
                        val reason = second.message ?: second.javaClass.simpleName
                        failures.add(entry.label + "：重试后仍失败（" + reason + "）")
                        updateResults.add(entry.label + "：两次执行均未完成")
                        submitFallback(entry, reason)
                        ComboWidgetTrace.logError(this, "FAULT_REFRESH retry failed " + entry.label, second)
                    }
                }
                handler.postDelayed({ next() }, 1800L)
            }.start()
        }

        if (entries.isEmpty()) {
            failures.add("未能从当前安装包 Manifest 发现任何 AppWidgetProvider")
            finishReport()
        } else {
            next()
        }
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
            .setPositiveButton("复制报告") { _, _ -> copyFaultRefreshReport(report) }
            .setNeutralButton("分享报告") { _, _ -> shareFaultRefreshReport(report) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun copyFaultRefreshReport(report: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("十字习惯故障刷新报告", report))
        Toast.makeText(this, "故障刷新报告已复制，可以直接粘贴到聊天里", Toast.LENGTH_LONG).show()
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
