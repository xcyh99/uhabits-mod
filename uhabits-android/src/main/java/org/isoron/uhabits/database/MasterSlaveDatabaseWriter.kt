package org.isoron.uhabits.database

import android.content.ContentValues
import org.isoron.uhabits.core.database.HabitData
import org.isoron.uhabits.utils.DatabaseUtils
import java.io.File

/**
 * Replaces only habit definitions and check-in rows. The surrounding app database,
 * time records, preferences and device-local settings are left untouched.
 */
class MasterSlaveDatabaseWriter(
    private val snapshotReader: DatabaseSyncSnapshotReader = DatabaseSyncSnapshotReader()
) {

    data class Result(
        val habits: Int,
        val entries: Int
    )

    fun apply(remoteFile: File): Result {
        val remote = snapshotReader.readRemote(remoteFile)
        val remoteRows = remote.habitRows
        val remoteRowsByUuid = remoteRows.associateBy {
            it.uuid ?: error("主机习惯缺少唯一标识")
        }
        require(remoteRowsByUuid.size == remoteRows.size) {
            "主机存在重复的习惯 UUID，已停止同步"
        }
        val remoteHabitIdToUuid = remoteRows.associate {
            (it.id ?: error("主机习惯缺少数据库 ID")) to
                (it.uuid ?: error("主机习惯缺少唯一标识"))
        }
        val db = DatabaseUtils.openDatabase()
        db.beginTransaction()
        try {
            val local = snapshotReader.readLocal()
            val localRowsByUuid = local.habitRows.associateBy {
                it.uuid ?: error("本机习惯缺少唯一标识，已停止覆盖以保护数据")
            }
            require(localRowsByUuid.size == local.habitRows.size) {
                "本机存在重复的习惯 UUID，已停止覆盖以保护数据"
            }
            val localIdsByUuid = mutableMapOf<String, Long>()

            // Checkmarks, streaks and scores are derived caches. Clear them
            // before removing habits; HabitsApplication recomputes them on restart.
            db.delete("Checkmarks", null, null)
            db.delete("Streak", null, null)
            db.delete("Score", null, null)

            // Repetitions are the source check-in records and are rebuilt from
            // the authoritative snapshot after habit IDs have been mapped.
            db.delete("Repetitions", null, null)

            // Update matching habits in place so local database IDs remain stable.
            for ((uuid, remoteRow) in remoteRowsByUuid) {
                val localRow = localRowsByUuid[uuid]
                if (localRow != null) {
                    val id = localRow.id ?: error("本机习惯 ID 无效：$uuid")
                    val changed = db.update(
                        "Habits",
                        remoteRow.toContentValues(),
                        "id = ?",
                        arrayOf(id.toString())
                    )
                    check(changed == 1) { "更新习惯失败：$uuid" }
                    localIdsByUuid[uuid] = id
                } else {
                    val id = db.insertOrThrow("Habits", null, remoteRow.toContentValues())
                    localIdsByUuid[uuid] = id
                }
            }

            // Delete habits that no longer exist on the master.
            for ((uuid, localRow) in localRowsByUuid) {
                if (uuid !in remoteRowsByUuid) {
                    val id = localRow.id ?: continue
                    db.delete("Habits", "id = ?", arrayOf(id.toString()))
                }
            }

            // Restore all master check-ins, remapping their habit foreign keys
            // to the local IDs retained or generated above.
            for (entry in remote.entryRows) {
                val remoteHabitId = entry.habitId
                    ?: error("主机打卡记录缺少习惯关联")
                val uuid = remoteHabitIdToUuid[remoteHabitId]
                    ?: error("主机打卡记录引用了不存在的习惯")
                val localHabitId = localIdsByUuid[uuid]
                    ?: error("无法映射主机习惯：$uuid")
                val values = ContentValues().apply {
                    put("habit", localHabitId)
                    put("timestamp", entry.timestamp)
                    put("value", entry.value)
                    put("notes", entry.notes)
                }
                db.insertOrThrow("Repetitions", null, values)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Result(remoteRows.size, remote.entryRows.size)
    }

    private fun HabitData.toContentValues() = ContentValues().apply {
        put("name", name)
        put("description", description)
        put("question", question)
        put("freq_num", freqNum)
        put("freq_den", freqDen)
        put("color", color)
        put("position", position)
        reminderHour?.let { put("reminder_hour", it) } ?: putNull("reminder_hour")
        reminderMin?.let { put("reminder_min", it) } ?: putNull("reminder_min")
        put("reminder_days", reminderDays)
        put("highlight", highlight)
        put("archived", archived)
        put("type", type)
        put("target_value", targetValue)
        put("target_type", targetType)
        put("unit", unit)
        uuid?.let { put("uuid", it) } ?: putNull("uuid")
        put("category", category)
    }
}
