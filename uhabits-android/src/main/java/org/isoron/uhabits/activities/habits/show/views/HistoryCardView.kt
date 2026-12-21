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
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General
 * Public License for more details.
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
    private var hasAppliedTitleStyle = false
    private var lastState: HistoryCardState? = null

    init {
        binding.chart.onDataOffsetChanged = { syncSecondCalendar() }
        // The lower calendar is a continuation display. All navigation is done
        // through the upper calendar so the two rows can never drift apart.
        binding.expandedChart.setOnTouchListener { _, _ -> true }
        binding.expandCalendar.setOnClickListener {
            isExpanded = !isExpanded
            updateExpandedVisibility()
            if (isExpanded) binding.chart.post { syncSecondCalendar() }
        }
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
            // A project switch changes only the title color; do not restyle or
            // remeasure the title and do not move the calendar below it.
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
        binding.expandedChart.visibility = if (isExpanded) View.VISIBLE else View.GONE
        binding.expandCalendar.text = if (isExpanded) "↑" else "↓"
    }

    private fun syncSecondCalendar() {
        val first = firstCalendar ?: return
        val second = secondCalendar ?: return
        val visibleWeeks = first.visibleColumnCount
        if (visibleWeeks <= 0) return
        val nextOffset = first.dataOffset + visibleWeeks
        if (second.dataOffset != nextOffset) {
            second.dataOffset = nextOffset
            binding.expandedChart.postInvalidate()
        }
    }

    fun setListener(presenter: HistoryCardPresenter) {
        binding.edit.setOnClickListener { presenter.onClickEditButton() }
    }
}
