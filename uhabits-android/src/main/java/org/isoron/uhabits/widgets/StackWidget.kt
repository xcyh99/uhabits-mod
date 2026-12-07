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

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.isoron.platform.time.getToday
import org.isoron.platform.utils.StringUtils
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit

class StackWidget(
    context: Context,
    widgetId: Int,
    private val widgetType: StackWidgetType,
    private val habits: List<Habit>,
    stacked: Boolean = true
) : BaseWidget(context, widgetId, stacked) {
    override val defaultHeight: Int = 0
    override val defaultWidth: Int = 0

    override fun getOnClickPendingIntent(context: Context): PendingIntent? = null

    override fun refreshData(v: View) {
        // unused
    }

    override fun buildView(): View? {
        // unused
        return null
    }

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val manager = AppWidgetManager.getInstance(context)
        val widgetPreferences = (context.applicationContext as HabitsApplication)
            .component.widgetPreferences
        val displayMode = MultiWidgetDisplayMode.fromValue(
            widgetPreferences.getWidgetDisplayMode(id)
        )
        val adapterViewId = StackWidgetType.getCollectionAdapterViewId(displayMode, widgetType)
        val remoteViews = RemoteViews(
            context.packageName,
            StackWidgetType.getCollectionLayoutId(displayMode, widgetType)
        )
        if (displayMode == MultiWidgetDisplayMode.ENHANCED_FLIPPER) {
            val carouselPrefs = context.getSharedPreferences(
                CarouselControlReceiver.PREFS,
                Context.MODE_PRIVATE
            )
            val intervalSeconds = carouselPrefs.getInt(CarouselControlReceiver.intervalKey(id), 5)
                .coerceIn(3, 60)
            val paused = carouselPrefs.getBoolean(CarouselControlReceiver.pausedKey(id), false)
            val showArrows = carouselPrefs.getBoolean(CarouselControlReceiver.arrowsKey(id), true)
            val separateNavigation = carouselPrefs.getBoolean(
                CarouselControlReceiver.separateNavigationKey(id), true
            )
            val navigationHeight = (38 * context.resources.displayMetrics.density).toInt()
            val itemHeight = if (separateNavigation) (height - navigationHeight).coerceAtLeast(1) else height
            val app = context.applicationContext as HabitsApplication
            val preferences = app.component.preferences

            // Build a ViewFlipper with one independent RemoteViews child per habit.
            // Unlike an AdapterViewFlipper, ViewFlipper supports RemoteViews.setFlipping,
            // so pause/resume and interval changes are controllable from the host.
            habits.forEach { habit ->
                val itemWidget: BaseWidget = when (widgetType) {
                    StackWidgetType.CHECKMARK -> CheckmarkWidget(context, id, habit, true)
                    StackWidgetType.FREQUENCY -> FrequencyWidget(
                        context, id, habit, preferences.firstWeekday, true
                    )
                    StackWidgetType.SCORE -> ScoreWidget(context, id, habit, true)
                    StackWidgetType.HISTORY -> HistoryWidget(context, id, habit, true)
                    StackWidgetType.STREAKS -> StreakWidget(context, id, habit, true)
                    StackWidgetType.UNMARKED_STREAKS -> UnmarkedStreakWidget(context, id, habit, true)
                    StackWidgetType.TARGET -> TargetWidget(context, id, habit, true)
                }
                itemWidget.setDimensions(
                    WidgetDimensions(width, itemHeight, width, itemHeight)
                )
                val itemViews = itemWidget.getCollectionItemRemoteViews(width, itemHeight)
                val clickIntent = when (widgetType) {
                    StackWidgetType.CHECKMARK -> if (habit.isNumerical) {
                        pendingIntentFactory.showNumberPicker(habit, getToday())
                    } else {
                        pendingIntentFactory.toggleCheckmark(habit, null)
                    }
                    StackWidgetType.FREQUENCY, StackWidgetType.SCORE, StackWidgetType.HISTORY,
                    StackWidgetType.STREAKS, StackWidgetType.UNMARKED_STREAKS, StackWidgetType.TARGET ->
                        pendingIntentFactory.showHabit(habit)
                }
                if (clickIntent != null) {
                    itemViews.setOnClickPendingIntent(R.id.button, clickIntent)
                }
                remoteViews.addView(adapterViewId, itemViews)
            }

            remoteViews.setTextViewText(R.id.carouselPage, "1 / ${habits.size}")
            remoteViews.setTextColor(
                R.id.carouselPage,
                if (paused) android.graphics.Color.RED else android.graphics.Color.WHITE
            )
            remoteViews.setViewVisibility(
                R.id.carouselPrevious,
                if (showArrows) View.VISIBLE else View.GONE
            )
            remoteViews.setViewVisibility(
                R.id.carouselNext,
                if (showArrows) View.VISIBLE else View.GONE
            )
            if (separateNavigation) {
                remoteViews.setViewPadding(adapterViewId, 0, navigationHeight, 0, 0)
            }
            val initialIndex = carouselPrefs.getInt(CarouselControlReceiver.indexKey(id), 0)
                .coerceIn(0, habits.lastIndex)
            remoteViews.setDisplayedChild(adapterViewId, initialIndex)
            remoteViews.setInt(adapterViewId, "setFlipInterval", intervalSeconds * 1000)
            CarouselControlReceiver.schedule(context, id, intervalSeconds, !paused)

            fun controlIntent(action: String, requestOffset: Int): PendingIntent {
                val intent = Intent(context, CarouselControlReceiver::class.java).apply {
                    this.action = action
                    data = Uri.parse("uhabits-carousel://$id/$requestOffset")
                    putExtra(CarouselControlReceiver.EXTRA_WIDGET_ID, id)
                }
                return PendingIntent.getBroadcast(
                    context,
                    id * 10 + requestOffset,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            remoteViews.setOnClickPendingIntent(
                R.id.carouselPrevious,
                controlIntent(CarouselControlReceiver.ACTION_PREVIOUS, 1)
            )
            remoteViews.setOnClickPendingIntent(
                R.id.carouselNext,
                controlIntent(CarouselControlReceiver.ACTION_NEXT, 2)
            )
            remoteViews.setOnClickPendingIntent(
                R.id.carouselPage,
                controlIntent(CarouselControlReceiver.ACTION_TOGGLE_PAUSE, 3)
            )
        } else {
            // Stop any enhanced-carousel alarm before rendering one of the other modes.
            CarouselControlReceiver.schedule(
                context,
                id,
                context.getSharedPreferences(
                    CarouselControlReceiver.PREFS,
                    Context.MODE_PRIVATE
                ).getInt(CarouselControlReceiver.intervalKey(id), 5),
                false
            )
            val serviceIntent = Intent(context, StackWidgetService::class.java)
            val habitIds = StringUtils.joinLongs(habits.map { it.id!! }.toLongArray())
            serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            serviceIntent.putExtra(StackWidgetService.WIDGET_TYPE, widgetType.value)
            serviceIntent.putExtra(StackWidgetService.HABIT_IDS, habitIds)
            serviceIntent.putExtra(StackWidgetService.DISPLAY_MODE, displayMode.value)
            serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
            remoteViews.setRemoteAdapter(adapterViewId, serviceIntent)
            manager.notifyAppWidgetViewDataChanged(id, adapterViewId)
            remoteViews.setEmptyView(
                adapterViewId,
                StackWidgetType.getCollectionEmptyViewId(displayMode, widgetType)
            )
            remoteViews.setPendingIntentTemplate(
                adapterViewId,
                StackWidgetType.getPendingIntentTemplate(pendingIntentFactory, widgetType, habits)
            )
        }
        return remoteViews
    }
}
