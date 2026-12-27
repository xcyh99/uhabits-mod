package org.isoron.uhabits.receivers

import android.app.job.JobParameters
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.longlight.KeepAliveWidgetProvider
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

        val preRefreshFailures = mutableListOf<String>()
        fun runRestoreStep(label: String, action: () -> Unit) {
            runCatching(action).onFailure {
                preRefreshFailures += label
                ComboWidgetTrace.logError(this, "restore $label", it)
            }
        }
        runRestoreStep("BigClock") { BigClockWidgetProvider.updateAll(this) }
        runRestoreStep("DigitalClock") {
            val ids = manager.getAppWidgetIds(ComponentName(this, DigitalClockWidgetProvider::class.java))
            DigitalClockWidgetProvider.updateAll(this, manager, ids)
        }
        runRestoreStep("TimeRecord") { TimeRecordWidgetProvider.updateAll(this) }
        runRestoreStep("BatchAdd") { refreshProvider(BatchAddWidgetProvider::class.java, "BatchAdd") }
        runRestoreStep("PictureShortcut") { refreshProvider(PictureShortcutWidgetProvider::class.java, "PictureShortcut") }
        runRestoreStep("UnmarkedStreak") { refreshProvider(UnmarkedStreakWidgetProvider::class.java, "UnmarkedStreak") }
        runRestoreStep("Weather") {
            sendBroadcast(Intent(this, WeatherWidgetProvider::class.java)
                .setAction("org.isoron.habits.action.REFRESH_WEATHER"))
        }
        // The long-light tile is also an AppWidgetProvider. It is outside the
        // habit WidgetUpdater batch, so rebuild it explicitly during a full
        // install/boot restore instead of leaving its old RemoteViews on screen.
        runRestoreStep("KeepAlive") {
            refreshProvider(KeepAliveWidgetProvider::class.java, "KeepAlive")
        }

        val updater = (application as HabitsApplication).component.widgetUpdater
        val bootRestore = params.jobId == 11750
        val modeKey = if (bootRestore) DesktopWidgetRefreshSettings.KEY_BOOT_MODE else DesktopWidgetRefreshSettings.KEY_INSTALL_MODE
        val selectedMode = DesktopWidgetRefreshSettings.mode(this, modeKey, defaultFull = true)
        val reason = if (bootRestore) "boot_completed_selected_mode" else "package_replaced_selected_mode"
        ComboWidgetTrace.log(
            this,
            "WIDGET_RESTORE_JOB mode jobId=${params.jobId} bootRestore=${bootRestore} selectedMode=${selectedMode}"
        )
        return try {
            val onComplete = {
                ComboWidgetTrace.log(
                    this,
                    "WIDGET_RESTORE_JOB core_widget_refresh_finished jobId=${params.jobId} selectedMode=$selectedMode"
                )
            }
            val onResult: (Boolean) -> Unit = { coreSucceeded ->
                val allSucceeded = coreSucceeded && preRefreshFailures.isEmpty()
                ComboWidgetTrace.log(
                    this,
                    "WIDGET_RESTORE_JOB batch_result jobId=${params.jobId} success=$allSucceeded " +
                        "preRefreshFailures=${preRefreshFailures.joinToString(",").ifEmpty { "none" }}"
                )
                jobFinished(params, !allSucceeded)
            }
            if (bootRestore) {
                // Keep the user's selected boot refresh strategy.
                updater.updateWidgetsWithMode(null, reason, selectedMode, onComplete, onResult)
            } else {
                // On APK replacement, force collection adapter rebinding even when
                // the daily/install preference is "simple". The old factory may have
                // retained a pre-upgrade HABIT_IDS snapshot that data-only refresh
                // cannot replace.
                updater.updateWidgetsWithRefreshMode(
                    null, reason, true, onComplete, onResult
                )
            }
            true
        } catch (error: Exception) {
            ComboWidgetTrace.logError(this, "restore core widgets", error)
            jobFinished(params, true)
            false
        }
    }

    private fun refreshProvider(provider: Class<*>, label: String) {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, provider))
        if (ids.isNotEmpty()) {
            sendBroadcast(Intent(this, provider).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }
        ComboWidgetTrace.log(this, "WIDGET_RESTORE_JOB $label ids=${ids.contentToString()}")
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
