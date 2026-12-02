package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.R
import org.isoron.uhabits.core.ui.screens.habits.show.views.StreakCardState
import org.isoron.uhabits.databinding.ShowHabitStreakBinding

class UnmarkedStreakCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val binding = ShowHabitStreakBinding.inflate(LayoutInflater.from(context), this)

    fun setState(state: StreakCardState) {
        val androidColor = state.theme.color(state.color).toInt()
        binding.title.setText(R.string.longest_unmarked_streaks)
        binding.title.setTextColor(androidColor)
        applySectionTitleStyle(binding.title, androidColor)
        binding.streakChart.setColor(androidColor)
        binding.streakChart.setHighlightCurrentStreak(true)
        binding.streakChart.setStreaks(state.longestUnmarkedStreaks)
        postInvalidate()
    }
}
