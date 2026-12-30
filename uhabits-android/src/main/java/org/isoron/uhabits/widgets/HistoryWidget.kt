/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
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
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RemoteViews
import org.isoron.platform.gui.AndroidDataView
import org.isoron.platform.gui.CalendarScrollController
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.core.ui.views.WidgetTheme
import org.isoron.uhabits.core.preferences.WhiteOutlineTarget
import org.isoron.uhabits.utils.SpecialDateMarkerStore
import org.isoron.uhabits.widgets.views.GraphWidgetView
import java.util.Locale
import kotlin.math.roundToInt

class HistoryWidget(
    context: Context,
    id: Int,
    private val habit: Habit,
    stacked: Boolean = false
) : BaseWidget(context, id, stacked) {

    override val defaultHeight: Int = 250
    override val defaultWidth: Int = 250

    // Width and height are independently classified for each portrait/landscape render.
    private var currentWeekCount = 19
    private var currentRowCount = 1

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val density = context.resources.displayMetrics.density
        val displayWidthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        // Android 10 does not expose the launcher's integer cell span to AppWidgetProvider.
        // Use the real allocated widget width against five equal screen-width bands.
        // AppWidget OPTION_* dimensions omit the standard outer widget inset, so
        // compensate approximately for that inset before rounding to the nearest band.
        val estimatedCellWidthPx = displayWidthPx / 5f
        val widgetWidthWithInsetsPx = width + 30f * density
        val widthSpan = (widgetWidthWithInsetsPx / estimatedCellWidthPx)
            .roundToInt()
            .coerceIn(1, 5)
        // The widget provider's minHeight/minResizeHeight keeps the footprint at two cells or taller.
        val defaults = intArrayOf(1, 6, 10, 15, 19)
        val key = "history_widget_weeks_$widthSpan"
        currentWeekCount = androidx.preference.PreferenceManager
            .getDefaultSharedPreferences(context)
            .getInt(key, defaults[widthSpan - 1])
            .coerceAtLeast(1)
        // GraphWidgetView reserves its title and frame insets before the calendar viewport.
        // Keep a conservative 40dp allowance so row-count selection matches the actual chart area.
        val availableCalendarHeight = (height - 40f * density).toInt().coerceAtLeast(1)
        // widget_graph reserves 8dp on each horizontal side for the history content.
        val calendarWidth = (width - 16f * density).toInt().coerceAtLeast(1)
        val rowHeight = calculateRowHeight(calendarWidth, density)
        currentRowCount = (availableCalendarHeight / rowHeight).coerceAtLeast(1)
        return super.getRemoteViews(width, height)
    }

    private fun calculateRowHeight(widthPx: Int, density: Float): Int {
        // HistoryChart reserves a narrow weekday-label column. Keep a little
        // extra width here so every configured week column remains fully visible.
        val chartPadding = 5f
        val weekdayLabelReserve = 16f * density
        val squareSize = (widthPx - chartPadding - weekdayLabelReserve)
            .coerceAtLeast(1f) / currentWeekCount.coerceAtLeast(1)
        return kotlin.math.ceil(squareSize * 8f + chartPadding).toInt().coerceAtLeast(1)
    }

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
        (widgetView.dataView as HistoryWidgetCalendarRowsView).setState(
            model,
            SpecialDateMarkerStore.getMarkers(context, habit.id!!),
            prefs.historyChartWhiteWeight
        )
    }

    /**
     * Returns the exact color applied to this history widget's title text.
     * Stack sequence dots represent whole widgets, not the changing date status.
     */
    fun titleTextColor(): Int {
        val titleView = buildView()!!.findViewById<android.widget.TextView>(org.isoron.uhabits.R.id.title)
        return titleView.currentTextColor
    }

    /**
     * Uses the same HistoryChart date-text calculation as the calendar itself.
     * This value is used only for this habit's dot in a HISTORY/STACK sequence.
     */
    fun todayDateTextColor(): Int {
        val theme = widgetTheme()
        val model = HistoryCardPresenter.buildState(
            habit = habit,
            firstWeekday = prefs.firstWeekday,
            theme = theme,
            whitePreferenceWeight = prefs.historyChartWhiteWeight
        )
        val chart = HistoryChart(
            today = model.today,
            paletteColor = habit.color,
            theme = model.theme,
            dateFormatter = JavaLocalDateFormatter(Locale.getDefault()),
            firstWeekday = model.firstWeekday,
            series = model.series,
            defaultSquare = model.defaultSquare,
            notesIndicators = model.notesIndicators,
            whitePreferenceWeight = model.whitePreferenceWeight
        )
        val color = chart.getTodayDateTextColor()
        return AndroidColor.argb(
            (color.alpha * 255).roundToInt(),
            (color.red * 255).roundToInt(),
            (color.green * 255).roundToInt(),
            (color.blue * 255).roundToInt()
        )
    }

    override fun buildView() =
        GraphWidgetView(
            context,
            HistoryWidgetCalendarRowsView(
                context = context,
                weekCount = currentWeekCount,
                chartCount = currentRowCount,
                createChart = {
                    HistoryChart(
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
                        whitePreferenceWeight = prefs.historyChartWhiteWeight,
                        targetVisibleColumnCount = currentWeekCount
                    )
                }
            )
        ).apply {
            setTitle(habit.name)
            applyWidgetTitleColor(this)
        }
}

/**
 * Multiple fixed-height viewports onto one continuous HistoryChart date strip.
 * This deliberately mirrors HistoryCardView's shared-row dataOffset strategy:
 * each following viewport starts exactly one visible row of week columns older.
 */
private class HistoryWidgetCalendarRowsView(
    context: Context,
    private val weekCount: Int,
    chartCount: Int,
    createChart: () -> HistoryChart
) : LinearLayout(context) {

    private val scrollController = CalendarScrollController(context)
    private val charts = List(chartCount) { createChart() }
    private val rows = charts.map { chart ->
        AndroidDataView(context).apply {
            view = chart
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            onDataDrawn = { configureSharedRows() }
        }
    }

    init {
        orientation = VERTICAL
        clipChildren = true
        clipToPadding = true
        rows.forEach { addView(it) }
    }

    fun setState(
        state: HistoryCardState,
        markers: Map<String, org.isoron.uhabits.core.ui.views.SpecialDateMarker>,
        whitePreferenceWeight: Double
    ) {
        charts.forEach { chart ->
            chart.today = state.today
            chart.paletteColor = state.color
            chart.theme = state.theme
            chart.dateFormatter = JavaLocalDateFormatter(Locale.getDefault())
            chart.firstWeekday = state.firstWeekday
            chart.series = state.series
            chart.defaultSquare = state.defaultSquare
            chart.notesIndicators = state.notesIndicators
            chart.specialDateMarkers = markers
            chart.whitePreferenceWeight = whitePreferenceWeight
        }
        rows.forEach { it.postInvalidate() }
    }

    private fun configureSharedRows() {
        val columns = charts.firstOrNull()?.visibleColumnCount ?: 0
        if (columns <= 0) return
        rows.forEachIndexed { index, row ->
            row.useSharedCalendarScrollController(scrollController, index, columns)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalHeight = MeasureSpec.getSize(heightMeasureSpec)
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec)
        val density = resources.displayMetrics.density
        val chartPadding = 5f
        val weekdayLabelReserve = 16f * density
        val squareSize = (availableWidth - chartPadding - weekdayLabelReserve)
            .coerceAtLeast(1f) / weekCount.coerceAtLeast(1)
        val desiredRowHeight = kotlin.math.ceil(squareSize * 8f + chartPadding).toInt().coerceAtLeast(1)
        // If the widget is too short for the width-derived ideal, one complete
        // row still fits by using the available height; multiple rows never clip.
        val rowHeight = minOf(desiredRowHeight, (totalHeight / rows.size.coerceAtLeast(1)).coerceAtLeast(1))
        rows.forEach { row ->
            val params = row.layoutParams as LayoutParams
            if (params.height != rowHeight) {
                params.height = rowHeight
                row.layoutParams = params
            }
        }

        val contentHeight = rowHeight * rows.size
        val freeHeight = (totalHeight - contentHeight).coerceAtLeast(0)
        val topSpace = freeHeight / 2
        setPadding(paddingLeft, topSpace, paddingRight, freeHeight - topSpace)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
