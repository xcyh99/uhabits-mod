/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.content.Context
import android.view.View
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.views.WidgetTheme
import org.isoron.uhabits.widgets.views.CheckmarkWidgetView

open class CheckmarkWidget(
    context: Context,
    widgetId: Int,
    protected val habit: Habit,
    stacked: Boolean = false,
    private val fillAvailableBounds: Boolean = stacked,
    private val maximizeIcon: Boolean = false,
    private val useUnmarkedBackgroundStyle: Boolean = false
) : BaseWidget(context, widgetId, stacked) {

    override val defaultHeight: Int = 125
    override val defaultWidth: Int = 125

    override fun getOnClickPendingIntent(context: Context): PendingIntent? {
        return if (habit.isNumerical) {
            pendingIntentFactory.showNumberPicker(habit, getToday())
        } else {
            pendingIntentFactory.toggleCheckmark(habit, null)
        }
    }

    override fun refreshData(widgetView: View) {
        // Capture BaseWidget.id before entering the View.apply scope. Inside that
        // scope, an unqualified "id" resolves to View.id (normally -1), not the
        // AppWidget ID supplied by StackRemoteViewsFactory.
        val comboWidgetId = id
        (widgetView as CheckmarkWidgetView).apply {
            val today = getToday()
            setBackgroundAlpha(preferedBackgroundAlpha)
            val widgetPreferences = (context.applicationContext as org.isoron.uhabits.HabitsApplication)
                .component.widgetPreferences
            setUnmarkedBackgroundStyle(
                if (useUnmarkedBackgroundStyle) widgetPreferences.getUnmarkedCardBackgroundColor(comboWidgetId) else null,
                if (useUnmarkedBackgroundStyle) widgetPreferences.getUnmarkedCardBackgroundAlpha(comboWidgetId) else preferedBackgroundAlpha
            )
            activeColor = WidgetTheme().color(habit.color).toInt()
            name = habit.name
            // Notes are user-authored data; read the original entry so they remain
            // visible even when the computed entry is regenerated for completion.
            notes = habit.originalEntries.get(today).notes
            entryValue = habit.computedEntries.get(today).value
            if (habit.isNumerical) {
                isNumerical = true
                entryState = getNumericalEntryState()
            } else {
                entryState = habit.computedEntries.get(today).value
            }
            percentage = habit.scores[today].value.toFloat()
            if (useUnmarkedBackgroundStyle) {
                ComboWidgetTrace.log(context, "UnmarkedStyle WIDGET_DATA widgetId=$comboWidgetId habitId=${habit.id} state=$entryState color=${widgetPreferences.getUnmarkedCardBackgroundColor(comboWidgetId)?.let { String.format(\"#%08X\", it) } ?: \"default\"} alpha=${widgetPreferences.getUnmarkedCardBackgroundAlpha(comboWidgetId)}")
            }
            refresh()
        }
    }

    override fun buildView(): View {
        return CheckmarkWidgetView(context, fillAvailableBounds, maximizeIcon)
    }

    private fun getNumericalEntryState(): Int {
        return if (habit.isCompletedToday()) {
            Entry.YES_MANUAL
        } else {
            Entry.NO
        }
    }
}
