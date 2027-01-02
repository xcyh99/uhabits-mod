package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.R
import org.isoron.uhabits.core.ui.screens.habits.show.views.StreakCardState
import org.isoron.uhabits.databinding.ShowHabitStreakBinding

class UnmarkedStreakCardView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val binding = ShowHabitStreakBinding.inflate(LayoutInflater.from(context), this)
    private var lastState: StreakCardState? = null
    private var hasAppliedTitleStyle = false

    fun setState(state: StreakCardState) {
        val previous = lastState
        if (previous == state) return
        val androidColor = state.theme.color(state.color).toInt()
        if (binding.title.text.toString() != context.getString(R.string.longest_unmarked_streaks)) {
            binding.title.setText(R.string.longest_unmarked_streaks)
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
            binding.streakChart.setColor(androidColor)
            binding.streakChart.setHighlightCurrentStreak(true)
        }
        if (previous == null || previous.longestUnmarkedStreaks != state.longestUnmarkedStreaks) {
            binding.streakChart.setStreaks(state.longestUnmarkedStreaks)
        }
        lastState = state
    }
}
