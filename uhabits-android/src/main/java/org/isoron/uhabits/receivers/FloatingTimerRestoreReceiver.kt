package org.isoron.uhabits.receivers

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import org.isoron.uhabits.activities.settings.FloatingTimerService
import org.isoron.uhabits.widgets.ComboWidgetTrace
import org.isoron.uhabits.widgets.DesktopWidgetRefreshSettings

/**
 * Restores visible floating clocks immediately and schedules widget reconstruction
 * after the launcher has had time to settle following an in-place APK replacement.
 */
class FloatingTimerRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_MY_PACKAGE_REPLACED && action != Intent.ACTION_BOOT_COMPLETED) return

        when (action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> scheduleWidgetRestore(context, boot = false)
            Intent.ACTION_BOOT_COMPLETED -> scheduleWidgetRestore(context, boot = true)
        }

        // Floating windows additionally require overlay permission; widget rebuilding does not.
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

    private fun scheduleWidgetRestore(context: Context, boot: Boolean) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val component = ComponentName(context, WidgetRestoreJobService::class.java)
        val delay = if (boot) {
            DesktopWidgetRefreshSettings.delayMillis(context, DesktopWidgetRefreshSettings.KEY_BOOT_DELAY_SECONDS, 30)
        } else {
            DesktopWidgetRefreshSettings.delayMillis(context, DesktopWidgetRefreshSettings.KEY_INSTALL_DELAY_SECONDS, 15)
        }
        val jobId = if (boot) 11750 else 11749
        val job = JobInfo.Builder(jobId, component)
            .setMinimumLatency(delay)
            .setOverrideDeadline(delay + 45_000L)
            .setPersisted(true)
            .build()
        val result = scheduler.schedule(job)
        ComboWidgetTrace.log(
            context,
            "${if (boot) "BOOT_COMPLETED" else "PACKAGE_REPLACED"} widget_restore_job_scheduled " +
                "result=$result jobId=$jobId delayMs=$delay"
        )
    }
}
