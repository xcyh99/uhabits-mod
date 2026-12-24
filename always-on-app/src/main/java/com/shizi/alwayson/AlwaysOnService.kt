package com.shizi.alwayson

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.provider.Settings.System.SCREEN_OFF_TIMEOUT
import android.widget.Toast

class AlwaysOnService : Service() {
    companion object {
        const val PREFS = "always_on_settings"
        const val KEY_ACTIVE = "active"
        const val KEY_DURATION = "duration_minutes"
        const val ACTION_START = "com.shizi.alwayson.START"
        const val ACTION_STOP = "com.shizi.alwayson.STOP"
        private const val CHANNEL_ID = "always_on_active"
        private const val NOTIFICATION_ID = 7350
    }

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private var originalTimeout: Int? = null
    private var receiverRegistered = false

    private val finishTask = Runnable { stopAndRestore() }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) stopAndRestore()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAndRestore()
            return START_NOT_STICKY
        }
        if (!Settings.System.canWrite(this)) {
            Toast.makeText(this, "请先允许“修改系统设置”权限", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (prefs.getBoolean(KEY_ACTIVE, false)) {
            stopAndRestore()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("屏幕长亮已开启")
            .setContentText("手动熄屏或达到设定时长后自动关闭")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        originalTimeout = runCatching {
            Settings.System.getInt(contentResolver, SCREEN_OFF_TIMEOUT)
        }.getOrNull()
        val minutes = prefs.getInt(KEY_DURATION, 0)
        val timeout = if (minutes <= 0) Int.MAX_VALUE
        else (minutes * 60_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

        val changed = runCatching {
            Settings.System.putInt(contentResolver, SCREEN_OFF_TIMEOUT, timeout)
        }.getOrDefault(false)
        if (!changed) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        prefs.edit()
            .putInt("original_timeout", originalTimeout ?: 60_000)
            .putBoolean(KEY_ACTIVE, true)
            .apply()

        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenReceiver, filter)
        receiverRegistered = true

        if (minutes > 0) handler.postDelayed(finishTask, minutes * 60_000L)
        AlwaysOnWidgetProvider.updateAll(this)
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "屏幕长亮", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun stopAndRestore() {
        handler.removeCallbacks(finishTask)
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        val old = originalTimeout ?: prefs.getInt("original_timeout", -1).takeIf { it > 0 }
        if (old != null && Settings.System.canWrite(this)) {
            runCatching { Settings.System.putInt(contentResolver, SCREEN_OFF_TIMEOUT, old) }
        }
        originalTimeout = null
        prefs.edit().putBoolean(KEY_ACTIVE, false).remove("original_timeout").apply()
        AlwaysOnWidgetProvider.updateAll(this)
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else stopForeground(true)
        stopSelf()
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        handler.removeCallbacks(finishTask)
        if (receiverRegistered) runCatching { unregisterReceiver(screenReceiver) }
        if (prefs.getBoolean(KEY_ACTIVE, false)) {
            val old = originalTimeout ?: prefs.getInt("original_timeout", -1).takeIf { it > 0 }
            if (old != null && Settings.System.canWrite(this)) {
                runCatching { Settings.System.putInt(contentResolver, SCREEN_OFF_TIMEOUT, old) }
            }
            prefs.edit().putBoolean(KEY_ACTIVE, false).remove("original_timeout").apply()
            AlwaysOnWidgetProvider.updateAll(this)
        }
        super.onDestroy()
    }
}
