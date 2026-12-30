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
import kotlin.math.ceil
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
            // Launcher cell gaps and outer widget margins make a full-span widget
            // slightly narrower than the physical screen. Round upward so a
            // true N-column widget is not incorrectly assigned to N-1.
            return ceil(widgetWidthPx.toDouble() * safeColumns / screenWidthPx)
                .toInt().coerceIn(1, safeColumns)
        }

        /** Resolve the configured weeks for the detected width tier.
         * A saved value always wins (for example, 5 columns may be set to 20 weeks).
         * Only tiers 1..5 have documented defaults; later tiers must be configured.
         */
        internal fun resolveManualWeekCount(span: Int, configuredWeeks: Int?): Int {
            return (configuredWeeks ?: defaultWeeksForSpan(span) ?: 0).coerceAtLeast(0)
        }

        internal fun calculateManualRowHeight(totalHeightPx: Int, rowCount: Int, rowGapPx: Int): Int {
            val safeCount = rowCount.coerceAtLeast(1)
            val gaps = rowGapPx.coerceAtLeast(0) * (safeCount - 1)
            return ((totalHeightPx - gaps).coerceAtLeast(safeCount) / safeCount).coerceAtLeast(1)
        }

        internal fun calculateManualVisibleRowCount(
            totalHeightPx: Int,
            requestedRows: Int,
            rowGapPx: Int,
            requiredRowHeightPx: Int
        ): Int {
            val requested = requestedRows.coerceAtLeast(1)
            val required = requiredRowHeightPx.coerceAtLeast(1)
            val gap = rowGapPx.coerceAtLeast(0)
            if (totalHeightPx <= 0) return 0
            // The row height is derived from the width-limited square size,
            // not from an arbitrary fraction of the widget height. This keeps
            // every row's configured week count and square size unchanged.
            if (totalHeightPx < required) return 0
            return ((totalHeightPx + gap) / (required + gap))
                .coerceIn(1, requested)
        }
    }

    private var currentManualWeekCount: Int? = null
    private var currentManualConfigMissingSpan: Int? = null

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
            val configuredWeeks = if (store.contains("$KEY_WEEK_COUNT_PREFIX$span")) {
                store.getInt("$KEY_WEEK_COUNT_PREFIX$span", 0)
            } else {
                null
            }
            val resolvedWeeks = resolveManualWeekCount(span, configuredWeeks)
            currentManualConfigMissingSpan = span.takeIf { resolvedWeeks <= 0 }
            resolvedWeeks.takeIf { it > 0 } ?: 0
        } else {
            currentManualConfigMissingSpan = null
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

    override fun buildView(): GraphWidgetView {
        currentManualConfigMissingSpan?.let { missingSpan ->
            val message = TextView(context).apply {
                text = "请先在历史组件设置中填写 $missingSpan 格周数"
                gravity = android.view.Gravity.CENTER
                textSize = 13f
                setPadding(8, 8, 8, 8)
            }
            return GraphWidgetView(context, message).apply {
                setTitle(habit.name)
                applyWidgetTitleColor(this)
            }
        }
        val rowsView = HistoryWidgetCalendarRowsView(
            context = context,
            heightSpan = currentHeightSpan,
            chartCount = when (currentHeightSpan) {
                in 4..5 -> 2
                in 6..Int.MAX_VALUE -> 3
                else -> 1
            },
            manualSizingEnabled = currentManualWeekCount != null,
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
        return GraphWidgetView(context, rowsView).apply {
            if (currentManualWeekCount != null) useCompactHistoryCalendarSpacing()
            setTitle(habit.name)
            applyWidgetTitleColor(this)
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
    private val manualSizingEnabled: Boolean,
    createChart: () -> HistoryChart
) : LinearLayout(context) {

    private val scrollController = CalendarScrollController(context)
    private val charts = List(chartCount) { createChart() }
    private var lastManualMeasureWidth = -1
    private var lastManualMeasureHeight = -1
    private var manualContentRowHeightPx: Int? = null
    private var manualVisibleRowCount = 1
    private val rows = charts.map { chart ->
        AndroidDataView(context).apply {
            view = chart
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            onDataDrawn = {
                configureSharedRows()
                adjustManualRowHeightToMeasuredCalendar()
            }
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

    private fun adjustManualRowHeightToMeasuredCalendar() {
        if (!manualSizingEnabled) return
        val chart = charts.firstOrNull() ?: return
        if (chart.visibleSquareSize <= 0.0) return
        val density = resources.displayMetrics.density
        val widthLimitedHeight = ceil(chart.visibleWidthLimitedContentHeight * density)
            .toInt().coerceAtLeast(1)
        val totalHeight = lastManualMeasureHeight.takeIf { it > 0 } ?: height
        val rowGap = (4f * density).roundToInt()
        val visibleRows = HistoryWidget.calculateManualVisibleRowCount(
            totalHeight,
            rows.size,
            rowGap,
            widthLimitedHeight
        )
        // Width is the primary constraint. Keep the exact width-filling
        // square size even if the current height cannot contain the row;
        // in that case the row-count calculation hides it instead of shrinking it.
        val rowHeight = widthLimitedHeight
        if (manualVisibleRowCount != visibleRows || manualContentRowHeightPx != rowHeight) {
            // Use the width-constrained square size as the row's required height.
            // If all requested rows do not fit at that size, hide the extra rows;
            // never shrink the date cells merely to force another row in.
            manualVisibleRowCount = visibleRows
            manualContentRowHeightPx = rowHeight
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalHeight = MeasureSpec.getSize(heightMeasureSpec)
        val density = resources.displayMetrics.density
        val extraGridHeight = (heightSpan - 2).coerceAtLeast(0) * 65f * density

        if (manualSizingEnabled) {
            val measuredWidth = MeasureSpec.getSize(widthMeasureSpec)
            if (measuredWidth != lastManualMeasureWidth || totalHeight != lastManualMeasureHeight) {
                lastManualMeasureWidth = measuredWidth
                lastManualMeasureHeight = totalHeight
                manualContentRowHeightPx = null
                // Until the first chart draw reveals its exact width-derived row height,\n                // measure one row at the full available height. Never split height\n                // between rows: that would shrink the calendar before sizing it.\n                manualVisibleRowCount = 1
            }

            // Manual mode removes the outer spacing areas and keeps a fixed
            // 4dp gap. The first pass gives the first chart the entire available
            // viewport so it can calculate its width-derived square size. Once
            // drawn, every visible row gets that exact height; the height is never
            // divided among rows and therefore can never shrink the calendar.
            val rowGap = (4f * density).roundToInt()
            val visibleRowCount = if (manualContentRowHeightPx == null) {
                1.coerceAtMost(rows.size)
            } else {
                manualVisibleRowCount.coerceIn(0, rows.size)
            }
            val rowHeight = manualContentRowHeightPx ?: totalHeight

            rows.forEachIndexed { index, row ->
                val visible = index < visibleRowCount
                row.visibility = if (visible) View.VISIBLE else View.GONE
                val params = row.layoutParams as LayoutParams
                val nextHeight = if (visible) rowHeight else 0
                val nextGap = if (visible && index < visibleRowCount - 1) rowGap else 0
                if (params.height != nextHeight || params.bottomMargin != nextGap) {
                    params.height = nextHeight
                    params.bottomMargin = nextGap
                    row.layoutParams = params
                }
            }

            // Any unused height stays above the calendar rows. This keeps
            // equal row sizes, a fixed gap, and the final row bottom-anchored.
            val usedHeight = if (visibleRowCount > 0) {
                rowHeight * visibleRowCount + rowGap * (visibleRowCount - 1)
            } else {
                0
            }
            val topRemainder = (totalHeight - usedHeight).coerceAtLeast(0)
            setPadding(paddingLeft, topRemainder, paddingRight, 0)
        } else {
            // Adaptive mode is intentionally byte-for-byte equivalent in
            // measurement behavior to the 128.27 original implementation.
            val rowHeight = if (heightSpan <= 3) {
                totalHeight
            } else {
                (totalHeight - extraGridHeight.roundToInt())
                    .coerceAtLeast((40f * density).roundToInt())
            }
            rows.forEach { row ->
                row.visibility = View.VISIBLE
                val params = row.layoutParams as LayoutParams
                if (params.height != rowHeight || params.bottomMargin != 0) {
                    params.height = rowHeight
                    params.bottomMargin = 0
                    row.layoutParams = params
                }
            }
            val contentHeight = rowHeight * rows.size
            val freeHeight = (totalHeight - contentHeight).coerceAtLeast(0)
            val topSpace = if (heightSpan == 5) freeHeight / 2 else 0
            setPadding(paddingLeft, topSpace, paddingRight, freeHeight - topSpace)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
