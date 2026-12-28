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
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.RemoteViewsService.RemoteViewsFactory
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.getToday
import org.isoron.platform.utils.StringUtils.Companion.splitLongs
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitNotFoundException
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.views.WidgetTheme
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.intents.PendingIntentFactory
import org.isoron.uhabits.utils.InterfaceUtils.dpToPixels

class StackWidgetService : RemoteViewsService() {
    override fun onCreate() {
        super.onCreate()
        ComboWidgetTrace.log(this, "StackWidgetService onCreate")
    }

    override fun onDestroy() {
        ComboWidgetTrace.log(this, "StackWidgetService onDestroy")
        super.onDestroy()
    }

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        ComboWidgetTrace.log(applicationContext, "StackWidgetService onGetViewFactory widgetId=${intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)} type=${intent.getIntExtra(WIDGET_TYPE, -1)} mode=${intent.getIntExtra(DISPLAY_MODE, -1)} habits=${intent.getStringExtra(HABIT_IDS)}")
        return StackRemoteViewsFactory(this.applicationContext, intent)
    }

    companion object {
        const val WIDGET_TYPE = "WIDGET_TYPE"
        const val HABIT_IDS = "HABIT_IDS"
        const val DISPLAY_MODE = "DISPLAY_MODE"
    }
}

internal object StackWidgetRefreshCache {
    private const val PREFERENCES_NAME = "stack_widget_refresh_cache"
    private const val KEY_PREFIX = "dirty_habits_"
    private const val ALL_HABITS = "*"
    private val lock = Any()

    fun markDirty(context: Context, widgetId: Int, habitId: Long?) {
        synchronized(lock) {
            val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            val key = KEY_PREFIX + widgetId
            val dirtyIds = preferences.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
            if (habitId == null) {
                dirtyIds.clear()
                dirtyIds.add(ALL_HABITS)
            } else if (!dirtyIds.contains(ALL_HABITS)) {
                dirtyIds.add(habitId.toString())
            }
            preferences.edit().putStringSet(key, dirtyIds).apply()
        }
    }

    fun consumeDirty(context: Context, widgetId: Int): Set<String> {
        synchronized(lock) {
            val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            val key = KEY_PREFIX + widgetId
            val dirtyIds = preferences.getStringSet(key, emptySet())?.toSet() ?: emptySet()
            preferences.edit().remove(key).apply()
            return dirtyIds
        }
    }
}

internal class StackRemoteViewsFactory(private val context: Context, intent: Intent) :
    RemoteViewsFactory {
    private val widgetId: Int = intent.getIntExtra(
        AppWidgetManager.EXTRA_APPWIDGET_ID,
        AppWidgetManager.INVALID_APPWIDGET_ID
    )
    private val habitIds: LongArray
    private val widgetType: StackWidgetType
    private val displayMode: MultiWidgetDisplayMode
    private val cachedRemoteViews = mutableMapOf<Long, RemoteViews>()
    private var cachedHabitsForIntent: List<Habit>? = null
    override fun onCreate() {
        ComboWidgetTrace.log(context, "Factory onCreate widgetId=$widgetId mode=$displayMode type=$widgetType")
    }
    override fun onDestroy() {
        ComboWidgetTrace.log(context, "Factory onDestroy widgetId=$widgetId mode=$displayMode type=$widgetType")
    }
    override fun getCount(): Int {
        return habitIds.size
    }

    fun getDimensionsFromOptions(
        ctx: Context,
        options: Bundle
    ): WidgetDimensions {
        val maxWidth = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat()
        ).toInt()
        val maxHeight = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
        ).toInt()
        val minWidth = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        ).toInt()
        val minHeight = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat()
        ).toInt()
        return WidgetDimensions(minWidth, maxHeight, maxWidth, minHeight)
    }

    override fun getViewAt(position: Int): RemoteViews? {
        Log.i("StackRemoteViewsFactory", "getViewAt $position started; mode=$displayMode; widgetId=$widgetId")
        if (position < 0 || position >= habitIds.size) return null
        return try {
            val habitId = habitIds[position]
            if (displayMode == MultiWidgetDisplayMode.STACK) {
                cachedRemoteViews[habitId] ?: buildItemRemoteViews(position)?.also {
                    cachedRemoteViews[habitId] = it
                    ComboWidgetTrace.log(context, "Factory CACHE_MISS widgetId=$widgetId habitId=$habitId position=$position")
                }
            } else {
                buildItemRemoteViews(position)
            }
        } catch (e: Exception) {
            Log.e("StackRemoteViewsFactory", "getViewAt failed; mode=$displayMode; position=$position; widgetId=$widgetId", e)
            RemoteViews(context.packageName, R.layout.widget_error).apply {
                val detail = e.javaClass.simpleName + ": " + (e.message ?: "no detail")
                setCharSequence(R.id.label, "setText", "组合组件加载失败（$displayMode）：$detail")
            }
        }
    }

    private fun buildItemRemoteViews(position: Int): RemoteViews? {
        Log.i("StackRemoteViewsFactory", "getViewAt $position started")
        if (position < 0 || position >= habitIds.size) return null
        val app = context.applicationContext as HabitsApplication
        val prefs = app.component.preferences
        val habitList = app.component.habitList
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        if (Looper.myLooper() == null) Looper.prepare()
        val h = habitList.getById(habitIds[position]) ?: throw HabitNotFoundException()
        val habits = when {
            displayMode == MultiWidgetDisplayMode.MANUAL ->
                habitIds.map { habitList.getById(it) ?: throw HabitNotFoundException() }
            widgetType == StackWidgetType.CHECKMARK ->
                getCachedHabitsForIntent(habitList)
            else -> listOf(h)
        }
        val widgetPreferences = (context.applicationContext as HabitsApplication).component.widgetPreferences
        ComboWidgetTrace.log(context, "UnmarkedStyle FACTORY_BUILD widgetId=$widgetId mode=$displayMode position=$position habitId=${h.id} color=${widgetPreferences.getUnmarkedCardBackgroundColor(widgetId)?.let { String.format("#%08X", it) } ?: "default"} alpha=${widgetPreferences.getUnmarkedCardBackgroundAlpha(widgetId)}")
        val widget = constructWidget(h, prefs)
        if (displayMode == MultiWidgetDisplayMode.STACK && widgetType == StackWidgetType.HISTORY) {
            // These preferences are intentionally scoped to HISTORY + STACK only.
            val markerColor = when (widgetPreferences.getHistoryStackMarkerColorSource()) {
                1 -> (widget as HistoryWidget).titleTextColor()
                else -> WidgetTheme().color(h.color).toInt()
            }
            widget.setStackMarkerColors(List(position + 1) { markerColor })
            widget.setHistoryStackMarkerTopPaddingDp(widgetPreferences.getHistoryStackMarkerPositionDp())
        } else if (displayMode == MultiWidgetDisplayMode.STACK && widgetType == StackWidgetType.CHECKMARK) {
            val source = if (h.isCompletedToday()) {
                widgetPreferences.getCheckmarkStackCompletedMarkerColorSource()
            } else {
                widgetPreferences.getCheckmarkStackUnmarkedMarkerColorSource()
            }
            val markerColor = if (source == 1) STACK_MARKER_TITLE_COLOR else WidgetTheme().color(h.color).toInt()
            widget.setStackMarkerColors(List(position + 1) { markerColor })
            widget.setCheckmarkStackMarkerTopPaddingDp(widgetPreferences.getCheckmarkStackMarkerPositionDp())
        }
        val fullDimensions = getDimensionsFromOptions(context, options)
        widget.setDimensions(getItemDimensions(fullDimensions))
        // Only the proven native STACK and FLIPPER collection paths remain.
        val marker: CharSequence = when (displayMode) {
            MultiWidgetDisplayMode.STACK -> "●".repeat(position + 1)
            MultiWidgetDisplayMode.FLIPPER -> (0 until habitIds.size).joinToString(" ") { index ->
                if (index == position) "●" else "○"
            }
            MultiWidgetDisplayMode.MANUAL -> (0 until habitIds.size).joinToString(" ") { index ->
                if (index == position) "●" else "○"
            }
        }
        widget.setPositionMarker(
            marker,
            displayMode == MultiWidgetDisplayMode.FLIPPER || displayMode == MultiWidgetDisplayMode.MANUAL,
            displayMode == MultiWidgetDisplayMode.MANUAL,
            historyStackPosition = displayMode == MultiWidgetDisplayMode.STACK &&
                widgetType == StackWidgetType.HISTORY,
            checkmarkStackPosition = displayMode == MultiWidgetDisplayMode.STACK &&
                widgetType == StackWidgetType.CHECKMARK
        )
        if (displayMode == MultiWidgetDisplayMode.MANUAL) {
            widget.setManualMarkerStatuses(habits.map { it.isCompletedToday() }, position)
        }
        val landscapeViews = widget.landscapeRemoteViews
        val portraitViews = widget.portraitRemoteViews

        val factory = PendingIntentFactory(context, IntentFactory())
        val today = getToday()
        val intent = StackWidgetType.getIntentFillIn(factory, widgetType, h, habits, today)
        landscapeViews.setOnClickFillInIntent(R.id.button, intent)
        portraitViews.setOnClickFillInIntent(R.id.button, intent)
        val remoteViews = RemoteViews(landscapeViews, portraitViews)
        Log.i("StackRemoteViewsFactory", "getViewAt $position ended")
        return remoteViews
    }

    private fun getCachedHabitsForIntent(habitList: HabitList): List<Habit> {
        cachedHabitsForIntent?.let { return it }
        return habitIds.map { habitList.getById(it) ?: throw HabitNotFoundException() }
            .also { cachedHabitsForIntent = it }
    }

    private fun getItemDimensions(dimensions: WidgetDimensions): WidgetDimensions = dimensions

    private fun constructWidget(
        habit: Habit,
        prefs: Preferences
    ): BaseWidget {
        return when (widgetType) {
            StackWidgetType.CHECKMARK -> CheckmarkWidget(context, widgetId, habit, true, true, displayMode == MultiWidgetDisplayMode.STACK, true)
            StackWidgetType.FREQUENCY -> FrequencyWidget(
                context,
                widgetId,
                habit,
                prefs.firstWeekday,
                true
            )
            StackWidgetType.SCORE -> ScoreWidget(context, widgetId, habit, true)
            StackWidgetType.HISTORY -> HistoryWidget(context, widgetId, habit, true)
            StackWidgetType.STREAKS -> StreakWidget(context, widgetId, habit, true)
            StackWidgetType.UNMARKED_STREAKS -> UnmarkedStreakWidget(context, widgetId, habit, true)
            StackWidgetType.TARGET -> TargetWidget(context, widgetId, habit, true)
        }
    }

    override fun getLoadingView(): RemoteViews {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val widget = EmptyWidget(context, widgetId)
        widget.setDimensions(getDimensionsFromOptions(context, options))
        val landscapeViews = widget.landscapeRemoteViews
        val portraitViews = widget.portraitRemoteViews
        return RemoteViews(landscapeViews, portraitViews)
    }

    override fun getViewTypeCount(): Int {
        return 1
    }

    override fun getItemId(position: Int): Long {
        return habitIds[position]
    }

    override fun hasStableIds(): Boolean {
        return true
    }

    override fun onDataSetChanged() {
        if (displayMode == MultiWidgetDisplayMode.STACK) {
            val dirtyIds = StackWidgetRefreshCache.consumeDirty(context, widgetId)
            if (dirtyIds.isEmpty() || dirtyIds.contains("*")) {
                cachedRemoteViews.clear()
            } else {
                dirtyIds.forEach { it.toLongOrNull()?.let(cachedRemoteViews::remove) }
            }
            ComboWidgetTrace.log(
                context,
                "Factory onDataSetChanged widgetId=$widgetId mode=$displayMode type=$widgetType " +
                    "dirtyHabitIds=$dirtyIds cachedCards=${cachedRemoteViews.size}"
            )
        } else {
            ComboWidgetTrace.log(context, "Factory onDataSetChanged widgetId=$widgetId mode=$displayMode type=$widgetType")
        }
    }

    init {
        val widgetTypeValue = intent.getIntExtra(StackWidgetService.WIDGET_TYPE, -1)
        val habitIdsStr = intent.getStringExtra(StackWidgetService.HABIT_IDS)
        if (widgetTypeValue < 0) throw RuntimeException("invalid widget type")
        if (habitIdsStr == null) throw RuntimeException("habitIdsStr is null")
        widgetType = StackWidgetType.getWidgetTypeFromValue(widgetTypeValue)
            ?: throw RuntimeException("unknown widget type value: $widgetTypeValue")
        displayMode = MultiWidgetDisplayMode.fromValue(
            intent.getIntExtra(StackWidgetService.DISPLAY_MODE, MultiWidgetDisplayMode.STACK.value)
        )
        habitIds = splitLongs(habitIdsStr)
        ComboWidgetTrace.log(context, "Factory init widgetId=$widgetId mode=$displayMode type=$widgetType count=${habitIds.size} ids=$habitIdsStr")
    }
}
