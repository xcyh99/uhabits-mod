/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import me.tatarka.inject.annotations.Inject
import org.isoron.platform.time.DateUtils
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.preferences.WidgetPreferences
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.inject.AppContext
import org.isoron.uhabits.intents.IntentScheduler
import java.util.concurrent.atomic.AtomicLong

/**
 * A WidgetUpdater listens to the commands being executed by the application and
 * updates the home-screen widgets accordingly.
 */
@Inject
class WidgetUpdater(
    @AppContext private val context: Context,
    private val commandRunner: CommandRunner,
    private val taskRunner: TaskRunner,
    private val widgetPrefs: WidgetPreferences,
    private val intentScheduler: IntentScheduler,
    private val preferences: Preferences
) : CommandRunner.Listener {

    private val updateCallSequence = AtomicLong(0)

    override fun onCommandFinished(command: Command) {
        val reason = "command:${command.javaClass.simpleName}"
        ComboWidgetTrace.log(
            context,
            "WidgetUpdater onCommandFinished command=${command.javaClass.name} " +
                "modifiedHabitId=${(command as? CreateRepetitionCommand)?.habit?.id ?: "all"}"
        )
        if (command is CreateRepetitionCommand) {
            updateWidgets(command.habit.id, reason)
        } else {
            updateWidgets(null, reason)
        }
    }

    /**
     * Instructs the updater to start listening to commands. If any relevant
     * commands are executed after this method is called, the corresponding
     * widgets will get updated.
     */
    fun startListening() {
        commandRunner.addListener(this)
    }

    /**
     * Instructs the updater to stop listening to commands. Every command
     * executed after this method is called will be ignored by the updater.
     */
    fun stopListening() {
        commandRunner.removeListener(this)
    }

    fun scheduleStartDayWidgetUpdate() {
        val timestamp = DateUtils.getStartOfTomorrowWithOffset(preferences.midnightDelayHours, 0)
        val result = intentScheduler.scheduleWidgetUpdate(timestamp)
        ComboWidgetTrace.log(
            context,
            "WidgetUpdater scheduled logical-day refresh timestamp=$timestamp midnightDelayHours=${preferences.midnightDelayHours} result=$result"
        )
    }

    fun updateWidgets(
        modifiedHabitId: Long?,
        reason: String = "explicit",
        onComplete: (() -> Unit)? = null
    ) {
        val fullRefresh = DesktopWidgetRefreshSettings.isFullRefresh(
            context, DesktopWidgetRefreshSettings.KEY_DAILY_MODE, defaultFull = false
        )
        updateWidgetsWithRefreshMode(modifiedHabitId, reason, fullRefresh, onComplete)
    }

    /** Refreshes core widgets using the selected mode for a specific lifecycle scenario. */
    fun updateWidgetsWithRefreshMode(
        modifiedHabitId: Long?,
        reason: String,
        forceRebindCollections: Boolean,
        onComplete: (() -> Unit)? = null
    ) {
        // Capture the synchronous caller before work is dispatched to TaskRunner.
        // This identifies the exact Activity, command callback, or other code path
        // that requested a broad widget refresh.
        val callId = updateCallSequence.incrementAndGet()
        val callerStack = Throwable().stackTrace
            .drop(1)
            .take(10)
            .joinToString(" <- ") {
                "${it.className}.${it.methodName}:${it.lineNumber}"
            }
        ComboWidgetTrace.log(
            context,
            "WidgetUpdater updateWidgets scheduled callId=${callId} reason=${reason} " +
                "modifiedHabitId=${modifiedHabitId ?: "all"} callerStack=${callerStack}"
        )
        taskRunner.execute {
            try {
                updateWidgets(modifiedHabitId, CheckmarkWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
                updateWidgets(modifiedHabitId, DaysSinceLastCheckinWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
                updateWidgets(modifiedHabitId, HistoryWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
                updateWidgets(modifiedHabitId, ScoreWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
                updateWidgets(modifiedHabitId, StreakWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
                updateWidgets(modifiedHabitId, FrequencyWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
                updateWidgets(modifiedHabitId, TargetWidgetProvider::class.java, reason = reason, forceRebindCollections = forceRebindCollections)
            } finally {
                onComplete?.invoke()
            }
        }
    }

    /**
     * Refresh widgets when the app returns to the foreground. The ordinary
     * resume path follows the user's daily refresh mode; the simplified mode
     * keeps multi-habit collections untouched to avoid unnecessary rebinding.
     */
    fun updateWidgetsOnResume(logicalDayChanged: Boolean) {
        val reason = if (logicalDayChanged) "activity_resume_logical_day_changed" else "activity_resume_ordinary"
        ComboWidgetTrace.log(context, "WidgetUpdater updateWidgetsOnResume reason=${reason} logicalDayChanged=${logicalDayChanged}")
        if (logicalDayChanged) {
            updateWidgets(null, reason)
            return
        }
        val fullRefresh = DesktopWidgetRefreshSettings.isFullRefresh(
            context, DesktopWidgetRefreshSettings.KEY_DAILY_MODE, defaultFull = false
        )
        val skipCollections = !fullRefresh
        taskRunner.execute {
            updateWidgets(null, CheckmarkWidgetProvider::class.java, skipMultiHabitCollections = skipCollections, reason = reason, forceRebindCollections = fullRefresh)
            updateWidgets(null, DaysSinceLastCheckinWidgetProvider::class.java, reason = reason, forceRebindCollections = fullRefresh)
            updateWidgets(null, HistoryWidgetProvider::class.java, skipMultiHabitCollections = skipCollections, reason = reason, forceRebindCollections = fullRefresh)
            updateWidgets(null, ScoreWidgetProvider::class.java, skipMultiHabitCollections = skipCollections, reason = reason, forceRebindCollections = fullRefresh)
            updateWidgets(null, StreakWidgetProvider::class.java, skipMultiHabitCollections = skipCollections, reason = reason, forceRebindCollections = fullRefresh)
            updateWidgets(null, FrequencyWidgetProvider::class.java, skipMultiHabitCollections = skipCollections, reason = reason, forceRebindCollections = fullRefresh)
            updateWidgets(null, TargetWidgetProvider::class.java, reason = reason, forceRebindCollections = fullRefresh)
        }
    }

    private fun updateWidgets(
        modifiedHabitId: Long?,
        providerClass: Class<*>,
        skipMultiHabitCollections: Boolean = false,
        reason: String = "unspecified",
        forceRebindCollections: Boolean = false
    ) {
        val widgetIds = AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, providerClass)
        )

        val manager = AppWidgetManager.getInstance(context)
        val stackWidgetType = when (providerClass) {
            CheckmarkWidgetProvider::class.java -> StackWidgetType.CHECKMARK
            HistoryWidgetProvider::class.java -> StackWidgetType.HISTORY
            ScoreWidgetProvider::class.java -> StackWidgetType.SCORE
            StreakWidgetProvider::class.java -> StackWidgetType.STREAKS
            FrequencyWidgetProvider::class.java -> StackWidgetType.FREQUENCY
            TargetWidgetProvider::class.java -> StackWidgetType.TARGET
            else -> null
        }

        val modifiedWidgetIds = widgetIds.filter { widgetId ->
            val habitIds = widgetPrefs.getHabitIdsFromWidgetId(widgetId)
            val matchesModifiedHabit = modifiedHabitId == null || habitIds.contains(modifiedHabitId)
            val isMultiHabitCollection = habitIds.size > 1

            // A collection widget has its own data-refresh path. Once its adapter
            // has been notified, do not also send ACTION_APPWIDGET_UPDATE for the
            // same widget: BaseWidgetProvider.onUpdate() would rebuild the whole
            // RemoteViews and call setRemoteAdapter() again, making launchers
            // briefly show a loading/partial stack while the adapter is rebound.
            val refreshedCollectionData =
                !forceRebindCollections && matchesModifiedHabit && isMultiHabitCollection &&
                    !skipMultiHabitCollections && stackWidgetType != null
            if (refreshedCollectionData) {
                val mode = MultiWidgetDisplayMode.fromValue(widgetPrefs.getWidgetDisplayMode(widgetId))
                val adapterViewId = StackWidgetType.getCollectionAdapterViewId(mode, stackWidgetType!!)
                manager.notifyAppWidgetViewDataChanged(widgetId, adapterViewId)
                ComboWidgetTrace.log(
                    context,
                    "WidgetUpdater COLLECTION_DATA_ONLY widgetId=$widgetId provider=" + providerClass.simpleName +
                        " mode=$mode adapterViewId=$adapterViewId; skip full RemoteViews rebind"
                )
            }

            matchesModifiedHabit &&
                !(isMultiHabitCollection && (skipMultiHabitCollections || refreshedCollectionData))
        }

        ComboWidgetTrace.log(
            context,
            "WidgetUpdater SEND_APPWIDGET_UPDATE reason=${reason} provider=${providerClass.simpleName} " +
                "modifiedHabitId=${modifiedHabitId ?: "all"} skipMultiHabitCollections=${skipMultiHabitCollections} " +
                "forceRebindCollections=${forceRebindCollections} " +
                "installedIds=${widgetIds.contentToString()} broadcastIds=${modifiedWidgetIds.toIntArray().contentToString()}"
        )
        context.sendBroadcast(
            Intent(context, providerClass).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, modifiedWidgetIds.toIntArray())
            }
        )
    }

    /**
     * Full backup restore uses the same refresh path as the user's proven
     * "简易刷新" action in DesktopWidgetMaintenanceActivity. In particular,
     * multi-habit collection widgets are refreshed through their data adapters
     * (forceRebindCollections=false), while the other widget families use their
     * established updateAll/provider-specific entry points.
     */
    fun updateWidgetsAfterFullRestore(onComplete: (Boolean) -> Unit) {
        // A full restore replaces the SQLite database file itself. Existing
        // RemoteViews collection adapters may still hold factories/cursors from
        // the previous database, so a data-only notification is insufficient.
        // Force a full RemoteViews + adapter rebind for every core collection.
        ComboWidgetTrace.log(context, "FULL_RESTORE_WIDGET_REFRESH start mode=full_rebind")
        updateWidgetsWithRefreshMode(
            null,
            "full_restore_data_refresh",
            false
        ) {
            var success = true
            val manager = AppWidgetManager.getInstance(context)

            fun attempt(label: String, action: () -> Unit) {
                runCatching(action).onFailure { error ->
                    success = false
                    ComboWidgetTrace.log(
                        context,
                        "FULL_RESTORE_REBUILD_FAILED $label ${error.javaClass.simpleName}: ${error.message}"
                    )
                }
            }

            attempt("BigClock") {
                val ids = manager.getAppWidgetIds(ComponentName(context, BigClockWidgetProvider::class.java))
                BigClockWidgetProvider.updateAll(context)
                ComboWidgetTrace.log(context, "FULL_RESTORE_REBUILD BigClock ids=${ids.contentToString()}")
            }
            attempt("DigitalClock") {
                val ids = manager.getAppWidgetIds(ComponentName(context, DigitalClockWidgetProvider::class.java))
                DigitalClockWidgetProvider.updateAll(context, manager, ids)
                ComboWidgetTrace.log(context, "FULL_RESTORE_SIMPLE_REFRESH DigitalClock ids=${ids.contentToString()}")
            }
            attempt("TimeRecord") {
                val ids = manager.getAppWidgetIds(ComponentName(context, TimeRecordWidgetProvider::class.java))
                TimeRecordWidgetProvider.updateAll(context)
                ComboWidgetTrace.log(context, "FULL_RESTORE_SIMPLE_REFRESH TimeRecord ids=${ids.contentToString()}")
            }

            fun sendProviderUpdate(provider: Class<*>, label: String) {
                attempt(label) {
                    val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                    if (ids.isNotEmpty()) {
                        context.sendBroadcast(Intent(context, provider).apply {
                            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                        })
                    }
                    ComboWidgetTrace.log(
                        context,
                        "FULL_RESTORE_SIMPLE_REFRESH $label ids=${ids.contentToString()} update_requested"
                    )
                }
            }

            sendProviderUpdate(BatchAddWidgetProvider::class.java, "BatchAdd")
            sendProviderUpdate(PictureShortcutWidgetProvider::class.java, "PictureShortcut")
            sendProviderUpdate(UnmarkedStreakWidgetProvider::class.java, "UnmarkedStreak")
            attempt("Weather") {
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, org.isoron.uhabits.weather.WeatherWidgetProvider::class.java)
                )
                context.sendBroadcast(
                    Intent(context, org.isoron.uhabits.weather.WeatherWidgetProvider::class.java)
                        .setAction("org.isoron.habits.action.REFRESH_WEATHER")
                )
                ComboWidgetTrace.log(
                    context,
                    "FULL_RESTORE_SIMPLE_REFRESH Weather ids=${ids.contentToString()} refresh_requested"
                )
            }

            ComboWidgetTrace.log(context, "FULL_RESTORE_WIDGET_REFRESH full_rebind_requests_submitted success=$success")
            onComplete(success)
        }
    }

    /**
     * Rebuild every core widget after an APK replacement. Unlike ordinary refreshes,
     * this deliberately rebinds multi-habit collection RemoteViews and adapters because
     * the launcher may still hold references created by the previous app process.
     */
    fun updateWidgetsAfterPackageReplacement(onComplete: () -> Unit) {
        updateWidgetsWithRefreshMode(null, "package_replaced_delayed_restore", true, onComplete)
    }

    /** Refresh every widget and invoke the callback after all provider refresh requests are sent. */
    fun updateWidgets(onComplete: () -> Unit) {
        updateWidgets(null, "scheduled_logical_day_boundary", onComplete)
    }

    fun updateWidgets() {
        updateWidgets(null)
    }
}
