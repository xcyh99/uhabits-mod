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
import android.widget.LinearLayout
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.core.ui.screens.habits.show.views.FrequencyCardState
import org.isoron.uhabits.databinding.ShowHabitFrequencyBinding

class FrequencyCardView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private var binding = ShowHabitFrequencyBinding.inflate(LayoutInflater.from(context), this)
    private var lastState: FrequencyCardState? = null
    private var hasAppliedTitleStyle = false

    fun returnToToday() {
        binding.frequencyChart.reset()
    }

    fun setState(state: FrequencyCardState) {
        val previous = lastState
        val androidColor = state.theme.color(state.color).toInt()
        val frequencyChanged = previous == null ||
            previous.frequency.keys != state.frequency.keys ||
            state.frequency.any { (date, values) ->
                val oldValues = previous?.frequency?.get(date)
                oldValues == null || !oldValues.contentEquals(values)
            }
        if (frequencyChanged) binding.frequencyChart.setFrequency(state.frequency)
        if (previous == null || previous.isNumerical != state.isNumerical) {
            binding.frequencyChart.setIsNumerical(state.isNumerical)
        }
        if (previous == null || previous.firstWeekday != state.firstWeekday) {
            binding.frequencyChart.setFirstWeekday(state.firstWeekday)
        }
        if (previous == null || previous.color != state.color || previous.theme != state.theme) {
            if (!hasAppliedTitleStyle) {
                binding.title.setTextColor(androidColor)
                applySectionTitleStyle(binding.title, androidColor)
                hasAppliedTitleStyle = true
            } else if (binding.title.currentTextColor != androidColor) {
                binding.title.setTextColor(androidColor)
                applyColorTextOutline(binding.title, androidColor)
            }
            binding.frequencyChart.setColor(androidColor)
        }
        lastState = state
    }
}
