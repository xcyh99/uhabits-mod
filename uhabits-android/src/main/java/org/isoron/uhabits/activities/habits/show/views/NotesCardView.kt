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
import android.view.MotionEvent
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.R
import org.isoron.uhabits.core.ui.screens.habits.show.views.NotesCardState
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryNote
import org.isoron.uhabits.databinding.ShowHabitNotesBinding

class NotesCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private var lastState: NotesCardState? = null
    private var hasAppliedTitleStyle = false
    private var onDescriptionClickListener: (() -> Unit)? = null
    private var onHistoryNoteClickListener: ((HistoryNote) -> Unit)? = null

    fun setEditListeners(
        onDescriptionClick: () -> Unit,
        onHistoryNoteClick: (HistoryNote) -> Unit
    ) {
        onDescriptionClickListener = onDescriptionClick
        onHistoryNoteClickListener = onHistoryNoteClick
        binding.habitNotes.setOnClickListener { onDescriptionClickListener?.invoke() }
        binding.habitNotes.isClickable = true
        binding.habitNotes.isFocusable = true
    }

    private val binding = ShowHabitNotesBinding.inflate(LayoutInflater.from(context), this)
    fun setState(state: NotesCardState) {
        val previous = lastState
        if (previous == state) return

        val hasDescription = state.description.isNotBlank()
        val hasHistoryNotes = state.historyNotes.isNotEmpty()
        val nextVisibility = if (hasDescription || hasHistoryNotes) VISIBLE else GONE
        if (visibility != nextVisibility) visibility = nextVisibility

        val nextDescriptionVisibility = if (hasDescription) VISIBLE else GONE
        if (binding.descriptionTitle.visibility != nextDescriptionVisibility) {
            binding.descriptionTitle.visibility = nextDescriptionVisibility
        }
        if (binding.habitNotes.visibility != nextDescriptionVisibility) {
            binding.habitNotes.visibility = nextDescriptionVisibility
        }
        if (previous == null || previous.description != state.description) {
            if (binding.habitNotes.text.toString() != state.description) {
                binding.habitNotes.text = state.description
            }
        }

        val titleColor = state.theme.color(state.color).toInt()
        if (previous == null || previous.color != state.color || previous.theme != state.theme) {
            if (!hasAppliedTitleStyle) {
                binding.descriptionTitle.setTextColor(titleColor)
                applySectionTitleStyle(binding.descriptionTitle, titleColor)
                binding.historyNotesTitle.setTextColor(titleColor)
                applySectionTitleStyle(binding.historyNotesTitle, titleColor)
                hasAppliedTitleStyle = true
            } else {
                if (binding.descriptionTitle.currentTextColor != titleColor) {
                    binding.descriptionTitle.setTextColor(titleColor)
                    applyColorTextOutline(binding.descriptionTitle, titleColor)
                }
                if (binding.historyNotesTitle.currentTextColor != titleColor) {
                    binding.historyNotesTitle.setTextColor(titleColor)
                    applyColorTextOutline(binding.historyNotesTitle, titleColor)
                }
            }
        }

        val historyTitleVisibility = if (hasHistoryNotes) VISIBLE else GONE
        if (binding.historyNotesTitle.visibility != historyTitleVisibility) {
            binding.historyNotesTitle.visibility = historyTitleVisibility
        }
        if (binding.historyNotesTitle.text.toString() != context.getString(R.string.history_notes)) {
            binding.historyNotesTitle.text = context.getString(R.string.history_notes)
        }

        val historyScrollVisibility = if (hasHistoryNotes) VISIBLE else GONE
        if (binding.historyNotesScroll.visibility != historyScrollVisibility) {
            binding.historyNotesScroll.visibility = historyScrollVisibility
        }
        binding.historyNotesScroll.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                    view.parent.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        if (previous == null || previous.historyNotes != state.historyNotes) {
            binding.historyNotesList.removeAllViews()
            state.historyNotes.forEach { note ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    setPadding(0, dp(1), 0, dp(1))
                    setOnClickListener {
                        onHistoryNoteClickListener?.invoke(note)
                    }
                }
                val dateView = TextView(context).apply {
                    text = formatHistoryDate(note.date)
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(binding.habitNotes.currentTextColor)
                    maxLines = 1
                }
                val noteView = TextView(context).apply {
                    text = note.text
                    textSize = 12f
                    setTextColor(binding.habitNotes.currentTextColor)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.START
                    setPadding(dp(6), 0, 0, 0)
                }
                row.addView(dateView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                row.addView(noteView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                binding.historyNotesList.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(18)))
            }
        }
        val nextHeight = minOf(state.historyNotes.size * dp(18), dp(90))
        if (binding.historyNotesScroll.layoutParams.height != nextHeight) {
            binding.historyNotesScroll.layoutParams = binding.historyNotesScroll.layoutParams.apply {
                height = nextHeight
            }
        }
        if (previous == null || previous.historyNotes != state.historyNotes ||
            previous.description != state.description
        ) {
            requestLayout()
            invalidate()
        } else if (previous.color != state.color || previous.theme != state.theme) {
            invalidate()
        }
        lastState = state
    }

    private fun formatHistoryDate(date: String): String =
        date.removePrefix("LocalDate(").removeSuffix(")")

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
