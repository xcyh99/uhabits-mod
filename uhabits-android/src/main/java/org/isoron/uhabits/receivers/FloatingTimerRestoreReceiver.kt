package org.isoron.uhabits.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import org.isoron.uhabits.activities.settings.FloatingTimerService

/**
 * Recreates persisted floating-clock windows after an in-place application update.
 * Only clocks explicitly saved as visible are restored.
 */
class FloatingTimerRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED && intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Settings.canDrawOverlays(context)) return

        val prefs = context.getSharedPreferences("floating_timer_multi", Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("ids", emptySet()).orEmpty()
        val hasVisibleClock = ids.any { id -> prefs.getBoolean("clock_${id}_visible", false) }
        if (!hasVisibleClock) return

        val serviceIntent = Intent(context, FloatingTimerService::class.java)
            .setAction(FloatingTimerService.ACTION_REFRESH)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }
}
