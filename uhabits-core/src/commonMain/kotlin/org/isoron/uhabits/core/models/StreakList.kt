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

class StreakList {
    private val list = ArrayList<Streak>()
    private val unmarkedList = ArrayList<Streak>()
    private var sourceOriginalEntries: EntryList? = null
    private var currentUnmarkedCacheDate: LocalDate? = null
    private var currentUnmarkedCacheVersion: Long? = null
    private var currentUnmarkedCache: Streak? = null

    @Synchronized
    fun getBest(limit: Int): List<Streak> {
        if (limit <= 0) return emptyList()
        // Keep the longest historical streaks, then display them shortest-first.
        // For equal lengths, older end dates come first and newer ones last.
        return list.sortedWith { s1: Streak, s2: Streak ->
            s2.compareLonger(s1)
        }.take(limit).sortedWith { s1: Streak, s2: Streak ->
            s1.compareLonger(s2)
        }
    }

    /**
     * Returns the unchanged top [limit] best streaks, plus the most recent
     * streak ending today or yesterday when it is not already in that list.
     * The recent streak is an additional display row, not part of the ranking.
     */
    @Synchronized
    fun getBestIncludingRecent(limit: Int): List<Streak> {
        if (limit <= 0) return emptyList()
        val selected = getBest(limit).toMutableList()
        val today = getToday()
        val recent = list
            .filter { it.end == today || it.end == today.minus(1) }
            .maxByOrNull { it.end.daysSince2000 }
        if (recent != null && selected.none {
                it.start == recent.start && it.end == recent.end
            }) {
            selected.add(recent)
        }
        return selected
    }

    /**
     * Returns the top [limit] unmarked intervals, including the current interval
     * when it ranks in the top group. If the current interval falls outside that
     * group, it is appended once as an additional row. Results are ordered
     * shortest first, with the newest interval last when lengths tie.
     */
    @Synchronized
    fun getLongestUnmarked(limit: Int): List<Streak> =
        getLongestUnmarkedIncludingCurrent(limit)

    /**
     * The shared interval list used by the detail page and desktop widgets.
     * The current interval occupies a top-ranked slot when it qualifies; otherwise
     * it is appended without displacing one of the historical top [limit] rows.
     */
    @Synchronized
    fun getLongestUnmarkedIncludingCurrent(limit: Int): List<Streak> {
        if (limit <= 0) return emptyList()
        val today = getToday()
        val current = getCurrentUnmarkedInterval(today)
        val ranked = unmarkedList
            .filterNot { it.start <= today && today <= it.end }
            .toMutableList()
        if (current != null && ranked.none {
                it.start == current.start && it.end == current.end
            }) ranked.add(current)

        val selected = ranked
            .sortedWith { s1: Streak, s2: Streak -> s2.compareLonger(s1) }
            .take(limit)
            .toMutableList()
        if (current != null && selected.none {
                it.start == current.start && it.end == current.end
            }) selected.add(current)
        return selected.sortedWith { s1: Streak, s2: Streak ->
            s1.compareLonger(s2)
        }
    }

    /** Returns the active unmarked interval, or null when today is a manual check-in. */
    @Synchronized
    fun getCurrentUnmarked(): Streak? = getCurrentUnmarkedInterval(getToday())

    /**
     * Returns the active interval length for the "days since last check-in" widget.
     * A manual check-in today means zero elapsed unmarked days; no manual check-in
     * in the habit's history means there is no meaningful value yet.
     */
    @Synchronized
    fun getDaysSinceLastCheckin(): Int? {
        val current = getCurrentUnmarkedInterval(getToday())
        if (current != null) return current.length
        val hasManualCheckIn = sourceOriginalEntries?.getKnown()?.any {
            it.value == Entry.YES_MANUAL
        } ?: false
        return if (hasManualCheckIn) 0 else null
    }

    private fun getCurrentUnmarkedInterval(today: LocalDate): Streak? {
        val sourceVersion = sourceOriginalEntries?.getModificationVersion() ?: -1L
        if (currentUnmarkedCacheDate == today &&
            currentUnmarkedCacheVersion == sourceVersion
        ) return currentUnmarkedCache

        val refreshed = sourceOriginalEntries?.let { entries ->
            val firstCheckIn = entries.getKnown().lastOrNull {
                it.value == Entry.YES_MANUAL
            }?.date
            if (firstCheckIn == null || firstCheckIn.isNewerThan(today)) null
            else {
                var start: LocalDate? = null
                var end: LocalDate? = null
                var count = 0
                for (entry in entries.getByInterval(firstCheckIn, today).asReversed()) {
                    if (entry.value == Entry.YES_MANUAL) {
                        start = null
                        end = null
                        count = 0
                    } else {
                        if (start == null) start = entry.date
                        end = entry.date
                        count++
                    }
                }
                if (count > 0 && start != null && end != null) {
                    Streak(start!!, end!!, count)
                } else null
            }
        } ?: unmarkedList.firstOrNull { it.start <= today && today <= it.end }

        currentUnmarkedCacheDate = today
        currentUnmarkedCacheVersion = sourceVersion
        currentUnmarkedCache = refreshed
        return refreshed
    }

    @Synchronized
    fun recompute(
        computedEntries: EntryList,
        originalEntries: EntryList,
        from: LocalDate,
        to: LocalDate,
        isNumerical: Boolean,
        targetValue: Double,
        targetType: NumericalHabitType,
        includeUnmarkedFromBeginning: Boolean = false
    ) {
        list.clear()
        unmarkedList.clear()
        sourceOriginalEntries = originalEntries
        currentUnmarkedCacheDate = null
        currentUnmarkedCacheVersion = null
        currentUnmarkedCache = null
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

        // Only real manual YES entries represent the behavior event. The blank
        // period before the first such event is excluded entirely.
        val knownOriginalEntries = originalEntries.getKnown()
        val firstCheckIn = if (includeUnmarkedFromBeginning) {
            // A reversed history has a meaningful start even when every original
            // day becomes uncompleted. Include that leading unmarked interval.
            knownOriginalEntries.lastOrNull()?.date
        } else {
            knownOriginalEntries.lastOrNull { it.value == Entry.YES_MANUAL }?.date
        } ?: run {
            currentUnmarkedCacheDate = today
            currentUnmarkedCache = null
            return
        }

        // Every date without a real manual check-in counts, including UNKNOWN,
        // explicit NO, SKIP, and any non-manual internal entry state.
        var intervalStart: LocalDate? = null
        var intervalEnd: LocalDate? = null
        var intervalCount = 0
        fun finishInterval() {
            if (intervalCount > 0 && intervalStart != null && intervalEnd != null) {
                unmarkedList.add(Streak(intervalStart!!, intervalEnd!!, intervalCount))
            }
            intervalStart = null
            intervalEnd = null
            intervalCount = 0
        }

        // EntryList returns newest-first; process chronologically so Streak.start is
        // the older date and Streak.end is the newer date, as chart rendering expects.
        for (entry in originalEntries.getByInterval(firstCheckIn, today).asReversed()) {
            if (entry.date.isNewerThan(today)) continue
            when (originalEntries.get(entry.date).value) {
                Entry.YES_MANUAL -> finishInterval()
                else -> {
                    if (intervalStart == null) intervalStart = entry.date
                    intervalEnd = entry.date
                    intervalCount++
                }
            }
        }
        finishInterval()
    }
}
