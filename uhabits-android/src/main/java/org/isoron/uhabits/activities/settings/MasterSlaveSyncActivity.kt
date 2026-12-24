package org.isoron.uhabits.activities.settings

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.database.MasterSlaveSyncManager
import org.isoron.uhabits.database.WebDavSync
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.utils.WebDavCredentialsStore
import org.isoron.uhabits.widgets.MasterSlaveWidgetProvider

class MasterSlaveSyncActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var detailText: TextView
    private lateinit var primaryButton: Button
    private lateinit var becomeMasterButton: Button
    private lateinit var historyButton: Button
    private lateinit var configureButton: Button
    private val manager by lazy { MasterSlaveSyncManager(applicationContext) }
    private var manifest: MasterSlaveSyncManager.Manifest? = null
    private var loadError: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildPage()
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    private fun buildPage() {
        val styled = StyledResources(this)
        val background = styled.getColor(R.attr.contrast0)
        val foreground = styled.getColor(R.attr.contrast100)
        val secondary = styled.getColor(R.attr.contrast60)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(20))
            setBackgroundColor(background)
        }
        val title = TextView(this).apply {
            text = "主副机管理"
            textSize = 22f
            setTextColor(foreground)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        statusText = TextView(this).apply {
            text = "正在读取主机状态……"
            textSize = 18f
            setTextColor(foreground)
            setPadding(0, dp(8), 0, dp(6))
        }
        detailText = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(16))
        }
        primaryButton = makeButton("正在检查……")
        becomeMasterButton = makeButton("设为主机")
        historyButton = makeButton("历史备份与恢复")
        configureButton = makeButton("WebDAV 服务器设置")
        primaryButton.setOnClickListener { onPrimaryAction() }
        becomeMasterButton.setOnClickListener { confirmBecomeMaster() }
        historyButton.setOnClickListener { loadHistory() }
        configureButton.setOnClickListener { openWebDavSettings() }

        root.addView(title)
        root.addView(statusText)
        root.addView(detailText)
        root.addView(primaryButton, matchWidth())
        root.addView(becomeMasterButton, matchWidth())
        root.addView(historyButton, matchWidth())
        root.addView(configureButton, matchWidth())
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun makeButton(label: String) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        minHeight = dp(48)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(9) }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun currentConfig(): WebDavSync.Config? {
        val credentials = WebDavCredentialsStore(this).load()
        if (credentials.server.isBlank() || credentials.username.isBlank() ||
            credentials.password.isBlank()
        ) return null
        return WebDavSync.Config(
            credentials.server,
            credentials.username,
            credentials.password
        )
    }

    private fun refreshState() {
        val config = currentConfig()
        if (config == null) {
            manifest = null
            statusText.text = "尚未配置 WebDAV 服务器"
            detailText.text = "请先填写服务器地址、用户名和密码，再使用主副机同步。"
            primaryButton.text = "先配置服务器"
            primaryButton.isEnabled = true
            becomeMasterButton.visibility = View.GONE
            historyButton.isEnabled = false
            configureButton.visibility = View.VISIBLE
            MasterSlaveWidgetProvider.updateAll(this)
            return
        }
        configureButton.visibility = View.VISIBLE
        primaryButton.isEnabled = false
        Thread {
            val result = runCatching { manager.readManifest(config) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.fold(
                    { current ->
                        manifest = current
                        loadError = null
                        updatePageForManifest(current)
                    },
                    { error ->
                        loadError = error.message ?: "读取服务器状态失败"
                        statusText.text = "服务器状态读取失败"
                        detailText.text = loadError
                        primaryButton.text = "重新检查"
                        primaryButton.isEnabled = true
                        becomeMasterButton.visibility = View.GONE
                        historyButton.isEnabled = false
                    }
                )
                MasterSlaveWidgetProvider.updateAll(this)
            }
        }.start()
    }

    private fun updatePageForManifest(current: MasterSlaveSyncManager.Manifest?) {
        primaryButton.isEnabled = true
        historyButton.isEnabled = current != null
        when {
            current == null -> {
                statusText.text = "尚未设置主机"
                detailText.text = "首次使用时，在这台设备上设为主机。主机数据将成为其他设备的同步来源。"
                primaryButton.text = "设为主机"
                becomeMasterButton.visibility = View.GONE
            }
            current.masterDeviceId == manager.deviceId() -> {
                statusText.text = "当前设备：主机"
                detailText.text = "主机代数：${current.generation}    数据版本：${current.revision}\n最近发布：${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(current.updatedAt))}"
                primaryButton.text = "发布数据"
                becomeMasterButton.visibility = View.GONE
            }
            else -> {
                statusText.text = "当前设备：副机"
                detailText.text = "主机代数：${current.generation}    主机数据版本：${current.revision}\n副机不会向主机反向上传数据。"
                primaryButton.text = "从主机同步"
                becomeMasterButton.visibility = View.VISIBLE
            }
        }
    }

    private fun onPrimaryAction() {
        val config = currentConfig()
        if (config == null) {
            openWebDavSettings()
            return
        }
        val current = manifest
        when {
            loadError != null -> refreshState()
            current == null -> confirmBecomeMaster()
            current.masterDeviceId == manager.deviceId() -> confirmPublish()
            else -> confirmSync()
        }
    }

    private fun confirmBecomeMaster() {
        val config = currentConfig() ?: run { openWebDavSettings(); return }
        AlertDialog.Builder(this)
            .setTitle("设为主机")
            .setMessage("本设备的习惯和打卡数据将成为云端权威版本。其他设备以后同步时，将以本设备的数据为准。是否继续？")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认设为主机") { _, _ ->
                runTask("正在设为主机……") {
                    manager.becomeMaster(config)
                    "本设备已成为主机，初始数据已发布。"
                }
            }
            .show()
    }

    private fun confirmPublish() {
        val config = currentConfig() ?: return
        AlertDialog.Builder(this)
            .setTitle("发布本机数据")
            .setMessage("发布前会保留服务器当前版本。发布成功后，副机将以本机数据为准。是否发布？")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认发布") { _, _ ->
                runTask("正在备份并发布数据……") {
                    val next = manager.publish(config)
                    "发布成功：主机数据版本 ${next.revision}。"
                }
            }
            .show()
    }

    private fun confirmSync() {
        val config = currentConfig() ?: return
        AlertDialog.Builder(this)
            .setTitle("从主机同步")
            .setMessage("同步会用主机的习惯和打卡数据覆盖本机对应数据。覆盖前会自动备份本机数据；APP 将重新启动以安全应用数据。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认同步") { _, _ ->
                runTask("正在下载并校验主机数据……", restartAfter = true) {
                    val result = manager.syncFromMaster(config)
                    "已准备好主机数据版本 ${result.revision}。"
                }
            }
            .show()
    }

    private fun loadHistory() {
        val config = currentConfig() ?: return
        runTask("正在读取云端历史备份……") {
            val files = manager.listHistory(config)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (files.isEmpty()) {
                    Toast.makeText(this, "暂时没有主副机历史版本", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val labels = files.map { file ->
                    buildString {
                        append(file.name)
                        file.modified?.let { append("\n").append(it) }
                    }
                }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("历史备份（最近 ${files.size} 个）")
                    .setItems(labels) { _, which ->
                        val selected = files[which]
                        if (manifest?.masterDeviceId != manager.deviceId()) {
                            Toast.makeText(this, "只有当前主机可以恢复历史版本。副机可以先设为主机，再执行恢复。", Toast.LENGTH_LONG).show()
                        } else {
                            AlertDialog.Builder(this)
                                .setTitle("恢复历史版本")
                                .setMessage("将历史数据恢复为新的主机版本，当前版本不会删除。副机以后同步时会接收恢复后的数据。")
                                .setNegativeButton("取消", null)
                                .setPositiveButton("恢复此版本") { _, _ ->
                                    runTask("正在恢复历史版本……", restartAfter = true) {
                                        manager.restoreHistory(config, selected)
                                        "历史版本已恢复，并已发布为新的主机版本。"
                                    }
                                }
                                .show()
                        }
                    }
                    .setNegativeButton("关闭", null)
                    .show()
            }
            "已读取 ${files.size} 个历史版本。"
        }
    }

    private fun runTask(
        message: String,
        restartAfter: Boolean = false,
        task: () -> String
    ) {
        val progress = ProgressDialog(this).apply {
            setMessage(message)
            setCancelable(false)
            show()
        }
        setButtonsEnabled(false)
        Thread {
            val result = runCatching(task)
            runOnUiThread {
                if (progress.isShowing) progress.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread
                setButtonsEnabled(true)
                result.fold(
                    { success ->
                        Toast.makeText(this, success, Toast.LENGTH_LONG).show()
                        refreshState()
                        if (restartAfter) restartForPendingRestore()
                    },
                    { error ->
                        Toast.makeText(
                            this,
                            error.message ?: "操作失败，原有数据未主动删除",
                            Toast.LENGTH_LONG
                        ).show()
                        refreshState()
                    }
                )
            }
        }.start()
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        primaryButton.isEnabled = enabled
        becomeMasterButton.isEnabled = enabled
        historyButton.isEnabled = enabled
        configureButton.isEnabled = enabled
    }

    private fun openWebDavSettings() {
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .putExtra("open_preference_key", "webDavSync")
        )
    }

    private fun restartForPendingRestore() {
        val restartIntent = Intent(this, ListHabitsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val restart = PendingIntent.getActivity(
            this,
            RESTORE_RESTART_REQUEST,
            restartIntent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 800L, restart)
        finishAffinity()
        Process.killProcess(Process.myPid())
    }

    companion object {
        private const val RESTORE_RESTART_REQUEST = 12101
    }
}
