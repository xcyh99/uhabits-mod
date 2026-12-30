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
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.preference.PreferenceManager
import org.isoron.platform.gui.AndroidDataView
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
        const val KEY_MANUAL_CELL_HEIGHT_DP = "history_widget_manual_cell_height_dp"
        const val KEY_CALIBRATION_LINES_ENABLED = "history_widget_calibration_lines_enabled"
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

    // History row sizing uses only the user's calibrated cell height.
    private var currentHeightSpan = 2
    private var configuredCellHeightDp = 100f

    private fun loadManualCellHeightDp(): Float {
        return androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getFloat(KEY_MANUAL_CELL_HEIGHT_DP, 100f)
            .coerceIn(30f, 200f)
    }

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val density = context.resources.displayMetrics.density
        val heightDp = height / density
        configuredCellHeightDp = loadManualCellHeightDp()
        currentHeightSpan = ((heightDp + 30f) / configuredCellHeightDp).roundToInt().coerceAtLeast(1)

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
     * Builds the actual in-process widget view for instrumentation tests.
     * Calling getRemoteViews first applies the same launcher dimensions used
     * by production before the test inspects the underlying calendar rows.
     */
    internal fun createViewForTesting(width: Int, height: Int): GraphWidgetView {
        getRemoteViews(width, height)
        return (buildView() as GraphWidgetView).also { refreshData(it) }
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
                configuredCellHeightDp = configuredCellHeightDp,
                chartCount = 4,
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
            val calibrationEnabled = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(KEY_CALIBRATION_LINES_ENABLED, false)
            setCalibrationOverlay(calibrationEnabled, configuredCellHeightDp)
        }
}

/**
 * History widgets are static date overviews. Keep AndroidDataView's drawing
 * behavior, but do not accept its drag/fling gesture handler.
 */
private class StaticHistoryCalendarDataView(context: Context) : AndroidDataView(context) {
    override fun onTouchEvent(event: MotionEvent): Boolean = false
}

/**
 * Fixed, non-scrollable rows of one continuous HistoryChart date sequence.
 * Each row is assigned a fixed date offset: row zero is newest, and each
 * following row continues into the immediately preceding (older) weeks.
 */
private class HistoryWidgetCalendarRowsView(
    context: Context,
    private val heightSpan: Int,
    private val configuredCellHeightDp: Float,
    chartCount: Int,
    createChart: () -> HistoryChart
) : LinearLayout(context) {

    private val charts = List(chartCount) { createChart() }
    private val rows = charts.map { chart ->
        StaticHistoryCalendarDataView(context).apply {
            view = chart
            visibility = View.GONE
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            onDataDrawn = { configureFixedRows() }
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
        // Wait until the charts have measured their visible week columns,
        // then assign fixed offsets on the non-scrollable date sequence.
        post {
            configureFixedRows()
            rows.forEach { it.postInvalidate() }
        }
    }

    private fun configureFixedRows() {
        val columns = charts.firstOrNull()?.visibleColumnCount ?: 0
        if (columns <= 0) return
        charts.forEachIndexed { index, chart ->
            // HistoryChart advances one week per column. A row offset of
            // index * columns therefore starts exactly after the newer row,
            // with no overlap or gap, and never depends on scroll state.
            val fixedOffset = index * columns
            if (chart.dataOffset != fixedOffset) chart.dataOffset = fixedOffset
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalHeight = MeasureSpec.getSize(heightMeasureSpec)
        val density = resources.displayMetrics.density
        val minimumRowHeight = (40f * density).roundToInt()
        val rowHeight = if (heightSpan <= 2) {
            // Preserve the exact two-cell, single-row baseline.
            totalHeight
        } else {
            // Keep every row at the same calibrated viewport height as the
            // original two-cell calendar. The widget's real content height
            // determines how many complete rows can fit.
            val reservedHeight =
                (heightSpan - 2).coerceAtLeast(0) * configuredCellHeightDp * density
            (totalHeight - reservedHeight.roundToInt()).coerceAtLeast(minimumRowHeight)
        }

        val visibleRowCount = if (heightSpan <= 2) {
            1
        } else {
            (totalHeight / rowHeight).coerceIn(1, 4)
        }
        rows.forEachIndexed { index, row ->
            row.visibility = if (index < visibleRowCount) View.VISIBLE else View.GONE
            val params = row.layoutParams as LayoutParams
            if (params.height != rowHeight) {
                params.height = rowHeight
                row.layoutParams = params
            }
        }

        val contentHeight = rowHeight * visibleRowCount
        val freeHeight = (totalHeight - contentHeight).coerceAtLeast(0)
        val topSpace = if (heightSpan == 5) freeHeight / 2 else 0
        setPadding(paddingLeft, topSpace, paddingRight, freeHeight - topSpace)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
