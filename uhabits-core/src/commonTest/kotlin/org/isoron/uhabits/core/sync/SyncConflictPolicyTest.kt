package org.isoron.uhabits.core.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncConflictPolicyTest {
    private fun habit(uuid: String, key: String = uuid) =
        SyncHabitIdentity(uuid, key, key, "daily")

    private fun entry(uuid: String, day: String, value: Int) =
        SyncEntryIdentity(uuid, day, value)

    private fun plan(
        localHabits: List<SyncHabitIdentity> = listOf(habit("shared")),
        remoteHabits: List<SyncHabitIdentity> = listOf(habit("shared")),
        localEntries: List<SyncEntryIdentity> = emptyList(),
        remoteEntries: List<SyncEntryIdentity> = emptyList()
    ) = TwoWaySyncPlanner.build(localHabits, remoteHabits, localEntries, remoteEntries)

    @Test
    fun smartModeAutomaticallyMergesIndependentAdditionsButKeepsConflictsForUser() {
        val p = plan(
            localEntries = listOf(entry("shared", "2026-12-01", 2)),
            remoteEntries = listOf(entry("shared", "2026-12-02", 2))
        )
        val decision = SyncConflictPolicy.evaluate(p, SyncConflictMode.SMART_AUTO)
        assertEquals(2, decision.automaticAdditions)
        assertEquals(0, decision.additionsRequiringConfirmation)
        assertFalse(decision.requiresUserAction)
    }

    @Test
    fun manualModeRequiresConfirmationForEveryAddition() {
        val p = plan(
            localEntries = listOf(entry("shared", "2026-12-01", 2)),
            remoteEntries = listOf(entry("shared", "2026-12-02", 2))
        )
        val decision = SyncConflictPolicy.evaluate(p, SyncConflictMode.MANUAL_CONFIRM)
        assertEquals(0, decision.automaticAdditions)
        assertEquals(2, decision.additionsRequiringConfirmation)
        assertTrue(decision.requiresUserAction)
    }

    @Test
    fun conservativeModeOnlyAutomaticallyMergesEntriesOnMatchedHabits() {
        val p = plan(
            localHabits = listOf(habit("shared"), habit("local-new")),
            remoteHabits = listOf(habit("shared"), habit("remote-new")),
            localEntries = listOf(
                entry("shared", "2026-12-01", 2),
                entry("local-new", "2026-12-02", 2)
            ),
            remoteEntries = listOf(
                entry("shared", "2026-12-03", 2),
                entry("remote-new", "2026-12-04", 2)
            )
        )
        val decision = SyncConflictPolicy.evaluate(p, SyncConflictMode.CONSERVATIVE)
        assertEquals(2, decision.automaticAdditions)
        assertEquals(4, decision.additionsRequiringConfirmation)
    }

    @Test
    fun identicalEntriesAreDeduplicatedWithoutConflictChoice() {
        val p = plan(
            localEntries = listOf(entry("shared", "2026-12-01", 2)),
            remoteEntries = listOf(entry("shared", "2026-12-01", 2))
        )
        val decision = SyncConflictPolicy.evaluate(p, SyncConflictMode.MANUAL_CONFIRM)
        assertEquals(1, decision.identicalEntriesToDeduplicate)
        assertEquals(0, decision.entryConflictsRequiringChoice)
    }

    @Test
    fun smartModeHoldsAmbiguousLegacyMatchesInsteadOfCreatingDuplicates() {
        val p = plan(
            localHabits = listOf(habit("local-1", "same"), habit("local-2", "same")),
            remoteHabits = listOf(habit("remote-1", "same")),
            localEntries = listOf(entry("local-1", "2026-12-01", 2)),
            remoteEntries = listOf(entry("remote-1", "2026-12-02", 2))
        )
        assertTrue(p.possibleLegacyMatches.isEmpty())
        val decision = SyncConflictPolicy.evaluate(p, SyncConflictMode.SMART_AUTO)
        assertEquals(0, decision.automaticAdditions)
        assertTrue(decision.additionsRequiringConfirmation > 0)
        assertTrue(decision.legacyMatchesRequiringChoice > 0)
    }

    @Test
    fun conflictingEditsAlwaysRequireUserChoiceInEveryMode() {
        val p = plan(
            localEntries = listOf(entry("shared", "2026-12-01", 2)),
            remoteEntries = listOf(entry("shared", "2026-12-01", 0))
        )
        SyncConflictMode.values().forEach { mode ->
            val decision = SyncConflictPolicy.evaluate(p, mode)
            assertEquals(1, decision.entryConflictsRequiringChoice)
            assertTrue(decision.requiresUserAction)
        }
    }
}
