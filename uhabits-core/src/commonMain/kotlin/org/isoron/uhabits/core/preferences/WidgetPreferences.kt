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

    open fun getUnmarkedCardBackgroundColor(widgetId: Int): Int? {
        val value = storage.getLong(getUnmarkedCardColorKey(widgetId), Long.MIN_VALUE)
        return if (value == Long.MIN_VALUE) null else value.toInt()
    }

    open fun setUnmarkedCardBackgroundColor(widgetId: Int, color: Int?) {
        val key = getUnmarkedCardColorKey(widgetId)
        if (color == null) storage.remove(key) else storage.putLong(key, color.toLong())
    }

    open fun getUnmarkedCardBackgroundAlpha(widgetId: Int): Int =
        storage.getLong(getUnmarkedCardAlphaKey(widgetId), 255L).toInt().coerceIn(0, 255)

    open fun setUnmarkedCardBackgroundAlpha(widgetId: Int, alpha: Int) {
        storage.putLong(getUnmarkedCardAlphaKey(widgetId), alpha.coerceIn(0, 255).toLong())
    }

    open fun getHistoryCardBackgroundColor(widgetId: Int): Int? {
        val value = storage.getLong(getHistoryCardColorKey(widgetId), Long.MIN_VALUE)
        return if (value == Long.MIN_VALUE) null else value.toInt()
    }

    open fun setHistoryCardBackgroundColor(widgetId: Int, color: Int?) {
        val key = getHistoryCardColorKey(widgetId)
        if (color == null) storage.remove(key) else storage.putLong(key, color.toLong())
    }

    open fun getHistoryCardBackgroundAlpha(widgetId: Int): Int =
        storage.getLong(getHistoryCardAlphaKey(widgetId), 255L).toInt().coerceIn(0, 255)

    open fun setHistoryCardBackgroundAlpha(widgetId: Int, alpha: Int) {
        storage.putLong(getHistoryCardAlphaKey(widgetId), alpha.coerceIn(0, 255).toLong())
    }

    open fun removeWidget(id: Int) {
        storage.remove(getHabitIdKey(id))
        storage.remove(getDisplayModeKey(id))
        storage.remove(getUnmarkedCardColorKey(id))
        storage.remove(getUnmarkedCardAlphaKey(id))
        storage.remove(getHistoryCardColorKey(id))
        storage.remove(getHistoryCardAlphaKey(id))
    }

    /** Global settings used only by HISTORY widgets in STACK display mode. */
    open fun getHistoryStackMarkerPositionDp(): Float =
        (storage.getLong("history-stack-marker-position-tenths-dp", 60L).toInt().coerceIn(0, 300)) / 10f

    open fun setHistoryStackMarkerPositionDp(value: Float) {
        val tenths = (value.coerceIn(0f, 30f) * 10f).let { kotlin.math.round(it).toInt() }
        storage.putLong("history-stack-marker-position-tenths-dp", tenths.toLong())
    }

    /** 0 = habit/project color, 1 = rendered history-card title color. */
    open fun getHistoryStackMarkerColorSource(): Int =
        storage.getLong("history-stack-marker-color-source", 0L).toInt().coerceIn(0, 1)

    open fun setHistoryStackMarkerColorSource(value: Int) {
        storage.putLong("history-stack-marker-color-source", value.coerceIn(0, 1).toLong())
    }

    /** 0 = project color, 1 = card title color; title preserves the original marker appearance. */
    open fun getCheckmarkStackUnmarkedMarkerColorSource(): Int =
        storage.getLong("checkmark-stack-unmarked-marker-color-source", 1L).toInt().coerceIn(0, 1)
    open fun setCheckmarkStackUnmarkedMarkerColorSource(value: Int) {
        storage.putLong("checkmark-stack-unmarked-marker-color-source", value.coerceIn(0, 1).toLong())
    }
    open fun getCheckmarkStackCompletedMarkerColorSource(): Int =
        storage.getLong("checkmark-stack-completed-marker-color-source", 1L).toInt().coerceIn(0, 1)
    open fun setCheckmarkStackCompletedMarkerColorSource(value: Int) {
        storage.putLong("checkmark-stack-completed-marker-color-source", value.coerceIn(0, 1).toLong())
    }
    open fun getCheckmarkStackMarkerPositionDp(): Float =
        (storage.getLong("checkmark-stack-marker-position-tenths-dp", 50L).toInt().coerceIn(0, 300)) / 10f
    open fun setCheckmarkStackMarkerPositionDp(value: Float) {
        val tenths = (value.coerceIn(0f, 30f) * 10f).let { kotlin.math.round(it).toInt() }
        storage.putLong("checkmark-stack-marker-position-tenths-dp", tenths.toLong())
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

    private fun getUnmarkedCardColorKey(id: Int): String = format("widget-%06d-unmarked-bg-color", id)

    private fun getUnmarkedCardAlphaKey(id: Int): String = format("widget-%06d-unmarked-bg-alpha", id)

    private fun getHistoryCardColorKey(id: Int): String = format("widget-%06d-history-bg-color", id)

    private fun getHistoryCardAlphaKey(id: Int): String = format("widget-%06d-history-bg-alpha", id)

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
