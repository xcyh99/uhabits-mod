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

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HabitTest : BaseUnitTest() {

    @BeforeTest
    override fun setUp() {
        super.setUp()
    }

    @Test
    fun testUuidGeneration() {
        val uuid1 = modelFactory.buildHabit().uuid!!
        val uuid2 = modelFactory.buildHabit().uuid!!
        assertNotEquals(uuid1, uuid2)
    }

    @Test
    fun test_copyAttributes() {
        val model = modelFactory.buildHabit()
        model.isArchived = true
        model.color = PaletteColor(0)
        model.frequency = Frequency(10, 20)
        model.reminder = Reminder(8, 30, WeekdayList(1))
        val habit = modelFactory.buildHabit()
        habit.copyFrom(model)
        assertEquals(habit.isArchived, model.isArchived)
        assertEquals(model.isArchived, habit.isArchived)
        assertEquals(model.color, habit.color)
        assertEquals(model.frequency, habit.frequency)
        assertEquals(model.reminder, habit.reminder)
    }

    @Test
    fun test_hasReminder() {
        val h = modelFactory.buildHabit()
        assertEquals(false, h.hasReminder())
        h.reminder = Reminder(8, 30, WeekdayList.EVERY_DAY)
        assertEquals(true, h.hasReminder())
    }

    @Test
    fun test_isCompleted() {
        val h = modelFactory.buildHabit()
        assertFalse(h.isCompletedToday())
        h.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL))
        h.recompute()
        assertTrue(h.isCompletedToday())
    }

    @Test
    fun test_isEntered() {
        val h = modelFactory.buildHabit()
        assertFalse(h.isEnteredToday())
        h.originalEntries.add(Entry(getToday(), Entry.NO))
        h.recompute()
        assertTrue(h.isEnteredToday())
    }

    @Test
    fun test_isCompleted_numerical() {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetType = NumericalHabitType.AT_LEAST
        h.targetValue = 100.0
        assertFalse(h.isCompletedToday())
        h.originalEntries.add(Entry(getToday(), 200000))
        h.recompute()
        assertTrue(h.isCompletedToday())
        h.originalEntries.add(Entry(getToday(), 100000))
        h.recompute()
        assertTrue(h.isCompletedToday())
        h.originalEntries.add(Entry(getToday(), 50000))
        h.recompute()
        assertFalse(h.isCompletedToday())
        h.targetType = NumericalHabitType.AT_MOST
        h.originalEntries.add(Entry(getToday(), 200000))
        h.recompute()
        assertFalse(h.isCompletedToday())
        h.originalEntries.add(Entry(getToday(), 100000))
        h.recompute()
        assertTrue(h.isCompletedToday())
        h.originalEntries.add(Entry(getToday(), 50000))
        h.recompute()
        assertTrue(h.isCompletedToday())
    }

    @Test
    fun test_reverseHabitFactory_isolatedAndPreservesSpecialStates() {
        val source = modelFactory.buildHabit()
        val today = getToday()
        // The first manual check-in defines the beginning of reverse history.
        source.originalEntries.add(Entry(today.minus(3), Entry.YES_MANUAL, "first"))
        source.originalEntries.add(Entry(today, Entry.YES_MANUAL, "checked"))
        source.originalEntries.add(Entry(today.minus(1), Entry.NO, "missed"))
        source.originalEntries.add(Entry(today.minus(2), Entry.SKIP, "skipped"))
        source.recompute()

        val reversed = ReverseHabitFactory.create(source)!!

        assertEquals(Entry.NO, reversed.computedEntries.get(today).value)
        assertEquals(Entry.YES_MANUAL, reversed.computedEntries.get(today.minus(1)).value)
        assertEquals(Entry.SKIP, reversed.computedEntries.get(today.minus(2)).value)
        assertEquals(Entry.NO, reversed.computedEntries.get(today.minus(3)).value)
        assertEquals(Entry.UNKNOWN, reversed.computedEntries.get(today.minus(4)).value)
        assertEquals("checked", source.originalEntries.get(today).notes)
        assertEquals(Entry.YES_MANUAL, source.computedEntries.get(today).value)
        assertEquals(Entry.NO, source.computedEntries.get(today.minus(1)).value)
        assertEquals(Entry.SKIP, source.computedEntries.get(today.minus(2)).value)
    }

    @Test
    fun test_reverseHabitFactory_invertsUnknownDaysInsideHistoryRange() {
        val source = modelFactory.buildHabit()
        val today = getToday()
        source.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        source.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        source.recompute()

        assertEquals(Entry.UNKNOWN, source.computedEntries.get(today.minus(1)).value)
        val reversed = ReverseHabitFactory.create(source)!!
        assertEquals(Entry.YES_MANUAL, reversed.computedEntries.get(today.minus(1)).value)
    }

    @Test
    fun test_reverseHabitFactory_excludesNumericalHabits() {
        val source = modelFactory.buildHabit()
        source.type = HabitType.NUMERICAL
        assertEquals(null, ReverseHabitFactory.create(source))
    }

    @Test
    fun testURI() {
        assertTrue(habitList.isEmpty)
        val h = modelFactory.buildHabit()
        habitList.add(h)
        assertEquals(0L, h.id)
        assertEquals("content://org.isoron.uhabits/habit/0", h.uriString)
    }
}
