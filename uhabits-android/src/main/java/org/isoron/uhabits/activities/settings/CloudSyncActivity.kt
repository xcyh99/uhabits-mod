package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.preference.PreferenceManager
import org.isoron.uhabits.database.WebDavAutoSyncWorker

class CloudSyncActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var enabledSwitch: SwitchCompat
    private lateinit var conflictModeGroup: RadioGroup
    private lateinit var foregroundSpeedGroup: RadioGroup

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as org.isoron.uhabits.HabitsApplication).component.preferences.let {
            org.isoron.uhabits.activities.AndroidThemeSwitcher(this, it).apply()
        }
        title = "云同步"

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val dark = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "多设备自动同步"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        root.addView(TextView(this).apply {
            text = "使用同一个 InfiniCLOUD（原 TeraCloud）WebDAV 账号，让不同设备自动交换习惯项目和打卡记录。原有手动备份与恢复功能保持不变。"
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, dp(10), 0, dp(18))
        })

        enabledSwitch = SwitchCompat(this).apply {
            text = "开启自动同步"
            textSize = 16f
            setTextColor(primary)
            isChecked = PreferenceManager.getDefaultSharedPreferences(this@CloudSyncActivity)
                .getBoolean(WebDavAutoSyncWorker.KEY_ENABLED, false)
            setOnCheckedChangeListener { _, checked ->
                WebDavAutoSyncWorker.setEnabled(this@CloudSyncActivity, checked)
                refreshStatus()
            }
        }
        root.addView(enabledSwitch, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(18)
        })

        root.addView(TextView(this).apply {
            text = "前台智能同步速度"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "十字习惯处于前台时，按所选间隔自动检查；没有变化不上传。退出前台后停止高频检查，后台仍保留约15分钟一次的系统补偿任务。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })
        foregroundSpeedGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val speedPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val savedSpeed = speedPrefs.getString(WebDavAutoSyncWorker.KEY_FOREGROUND_SPEED, WebDavAutoSyncWorker.SPEED_BALANCED)
            ?: WebDavAutoSyncWorker.SPEED_BALANCED
        val speedOptions = listOf(
            WebDavAutoSyncWorker.SPEED_FAST to "极速——约每5秒发起一次检查，资源消耗较高",
            WebDavAutoSyncWorker.SPEED_BALANCED to "均衡（默认）——约每1分钟检查一次",
            WebDavAutoSyncWorker.SPEED_ECO to "省资源——约每5分钟检查一次"
        )
        speedOptions.forEachIndexed { index, option ->
            foregroundSpeedGroup.addView(RadioButton(this).apply {
                id = 8200 + index
                tag = option.first
                text = option.second
                textSize = 14f
                setTextColor(primary)
                isChecked = option.first == savedSpeed
                setPadding(0, dp(3), 0, dp(3))
            })
        }
        foregroundSpeedGroup.setOnCheckedChangeListener { group, checkedId ->
            val selected = group.findViewById<RadioButton>(checkedId)?.tag as? String
                ?: WebDavAutoSyncWorker.SPEED_BALANCED
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString(WebDavAutoSyncWorker.KEY_FOREGROUND_SPEED, selected)
                .apply()
            if (::enabledSwitch.isInitialized && enabledSwitch.isChecked) {
                WebDavAutoSyncWorker.syncNow(this)
            }
        }
        root.addView(foregroundSpeedGroup, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(18)
        })
        root.addView(TextView(this).apply {
            text = "冲突智能处理"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, 0, 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "选择不同设备的数据发生修改或删除时，自动同步采用的处理方式。默认优先安全合并；无法可靠判断时不会静默覆盖。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })
        conflictModeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val savedMode = PreferenceManager.getDefaultSharedPreferences(this)
            .getString(WebDavAutoSyncWorker.KEY_CONFLICT_MODE, WebDavAutoSyncWorker.MODE_SMART)
            ?: WebDavAutoSyncWorker.MODE_SMART
        val modeOptions = listOf(
            WebDavAutoSyncWorker.MODE_SMART to "智能自动处理（默认）——安全变更自动合并，真实冲突暂停",
            WebDavAutoSyncWorker.MODE_MANUAL to "全部手动确认——只要存在数据差异就暂停",
            WebDavAutoSyncWorker.MODE_CONSERVATIVE to "保守保护模式——允许新增合并，既有数据修改或删除暂停"
        )
        modeOptions.forEachIndexed { index, option ->
            conflictModeGroup.addView(RadioButton(this).apply {
                id = 8100 + index
                tag = option.first
                text = option.second
                textSize = 14f
                setTextColor(primary)
                isChecked = option.first == savedMode
                setPadding(0, dp(3), 0, dp(3))
            })
        }
        conflictModeGroup.setOnCheckedChangeListener { group, checkedId ->
            val selected = group.findViewById<RadioButton>(checkedId)?.tag as? String
                ?: WebDavAutoSyncWorker.MODE_SMART
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString(WebDavAutoSyncWorker.KEY_CONFLICT_MODE, selected)
                .apply()
            if (::enabledSwitch.isInitialized && enabledSwitch.isChecked) {
                WebDavAutoSyncWorker.syncNow(this)
            }
        }
        root.addView(conflictModeGroup, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(18)
        })

        root.addView(TextView(this).apply {
            text = "同步状态"
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        status = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, dp(6), 0, dp(18))
        }
        root.addView(status)

        root.addView(Button(this).apply {
            text = "配置 WebDAV 账号"
            setOnClickListener {
                startActivity(
                    Intent(this@CloudSyncActivity, SettingsActivity::class.java)
                        .putExtra("open_preference_key", "webDavSync")
                )
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        root.addView(Button(this).apply {
            text = "立即同步"
            setOnClickListener {
                if (!enabledSwitch.isChecked) {
                    android.widget.Toast.makeText(
                        this@CloudSyncActivity, "请先开启自动同步", android.widget.Toast.LENGTH_SHORT
                    ).show()
                } else {
                    WebDavAutoSyncWorker.syncNow(this@CloudSyncActivity)
                    status.text = "已提交同步任务，等待网络执行……"
                }
            }
        }, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "自动同步使用完整数据库快照，不使用增量操作日志。每台设备保留一份可覆盖的完整快照；设备两两同步时另存一份共同基准快照，用于识别修改和删除。当前自动合并范围为习惯项目与打卡记录；时间记录、软件设置及桌面组件配置暂不参与多设备自动合并。前台按上方速度设置自动检查；退出前台后停止高频检查。后台仍由系统约每15分钟执行一次补偿检查；打开APP时也会立即检查。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(18), 0, 0)
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        if (::enabledSwitch.isInitialized && enabledSwitch.isChecked) {
            WebDavAutoSyncWorker.syncNow(this)
        }
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val message = prefs.getString(WebDavAutoSyncWorker.KEY_STATUS, null)
            ?: "尚未同步。请先配置 WebDAV 账号，再开启自动同步。"
        val timestamp = prefs.getLong(WebDavAutoSyncWorker.KEY_STATUS_TIME, 0L)
        val time = if (timestamp > 0L) {
            java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date(timestamp))
        } else "暂无"
        status.text = "$message\n最近状态时间：$time"
    }
}
