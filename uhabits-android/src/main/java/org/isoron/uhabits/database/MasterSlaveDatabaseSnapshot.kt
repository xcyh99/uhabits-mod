package org.isoron.uhabits.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.isoron.uhabits.utils.DatabaseUtils
import java.io.File
import java.io.IOException

/**
 * Creates a portable transfer database containing only Habits and Repetitions.
 * Other app data and device-specific settings are deliberately excluded.
 */
class MasterSlaveDatabaseSnapshot(private val context: Context) {

    fun createFrom(safeSource: File): File {
        if (!safeSource.isFile || safeSource.length() <= 0L) {
            throw IOException("用于发布的安全数据库副本为空")
        }
        val snapshot = File.createTempFile("shizi-master-slave-", ".db", context.cacheDir)
        try {
            safeSource.copyTo(snapshot, overwrite = true)
            SQLiteDatabase.openDatabase(
                snapshot.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE
            ).use { db ->
                db.execSQL("PRAGMA foreign_keys=OFF")
                db.beginTransaction()
                try {
                    val tables = db.rawQuery(
                        "SELECT name FROM sqlite_master WHERE type='table' " +
                            "AND name NOT LIKE 'sqlite_%' " +
                            "AND name NOT IN ('Habits','Repetitions')",
                        null
                    ).use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) add(cursor.getString(0))
                        }
                    }
                    tables.forEach { name ->
                        val safeName = name.replace("\"", "\"\"")
                        db.execSQL("DROP TABLE IF EXISTS \"$safeName\"")
                    }
                    val views = db.rawQuery(
                        "SELECT name FROM sqlite_master WHERE type='view'",
                        null
                    ).use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) add(cursor.getString(0))
                        }
                    }
                    views.forEach { name ->
                        val safeName = name.replace("\"", "\"\"")
                        db.execSQL("DROP VIEW IF EXISTS \"$safeName\"")
                    }
                    // Triggers can refer to excluded app tables, so transfer snapshots
                    // contain no triggers. The live database's schema is untouched.
                    val triggers = db.rawQuery(
                        "SELECT name FROM sqlite_master WHERE type='trigger'",
                        null
                    ).use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) add(cursor.getString(0))
                        }
                    }
                    triggers.forEach { name ->
                        val safeName = name.replace("\"", "\"\"")
                        db.execSQL("DROP TRIGGER IF EXISTS \"$safeName\"")
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            DatabaseSyncSnapshotReader().readRemote(snapshot)
            return snapshot
        } catch (error: Exception) {
            snapshot.delete()
            if (error is IOException) throw error
            throw IOException(error.message ?: "生成主副机数据快照失败", error)
        }
    }
}
