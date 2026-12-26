package org.isoron.uhabits.receivers

import android.app.job.JobParameters
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.weather.WeatherWidgetProvider
import org.isoron.uhabits.widgets.BatchAddWidgetProvider
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import org.isoron.uhabits.widgets.ComboWidgetTrace
import org.isoron.uhabits.widgets.DesktopWidgetRefreshSettings
import org.isoron.uhabits.widgets.DigitalClockWidgetProvider
import org.isoron.uhabits.widgets.PictureShortcutWidgetProvider
import org.isoron.uhabits.widgets.TimeRecordWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider

/**
 * Runs after package replacement rather than racing the launcher while it is
 * restoring RemoteViews and collection adapters from the previous APK process.
 */
class WidgetRestoreJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val manager = AppWidgetManager.getInstance(this)
        ComboWidgetTrace.log(this, "WIDGET_RESTORE_JOB started")

        runCatching { BigClockWidgetProvider.updateAll(this) }
            .onFailure { ComboWidgetTrace.logError(this, "restore BigClock", it) }
        runCatching {
            val ids = manager.getAppWidgetIds(ComponentName(this, DigitalClockWidgetProvider::class.java))
            DigitalClockWidgetProvider.updateAll(this, manager, ids)
        }.onFailure { ComboWidgetTrace.logError(this, "restore DigitalClock", it) }
        runCatching { TimeRecordWidgetProvider.updateAll(this) }
            .onFailure { ComboWidgetTrace.logError(this, "restore TimeRecord", it) }
        refreshProvider(BatchAddWidgetProvider::class.java, "BatchAdd")
        refreshProvider(PictureShortcutWidgetProvider::class.java, "PictureShortcut")
        refreshProvider(UnmarkedStreakWidgetProvider::class.java, "UnmarkedStreak")
        runCatching {
            sendBroadcast(Intent(this, WeatherWidgetProvider::class.java)
                .setAction("org.isoron.habits.action.REFRESH_WEATHER"))
        }.onFailure { ComboWidgetTrace.logError(this, "restore Weather", it) }

        val updater = (application as HabitsApplication).component.widgetUpdater
        val bootRestore = params.jobId == 11750
        val modeKey = if (bootRestore) DesktopWidgetRefreshSettings.KEY_BOOT_MODE else DesktopWidgetRefreshSettings.KEY_INSTALL_MODE
        // After a device reboot the launcher may retain the widget surface while
        // its RemoteViewsService collection connection is gone. A data-only notify
        // cannot recreate that adapter or its click-intent template. Always rebuild
        // collection RemoteViews on boot; keep the user's selected install mode for
        // package replacement and leave ordinary refresh preferences unchanged.
        val forceFull = bootRestore ||
            DesktopWidgetRefreshSettings.isFullRefresh(this, modeKey, defaultFull = true)
        val reason = if (bootRestore) "boot_completed_collection_rebind" else "package_replaced_delayed_restore"
        ComboWidgetTrace.log(
            this,
            "WIDGET_RESTORE_JOB mode jobId=${params.jobId} bootRestore=${bootRestore} " +
                "forceCollectionRebind=${forceFull}"
        )
        return try {
            updater.updateWidgetsWithRefreshMode(null, reason, forceFull) {
                ComboWidgetTrace.log(
                    this,
                    "WIDGET_RESTORE_JOB core_widget_requests_submitted jobId=${params.jobId} fullRebind=$forceFull"
                )
                jobFinished(params, false)
            }
            true
        } catch (error: Exception) {
            ComboWidgetTrace.logError(this, "restore core widgets", error)
            jobFinished(params, true)
            false
        }
    }

    private fun refreshProvider(provider: Class<*>, label: String) {
        runCatching {
            val manager = AppWidgetManager.getInstance(this)
            val ids = manager.getAppWidgetIds(ComponentName(this, provider))
            if (ids.isNotEmpty()) {
                sendBroadcast(Intent(this, provider).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                })
            }
            ComboWidgetTrace.log(this, "WIDGET_RESTORE_JOB $label ids=${ids.contentToString()}")
        }.onFailure { ComboWidgetTrace.logError(this, "restore $label", it) }
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
