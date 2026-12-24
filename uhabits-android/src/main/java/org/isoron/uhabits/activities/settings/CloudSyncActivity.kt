package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.preference.PreferenceManager
import org.isoron.uhabits.core.sync.SyncConflictMode
import org.isoron.uhabits.database.WebDavAutoSyncWorker
import org.isoron.uhabits.database.IncrementalSyncJournal
import org.isoron.uhabits.database.WebDavSync
import org.isoron.uhabits.utils.WebDavCredentialsStore
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList

class CloudSyncActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var enabledSwitch: SwitchCompat
    private lateinit var conflictModeSummary: TextView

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
            bottomMargin = dp(10)
        })

        root.addView(TextView(this).apply {
            text = "冲突智能处理"
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(4), 0, dp(4))
        })
        conflictModeSummary = TextView(this).apply {
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(conflictModeSummary)
        root.addView(Button(this).apply {
            text = "设置冲突处理方式"
            setOnClickListener { showConflictModeDialog() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(18)
        })

        root.addView(Button(this).apply {
            text = "查看待处理冲突"
            setOnClickListener { showPendingConflicts() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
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

        root.addView(Button(this).apply {
            text = "查看同步设备"
            setOnClickListener { showSyncDevices() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10)
        })

        root.addView(TextView(this).apply {
            text = "自动同步仅交换习惯项目与打卡记录：各设备独立上传增量操作日志，按设备游标补收，删除以明确标记传播；设置、大字钟、时间记录和桌面组件不参与同步。原有手动 WebDAV 备份与恢复保持独立。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(18), 0, 0)
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
        refreshStatus()
        refreshConflictModeSummary()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshConflictModeSummary()
        if (::enabledSwitch.isInitialized && enabledSwitch.isChecked) {
            WebDavAutoSyncWorker.syncNow(this)
        }
    }



    private fun showSyncDevices() {
        android.widget.Toast.makeText(this, "正在读取云端设备列表……", android.widget.Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val credentials = WebDavCredentialsStore(applicationContext).load()
                require(credentials.server.startsWith("https://") &&
                    credentials.username.isNotBlank() && credentials.password.isNotBlank()
                ) { "请先配置 WebDAV 账号" }
                val config = WebDavSync.Config(
                    credentials.server,
                    credentials.username,
                    credentials.password
                )
                val transport = WebDavSync(applicationContext)
                val journal = IncrementalSyncJournal(applicationContext)
                val localId = journal.deviceId()
                val ids = (
                    transport.listSyncBatchFiles(config).map { it.deviceId } +
                        transport.listSyncAckDeviceIds(config) +
                        localId
                    ).distinct().sorted()
                val lines = ids.map { id ->
                    val ack = if (id == localId) null else transport.downloadSyncAck(config, id)
                    val name = if (id == localId) "本设备" else ack?.deviceName ?: "设备"
                    val lastSync = ack?.updatedAt?.takeIf { it > 0L }?.let {
                        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                            .format(java.util.Date(it))
                    } ?: if (id == localId) "当前设备" else "尚未发布状态"
                    "$name\n设备标识：$id\n最近确认：$lastSync"
                }
                runOnUiThread {
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("同步设备（${ids.size}）")
                        .setMessage(lines.joinToString("\n\n"))
                        .setPositiveButton("关闭", null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    android.widget.Toast.makeText(
                        this,
                        error.message ?: "读取设备列表失败",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun showPendingConflicts() {
        try {
            val journal = IncrementalSyncJournal(this)
            val conflicts = journal.pendingConflicts()
            if (conflicts.isEmpty()) {
                android.widget.Toast.makeText(this, "目前没有待处理冲突", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            val labels = conflicts.map { item ->
                val type = if (item.optString("entity_type") == "habit") "习惯" else "打卡"
                "$type · ${item.optString("entity_key")} · ${item.optString("conflict_kind")}"
            }.toTypedArray()
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("待处理冲突（${conflicts.size}）")
                .setItems(labels) { _, index ->
                    showConflictDetail(journal, conflicts[index])
                }
                .setNegativeButton("关闭", null)
                .show()
        } catch (error: Exception) {
            android.widget.Toast.makeText(
                this,
                error.message ?: "读取冲突列表失败",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showConflictDetail(
        journal: IncrementalSyncJournal,
        conflict: org.json.JSONObject
    ) {
        val local = conflict.optJSONObject("local_payload") ?: org.json.JSONObject()
        val remote = conflict.optJSONObject("remote_payload") ?: org.json.JSONObject()
        val message = buildString {
            append("冲突类型：").append(conflict.optString("conflict_kind")).append("\n")
            append("数据对象：").append(conflict.optString("entity_type")).append("\n\n")
            append("【本机版本】\n")
            append(if (local.length() == 0) "本机没有对应版本" else local.toString(2))
            append("\n\n【另一设备版本】\n")
            append(remote.toString(2))
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("冲突详情")
            .setMessage(message)
            .setPositiveButton("采用另一设备版本") { _, _ ->
                try {
                    journal.resolveConflict(conflict.getString("conflict_id"), keepRemote = true)
                    refreshHabitData()
                    android.widget.Toast.makeText(this, "已采用另一设备版本", android.widget.Toast.LENGTH_SHORT).show()
                    refreshStatus()
                } catch (error: Exception) {
                    android.widget.Toast.makeText(this, error.message ?: "处理失败", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        if (local.length() > 0) {
            dialog.setNegativeButton("保留本机版本") { _, _ ->
                try {
                    journal.resolveConflict(conflict.getString("conflict_id"), keepRemote = false)
                    refreshHabitData()
                    android.widget.Toast.makeText(this, "已保留本机版本", android.widget.Toast.LENGTH_SHORT).show()
                    refreshStatus()
                } catch (error: Exception) {
                    android.widget.Toast.makeText(this, error.message ?: "处理失败", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        } else {
            dialog.setNegativeButton("暂不处理", null)
        }
        dialog.show()
    }

    private fun refreshHabitData() {
        val habitList = (application as org.isoron.uhabits.HabitsApplication)
            .component.habitList
        (habitList as? SQLiteHabitList)?.reload()
    }

    private fun refreshConflictModeSummary() {
        if (!::conflictModeSummary.isInitialized) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val mode = SyncConflictMode.fromStoredValue(
            prefs.getString(
                WebDavAutoSyncWorker.KEY_CONFLICT_MODE,
                SyncConflictMode.SMART_AUTO.storedValue
            )
        )
        conflictModeSummary.text = when (mode) {
            SyncConflictMode.SMART_AUTO ->
                "智能自动处理（默认）：独立新增自动合并；相同记录去重；真正冲突和旧习惯匹配交由你确认。"
            SyncConflictMode.MANUAL_CONFIRM ->
                "全部手动确认：发现新增数据或冲突时暂停自动合并，先由你检查后再处理。"
            SyncConflictMode.CONSERVATIVE ->
                "保守保护模式：只自动合并已有共同习惯的独立打卡；新增习惯及关联记录先暂停等待确认。"
        }
    }

    private fun showConflictModeDialog() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val modes = SyncConflictMode.values()
        val labels = arrayOf("智能自动处理（推荐）", "全部手动确认", "保守保护模式")
        val current = SyncConflictMode.fromStoredValue(
            prefs.getString(
                WebDavAutoSyncWorker.KEY_CONFLICT_MODE,
                SyncConflictMode.SMART_AUTO.storedValue
            )
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("冲突处理方式")
            .setSingleChoiceItems(labels, modes.indexOf(current)) { dialog, which ->
                prefs.edit()
                    .putString(WebDavAutoSyncWorker.KEY_CONFLICT_MODE, modes[which].storedValue)
                    .apply()
                refreshConflictModeSummary()
                dialog.dismiss()
                if (enabledSwitch.isChecked) {
                    WebDavAutoSyncWorker.syncNow(this)
                    status.text = "冲突处理方式已更新，正在按新规则检查同步数据……"
                }
            }
            .setNegativeButton("取消", null)
            .show()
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
