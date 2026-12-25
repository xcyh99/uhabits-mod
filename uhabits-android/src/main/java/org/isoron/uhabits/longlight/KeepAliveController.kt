package org.isoron.uhabits.longlight

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.appwidget.AppWidgetManager

internal object KeepAliveController {
    private const val PREFS = "changliang_state"
    private const val KEY_MODE = "mode"
    private const val KEY_END_AT = "end_at"
    private const val KEY_ORIGINAL_TIMEOUT = "original_timeout"
    private const val KEY_HAS_ORIGINAL = "has_original"
    private const val KEY_LAST_MODE = "last_mode"
    private const val KEY_LAST_DURATION = "last_duration"
    private const val KEY_AUTO_STOP_SCREEN_OFF = "auto_stop_screen_off"
    private const val REQUEST_ALARM = 701
    const val ACTION_REFRESH = "org.isoron.uhabits.longlight.ACTION_REFRESH_OR_EXPIRE"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(context: Context): String =
        prefs(context).getString(KEY_MODE, KeepAlivePolicy.MODE_OFF) ?: KeepAlivePolicy.MODE_OFF

    fun endAt(context: Context): Long = prefs(context).getLong(KEY_END_AT, 0L)

    fun lastMode(context: Context): String =
        prefs(context).getString(KEY_LAST_MODE, KeepAlivePolicy.MODE_ALWAYS) ?: KeepAlivePolicy.MODE_ALWAYS

    fun lastDurationMillis(context: Context): Long =
        prefs(context).getLong(KEY_LAST_DURATION, 0L)

    fun isActive(context: Context): Boolean = mode(context) != KeepAlivePolicy.MODE_OFF

    fun autoStopOnScreenOff(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_STOP_SCREEN_OFF, true)

    fun setAutoStopOnScreenOff(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_STOP_SCREEN_OFF, enabled).apply()
        if (enabled && isActive(context)) {
            if (!startService(context)) stop(context)
        } else {
            context.stopService(Intent(context, KeepAliveScreenService::class.java))
        }
    }

    fun start(context: Context, mode: String, durationMillis: Long = 0L): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val p = prefs(context)
        if (!p.getBoolean(KEY_HAS_ORIGINAL, false)) {
            val original = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
            p.edit().putInt(KEY_ORIGINAL_TIMEOUT, original).putBoolean(KEY_HAS_ORIGINAL, true).apply()
        }
        val endAt = if (mode == KeepAlivePolicy.MODE_TIMER) System.currentTimeMillis() + durationMillis.coerceAtLeast(60_000L) else 0L
        p.edit().putString(KEY_MODE, mode).putLong(KEY_END_AT, endAt)
            .putString(KEY_LAST_MODE, mode)
            .putLong(KEY_LAST_DURATION, if (mode == KeepAlivePolicy.MODE_TIMER) durationMillis.coerceAtLeast(60_000L) else 0L)
            .apply()
        applyCurrentTimeout(context)
        scheduleNext(context)
        if (autoStopOnScreenOff(context) && !startService(context)) {
            stop(context)
            return false
        }
        updateWidget(context)
        return true
    }

    private fun startService(context: Context): Boolean {
        if (!autoStopOnScreenOff(context) || !isActive(context)) return true
        val intent = Intent(context, KeepAliveScreenService::class.java).setAction(KeepAliveScreenService.ACTION_START)
        return try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop(context: Context, stopService: Boolean = true): Boolean {
        cancelAlarm(context)
        val p = prefs(context)
        val hasOriginal = p.getBoolean(KEY_HAS_ORIGINAL, false)
        var timeoutRestored = !hasOriginal
        if (hasOriginal && Settings.System.canWrite(context)) {
            val original = p.getInt(KEY_ORIGINAL_TIMEOUT, 30_000).coerceAtLeast(1)
            timeoutRestored = runCatching {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, original)
            }.getOrDefault(false)
        }
        p.edit().putString(KEY_MODE, KeepAlivePolicy.MODE_OFF).putLong(KEY_END_AT, 0L)
            .putBoolean(KEY_HAS_ORIGINAL, false)
            .remove(KEY_ORIGINAL_TIMEOUT).commit()
        updateWidget(context)
        if (stopService) context.stopService(Intent(context, KeepAliveScreenService::class.java))
        return timeoutRestored
    }

    fun handleBootCompleted(context: Context) {
        // A reboot always ends a keep-awake session. Preserve the user's last
        // selection, but never restore an active session automatically.
        stop(context)
    }

    fun expireIfNeeded(context: Context) {
        val currentMode = mode(context)
        if (currentMode == KeepAlivePolicy.MODE_TIMER &&
            KeepAlivePolicy.isExpired(endAt(context), System.currentTimeMillis())) {
            stop(context)
        } else {
            updateWidget(context)
        }
    }

    private fun isScreenInteractive(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isInteractive
    }

    fun refreshOrExpire(context: Context) {
        val currentMode = mode(context)
        if (currentMode == KeepAlivePolicy.MODE_OFF) {
            updateWidget(context)
            return
        }
        // A delayed alarm must never revive a session after the display has
        // gone dark and the dynamic SCREEN_OFF receiver was missed.
        if (autoStopOnScreenOff(context) && !isScreenInteractive(context)) {
            stop(context)
            return
        }
        if (!Settings.System.canWrite(context)) {
            updateWidget(context)
            return
        }
        if (currentMode == KeepAlivePolicy.MODE_TIMER &&
            KeepAlivePolicy.isExpired(endAt(context), System.currentTimeMillis())) {
            stop(context)
            return
        }
        applyCurrentTimeout(context)
        scheduleNext(context)
        if (autoStopOnScreenOff(context) && !startService(context)) {
            stop(context)
            return
        }
        updateWidget(context)
    }

    private fun applyCurrentTimeout(context: Context) {
        val p = prefs(context)
        val original = p.getInt(KEY_ORIGINAL_TIMEOUT, 30_000).coerceAtLeast(1)
        val timeout = when (mode(context)) {
            KeepAlivePolicy.MODE_ALWAYS -> Int.MAX_VALUE
            KeepAlivePolicy.MODE_TIMER -> {
                val remaining = (endAt(context) - System.currentTimeMillis()).coerceAtLeast(1L)
                KeepAlivePolicy.timerTimeoutMillis(original, remaining)
            }
            else -> original
        }
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, timeout)
    }

    private fun scheduleNext(context: Context) {
        val currentMode = mode(context)
        if (currentMode == KeepAlivePolicy.MODE_OFF) return
        val whenAt = if (currentMode == KeepAlivePolicy.MODE_TIMER) {
            endAt(context)
        } else {
            KeepAlivePolicy.nextAlwaysRefreshAt(System.currentTimeMillis())
        }
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = alarmIntent(context)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, whenAt, pending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pending)
        }
    }

    private fun cancelAlarm(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(alarmIntent(context))
    }

    private fun alarmIntent(context: Context): PendingIntent {
        val intent = Intent(context, KeepAliveReceiver::class.java).setAction(ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context, REQUEST_ALARM, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun updateWidget(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, KeepAliveWidgetProvider::class.java)
        val ids = manager.getAppWidgetIds(component)
        if (ids.isNotEmpty()) KeepAliveWidgetProvider.update(context, manager, ids)
    }
}
