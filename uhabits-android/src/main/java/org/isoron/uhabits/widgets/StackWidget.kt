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
        val serviceIntent = Intent(context, StackWidgetService::class.java)
        val habitIds = StringUtils.joinLongs(habits.map { it.id!! }.toLongArray())

        serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        serviceIntent.putExtra(StackWidgetService.WIDGET_TYPE, widgetType.value)
        serviceIntent.putExtra(StackWidgetService.HABIT_IDS, habitIds)
        serviceIntent.putExtra(StackWidgetService.DISPLAY_MODE, displayMode.value)
        serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
        remoteViews.setRemoteAdapter(
            adapterViewId,
            serviceIntent
        )
        manager.notifyAppWidgetViewDataChanged(
            id,
            adapterViewId
        )
        remoteViews.setEmptyView(
            adapterViewId,
            StackWidgetType.getCollectionEmptyViewId(displayMode, widgetType)
        )
        remoteViews.setPendingIntentTemplate(
            adapterViewId,
            StackWidgetType.getPendingIntentTemplate(pendingIntentFactory, widgetType, habits)
        )

        if (displayMode == MultiWidgetDisplayMode.PAGER) {
            val pageCount = habits.size.coerceAtLeast(1)
            val page = widgetPreferences.getWidgetPagerPage(id).coerceIn(0, pageCount - 1)
            val showArrows = widgetPreferences.getWidgetPagerShowArrows(id)
            val overlay = widgetPreferences.getWidgetPagerNavigationOverlay(id)
            remoteViews.setTextViewText(R.id.pagerOverlayPageNumber, "${page + 1} / $pageCount")
            remoteViews.setTextViewText(R.id.pagerSeparatePageNumber, "${page + 1} / $pageCount")
            remoteViews.setViewVisibility(R.id.pagerOverlayNavigation, if (overlay) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.pagerSeparateNavigation, if (overlay) View.GONE else View.VISIBLE)
            remoteViews.setViewVisibility(R.id.pagerOverlayPrevious, if (showArrows) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.pagerOverlayNext, if (showArrows) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.pagerSeparatePrevious, if (showArrows) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.pagerSeparateNext, if (showArrows) View.VISIBLE else View.GONE)

            val previousIntent = Intent(context, MultiWidgetPagerReceiver::class.java).apply {
                action = MultiWidgetPagerReceiver.ACTION_PREVIOUS
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            }
            val nextIntent = Intent(context, MultiWidgetPagerReceiver::class.java).apply {
                action = MultiWidgetPagerReceiver.ACTION_NEXT
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            }
            val previousPending = PendingIntent.getBroadcast(
                context, id * 2, previousIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val nextPending = PendingIntent.getBroadcast(
                context, id * 2 + 1, nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            remoteViews.setOnClickPendingIntent(R.id.pagerOverlayPrevious, previousPending)
            remoteViews.setOnClickPendingIntent(R.id.pagerSeparatePrevious, previousPending)
            remoteViews.setOnClickPendingIntent(R.id.pagerOverlayNext, nextPending)
            remoteViews.setOnClickPendingIntent(R.id.pagerSeparateNext, nextPending)
        }
        return remoteViews
    }
}
