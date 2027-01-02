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
import android.widget.AdapterView
import android.widget.LinearLayout
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.core.ui.screens.habits.show.views.BarCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.BarCardState
import org.isoron.uhabits.core.ui.views.BarChart
import org.isoron.uhabits.databinding.ShowHabitBarBinding
import java.util.Locale

class BarCardView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private var lastAppliedNumericalSpinnerPosition: Int? = null
    private var lastAppliedBoolSpinnerPosition: Int? = null
    private var binding = ShowHabitBarBinding.inflate(LayoutInflater.from(context), this)
    private var chart: BarChart? = null
    private var lastState: BarCardState? = null
    private var hasAppliedTitleStyle = false

    fun returnToToday() {
        val currentChart = chart ?: return
        if (currentChart.dataOffset == 0) return
        currentChart.dataOffset = 0
        binding.chart.postInvalidate()
    }

    /** Set a distinct section heading while keeping the exact same chart styling. */
    fun setTitleText(title: CharSequence) {
        if (binding.title.text != title) binding.title.text = title
    }

    fun setState(state: BarCardState) {
        val previous = lastState
        if (previous == state) return

        val androidColor = state.theme.color(state.color).toInt()
        val currentChart = chart ?: BarChart(
            state.theme,
            JavaLocalDateFormatter(Locale.getDefault())
        ).also {
            chart = it
            binding.chart.view = it
        }

        if (previous == null || previous.theme != state.theme) {
            currentChart.theme = state.theme
        }
        if (previous == null || previous.entries != state.entries ||
            previous.bucketSize != state.bucketSize || previous.isNumerical != state.isNumerical
        ) {
            currentChart.series = mutableListOf(state.entries.map { it.value / 1000.0 })
            currentChart.axis = state.entries.map { it.date }
        }
        if (previous == null || previous.color != state.color || previous.theme != state.theme) {
            currentChart.colors = mutableListOf(state.theme.color(state.color))
            if (!hasAppliedTitleStyle) {
                binding.title.setTextColor(androidColor)
                applySectionTitleStyle(binding.title, androidColor)
                hasAppliedTitleStyle = true
            } else if (binding.title.currentTextColor != androidColor) {
                binding.title.setTextColor(androidColor)
                applyColorTextOutline(binding.title, androidColor)
            }
        }
        // Reuse the same chart instance and keep its current horizontal offset.
        if (previous == null || previous.entries != state.entries ||
            previous.color != state.color || previous.theme != state.theme
        ) {
            binding.chart.postInvalidate()
        }

        val boolVisibility = if (state.isNumerical) GONE else VISIBLE
        val numericalVisibility = if (state.isNumerical) VISIBLE else GONE
        if (binding.boolSpinner.visibility != boolVisibility) {
            binding.boolSpinner.visibility = boolVisibility
        }
        if (binding.numericalSpinner.visibility != numericalVisibility) {
            binding.numericalSpinner.visibility = numericalVisibility
        }

        lastAppliedNumericalSpinnerPosition = state.numericalSpinnerPosition
        lastAppliedBoolSpinnerPosition = state.boolSpinnerPosition
        if (binding.numericalSpinner.selectedItemPosition != state.numericalSpinnerPosition) {
            binding.numericalSpinner.setSelection(state.numericalSpinnerPosition)
        }
        if (binding.boolSpinner.selectedItemPosition != state.boolSpinnerPosition) {
            binding.boolSpinner.setSelection(state.boolSpinnerPosition)
        }
        lastState = state
    }

    fun setListener(presenter: BarCardPresenter) {
        setListener(
            onBoolPositionChanged = presenter::onBoolSpinnerPosition,
            onNumericalPositionChanged = presenter::onNumericalSpinnerPosition
        )
    }

    fun setListener(
        onBoolPositionChanged: (Int) -> Unit,
        onNumericalPositionChanged: (Int) -> Unit
    ) {
        binding.boolSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (position != lastAppliedBoolSpinnerPosition) {
                    lastAppliedBoolSpinnerPosition = position
                    onBoolPositionChanged(position)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
            }
        }
        binding.numericalSpinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    if (position != lastAppliedNumericalSpinnerPosition) {
                        lastAppliedNumericalSpinnerPosition = position
                        onNumericalPositionChanged(position)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {
                }
            }
    }
}
