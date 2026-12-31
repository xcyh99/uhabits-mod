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

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class StreakListTest : BaseUnitTest() {
    private lateinit var habit: Habit
    private lateinit var streaks: StreakList
    private lateinit var today: LocalDate

    @BeforeTest
    override fun setUp() {
        super.setUp()
        habit = fixtures.createLongHabit()
        habit.frequency = Frequency.DAILY
        habit.recompute()
        streaks = habit.streaks
        today = getToday()
    }

    @Test
    fun testGetBest() {
        var best = streaks.getBest(4)
        assertEquals(4, best.size)
        assertEquals(3, best[0].length)
        assertEquals(4, best[1].length)
        assertEquals(5, best[2].length)
        assertEquals(6, best[3].length)
        best = streaks.getBest(2)
        assertEquals(2, best.size)
        assertEquals(5, best[0].length)
        assertEquals(6, best[1].length)
    }

    @Test
    fun testGetBestIncludingRecent_addsRecentStreakAfterTopRankedRows() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        // A longer historical streak remains the only ranked result.
        for (offset in 3..7) {
            habit.originalEntries.add(Entry(today.minus(offset), Entry.YES_MANUAL))
        }
        habit.recompute()

        val ranked = streaks.getBest(1)
        val displayed = streaks.getBestIncludingRecent(1)

        assertEquals(1, ranked.size)
        assertEquals(5, ranked.single().length)
        assertEquals(2, displayed.size)
        assertEquals(ranked.single(), displayed.first())
        assertEquals(today, displayed.last().end)
        assertEquals(1, displayed.last().length)
    }

    @Test
    fun testGetBestIncludingRecent_doesNotDuplicateRecentStreakAlreadyInTopRows() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(1), Entry.YES_MANUAL))
        habit.recompute()

        val displayed = streaks.getBestIncludingRecent(10)

        assertEquals(1, displayed.size)
        assertEquals(today, displayed.single().end)
        assertEquals(2, displayed.single().length)
    }

    @Test
    fun testGetBest_withUnknowns() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(5), Entry.NO))
        habit.recompute()
        val best = streaks.getBest(5)
        assertEquals(1, best.size)
        assertEquals(1, best[0].length)
    }

    @Test
    fun testGetBest_skipDoesNotBreakNumericalAtLeastStreak() {
        habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        with(habit.originalEntries) {
            add(Entry(today, 2000))
            add(Entry(today.minus(1), Entry.SKIP))
            add(Entry(today.minus(2), 2000))
        }
        habit.recompute()
        val best = habit.streaks.getBest(10)
        assertEquals(1, best.size)
        assertEquals(3, best[0].length)
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_keepsCurrentEvenWhenNotInTopTen() {
        habit.originalEntries.clear()
        // The current unmarked interval is only two days long.
        habit.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        // Create eleven older unmarked intervals, each longer than the current one.
        var newerCheckIn = today.minus(2)
        for (length in 3..13) {
            val olderCheckIn = newerCheckIn.minus(length + 1)
            habit.originalEntries.add(Entry(olderCheckIn, Entry.YES_MANUAL))
            newerCheckIn = olderCheckIn
        }
        habit.recompute()

        val longest = streaks.getLongestUnmarkedIncludingCurrent(10)
        assertEquals(11, longest.size)
        assertEquals(2, longest.first().length)
        assertEquals(13, longest.last().length)
        assertEquals(true, longest.any { it.start <= today && today <= it.end })
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_doesNotAppendCurrentWhenAlreadyTopRanked() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(1), Entry.YES_MANUAL))
        habit.recompute()

        val displayed = streaks.getLongestUnmarkedIncludingCurrent(10)

        assertEquals(1, displayed.size)
        assertEquals(today, displayed.single().end)
        assertEquals(1, displayed.single().length)
    }

    @Test
    fun testGetDaysSinceLastCheckinUsesSameCurrentInterval() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(3), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(2), Entry.NO))
        habit.originalEntries.add(Entry(today.minus(1), Entry.SKIP))
        habit.recompute()

        assertEquals(3, streaks.getCurrentUnmarked()?.length)
        assertEquals(streaks.getCurrentUnmarked()?.length, streaks.getDaysSinceLastCheckin())
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_includesTodayForHabitsWithDifferentHistories() {
        val secondHabit = fixtures.createLongHabit()
        secondHabit.frequency = Frequency.DAILY
        secondHabit.originalEntries.clear()
        secondHabit.originalEntries.add(Entry(today.minus(10), Entry.YES_MANUAL))
        secondHabit.recompute()

        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(1), Entry.YES_MANUAL))
        habit.recompute()

        val firstCurrent = habit.streaks.getLongestUnmarkedIncludingCurrent(10).single()
        val secondCurrent = secondHabit.streaks.getLongestUnmarkedIncludingCurrent(10).single()

        assertEquals(today, firstCurrent.end)
        assertEquals(today, secondCurrent.end)
        assertEquals(1, firstCurrent.length)
        assertEquals(10, secondCurrent.length)
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_extendsThroughTodayWhenNoEntryExists() {
        habit.originalEntries.clear()
        // The last manual check-in was two days ago. Neither yesterday nor today
        // has a stored entry, so both dates must be represented as UNKNOWN.
        habit.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        habit.recompute()

        val longest = streaks.getLongestUnmarkedIncludingCurrent(10)
        assertEquals(1, longest.size)
        assertEquals(2, longest[0].length)
        assertEquals(today.minus(1), longest[0].start)
        assertEquals(today, longest[0].end)
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_readsTodayFromLiveEntriesWithoutRecompute() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        habit.recompute()
        // Add a newer manual check-in without rebuilding the cached streak list.
        habit.originalEntries.add(Entry(today.minus(1), Entry.YES_MANUAL))

        // The live interval must replace the stale cached interval and include today.
        val longest = streaks.getLongestUnmarkedIncludingCurrent(10)
        assertEquals(1, longest.size)
        assertEquals(1, longest[0].length)
        assertEquals(today, longest[0].start)
        assertEquals(today, longest[0].end)
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_invalidatesCacheAfterEntryChangesOnSameDay() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        habit.recompute()

        // First read caches the two-day current interval (yesterday + today).
        val before = streaks.getLongestUnmarkedIncludingCurrent(10)
        assertEquals(2, before.single().length)

        // A later check-in on the same day changes the current interval.
        habit.originalEntries.add(Entry(today.minus(1), Entry.YES_MANUAL))
        val after = streaks.getLongestUnmarkedIncludingCurrent(10)
        assertEquals(1, after.single().length)
        assertEquals(today, after.single().start)
        assertEquals(today, after.single().end)
    }

    @Test
    fun testGetLongestUnmarkedIncludingCurrent_ordersShortestFirstAndNewestTieLast() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(8), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(5), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        habit.recompute()

        val ordered = streaks.getLongestUnmarkedIncludingCurrent(10)
        assertEquals(listOf(today.minus(6), today.minus(3), today), ordered.map { it.end })
        assertEquals(listOf(2, 2, 2), ordered.map { it.length })
    }

    @Test
    fun testGetLongestUnmarked_betweenCheckins() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(5), Entry.YES_MANUAL))
        habit.recompute()

        val longest = streaks.getLongestUnmarked(10)
        assertEquals(1, longest.size)
        assertEquals(4, longest[0].length)
        assertEquals(today.minus(4), longest[0].start)
        assertEquals(today.minus(1), longest[0].end)
    }

    @Test
    fun testGetLongestUnmarked_excludesDaysBeforeFirstCheckin() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today.minus(5), Entry.YES_MANUAL))
        habit.recompute()

        val longest = streaks.getLongestUnmarked(10)
        assertEquals(1, longest.size)
        assertEquals(5, longest[0].length)
        assertEquals(today.minus(4), longest[0].start)
        assertEquals(today, longest[0].end)
    }

    @Test
    fun testGetLongestUnmarked_countsUnknownSkipAndNoTogether() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(1), Entry.UNKNOWN))
        habit.originalEntries.add(Entry(today.minus(2), Entry.SKIP))
        habit.originalEntries.add(Entry(today.minus(3), Entry.NO))
        habit.originalEntries.add(Entry(today.minus(4), Entry.UNKNOWN))
        habit.originalEntries.add(Entry(today.minus(5), Entry.YES_MANUAL))
        habit.recompute()

        val longest = streaks.getLongestUnmarked(10)
        assertEquals(1, longest.size)
        assertEquals(4, longest[0].length)
        assertEquals(today.minus(4), longest[0].start)
        assertEquals(today.minus(1), longest[0].end)
    }

    @Test
    fun testGetLongestUnmarked_countsSkipAfterFirstCheckin() {
        habit.originalEntries.clear()
        habit.originalEntries.add(Entry(today, Entry.SKIP))
        habit.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        habit.recompute()

        val longest = streaks.getLongestUnmarked(10)
        assertEquals(1, longest.size)
        assertEquals(2, longest[0].length)
        assertEquals(today.minus(1), longest[0].start)
    }
}
