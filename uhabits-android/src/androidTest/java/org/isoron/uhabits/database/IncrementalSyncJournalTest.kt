package org.isoron.uhabits.database

import org.isoron.uhabits.BaseAndroidTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class IncrementalSyncJournalTest : BaseAndroidTest() {

    @Test
    fun testLocalHabitMutationsAreCapturedByDatabaseTriggers() {
        val journal = IncrementalSyncJournal(targetContext)
        val before = journal.latestOperationId()
        fixtures.createEmptyHabit()
        val operations = journal.readOperations(before)
        assertTrue(operations.any { it.entityType == "habit" && it.action == "UPSERT" })
    }

    @Test
    fun testHabitDeletionCreatesExplicitTombstone() {
        val journal = IncrementalSyncJournal(targetContext)
        val before = journal.latestOperationId()
        val habit = fixtures.createEmptyHabit()
        habitList.remove(habit)
        val operations = journal.readOperations(before)
        assertTrue(operations.any {
            it.entityType == "habit" && it.entityKey == habit.uuid && it.action == "DELETE"
        })
    }

    @Test
    fun testRemoteOperationReplayIsIdempotentAndDoesNotEcho() {
        val journal = IncrementalSyncJournal(targetContext)
        val peer = UUID.randomUUID().toString().replace("-", "")
        val habitUuid = UUID.randomUUID().toString().replace("-", "")
        val payload = JSONObject().apply {
            put("uuid", habitUuid)
            put("name", "sync-journal-test-$habitUuid")
            put("description", "")
            put("question", "")
            put("freq_num", 1)
            put("freq_den", 1)
            put("color", -16742021)
            put("position", 0)
            put("reminder_hour", JSONObject.NULL)
            put("reminder_min", JSONObject.NULL)
            put("reminder_days", 0)
            put("highlight", 0)
            put("archived", 0)
            put("type", 0)
            put("target_value", 0.0)
            put("target_type", 0)
            put("unit", "")
            put("category", "")
        }
        val operation = IncrementalSyncJournal.Operation(
            operationId = 1L,
            operationUuid = UUID.randomUUID().toString().replace("-", ""),
            deviceId = peer,
            entityType = "habit",
            entityKey = habitUuid,
            action = "UPSERT",
            payloadJson = payload.toString(),
            createdAt = System.currentTimeMillis()
        )
        val before = journal.latestOperationId()
        assertEquals(1, journal.applyRemoteBatch(peer, listOf(operation)))
        assertEquals(0, journal.applyRemoteBatch(peer, listOf(operation)))
        assertEquals(before, journal.latestOperationId())

        val delete = operation.copy(
            operationId = 2L,
            operationUuid = UUID.randomUUID().toString().replace("-", ""),
            action = "DELETE",
            payloadJson = JSONObject().put("uuid", habitUuid).toString()
        )
        assertEquals(1, journal.applyRemoteBatch(peer, listOf(delete)))
    }

    @Test
    fun testConfirmedLegacyMatchAllowsFollowingCheckinsToMerge() {
        val journal = IncrementalSyncJournal(targetContext)
        val localHabit = habitList.toList().first()
        val peer = UUID.randomUUID().toString().replace("-", "")
        val remoteUuid = UUID.randomUUID().toString().replace("-", "")
        val now = System.currentTimeMillis()
        val remoteHabitPayload = JSONObject().apply {
            put("uuid", remoteUuid)
            put("name", localHabit.name)
            put("description", localHabit.description)
            put("question", localHabit.question)
            put("freq_num", localHabit.frequency.numerator)
            put("freq_den", localHabit.frequency.denominator)
            put("color", localHabit.color.argb)
            put("position", localHabit.position)
            put("reminder_hour", JSONObject.NULL)
            put("reminder_min", JSONObject.NULL)
            put("reminder_days", 0)
            put("highlight", 0)
            put("archived", 0)
            put("type", localHabit.type.value)
            put("target_value", localHabit.targetValue)
            put("target_type", localHabit.targetType.value)
            put("unit", localHabit.unit)
            put("category", localHabit.category)
        }
        val remoteHabit = IncrementalSyncJournal.Operation(
            operationId = 1L,
            operationUuid = UUID.randomUUID().toString().replace("-", ""),
            deviceId = peer,
            entityType = "habit",
            entityKey = remoteUuid,
            action = "UPSERT",
            payloadJson = remoteHabitPayload.toString(),
            createdAt = now
        )
        journal.applyRemoteBatch(peer, listOf(remoteHabit))
        val legacyConflict = journal.pendingConflicts().single()
        assertEquals("LEGACY_HABIT_MATCH", legacyConflict.optString("conflict_kind"))
        journal.resolveConflict(legacyConflict.getString("conflict_id"), keepRemote = false)

        val remoteEntry = IncrementalSyncJournal.Operation(
            operationId = 2L,
            operationUuid = UUID.randomUUID().toString().replace("-", ""),
            deviceId = peer,
            entityType = "entry",
            entityKey = "$remoteUuid:1790000000000",
            action = "UPSERT",
            payloadJson = JSONObject().apply {
                put("habit_id", 999L)
                put("habit_uuid", remoteUuid)
                put("timestamp", 1790000000000L)
                put("value", 2)
                put("notes", "legacy alias test")
            }.toString(),
            createdAt = now + 1L
        )
        assertEquals(1, journal.applyRemoteBatch(peer, listOf(remoteEntry)))
        assertEquals(2L, journal.peerCursor(peer))
        assertTrue(journal.pendingConflicts().isEmpty())
    }

    @Test
    fun testConcurrentEditsAreQueuedInsteadOfOverwritten() {
        val journal = IncrementalSyncJournal(targetContext)
        val habit = fixtures.createEmptyHabit()
        val uuid = habit.uuid!!
        val peer = UUID.randomUUID().toString().replace("-", "")
        val before = journal.latestOperationId()
        habit.name = "local concurrent edit"
        habitList.update(listOf(habit))

        val remotePayload = JSONObject().apply {
            put("uuid", uuid)
            put("name", "remote concurrent edit")
            put("description", habit.description)
            put("question", habit.question)
            put("freq_num", habit.frequency.numerator)
            put("freq_den", habit.frequency.denominator)
            put("color", habit.color.argb)
            put("position", habit.position)
            put("reminder_hour", JSONObject.NULL)
            put("reminder_min", JSONObject.NULL)
            put("reminder_days", 0)
            put("highlight", 0)
            put("archived", 0)
            put("type", habit.type.value)
            put("target_value", habit.targetValue)
            put("target_type", habit.targetType.value)
            put("unit", habit.unit)
            put("category", habit.category)
        }
        val remote = IncrementalSyncJournal.Operation(
            operationId = 1L,
            operationUuid = UUID.randomUUID().toString().replace("-", ""),
            deviceId = peer,
            entityType = "habit",
            entityKey = uuid,
            action = "UPSERT",
            payloadJson = remotePayload.toString(),
            createdAt = System.currentTimeMillis()
        )
        journal.updatePeerAcknowledgement(peer, 0L)
        journal.applyRemoteBatch(peer, listOf(remote))
        assertTrue(journal.pendingConflicts().any {
            it.optString("conflict_id") == remote.operationUuid
        })
        assertEquals("local concurrent edit", habitList.getById(habit.id!!)!!.name)
    }
}
