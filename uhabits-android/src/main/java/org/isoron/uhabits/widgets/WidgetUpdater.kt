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
private const val COLLECTION_CLICK_REBIND_MIGRATION_KEY = "126.22_collection_click_template_rebind"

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
        val mode = DesktopWidgetRefreshSettings.mode(
            context, DesktopWidgetRefreshSettings.KEY_DAILY_MODE, defaultFull = false
        )
        updateWidgetsWithMode(modifiedHabitId, reason, mode, onComplete)
    }

    /**
     * Execute one of the four refresh strategies. Every strategy reaches the
     * existing collection-widget refresh implementation; only its depth differs.
     */
    fun updateWidgetsWithMode(
        modifiedHabitId: Long?,
        reason: String,
        mode: String,
        onComplete: (() -> Unit)? = null,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        val forceRebind = mode != DesktopWidgetRefreshSettings.MODE_SIMPLE
        val retryFailures = mode == DesktopWidgetRefreshSettings.MODE_FAULT
        if (retryFailures) logFaultPreflight(reason)
        val completion: (() -> Unit)? = if (mode == DesktopWidgetRefreshSettings.MODE_SIMULATED_RESTART) {
            {
                notifyAllCollectionData(reason + "_restart_reload")
                onComplete?.invoke()
            }
        } else onComplete
        ComboWidgetTrace.log(
            context,
            "WidgetUpdater selectedMode=$mode reason=$reason forceCollectionRebind=$forceRebind retryFailures=$retryFailures"
        )
        updateWidgetsWithRefreshMode(
            modifiedHabitId,
            reason,
            forceRebind,
            completion,
            onResult,
            retryFailures
        )
    }

    /** Lightweight background fault scan; detailed reports remain in the manual fault tool. */
    private fun logFaultPreflight(reason: String) {
        val manager = AppWidgetManager.getInstance(context)
        val providers = listOf(
            CheckmarkWidgetProvider::class.java,
            DaysSinceLastCheckinWidgetProvider::class.java,
            HistoryWidgetProvider::class.java,
            ScoreWidgetProvider::class.java,
            StreakWidgetProvider::class.java,
            FrequencyWidgetProvider::class.java,
            TargetWidgetProvider::class.java,
            UnmarkedStreakWidgetProvider::class.java
        )
        providers.forEach { provider ->
            val component = ComponentName(context, provider)
            val ids = runCatching { manager.getAppWidgetIds(component) }.getOrDefault(intArrayOf())
            val invalid = ids.filter { id ->
                runCatching { manager.getAppWidgetInfo(id)?.provider != component }.getOrDefault(true)
            }
            ComboWidgetTrace.log(
                context,
                "WidgetUpdater fault preflight reason=$reason provider=${provider.simpleName} instances=${ids.size} invalidOwnership=${invalid.joinToString(",").ifEmpty { "none" }}"
            )
        }
    }

    /**
     * After a restart-style rebind, explicitly request a fresh collection data
     * load for every multi-habit widget. Existing IDs and user configuration stay.
     */
    private fun notifyAllCollectionData(reason: String) {
        val manager = AppWidgetManager.getInstance(context)
        val collections = listOf(
            CheckmarkWidgetProvider::class.java to StackWidgetType.CHECKMARK,
            HistoryWidgetProvider::class.java to StackWidgetType.HISTORY,
            ScoreWidgetProvider::class.java to StackWidgetType.SCORE,
            StreakWidgetProvider::class.java to StackWidgetType.STREAKS,
            FrequencyWidgetProvider::class.java to StackWidgetType.FREQUENCY,
            TargetWidgetProvider::class.java to StackWidgetType.TARGET,
            UnmarkedStreakWidgetProvider::class.java to StackWidgetType.UNMARKED_STREAKS
        )
        var notified = 0
        collections.forEach { (provider, type) ->
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            ids.forEach { id ->
                if (widgetPrefs.getHabitIdsFromWidgetId(id).size > 1) {
                    val displayMode = MultiWidgetDisplayMode.fromValue(widgetPrefs.getWidgetDisplayMode(id))
                    val viewId = StackWidgetType.getCollectionAdapterViewId(displayMode, type)
                    runCatching {
                        manager.notifyAppWidgetViewDataChanged(id, viewId)
                        notified++
                    }.onFailure {
                        ComboWidgetTrace.logError(context, "restart collection notify widgetId=$id", it)
                    }
                }
            }
        }
        ComboWidgetTrace.log(context, "WidgetUpdater restart collection data reload reason=$reason notified=$notified")
    }

    /** Refreshes core widgets using the selected mode for a specific lifecycle scenario. */
    fun updateWidgetsWithRefreshMode(
        modifiedHabitId: Long?,
        reason: String,
        forceRebindCollections: Boolean,
        onComplete: (() -> Unit)? = null,
        onResult: ((Boolean) -> Unit)? = null,
        retryFailedProviders: Boolean = false
    ) {
        // Capture the synchronous caller before work is dispatched to TaskRunner.
        // This identifies the exact Activity, command callback, or other code path
        // that requested a broad widget refresh.
        val callId = updateCallSequence.incrementAndGet()
        // Stack collection is useful for diagnostics but allocates a Throwable and
        // stack-trace array. Avoid that work when diagnostic recording is disabled.
        val callerStack = if (ComboWidgetTrace.isEnabled(context)) {
            Throwable().stackTrace
                .drop(1)
                .take(10)
                .joinToString(" <- ") {
                    "${it.className}.${it.methodName}:${it.lineNumber}"
                }
        } else {
            "disabled"
        }
        ComboWidgetTrace.log(
            context,
            "WidgetUpdater updateWidgets scheduled callId=${callId} reason=${reason} " +
                "modifiedHabitId=${modifiedHabitId ?: "all"} callerStack=${callerStack}"
        )
        taskRunner.execute {
            val failedProviders = mutableListOf<String>()
            try {
                listOf(
                    CheckmarkWidgetProvider::class.java,
                    DaysSinceLastCheckinWidgetProvider::class.java,
                    HistoryWidgetProvider::class.java,
                    ScoreWidgetProvider::class.java,
                    StreakWidgetProvider::class.java,
                    FrequencyWidgetProvider::class.java,
                    TargetWidgetProvider::class.java,
                    UnmarkedStreakWidgetProvider::class.java
                ).forEach { providerClass ->
                    val refresh = {
                        updateWidgets(
                            modifiedHabitId,
                            providerClass,
                            reason = reason,
                            forceRebindCollections = forceRebindCollections
                        )
                    }
                    var succeeded = refreshProviderSafely(callId, reason, providerClass, refresh)
                    if (!succeeded && retryFailedProviders) {
                        ComboWidgetTrace.log(context, "WidgetUpdater retrying failed provider callId=$callId provider=${providerClass.simpleName}")
                        succeeded = refreshProviderSafely(callId, reason + "_retry", providerClass, refresh)
                    }
                    if (!succeeded) failedProviders += providerClass.simpleName
                }
            } finally {
                ComboWidgetTrace.log(
                    context,
                    "WidgetUpdater refresh batch finished callId=$callId reason=$reason " +
                        "failedProviders=${failedProviders.joinToString(",").ifEmpty { "none" }}"
                )
                try {
                    onComplete?.invoke()
                } catch (error: Exception) {
                    ComboWidgetTrace.log(
                        context,
                        "WidgetUpdater completion callback failed callId=$callId error=${error.javaClass.simpleName}: ${error.message}"
                    )
                }
                try {
                    onResult?.invoke(failedProviders.isEmpty())
                } catch (error: Exception) {
                    ComboWidgetTrace.log(
                        context,
                        "WidgetUpdater result callback failed callId=$callId error=${error.javaClass.simpleName}: ${error.message}"
                    )
                }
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
        ComboWidgetTrace.log(context, "WidgetUpdater updateWidgetsOnResume reason=$reason logicalDayChanged=$logicalDayChanged")
        if (logicalDayChanged) {
            val migrationPrefs = context.getSharedPreferences(
                "widget_refresh_migrations",
                Context.MODE_PRIVATE
            )
            if (!migrationPrefs.getBoolean(COLLECTION_CLICK_REBIND_MIGRATION_KEY, false)) {
                val rebound = rebindAllCollectionWidgets(reason + "_legacy_click_template_migration")
                if (rebound) {
                    val saved = migrationPrefs.edit()
                        .putBoolean(COLLECTION_CLICK_REBIND_MIGRATION_KEY, true)
                        .commit()
                    ComboWidgetTrace.log(
                        context,
                        "WidgetUpdater legacy collection click migration saved=$saved"
                    )
                }
            }
        }
        if (!logicalDayChanged) {
            taskRunner.execute {
                val migrationPrefs = context.getSharedPreferences(
                    "widget_refresh_migrations",
                    Context.MODE_PRIVATE
                )
                val clickTemplateMigrationDone = migrationPrefs.getBoolean(
                    COLLECTION_CLICK_REBIND_MIGRATION_KEY,
                    false
                )
                if (!clickTemplateMigrationDone) {
                    // A data-only notification refreshes rows but does not replace
                    // the collection root RemoteViews or its PendingIntentTemplate.
                    // Rebind every existing multi-habit widget once after this app
                    // version is installed so legacy cards receive the current click
                    // template and RemoteAdapter, without requiring delete/recreate.
                    val rebound = rebindAllCollectionWidgets(
                        reason + "_legacy_click_template_migration"
                    )
                    if (rebound) {
                        val saved = migrationPrefs.edit()
                            .putBoolean(COLLECTION_CLICK_REBIND_MIGRATION_KEY, true)
                            .commit()
                        ComboWidgetTrace.log(
                            context,
                            "WidgetUpdater legacy collection click migration saved=$saved"
                        )
                    }
                } else {
                    // After the one-time root/template migration, ordinary resumes
                    // return to the lightweight data-only collection refresh path.
                    notifyAllCollectionData(reason + "_collection_dataset_reload")
                }
                listOf(
                    CheckmarkWidgetProvider::class.java,
                    DaysSinceLastCheckinWidgetProvider::class.java,
                    HistoryWidgetProvider::class.java,
                    ScoreWidgetProvider::class.java,
                    StreakWidgetProvider::class.java,
                    FrequencyWidgetProvider::class.java,
                    TargetWidgetProvider::class.java,
                    UnmarkedStreakWidgetProvider::class.java
                ).forEach { providerClass ->
                    updateWidgets(
                        null,
                        providerClass,
                        skipMultiHabitCollections = true,
                        reason = reason
                    )
                }
            }
            return
        }
        updateWidgets(null, reason)
    }

    /**
     * Re-submit the outer RemoteViews for existing collection instances.
     * This replaces both the RemoteAdapter binding and PendingIntentTemplate;
     * notifyAppWidgetViewDataChanged() alone cannot perform this migration.
     */
    private fun rebindAllCollectionWidgets(reason: String): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val collections = listOf(
            CheckmarkWidgetProvider::class.java,
            HistoryWidgetProvider::class.java,
            ScoreWidgetProvider::class.java,
            StreakWidgetProvider::class.java,
            FrequencyWidgetProvider::class.java,
            TargetWidgetProvider::class.java,
            UnmarkedStreakWidgetProvider::class.java
        )
        var succeeded = true
        var rebound = 0
        collections.forEach { provider ->
            val installedIds = runCatching {
                manager.getAppWidgetIds(ComponentName(context, provider))
            }.getOrElse {
                succeeded = false
                ComboWidgetTrace.logError(context, "legacy click migration list ${provider.simpleName}", it)
                intArrayOf()
            }
            val collectionIds = runCatching {
                installedIds.filter { id -> widgetPrefs.getHabitIdsFromWidgetId(id).size > 1 }.toIntArray()
            }.getOrElse {
                succeeded = false
                ComboWidgetTrace.logError(context, "legacy click migration map ${provider.simpleName}", it)
                intArrayOf()
            }
            if (collectionIds.isNotEmpty()) {
                runCatching {
                    context.sendBroadcast(
                        Intent(context, provider).apply {
                            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, collectionIds)
                        }
                    )
                    rebound += collectionIds.size
                }.onFailure {
                    succeeded = false
                    ComboWidgetTrace.logError(context, "legacy click migration rebind ${provider.simpleName}", it)
                }
            }
        }
        ComboWidgetTrace.log(
            context,
            "WidgetUpdater legacy collection root rebind reason=$reason count=$rebound success=$succeeded"
        )
        return succeeded
    }

    /**
     * Isolate provider failures so one broken widget type cannot prevent the
     * remaining providers from receiving their refresh request.
     */
    private fun refreshProviderSafely(
        callId: Long,
        reason: String,
        providerClass: Class<*>,
        refresh: () -> Unit
    ): Boolean {
        return try {
            refresh()
            ComboWidgetTrace.log(
                context,
                "WidgetUpdater provider refresh succeeded callId=$callId reason=$reason provider=${providerClass.simpleName}"
            )
            true
        } catch (error: Exception) {
            ComboWidgetTrace.log(
                context,
                "WidgetUpdater provider refresh failed callId=$callId reason=$reason provider=${providerClass.simpleName} " +
                    "error=${error.javaClass.simpleName}: ${error.message}"
            )
            false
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
            UnmarkedStreakWidgetProvider::class.java -> StackWidgetType.UNMARKED_STREAKS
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
