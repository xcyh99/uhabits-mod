package org.isoron.uhabits.longlight

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder

class KeepAliveScreenService : Service() {
    companion object {
        const val ACTION_START = "com.shizi.changliang.SCREEN_SERVICE_START"
        private const val CHANNEL_ID = "changliang_screen_keep"
        private const val NOTIFICATION_ID = 7350
    }

    private var receiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF &&
                KeepAlivePolicy.shouldStopForScreenOff(
                    KeepAliveController.autoStopOnScreenOff(this@KeepAliveScreenService),
                    KeepAliveController.isActive(this@KeepAliveScreenService)
                )
            ) {
                // ACTION_SCREEN_OFF itself is the signal. Do not second-guess it
                // with a timing-sensitive PowerManager.isInteractive check.
                KeepAliveController.stop(this@KeepAliveScreenService)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            createNotificationChannel()
            val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
                else {
                    @Suppress("DEPRECATION")
                    Notification.Builder(this)
                }
            val notification = builder
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("长亮已开启")
                .setContentText("熄屏时自动关闭长亮")
                .setOngoing(true)
                .build()
            startForeground(NOTIFICATION_ID, notification)

            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(screenOffReceiver, filter)
            }
            receiverRegistered = true
            val powerManager = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            if (!powerManager.isInteractive && KeepAliveController.isActive(this)) {
                KeepAliveController.stop(this)
            }
        } catch (_: Exception) {
            KeepAliveController.stop(this)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val powerManager = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        if (!powerManager.isInteractive ||
            !KeepAliveController.isActive(this) ||
            !KeepAliveController.autoStopOnScreenOff(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "长亮运行状态", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            receiverRegistered = false
        }
        stopForegroundCompat()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
