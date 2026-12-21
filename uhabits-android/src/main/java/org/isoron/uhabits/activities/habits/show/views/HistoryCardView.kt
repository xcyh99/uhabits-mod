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
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardState
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.databinding.ShowHabitHistoryBinding
import java.util.Locale

class HistoryCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    private val binding = ShowHabitHistoryBinding.inflate(LayoutInflater.from(context), this)
    private val preferences = context.getSharedPreferences("history_calendar_rows", Context.MODE_PRIVATE)
    private val calendarViews by lazy {
        listOf(binding.chart, binding.expandedChart, binding.thirdChart)
    }
    private val rowSelectorGroups by lazy {
        listOf(
            listOf(binding.rowCount1a, binding.rowCount2a, binding.rowCount3a),
            listOf(binding.rowCount1b, binding.rowCount2b, binding.rowCount3b),
            listOf(binding.rowCount1c, binding.rowCount2c, binding.rowCount3c)
        )
    }
    private val editRows by lazy {
        listOf(binding.firstEditRow, binding.expandedEditRow, binding.thirdEditRow)
    }
    private val calendars = arrayOfNulls<HistoryChart>(3)
    private var visibleRowCount = preferences.getInt(KEY_ROW_COUNT, 1).coerceIn(1, 3)
    private var syncingOffsets = false
    private var hasAppliedTitleStyle = false
    private var lastState: HistoryCardState? = null
    private var projectColor: Int = Color.GREEN

    init {
        calendarViews.forEachIndexed { index, view ->
            view.onDataOffsetChanged = {
                if (!syncingOffsets) syncCalendarRows(index)
            }
            view.onDataDrawn = { syncCalendarRows(index) }
        }
        rowSelectorGroups.forEach { group ->
            group.forEachIndexed { index, selector ->
                selector.setOnClickListener { setVisibleRowCount(index + 1) }
            }
        }
        setVisibleRowCount(visibleRowCount, persist = false)
    }

    private fun setVisibleRowCount(count: Int, persist: Boolean = true) {
        val scrollView = findScrollView()
        val oldScrollY = scrollView?.scrollY ?: 0
        val cardContentTop = scrollView?.let { contentTopInScroll(it) } ?: 0
        val oldLocalY = oldScrollY - cardContentTop
        val oldVisibleCalendarRow = (0..2).firstOrNull { index ->
            oldLocalY >= calendarViews[index].top &&
                oldLocalY <= editRows[index].bottom
        }

        visibleRowCount = count.coerceIn(1, 3)
        if (persist) preferences.edit().putInt(KEY_ROW_COUNT, visibleRowCount).apply()
        calendarViews.forEachIndexed { index, view ->
            val visible = index < visibleRowCount
            view.visibility = if (visible) View.VISIBLE else View.GONE
            editRows[index].visibility = if (visible) View.VISIBLE else View.GONE
        }
        updateRowSelectorStyles()
        post {
            syncCalendarRows(0)
            val parentScroll = scrollView ?: findScrollView() ?: return@post
            if (oldVisibleCalendarRow != null && oldVisibleCalendarRow >= visibleRowCount) {
                val targetRow = (visibleRowCount - 1).coerceAtLeast(0)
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

    private fun updateRowSelectorStyles() {
        rowSelectorGroups.forEach { group ->
            group.forEachIndexed { index, selector ->
                val selected = index + 1 == visibleRowCount
                selector.setTextColor(if (selected) projectColor else Color.WHITE)
                selector.background = if (selected) {
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(1), projectColor)
                    }
                } else {
                    null
                }
                selector.contentDescription = if (selected) {
                    "${index + 1}行日历，已选中"
                } else {
                    "${index + 1}行日历"
                }
            }
        }
    }

    private fun syncCalendarRows(sourceIndex: Int) {
        val source = calendars.getOrNull(sourceIndex) ?: return
        val visibleColumns = source.visibleColumnCount
        if (visibleColumns <= 0) return
        val baseOffset = (source.dataOffset - sourceIndex * visibleColumns).coerceAtLeast(0)
        syncingOffsets = true
        try {
            for (index in 0 until visibleRowCount) {
                val chart = calendars[index] ?: continue
                val targetOffset = baseOffset + index * visibleColumns
                if (chart.dataOffset != targetOffset) {
                    calendarViews[index].scrollToDataOffset(targetOffset)
                }
            }
        } finally {
            syncingOffsets = false
        }
    }

    fun setState(state: HistoryCardState) {
        if (lastState == state) return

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

        for (index in 0..2) {
            val chart = calendars[index] ?: createCalendar().also {
                calendars[index] = it
                calendarViews[index].view = it
            }
            updateCalendar(chart)
        }
        setVisibleRowCount(visibleRowCount, persist = false)
        post {
            syncCalendarRows(0)
            calendarViews.forEachIndexed { index, view ->
                if (index < visibleRowCount) view.postInvalidate()
            }
        }
        lastState = state
    }

    fun setListener(presenter: HistoryCardPresenter) {
        binding.edit.setOnClickListener {
            presenter.onClickEditButton(calendars[0]?.dataOffset ?: 0)
        }
        binding.expandedEdit.setOnClickListener {
            presenter.onClickEditButton(calendars[1]?.dataOffset ?: 0)
        }
        binding.thirdEdit.setOnClickListener {
            presenter.onClickEditButton(calendars[2]?.dataOffset ?: 0)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val KEY_ROW_COUNT = "visible_calendar_rows"
    }
}
