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
package org.isoron.uhabits.core.preferences

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.io.format
import org.isoron.uhabits.core.AppScope

@AppScope
@Inject
open class WidgetPreferences(private val storage: Preferences.Storage) {
    open fun addWidget(widgetId: Int, habitIds: LongArray) {
        storage.putLongArray(getHabitIdKey(widgetId), habitIds)
    }

    open fun getHabitIdsFromWidgetId(widgetId: Int): LongArray {
        val habitIdKey = getHabitIdKey(widgetId)
        return try {
            storage.getLongArray(habitIdKey, longArrayOf())
        } catch (e: ClassCastException) {
            // Up to Loop 1.7.11, this preference was not an array, but a single
            // long. Trying to read the old preference causes a cast exception.
            when (val habitId = storage.getLong(habitIdKey, -1)) {
                -1L -> longArrayOf()
                else -> longArrayOf(habitId)
            }
        }
    }

    open fun setWidgetDisplayMode(widgetId: Int, mode: Int) {
        storage.putLong(getDisplayModeKey(widgetId), mode.toLong())
    }

    open fun getWidgetDisplayMode(widgetId: Int): Int {
        return storage.getLong(getDisplayModeKey(widgetId), 0L).toInt()
    }

    open fun getWidgetPagerShowArrows(widgetId: Int): Boolean =
        storage.getLong(getPagerArrowsKey(widgetId), 1L) != 0L

    open fun setWidgetPagerShowArrows(widgetId: Int, show: Boolean) {
        storage.putLong(getPagerArrowsKey(widgetId), if (show) 1L else 0L)
    }

    open fun getWidgetPagerNavigationOverlay(widgetId: Int): Boolean =
        storage.getLong(getPagerNavigationKey(widgetId), 1L) != 0L

    open fun setWidgetPagerNavigationOverlay(widgetId: Int, overlay: Boolean) {
        storage.putLong(getPagerNavigationKey(widgetId), if (overlay) 1L else 0L)
    }

    open fun getWidgetPagerPage(widgetId: Int): Int =
        storage.getLong(getPagerPageKey(widgetId), 0L).toInt()

    open fun setWidgetPagerPage(widgetId: Int, page: Int) {
        storage.putLong(getPagerPageKey(widgetId), page.coerceAtLeast(0).toLong())
    }

    open fun removeWidget(id: Int) {
        storage.remove(getHabitIdKey(id))
        storage.remove(getDisplayModeKey(id))
        storage.remove(getPagerArrowsKey(id))
        storage.remove(getPagerNavigationKey(id))
        storage.remove(getPagerPageKey(id))
    }

    open fun getSnoozeTime(id: Long): Long {
        return storage.getLong(getSnoozeKey(id), 0)
    }

    private fun getHabitIdKey(id: Int): String {
        return format("widget-%06d-habit", id)
    }

    private fun getDisplayModeKey(id: Int): String {
        return format("widget-%06d-display-mode", id)
    }

    private fun getPagerArrowsKey(id: Int): String = format("widget-%06d-pager-arrows", id)

    private fun getPagerNavigationKey(id: Int): String = format("widget-%06d-pager-navigation", id)

    private fun getPagerPageKey(id: Int): String = format("widget-%06d-pager-page", id)

    private fun getSnoozeKey(id: Long): String {
        return format("snooze-%06d", id.toInt())
    }

    open fun removeSnoozeTime(id: Long) {
        storage.putLong(getSnoozeKey(id), 0)
    }

    open fun setSnoozeTime(id: Long, time: Long) {
        storage.putLong(getSnoozeKey(id), time)
    }
}
