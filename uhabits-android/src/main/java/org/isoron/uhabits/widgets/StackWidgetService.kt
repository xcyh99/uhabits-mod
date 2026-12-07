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
import org.isoron.platform.time.getToday
import org.isoron.platform.utils.StringUtils.Companion.splitLongs
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitNotFoundException
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.intents.PendingIntentFactory
import org.isoron.uhabits.utils.InterfaceUtils.dpToPixels

class StackWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return StackRemoteViewsFactory(this.applicationContext, intent)
    }

    companion object {
        const val WIDGET_TYPE = "WIDGET_TYPE"
        const val HABIT_IDS = "HABIT_IDS"
        const val DISPLAY_MODE = "DISPLAY_MODE"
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
    override fun onCreate() {}
    override fun onDestroy() {}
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
            buildItemRemoteViews(position)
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
        val habits = habitIds.map { habitList.getById(it) ?: throw HabitNotFoundException() }
        val h = habits[position]
        val widget = constructWidget(h, prefs)
        val fullDimensions = getDimensionsFromOptions(context, options)
        widget.setDimensions(getItemDimensions(fullDimensions))
        // LIST and GRID need compact rows. FLIPPER keeps the original native
        // widget RemoteViews: that was the proven clickable AdapterViewFlipper path.
        // STACK also keeps its native StackView item and overlap behavior.
        val useCollectionItem = displayMode == MultiWidgetDisplayMode.LIST ||
            displayMode == MultiWidgetDisplayMode.GRID
        val marker = if (displayMode == MultiWidgetDisplayMode.STACK) {
            "●".repeat(position + 1)
        } else if (displayMode == MultiWidgetDisplayMode.FLIPPER) {
            (0 until habitIds.size).joinToString(" ") { index ->
                if (index == position) "●" else "○"
            }
        } else {
            null
        }
        widget.setPositionMarker(marker, displayMode == MultiWidgetDisplayMode.FLIPPER)
        val columns = if (displayMode == MultiWidgetDisplayMode.GRID) 2 else 1
        val rows = if (displayMode == MultiWidgetDisplayMode.LIST) {
            habitIds.size.coerceAtMost(3).coerceAtLeast(1)
        } else if (displayMode == MultiWidgetDisplayMode.GRID) {
            2
        } else {
            1
        }
        val landscapeViews = if (useCollectionItem) {
            widget.getCollectionItemRemoteViews(
                (fullDimensions.landscapeWidth / columns).coerceAtLeast(1),
                (fullDimensions.landscapeHeight / rows).coerceAtLeast(1)
            )
        } else {
            widget.landscapeRemoteViews
        }
        val portraitViews = if (useCollectionItem) {
            widget.getCollectionItemRemoteViews(
                (fullDimensions.portraitWidth / columns).coerceAtLeast(1),
                (fullDimensions.portraitHeight / rows).coerceAtLeast(1)
            )
        } else {
            widget.portraitRemoteViews
        }

        val factory = PendingIntentFactory(context, IntentFactory())
        val today = getToday()
        val intent = StackWidgetType.getIntentFillIn(factory, widgetType, h, habits, today)
        when (displayMode) {
            MultiWidgetDisplayMode.GRID -> {
                // GridView needs the whole item surface to receive the fill-in
                // intent; the decorative overlay button must not consume it.
                landscapeViews.setBoolean(R.id.button, "setClickable", false)
                portraitViews.setBoolean(R.id.button, "setClickable", false)
                landscapeViews.setOnClickFillInIntent(R.id.collectionItemRoot, intent)
                portraitViews.setOnClickFillInIntent(R.id.collectionItemRoot, intent)
            }
            else -> {
                // Preserve the device-tested Button target for STACK, LIST and
                // the restored native FLIPPER item.
                landscapeViews.setOnClickFillInIntent(R.id.button, intent)
                portraitViews.setOnClickFillInIntent(R.id.button, intent)
            }
        }
        val remoteViews = RemoteViews(landscapeViews, portraitViews)
        Log.i("StackRemoteViewsFactory", "getViewAt $position ended")
        return remoteViews
    }

    private fun getItemDimensions(dimensions: WidgetDimensions): WidgetDimensions {
        return when (displayMode) {
            MultiWidgetDisplayMode.STACK, MultiWidgetDisplayMode.FLIPPER -> dimensions
            MultiWidgetDisplayMode.LIST -> {
                val visibleRows = habitIds.size.coerceAtMost(3).coerceAtLeast(1)
                WidgetDimensions(
                    dimensions.portraitWidth,
                    (dimensions.portraitHeight / visibleRows).coerceAtLeast(1),
                    dimensions.landscapeWidth,
                    (dimensions.landscapeHeight / visibleRows).coerceAtLeast(1)
                )
            }
            MultiWidgetDisplayMode.GRID -> WidgetDimensions(
                (dimensions.portraitWidth / 2).coerceAtLeast(1),
                (dimensions.portraitHeight / 2).coerceAtLeast(1),
                (dimensions.landscapeWidth / 2).coerceAtLeast(1),
                (dimensions.landscapeHeight / 2).coerceAtLeast(1)
            )
        }
    }

    private fun constructWidget(
        habit: Habit,
        prefs: Preferences
    ): BaseWidget {
        return when (widgetType) {
            StackWidgetType.CHECKMARK -> CheckmarkWidget(context, widgetId, habit, true, true, displayMode == MultiWidgetDisplayMode.STACK)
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
    }
}
