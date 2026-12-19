package org.isoron.uhabits.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.isoron.uhabits.R

/** Foreground playback keeps countdown alarm audio alive while the app is in the background. */
class BigClockAlarmSoundService : Service() {
    private var ringtone: Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { stopPlayback() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopPlayback()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_PLAY) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        stopCurrentTone()
        val seconds = intent.getIntExtra(EXTRA_DURATION_SECONDS, 30).coerceIn(0, 3600)
        val volume = intent.getIntExtra(EXTRA_VOLUME, 70).coerceIn(0, 100) / 100f
        val uri = intent.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        try {
            val tone = RingtoneManager.getRingtone(this, uri)
                ?: RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            if (tone == null) {
                stopPlayback()
                stopSelf(startId)
                return START_NOT_STICKY
            }
            tone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= 28) {
                tone.isLooping = true
                tone.volume = volume
            }
            ringtone = tone
            tone.play()
            if (seconds > 0) handler.postDelayed(stopRunnable, seconds * 1000L)
        } catch (_: Exception) {
            stopPlayback()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "大字钟闹钟声音", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, BigClockAlarmReceiver::class.java)
            .setAction(BigClockAlarmReceiver.ACTION_STOP_ALERT)
        val stopPending = PendingIntent.getBroadcast(
            this, 7402, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("大字钟倒计时提醒")
            .setContentText("正在播放提醒声音")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "停止声音", stopPending).build())
            .build()
    }

    private fun stopCurrentTone() {
        handler.removeCallbacks(stopRunnable)
        runCatching { ringtone?.stop() }
        ringtone = null
    }

    private fun stopPlayback() {
        stopCurrentTone()
        val prefs = getSharedPreferences(
            org.isoron.uhabits.activities.settings.BigClockActivity.PREFS, Context.MODE_PRIVATE
        )
        if (prefs.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)) {
            prefs.edit().putBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false).apply()
            org.isoron.uhabits.widgets.BigClockWidgetProvider.updateAll(this)
            runCatching {
                startService(Intent(this, org.isoron.uhabits.activities.settings.FloatingTimerService::class.java)
                    .setAction(org.isoron.uhabits.activities.settings.FloatingTimerService.ACTION_REFRESH))
            }
        }
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopCurrentTone()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLAY = "org.isoron.uhabits.action.PLAY_BIG_CLOCK_ALARM_SOUND"
        const val ACTION_STOP = "org.isoron.uhabits.action.STOP_BIG_CLOCK_ALARM_SOUND"
        const val EXTRA_URI = "sound_uri"
        const val EXTRA_DURATION_SECONDS = "duration_seconds"
        const val EXTRA_VOLUME = "volume"
        private const val CHANNEL_ID = "big_clock_alarm_sound"
        private const val NOTIFICATION_ID = 7401

        fun play(context: Context, uri: String?, durationSeconds: Int, volume: Int) {
            val intent = Intent(context, BigClockAlarmSoundService::class.java)
                .setAction(ACTION_PLAY)
                .putExtra(EXTRA_URI, uri)
                .putExtra(EXTRA_DURATION_SECONDS, durationSeconds.coerceIn(0, 3600))
                .putExtra(EXTRA_VOLUME, volume.coerceIn(0, 100))
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, BigClockAlarmSoundService::class.java).setAction(ACTION_STOP))
        }
    }
}
