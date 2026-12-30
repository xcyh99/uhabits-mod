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
        const val KEY_MANUAL_CELL_HEIGHT_DP = "history_widget_manual_cell_height_dp"
        const val KEY_CALIBRATION_LINES_ENABLED = "history_widget_calibration_lines_enabled"
        const val KEY_SIX_CELL_FOUR_ROWS_ENABLED = "history_widget_six_cell_four_rows_enabled"
        const val KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED = "history_widget_six_cell_force_four_rows_enabled"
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
        // Use the calibrated cell height as a minimum span boundary. Launchers can report
        // a 5x6 widget a little shorter than six full calibrated cells; rounding
        // with a fixed +30dp tolerance incorrectly classifies it as five cells.
        // ceil preserves a true 5x5 widget as five while recognizing any genuine
        // height beyond five calibrated cells as the sixth row.
        currentHeightSpan = ceil((heightDp / configuredCellHeightDp).toDouble()).toInt().coerceAtLeast(1)

        val store = PreferenceManager.getDefaultSharedPreferences(context)
        val totalColumns = store.getInt(KEY_SCREEN_GRID_COLUMNS, 5).coerceAtLeast(1)
        // Adaptive mode deliberately leaves HistoryChart's original sizing untouched.
        // Manual mode uses the user-provided total launcher columns and actual widget width.
        val mode = store.getInt(KEY_WIDTH_MODE, WIDTH_MODE_ADAPTIVE)
        currentManualWeekCount = if (mode == WIDTH_MODE_MANUAL) {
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
        run {
            val rowsView = HistoryWidgetCalendarRowsView(
                context = context,
                heightSpan = currentHeightSpan,
                configuredCellHeightDp = configuredCellHeightDp,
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
                        targetVisibleColumnCount = currentManualWeekCount,
                        // Only the explicit force-four-rows option on a six-cell-high widget
                        // removes the month-header row and reallocates its height to dates.
                        hideMonthHeader = currentHeightSpan == 6 &&
                            PreferenceManager.getDefaultSharedPreferences(context)
                                .getBoolean(KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED, false)
                    )
                }
            )
            GraphWidgetView(context, rowsView).apply {
                rowsView.onCompactLayoutChanged = { compact, zeroOuterSpacing ->
                    setCompactCalendarSpacing(compact, zeroOuterSpacing)
                }
                setTitle(habit.name)
                val widgetStore = PreferenceManager.getDefaultSharedPreferences(context)
                val sixCellFourRowsEnabled = widgetStore
                    .getBoolean(KEY_SIX_CELL_FOUR_ROWS_ENABLED, false)
                val forceFourRowsEnabled = widgetStore
                    .getBoolean(KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED, false)
                setTitleVisible(!(sixCellFourRowsEnabled && currentHeightSpan == 6 || forceFourRowsEnabled && currentHeightSpan == 6))
                applyWidgetTitleColor(this)
                val calibrationEnabled = PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(KEY_CALIBRATION_LINES_ENABLED, false)
                setCalibrationOverlay(calibrationEnabled, configuredCellHeightDp)
            }
        }
}

/**
 * History widgets are static date overviews. AndroidDataView is intentionally
 * disabled for touch input: its GestureDetector/OverScroller must not start
 * drag, fling, or snap animations in a desktop widget.
 */
private class HistoryWidgetCalendarRowsView(
    context: Context,
    private val heightSpan: Int,
    private val configuredCellHeightDp: Float,
    private val createChart: () -> HistoryChart
) : LinearLayout(context) {

    private val charts = mutableListOf<HistoryChart>()
    private val rows = mutableListOf<AndroidDataView>()
    private var currentState: HistoryCardState? = null
    private var currentMarkers: Map<String, org.isoron.uhabits.core.ui.views.SpecialDateMarker> = emptyMap()
    private var currentWhitePreferenceWeight: Double = 6.6
    private val dateFormatter = JavaLocalDateFormatter(Locale.getDefault())
    private var configuredColumns = 0
    private var configuredRowCount = 0
    private var compactLayout = false
    private var zeroSpacingLayout = false
    var onCompactLayoutChanged: ((Boolean, Boolean) -> Unit)? = null

    init {
        orientation = VERTICAL
        clipChildren = true
        clipToPadding = true
    }

    fun setState(
        state: HistoryCardState,
        markers: Map<String, org.isoron.uhabits.core.ui.views.SpecialDateMarker>,
        whitePreferenceWeight: Double
    ) {
        val previous = currentState
        val unchanged = previous != null &&
            previous.today == state.today &&
            previous.color == state.color &&
            previous.theme == state.theme &&
            previous.firstWeekday == state.firstWeekday &&
            previous.series == state.series &&
            previous.defaultSquare == state.defaultSquare &&
            previous.notesIndicators == state.notesIndicators &&
            currentMarkers == markers &&
            currentWhitePreferenceWeight == whitePreferenceWeight

        currentState = state
        currentMarkers = markers
        currentWhitePreferenceWeight = whitePreferenceWeight
        if (unchanged) return
        charts.forEach { applyState(it) }
        // The first row's draw establishes the actual week-column count. Its
        // callback configures every visible row once; subsequent draws are
        // ignored unless the measured column or row count changes.
        post {
            configureFixedRows()
            rows.forEach { it.postInvalidate() }
        }
    }

    private fun applyState(chart: HistoryChart) {
        val state = currentState ?: return
        chart.today = state.today
        chart.paletteColor = state.color
        chart.theme = state.theme
        chart.dateFormatter = dateFormatter
        chart.firstWeekday = state.firstWeekday
        chart.series = state.series
        chart.defaultSquare = state.defaultSquare
        chart.notesIndicators = state.notesIndicators
        chart.specialDateMarkers = currentMarkers
        chart.whitePreferenceWeight = currentWhitePreferenceWeight
    }

    /**
     * Create only the rows that fit completely in the measured widget viewport.
     * No hidden HistoryChart or AndroidDataView objects are retained.
     */
    private fun ensureRowCount(count: Int) {
        while (rows.size > count) {
            removeViewAt(rows.lastIndex)
            rows.removeAt(rows.lastIndex)
            charts.removeAt(charts.lastIndex)
        }
        while (rows.size < count) {
            val chart = createChart()
            applyState(chart)
            val row = AndroidDataView(context).apply {
                view = chart
                touchGesturesEnabled = false
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            row.onDataDrawn = if (rows.isEmpty()) {
                { configureFixedRows() }
            } else {
                null
            }
            charts.add(chart)
            rows.add(row)
            addView(row)
        }
        if (configuredRowCount != rows.size) {
            configuredRowCount = -1
        }
    }

    /**
     * A launcher resize creates a new bitmap with different measured bounds.
     * Invalidate the cached calendar geometry whenever either dimension changes
     * so the next draw recalculates the visible week columns and row offsets.
     *
     * This is deliberately tied to actual size changes, not every measure pass:
     * repeated layout passes at the same size remain cheap.
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w == oldw && h == oldh) return

        configuredColumns = 0
        configuredRowCount = -1

        rows.forEach { row ->
            row.requestLayout()
            row.invalidate()
        }

        // Run after the new child bounds have been applied. The first row's
        // onDataDrawn callback will configure again if HistoryChart reports a
        // newly calculated column count after drawing at the new width.
        post {
            configureFixedRows()
            rows.forEach { it.invalidate() }
        }
    }

    private fun configureFixedRows() {
        val columns = charts.firstOrNull()?.visibleColumnCount ?: 0
        if (columns <= 0) return
        if (columns == configuredColumns && charts.size == configuredRowCount) return
        charts.forEachIndexed { index, chart ->
            // HistoryChart advances one week per column. Each later row begins
            // immediately before the previous row, without overlap or gaps.
            chart.dataOffset = index * columns
        }
        configuredColumns = columns
        configuredRowCount = charts.size
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalHeight = MeasureSpec.getSize(heightMeasureSpec)
        val density = resources.displayMetrics.density
        val minimumRowHeight = (40f * density).roundToInt()
        val baseRowHeight = if (heightSpan <= 2) {
            // Preserve the exact two-cell, single-row baseline.
            totalHeight
        } else {
            // Keep the calibrated row viewport height; additional widget height
            // is allocated to complete rows rather than scaling existing rows.
            val reservedHeight =
                (heightSpan - 2).coerceAtLeast(0) * configuredCellHeightDp * density
            (totalHeight - reservedHeight.roundToInt()).coerceAtLeast(minimumRowHeight)
        }

        val baseRowCount = if (heightSpan <= 2) {
            1
        } else {
            (totalHeight / baseRowHeight).coerceIn(1, 4)
        }

        // Try one additional complete row only when the shortfall can be
        // absorbed by tightening the chart's outer padding and cell gaps.
        // The budget is deliberately small: date squares and text are not
        // aggressively scaled just to force another row into the widget.
        val widgetStore = PreferenceManager.getDefaultSharedPreferences(context)
        val sixCellFourRowsEnabled = heightSpan == 6 &&
            widgetStore.getBoolean(HistoryWidget.KEY_SIX_CELL_FOUR_ROWS_ENABLED, false)
        // The force option is strictly a six-cell-height option.
        // Width must never turn a genuinely five-cell-high widget into six cells.
        val forceFourRowsEnabled = heightSpan == 6 &&
            widgetStore.getBoolean(HistoryWidget.KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED, false)
        val fourRowsRequested = sixCellFourRowsEnabled || forceFourRowsEnabled
        val candidateRowCount = if (fourRowsRequested) 4 else (baseRowCount + 1).coerceAtMost(4)
        val candidateRowHeight = if (candidateRowCount > baseRowCount) {
            totalHeight / candidateRowCount
        } else {
            baseRowHeight
        }
        val compressionNeeded = (baseRowHeight - candidateRowHeight).coerceAtLeast(0)
        val compressionBudget = ((4f + 10f / baseRowCount) * density).roundToInt()
        val canFitCandidate = candidateRowCount > baseRowCount &&
            (candidateRowHeight >= minimumRowHeight || forceFourRowsEnabled)
        val useCompactLayout = forceFourRowsEnabled || (canFitCandidate &&
            (sixCellFourRowsEnabled || compressionNeeded in 1..compressionBudget))
        val visibleRowCount = if (useCompactLayout) candidateRowCount else baseRowCount
        val useZeroSpacingLayout = fourRowsRequested && visibleRowCount == 4
        val rowHeight = if (useCompactLayout) {
            if (forceFourRowsEnabled) candidateRowHeight.coerceAtLeast(1) else candidateRowHeight
        } else baseRowHeight
        if (compactLayout != useCompactLayout || zeroSpacingLayout != useZeroSpacingLayout) {
            compactLayout = useCompactLayout
            zeroSpacingLayout = useZeroSpacingLayout
            charts.forEach { chart ->
                chart.padding = if (compactLayout) 0.5 else 2.5
                chart.verticalPadding = if (zeroSpacingLayout) 0.0 else null
                chart.squareSpacing = if (compactLayout) 0.5 else 1.0
            }
            onCompactLayoutChanged?.invoke(compactLayout, zeroSpacingLayout)
        }
        ensureRowCount(visibleRowCount)

        // Apply the selected density to newly created charts as well.
        charts.forEach { chart ->
            chart.padding = if (compactLayout) 0.5 else 2.5
            chart.verticalPadding = if (zeroSpacingLayout) 0.0 else null
            chart.squareSpacing = if (compactLayout) 0.5 else 1.0
        }

        val baseContentHeight = rowHeight * visibleRowCount
        val remainder = (totalHeight - baseContentHeight).coerceAtLeast(0)
        rows.forEachIndexed { index, row ->
            val params = row.layoutParams as LayoutParams
            val targetHeight = rowHeight + if (zeroSpacingLayout && index < remainder) 1 else 0
            if (params.height != targetHeight) {
                params.height = targetHeight
                row.layoutParams = params
            }
        }

        val contentHeight = baseContentHeight + if (zeroSpacingLayout) remainder else 0
        val freeHeight = (totalHeight - contentHeight).coerceAtLeast(0)
        val topSpace = if (heightSpan == 5) freeHeight / 2 else 0
        setPadding(
            paddingLeft,
            if (zeroSpacingLayout) 0 else topSpace,
            paddingRight,
            if (zeroSpacingLayout) 0 else freeHeight - topSpace
        )
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
