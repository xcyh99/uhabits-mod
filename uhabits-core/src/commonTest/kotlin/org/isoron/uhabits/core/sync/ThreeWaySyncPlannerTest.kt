package org.isoron.uhabits.core.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThreeWaySyncPlannerTest {
    private fun habit(uuid: String, fingerprint: String = "base") =
        SyncHabitIdentity(uuid, uuid, uuid, fingerprint)

    private fun entry(uuid: String, day: String, value: Int, notes: String = "") =
        SyncEntryIdentity(uuid, day, value, notes)

    private fun snapshot(
        habits: List<SyncHabitIdentity>,
        entries: List<SyncEntryIdentity> = emptyList()
    ) = TwoWaySyncMergeProjection.Snapshot(habits, entries)

    @Test
    fun mergesIndependentAdditionsFromBothDevices() {
        val base = snapshot(listOf(habit("base")))
        val local = snapshot(listOf(habit("base"), habit("local-new")))
        val remote = snapshot(listOf(habit("base"), habit("remote-new")))

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertTrue(plan.canApplyWithoutChoices)
        assertEquals(setOf("base", "local-new", "remote-new"),
            plan.automaticallyMerged.habits.map { it.uuid }.toSet())
    }

    @Test
    fun propagatesDeletionWhenOtherDeviceDidNotChangeTheRecord() {
        val base = snapshot(listOf(habit("keep"), habit("remove")))
        val local = snapshot(listOf(habit("keep")))
        val remote = base

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertTrue(plan.canApplyWithoutChoices)
        assertEquals(listOf("keep"), plan.automaticallyMerged.habits.map { it.uuid })
    }

    @Test
    fun detectsDeleteVersusModifyInsteadOfSilentlyDeletingTheEdit() {
        val base = snapshot(listOf(habit("shared", "v1")))
        val local = snapshot(emptyList())
        val remote = snapshot(listOf(habit("shared", "v2")))

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertFalse(plan.canApplyWithoutChoices)
        assertEquals(1, plan.conflicts.size)
        assertEquals("habit", plan.conflicts.single().entity)
        assertTrue(plan.conflicts.single().reason.contains("删除"))
    }

    @Test
    fun resolvesDeleteVersusModifyByExplicitDeviceChoice() {
        val base = snapshot(listOf(habit("shared", "v1")))
        val local = snapshot(emptyList())
        val remote = snapshot(listOf(habit("shared", "v2")))
        val plan = ThreeWaySyncPlanner.build(base, local, remote)
        val conflict = plan.conflicts.single()

        val keepRemote = ThreeWaySyncPlanner.resolve(
            plan, local, remote,
            listOf(ThreeWaySyncChoice(conflict.id, SyncConflictSide.REMOTE))
        )
        val keepLocal = ThreeWaySyncPlanner.resolve(
            plan, local, remote,
            listOf(ThreeWaySyncChoice(conflict.id, SyncConflictSide.LOCAL))
        )

        assertEquals("v2", keepRemote.habits.single().settingsFingerprint)
        assertTrue(keepLocal.habits.isEmpty())
    }

    @Test
    fun detectsConcurrentEditsToTheSameCheckIn() {
        val base = snapshot(
            listOf(habit("walk")),
            listOf(entry("walk", "2026-12-01", 2, "base"))
        )
        val local = snapshot(
            listOf(habit("walk")),
            listOf(entry("walk", "2026-12-01", 2, "local"))
        )
        val remote = snapshot(
            listOf(habit("walk")),
            listOf(entry("walk", "2026-12-01", 0, "remote"))
        )

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertEquals(1, plan.conflicts.size)
        assertEquals("entry", plan.conflicts.single().entity)
        assertTrue(plan.conflicts.single().reason.contains("同时修改"))
    }

    @Test
    fun propagatesCheckInDeletionWhenOtherDeviceLeavesItUnchanged() {
        val habits = listOf(habit("walk"))
        val base = snapshot(habits, listOf(entry("walk", "2026-12-01", 2)))
        val local = snapshot(habits, emptyList())
        val remote = base

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertTrue(plan.canApplyWithoutChoices)
        assertTrue(plan.automaticallyMerged.entries.isEmpty())
    }

    @Test
    fun rejectsDuplicateConflictChoices() {
        val base = snapshot(listOf(habit("shared", "v1")))
        val local = snapshot(listOf(habit("shared", "v2")))
        val remote = snapshot(listOf(habit("shared", "v3")))
        val plan = ThreeWaySyncPlanner.build(base, local, remote)
        val conflict = plan.conflicts.single()
        val error = runCatching {
            ThreeWaySyncPlanner.resolve(
                plan, local, remote,
                listOf(
                    ThreeWaySyncChoice(conflict.id, SyncConflictSide.LOCAL),
                    ThreeWaySyncChoice(conflict.id, SyncConflictSide.REMOTE)
                )
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
    @Test
    fun mergesDifferentHabitFieldsWithoutCreatingAConflict() {
        fun habitWith(name: String, description: String, color: Int) =
            SyncHabitIdentity(
                uuid = "walk",
                matchKey = name.lowercase(),
                displayName = name,
                settingsFingerprint = "",
                settings = mapOf(
                    "name" to name,
                    "description" to description,
                    "color" to color.toString()
                )
            )
        val base = snapshot(listOf(habitWith("Walk", "", 1)))
        val local = snapshot(listOf(habitWith("Walk", "Morning walk", 1)))
        val remote = snapshot(listOf(habitWith("Walk", "", 2)))

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertTrue(plan.canApplyWithoutChoices)
        val merged = plan.automaticallyMerged.habits.single()
        assertEquals("Morning walk", merged.settings["description"])
        assertEquals("2", merged.settings["color"])
    }

    @Test
    fun sameHabitFieldConflictRequiresChoiceButKeepsOtherMergedFields() {
        fun habitWith(description: String, color: Int) =
            SyncHabitIdentity(
                uuid = "walk",
                matchKey = "walk",
                displayName = "Walk",
                settingsFingerprint = "",
                settings = mapOf(
                    "name" to "Walk",
                    "description" to description,
                    "color" to color.toString()
                )
            )
        val base = snapshot(listOf(habitWith("", 1)))
        val local = snapshot(listOf(habitWith("Local description", 1)))
        val remote = snapshot(listOf(habitWith("Remote description", 2)))

        val plan = ThreeWaySyncPlanner.build(base, local, remote)

        assertEquals(1, plan.conflicts.size)
        assertEquals("habit_field", plan.conflicts.single().entity)
        val resolved = ThreeWaySyncPlanner.resolve(
            plan, local, remote,
            listOf(ThreeWaySyncChoice(plan.conflicts.single().id, SyncConflictSide.REMOTE))
        )
        val merged = resolved.habits.single()
        assertEquals("Remote description", merged.settings["description"])
        assertEquals("2", merged.settings["color"])
    }

}
