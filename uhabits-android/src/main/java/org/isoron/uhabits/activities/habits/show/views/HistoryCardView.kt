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

    private var binding = ShowHabitHistoryBinding.inflate(LayoutInflater.from(context), this)
    private var firstCalendar: HistoryChart? = null
    private var secondCalendar: HistoryChart? = null
    private var isExpanded = false
    private var hasAppliedTitleStyle = false

    init {
        binding.chart.onDataOffsetChanged = { syncSecondCalendar() }
        // The lower calendar is a continuation display; navigation is controlled by the upper one.
        binding.expandedChart.setOnTouchListener { _, _ -> true }
        binding.expandCalendar.setOnClickListener {
            isExpanded = !isExpanded
            binding.expandedChart.visibility = if (isExpanded) View.VISIBLE else View.GONE
            binding.expandCalendar.text = if (isExpanded) "↑" else "↓"
            if (isExpanded) syncSecondCalendar()
        }
    }

    fun setState(state: HistoryCardState) {
        val androidColor = state.theme.color(state.color).toInt()
        if (!hasAppliedTitleStyle) {
            applySectionTitleStyle(binding.title, androidColor)
            hasAppliedTitleStyle = true
        } else {
            // Change only the color; keep the title's measured position and typography.
            binding.title.setTextColor(androidColor)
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
        // Reuse both chart objects so a project switch updates their data in place
        // instead of clearing and reattaching the calendar views.
        updateCalendar(first)
        updateCalendar(second)
        binding.expandedChart.visibility = if (isExpanded) View.VISIBLE else View.GONE
        binding.expandCalendar.text = if (isExpanded) "↑" else "↓"
        binding.chart.post { syncSecondCalendar() }
        binding.chart.postInvalidate()
        if (isExpanded) binding.expandedChart.postInvalidate()
    }

    private fun syncSecondCalendar() {
        val first = firstCalendar ?: return
        val second = secondCalendar ?: return
        val visibleWeeks = first.visibleColumnCount
        if (visibleWeeks <= 0) return
        second.dataOffset = first.dataOffset + visibleWeeks
        binding.expandedChart.postInvalidate()
    }

    fun setListener(presenter: HistoryCardPresenter) {
        binding.edit.setOnClickListener { presenter.onClickEditButton() }
    }
}
