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
import androidx.preference.PreferenceManager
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

    companion object {
        const val KEY_WIDTH_MODE = "history_widget_width_mode"
        const val KEY_SCREEN_GRID_COLUMNS = "history_widget_screen_grid_columns"
        const val KEY_WEEK_COUNT_PREFIX = "history_widget_weeks_"
        const val WIDTH_MODE_ADAPTIVE = 0
        const val WIDTH_MODE_MANUAL = 1

        fun defaultWeeksForSpan(span: Int): Int? = when (span) {
            1 -> 1
            2 -> 6
            3 -> 10
            4 -> 15
            5 -> 19
            else -> null
        }

        internal fun calculateManualWidthSpan(widgetWidthPx: Int, screenWidthPx: Int, totalColumns: Int): Int {
            val safeColumns = totalColumns.coerceAtLeast(1)
            if (screenWidthPx <= 0 || widgetWidthPx <= 0) return 1
            return (widgetWidthPx.toDouble() * safeColumns / screenWidthPx)
                .roundToInt().coerceIn(1, safeColumns)
        }
    }

    private var currentManualWeekCount: Int? = null

    override val defaultHeight: Int = 250
    override val defaultWidth: Int = 250

    // AppWidget dimensions are supplied in pixels. the history widget declares a 100dp minimum height for two cells.
    // Including Android's 30dp outer grid allowance gives a 65dp cell.
    // Keep this local to this render so portrait and landscape are classified
    // independently by BaseWidget's two RemoteViews builds.
    private var currentHeightSpan = 2

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val density = context.resources.displayMetrics.density
        val heightDp = height / density
        currentHeightSpan = ((heightDp + 30f) / 65f).roundToInt().coerceIn(1, 6)

        // Adaptive mode deliberately leaves HistoryChart's original sizing untouched.
        // Manual mode uses the user-provided total launcher columns and the actual
        // screen/widget pixel widths; no guessed provider-minWidth conversion is used.
        val store = PreferenceManager.getDefaultSharedPreferences(context)
        val mode = store.getInt(KEY_WIDTH_MODE, WIDTH_MODE_ADAPTIVE)
        currentManualWeekCount = if (mode == WIDTH_MODE_MANUAL) {
            val totalColumns = store.getInt(KEY_SCREEN_GRID_COLUMNS, 5).coerceAtLeast(1)
            val span = calculateManualWidthSpan(
                widgetWidthPx = width,
                screenWidthPx = context.resources.displayMetrics.widthPixels,
                totalColumns = totalColumns
            )
            val defaultWeeks = defaultWeeksForSpan(span) ?: 1
            store.getInt("$KEY_WEEK_COUNT_PREFIX$span", defaultWeeks).coerceAtLeast(1)
        } else {
            null
        }
        return super.getRemoteViews(width, height)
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
                heightSpan = currentHeightSpan,
                // Keep enough fixed-height calendar viewports for every supported widget size.
                // The parent clips the unused portion of the final viewport.
                chartCount = 6,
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
                        targetVisibleColumnCount = currentManualWeekCount
                    )
                }
            )
        ).apply {
            setTitle(habit.name)
            applyWidgetTitleColor(this)

            // Compress the three history-widget-only blank areas:
            // outer top/bottom padding (4dp + 8dp) and the title-to-calendar
            // gap (-2dp). The calendar viewport measurement compensates for
            // these 14dp so its 2-cell drawing scale remains unchanged.
            val innerFrame = findViewById<ViewGroup>(org.isoron.uhabits.R.id.innerFrame)
            innerFrame?.setPadding(
                innerFrame.paddingLeft,
                0,
                innerFrame.paddingRight,
                0
            )
            val titleView = findViewById<android.widget.TextView>(org.isoron.uhabits.R.id.title)
            (titleView.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                params.bottomMargin = (-2f * context.resources.displayMetrics.density).roundToInt()
                titleView.layoutParams = params
            }
        }
}

/**
 * Multiple fixed-height viewports onto one continuous HistoryChart date strip.
 * This deliberately mirrors HistoryCardView's shared-row dataOffset strategy:
 * each following viewport starts exactly one visible row of week columns older.
 */
private class HistoryWidgetCalendarRowsView(
    context: Context,
    private val heightSpan: Int,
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
        val density = resources.displayMetrics.density
        val extraGridHeight = (heightSpan - 2).coerceAtLeast(0) * 65f * density
        // Undo the extra measured height contributed by the three compressed
        // blank areas, then remove all cells above the original two-cell size.
        // Every viewport therefore has exactly the height it had at 2 cells.
        val compressedSpacing = (14f * density).roundToInt()
        val rowHeight = (
            totalHeight - extraGridHeight.roundToInt() - compressedSpacing
        ).coerceAtLeast((40f * density).roundToInt())
        rows.forEach { row ->
            val params = row.layoutParams as LayoutParams
            if (params.height != rowHeight) {
                params.height = rowHeight
                row.layoutParams = params
            }
        }

        // Do not center or scale the calendar rows to fill the remaining space.
        // The final row is allowed to be partial and is clipped by this parent.
        setPadding(paddingLeft, 0, paddingRight, 0)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
