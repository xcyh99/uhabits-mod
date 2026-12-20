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
import android.graphics.Color
import android.view.View
import androidx.preference.PreferenceManager
import org.isoron.uhabits.R
import org.isoron.uhabits.receivers.WidgetReceiver
import org.isoron.platform.gui.AndroidDataView
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.core.ui.views.WidgetTheme
import org.isoron.uhabits.core.preferences.WhiteOutlineTarget
import org.isoron.uhabits.widgets.views.GraphWidgetView
import java.util.Locale

class HistoryWidget(
    context: Context,
    id: Int,
    private val habit: Habit,
    stacked: Boolean = false
) : BaseWidget(context, id, stacked) {

    override val defaultHeight: Int = 250
    override val defaultWidth: Int = 250

    private fun widgetTheme(): WidgetTheme {
        val calendar = prefs.getWhiteOutlineSettings(WhiteOutlineTarget.WIDGET_CALENDAR)
        return WidgetTheme(
            isDarkWidgetTheme,
            calendarThreshold = calendar.threshold,
            calendarWidth = calendar.width
        )
    }

    override fun getOnClickPendingIntent(context: Context): PendingIntent {
        return pendingIntentFactory.showHabit(habit)
    }

    override fun refreshData(view: View) {
        val widgetView = view as GraphWidgetView
        widgetView.setBackgroundAlpha(preferedBackgroundAlpha)
        if (preferedBackgroundAlpha >= 255) widgetView.setShadowAlpha(0x4f)
        if (stacked) {
            val widgetPreferences = (context.applicationContext as org.isoron.uhabits.HabitsApplication)
                .component.widgetPreferences
            val defaultColor = org.isoron.uhabits.utils.StyledResources(context)
                .getColor(org.isoron.uhabits.R.attr.cardBgColor)
            widgetView.setCardBackgroundStyle(
                widgetPreferences.getHistoryCardBackgroundColor(id) ?: defaultColor,
                widgetPreferences.getHistoryCardBackgroundAlpha(id)
            )
        }
        val model = HistoryCardPresenter.buildState(
            habit = habit,
            firstWeekday = prefs.firstWeekday,
            theme = widgetTheme()
        )
        (widgetView.dataView as AndroidDataView).apply {
            val historyChart = (this.view as HistoryChart)
            val navigation = context.getSharedPreferences(NAVIGATION_PREFS, Context.MODE_PRIVATE)
            // HistoryChart.dataOffset is measured in calendar weeks, not days.
            historyChart.dataOffset = navigation.getInt(offsetKey(id, habit.id!!), 0).coerceAtLeast(0)
            historyChart.series = model.series
            historyChart.defaultSquare = model.defaultSquare
            historyChart.notesIndicators = model.notesIndicators
            // Apply the live parameter-center value on every widget refresh.
            historyChart.whitePreferenceWeight = prefs.historyChartWhiteWeight
        }
    }

    override fun configureHistoryNavigation(remoteViews: android.widget.RemoteViews) {
        val defaults = PreferenceManager.getDefaultSharedPreferences(context)
        val segmentCount = defaults.getInt(PREF_SEGMENT_COUNT, 6).coerceIn(4, 12)
        val navigation = context.getSharedPreferences(NAVIGATION_PREFS, Context.MODE_PRIVATE)
        val offset = navigation.getInt(offsetKey(id, habit.id!!), 0).coerceAtLeast(0)
        val span = defaults.getInt(PREF_WEEKS_PER_SEGMENT, 1).coerceIn(1, 5)
        val windowSize = segmentCount * span
        val windowBase = (offset / windowSize) * windowSize
        val activeIndex = if (offset == 0) segmentCount - 1 else {
            (segmentCount - 1 - ((offset - windowBase) / span).coerceIn(0, segmentCount - 1))
        }
        remoteViews.setViewVisibility(R.id.historyNavigationTrack, View.VISIBLE)
        HISTORY_SEGMENT_VIEW_IDS.forEachIndexed { index, viewId ->
            if (index < segmentCount) {
                remoteViews.setViewVisibility(viewId, View.VISIBLE)
                remoteViews.setInt(
                    HISTORY_SEGMENT_MARK_IDS[index],
                    "setBackgroundColor",
                    if (index == activeIndex) Color.rgb(45, 145, 255) else Color.rgb(135, 140, 148)
                )
                if (!stacked) {
                    val intent = Intent(context, WidgetReceiver::class.java).apply {
                        action = WidgetReceiver.ACTION_HISTORY_NAVIGATE
                        data = android.net.Uri.parse("uhabits://history/" + id + "/" + habit.id + "/" + index)
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        putExtra(WidgetReceiver.EXTRA_HISTORY_HABIT_ID, habit.id!!)
                        putExtra(WidgetReceiver.EXTRA_HISTORY_SEGMENT, index)
                    }
                    val pending = PendingIntent.getBroadcast(
                        context,
                        id * 31 + habit.id!!.toInt() * 13 + index,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    remoteViews.setOnClickPendingIntent(viewId, pending)
                }
            } else {
                remoteViews.setViewVisibility(viewId, View.GONE)
            }
        }
    }

    override fun buildView() =
        GraphWidgetView(
            context,
            AndroidDataView(context).apply {
                view = HistoryChart(
                    today = getToday(),
                    paletteColor = habit.color,
                    theme = widgetTheme(),
                    dateFormatter = JavaLocalDateFormatter(Locale.getDefault()),
                    firstWeekday = prefs.firstWeekday,
                    series = listOf(),
                    defaultSquare = HistoryChart.Square.OFF,
                    notesIndicators = listOf(),
                    padding = 2.5,
                    compactWeekdayLabels = true,
                    whitePreferenceWeight = prefs.historyChartWhiteWeight
                )
            }
        ).apply {
            setTitle(habit.name)
            applyWidgetTitleColor(this)
        }

    companion object {
        const val NAVIGATION_PREFS = "history_widget_navigation"
        const val PREF_SEGMENT_COUNT = "history_widget_segment_count"
        const val PREF_WEEKS_PER_SEGMENT = "history_widget_weeks_per_segment"
        fun offsetKey(widgetId: Int, habitId: Long) = "offset_" + widgetId + "_" + habitId
        val HISTORY_SEGMENT_VIEW_IDS = intArrayOf(
            R.id.historySegment0, R.id.historySegment1, R.id.historySegment2,
            R.id.historySegment3, R.id.historySegment4, R.id.historySegment5,
            R.id.historySegment6, R.id.historySegment7, R.id.historySegment8,
            R.id.historySegment9, R.id.historySegment10, R.id.historySegment11
        )
        val HISTORY_SEGMENT_MARK_IDS = intArrayOf(
            R.id.historySegmentMark0, R.id.historySegmentMark1, R.id.historySegmentMark2,
            R.id.historySegmentMark3, R.id.historySegmentMark4, R.id.historySegmentMark5,
            R.id.historySegmentMark6, R.id.historySegmentMark7, R.id.historySegmentMark8,
            R.id.historySegmentMark9, R.id.historySegmentMark10, R.id.historySegmentMark11
        )
    }
}
