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
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.getToday

/**
 * Builds an isolated, read-only boolean-habit model whose completed and uncompleted
 * states are exchanged. The source habit and its persisted entries are never mutated.
 *
 * This operates on computed entries rather than raw repetitions so automatically
 * credited frequency days are inverted consistently with manual check-ins.
 */
object ReverseHabitFactory {
    fun create(source: Habit): Habit? {
        if (source.isNumerical) return null

        val today = getToday()
        val reversedEntries = EntryList()

        // Reverse statistics begin on the first actual manual check-in.
        // Earlier blank history predates the habit's observed start and must
        // not be treated as reverse completions or included in any aggregates.
        val firstCheckIn = source.originalEntries.getKnown()
            .asSequence()
            .filter { it.value == Entry.YES_MANUAL && !it.date.isNewerThan(today) }
            .minByOrNull { it.date }
            ?.date ?: return null
        val oldest = firstCheckIn

        // Include every calendar day from the first check-in through today.
        // A missing source entry inside this active range is UNKNOWN and becomes
        // completed in the reverse view; dates before the start are excluded.
        source.computedEntries.getByInterval(firstCheckIn, today).forEach { entry ->
            val reversedValue = when (entry.value) {
                Entry.YES_MANUAL, Entry.YES_AUTO -> Entry.NO
                Entry.NO, Entry.UNKNOWN -> Entry.YES_MANUAL
                Entry.SKIP -> Entry.SKIP
                else -> entry.value
            }
            val completed = reversedValue != Entry.NO && reversedValue != Entry.UNKNOWN
            reversedEntries.add(entry.copy(value = reversedValue, completed = completed))
        }

        val reversed = Habit(
            computedEntries = reversedEntries,
            originalEntries = reversedEntries,
            scores = ScoreList(),
            streaks = StreakList()
        )
        reversed.copyFrom(source)
        reversed.id = source.id

        val end = today.plus(30)
        reversed.scores.recompute(
            frequency = source.frequency,
            isNumerical = false,
            numericalHabitType = source.targetType,
            targetValue = source.targetValue,
            computedEntries = reversedEntries,
            from = oldest,
            to = end
        )
        reversed.streaks.recompute(
            computedEntries = reversedEntries,
            originalEntries = reversedEntries,
            from = oldest,
            to = end,
            isNumerical = false,
            targetValue = source.targetValue,
            targetType = source.targetType,
            includeUnmarkedFromBeginning = true
        )
        return reversed
    }
}
