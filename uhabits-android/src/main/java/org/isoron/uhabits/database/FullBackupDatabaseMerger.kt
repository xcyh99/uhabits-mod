package org.isoron.uhabits.database

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.IOException

/**
 * Reconciles the live database against a complete-backup database without
 * replacing the live SQLite file or its open connection.
 *
 * Backup rows are inserted/replaced first; rows absent from the backup are
 * then pruned. The whole reconciliation is one transaction, so callers never
 * observe a partially restored database.
 */
internal class FullBackupDatabaseMerger {
    fun apply(liveDatabase: SQLiteDatabase, backupFile: File) {
        check(!liveDatabase.inTransaction()) { "不能在已有数据库事务中执行完整恢复" }
        if (!backupFile.isFile || backupFile.length() <= 0L) {
            throw IOException("完整备份数据库不存在或为空")
        }

        val attachedPath = backupFile.canonicalPath
        var attached = false
        val foreignKeysWereEnabled = liveDatabase.rawQuery("PRAGMA foreign_keys", null).use {
            it.moveToFirst() && it.getInt(0) != 0
        }

        try {
            liveDatabase.execSQL("ATTACH DATABASE ? AS full_restore_source", arrayOf(attachedPath))
            attached = true
            val sourceVersion = liveDatabase.rawQuery("PRAGMA full_restore_source.user_version", null).use {
                if (!it.moveToFirst()) -1 else it.getInt(0)
            }
            if (sourceVersion != liveDatabase.version) {
                throw IOException("完整备份数据库版本未与当前数据库对齐：$sourceVersion / ${liveDatabase.version}")
            }

            liveDatabase.setForeignKeyConstraintsEnabled(false)
            liveDatabase.beginTransactionNonExclusive()
            try {
                reconcileTables(liveDatabase)
                reconcileSequences(liveDatabase)
                liveDatabase.rawQuery("PRAGMA main.foreign_key_check", null).use { cursor ->
                    if (cursor.moveToFirst()) {
                        throw IOException(
                            "完整备份恢复后发现数据关联错误：表 ${cursor.getString(0)}，记录 ${cursor.getString(1)}"
                        )
                    }
                }
                liveDatabase.setTransactionSuccessful()
            } finally {
                liveDatabase.endTransaction()
            }
        } finally {
            if (attached) {
                runCatching { liveDatabase.execSQL("DETACH DATABASE full_restore_source") }
            }
            liveDatabase.setForeignKeyConstraintsEnabled(foreignKeysWereEnabled)
        }

        liveDatabase.rawQuery("PRAGMA integrity_check", null).use { cursor ->
            if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                throw IOException("完整备份恢复后的数据库完整性检查失败")
            }
        }
    }

    private fun reconcileTables(db: SQLiteDatabase) {
        val sourceTables = tableNames(db, "full_restore_source")
        val liveTables = tableNames(db, "main")
        val unexpectedSourceTables = sourceTables - liveTables
        if (unexpectedSourceTables.isNotEmpty()) {
            throw IOException("完整备份包含当前版本无法识别的数据表：${unexpectedSourceTables.first()}")
        }

        // A table introduced after an older backup has no backup rows and must
        // therefore be empty after a full restore.
        (liveTables - sourceTables).forEach { table ->
            db.execSQL("DELETE FROM main.${quote(table)}")
        }

        sourceTables.sorted().forEach { table ->
            val liveColumns = tableColumns(db, "main", table)
            val sourceColumns = tableColumns(db, "full_restore_source", table)
            if (liveColumns != sourceColumns) {
                throw IOException("完整备份数据表结构不一致：$table")
            }
            if (liveColumns.isEmpty()) throw IOException("完整备份数据表没有可恢复字段：$table")

            val quotedTable = quote(table)
            val columns = liveColumns.joinToString(", ") { quote(it.name) }
            val primaryKey = liveColumns.filter { it.primaryKeyOrder > 0 }
                .sortedBy { it.primaryKeyOrder }

            val primaryKeyIsSafeForRowMatching = primaryKey.isNotEmpty() && (
                (primaryKey.size == 1 && primaryKey.single().type.equals("INTEGER", ignoreCase = true)) ||
                    primaryKey.all { it.notNull }
                )

            if (!primaryKeyIsSafeForRowMatching) {
                // Tables without a primary key cannot be safely matched row by
                // row. Replace their contents exactly with the backup snapshot.
                db.execSQL("DELETE FROM main.$quotedTable")
                db.execSQL(
                    "INSERT INTO main.$quotedTable ($columns) " +
                        "SELECT $columns FROM full_restore_source.$quotedTable"
                )
            } else {
                // First merge every backup row, replacing conflicting local rows.
                db.execSQL(
                    "INSERT OR REPLACE INTO main.$quotedTable ($columns) " +
                        "SELECT $columns FROM full_restore_source.$quotedTable"
                )

                // Then remove every local row whose primary key is absent from
                // the backup. Composite primary keys are handled as a whole.
                val matches = primaryKey.joinToString(" AND ") { key ->
                    "backup.${quote(key.name)} IS main.$quotedTable.${quote(key.name)}"
                }
                db.execSQL(
                    "DELETE FROM main.$quotedTable WHERE NOT EXISTS (" +
                        "SELECT 1 FROM full_restore_source.$quotedTable AS backup WHERE $matches)"
                )
            }
        }
    }

    private fun reconcileSequences(db: SQLiteDatabase) {
        val liveHasSequence = hasTable(db, "main", "sqlite_sequence")
        val sourceHasSequence = hasTable(db, "full_restore_source", "sqlite_sequence")
        if (!liveHasSequence) return
        db.execSQL("DELETE FROM main.sqlite_sequence")
        if (sourceHasSequence) {
            db.execSQL(
                "INSERT INTO main.sqlite_sequence(name, seq) " +
                    "SELECT name, seq FROM full_restore_source.sqlite_sequence"
            )
        }
    }

    private fun tableNames(db: SQLiteDatabase, schema: String): Set<String> =
        db.rawQuery(
            "SELECT name FROM $schema.sqlite_master " +
                "WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
            null
        ).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    private data class ColumnInfo(
        val name: String,
        val primaryKeyOrder: Int,
        val type: String,
        val notNull: Boolean
    )

    private fun tableColumns(db: SQLiteDatabase, schema: String, table: String): List<ColumnInfo> =
        db.rawQuery("PRAGMA $schema.table_info(${quoteLiteral(table)})", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(ColumnInfo(cursor.getString(1), cursor.getInt(5), cursor.getString(2), cursor.getInt(3) != 0))
                }
            }
        }

    private fun hasTable(db: SQLiteDatabase, schema: String, table: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM $schema.sqlite_master WHERE type = 'table' AND name = ? LIMIT 1",
            arrayOf(table)
        ).use { it.moveToFirst() }

    private fun quote(identifier: String): String = "\"${identifier.replace("\"", "\"\"")}\""

    private fun quoteLiteral(value: String): String = "'${value.replace("'", "''")}'"
}