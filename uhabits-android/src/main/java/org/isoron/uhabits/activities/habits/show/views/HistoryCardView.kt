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
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * for more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.platform.gui.AndroidDataView
import org.isoron.platform.gui.CalendarScrollController
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.databinding.ShowHabitHistoryBinding
import java.util.Locale

class HistoryCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    private val binding = ShowHabitHistoryBinding.inflate(LayoutInflater.from(context), this)
    private val preferences = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
    private val additionalCalendarViews = mutableListOf<AndroidDataView>()
    private val calendarViews by lazy {
        listOf(
            binding.chart, binding.expandedChart, binding.thirdChart,
            binding.fourthChart, binding.fifthChart, binding.sixthChart,
            binding.seventhChart, binding.eighthChart
        ) + additionalCalendarViews
    }
    private val calendarScrollController = CalendarScrollController(context)
    private val rowSelectors = mutableListOf<TextView>()
    private val calendars = arrayOfNulls<HistoryChart>(28)
    private var maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 28)
    private var visibleRowCount = preferences.getInt(KEY_ROW_COUNT, 3).coerceIn(1, maxRowCount)
    private var hasAppliedTitleStyle = false
    private var lastState: HistoryCardState? = null
    private var projectColor: Int = Color.GREEN
    private var onWeekdayLabelClick: ((Int) -> Unit)? = null

    init {
        // Preserve the original eight XML viewports and append twenty identical
        // viewports for the expanded 1–28 calendar-block range.
        repeat(20) {
            val view = AndroidDataView(context).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(160)).apply {
                    topMargin = dp(4)
                }
                visibility = View.GONE
            }
            additionalCalendarViews.add(view)
            addView(view)
        }
        calendarViews.forEach { view ->
            // All rows are viewports onto one shared pixel-positioned calendar strip.
            // The first measured row supplies the common number of week columns.
            view.onDataDrawn = { configureSharedCalendarRows() }
        }
        rebuildRowSelectors()
        setVisibleRowCount(visibleRowCount, persist = false)
        binding.title.includeFontPadding = false
        binding.title.gravity = android.view.Gravity.CENTER_VERTICAL
        binding.title.setOnClickListener { returnToToday() }
    }

    private fun setVisibleRowCount(count: Int, persist: Boolean = true) {
        val scrollView = findScrollView()
        val oldScrollY = scrollView?.scrollY ?: 0
        val cardContentTop = scrollView?.let { contentTopInScroll(it) } ?: 0
        val oldLocalY = oldScrollY - cardContentTop
        val oldVisibleCalendarRow = calendarViews.indices.firstOrNull { index ->
            oldLocalY >= calendarViews[index].top &&
                oldLocalY <= calendarViews[index].bottom
        }

        maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 28)
        visibleRowCount = count.coerceIn(1, maxRowCount)
        if (persist) preferences.edit().putInt(KEY_ROW_COUNT, visibleRowCount).apply()
        calendarViews.forEachIndexed { index, view ->
            view.visibility = if (index < visibleRowCount) View.VISIBLE else View.GONE
        }
        updateRowSelectorStyles()
        post {
            configureSharedCalendarRows()
            val parentScroll = scrollView ?: findScrollView() ?: return@post
            if (oldVisibleCalendarRow != null && oldVisibleCalendarRow >= visibleRowCount) {
                val targetRow = (visibleRowCount - 1).coerceAtLeast(0)
                val targetY = (contentTopInScroll(parentScroll) + calendarViews[targetRow].top).coerceAtLeast(0)
                parentScroll.scrollTo(0, targetY)
            } else {
                val maxScroll = (parentScroll.getChildAt(0)?.height ?: 0) - parentScroll.height
                if (parentScroll.scrollY > maxScroll.coerceAtLeast(0)) {
                    parentScroll.scrollTo(0, maxScroll.coerceAtLeast(0))
                }
            }
        }
    }

    private fun findScrollView(): ScrollView? {
        var current: View? = this
        while (current != null) {
            if (current is ScrollView) return current
            current = current.parent as? View
        }
        return null
    }

    private fun contentTopInScroll(scrollView: ScrollView): Int {
        val cardLocation = IntArray(2)
        val scrollLocation = IntArray(2)
        getLocationOnScreen(cardLocation)
        scrollView.getLocationOnScreen(scrollLocation)
        return cardLocation[1] - scrollLocation[1] + scrollView.scrollY
    }

    /** Re-read settings even when the habit's rendered data has not changed. */
    fun refreshCalendarSettings() {
        val configuredMaxRows = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 28)
        if (configuredMaxRows != maxRowCount) {
            maxRowCount = configuredMaxRows
            rebuildRowSelectors()
        }
        val clampedVisibleRows = visibleRowCount.coerceIn(1, maxRowCount)
        if (clampedVisibleRows != visibleRowCount) {
            setVisibleRowCount(clampedVisibleRows)
        } else {
            updateRowSelectorStyles()
        }
    }

    /** Return every visible calendar block to the current date. */
    fun returnToToday() {
        val firstChart = calendars[0] ?: return
        // Avoid even invalidating the calendar when it is already at today's
        // position; all visible rows share this one scroll offset.
        if (firstChart.dataOffset == 0) return
        calendarViews[0].scrollToDataOffset(0)
        calendarViews.forEachIndexed { index, view ->
            if (index < visibleRowCount) view.postInvalidate()
        }
    }

    private fun updateRowSelectorStyles() {
        rowSelectors.forEachIndexed { index, selector ->
            val selected = index + 1 == visibleRowCount
            selector.setTextColor(if (selected) projectColor else Color.WHITE)
            selector.background = if (selected) {
                InsetDrawable(
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(1), projectColor)
                    },
                    dp(2)
                )
            } else null
            selector.contentDescription = if (selected) "${index + 1}行日历，已选中" else "${index + 1}行日历"
        }
    }

    /**
     * Bind every visible row to one shared pixel scroll state. Rows keep their
     * original layout and drawing surface, but no longer own independent fling,
     * drag, or snap positions.
     */
    private fun configureSharedCalendarRows() {
        val columns = calendars[0]?.visibleColumnCount ?: 0
        if (columns <= 0) return
        calendarViews.forEachIndexed { index, view ->
            view.useSharedCalendarScrollController(
                calendarScrollController,
                index,
                columns
            )
        }
    }

    fun setState(state: HistoryCardState) {
        val configuredMaxRows = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 28)
        if (configuredMaxRows != maxRowCount) {
            maxRowCount = configuredMaxRows
            rebuildRowSelectors()
            if (visibleRowCount > maxRowCount) setVisibleRowCount(maxRowCount)
        }
        if (lastState == state) return

        val androidColor = state.theme.color(state.color).toInt()
        projectColor = androidColor
        if (!hasAppliedTitleStyle) {
            binding.title.setTextColor(androidColor)
            applySectionTitleStyle(binding.title, androidColor)
            hasAppliedTitleStyle = true
        } else if (binding.title.currentTextColor != androidColor) {
            binding.title.setTextColor(androidColor)
            applyColorTextOutline(binding.title, androidColor)
        }
        updateRowSelectorStyles()

        fun createCalendar(index: Int) = HistoryChart(
            today = state.today,
            paletteColor = state.color,
            theme = state.theme,
            dateFormatter = JavaLocalDateFormatter(Locale.getDefault()),
            series = state.series,
            defaultSquare = state.defaultSquare,
            notesIndicators = state.notesIndicators,
            firstWeekday = state.firstWeekday,
            whitePreferenceWeight = state.whitePreferenceWeight
        ).apply {
            onWeekdayLabelClick = { this@HistoryCardView.onWeekdayLabelClick?.invoke(index) }
        }

        fun updateCalendar(chart: HistoryChart, index: Int) {
            chart.today = state.today
            chart.paletteColor = state.color
            chart.theme = state.theme
            chart.dateFormatter = JavaLocalDateFormatter(Locale.getDefault())
            chart.series = state.series
            chart.defaultSquare = state.defaultSquare
            chart.notesIndicators = state.notesIndicators
            chart.firstWeekday = state.firstWeekday
            chart.whitePreferenceWeight = state.whitePreferenceWeight
            chart.onWeekdayLabelClick = { onWeekdayLabelClick?.invoke(index) }
        }

        maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 28)
        rebuildRowSelectors()
        visibleRowCount = visibleRowCount.coerceIn(1, maxRowCount)
        for (index in 0 until 28) {
            val chart = calendars[index] ?: createCalendar(index).also {
                calendars[index] = it
                calendarViews[index].view = it
            }
            updateCalendar(chart, index)
        }
        setVisibleRowCount(visibleRowCount, persist = false)
        post {
            configureSharedCalendarRows()
            calendarViews.forEachIndexed { index, view ->
                if (index < visibleRowCount) view.postInvalidate()
            }
        }
        lastState = state
    }

    fun setListener(presenter: HistoryCardPresenter) {
        onWeekdayLabelClick = { index ->
            presenter.onClickEditButton(calendars.getOrNull(index)?.dataOffset ?: 0)
        }
        calendars.forEachIndexed { index, chart ->
            chart?.onWeekdayLabelClick = { onWeekdayLabelClick?.invoke(index) }
        }
    }

    private fun rebuildRowSelectors() {
        val firstRowContainer = binding.rowCountContainer
        val remainingRowsContainer = binding.extendedRowCountContainer
        firstRowContainer.removeAllViews()
        remainingRowsContainer.removeAllViews()
        rowSelectors.clear()

        // Keep the title in the original 128.8 header position. The first
        // selector row shares that header line; later rows start at the same
        // horizontal position as the first row's ten-column selector grid.
        firstRowContainer.visibility = View.VISIBLE
        remainingRowsContainer.visibility = View.VISIBLE
        binding.title.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(dp(32), View.MeasureSpec.EXACTLY)
        )

        fun addWeightedSlot(row: LinearLayout, view: View) {
            row.addView(view, LinearLayout.LayoutParams(0, dp(32), 1f))
        }

        fun createSelector(number: Int): TextView {
            val selector = TextView(context).apply {
                text = number.toString()
                textSize = binding.title.textSize / resources.displayMetrics.scaledDensity
                gravity = android.view.Gravity.CENTER
                includeFontPadding = false
                setPadding(0, 0, 0, 0)
                setOnClickListener { setVisibleRowCount(number) }
            }
            rowSelectors.add(selector)
            return selector
        }

        fun createRow(
            numbers: IntRange,
            leadingEmptySlots: Int = 0,
            container: LinearLayout,
            alignAfterTitle: Boolean
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(32)
                )
            }
            if (alignAfterTitle) {
                row.addView(
                    View(context),
                    LinearLayout.LayoutParams(binding.title.measuredWidth, dp(32))
                )
            }
            repeat(leadingEmptySlots) { addWeightedSlot(row, View(context)) }
            for (number in numbers) {
                val cell = if (number <= maxRowCount) createSelector(number) else View(context)
                addWeightedSlot(row, cell)
            }
            val usedSlots = leadingEmptySlots + numbers.count()
            repeat((10 - usedSlots).coerceAtLeast(0)) {
                addWeightedSlot(row, View(context))
            }
            container.addView(row)
        }

        val firstRowCount = minOf(maxRowCount, 8)
        createRow(
            1..firstRowCount,
            leadingEmptySlots = 10 - firstRowCount,
            container = firstRowContainer,
            alignAfterTitle = false
        )
        if (maxRowCount >= 9) {
            createRow(9..18, container = remainingRowsContainer, alignAfterTitle = true)
        }
        if (maxRowCount >= 19) {
            createRow(19..28, container = remainingRowsContainer, alignAfterTitle = true)
        }

        updateRowSelectorStyles()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val KEY_ROW_COUNT = "visible_calendar_rows"
        private const val KEY_MAX_ROW_COUNT = "max_calendar_rows"
    }
}
