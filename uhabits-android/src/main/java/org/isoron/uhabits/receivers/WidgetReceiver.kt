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
package org.isoron.uhabits.receivers

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import me.tatarka.inject.annotations.Component
import org.isoron.platform.time.computeToday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.ui.widgets.WidgetBehavior
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.intents.IntentParser.CheckmarkIntentData
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.FrequencyWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.ScoreWidgetProvider
import org.isoron.uhabits.widgets.StackWidgetType
import org.isoron.uhabits.widgets.StreakWidgetProvider
import org.isoron.uhabits.widgets.TargetWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider

@ReceiverScope
@Component
internal abstract class WidgetComponent(
    @Component val parent: HabitsApplicationComponent
) {
    abstract val widgetController: WidgetBehavior
}

/**
 * The Android BroadcastReceiver for Loop Habit Tracker.
 *
 *
 * All broadcast messages are received and processed by this class.
 */
class WidgetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Manual card navigation is self-contained: handle it before creating
        // the application component or touching database-backed dependencies.
        when (intent.action) {
            ACTION_HISTORY_NAVIGATE -> {
                navigateHistoryWidget(context, intent)
                return
            }
            ACTION_SHOW_PREVIOUS_WIDGET_CARD -> {
                navigateManualWidget(context, intent, previous = true)
                return
            }
            ACTION_SHOW_NEXT_WIDGET_CARD -> {
                navigateManualWidget(context, intent, previous = false)
                return
            }
        }

        val app = context.applicationContext as HabitsApplication
        val component = WidgetComponent::class.create(app.component)
        val parser = app.component.intentParser
        val controller = component.widgetController
        val prefs = app.component.preferences
        val widgetUpdater = app.component.widgetUpdater
        Log.i(TAG, String.format("Received intent: %s", intent.toString()))
        lastReceivedIntent = intent
        // Keep the broadcast alive until the asynchronous database command has
        // completed. Without this, Android may reclaim an idle app process after
        // onReceive returns, before the check-in write finishes.
        val pendingResult = when (intent.action) {
            ACTION_ADD_REPETITION, ACTION_TOGGLE_REPETITION, ACTION_REMOVE_REPETITION,
            ACTION_UPDATE_WIDGETS_VALUE -> goAsync()
            else -> null
        }
        val pendingFinished = AtomicBoolean(false)
        val finishPendingResult: () -> Unit = {
            if (pendingResult != null && pendingFinished.compareAndSet(false, true)) {
                pendingResult.finish()
            }
        }
        try {
            var data: CheckmarkIntentData? = null
            if (intent.action !in setOf(
                    ACTION_UPDATE_WIDGETS_VALUE
                )
            ) {
                data = parser.parseCheckmarkIntent(intent)
            }
            when (intent.action) {
                ACTION_ADD_REPETITION -> {
                    Log.d(
                        TAG,
                        String.format(
                            "onAddRepetition habit=%d date=%s",
                            data!!.habit.id,
                            data.date
                        )
                    )
                    controller.onAddRepetition(
                        data.habit,
                        data.date,
                        finishPendingResult
                    )
                }
                ACTION_TOGGLE_REPETITION -> {
                    Log.d(
                        TAG,
                        String.format(
                            "onToggleRepetition habit=%d date=%s",
                            data!!.habit.id,
                            data.date
                        )
                    )
                    controller.onToggleRepetition(
                        data.habit,
                        data.date,
                        finishPendingResult
                    )
                }
                ACTION_REMOVE_REPETITION -> {
                    Log.d(
                        TAG,
                        String.format(
                            "onRemoveRepetition habit=%d date=%s",
                            data!!.habit.id,
                            data.date
                        )
                    )
                    controller.onRemoveRepetition(
                        data.habit,
                        data.date,
                        finishPendingResult
                    )
                }
                ACTION_UPDATE_WIDGETS_VALUE -> {
                    // A logical-day change also invalidates cached habit statistics.
                    // Updating only the global date leaves collection widgets showing
                    // values derived from yesterday when the app process stayed alive.
                    val logicalDayChanged = app.refreshTodayIfNeeded()
                    setFirstWeekday(prefs.firstWeekday)
                    org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                        context,
                        "WidgetReceiver logical-day alarm received logicalDayChanged=${logicalDayChanged} today=${org.isoron.platform.time.getToday()}"
                    )
                    widgetUpdater.updateWidgets {
                        try {
                            org.isoron.uhabits.widgets.TimeRecordWidgetProvider.updateAll(context)
                            // Re-arm the next logical-day boundary only after this
                            // refresh request has completed. The async broadcast is
                            // held open until this callback finishes.
                            widgetUpdater.scheduleStartDayWidgetUpdate()
                            org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                                context,
                                "WidgetReceiver logical-day widget refresh completed"
                            )
                        } finally {
                            finishPendingResult()
                        }
                    }
                }
            }
        } catch (e: RuntimeException) {
            finishPendingResult()
            Log.e("WidgetReceiver", "could not process intent", e)
        }
    }

    private fun navigateHistoryWidget(context: Context, intent: Intent) {
        val app = context.applicationContext as HabitsApplication
        val habitId = intent.getLongExtra(EXTRA_HISTORY_HABIT_ID, -1L)
        if (habitId <= 0L) return
        val habit = app.component.habitList.getById(habitId) ?: return
        val segment = intent.getIntExtra(EXTRA_HISTORY_SEGMENT, -1)
        if (segment < 0) {
            runCatching { app.component.pendingIntentFactory.showHabit(habit).send() }
                .onFailure { Log.e(TAG, "Could not open history habit detail", it) }
            return
        }

        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val defaults = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val segmentCount = defaults.getInt(
            org.isoron.uhabits.widgets.HistoryWidget.PREF_SEGMENT_COUNT, 6
        ).coerceIn(4, 12)
        if (segment !in 0 until segmentCount) return
        val weeksPerSegment = defaults.getInt(
            org.isoron.uhabits.widgets.HistoryWidget.PREF_WEEKS_PER_SEGMENT, 1
        ).coerceIn(1, 5)
        val navigation = context.getSharedPreferences(
            org.isoron.uhabits.widgets.HistoryWidget.NAVIGATION_PREFS, Context.MODE_PRIVATE
        )
        val key = org.isoron.uhabits.widgets.HistoryWidget.offsetKey(widgetId, habitId)
        val current = navigation.getInt(key, 0).coerceAtLeast(0)
        val windowSize = segmentCount * weeksPerSegment
        val base = (current / windowSize) * windowSize
        val target = when {
            segment == segmentCount - 1 -> 0
            segment == 0 && current >= base + (segmentCount - 1) * weeksPerSegment ->
                base + windowSize + (segmentCount - 1) * weeksPerSegment
            else -> base + (segmentCount - 1 - segment) * weeksPerSegment
        }
        if (!navigation.edit().putInt(key, target).commit()) {
            Log.e(TAG, "Could not save history offset for widgetId=$widgetId habitId=$habitId")
            return
        }
        context.sendBroadcast(
            Intent(context, org.isoron.uhabits.widgets.HistoryWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
            }
        )
        Log.i(TAG, "History widget navigation widgetId=$widgetId habitId=$habitId segment=$segment offset=$current->$target")
    }

    private fun navigateManualWidget(context: Context, intent: Intent, previous: Boolean) {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val cardCount = intent.getIntExtra(EXTRA_MANUAL_CARD_COUNT, 0)
        if (cardCount <= 1) return

        val preferences = context.getSharedPreferences(
            MANUAL_WIDGET_INDEX_PREFS,
            Context.MODE_PRIVATE
        )
        val key = "index_$widgetId"
        val currentIndex = preferences.getInt(key, 0).coerceIn(0, cardCount - 1)
        val nextIndex = if (previous) {
            if (currentIndex == 0) cardCount - 1 else currentIndex - 1
        } else {
            if (currentIndex == cardCount - 1) 0 else currentIndex + 1
        }
        // Persist the new page before asking its owning provider to rebuild the
        // complete RemoteViews. A partial setDisplayedChild update changes the
        // adapter's internal child but may not cause some launchers to redraw it.
        if (!preferences.edit().putInt(key, nextIndex).commit()) {
            Log.e(TAG, "Could not persist manual widget index for widgetId=$widgetId")
            return
        }

        val widgetTypeValue = intent.getIntExtra(EXTRA_MANUAL_WIDGET_TYPE, -1)
        val providerClass = when (StackWidgetType.getWidgetTypeFromValue(widgetTypeValue)) {
            StackWidgetType.CHECKMARK -> CheckmarkWidgetProvider::class.java
            StackWidgetType.FREQUENCY -> FrequencyWidgetProvider::class.java
            StackWidgetType.SCORE -> ScoreWidgetProvider::class.java
            StackWidgetType.HISTORY -> HistoryWidgetProvider::class.java
            StackWidgetType.STREAKS -> StreakWidgetProvider::class.java
            StackWidgetType.TARGET -> TargetWidgetProvider::class.java
            StackWidgetType.UNMARKED_STREAKS -> UnmarkedStreakWidgetProvider::class.java
            null -> {
                Log.e(TAG, "Unknown manual widget type=$widgetTypeValue for widgetId=$widgetId")
                return
            }
        }

        // Rebuild only this widget through its normal provider path. This recreates
        // the RemoteAdapter, restores the saved child index, and leaves the other
        // display modes and widget instances untouched.
        context.sendBroadcast(
            Intent(context, providerClass).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
            }
        )
        Log.i(TAG, "Manual widget refresh requested: widgetId=$widgetId index=$currentIndex->$nextIndex count=$cardCount type=$widgetTypeValue")
    }

    companion object {
        const val ACTION_ADD_REPETITION = "org.isoron.uhabits.ACTION_ADD_REPETITION"
        const val ACTION_DISMISS_REMINDER = "org.isoron.uhabits.ACTION_DISMISS_REMINDER"
        const val ACTION_REMOVE_REPETITION = "org.isoron.uhabits.ACTION_REMOVE_REPETITION"
        const val ACTION_TOGGLE_REPETITION = "org.isoron.uhabits.ACTION_TOGGLE_REPETITION"
        const val ACTION_UPDATE_WIDGETS_VALUE = "org.isoron.uhabits.ACTION_UPDATE_WIDGETS_VALUE"
        const val ACTION_HISTORY_NAVIGATE = "org.isoron.uhabits.ACTION_HISTORY_NAVIGATE"
        const val EXTRA_HISTORY_HABIT_ID = "org.isoron.uhabits.EXTRA_HISTORY_HABIT_ID"
        const val EXTRA_HISTORY_SEGMENT = "org.isoron.uhabits.EXTRA_HISTORY_SEGMENT"
        const val ACTION_SHOW_PREVIOUS_WIDGET_CARD = "org.isoron.uhabits.ACTION_SHOW_PREVIOUS_WIDGET_CARD"
        const val ACTION_SHOW_NEXT_WIDGET_CARD = "org.isoron.uhabits.ACTION_SHOW_NEXT_WIDGET_CARD"
        const val EXTRA_MANUAL_CARD_COUNT = "org.isoron.uhabits.EXTRA_MANUAL_CARD_COUNT"
        const val EXTRA_MANUAL_WIDGET_TYPE = "org.isoron.uhabits.EXTRA_MANUAL_WIDGET_TYPE"
        private const val MANUAL_WIDGET_INDEX_PREFS = "manual_widget_navigation"
        private const val TAG = "WidgetReceiver"
        var lastReceivedIntent: Intent? = null
            private set

        fun clearLastReceivedIntent() {
            lastReceivedIntent = null
        }
    }
}
