package org.isoron.uhabits.activities.settings

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.widgets.AlwaysOnWidgetProvider

class AlwaysOnSettingsActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences(AlwaysOnService.PREFS, MODE_PRIVATE) }
    private lateinit var duration: EditText
    private lateinit var status: TextView
    private lateinit var group: RadioGroup

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "桌面长亮设置"

        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val fg = if (dark) Color.WHITE else Color.BLACK
        val sub = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }

        root.addView(TextView(this).apply {
            text = "桌面长亮设置"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(fg)
        })
        root.addView(TextView(this).apply {
            text = "点亮灯泡后保持屏幕亮起。手动按电源键熄屏时，长亮自动取消。"
            textSize = 14f
            setTextColor(sub)
            setPadding(0, dp(8), 0, dp(12))
        })
        root.addView(TextView(this).apply {
            text = "长亮时长"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(fg)
        })

        group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val saved = prefs.getInt(AlwaysOnService.KEY_DURATION, 0)
        group.addView(RadioButton(this).apply {
            text = "一直亮"
            id = ID_ALWAYS
            isChecked = saved == 0
            setTextColor(fg)
        })
        group.addView(RadioButton(this).apply {
            text = "自定义分钟数"
            id = ID_CUSTOM
            isChecked = saved > 0
            setTextColor(fg)
        })
        root.addView(group)

        duration = EditText(this).apply {
            hint = "输入分钟数，例如 30"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(if (saved > 0) saved.toString() else "30")
            setTextColor(fg)
            isEnabled = saved > 0
        }
        root.addView(duration, LinearLayout.LayoutParams(-1, dp(48)))

        // Duration changes are saved immediately; there is no separate Save button.
        group.setOnCheckedChangeListener { _, checkedId ->
            duration.isEnabled = checkedId == ID_CUSTOM
            if (checkedId == ID_ALWAYS) {
                prefs.edit().putInt(AlwaysOnService.KEY_DURATION, 0).apply()
                AlwaysOnWidgetProvider.updateAll(this)
            } else {
                saveCustomDurationIfValid()
            }
        }
        duration.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (group.checkedRadioButtonId == ID_CUSTOM) saveCustomDurationIfValid()
            }
        })

        root.addView(TextView(this).apply {
            text = "权限与后台运行"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(fg)
            setPadding(0, dp(18), 0, dp(6))
        })
        status = TextView(this).apply {
            textSize = 13f
            setTextColor(sub)
        }
        root.addView(status)

        fun button(label: String, action: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        }

        button("授权：修改系统设置") {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }.onFailure {
                Toast.makeText(this, "无法打开系统授权页面，请到应用权限中允许“修改系统设置”", Toast.LENGTH_LONG).show()
            }
        }
        button("电池优化设置") {
            val pm = getSystemService(PowerManager::class.java)
            val intent = if (android.os.Build.VERSION.SDK_INT >= 23 && !pm.isIgnoringBatteryOptimizations(packageName)) {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            } else {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            }
            runCatching { startActivity(intent) }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }
        }
        button("华为自启动 / 后台运行设置") {
            openHuaweiStartupSettings()
        }
        button("添加长亮桌面组件") {
            val manager = android.appwidget.AppWidgetManager.getInstance(this)
            if (manager.isRequestPinAppWidgetSupported) {
                manager.requestPinAppWidget(ComponentName(this, AlwaysOnWidgetProvider::class.java), null, null)
            } else {
                Toast.makeText(this, "请到桌面长按空白处添加“桌面长亮”", Toast.LENGTH_LONG).show()
            }
        }

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun saveCustomDurationIfValid() {
        val minutes = duration.text.toString().toIntOrNull()
        if (minutes != null && minutes in 1..1440) {
            prefs.edit().putInt(AlwaysOnService.KEY_DURATION, minutes).apply()
            AlwaysOnWidgetProvider.updateAll(this)
        }
    }

    private fun openHuaweiStartupSettings() {
        val candidates = listOf(
            Intent().setComponent(ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
            )),
            Intent().setComponent(ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
            )),
            Intent().setComponent(ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.optimize.bootstart.BootStartActivity"
            ))
        )

        // Huawei changes these internal activity names between EMUI/HarmonyOS releases.
        for (candidate in candidates) {
            try {
                candidate.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivity(candidate)
                return
            } catch (_: Exception) {
                // Try the next known Huawei entry point.
            }
        }

        // A package launch intent is safer than starting an unavailable explicit activity.
        try {
            val managerLaunch = packageManager.getLaunchIntentForPackage("com.huawei.systemmanager")
            if (managerLaunch != null) {
                managerLaunch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivity(managerLaunch)
                Toast.makeText(this, "请在手机管家中进入应用启动管理，允许本应用自启动和后台运行", Toast.LENGTH_LONG).show()
                return
            }
        } catch (_: Exception) {
            // Fall through to this app's system details page.
        }

        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            Toast.makeText(this, "请在应用详情中允许后台运行；自启动管理可在手机管家中设置", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(this, "未能打开华为后台管理，请从系统设置或手机管家中手动设置", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) {
            val write = Settings.System.canWrite(this)
            val pm = getSystemService(PowerManager::class.java)
            val battery = android.os.Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(packageName)
            status.text = "修改系统设置：" + (if (write) "已授权" else "未授权（必需）") +
                "\n电池优化豁免：" + (if (battery) "已允许" else "未允许（建议）") +
                "\n后台自启动：请在华为手机管家中允许本应用自启动和后台运行。"
        }
    }

    companion object {
        private const val ID_ALWAYS = 100
        private const val ID_CUSTOM = 101
    }
}
