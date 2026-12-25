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
     * Full backup restore replaces SQLite outside CommandRunner. Rebuild every
     * installed widget provider owned by this package, including custom widgets.
     * Completion means update broadcasts were issued; Android exposes no callback
     * for the launcher's final on-screen redraw.
     */
    fun updateWidgetsAfterFullRestore(onComplete: (Boolean) -> Unit) {
        taskRunner.execute {
            var success = false
            try {
                val manager = AppWidgetManager.getInstance(context)
                val providers = manager.installedProviders
                    .filter { it.provider?.packageName == context.packageName }
                ComboWidgetTrace.log(
                    context,
                    "FULL_RESTORE_WIDGET_REFRESH providers=${providers.size} names=" +
                        providers.joinToString { it.provider.flattenToShortString() }
                )
                providers.forEach { info ->
                    val component = info.provider ?: return@forEach
                    val ids = manager.getAppWidgetIds(component)
                    ComboWidgetTrace.log(
                        context,
                        "FULL_RESTORE_WIDGET_PROVIDER provider=${component.flattenToShortString()} ids=${ids.contentToString()}"
                    )
                    if (ids.isNotEmpty()) {
                        context.sendBroadcast(
                            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                                setComponent(component)
                                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                            }
                        )
                    }
                }
                success = true
            } catch (error: Exception) {
                ComboWidgetTrace.log(
                    context,
                    "FULL_RESTORE_WIDGET_REFRESH_FAILED ${error.javaClass.simpleName}: ${error.message}"
                )
            }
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
