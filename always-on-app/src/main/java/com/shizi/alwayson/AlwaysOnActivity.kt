package com.shizi.alwayson

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class AlwaysOnActivity : Activity() {
    private val prefs by lazy { getSharedPreferences(AlwaysOnService.PREFS, MODE_PRIVATE) }
    private lateinit var minutesInput: EditText
    private lateinit var status: TextView
    private lateinit var modeGroup: RadioGroup

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "长亮"
        val dark = (resources.configuration.uiMode and 0x30) == 0x20
        val foreground = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) 0xFFCCCCCC.toInt() else 0xFF555555.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
            setBackgroundColor(if (dark) 0xFF191B1F.toInt() else 0xFFF5F6F8.toInt())
        }

        root.addView(TextView(this).apply {
            text = "长亮"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(foreground)
        })
        root.addView(TextView(this).apply {
            text = "让屏幕按设定时长保持亮起。按电源键手动熄屏时，会自动结束长亮并恢复原来的息屏时间。"
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, dp(8), 0, dp(22))
        })

        root.addView(sectionTitle("长亮时间", foreground))
        modeGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val saved = prefs.getInt(AlwaysOnService.KEY_DURATION, 0)
        modeGroup.addView(RadioButton(this).apply {
            id = ID_ALWAYS
            text = "一直亮"
            isChecked = saved == 0
            setTextColor(foreground)
        })
        modeGroup.addView(RadioButton(this).apply {
            id = ID_CUSTOM
            text = "几分钟"
            isChecked = saved > 0
            setTextColor(foreground)
        })
        modeGroup.addView(RadioButton(this).apply {
            id = ID_OFF
            text = "关闭"
            isChecked = !prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false) && prefs.getInt(AlwaysOnService.KEY_DURATION, 0) == -1
            setTextColor(foreground)
        })
        root.addView(modeGroup)

        minutesInput = EditText(this).apply {
            hint = "输入分钟数（1–1440）"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(if (saved > 0) saved.toString() else "30")
            setTextColor(foreground)
            isEnabled = saved > 0
        }
        root.addView(minutesInput, LinearLayout.LayoutParams(-1, dp(52)))
        modeGroup.setOnCheckedChangeListener { _, id ->
            when (id) {
                ID_ALWAYS -> saveDuration(0)
                ID_CUSTOM -> saveDuration(minutesInput.text.toString().toIntOrNull()?.coerceIn(1, 1440) ?: 30)
                ID_OFF -> {
                    prefs.edit().putInt(AlwaysOnService.KEY_DURATION, -1).apply()
                    if (prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)) stopLongOn()
                    AlwaysOnWidgetProvider.updateAll(this)
                }
            }
            minutesInput.isEnabled = id == ID_CUSTOM
        }
        minutesInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus && modeGroup.checkedRadioButtonId == ID_CUSTOM) {
                val value = minutesInput.text.toString().toIntOrNull()
                if (value == null || value !in 1..1440) {
                    minutesInput.error = "请输入 1–1440 之间的分钟数"
                } else saveDuration(value)
            }
        }

        root.addView(sectionTitle("使用方式", foreground).apply { setPadding(0, dp(18), 0, dp(8)) })
        root.addView(actionButton("开启长亮") {
            if (prefs.getInt(AlwaysOnService.KEY_DURATION, 0) == -1) {
                prefs.edit().putInt(AlwaysOnService.KEY_DURATION, 0).apply()
            }
            startLongOn()
        })
        root.addView(actionButton("关闭长亮") { stopLongOn() })
        root.addView(actionButton("添加桌面组件（1×1）") { pinWidget() })

        root.addView(sectionTitle("本机适配", foreground).apply { setPadding(0, dp(22), 0, dp(8)) })
        val device = detectDevice()
        root.addView(TextView(this).apply {
            text = "${device.first} · ${Build.MODEL}\n${device.second}"
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(10))
        })
        status = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
        }
        root.addView(status)
        root.addView(actionButton("打开本机电池 / 后台管理设置") { openBatterySettings() })
        root.addView(actionButton("打开应用权限设置") {
            runCatching {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun sectionTitle(value: String, color: Int) = TextView(this).apply {
        text = value
        textSize = 17f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(7) }
    }

    private fun saveDuration(value: Int) {
        val wasActive = prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)
        prefs.edit().putInt(AlwaysOnService.KEY_DURATION, value).apply()
        AlwaysOnWidgetProvider.updateAll(this)
        if (wasActive) {
            startService(Intent(this, AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_STOP))
            startForegroundService(Intent(this, AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_START))
        }
    }

    private fun startLongOn() {
        if (!Settings.System.canWrite(this)) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }.onFailure {
                Toast.makeText(this, "请在系统设置中允许修改系统设置", Toast.LENGTH_LONG).show()
            }
            return
        }
        val minutes = prefs.getInt(AlwaysOnService.KEY_DURATION, 0)
        if (minutes == -1) prefs.edit().putInt(AlwaysOnService.KEY_DURATION, 0).apply()
        runCatching {
            startForegroundService(Intent(this, AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_START))
        }.onFailure {
            Toast.makeText(this, "启动失败，请检查系统权限和后台运行设置", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopLongOn() {
        runCatching {
            startService(Intent(this, AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_STOP))
        }
        prefs.edit().putInt(AlwaysOnService.KEY_DURATION, prefs.getInt(AlwaysOnService.KEY_DURATION, 0)).apply()
        AlwaysOnWidgetProvider.updateAll(this)
    }

    private fun pinWidget() {
        val manager = AppWidgetManager.getInstance(this)
        if (Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(ComponentName(this, AlwaysOnWidgetProvider::class.java), null, null)
        } else {
            Toast.makeText(this, "请在桌面长按空白处，从组件列表添加“长亮”", Toast.LENGTH_LONG).show()
        }
    }

    private fun detectDevice(): Pair<String, String> {
        val maker = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        val name = when {
            maker.contains("huawei") || brand.contains("huawei") -> "华为设备"
            maker.contains("honor") || brand.contains("honor") -> "荣耀设备"
            maker.contains("xiaomi") || brand.contains("redmi") || maker.contains("redmi") -> "小米设备"
            maker.contains("oppo") || brand.contains("oppo") || brand.contains("realme") -> "OPPO / realme 设备"
            maker.contains("vivo") || brand.contains("vivo") || brand.contains("iqoo") -> "vivo / iQOO 设备"
            else -> "通用 Android 设备"
        }
        val advice = when {
            name == "华为设备" -> "建议在手机管家中允许自启动、后台活动，并将本应用加入电池优化白名单。"
            name == "荣耀设备" -> "建议在系统管家或应用启动管理中允许自启动、后台运行，并检查电池优化限制。"
            name == "小米设备" -> "建议允许自启动，将省电策略设为无限制，并允许后台运行。"
            name.startsWith("OPPO") -> "建议允许自启动和后台活动，并关闭本应用的后台耗电限制。"
            name.startsWith("vivo") -> "建议允许自启动和后台高耗电运行，并检查睡眠待机优化。"
            else -> "建议允许后台运行，并将本应用加入电池优化白名单。"
        }
        return name to advice
    }

    private fun openBatterySettings() {
        val pm = getSystemService(PowerManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 23 && !pm.isIgnoringBatteryOptimizations(packageName)) {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) {
            val write = Settings.System.canWrite(this)
            val pm = getSystemService(PowerManager::class.java)
            val battery = Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(packageName)
            status.text = "修改系统设置：" + (if (write) "已授权" else "未授权（长亮必需）") +
                "\n电池优化豁免：" + (if (battery) "已允许" else "未允许（建议开启）")
        }
    }

    companion object {
        private const val ID_ALWAYS = 100
        private const val ID_CUSTOM = 101
        private const val ID_OFF = 102
    }
}
