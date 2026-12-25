package org.isoron.uhabits.database

import android.database.sqlite.SQLiteDatabase
import java.io.IOException

/**
 * Keeps destination-device habit IDs for UUIDs that exist on both sides.
 * New backup habits receive IDs above both databases' ranges, so stale
 * device-local widget references can never accidentally point at a different
 * restored habit after local-only habits are removed.
 */
internal class FullBackupHabitIdRemapper {
    private data class HabitRow(val id: Long, val uuid: String?)
    private data class ReferenceColumn(val table: String, val column: String)

    fun remap(liveDatabase: SQLiteDatabase, backupDatabase: SQLiteDatabase) {
        val liveRows = readHabits(liveDatabase)
        val backupRows = readHabits(backupDatabase)
        val liveByUuid = liveRows.mapNotNull { row ->
            row.uuid?.takeIf { it.isNotBlank() }?.let { it to row.id }
        }.groupBy({ it.first }, { it.second })
            .filterValues { it.size == 1 }
            .mapValues { it.value.single() }
        val duplicateBackupUuids = backupRows.mapNotNull { it.uuid?.takeIf(String::isNotBlank) }
            .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicateBackupUuids.isNotEmpty()) {
            throw IOException("完整备份中存在重复的习惯 UUID，无法安全匹配：${duplicateBackupUuids.first()}")
        }
        if (backupRows.any { it.id <= 0L } || liveRows.any { it.id <= 0L }) {
            throw IOException("习惯编号异常，已停止完整备份恢复")
        }

        var nextId = maxOf(
            liveRows.maxOfOrNull { it.id } ?: 0L,
            backupRows.maxOfOrNull { it.id } ?: 0L,
            readHabitSequence(liveDatabase)
        )
        val targets = linkedMapOf<Long, Long>()
        backupRows.forEach { row ->
            val matchedId = row.uuid?.takeIf { it.isNotBlank() }?.let { liveByUuid[it] }
            val targetId = if (matchedId != null) {
                matchedId
            } else {
                if (nextId == Long.MAX_VALUE) throw IOException("习惯编号已达到上限")
                ++nextId
            }
            targets[row.id] = targetId
        }
        if (targets.all { (oldId, newId) -> oldId == newId }) return

        val referenceColumns = findHabitReferenceColumns(backupDatabase)
        val foreignKeysWereEnabled = backupDatabase.rawQuery("PRAGMA foreign_keys", null).use {
            it.moveToFirst() && it.getInt(0) != 0
        }
        backupDatabase.setForeignKeyConstraintsEnabled(false)
        try {
            backupDatabase.beginTransactionNonExclusive()
            try {
                val temporaryIds = targets.keys.withIndex().associate { (index, oldId) ->
                    oldId to -(index.toLong() + 1L)
                }

                // Move all references and primary keys to temporary negative IDs
                // first, making swaps and cross-database ID collisions safe.
                targets.keys.forEach { oldId ->
                    val temporaryId = temporaryIds.getValue(oldId)
                    referenceColumns.forEach { reference ->
                        updateReference(backupDatabase, reference, oldId, temporaryId)
                    }
                    backupDatabase.execSQL(
                        "UPDATE Habits SET id = ? WHERE id = ?",
                        arrayOf(temporaryId, oldId)
                    )
                }

                targets.forEach { (oldId, targetId) ->
                    val temporaryId = temporaryIds.getValue(oldId)
                    referenceColumns.forEach { reference ->
                        updateReference(backupDatabase, reference, temporaryId, targetId)
                    }
                    backupDatabase.execSQL(
                        "UPDATE Habits SET id = ? WHERE id = ?",
                        arrayOf(targetId, temporaryId)
                    )
                }

                updateHabitSequence(backupDatabase, targets.values.maxOrNull() ?: 0L)
                backupDatabase.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                    if (cursor.moveToFirst()) {
                        throw IOException(
                            "习惯编号调整后发现关联错误：表 ${cursor.getString(0)}，记录 ${cursor.getString(1)}"
                        )
                    }
                }
                backupDatabase.setTransactionSuccessful()
            } finally {
                backupDatabase.endTransaction()
            }
        } finally {
            backupDatabase.setForeignKeyConstraintsEnabled(foreignKeysWereEnabled)
        }
    }

    private fun readHabitSequence(db: SQLiteDatabase): Long {
        val hasSequence = db.rawQuery(
            "SELECT 1 FROM main.sqlite_master WHERE type = 'table' AND name = 'sqlite_sequence'",
            null
        ).use { it.moveToFirst() }
        if (!hasSequence) return 0L
        return db.rawQuery(
            "SELECT seq FROM main.sqlite_sequence WHERE name = 'Habits'", null
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
    }
    private fun readHabits(db: SQLiteDatabase): List<HabitRow> =
        db.rawQuery("SELECT id, uuid FROM Habits ORDER BY id", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(HabitRow(cursor.getLong(0), if (cursor.isNull(1)) null else cursor.getString(1)))
                }
            }
        }

    private fun findHabitReferenceColumns(db: SQLiteDatabase): Set<ReferenceColumn> {
        val result = mutableSetOf<ReferenceColumn>()
        tableNames(db).filterNot { it.equals("Habits", ignoreCase = true) }.forEach { table ->
            db.rawQuery("PRAGMA main.table_info(${quoteLiteral(table)})", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    val type = cursor.getString(2).uppercase()
                    if (type.contains("INT") && name.lowercase() in setOf("habit", "habit_id")) {
                        result.add(ReferenceColumn(table, name))
                    }
                }
            }
            db.rawQuery("PRAGMA main.foreign_key_list(${quoteLiteral(table)})", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val referencedTable = cursor.getString(2)
                    val sourceColumn = cursor.getString(3)
                    val targetColumn = cursor.getString(4)
                    if (referencedTable.equals("Habits", ignoreCase = true) &&
                        targetColumn.equals("id", ignoreCase = true)
                    ) {
                        result.add(ReferenceColumn(table, sourceColumn))
                    }
                }
            }
        }
        return result
    }

    private fun tableNames(db: SQLiteDatabase): Set<String> =
        db.rawQuery(
            "SELECT name FROM main.sqlite_master WHERE type = 'table' " +
                "AND name NOT LIKE 'sqlite_%' ORDER BY name",
            null
        ).use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) } }

    private fun updateReference(
        db: SQLiteDatabase,
        reference: ReferenceColumn,
        oldId: Long,
        newId: Long
    ) {
        db.execSQL(
            "UPDATE ${quote(reference.table)} SET ${quote(reference.column)} = ? " +
                "WHERE ${quote(reference.column)} = ?",
            arrayOf(newId, oldId)
        )
    }

    private fun updateHabitSequence(db: SQLiteDatabase, maximumId: Long) {
        val hasSequence = db.rawQuery(
            "SELECT 1 FROM main.sqlite_master WHERE type = 'table' AND name = 'sqlite_sequence'",
            null
        ).use { it.moveToFirst() }
        if (!hasSequence) return
        val oldSequence = db.rawQuery(
            "SELECT seq FROM sqlite_sequence WHERE name = 'Habits'", null
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        val nextSequence = maxOf(oldSequence, maximumId)
        db.execSQL("DELETE FROM sqlite_sequence WHERE name = 'Habits'")
        db.execSQL(
            "INSERT INTO sqlite_sequence(name, seq) VALUES ('Habits', ?)",
            arrayOf(nextSequence)
        )
    }

    private fun quote(identifier: String): String = "\"${identifier.replace("\"", "\"\"")}\""
    private fun quoteLiteral(value: String): String = "'${value.replace("'", "''")}'"
}