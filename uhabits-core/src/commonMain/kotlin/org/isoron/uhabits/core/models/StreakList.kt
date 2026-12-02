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
package org.isoron.uhabits.core.models

import org.isoron.platform.Synchronized
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import kotlin.math.min

class StreakList {
    private val list = ArrayList<Streak>()
    private val unmarkedList = ArrayList<Streak>()

    @Synchronized
    fun getBest(limit: Int): List<Streak> {
        list.sortWith { s1: Streak, s2: Streak -> s2.compareLonger(s1) }
        return list.subList(0, min(list.size, limit)).apply {
            sortWith { s1: Streak, s2: Streak -> s2.compareNewer(s1) }
        }.toList()
    }

    @Synchronized
    fun getLongestUnmarked(limit: Int): List<Streak> {
        unmarkedList.sortWith { s1: Streak, s2: Streak -> s2.compareLonger(s1) }
        return unmarkedList.subList(0, min(unmarkedList.size, limit)).apply {
            sortWith { s1: Streak, s2: Streak -> s2.compareNewer(s1) }
        }.toList()
    }

    @Synchronized
    fun recompute(
        computedEntries: EntryList,
        originalEntries: EntryList,
        from: LocalDate,
        to: LocalDate,
        isNumerical: Boolean,
        targetValue: Double,
        targetType: NumericalHabitType
    ) {
        list.clear()
        unmarkedList.clear()
        val today = getToday()
        val dates = computedEntries
            .getByInterval(from, to)
            .filter {
                !it.date.isNewerThan(today) && it.completed
            }
            .map { it.date }
            .toTypedArray()

        var begin: LocalDate? = null
        var end: LocalDate? = null
        if (dates.isNotEmpty()) {
            begin = dates[0]
            end = dates[0]
            for (i in 1 until dates.size) {
                val current = dates[i]
                if (current == begin!!.minus(1)) {
                    begin = current
                } else {
                    list.add(Streak(begin!!, end!!))
                    begin = current
                    end = current
                }
            }
            list.add(Streak(begin!!, end!!))
        }

        // Ignore the blank period before the habit's first actual check-in.
        // Only UNKNOWN entries after that point represent days with no check-in.
        val firstCheckIn = originalEntries.getKnown()
            .lastOrNull { it.value != Entry.UNKNOWN }
            ?.date ?: return
        val unmarkedDates = computedEntries
            .getByInterval(firstCheckIn, today)
            .filter { it.value == Entry.UNKNOWN && !it.completed }
            .map { it.date }
        if (unmarkedDates.isEmpty()) return

        var unmarkedBegin = unmarkedDates[0]
        var unmarkedEnd = unmarkedDates[0]
        for (i in 1 until unmarkedDates.size) {
            val current = unmarkedDates[i]
            if (current == unmarkedBegin.minus(1)) {
                unmarkedBegin = current
            } else {
                unmarkedList.add(Streak(unmarkedBegin, unmarkedEnd))
                unmarkedBegin = current
                unmarkedEnd = current
            }
        }
        unmarkedList.add(Streak(unmarkedBegin, unmarkedEnd))
    }
}
