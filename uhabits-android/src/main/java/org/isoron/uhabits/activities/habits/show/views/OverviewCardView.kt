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
import org.isoron.uhabits.R
import org.isoron.uhabits.core.ui.screens.habits.show.views.OverviewCardState
import org.isoron.uhabits.databinding.ShowHabitOverviewBinding
import org.isoron.uhabits.utils.StyledResources
import kotlin.math.abs

class OverviewCardView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private var lastState: OverviewCardState? = null
    private var hasAppliedTitleStyle = false

    private val binding = ShowHabitOverviewBinding.inflate(LayoutInflater.from(context), this)

    private fun formatPercentageDiff(percentageDiff: Float): String {
        return String.format(
            "%s%.0f%%",
            if (percentageDiff >= 0) "+" else "\u2212",
            abs(percentageDiff) * 100
        )
    }

    fun setState(state: OverviewCardState) {
        val previous = lastState
        if (previous == state) return
        val androidColor = state.theme.color(state.color).toInt()
        val res = StyledResources(context)
        val inactiveColor = res.getColor(R.attr.contrast60)
        val colorChanged = previous == null || previous.color != state.color ||
            previous.theme != state.theme

        val monthDiff = formatPercentageDiff(state.scoreMonthDiff)
        if (binding.monthDiffLabel.text.toString() != monthDiff) {
            binding.monthDiffLabel.text = monthDiff
        }
        val monthColor = if (state.scoreMonthDiff >= 0) androidColor else inactiveColor
        if (binding.monthDiffLabel.currentTextColor != monthColor) {
            binding.monthDiffLabel.setTextColor(monthColor)
        }
        if (colorChanged) applyColorTextOutline(binding.monthDiffLabel, androidColor)

        val scoreText = String.format("%.0f%%", state.scoreToday * 100)
        if (binding.scoreLabel.text.toString() != scoreText) {
            binding.scoreLabel.text = scoreText
        }
        if (colorChanged) {
            binding.scoreLabel.setTextColor(androidColor)
            applyColorTextOutline(binding.scoreLabel, androidColor)
            binding.scoreRing.setColor(androidColor)
        }
        if (previous == null || previous.scoreToday != state.scoreToday) {
            binding.scoreRing.setPercentage(state.scoreToday)
        }

        if (colorChanged) {
            if (!hasAppliedTitleStyle) {
                binding.title.setTextColor(androidColor)
                applySectionTitleStyle(binding.title, androidColor)
                hasAppliedTitleStyle = true
            } else if (binding.title.currentTextColor != androidColor) {
                binding.title.setTextColor(androidColor)
                applyColorTextOutline(binding.title, androidColor)
            }
            binding.totalCountLabel.setTextColor(androidColor)
            applyColorTextOutline(binding.totalCountLabel, androidColor)
        }
        val totalCount = state.totalCount.toString()
        if (binding.totalCountLabel.text.toString() != totalCount) {
            binding.totalCountLabel.text = totalCount
        }

        val yearDiff = formatPercentageDiff(state.scoreYearDiff)
        if (binding.yearDiffLabel.text.toString() != yearDiff) {
            binding.yearDiffLabel.text = yearDiff
        }
        val yearColor = if (state.scoreYearDiff >= 0) androidColor else inactiveColor
        if (binding.yearDiffLabel.currentTextColor != yearColor) {
            binding.yearDiffLabel.setTextColor(yearColor)
        }
        if (colorChanged) applyColorTextOutline(binding.yearDiffLabel, androidColor)
        lastState = state
    }
}
