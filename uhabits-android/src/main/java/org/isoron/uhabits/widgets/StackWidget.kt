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
import org.isoron.platform.utils.StringUtils
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.receivers.WidgetReceiver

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
        val serviceIntent = Intent(context, StackWidgetService::class.java)
        val habitIds = StringUtils.joinLongs(habits.map { it.id!! }.toLongArray())

        serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        serviceIntent.putExtra(StackWidgetService.WIDGET_TYPE, widgetType.value)
        serviceIntent.putExtra(StackWidgetService.HABIT_IDS, habitIds)
        serviceIntent.putExtra(StackWidgetService.DISPLAY_MODE, displayMode.value)
        val rebindGeneration = context.getSharedPreferences(REBIND_PREFS, Context.MODE_PRIVATE)
            .getInt("widget_$id", 0)
        serviceIntent.putExtra(StackWidgetService.REBIND_GENERATION, rebindGeneration)
        serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
        ComboWidgetTrace.log(context, "StackWidget getRemoteViews binding adapter widgetId=$id type=$widgetType mode=$displayMode habits=${habits.size}")
        remoteViews.setRemoteAdapter(
            adapterViewId,
            serviceIntent
        )
        if (displayMode == MultiWidgetDisplayMode.MANUAL && habits.isNotEmpty()) {
            val savedIndex = context.getSharedPreferences(
                "manual_widget_navigation",
                Context.MODE_PRIVATE
            ).getInt("index_$id", 0).coerceIn(0, habits.lastIndex)
            remoteViews.setDisplayedChild(adapterViewId, savedIndex)
        }
        remoteViews.setEmptyView(
            adapterViewId,
            StackWidgetType.getCollectionEmptyViewId(displayMode, widgetType)
        )
        remoteViews.setPendingIntentTemplate(
            adapterViewId,
            StackWidgetType.getPendingIntentTemplate(pendingIntentFactory, widgetType, habits)
        )
        if (displayMode == MultiWidgetDisplayMode.MANUAL) {
            val previousIntent = Intent(context, WidgetReceiver::class.java).apply {
                action = WidgetReceiver.ACTION_SHOW_PREVIOUS_WIDGET_CARD
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(WidgetReceiver.EXTRA_MANUAL_CARD_COUNT, habits.size)
                putExtra(WidgetReceiver.EXTRA_MANUAL_WIDGET_TYPE, widgetType.value)
            }
            val nextIntent = Intent(context, WidgetReceiver::class.java).apply {
                action = WidgetReceiver.ACTION_SHOW_NEXT_WIDGET_CARD
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(WidgetReceiver.EXTRA_MANUAL_CARD_COUNT, habits.size)
                putExtra(WidgetReceiver.EXTRA_MANUAL_WIDGET_TYPE, widgetType.value)
            }
            remoteViews.setOnClickPendingIntent(
                R.id.manualPreviousArea,
                PendingIntent.getBroadcast(
                    context, id * 2, previousIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            remoteViews.setOnClickPendingIntent(
                R.id.manualNextArea,
                PendingIntent.getBroadcast(
                    context, id * 2 + 1, nextIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        return remoteViews
    }

    companion object {
        private const val REBIND_PREFS = "stack_widget_adapter_rebind"

        /** Force Android to create a fresh RemoteViewsFactory on the next widget rebuild. */
        fun forceRebindAdapter(context: Context, widgetId: Int) {
            val prefs = context.getSharedPreferences(REBIND_PREFS, Context.MODE_PRIVATE)
            val next = prefs.getInt("widget_$widgetId", 0) + 1
            check(prefs.edit().putInt("widget_$widgetId", next).commit()) {
                "Could not persist collection adapter rebind generation for widget $widgetId"
            }
            ComboWidgetTrace.log(context, "StackWidget forced adapter rebind widgetId=$widgetId generation=$next")
        }
    }
}
