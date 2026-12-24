package org.isoron.uhabits.activities.habits.list

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.os.Process
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.database.MasterSlaveSyncManager
import org.isoron.uhabits.database.WebDavSync
import org.isoron.uhabits.utils.WebDavCredentialsStore
import org.isoron.uhabits.widgets.MasterSlaveWidgetProvider
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Checks once per app process whether the cloud master has published a newer
 * database. The user is asked before a slave replaces its local data.
 */
object MasterSlaveSyncPrompt {
    private val checkedThisProcess = AtomicBoolean(false)

    fun check(activity: Activity) {
        val credentials = runCatching { WebDavCredentialsStore(activity).load() }.getOrNull()
            ?: return
        if (credentials.server.isBlank() || credentials.username.isBlank() ||
            credentials.password.isBlank()
        ) return
        if (!checkedThisProcess.compareAndSet(false, true)) return

        val config = WebDavSync.Config(
            credentials.server,
            credentials.username,
            credentials.password
        )
        val manager = MasterSlaveSyncManager(activity.applicationContext)
        Thread {
            val result = runCatching {
                val manifest = manager.readManifest(config)
                manifest?.takeIf { manager.needsSync(it) }
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                MasterSlaveWidgetProvider.updateAll(activity)
                val update = result.getOrNull() ?: return@runOnUiThread
                AlertDialog.Builder(activity)
                    .setTitle("主机有新数据")
                    .setMessage(
                        "主机已发布新的习惯和打卡数据（版本 ${update.revision}）。" +
                            "同步前会自动备份本机数据，是否现在同步？"
                    )
                    .setNegativeButton("稍后", null)
                    .setPositiveButton("现在同步") { _, _ ->
                        syncAndRestart(activity, manager, config)
                    }
                    .show()
            }
        }.start()
    }

    private fun syncAndRestart(
        activity: Activity,
        manager: MasterSlaveSyncManager,
        config: WebDavSync.Config
    ) {
        val progress = ProgressDialog(activity).apply {
            setMessage("正在下载并校验主机数据……")
            setCancelable(false)
            show()
        }
        Thread {
            val result = runCatching { manager.syncFromMaster(config) }
            activity.runOnUiThread {
                if (progress.isShowing) progress.dismiss()
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                result.fold(
                    {
                        Toast.makeText(
                            activity,
                            "主机数据已准备完成，APP 即将重新启动。",
                            Toast.LENGTH_LONG
                        ).show()
                        restart(activity)
                    },
                    { error ->
                        Toast.makeText(
                            activity,
                            error.message ?: "同步失败，本机数据未被替换",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }
        }.start()
    }

    private fun restart(activity: Activity) {
        val restartIntent = Intent(activity, ListHabitsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val pending = PendingIntent.getActivity(
            activity,
            REQUEST_RESTART,
            restartIntent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = activity.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 800L, pending)
        activity.finishAffinity()
        Process.killProcess(Process.myPid())
    }

    private const val REQUEST_RESTART = 12102
}
