package org.isoron.uhabits.database

import android.database.sqlite.SQLiteDatabase
import org.isoron.uhabits.BaseAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FullBackupHabitIdRemapperTest : BaseAndroidTest() {
    @Test
    fun matchingUuidKeepsDestinationIdAndNewHabitGetsUnusedId() {
        val backupFile = File(targetContext.cacheDir, "full-restore-id-remap-test.db")
        backupFile.delete()
        val live = SQLiteDatabase.create(null)
        val backup = SQLiteDatabase.openDatabase(
            backupFile.absolutePath, null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY
        )

        try {
            createSchema(live)
            createSchema(backup)
            live.execSQL("INSERT INTO Habits(id, uuid, name) VALUES (4, 'shared-uuid', 'local name')")
            live.execSQL("INSERT INTO Habits(id, uuid, name) VALUES (8, 'local-only-uuid', 'local only')")
            live.execSQL("UPDATE sqlite_sequence SET seq = 20 WHERE name = 'Habits'")
            backup.execSQL("INSERT INTO Habits(id, uuid, name) VALUES (1, 'shared-uuid', 'backup name')")
            backup.execSQL("INSERT INTO Habits(id, uuid, name) VALUES (2, 'backup-only-uuid', 'backup only')")
            backup.execSQL("INSERT INTO Repetitions(id, habit, value) VALUES (11, 1, 1)")
            backup.execSQL("INSERT INTO Repetitions(id, habit, value) VALUES (12, 2, 0)")

            FullBackupHabitIdRemapper().remap(live, backup)
            assertEquals(1, backup.rawQuery(
                "SELECT COUNT(*) FROM Habits WHERE id = 4 AND uuid = 'shared-uuid'", null
            ).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, backup.rawQuery(
                "SELECT COUNT(*) FROM Habits WHERE id = 21 AND uuid = 'backup-only-uuid'", null
            ).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(4L, backup.rawQuery(
                "SELECT habit FROM Repetitions WHERE id = 11", null
            ).use { it.moveToFirst(); it.getLong(0) })
            assertEquals(21L, backup.rawQuery(
                "SELECT habit FROM Repetitions WHERE id = 12", null
            ).use { it.moveToFirst(); it.getLong(0) })
        } finally {
            backup.close()
        }

        try {
            FullBackupDatabaseMerger().apply(live, backupFile)
            assertEquals(1, live.rawQuery(
                "SELECT COUNT(*) FROM Habits WHERE id = 4 AND name = 'backup name'", null
            ).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, live.rawQuery(
                "SELECT COUNT(*) FROM Habits WHERE id = 21 AND name = 'backup only'", null
            ).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(0, live.rawQuery(
                "SELECT COUNT(*) FROM Habits WHERE uuid = 'local-only-uuid'", null
            ).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(2, live.rawQuery(
                "SELECT COUNT(*) FROM Repetitions", null
            ).use { it.moveToFirst(); it.getInt(0) })
        } finally {
            live.close()
            backupFile.delete()
            File(backupFile.absolutePath + "-wal").delete()
            File(backupFile.absolutePath + "-shm").delete()
        }
    }

    private fun createSchema(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE Habits (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT UNIQUE, name TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE Repetitions (id INTEGER PRIMARY KEY, habit INTEGER NOT NULL, value INTEGER NOT NULL, " +
                "FOREIGN KEY(habit) REFERENCES Habits(id))"
        )
    }
}