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
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.databinding.ShowHabitHistoryBinding
import java.util.Locale

class HistoryCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    private val binding = ShowHabitHistoryBinding.inflate(LayoutInflater.from(context), this)
    private var firstCalendar: HistoryChart? = null
    private var secondCalendar: HistoryChart? = null
    private var isExpanded = false
    private var syncingOffsets = false
    private var hasAppliedTitleStyle = false
    private var lastState: HistoryCardState? = null
    private var onExpandedChanged: ((Boolean) -> Unit)? = null

    init {
        binding.chart.onDataOffsetChanged = {
            if (!syncingOffsets) syncSecondCalendar()
        }
        binding.chart.onDataDrawn = { syncSecondCalendar() }
        binding.expandedChart.onDataOffsetChanged = {
            if (!syncingOffsets) syncFirstCalendarFromSecond()
        }
    }

    fun toggleExpanded() {
        isExpanded = !isExpanded
        updateExpandedVisibility()
        onExpandedChanged?.invoke(isExpanded)
        if (isExpanded) binding.chart.post { syncSecondCalendar() }
    }

    fun setExpandedChangedListener(listener: (Boolean) -> Unit) {
        onExpandedChanged = listener
        listener(isExpanded)
    }

    fun setState(state: HistoryCardState) {
        val previous = lastState
        if (previous == state) return

        val androidColor = state.theme.color(state.color).toInt()
        if (!hasAppliedTitleStyle) {
            binding.title.setTextColor(androidColor)
            applySectionTitleStyle(binding.title, androidColor)
            hasAppliedTitleStyle = true
        } else if (binding.title.currentTextColor != androidColor) {
            binding.title.setTextColor(androidColor)
            applyColorTextOutline(binding.title, androidColor)
        }

        fun createCalendar() = HistoryChart(
            today = state.today,
            paletteColor = state.color,
            theme = state.theme,
            dateFormatter = JavaLocalDateFormatter(Locale.getDefault()),
            series = state.series,
            defaultSquare = state.defaultSquare,
            notesIndicators = state.notesIndicators,
            firstWeekday = state.firstWeekday,
            whitePreferenceWeight = state.whitePreferenceWeight
        )

        fun updateCalendar(chart: HistoryChart) {
            chart.today = state.today
            chart.paletteColor = state.color
            chart.theme = state.theme
            chart.dateFormatter = JavaLocalDateFormatter(Locale.getDefault())
            chart.series = state.series
            chart.defaultSquare = state.defaultSquare
            chart.notesIndicators = state.notesIndicators
            chart.firstWeekday = state.firstWeekday
            chart.whitePreferenceWeight = state.whitePreferenceWeight
        }

        val first = firstCalendar ?: createCalendar().also {
            firstCalendar = it
            binding.chart.view = it
        }
        val second = secondCalendar ?: createCalendar().also {
            secondCalendar = it
            binding.expandedChart.view = it
        }
        updateCalendar(first)
        updateCalendar(second)
        updateExpandedVisibility()
        binding.chart.post {
            syncSecondCalendar()
            binding.chart.postInvalidate()
            if (isExpanded) binding.expandedChart.postInvalidate()
        }
        lastState = state
    }

    private fun updateExpandedVisibility() {
        val visibility = if (isExpanded) View.VISIBLE else View.GONE
        binding.expandedChart.visibility = visibility
        binding.expandedEditRow.visibility = visibility
    }

    private fun syncSecondCalendar() {
        val first = firstCalendar ?: return
        val second = secondCalendar ?: return
        val visibleColumns = first.visibleColumnCount
        if (visibleColumns <= 0) return
        val targetOffset = first.dataOffset + visibleColumns
        if (second.dataOffset != targetOffset) {
            syncingOffsets = true
            binding.expandedChart.scrollToDataOffset(targetOffset)
            syncingOffsets = false
        }
    }

    private fun syncFirstCalendarFromSecond() {
        val first = firstCalendar ?: return
        val second = secondCalendar ?: return
        val visibleColumns = first.visibleColumnCount
        if (visibleColumns <= 0) return

        // Keep the lower row immediately before the upper row in time.
        // Its left edge cannot pass the first row's left edge.
        val targetSecondOffset = second.dataOffset.coerceAtLeast(visibleColumns)
        val targetFirstOffset = targetSecondOffset - visibleColumns
        syncingOffsets = true
        if (second.dataOffset != targetSecondOffset) {
            binding.expandedChart.scrollToDataOffset(targetSecondOffset)
        }
        if (first.dataOffset != targetFirstOffset) {
            binding.chart.scrollToDataOffset(targetFirstOffset)
        }
        syncingOffsets = false
    }

    fun setListener(presenter: HistoryCardPresenter) {
        binding.edit.setOnClickListener {
            presenter.onClickEditButton(firstCalendar?.dataOffset ?: 0)
        }
        binding.expandedEdit.setOnClickListener {
            presenter.onClickEditButton(secondCalendar?.dataOffset ?: 0)
        }
    }
}
