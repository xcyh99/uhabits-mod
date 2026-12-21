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

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.core.models.Habit
import kotlin.math.abs
import kotlin.math.roundToInt
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.edit.formatFrequency
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.ui.screens.habits.show.views.SubtitleCardState
import org.isoron.uhabits.databinding.ShowHabitSubtitleBinding
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.formatTime

class SubtitleCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    private val binding = ShowHabitSubtitleBinding.inflate(LayoutInflater.from(context), this)
    private val navigationPreferences = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var navigationHabits: List<Habit> = emptyList()
    private var navigationCurrentHabitId: Long = -1L
    private var navigationCenterIndex = 0
    private var navigationOnSelect: (Habit) -> Unit = {}
    private var currentState: SubtitleCardState? = null
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchMoved = false

    init {
        val fontAwesome = InterfaceUtils.getFontAwesome(context)
        binding.targetIcon.typeface = fontAwesome
        binding.frequencyIcon.typeface = fontAwesome
        binding.reminderIcon.typeface = fontAwesome
        binding.categoryIcon.typeface = fontAwesome
        binding.detailSettings.setOnClickListener { showNavigationSettings() }
        binding.habitNavigationRow.setOnTouchListener { target, event ->
            handleNavigationTouch(target, event)
        }
    }

    fun setHabitNavigation(
        habits: List<Habit>,
        currentHabitId: Long,
        onHabitSelected: (Habit) -> Unit
    ) {
        navigationHabits = habits
        navigationCurrentHabitId = currentHabitId
        navigationOnSelect = onHabitSelected
        navigationCenterIndex = habits.indexOfFirst { it.id == currentHabitId }.coerceAtLeast(0)
        binding.detailSettings.visibility = View.VISIBLE
        binding.habitNavigationRow.visibility = View.VISIBLE
        renderHabitNavigation()
    }

    private fun handleNavigationTouch(target: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.rawX
                touchDownY = event.y
                touchMoved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - touchDownX
                val dy = event.y - touchDownY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    touchMoved = true
                    target.parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (touchMoved) {
                    // Follow the finger continuously; do not rebuild the five tabs
                    // until release, which keeps the drag smooth and avoids jumpy steps.
                    target.translationX = dx
                    return true
                }
                return touchMoved
            }
            MotionEvent.ACTION_UP -> {
                if (navigationHabits.isNotEmpty()) {
                    if (touchMoved) {
                        val dx = event.x - touchDownX
                        val slotWidth = (target.width / 5f).coerceAtLeast(1f)
                        // On release, snap to the nearest tab position in one step.
                        val steps = if (abs(dx) < slotWidth * 0.35f) 0 else
                            (abs(dx) / slotWidth).roundToInt().coerceAtLeast(1)
                        target.translationX = 0f
                        if (steps > 0) {
                            val direction = if (dx < 0f) 1 else -1
                            moveNavigationCenter(direction * steps)
                        }
                    } else {
                        val slotWidth = (target.width / 5f).coerceAtLeast(1f)
                        val slot = (event.x / slotWidth).toInt().coerceIn(0, 4)
                        val index = navigationCenterIndex + slot - 2
                        if (navigationPreferences.getBoolean(KEY_CLICK_SWITCH, true) &&
                            index in navigationHabits.indices
                        ) {
                            navigationOnSelect(navigationHabits[index])
                        }
                    }
                }
                target.parent?.requestDisallowInterceptTouchEvent(false)
                touchMoved = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                target.translationX = 0f
                target.parent?.requestDisallowInterceptTouchEvent(false)
                touchMoved = false
                return true
            }
        }
        return touchMoved
    }

    private fun moveNavigationCenter(delta: Int) {
        if (navigationHabits.isEmpty()) return
        val next = (navigationCenterIndex + delta).coerceIn(0, navigationHabits.lastIndex)
        if (next == navigationCenterIndex) return
        navigationCenterIndex = next
        renderHabitNavigation()
        if (navigationPreferences.getBoolean(KEY_AUTO_SWITCH, true)) {
            navigationOnSelect(navigationHabits[navigationCenterIndex])
        }
    }

    private fun renderHabitNavigation() {
        val state = currentState ?: return
        val row = binding.habitNavigationRow
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.FILL
        row.setPadding(0, 0, 0, 0)
        row.clipToPadding = false
        row.removeAllViews()
        repeat(5) { slot ->
            val index = navigationCenterIndex + slot - 2
            val habit = navigationHabits.getOrNull(index)
            val label = TextView(context).apply {
                gravity = android.view.Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(3), dp(4), dp(3), dp(4))
                isClickable = false
                isFocusable = false
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f)
                if (habit == null) {
                    text = ""
                    isEnabled = false
                    background = null
                } else {
                    text = habit.name
                    val habitColor = state.theme.color(habit.color).toInt()
                    // Match the habit's existing palette color, with the same solid
                    // color block and white label treatment used by the habit UI.
                    setTextColor(Color.WHITE)
                    applyColorTextOutline(this, habitColor)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(4).toFloat()
                        setColor(habitColor)
                        if (habit.id == navigationCurrentHabitId) {
                            setStroke(dp(2), Color.WHITE)
                        }
                    }
                }
            }
            row.addView(label)
        }
    }

    private fun showNavigationSettings() {
        val autoSwitch = Switch(context).apply {
            text = "滑动到中间自动切换详情"
            textSize = 13f
            isChecked = navigationPreferences.getBoolean(KEY_AUTO_SWITCH, true)
            setOnCheckedChangeListener { _, checked ->
                navigationPreferences.edit().putBoolean(KEY_AUTO_SWITCH, checked).apply()
            }
        }
        val clickSwitch = Switch(context).apply {
            text = "点击标签切换详情"
            textSize = 13f
            isChecked = navigationPreferences.getBoolean(KEY_CLICK_SWITCH, true)
            setOnCheckedChangeListener { _, checked ->
                navigationPreferences.edit().putBoolean(KEY_CLICK_SWITCH, checked).apply()
            }
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(2))
            addView(autoSwitch, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(clickSwitch, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        AlertDialog.Builder(context)
            .setTitle("习惯导航设置")
            .setView(content)
            .setPositiveButton("完成", null)
            .show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    @SuppressLint("SetTextI18n")
    fun setState(state: SubtitleCardState) {
        currentState = state
        val habitColor = state.theme.color(state.color).toInt()
        val reminder = state.reminder
        binding.frequencyLabel.text = formatFrequency(
            state.frequency.numerator,
            state.frequency.denominator,
            resources
        )
        binding.questionLabel.setTextColor(habitColor)
        applyColorTextOutline(binding.questionLabel, habitColor)
        binding.questionLabel.text = state.question
        binding.reminderLabel.text = if (reminder != null) {
            formatTime(context, reminder.hour, reminder.minute)
        } else {
            resources.getString(R.string.reminder_off)
        }
        binding.targetText.text = "${state.targetValue.toShortString()} ${state.unit}"

        binding.questionLabel.visibility = View.VISIBLE
        binding.targetIcon.visibility = View.VISIBLE
        binding.targetText.visibility = View.VISIBLE
        if (state.isNumerical) {
            binding.targetIcon.text = when (state.targetType) {
                NumericalHabitType.AT_LEAST -> resources.getString(R.string.fa_arrow_circle_up)
                else -> resources.getString(R.string.fa_arrow_circle_down)
            }
        } else {
            binding.targetIcon.visibility = View.GONE
            binding.targetText.visibility = View.GONE
        }
        if (state.question.isEmpty()) {
            binding.questionLabel.visibility = View.GONE
        }
        binding.categoryLabel.text = state.category
        binding.categoryRow.visibility = if (state.category.isBlank()) {
            View.GONE
        } else {
            View.VISIBLE
        }

        renderHabitNavigation()
        postInvalidate()
    }

    companion object {
        private const val KEY_AUTO_SWITCH = "auto_switch_to_center"
        private const val KEY_CLICK_SWITCH = "click_to_switch"
    }
}
