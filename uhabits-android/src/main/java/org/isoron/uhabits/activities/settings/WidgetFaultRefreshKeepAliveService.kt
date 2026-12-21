package org.isoron.uhabits.activities.settings

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Holds a visible foreground-service slot while a user-started widget recovery
 * is running, so switching to another app does not leave the work hosted only
 * by a background Activity.
 */
class WidgetFaultRefreshKeepAliveService : Service() {
    companion object {
        private const val CHANNEL_ID = "widget_fault_recovery"
        private const val NOTIFICATION_ID = 7341
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "桌面组件故障恢复",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "用户主动发起的桌面组件后台检查与恢复进度" }
            )
        }
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("十字习惯正在恢复桌面组件")
            .setContentText("故障刷新正在后台逐项检查和重建组件；可以切换到其他应用")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }
}
