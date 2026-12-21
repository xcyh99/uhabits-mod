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
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.databinding.ShowHabitHistoryBinding
import java.util.Locale
import kotlin.math.abs

class HistoryCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    private val binding = ShowHabitHistoryBinding.inflate(LayoutInflater.from(context), this)
    private val preferences = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
    private val calendarViews by lazy {
        listOf(
            binding.chart, binding.expandedChart, binding.thirdChart,
            binding.fourthChart, binding.fifthChart, binding.sixthChart,
            binding.seventhChart, binding.eighthChart
        )
    }
    private val rowSelectors = mutableListOf<TextView>()
    private val calendars = arrayOfNulls<HistoryChart>(8)
    private var maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 8)
    private var visibleRowCount = preferences.getInt(KEY_ROW_COUNT, 3).coerceIn(1, maxRowCount)
    private var syncingOffsets = false
    private var hasAppliedTitleStyle = false
    private var lastState: HistoryCardState? = null
    private var projectColor: Int = Color.GREEN
    private var onWeekdayLabelClick: ((Int) -> Unit)? = null

    init {
        calendarViews.forEachIndexed { index, view ->
            view.onScrollPositionChanged = { _, fractionalPixels ->
                if (!syncingOffsets) syncCalendarRows(index, fractionalPixels)
            }
            view.onDataDrawn = { syncCalendarRows(index, view.fractionalOffsetPx) }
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

        maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 8)
        visibleRowCount = count.coerceIn(1, maxRowCount)
        if (persist) preferences.edit().putInt(KEY_ROW_COUNT, visibleRowCount).apply()
        calendarViews.forEachIndexed { index, view ->
            view.visibility = if (index < visibleRowCount) View.VISIBLE else View.GONE
        }
        updateRowSelectorStyles()
        post {
            syncCalendarRows(0)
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
        val configuredMaxRows = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 8)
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
        if (calendars[0] == null) return
        calendarViews[0].scrollToDataOffset(0)
        syncCalendarRows(0)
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
     * Treat the stacked calendar blocks as wrapped segments of one continuous strip.
     * Every row receives the same in-column pixel remainder; only its data segment
     * index differs. Do not perform a separate 50% decision for individual rows.
     */
    private fun syncCalendarRows(sourceIndex: Int, fractionalPixels: Float? = null) {
        val source = calendars.getOrNull(sourceIndex) ?: return
        val sourceView = calendarViews[sourceIndex]
        val visibleColumns = source.visibleColumnCount
        if (visibleColumns <= 0) return

        // All visible rows are wrapped segments of one continuous calendar
        // strip. The active row supplies one shared pixel remainder and one
        // physical direction; rows differ only by their whole-segment index.
        val remainder = fractionalPixels ?: sourceView.fractionalOffsetPx
        val direction = sourceView.physicalScrollDirection
        val baseOffset = (source.dataOffset - sourceIndex * visibleColumns).coerceAtLeast(0)
        syncingOffsets = true
        try {
            for (index in 0 until visibleRowCount) {
                val chart = calendars[index] ?: continue
                val targetOffset = baseOffset + index * visibleColumns
                val targetView = calendarViews[index]
                if (chart.dataOffset != targetOffset ||
                    abs(targetView.fractionalOffsetPx - remainder) > 0.5f) {
                    targetView.scrollToDataPosition(targetOffset, remainder, direction)
                }
            }
        } finally {
            syncingOffsets = false
        }
    }

    fun setState(state: HistoryCardState) {
        val configuredMaxRows = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 8)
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

        maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, 8)
        rebuildRowSelectors()
        visibleRowCount = visibleRowCount.coerceIn(1, maxRowCount)
        for (index in 0..7) {
            val chart = calendars[index] ?: createCalendar(index).also {
                calendars[index] = it
                calendarViews[index].view = it
            }
            updateCalendar(chart, index)
        }
        setVisibleRowCount(visibleRowCount, persist = false)
        post {
            syncCalendarRows(0)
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
        val container = binding.rowCountContainer
        if (rowSelectors.size == maxRowCount) return
        container.removeAllViews()
        rowSelectors.clear()
        for (number in 1..maxRowCount) {
            val selector = TextView(context).apply {
                text = number.toString()
                textSize = binding.title.textSize / resources.displayMetrics.scaledDensity
                gravity = android.view.Gravity.CENTER
                includeFontPadding = false
                setPadding(0, 0, 0, 0)
                setOnClickListener { setVisibleRowCount(number) }
            }
            rowSelectors.add(selector)
            // Keep the visible selection ring at 28dp, but enlarge the actual
            // touch target to 32dp so edge numbers are easier to tap.
            val size = dp(32)
            val params = LinearLayout.LayoutParams(size, size).apply {
                marginStart = dp(3)
            }
            container.addView(selector, params)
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
