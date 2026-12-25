package org.isoron.uhabits.database

import android.database.sqlite.SQLiteDatabase
import org.isoron.uhabits.BaseAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FullBackupDatabaseMergerTest : BaseAndroidTest() {
    @Test
    fun backupRowsWinAndLocalOnlyRowsArePruned() {
        val backupFile = File(targetContext.cacheDir, "full-restore-merger-test.db")
        backupFile.delete()
        val live = SQLiteDatabase.create(null)
        val backup = SQLiteDatabase.openDatabase(
            backupFile.absolutePath, null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY
        )

        try {
            createSchema(live)
            createSchema(backup)
            live.execSQL("INSERT INTO Habits(id, name) VALUES (1, 'local conflict')")
            live.execSQL("INSERT INTO Habits(id, name) VALUES (2, 'local only')")
            live.execSQL("INSERT INTO Repetitions(id, habit, value) VALUES (10, 2, 1)")
            live.execSQL("INSERT INTO Repetitions(id, habit, value) VALUES (11, 1, 0)")
            live.execSQL("INSERT INTO NullableComposite(first_key, second_key, value) VALUES (NULL, NULL, 'local one')")
            live.execSQL("INSERT INTO NullableComposite(first_key, second_key, value) VALUES (NULL, NULL, 'local two')")

            backup.execSQL("INSERT INTO Habits(id, name) VALUES (1, 'backup wins')")
            backup.execSQL("INSERT INTO Habits(id, name) VALUES (3, 'backup only')")
            backup.execSQL("INSERT INTO Repetitions(id, habit, value) VALUES (11, 1, 1)")
            backup.execSQL("INSERT INTO NullableComposite(first_key, second_key, value) VALUES (NULL, NULL, 'backup only')")
        } finally {
            backup.close()
        }

        try {
            FullBackupDatabaseMerger().apply(live, backupFile)
            assertEquals("backup wins", live.rawQuery(
                "SELECT name FROM Habits WHERE id = 1", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getString(0) })
            assertEquals(0, live.rawQuery(
                "SELECT COUNT(*) FROM Habits WHERE id = 2", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) })
            assertEquals("backup only", live.rawQuery(
                "SELECT name FROM Habits WHERE id = 3", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getString(0) })
            assertEquals(1, live.rawQuery(
                "SELECT value FROM Repetitions WHERE id = 11", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) })
            assertEquals(0, live.rawQuery(
                "SELECT COUNT(*) FROM Repetitions WHERE id = 10", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) })
            assertEquals(1, live.rawQuery(
                "SELECT COUNT(*) FROM NullableComposite", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) })
            assertEquals("backup only", live.rawQuery(
                "SELECT value FROM NullableComposite", null
            ).use { cursor -> cursor.moveToFirst(); cursor.getString(0) })
        } finally {
            live.close()
            backupFile.delete()
            File(backupFile.absolutePath + "-wal").delete()
            File(backupFile.absolutePath + "-shm").delete()
        }
    }

    private fun createSchema(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE Habits (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE Repetitions (id INTEGER PRIMARY KEY, habit INTEGER NOT NULL, value INTEGER NOT NULL, " +
                "FOREIGN KEY(habit) REFERENCES Habits(id))"
        )
        db.execSQL(
            "CREATE TABLE NullableComposite (first_key TEXT, second_key TEXT, value TEXT, " +
                "PRIMARY KEY(first_key, second_key))"
        )
    }
}