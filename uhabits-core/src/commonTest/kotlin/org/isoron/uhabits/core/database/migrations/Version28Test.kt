package org.isoron.uhabits.core.database.migrations

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.format
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.query
import org.isoron.platform.io.run
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Version28Test : BaseUnitTest() {
    private lateinit var db: Database

    private suspend fun initDb() {
        db = openDatabaseResource("/databases/022.db")
    }

    private suspend fun migrateTo(version: Int) {
        db.migrateTo(version) { v ->
            val path = "migrations/${format("%02d.sql", v)}"
            fileOpener.openResourceFile(path).lines().joinToString("\n")
        }
    }

    @Test
    fun testMigrationCreatesDeviceJournalAndPeerState() = runTest {
        initDb()
        migrateTo(28)

        db.query("SELECT device_id FROM sync_local_state WHERE singleton_id = 1") { stmt ->
            assertTrue(stmt.getText(0).isNotBlank())
        }
        db.query("SELECT COUNT(*) FROM sync_peer_cursors") { stmt ->
            assertEquals(0, stmt.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM sync_conflicts") { stmt ->
            assertEquals(0, stmt.getInt(0))
        }
    }

    @Test
    fun testMigrationSeedsExistingHabitsAndEntriesIntoJournal() = runTest {
        initDb()
        migrateTo(28)

        var habitCount = 0
        db.query("SELECT COUNT(*) FROM Habits") { habitCount = it.getInt(0) }
        var journalHabitCount = 0
        db.query(
            "SELECT COUNT(*) FROM sync_operations WHERE entity_type = 'habit' AND action = 'UPSERT'"
        ) { journalHabitCount = it.getInt(0) }
        assertEquals(habitCount, journalHabitCount)

        var entryCount = 0
        db.query("SELECT COUNT(*) FROM Repetitions") { entryCount = it.getInt(0) }
        var journalEntryCount = 0
        db.query(
            "SELECT COUNT(*) FROM sync_operations WHERE entity_type = 'entry' AND action = 'UPSERT'"
        ) { journalEntryCount = it.getInt(0) }
        assertEquals(entryCount, journalEntryCount)
    }}
