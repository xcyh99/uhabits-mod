package org.isoron.uhabits.notifications

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.Calendar
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.BigClockActivity
import org.isoron.uhabits.widgets.BigClockWidgetProvider

/** One global completion path for all three Big Clock countdown groups. */
class BigClockAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_STOP_ALERT) {
            stopAlert(context)
            return
        }
        checkCountdown(context, (intent?.getIntExtra(EXTRA_GROUP, 0) ?: 0).coerceIn(0, 2), true)
    }

    companion object {
        const val KEY_VIBRATION_ENABLED = "down_alarm_vibration_enabled"
        const val KEY_VIBRATION_DURATION = "down_alarm_vibration_duration_ms"
        const val KEY_VIBRATION_AMPLITUDE = "down_alarm_vibration_amplitude"
        const val KEY_AFTER_ZERO_MODE = "down_after_zero_mode"
        const val KEY_SOUND_ENABLED = "down_alarm_sound_enabled"
        const val KEY_SOUND_URI = "down_alarm_sound_uri"
        const val KEY_SOUND_DURATION_SECONDS = "down_alarm_sound_duration_seconds"
        const val KEY_SOUND_VOLUME = "down_alarm_sound_volume"
        const val KEY_ALERT_ACTIVE = "down_alarm_alert_active"
        const val ACTION_STOP_ALERT = "org.isoron.uhabits.action.STOP_BIG_CLOCK_ALARM_ALERT"

        fun soundEnabledKey(group: Int): String = "down_alarm_sound_group_" + (group.coerceIn(0, 2) + 1) + "_enabled"

        fun playSound(context: Context, durationSeconds: Int? = null, volume: Int? = null) {
            val prefs = context.getSharedPreferences(BigClockActivity.PREFS, Context.MODE_PRIVATE)
            BigClockAlarmSoundService.play(
                context,
                prefs.getString(KEY_SOUND_URI, null),
                durationSeconds ?: prefs.getInt(KEY_SOUND_DURATION_SECONDS, 30),
                volume ?: prefs.getInt(KEY_SOUND_VOLUME, 70)
            )
        }

        fun stopSound(context: Context) {
            BigClockAlarmSoundService.stop(context)
        }

        /** Stops this reminder's sound and vibration without changing any timer state. */
        fun stopAlert(context: Context) {
            val prefs = context.getSharedPreferences(BigClockActivity.PREFS, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_ALERT_ACTIVE, false).apply()
            BigClockAlarmSoundService.stop(context)
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                    context.getSystemService(VibratorManager::class.java).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                vibrator.cancel()
            } catch (_: Exception) {}
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            (0..2).forEach { manager.cancel(NOTIFICATION_BASE + it) }
            BigClockWidgetProvider.updateAll(context)
            runCatching {
                context.startService(Intent(context, org.isoron.uhabits.activities.settings.FloatingTimerService::class.java)
                    .setAction(org.isoron.uhabits.activities.settings.FloatingTimerService.ACTION_REFRESH))
            }
        }
        private const val CHANNEL = "big_clock_countdown_silent"
        private const val REQUEST_BASE = 7321
        private const val NOTIFICATION_BASE = 7320

        fun vibrateNow(context: Context, durationMs: Int, amplitude: Int) {
            if (durationMs <= 0) return
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                    context.getSystemService(VibratorManager::class.java).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                if (!vibrator.hasVibrator()) return
                val duration = durationMs.coerceIn(100, 5000).toLong()
                val strength = amplitude.coerceIn(1, 255)
                if (Build.VERSION.SDK_INT >= 26) {
                    if (vibrator.hasAmplitudeControl()) {
                        vibrator.vibrate(VibrationEffect.createOneShot(duration, strength))
                    } else {
                        // Devices without amplitude control still get real intensity steps:
                        // vary the on/off duty cycle while keeping the selected total duration.
                        val onDuration = (8L + strength * 72L / 255L).coerceIn(8L, 80L)
                        val offDuration = 100L - onDuration
                        val timings = mutableListOf<Long>()
                        val amplitudes = mutableListOf<Int>()
                        var remaining = duration
                        while (remaining > 0L) {
                            val pulse = minOf(onDuration, remaining)
                            timings.add(pulse)
                            amplitudes.add(VibrationEffect.DEFAULT_AMPLITUDE)
                            remaining -= pulse
                            if (remaining > 0L) {
                                val gap = minOf(offDuration, remaining)
                                timings.add(gap)
                                amplitudes.add(0)
                                remaining -= gap
                            }
                        }
                        vibrator.vibrate(VibrationEffect.createWaveform(
                            timings.toLongArray(), amplitudes.toIntArray(), -1
                        ))
                    }
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(duration)
                }
            } catch (_: Exception) {}
        }

        fun schedule(context: Context, group: Int, delayMs: Long) {
            val index = group.coerceIn(0, 2)
            cancel(context, index)
            if (delayMs <= 0L) {
                checkCountdown(context, index)
                return
            }
            val intent = Intent(context, BigClockAlarmReceiver::class.java)
                .putExtra(EXTRA_GROUP, index)
                .setData(android.net.Uri.parse("bigclock://countdown/" + index))
            val pending = PendingIntent.getBroadcast(
                context, REQUEST_BASE + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val trigger = System.currentTimeMillis() + delayMs
            try {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } catch (_: SecurityException) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            }
        }

        fun cancel(context: Context) {
            (0..2).forEach { cancel(context, it) }
        }

        fun cancel(context: Context, group: Int) {
            val index = group.coerceIn(0, 2)
            val intent = Intent(context, BigClockAlarmReceiver::class.java)
                .putExtra(EXTRA_GROUP, index)
                .setData(android.net.Uri.parse("bigclock://countdown/" + index))
            val pending = PendingIntent.getBroadcast(
                context, REQUEST_BASE + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        }

        /** Shared completion handler: safe from page, full-screen, widget and alarm paths. */
        fun checkCountdown(context: Context, group: Int, rescheduleIfPending: Boolean = false) {
            org.isoron.uhabits.notifications.BigClockTimebase.migrateLegacyAnchors(context)
            val index = group.coerceIn(0, 2)
            val suffix = index + 1
            val prefs = context.getSharedPreferences(BigClockActivity.PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean("down_running_" + suffix, false)) return
            val base = prefs.getLong("down_base_" + suffix, prefs.getLong("down_duration_" + suffix, 0L))
            val anchor = prefs.getLong("down_anchor_" + suffix, 0L)
            val elapsed = (System.currentTimeMillis() - anchor).coerceAtLeast(0L)
            val remaining = base - elapsed
            if (remaining > 0L) {
                if (rescheduleIfPending) schedule(context, index, remaining)
                return
            }

            val targetAt = prefs.getLong("down_target_at_" + suffix, 0L)
            val token = if (targetAt > 0L) targetAt else anchor
            val alreadyAlerted = prefs.getLong("down_alert_token_" + suffix, Long.MIN_VALUE) == token
            val afterZero = prefs.getInt(KEY_AFTER_ZERO_MODE, 0).coerceIn(0, 1)
            if (!alreadyAlerted) {
                prefs.edit().putLong("down_alert_token_" + suffix, token).apply()
                if (prefs.getBoolean(KEY_VIBRATION_ENABLED, true)) {
                    vibrateNow(context,
                        prefs.getInt(KEY_VIBRATION_DURATION, 1000),
                        prefs.getInt(KEY_VIBRATION_AMPLITUDE, 128))
                }
                if (prefs.getBoolean(KEY_SOUND_ENABLED, false) &&
                    prefs.getBoolean(soundEnabledKey(index), false)) {
                    prefs.edit().putBoolean(KEY_ALERT_ACTIVE, true).apply()
                    playSound(context)
                }
                postCompletionNotification(context, index)
            }
            val cycleMode = prefs.getString("down_cycle_mode_" + suffix, "off") ?: "off"
            val cycleMasterEnabled = prefs.getBoolean("down_cycle_master_enabled", false)
            if (!alreadyAlerted && cycleMasterEnabled && cycleMode != "off") {
                val now = System.currentTimeMillis()
                val nextTarget: Long
                val nextDuration: Long
                if (cycleMode == "duration") {
                    nextDuration = prefs.getLong("down_duration_" + suffix, 0L).takeIf { it > 0L } ?: base.coerceAtLeast(0L)
                    if (nextDuration <= 0L) return
                    nextTarget = now + nextDuration
                } else {
                    val calendar = Calendar.getInstance().apply {
                        timeInMillis = if (targetAt > 0L) targetAt else now
                        do { add(Calendar.DAY_OF_MONTH, 1) } while (timeInMillis <= now)
                    }
                    nextTarget = calendar.timeInMillis
                    nextDuration = (nextTarget - now).coerceAtLeast(1L)
                }
                prefs.edit()
                    .putInt("down_cycle_count_" + suffix, prefs.getInt("down_cycle_count_" + suffix, 0) + 1)
                    .putLong("down_target_at_" + suffix, nextTarget)
                    .putLong("down_base_" + suffix, nextDuration)
                    .putLong("down_anchor_" + suffix, now)
                    .putLong("down_alert_token_" + suffix, Long.MIN_VALUE)
                    .putBoolean("down_running_" + suffix, true)
                    .apply()
                schedule(context, index, nextDuration)
                BigClockWidgetProvider.updateAll(context)
                runCatching {
                    context.startService(Intent(context, org.isoron.uhabits.activities.settings.FloatingTimerService::class.java)
                        .setAction(org.isoron.uhabits.activities.settings.FloatingTimerService.ACTION_REFRESH))
                }
                return
            }
            if (afterZero == 0) {
                prefs.edit().putLong("down_base_" + suffix, 0L)
                    .putBoolean("down_running_" + suffix, false).apply()
            }
            if (!alreadyAlerted || afterZero == 0) BigClockWidgetProvider.updateAll(context)
        }

        private fun postCompletionNotification(context: Context, group: Int) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = NotificationChannel(CHANNEL, "大字钟倒计时提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    enableVibration(false)
                    setSound(null, null)
                }
                manager.createNotificationChannel(channel)
            }
            val notification = if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("大字钟倒计时结束")
                    .setContentText("第" + (group + 1) + "组倒计时已到")
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_ALARM).build()
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("大字钟倒计时结束")
                    .setContentText("第" + (group + 1) + "组倒计时已到")
                    .setAutoCancel(true).build()
            }
            runCatching { manager.notify(NOTIFICATION_BASE + group, notification) }
        }

        private const val EXTRA_GROUP = "big_clock_countdown_group"
    }
}
