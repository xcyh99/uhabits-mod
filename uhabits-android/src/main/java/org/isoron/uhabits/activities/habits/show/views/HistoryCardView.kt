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
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * for more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.activities.habits.show.views

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.TextView
import org.isoron.platform.gui.AndroidDataView
import org.isoron.platform.gui.CalendarScrollController
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.utils.SpecialDateMarkerStore
import org.isoron.uhabits.databinding.ShowHabitHistoryBinding
import java.util.Locale

class HistoryCardView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private val binding = ShowHabitHistoryBinding.inflate(LayoutInflater.from(context), this)
    private val preferences = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
    private val additionalCalendarViews = mutableListOf<AndroidDataView>()
    private val calendarViews by lazy {
        listOf(
            binding.chart, binding.expandedChart, binding.thirdChart,
            binding.fourthChart, binding.fifthChart, binding.sixthChart,
            binding.seventhChart, binding.eighthChart
        ) + additionalCalendarViews
    }
    private val calendarScrollController = CalendarScrollController(context)
    private val rowSelectors = mutableListOf<TextView>()
    private val calendars = arrayOfNulls<HistoryChart>(MAX_ROW_COUNT)
    private var maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, MAX_ROW_COUNT)
    private var visibleRowCount = preferences.getInt(KEY_ROW_COUNT, 3).coerceIn(1, maxRowCount)
    private var effectiveVisibleRowCount = visibleRowCount
    private var autoHideEmptyRows = preferences.getBoolean(KEY_AUTO_HIDE_EMPTY_ROWS, false)
    private var compactSelectorEnabled = preferences.getBoolean(KEY_COMPACT_SELECTOR_SINGLE_ROW, false)
    private var hasAppliedTitleStyle = false
    private var lastState: HistoryCardState? = null
    private var projectColor: Int = Color.GREEN
    private var onWeekdayLabelClick: ((Int) -> Unit)? = null

    init {
        // Selector circles may extend beyond their ten-column cells.
        clipChildren = false
        clipToPadding = false
        // Preserve the original eight XML viewports and append thirty identical
        // viewports for the expanded 1–58 calendar-block range.
        repeat(MAX_ROW_COUNT - 8) {
            val view = AndroidDataView(context).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(160)).apply {
                    topMargin = dp(4)
                }
                visibility = View.GONE
            }
            additionalCalendarViews.add(view)
            addView(view)
        }
        calendarViews.forEach { view ->
            // All rows are viewports onto one shared pixel-positioned calendar strip.
            // The first measured row supplies the common number of week columns.
            view.onDataDrawn = { configureSharedCalendarRows() }
        }
        rebuildRowSelectors()
        setVisibleRowCount(visibleRowCount, persist = false)
        binding.title.includeFontPadding = false
        binding.title.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
        binding.title.setOnClickListener { returnToToday() }
    }

    private fun setVisibleRowCount(count: Int, persist: Boolean = true) {
        val scrollView = findScrollView()
        val oldScrollY = scrollView?.scrollY ?: 0
        val cardContentTop = scrollView?.let { contentTopInScroll(it) } ?: 0
        val oldLocalY = oldScrollY - cardContentTop
        val oldVisibleCalendarRow = calendarViews.indices.firstOrNull { index ->
            oldLocalY >= calendarViews[index].top &&
                oldLocalY <= calendarViews[index].bottom
        }

        maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, MAX_ROW_COUNT)
        visibleRowCount = count.coerceIn(1, maxRowCount)
        if (persist) preferences.edit().putInt(KEY_ROW_COUNT, visibleRowCount).apply()
        rebuildRowSelectors()
        applyEffectiveVisibleRowCount()
        updateRowSelectorStyles()
        post {
            configureSharedCalendarRows()
            val parentScroll = scrollView ?: findScrollView() ?: return@post
            if (oldVisibleCalendarRow != null && oldVisibleCalendarRow >= effectiveVisibleRowCount) {
                val targetRow = (effectiveVisibleRowCount - 1).coerceAtLeast(0)
                val targetY = (contentTopInScroll(parentScroll) + calendarViews[targetRow].top).coerceAtLeast(0)
                parentScroll.scrollTo(0, targetY)
            } else {
                val maxScroll = (parentScroll.getChildAt(0)?.height ?: 0) - parentScroll.height
                if (parentScroll.scrollY > maxScroll.coerceAtLeast(0)) {
                    parentScroll.scrollTo(0, maxScroll.coerceAtLeast(0))
                }
            }
        }
    }

    /**
     * Auto-hide only complete trailing calendar segments with no genuine check-in.
     * HistoryChart series offsets are measured backwards from today; ON is the
     * only square produced by a real manual boolean check-in or completed positive
     * numerical entry. AUTO, SKIP, GREY and DIMMED are deliberately excluded.
     */
    private fun applyEffectiveVisibleRowCount() {
        val state = lastState
        val columns = calendars[0]?.visibleColumnCount ?: 0
        var requiredRows = visibleRowCount
        if (autoHideEmptyRows && state != null && columns > 0) {
            val weekdayOffset = (
                state.today.dayOfWeek.daysSinceSunday -
                    state.firstWeekday.daysSinceSunday + 7
                ) % 7
            requiredRows = 1
            for (segment in 0 until visibleRowCount) {
                val newestOffset = (segment * columns * 7 + weekdayOffset - 6).coerceAtLeast(0)
                val oldestOffset = ((segment * columns + columns - 1) * 7 + weekdayOffset)
                val hasCheckIn = (newestOffset..oldestOffset).any { offset ->
                    state.series.getOrNull(offset) == HistoryChart.Square.ON
                }
                if (hasCheckIn) requiredRows = segment + 1
            }
        }
        val nextEffective = requiredRows.coerceIn(1, visibleRowCount)
        if (nextEffective == effectiveVisibleRowCount) return
        effectiveVisibleRowCount = nextEffective
        calendarViews.forEachIndexed { index, view ->
            view.visibility = if (index < effectiveVisibleRowCount) View.VISIBLE else View.GONE
        }
    }

    private fun findScrollView(): ScrollView? {
        var current: View? = this
        while (current != null) {
            if (current is ScrollView) return current
            current = current.parent as? View
        }
        return null
    }

    private fun contentTopInScroll(scrollView: ScrollView): Int {
        val cardLocation = IntArray(2)
        val scrollLocation = IntArray(2)
        getLocationOnScreen(cardLocation)
        scrollView.getLocationOnScreen(scrollLocation)
        return cardLocation[1] - scrollLocation[1] + scrollView.scrollY
    }

    /** Re-read settings even when the habit's rendered data has not changed. */
    fun refreshCalendarSettings() {
        val configuredMaxRows = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, MAX_ROW_COUNT)
        if (configuredMaxRows != maxRowCount) {
            maxRowCount = configuredMaxRows
            rebuildRowSelectors()
        }
        autoHideEmptyRows = preferences.getBoolean(KEY_AUTO_HIDE_EMPTY_ROWS, false)
        compactSelectorEnabled = preferences.getBoolean(KEY_COMPACT_SELECTOR_SINGLE_ROW, false)
        rebuildRowSelectors()
        val clampedVisibleRows = visibleRowCount.coerceIn(1, maxRowCount)
        if (clampedVisibleRows != visibleRowCount) {
            setVisibleRowCount(clampedVisibleRows)
        } else {
            applyEffectiveVisibleRowCount()
            updateRowSelectorStyles()
        }
    }

    /** Reload marker preferences and redraw every visible detail-calendar row immediately. */
    fun refreshSpecialDateMarkers() {
        val state = lastState ?: return
        val markers = SpecialDateMarkerStore.getMarkers(context, state.habitId)
        calendars.forEach { it?.specialDateMarkers = markers }
        calendarViews.forEachIndexed { index, calendar ->
            if (index < effectiveVisibleRowCount) calendar.postInvalidate()
        }
    }

    /** Return every visible calendar block to the current date. */
    fun returnToToday() {
        val firstChart = calendars[0] ?: return
        // Avoid even invalidating the calendar when it is already at today's
        // position; all visible rows share this one scroll offset.
        if (firstChart.dataOffset == 0) return
        calendarViews[0].scrollToDataOffset(0)
        calendarViews.forEachIndexed { index, view ->
            if (index < effectiveVisibleRowCount) view.postInvalidate()
        }
    }

    private fun updateRowSelectorStyles() {
        rowSelectors.forEachIndexed { index, selector ->
            val number = selector.tag as? Int ?: (index + 1)
            val selected = number == visibleRowCount
            selector.setTextColor(if (selected) projectColor else Color.WHITE)
            selector.background = if (selected) {
                InsetDrawable(
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(1), projectColor)
                    },
                    dp(2)
                )
            } else null
            selector.contentDescription = if (selected) "${number}行日历，已选中" else "${number}行日历"
        }
    }

    /**
     * Bind every visible row to one shared pixel scroll state. Rows keep their
     * original layout and drawing surface, but no longer own independent fling,
     * drag, or snap positions.
     */
    private fun configureSharedCalendarRows() {
        val columns = calendars[0]?.visibleColumnCount ?: 0
        if (columns <= 0) return
        calendarViews.forEachIndexed { index, view ->
            view.useSharedCalendarScrollController(
                calendarScrollController,
                index,
                columns
            )
        }
        applyEffectiveVisibleRowCount()
    }

    fun setState(state: HistoryCardState) {
        val configuredMaxRows = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, MAX_ROW_COUNT)
        if (configuredMaxRows != maxRowCount) {
            maxRowCount = configuredMaxRows
            rebuildRowSelectors()
            if (visibleRowCount > maxRowCount) setVisibleRowCount(maxRowCount)
        }
        if (lastState == state) {
            val markers = SpecialDateMarkerStore.getMarkers(context, state.habitId)
            calendars.forEach { it?.specialDateMarkers = markers }
            calendarViews.forEachIndexed { index, calendar ->
                if (index < effectiveVisibleRowCount) calendar.postInvalidate()
            }
            return
        }

        val androidColor = state.theme.color(state.color).toInt()
        projectColor = androidColor
        if (!hasAppliedTitleStyle) {
            binding.title.setTextColor(androidColor)
            applySectionTitleStyle(binding.title, androidColor)
            hasAppliedTitleStyle = true
        } else if (binding.title.currentTextColor != androidColor) {
            binding.title.setTextColor(androidColor)
            applyColorTextOutline(binding.title, androidColor)
        }
        updateRowSelectorStyles()
        // Read the per-habit marker map once; all 58 rows share the same snapshot.
        val specialMarkers = SpecialDateMarkerStore.getMarkers(context, state.habitId)

        fun createCalendar(index: Int) = HistoryChart(
            today = state.today,
            paletteColor = state.color,
            theme = state.theme,
            dateFormatter = JavaLocalDateFormatter(Locale.getDefault()),
            series = state.series,
            defaultSquare = state.defaultSquare,
            notesIndicators = state.notesIndicators,
            firstWeekday = state.firstWeekday,
            whitePreferenceWeight = state.whitePreferenceWeight
        ).apply {
            specialDateMarkers = specialMarkers
            onWeekdayLabelClick = { this@HistoryCardView.onWeekdayLabelClick?.invoke(index) }
        }

        fun updateCalendar(chart: HistoryChart, index: Int) {
            chart.today = state.today
            chart.paletteColor = state.color
            chart.theme = state.theme
            chart.dateFormatter = JavaLocalDateFormatter(Locale.getDefault())
            chart.series = state.series
            chart.defaultSquare = state.defaultSquare
            chart.notesIndicators = state.notesIndicators
            chart.specialDateMarkers = specialMarkers
            chart.firstWeekday = state.firstWeekday
            chart.whitePreferenceWeight = state.whitePreferenceWeight
            chart.onWeekdayLabelClick = { onWeekdayLabelClick?.invoke(index) }
        }

        maxRowCount = preferences.getInt(KEY_MAX_ROW_COUNT, 3).coerceIn(1, MAX_ROW_COUNT)
        rebuildRowSelectors()
        visibleRowCount = visibleRowCount.coerceIn(1, maxRowCount)
        for (index in 0 until MAX_ROW_COUNT) {
            val chart = calendars[index] ?: createCalendar(index).also {
                calendars[index] = it
                calendarViews[index].view = it
            }
            updateCalendar(chart, index)
        }
        setVisibleRowCount(visibleRowCount, persist = false)
        post {
            configureSharedCalendarRows()
            calendarViews.forEachIndexed { index, view ->
                if (index < effectiveVisibleRowCount) view.postInvalidate()
            }
        }
        lastState = state
    }

    fun setListener(presenter: HistoryCardPresenter) {
        onWeekdayLabelClick = { index ->
            presenter.onClickEditButton(calendars.getOrNull(index)?.dataOffset ?: 0)
        }
        calendars.forEachIndexed { index, chart ->
            chart?.onWeekdayLabelClick = { onWeekdayLabelClick?.invoke(index) }
        }
    }

    private fun rebuildRowSelectors() {
        val firstRowContainer = binding.rowCountContainer
        val remainingRowsContainer = binding.extendedRowCountContainer
        firstRowContainer.removeAllViews()
        remainingRowsContainer.removeAllViews()
        rowSelectors.clear()

        // The header is a ten-column grid: the title spans columns 1–2,
        // and selectors 1–8 occupy columns 3–10. Later rows use all ten columns.
        firstRowContainer.visibility = View.VISIBLE
        val compactRange = if (compactSelectorEnabled) when (visibleRowCount) {
            in 11..18 -> 11..18
            in 21..28 -> 21..28
            in 31..38 -> 31..38
            in 41..48 -> 41..48
            in 51..58 -> 51..58
            else -> null
        } else null
        remainingRowsContainer.visibility = if (compactRange == null) View.VISIBLE else View.GONE

        // A circle is positioned from the actual hidden "88" template view,
        // left-aligned in each equal-width cell. The visible number never
        // participates in measuring or positioning the circle.
        clipChildren = false
        clipToPadding = false
        firstRowContainer.clipChildren = false
        firstRowContainer.clipToPadding = false
        remainingRowsContainer.clipChildren = false
        remainingRowsContainer.clipToPadding = false
        (firstRowContainer.parent as? ViewGroup)?.apply {
            clipChildren = false
            clipToPadding = false
        }

        fun createSelector(number: Int): TextView {
            val selector = TextView(context).apply {
                text = number.toString()
                tag = number
                textSize = binding.title.textSize / resources.displayMetrics.scaledDensity
                gravity = android.view.Gravity.CENTER
                includeFontPadding = false
                setOnClickListener { setVisibleRowCount(number) }
            }
            rowSelectors.add(selector)
            return selector
        }

        fun addSlot(row: LinearLayout, number: Int?) {
            val slot = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
                clipChildren = false
                clipToPadding = false
            }

            if (number != null && number <= maxRowCount) {
                // This invisible TextView is the virtual "88" template.
                // It is laid out at the cell's START edge using the same
                // typeface and text size as the real selector labels.
                val template = TextView(context).apply {
                    text = "88"
                    textSize = binding.title.textSize / resources.displayMetrics.scaledDensity
                    gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                    includeFontPadding = false
                    visibility = View.INVISIBLE
                }
                val selector = createSelector(number)

                slot.addView(
                    template,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        dp(32),
                        android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                    )
                )
                slot.addView(
                    selector,
                    FrameLayout.LayoutParams(
                        dp(32),
                        dp(32),
                        android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                    )
                )

                // Center the fixed 32dp circle on the virtual template's
                // measured "88" bounds. This preserves the circle anchor even
                // when the actual displayed number has a different width.
                template.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    selector.translationX = view.width / 2f - dp(16)
                }
            }
            row.addView(slot)
        }

        fun createRow(
            numbers: IntRange,
            columnCount: Int,
            container: LinearLayout
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(32)
                )
            }
            for (column in 0 until columnCount) {
                val number = numbers.first + column
                addSlot(row, if (number <= numbers.last) number else null)
            }
            container.addView(row)
        }

        // Keep the title in columns 1–2. The first row's up-to-eight
        // selectors remain right-aligned in columns 3–10.
        val firstRowNumbers = compactRange ?: (1..minOf(maxRowCount, 8))
        val firstRowCount = firstRowNumbers.count { it <= maxRowCount }
        val emptyLeadingSlots = 8 - firstRowCount
        val firstRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(32)
            )
        }
        repeat(emptyLeadingSlots) { addSlot(firstRow, null) }
        firstRowNumbers.filter { it <= maxRowCount }.forEach { number ->
            addSlot(firstRow, number)
        }
        firstRowContainer.addView(firstRow)
        if (compactRange == null && maxRowCount >= 9) {
            createRow(9..18, columnCount = 10, container = remainingRowsContainer)
        }
        if (compactRange == null && maxRowCount >= 19) {
            createRow(
                19..28,
                columnCount = 10,
                container = remainingRowsContainer
            )
        }
        if (compactRange == null && maxRowCount >= 29) {
            createRow(29..38, columnCount = 10, container = remainingRowsContainer)
        }
        if (compactRange == null && maxRowCount >= 39) {
            createRow(39..48, columnCount = 10, container = remainingRowsContainer)
        }
        if (compactRange == null && maxRowCount >= 49) {
            createRow(49..58, columnCount = 10, container = remainingRowsContainer)
        }

        updateRowSelectorStyles()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val KEY_ROW_COUNT = "visible_calendar_rows"
        private const val KEY_MAX_ROW_COUNT = "max_calendar_rows"
        private const val KEY_AUTO_HIDE_EMPTY_ROWS = "auto_hide_empty_calendar_rows"
        private const val KEY_COMPACT_SELECTOR_SINGLE_ROW = "calendar_selector_compact_single_row"
        private const val MAX_ROW_COUNT = 58
    }
}
