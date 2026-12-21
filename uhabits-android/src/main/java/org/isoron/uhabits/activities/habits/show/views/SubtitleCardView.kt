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
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.os.Handler
import android.os.Looper
import androidx.core.view.children
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.TextView
import android.content.Intent
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.ColorUtils
import kotlin.math.abs
import kotlin.math.roundToInt
import org.isoron.platform.gui.toInt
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
    private val appPreferences = (context.applicationContext as HabitsApplication).component.preferences
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val navigationHandler = Handler(Looper.getMainLooper())
    private var isRenderingNavigation = false
    private var navigationRenderGeneration = 0
    private var navigationScrollSettleRunnable: Runnable? = null
    private var navigationSuppressAutoSwitch = false
    private val navigationResumeAutoSwitch = Runnable { navigationSuppressAutoSwitch = false }
    private val navigationItemWidth = dp(60)
    private var navigationLastSelectedIndex = -1
    private var navigationHabits: List<Habit> = emptyList()
    private var navigationRenderedSignature: List<String> = emptyList()
    private var navigationCurrentHabitId: Long = -1L
    private var navigationCenterIndex = 0
    private var navigationOnSelect: (Habit) -> Unit = {}
    private var currentState: SubtitleCardState? = null
    private var headerFreezeContainer: LinearLayout? = null
    private var onProjectTitleClick: (() -> Unit)? = null
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchMoved = false

    init {
        val fontAwesome = InterfaceUtils.getFontAwesome(context)
        binding.targetIcon.typeface = fontAwesome
        binding.frequencyIcon.typeface = fontAwesome
        binding.reminderIcon.typeface = fontAwesome
        binding.categoryIcon.typeface = fontAwesome
        binding.detailSettings.setOnClickListener { context.startActivity(Intent(context, org.isoron.uhabits.activities.settings.DetailPageSettingsActivity::class.java)) }
        binding.detailLockIcon.typeface = fontAwesome
        binding.detailLock.setOnClickListener {
            val locked = navigationPreferences.getBoolean(KEY_HEADER_FREEZE_ENABLED, false)
            navigationPreferences.edit().putBoolean(KEY_HEADER_FREEZE_ENABLED, !locked).apply()
            updateHeaderLockAppearance()
            applyHeaderFreeze()
        }
        updateHeaderLockAppearance()
        binding.projectTitle.setOnClickListener { onProjectTitleClick?.invoke() }
        binding.habitNavigationScroller.setOnTouchListener { target, event ->
            handleNavigationTouch(target, event)
        }
        binding.habitNavigationScroller.setOnScrollChangeListener { _, scrollX, _, _, _ ->
            navigationPreferences.edit().putInt(KEY_SCROLL_X, scrollX).apply()
            if (!isRenderingNavigation) {
                // Manual movement returns the indicator to the fixed center position.
                binding.detailCenterArrow.translationX = 0f
                val centeredIndex = findNavigationItemAtCenter()
                if (centeredIndex in navigationHabits.indices) {
                    navigationCenterIndex = centeredIndex
                    if (navigationPreferences.getBoolean(KEY_AUTO_SWITCH, true) && !navigationSuppressAutoSwitch) {
                        val centeredHabit = navigationHabits[centeredIndex]
                        if (centeredHabit.id != navigationCurrentHabitId) {
                            navigationCurrentHabitId = centeredHabit.id ?: navigationCurrentHabitId
                            updateNavigationSelection()
                            navigationOnSelect(centeredHabit)
                        }
                    }
                }
                scheduleNavigationSettle()
            }
        }
    }

    fun setHeaderFreezeContainer(container: LinearLayout) {
        headerFreezeContainer = container
        updateHeaderLockAppearance()
        applyHeaderFreeze()
    }

    fun refreshHeaderFreezeSettings() {
        updateHeaderLockAppearance()
        applyHeaderFreeze()
    }

    private fun updateHeaderLockAppearance() {
        val locked = navigationPreferences.getBoolean(KEY_HEADER_FREEZE_ENABLED, false)
        val color = if (locked) Color.rgb(76, 175, 80) else binding.detailSettingsLabel.currentTextColor
        binding.detailLockIcon.setTextColor(color)
        binding.detailLockLabel.setTextColor(color)
    }

    private fun applyHeaderFreeze() {
        val container = headerFreezeContainer ?: return
        val locked = navigationPreferences.getBoolean(KEY_HEADER_FREEZE_ENABLED, false)
        val rows = navigationPreferences.getInt(KEY_HEADER_FREEZE_ROWS, 2).coerceIn(2, 3)
        val headerViews = listOf(
            binding.infoRowFrame,
            binding.habitNavigationContainer,
            binding.projectTitle
        )
        headerViews.forEachIndexed { index, view ->
            val shouldPin = locked && index < rows
            if (shouldPin && view.parent !== container) {
                (view.parent as? ViewGroup)?.removeView(view)
                container.addView(view)
            }
        }
        // Restore in reverse order so each row can be inserted immediately
        // before the next original row, preserving the exact original sequence.
        headerViews.indices.reversed().forEach { index ->
            val view = headerViews[index]
            val shouldPin = locked && index < rows
            if (!shouldPin && view.parent !== this) {
                (view.parent as? ViewGroup)?.removeView(view)
                val anchor = headerViews.drop(index + 1).firstOrNull { it.parent === this }
                    ?: binding.categoryRow.takeIf { it.parent === this }
                val insertionIndex = anchor?.let { indexOfChild(it) } ?: childCount
                addView(view, insertionIndex)
            }
        }
        container.visibility = if (locked) View.VISIBLE else View.GONE
    }

    fun setHabitNavigation(
        habits: List<Habit>,
        currentHabitId: Long,
        onHabitSelected: (Habit) -> Unit
    ) {
        val signature = habits.map { "${it.id}:${it.name}:${it.color}" }
        val needsRender = signature != navigationRenderedSignature ||
            binding.habitNavigationRow.childCount == 0
        navigationHabits = habits
        navigationCurrentHabitId = currentHabitId
        navigationOnSelect = onHabitSelected
        navigationCenterIndex = habits.indexOfFirst { it.id == currentHabitId }.coerceAtLeast(0)
        binding.detailSettings.visibility = View.VISIBLE
        binding.detailLock.visibility = View.VISIBLE
        if (needsRender) {
            // Reserve the row's space while preparing its first complete frame.
            binding.habitNavigationContainer.visibility = View.INVISIBLE
            binding.habitNavigationScroller.visibility = View.INVISIBLE
            renderHabitNavigation()
        } else {
            // Refreshing the detail state must not tear down/recreate the tab strip.
            updateNavigationSelection()
        }
    }

    private fun handleNavigationTouch(target: View, event: MotionEvent): Boolean {
        val scroller = binding.habitNavigationScroller
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.rawX
                touchDownY = event.rawY
                touchMoved = false
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - touchDownX
                val dy = event.rawY - touchDownY
                if (!touchMoved && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    touchMoved = true
                    target.parent?.requestDisallowInterceptTouchEvent(true)
                }
                touchDownX = event.rawX
                touchDownY = event.rawY
                // Let HorizontalScrollView perform native, continuous scrolling.
                return false
            }
            MotionEvent.ACTION_UP -> {
                // Keep the platform HorizontalScrollView fling and its native deceleration.
                // The nearest item is centered after the fling naturally comes to rest.
                target.parent?.requestDisallowInterceptTouchEvent(false)
                touchMoved = false
                return false
            }
            MotionEvent.ACTION_CANCEL -> {
                target.parent?.requestDisallowInterceptTouchEvent(false)
                touchMoved = false
                return false
            }
        }
        return false
    }

    private fun scheduleNavigationSettle() {
        navigationScrollSettleRunnable?.let(navigationHandler::removeCallbacks)
        val settle = Runnable {
            if (navigationHabits.isEmpty()) return@Runnable
            val index = findNavigationItemAtCenter()
            val row = binding.habitNavigationRow
            val child = row.getChildAt(index + 1) ?: return@Runnable
            val targetX = (child.left + child.width / 2 - navigationViewportWidth() / 2)
                .coerceAtLeast(0)
            if (abs(targetX - binding.habitNavigationScroller.scrollX) > dp(2)) {
                // Smoothly settle only after native inertial scrolling has stopped.
                binding.habitNavigationScroller.smoothScrollTo(targetX, 0)
            }
        }
        navigationScrollSettleRunnable = settle
        navigationHandler.postDelayed(settle, 180L)
    }

    private fun updateNavigationSelection() {
        val state = currentState ?: return
        navigationHabits.forEachIndexed { index, habit ->
            // Child zero is the leading centering spacer; labels start at one.
            val view = binding.habitNavigationRow.getChildAt(index + 1)
                ?: return@forEachIndexed
            val color = state.theme.color(habit.color).toInt()
            val selected = habit.id == navigationCurrentHabitId
            val bg = view.background as? GradientDrawable ?: return@forEachIndexed
            // The project color is always visible as the border. Only the
            // selected item receives the project-color fill.
            val fill = if (selected) color else navigationUnselectedFill(color)
            val strokeWidth = dp(if (selected) 2 else navigationUnselectedBorderWidth())
            val textColor = ColorUtils.getWeightedCheckInTextColor(
                fill, appPreferences.checkmarkWhiteWeight
            )
            val styleKey = "$fill:$strokeWidth:$color:$textColor"
            if (view.tag != styleKey) {
                bg.setColor(fill)
                bg.setStroke(strokeWidth, color)
                (view as TextView).setTextColor(textColor)
                view.tag = styleKey
            }
        }
    }

    private fun moveNavigationCenter(delta: Int) {
        if (navigationHabits.isEmpty()) return
        val next = (navigationCenterIndex + delta).coerceIn(0, navigationHabits.lastIndex)
        navigationCenterIndex = next
        scrollNavigationTo(next, smooth = true)
        if (navigationPreferences.getBoolean(KEY_AUTO_SWITCH, true)) {
            navigationCurrentHabitId = navigationHabits[next].id ?: navigationCurrentHabitId
            updateNavigationSelection()
            navigationOnSelect(navigationHabits[next])
        }
    }

    private fun navigationViewportWidth(): Int {
        val scroller = binding.habitNavigationScroller
        return (scroller.width - scroller.paddingLeft - scroller.paddingRight).coerceAtLeast(0)
    }

    private fun scrollNavigationTo(index: Int, smooth: Boolean) {
        val row = binding.habitNavigationRow
        val child = row.getChildAt(index + 1) ?: return
        val targetX = (child.left + child.width / 2 - navigationViewportWidth() / 2)
            .coerceAtLeast(0)
        navigationPreferences.edit().putInt(KEY_SCROLL_X, targetX).apply()
        if (smooth) binding.habitNavigationScroller.smoothScrollTo(targetX, 0)
        else binding.habitNavigationScroller.scrollTo(targetX, 0)
    }

    private fun pointNavigationArrowTo(index: Int) {
        val child = binding.habitNavigationRow.getChildAt(index + 1) ?: return
        val offset = child.left + child.width / 2 -
            binding.habitNavigationScroller.scrollX - navigationViewportWidth() / 2
        binding.detailCenterArrow.translationX = offset.toFloat()
    }

    private fun findNavigationItemAtCenter(): Int {
        val row = binding.habitNavigationRow
        if (navigationHabits.isEmpty()) return 0
        val centerX = binding.habitNavigationScroller.scrollX + navigationViewportWidth() / 2
        var nearestIndex = 0
        var nearestDistance = Int.MAX_VALUE
        navigationHabits.indices.forEach { index ->
            val child = row.getChildAt(index + 1) ?: return@forEach
            val distance = abs(child.left + child.width / 2 - centerX)
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearestIndex = index
            }
        }
        return nearestIndex
    }

    private fun renderHabitNavigation() {
        val state = currentState ?: return
        val renderGeneration = ++navigationRenderGeneration
        navigationRenderedSignature = navigationHabits.map { "${it.id}:${it.name}:${it.color}" }
        isRenderingNavigation = true
        val row = binding.habitNavigationRow
        val scroller = binding.habitNavigationScroller
        row.orientation = LinearLayout.HORIZONTAL
        scroller.setPadding(0, 0, 0, 0)
        row.removeAllViews()
        row.setPadding(0, 0, 0, 0)

        navigationHabits.forEachIndexed { index, habit ->
            val color = state.theme.color(habit.color).toInt()
            val selected = habit.id == navigationCurrentHabitId
            val label = TextView(context).apply {
                gravity = android.view.Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(4), 0, dp(4), 0)
                text = habit.name
                layoutParams = LinearLayout.LayoutParams(navigationItemWidth, dp(34))
                val fill = if (selected) color else navigationUnselectedFill(color)
                val strokeWidth = dp(if (selected) 2 else navigationUnselectedBorderWidth())
                val textColor = ColorUtils.getWeightedCheckInTextColor(
                    fill, appPreferences.checkmarkWhiteWeight
                )
                setTextColor(textColor)
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(fill)
                    setStroke(strokeWidth, color)
                }
                tag = "$fill:$strokeWidth:$color:$textColor"
                setOnClickListener {
                    if (!navigationPreferences.getBoolean(KEY_CLICK_SWITCH, true)) {
                        return@setOnClickListener
                    }
                    navigationCenterIndex = index
                    navigationCurrentHabitId = habit.id ?: navigationCurrentHabitId
                    updateNavigationSelection()
                    // The optional click-centering behavior is independent from
                    // swipe-to-switch. When disabled, move only the arrow indicator.
                    if (navigationPreferences.getBoolean(KEY_CLICK_AUTO_CENTER, true)) {
                        binding.detailCenterArrow.translationX = 0f
                        // Suppress intermediate center callbacks during this deliberate glide.
                        if (navigationPreferences.getBoolean(KEY_AUTO_SWITCH, true)) {
                            navigationSuppressAutoSwitch = true
                            navigationHandler.removeCallbacks(navigationResumeAutoSwitch)
                            navigationHandler.postDelayed(navigationResumeAutoSwitch, 450L)
                        }
                        scrollNavigationTo(index, smooth = true)
                    } else {
                        // Keep the center arrow fixed even when click-centering is disabled.
                        binding.detailCenterArrow.translationX = 0f
                    }
                    navigationOnSelect(habit)
                }
            }
            row.addView(label)
        }

        scroller.post renderStart@{
            if (renderGeneration != navigationRenderGeneration) return@renderStart
            val viewportWidth = navigationViewportWidth()
            // Keep five equal-width positions visible: two neighbors on each
            // side of the centered position, with the center arrow fixed in place.
            val itemWidth = (viewportWidth / 5).coerceAtLeast(dp(36))
            val cardGap = dp(2)
            row.children.filterIsInstance<TextView>().forEach { label ->
                val params = label.layoutParams as LinearLayout.LayoutParams
                // Keep each five-position slot the same width while leaving
                // a very narrow visible gap between neighboring cards.
                params.width = (itemWidth - cardGap).coerceAtLeast(dp(1))
                params.marginStart = cardGap / 2
                params.marginEnd = cardGap - params.marginStart
                label.layoutParams = params
            }
            row.requestLayout()
            row.post afterItemMeasure@{
                if (renderGeneration != navigationRenderGeneration) return@afterItemMeasure
                val edgeSpace = ((viewportWidth - itemWidth) / 2).coerceAtLeast(0)
                val leadingSpace = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(edgeSpace, 1)
                }
                val trailingSpace = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(edgeSpace, 1)
                }
                row.addView(leadingSpace, 0)
                row.addView(trailingSpace)
                row.requestLayout()
                row.post afterSpacerMeasure@{
                    if (renderGeneration != navigationRenderGeneration) return@afterSpacerMeasure
                    val initialIndex = navigationCenterIndex.coerceIn(
                        0, navigationHabits.lastIndex.coerceAtLeast(0)
                    )
                    // The currently selected detail item is always restored
                    // directly beneath the fixed center arrow.
                    scrollNavigationTo(initialIndex, smooth = false)
                    isRenderingNavigation = false
                    binding.habitNavigationContainer.visibility = View.VISIBLE
                    binding.habitNavigationScroller.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun navigationUnselectedBorderWidth(): Int =
        navigationPreferences.getInt(KEY_UNSELECTED_BORDER_WIDTH, 1).coerceIn(1, 6)

    private fun navigationUnselectedFill(projectColor: Int): Int {
        // Preserve the original black base; the project color is only a translucent overlay.
        val transparency = navigationPreferences.getInt(KEY_UNSELECTED_TRANSPARENCY, 70)
            .coerceIn(0, 100)
        val overlayAlpha = (100 - transparency) / 100f
        val base = Color.BLACK
        fun channel(baseChannel: Int, overlayChannel: Int): Int =
            (baseChannel * (1f - overlayAlpha) + overlayChannel * overlayAlpha).roundToInt()
        return Color.rgb(
            channel(Color.red(base), Color.red(projectColor)),
            channel(Color.green(base), Color.green(projectColor)),
            channel(Color.blue(base), Color.blue(projectColor))
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    fun setProjectTitleClickListener(listener: () -> Unit) {
        onProjectTitleClick = listener
    }

    fun setProjectTitle(title: String, projectColor: Int) {
        if (binding.projectTitle.text.toString() != title) {
            binding.projectTitle.text = title
        }
        if (binding.projectTitle.currentTextColor != projectColor) {
            binding.projectTitle.setTextColor(projectColor)
        }
        refreshProjectTitleVisibility()
    }

    fun refreshProjectTitleVisibility() {
        val title = binding.projectTitle
        val hidden = navigationPreferences.getBoolean(KEY_HIDE_PROJECT_TITLE, false)
        val hasTitle = title.text.isNotBlank()
        if (!hasTitle) {
            title.visibility = View.GONE
            title.layoutParams = title.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
            return
        }
        if (!hidden) {
            title.visibility = View.VISIBLE
            if (title.layoutParams.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                title.layoutParams = title.layoutParams.apply {
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
            return
        }

        val spaceMode = navigationPreferences.getInt(KEY_HIDDEN_TITLE_SPACE_MODE, 0).coerceIn(0, 2)
        if (spaceMode == 0) {
            title.visibility = View.GONE
            title.layoutParams = title.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
            return
        }

        // Measure the title at its natural wrap-content height, then keep either
        // half or all of that vertical space while making the text invisible.
        val availableWidth = (width - paddingLeft - paddingRight).coerceAtLeast(1)
        title.measure(
            MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val naturalHeight = title.measuredHeight
        val retainedHeight = if (spaceMode == 1) naturalHeight / 2 else naturalHeight
        title.layoutParams = title.layoutParams.apply { height = retainedHeight }
        title.visibility = View.INVISIBLE
    }

    @SuppressLint("SetTextI18n")
    fun setState(state: SubtitleCardState) {
        val previous = currentState
        if (previous == state) return
        currentState = state
        val habitColor = state.theme.color(state.color).toInt()
        if (binding.detailCenterArrow.currentTextColor != habitColor) {
            binding.detailCenterArrow.setTextColor(habitColor)
        }
        val reminder = state.reminder

        val frequency = formatFrequency(
            state.frequency.numerator,
            state.frequency.denominator,
            resources
        )
        if (binding.frequencyLabel.text.toString() != frequency) {
            binding.frequencyLabel.text = frequency
        }
        val colorChanged = previous == null || previous.color != state.color ||
            previous.theme != state.theme
        if (colorChanged && binding.questionLabel.currentTextColor != habitColor) {
            binding.questionLabel.setTextColor(habitColor)
            applyColorTextOutline(binding.questionLabel, habitColor)
        }
        if (binding.questionLabel.text.toString() != state.question) {
            binding.questionLabel.text = state.question
        }
        val reminderText = if (reminder != null) {
            formatTime(context, reminder.hour, reminder.minute)
        } else {
            resources.getString(R.string.reminder_off)
        }
        if (binding.reminderLabel.text.toString() != reminderText) {
            binding.reminderLabel.text = reminderText
        }
        val targetText = "${state.targetValue.toShortString()} ${state.unit}"
        if (binding.targetText.text.toString() != targetText) {
            binding.targetText.text = targetText
        }

        val questionVisibility = if (state.question.isEmpty()) View.GONE else View.VISIBLE
        if (binding.questionLabel.visibility != questionVisibility) {
            binding.questionLabel.visibility = questionVisibility
        }
        val targetVisibility = if (state.isNumerical) View.VISIBLE else View.GONE
        if (binding.targetIcon.visibility != targetVisibility) {
            binding.targetIcon.visibility = targetVisibility
        }
        if (binding.targetText.visibility != targetVisibility) {
            binding.targetText.visibility = targetVisibility
        }
        if (state.isNumerical) {
            val targetIcon = when (state.targetType) {
                NumericalHabitType.AT_LEAST -> resources.getString(R.string.fa_arrow_circle_up)
                else -> resources.getString(R.string.fa_arrow_circle_down)
            }
            if (binding.targetIcon.text.toString() != targetIcon) {
                binding.targetIcon.text = targetIcon
            }
        }
        if (binding.categoryLabel.text.toString() != state.category) {
            binding.categoryLabel.text = state.category
        }
        val categoryVisibility = if (state.category.isBlank()) View.GONE else View.VISIBLE
        if (binding.categoryRow.visibility != categoryVisibility) {
            binding.categoryRow.visibility = categoryVisibility
        }
    }

    companion object {
        private const val KEY_AUTO_SWITCH = "auto_switch_to_center"
        private const val KEY_CLICK_SWITCH = "click_to_switch"
        private const val KEY_CLICK_AUTO_CENTER = "click_auto_center"
        private const val KEY_HEADER_FREEZE_ENABLED = "detail_header_freeze_enabled"
        private const val KEY_HEADER_FREEZE_ROWS = "detail_header_freeze_rows"
        private const val KEY_SCROLL_X = "navigation_scroll_x"
        private const val KEY_UNSELECTED_TRANSPARENCY = "unselected_color_transparency"
        private const val KEY_UNSELECTED_BORDER_WIDTH = "unselected_border_width_dp"
        private const val KEY_HIDE_PROJECT_TITLE = "hide_project_title"
        private const val KEY_HIDDEN_TITLE_SPACE_MODE = "hidden_title_space_mode"
    }
}
