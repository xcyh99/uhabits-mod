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

    @Synchronized
    fun getLongestUnmarked(limit: Int): List<Streak> {
        unmarkedList.sortWith { s1: Streak, s2: Streak -> s2.compareLonger(s1) }
        return unmarkedList.subList(0, min(unmarkedList.size, limit)).apply {
            sortWith { s1: Streak, s2: Streak -> s2.compareNewer(s1) }
        }.toList()
    }

    /**
     * Returns the ten longest historical unmarked intervals plus the interval
     * that is still in progress today. The current interval is an additional row,
     * not a replacement for the tenth historical interval. Results are ordered
     * shortest first; ties are ordered by the oldest end date first.
     */
    @Synchronized
    fun getLongestUnmarkedIncludingCurrent(limit: Int): List<Streak> {
        if (limit <= 0) return emptyList()
        val today = getToday()
        // The cached list may still contain an interval that was current when
        // recompute() ran. Exclude any interval reaching today: the live interval
        // below is authoritative and must not be shown alongside that stale copy.
        val sorted = unmarkedList
            .filterNot { it.start <= today && today <= it.end }
            .sortedWith { s1: Streak, s2: Streak -> s2.compareLonger(s1) }
        val selected = sorted.take(limit).toMutableList()
        // Rebuild the in-progress interval from the live original entries at read
        // time. This makes today's UNKNOWN day visible even if the cached streak list
        // was computed before the logical date rolled over or before a page refresh.
        val sourceVersion = sourceOriginalEntries?.getModificationVersion() ?: -1L
        val current = if (currentUnmarkedCacheDate == today &&
            currentUnmarkedCacheVersion == sourceVersion
        ) {
            currentUnmarkedCache
        } else {
            val refreshed = sourceOriginalEntries?.let { entries ->
                // getKnown() is newest-first. Use the latest manual check-in as
                // the boundary, then walk backward from today. This makes the
                // active interval's right edge explicit for every habit and
                // avoids depending on interval-list ordering/densification.
                val latestCheckIn = entries.getKnown().firstOrNull {
                    it.value == Entry.YES_MANUAL
                }?.date
                if (latestCheckIn == null || latestCheckIn.isNewerThan(today)) {
                    null
                } else {
                    var start: LocalDate? = null
                    var end: LocalDate? = null
                    var count = 0
                    var date = today
                    while (date.isNewerThan(latestCheckIn)) {
                        when (entries.get(date).value) {
                            Entry.YES_MANUAL -> break
                            Entry.UNKNOWN -> {
                                if (end == null) end = date
                                start = date
                                count++
                            }
                        }
                        date = date.minus(1)
                    }
                    if (count > 0 && start != null && end != null) {
                        Streak(start, end, count)
                    } else null
                }
            } ?: unmarkedList.firstOrNull { it.start <= today && today <= it.end }
            currentUnmarkedCacheDate = today
            currentUnmarkedCacheVersion = sourceVersion
            currentUnmarkedCache = refreshed
            refreshed
        }
        if (current != null && selected.none {
                it.start == current.start && it.end == current.end
            }) {
            // Keep all top historical rows, then add the active row as an extra.
            selected.add(current)
        }
        // Shortest intervals come first; compareLonger also orders equal lengths
        // by end date, so the oldest tied interval comes first and the newest last.
        return selected.sortedWith { s1: Streak, s2: Streak ->
            s1.compareLonger(s2)
        }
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
        val firstCheckIn = originalEntries.getKnown()
            .lastOrNull { it.value == Entry.YES_MANUAL }
            ?.date ?: run {
                currentUnmarkedCacheDate = today
                currentUnmarkedCache = null
                return
            }

        // UNKNOWN days count. SKIP and explicit NO days are neutral: they do not
        // count, but they also do not split the interval. A later YES_MANUAL ends it.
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
                else -> if (entry.value == Entry.UNKNOWN) {
                    if (intervalStart == null) intervalStart = entry.date
                    intervalEnd = entry.date
                    intervalCount++
                }
            }
        }
        finishInterval()
    }
}
