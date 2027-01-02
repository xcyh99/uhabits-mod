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

package org.isoron.uhabits.activities.habits.show

import android.app.Activity
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Spinner
import androidx.appcompat.widget.ActionMenuView
import com.google.android.material.R as MaterialR
import android.widget.FrameLayout
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.R
import org.isoron.platform.time.LocalDate as PlatformLocalDate
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.groupedSum
import org.isoron.uhabits.core.ui.screens.habits.show.views.BarCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.ScoreCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitState
import org.isoron.uhabits.databinding.ShowHabitBinding
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyToolbarInsets
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.utils.setupToolbar
import org.isoron.uhabits.utils.SpecialDateMarkerStore
import org.isoron.uhabits.activities.settings.DetailPageSectionPreferences
import org.isoron.uhabits.activities.habits.show.views.HistoryCardView
import org.isoron.uhabits.activities.habits.show.views.OverviewCardView
import org.isoron.uhabits.activities.habits.show.views.ScoreCardView
import org.isoron.uhabits.activities.habits.show.views.BarCardView
import org.isoron.uhabits.activities.habits.show.views.StreakCardView
import org.isoron.uhabits.activities.habits.show.views.UnmarkedStreakCardView
import org.isoron.uhabits.activities.habits.show.views.FrequencyCardView

class ShowHabitView(context: Context) : FrameLayout(context) {
    private var lastState: ShowHabitState? = null
    private var onTitleClick: (() -> Unit)? = null
    private var anniversaryFirstWeekday = 7
    private val detailPreferences = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
    private val sectionBaseVisibility = mutableMapOf("anniversary" to View.GONE)
    private var lastReverseState: ShowHabitState? = null
    private var lastAppliedSectionViews: List<View>? = null
    private val reverseSectionViews = mutableMapOf<String, View>()
    private var anniversaryBoolSpinnerPosition = detailPreferences.getInt(KEY_ANNIVERSARY_BOOL_PERIOD, 0)
    private val binding = ShowHabitBinding.inflate(LayoutInflater.from(context))

    init {
        binding.toolbar.applyToolbarInsets()
        addView(binding.root)
        binding.subtitleCard.setHeaderFreezeContainer(binding.headerFreezeContainer)
        binding.subtitleCard.setProjectTitleClickListener { onTitleClick?.invoke() }
    }

    fun setTitleClickListener(listener: () -> Unit) {
        onTitleClick = listener
        binding.subtitleCard.setProjectTitleClickListener { onTitleClick?.invoke() }
        installToolbarTitleClickListener()
    }

    /** Refresh special-date corner markers without requiring a full state rebuild. */
    fun refreshSpecialDateMarkers() {
        binding.historyCard.refreshSpecialDateMarkers()
        (reverseSectionViews["history"] as? HistoryCardView)?.refreshSpecialDateMarkers()
        lastState?.let { updateAnniversaryHistory(it) }
        applyDetailSectionPreferences()
    }

    fun setAnniversaryFirstWeekday(firstWeekday: Int) {
        anniversaryFirstWeekday = firstWeekday.coerceIn(1, 7)
        lastState?.let { updateAnniversaryHistory(it) }
        applyDetailSectionPreferences()
    }

    /**
     * The anniversary graph uses the same BarCardView renderer, color, typography,
     * spinner and period bucketing as the ordinary History graph. Only its source
     * data differs: one enabled special-date marker contributes one count.
     */
    private fun updateAnniversaryHistory(data: ShowHabitState) {
        val markers = SpecialDateMarkerStore.getMarkers(context, data.history.habitId)
        if (markers.isEmpty()) {
            binding.anniversaryBarCard.visibility = View.GONE
            sectionBaseVisibility["anniversary"] = View.GONE
            return
        }

        // Use the core LocalDate directly. Its toString() is a debug representation
        // (LocalDate(year-month-day)), not an ISO date accepted by java.time parsing.
        val historyToday = data.history.today
        val historyStart = historyToday.minus((data.history.series.size - 1).coerceAtLeast(0))
        val markerEntries = markers.keys.mapNotNull { dateText ->
            try {
                val parsedDate = java.time.LocalDate.parse(dateText)
                val date = PlatformLocalDate(
                    parsedDate.year,
                    parsedDate.monthValue,
                    parsedDate.dayOfMonth
                )
                if (date < historyStart || date > historyToday) return@mapNotNull null
                Entry(date, Entry.YES_MANUAL)
            } catch (_: Exception) {
                null
            }
        }
        val position = anniversaryBoolSpinnerPosition.coerceIn(0, BarCardPresenter.boolBucketSizes.lastIndex)
        val bucketSize = BarCardPresenter.boolBucketSizes[position]
        val groupedEntries = markerEntries.groupedSum(
            truncateField = ScoreCardPresenter.getTruncateField(bucketSize),
            firstWeekday = anniversaryFirstWeekday,
            isNumerical = false
        ).associateBy { it.date }

        // Match the ordinary history chart: retain every period in the visible
        // history range, including periods with no anniversary markers (value 0).
        val firstWeekday = org.isoron.platform.time.DayOfWeek.values()[
            anniversaryFirstWeekday.coerceIn(1, 7) - 1
        ]
        val seenPeriods = mutableSetOf<PlatformLocalDate>()
        val entries = mutableListOf<Entry>()
        var currentDate = historyToday
        while (currentDate >= historyStart) {
            val periodDate = when (bucketSize) {
                7 -> currentDate.startOfWeek(firstWeekday)
                31 -> currentDate.startOfMonth()
                92 -> currentDate.startOfQuarter()
                365 -> currentDate.startOfYear()
                else -> currentDate
            }
            if (seenPeriods.add(periodDate)) {
                entries.add(
                    Entry(periodDate, groupedEntries[periodDate]?.value ?: 0)
                )
            }
            currentDate = currentDate.minus(1)
        }
        val anniversaryState = data.bar.copy(
            entries = entries,
            isNumerical = false,
            boolSpinnerPosition = position,
            bucketSize = bucketSize
        )
        binding.anniversaryBarCard.setState(anniversaryState)
        binding.anniversaryBarCard.setTitleText("纪念日历史")
        // The XML card starts as GONE; adding it to the ordered section list
        // does not override its own visibility property.
        binding.anniversaryBarCard.visibility = View.VISIBLE
        sectionBaseVisibility["anniversary"] = View.VISIBLE
    }

    fun returnCalendarToToday() {
        binding.historyCard.returnToToday()
        (reverseSectionViews["history"] as? HistoryCardView)?.returnToToday()
    }

    fun returnAllDateChartsToToday() {
        // Reset each date-based chart's own horizontal viewport. No card is
        // recreated and already-current charts perform no drawing work.
        binding.historyCard.returnToToday()
        binding.frequencyCard.returnToToday()
        binding.scoreCard.returnToToday()
        binding.barCard.returnToToday()
        binding.anniversaryBarCard.returnToToday()
        (reverseSectionViews["history"] as? HistoryCardView)?.returnToToday()
        (reverseSectionViews["frequency"] as? FrequencyCardView)?.returnToToday()
        (reverseSectionViews["score"] as? ScoreCardView)?.returnToToday()
        (reverseSectionViews["bar"] as? BarCardView)?.returnToToday()
    }

    /** Reduce horizontal padding uniformly across toolbar action items. */
    fun compactToolbarActionSpacing() {
        binding.toolbar.post {
            for (index in 0 until binding.toolbar.childCount) {
                val child = binding.toolbar.getChildAt(index)
                if (child is ActionMenuView) {
                    for (itemIndex in 0 until child.childCount) {
                        val item = child.getChildAt(itemIndex)
                        item.setPadding(dp(4), item.paddingTop, dp(4), item.paddingBottom)
                        val params = item.layoutParams
                        if (params is ViewGroup.MarginLayoutParams) {
                            params.marginStart = 0
                            params.marginEnd = 0
                            item.layoutParams = params
                        }
                    }
                }
            }
        }
    }

    private fun installToolbarTitleClickListener() {
        val title = binding.toolbar.title?.toString()?.takeIf { it.isNotEmpty() } ?: return
        fun findTitle(view: View): TextView? {
            if (view is TextView && view.text?.toString() == title) return view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    findTitle(view.getChildAt(index))?.let { return it }
                }
            }
            return null
        }
        findTitle(binding.toolbar)?.apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onTitleClick?.invoke() }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    /** Reapply the shared section layout whenever the detail page resumes or refreshes. */
    fun refreshDetailSections() {
        applyDetailSectionPreferences()
    }

    private fun createReverseSectionView(
        key: String,
        source: View,
        state: ShowHabitState
    ): View {
        val reverseView = reverseSectionViews.getOrPut(key) {
            when (key) {
                "history" -> HistoryCardView(context)
                "overview" -> OverviewCardView(context)
                "score" -> ScoreCardView(context)
                "bar" -> BarCardView(context)
                "streak" -> StreakCardView(context)
                "unmarked_streak" -> UnmarkedStreakCardView(context)
                "frequency" -> FrequencyCardView(context)
                else -> error("Unsupported reverse section: $key")
            }.also { card ->
                card.layoutParams = (source.layoutParams as? LinearLayout.LayoutParams)?.let {
                    LinearLayout.LayoutParams(it)
                } ?: LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
                // Programmatically created cards do not inherit the XML Card style.
                // Preserve the source orientation: otherwise LinearLayout defaults
                // to horizontal and reverse card contents collapse into a thin strip.
                if (card is LinearLayout && source is LinearLayout) {
                    card.orientation = source.orientation
                    card.gravity = source.gravity
                }
                card.layoutDirection = source.layoutDirection
                card.setPadding(source.paddingLeft, source.paddingTop, source.paddingRight, source.paddingBottom)
                card.background = source.background?.constantState
                    ?.newDrawable(resources)?.mutate() ?: source.background?.mutate()
                card.elevation = source.elevation
                card.minimumHeight = source.minimumHeight
            }
        }

        when (key) {
            "history" -> (reverseView as HistoryCardView).apply {
                setState(state.history)
                findViewById<TextView>(R.id.title)?.text = "日历（反）"
            }
            "overview" -> (reverseView as OverviewCardView).apply {
                setState(state.overview)
                findViewById<TextView>(R.id.title)?.text = "完成概况（反）"
            }
            "score" -> (reverseView as ScoreCardView).apply {
                setState(state.scores)
                findViewById<TextView>(R.id.title)?.text = "得分趋势（反）"
            }
            "bar" -> (reverseView as BarCardView).apply {
                setState(state.bar)
                setTitleText("历史统计（反）")
            }
            "streak" -> (reverseView as StreakCardView).apply {
                setState(state.streaks)
                findViewById<TextView>(R.id.title)?.text = "连续打卡（反）"
            }
            "unmarked_streak" -> (reverseView as UnmarkedStreakCardView).apply {
                setState(state.streaks)
                findViewById<TextView>(R.id.title)?.text = "连续未打卡（反）"
            }
            "frequency" -> (reverseView as FrequencyCardView).apply {
                setState(state.frequency)
                findViewById<TextView>(R.id.title)?.text = "打卡频率（反）"
            }
        }
        disableReverseControls(reverseView)
        return reverseView
    }

    private fun disableReverseControls(view: View) {
        if (view is Spinner) view.isEnabled = false
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                disableReverseControls(view.getChildAt(index))
            }
        }
    }

    private fun applyDetailSectionPreferences(
        data: ShowHabitState? = lastState,
        reverseData: ShowHabitState? = lastReverseState
    ) {
        val sectionViews = linkedMapOf<String, View>(
            "history" to binding.historyCard,
            "notes" to binding.notesCard,
            "overview" to binding.overviewCard,
            "target" to binding.targetCard,
            "score" to binding.scoreCard,
            "bar" to binding.barCard,
            "anniversary" to binding.anniversaryBarCard,
            "streak" to binding.streakCard,
            "unmarked_streak" to binding.unmarkedStreakCard,
            "frequency" to binding.frequencyCard
        )
        val orderedSections = DetailPageSectionPreferences.orderedSections(detailPreferences)
        val desiredViews = mutableListOf<View>()

        orderedSections.forEach { section ->
            val key = section.key
            val source = sectionViews[key] ?: return@forEach
            if (!DetailPageSectionPreferences.isVisible(detailPreferences, key)) return@forEach
            if ((sectionBaseVisibility[key] ?: View.VISIBLE) != View.VISIBLE) return@forEach

            // Read the per-project mode for every section, including sections
            // that do not support reverse display and numerical habits. Those
            // sections still need to honor HIDDEN; unsupported reverse modes fall
            // back to FORWARD rather than suppressing the original section.
            val savedMode = if (data != null) {
                DetailPageSectionPreferences.displayMode(detailPreferences, data.history.habitId, key)
            } else {
                DetailPageSectionPreferences.DisplayMode.FORWARD
            }
            val supportsReverse = data != null && !data.isNumerical &&
                key in DetailPageSectionPreferences.reversibleSectionKeys
            val mode = when (savedMode) {
                DetailPageSectionPreferences.DisplayMode.REVERSE,
                DetailPageSectionPreferences.DisplayMode.BOTH ->
                    if (supportsReverse) savedMode else DetailPageSectionPreferences.DisplayMode.FORWARD
                else -> savedMode
            }

            when (mode) {
                DetailPageSectionPreferences.DisplayMode.FORWARD -> desiredViews.add(source)
                DetailPageSectionPreferences.DisplayMode.REVERSE -> {
                    if (reverseData != null) {
                        desiredViews.add(createReverseSectionView(key, source, reverseData))
                    }
                }
                DetailPageSectionPreferences.DisplayMode.BOTH -> {
                    desiredViews.add(source)
                    if (data != null && reverseData != null) {
                        desiredViews.add(createReverseSectionView(key, source, reverseData))
                    }
                }
                DetailPageSectionPreferences.DisplayMode.HIDDEN -> Unit
            }
        }

        val unusedReverseKeys = reverseSectionViews.filterValues { it !in desiredViews }.keys.toList()
        unusedReverseKeys.forEach { key ->
            val unused = reverseSectionViews.remove(key) ?: return@forEach
            (unused.parent as? ViewGroup)?.removeView(unused)
        }

        if (lastAppliedSectionViews != desiredViews) {
            val parent = binding.linearLayout
            sectionViews.values.forEach { view ->
                if (parent.indexOfChild(view) >= 0) parent.removeView(view)
            }
            reverseSectionViews.values.forEach { view ->
                if (parent.indexOfChild(view) >= 0) parent.removeView(view)
            }
            desiredViews.forEachIndexed { index, view ->
                val params = view.layoutParams ?: LinearLayout.LayoutParams(
                    -1,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                parent.addView(view, (index + 1).coerceAtMost(parent.childCount), params)
            }
            lastAppliedSectionViews = desiredViews.toList()
        }
    }

    fun setState(data: ShowHabitState, reverseData: ShowHabitState? = null) {
        val previous = lastState
        // Calendar row-count preferences live outside ShowHabitState. Refresh this
        // small control before the equality short-circuit, including after settings.
        binding.historyCard.refreshCalendarSettings()
        (reverseSectionViews["history"] as? HistoryCardView)?.refreshCalendarSettings()
        binding.subtitleCard.refreshHeaderFreezeSettings()
        binding.subtitleCard.refreshProjectTitleVisibility()
        // Special-date markers are stored outside ShowHabitState. Refresh their
        // section visibility even when the habit's ordinary chart state is equal.
        updateAnniversaryHistory(data)
        if (previous == data && lastReverseState == reverseData) {
            applyDetailSectionPreferences(data, reverseData)
            return
        }

        // Keep stable controls and cards untouched when their own state did not change.
        if (previous == null) {
            setupToolbar(
                binding.toolbar,
                title = data.title,
                color = data.color,
                theme = data.theme
            )
        } else {
            if (previous.title != data.title) {
                binding.toolbar.title = data.title
            }
            if (previous.color != data.color || previous.theme != data.theme) {
                val resources = StyledResources(context)
                val toolbarColor = if (!resources.getBoolean(R.attr.useHabitColorAsPrimary)) {
                    resources.getColor(MaterialR.attr.colorPrimary)
                } else {
                    data.theme.color(data.color).toInt()
                }
                binding.toolbar.background = ColorDrawable(toolbarColor)
                (context as? Activity)?.window?.statusBarColor = toolbarColor
            }
        }
        installToolbarTitleClickListener()
        if (previous == null || previous.subtitle != data.subtitle) {
            binding.subtitleCard.setState(data.subtitle)
        }
        if (previous == null || previous.title != data.title ||
            previous.color != data.color || previous.theme != data.theme
        ) {
            binding.subtitleCard.setProjectTitle(
                data.title,
                data.theme.color(data.color).toInt()
            )
        }
        if (previous == null || previous.overview != data.overview) {
            binding.overviewCard.setState(data.overview)
        }
        if (previous == null || previous.notes != data.notes) {
            binding.notesCard.setState(data.notes)
        }
        if (previous == null || previous.target != data.target) {
            binding.targetCard.setState(data.target)
        }
        if (previous == null || previous.streaks != data.streaks) {
            binding.streakCard.setState(data.streaks)
            binding.unmarkedStreakCard.setState(data.streaks)
        }
        if (previous == null || previous.scores != data.scores) {
            binding.scoreCard.setState(data.scores)
        }
        if (previous == null || previous.frequency != data.frequency) {
            binding.frequencyCard.setState(data.frequency)
        }
        if (previous == null || previous.history != data.history) {
            binding.historyCard.setState(data.history)
        }
        if (previous == null || previous.bar != data.bar) {
            binding.barCard.setState(data.bar)
        }
        sectionBaseVisibility["overview"] = if (data.isNumerical) View.GONE else View.VISIBLE
        sectionBaseVisibility["target"] = if (data.isNumerical) View.VISIBLE else View.GONE
        if (previous == null) binding.linearLayout.applyBottomInset()
        lastState = data
        lastReverseState = reverseData
        applyDetailSectionPreferences(data, reverseData)
    }

    fun setHabitNavigation(
        habits: List<Habit>,
        currentHabitId: Long,
        onHabitSelected: (Habit) -> Unit
    ) {
        binding.subtitleCard.setHabitNavigation(habits, currentHabitId, onHabitSelected)
    }

    fun setListener(presenter: ShowHabitPresenter) {
        binding.scoreCard.setListener(presenter.scoreCardPresenter)
        binding.historyCard.setListener(presenter.historyCardPresenter)
        binding.barCard.setListener(presenter.barCardPresenter)
        binding.anniversaryBarCard.setListener(
            onBoolPositionChanged = { position ->
                anniversaryBoolSpinnerPosition = position.coerceIn(0, BarCardPresenter.boolBucketSizes.lastIndex)
                detailPreferences.edit().putInt(KEY_ANNIVERSARY_BOOL_PERIOD, anniversaryBoolSpinnerPosition).apply()
                lastState?.let { updateAnniversaryHistory(it) }
            },
            onNumericalPositionChanged = { }
        )
    }

    companion object {
        private const val KEY_ANNIVERSARY_BOOL_PERIOD = "anniversary_history_bool_period"
    }

    fun setNoteEditListeners(
        onDescriptionClick: () -> Unit,
        onHistoryNoteClick: (org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryNote) -> Unit
    ) {
        binding.notesCard.setEditListeners(onDescriptionClick, onHistoryNoteClick)
    }
}
