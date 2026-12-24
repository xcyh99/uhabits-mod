package org.isoron.uhabits.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.Looper
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList
import org.isoron.uhabits.widgets.TimeRecordWidgetProvider
import org.isoron.uhabits.core.sync.SyncDayKey
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.sync.SyncConflictSide
import org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection
import org.isoron.uhabits.core.sync.TwoWaySyncPlan
import org.isoron.uhabits.core.sync.TwoWaySyncPlanner
import org.isoron.uhabits.core.sync.TwoWaySyncResolution
import org.isoron.uhabits.utils.DatabaseUtils

/**
 * Applies a user-approved merge to the active database in one SQLite
 * transaction. Existing local rows are never deleted; remote-only rows are
 * inserted and explicitly selected remote conflicts update their local row.
 */
class DatabaseSyncMergeWriter(
    private val snapshotReader: DatabaseSyncSnapshotReader = DatabaseSyncSnapshotReader()
) {
    data class Result(
        val habitsInserted: Int,
        val habitSettingsUpdated: Int,
        val entriesInserted: Int,
        val entriesUpdated: Int
    ) {
        val totalChanges: Int
            get() = habitsInserted + habitSettingsUpdated + entriesInserted + entriesUpdated
    }

    fun apply(
        remote: DatabaseSyncSnapshotReader.Snapshot,
        expectedPlan: TwoWaySyncPlan,
        resolution: TwoWaySyncResolution
    ): Result {
        require(expectedPlan.possibleLegacyMatches.isEmpty()) {
            "旧习惯配对尚未确认，已停止同步"
        }

        val db = DatabaseUtils.openDatabase()
        var habitsInserted = 0
        var settingsUpdated = 0
        var entriesInserted = 0
        var entriesUpdated = 0

        // Lock the active database before re-reading it. This closes the gap
        // between stale-plan validation and writes if the user edits a habit.
        db.beginTransaction()
        try {
            val local = snapshotReader.readLocal()
            val currentPlan = TwoWaySyncPlanner.build(
                local.habits,
                remote.habits,
                local.entries,
                remote.entries
            )
            require(currentPlan == expectedPlan) {
                "预览后本机或服务器数据发生变化，请重新预览后再同步"
            }

            val merged = TwoWaySyncMergeProjection.build(
                local = TwoWaySyncMergeProjection.Snapshot(local.habits, local.entries),
                remote = TwoWaySyncMergeProjection.Snapshot(remote.habits, remote.entries),
                plan = expectedPlan,
                resolution = resolution
            )

            val localRowsByUuid = local.habitRows.associateBy { it.uuid!! }
            val remoteRowsByUuid = remote.habitRows.associateBy { it.uuid!! }
            val habitIdByUuid = localRowsByUuid.mapValues { it.value.id!! }.toMutableMap()
            var nextPosition = (local.habitRows.maxOfOrNull { it.position } ?: -1) + 1

            for (habit in merged.habits) {
                val localRow = localRowsByUuid[habit.uuid]
                if (localRow == null) {
                    val source = remoteRowsByUuid[habit.uuid]
                        ?: error("服务器习惯数据缺失：${habit.displayName}")
                    val values = source.toContentValues().apply {
                        put("position", nextPosition++)
                    }
                    val id = db.insertOrThrow("Habits", null, values)
                    habitIdByUuid[habit.uuid] = id
                    habitsInserted++
                } else {
                    val keepRemote = expectedPlan.conflictingHabitSettings.any {
                        it.habitUuid == habit.uuid
                    } && resolution.habitSettingsConflictChoices.any {
                        it.habitUuid == habit.uuid && it.keep == SyncConflictSide.REMOTE
                    }
                    if (keepRemote) {
                        val source = remoteRowsByUuid[habit.uuid]
                            ?: error("服务器习惯设置缺失：${habit.displayName}")
                        val values = source.toContentValues()
                        // Position is device-local ordering, not a portable
                        // habit setting; keep the local order.
                        values.remove("position")
                        val changed = db.update(
                            "Habits",
                            values,
                            "id = ?",
                            arrayOf(localRow.id!!.toString())
                        )
                        check(changed == 1) { "更新习惯设置失败：${habit.displayName}" }
                        settingsUpdated++
                    }
                }
            }

            val localEntryByKey = local.entryRows.associateBy { row ->
                val habitId = row.habitId ?: error("本机打卡记录缺少习惯 ID")
                habitId to row.timestamp
            }
            for (entry in merged.entries) {
                val habitId = habitIdByUuid[entry.habitUuid]
                    ?: error("合并后的打卡记录找不到对应习惯：${entry.habitUuid}")
                val timestamp = SyncDayKey.toTimestamp(entry.dayKey)
                val existing = localEntryByKey[habitId to timestamp]
                if (existing == null) {
                    val values = ContentValues().apply {
                        put("habit", habitId)
                        put("timestamp", timestamp)
                        put("value", entry.value)
                        put("notes", entry.notes)
                    }
                    db.insertOrThrow("Repetitions", null, values)
                    entriesInserted++
                } else if (existing.value != entry.value || existing.notes != entry.notes) {
                    val values = ContentValues().apply {
                        put("value", entry.value)
                        put("notes", entry.notes)
                    }
                    val changed = db.update(
                        "Repetitions",
                        values,
                        "id = ?",
                        arrayOf(existing.id!!.toString())
                    )
                    check(changed == 1) { "更新打卡冲突失败：${entry.dayKey}" }
                    entriesUpdated++
                }
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        refreshInMemoryModels()
        return Result(habitsInserted, settingsUpdated, entriesInserted, entriesUpdated)
    }

    /**
     * Applies a resolved three-way full-snapshot result. Unlike the original
     * additive writer, this method also propagates confirmed edits and
     * deletions. The caller must provide the exact local snapshot used by the
     * planner and the remote source rows selected by the merge.
     */
    fun applySnapshot(
        target: TwoWaySyncMergeProjection.Snapshot,
        expectedLocal: DatabaseSyncSnapshotReader.Snapshot,
        remote: DatabaseSyncSnapshotReader.Snapshot
    ): Result {
        val targetHabits = target.habits.associateBy { it.uuid }
        val targetEntries = target.entries.associateBy { it.habitUuid to it.dayKey }
        require(targetHabits.size == target.habits.size) { "合并结果包含重复习惯 UUID" }
        require(targetEntries.size == target.entries.size) { "合并结果包含重复打卡日期" }
        require(targetEntries.values.all { it.habitUuid in targetHabits }) {
            "合并结果包含指向已删除习惯的打卡记录"
        }

        val db = DatabaseUtils.openDatabase()
        var habitsInserted = 0
        var settingsUpdated = 0
        var entriesInserted = 0
        var entriesUpdated = 0
        db.beginTransaction()
        try {
            val local = snapshotReader.readLocal()
            require(local.habits == expectedLocal.habits && local.entries == expectedLocal.entries) {
                "同步预览后本机数据发生变化，请重新同步"
            }

            val localIdentityByUuid = local.habits.associateBy { it.uuid }
            val remoteIdentityByUuid = remote.habits.associateBy { it.uuid }
            val localRowsByUuid = local.habitRows.associateBy { it.uuid!! }
            val remoteRowsByUuid = remote.habitRows.associateBy { it.uuid!! }
            val habitIdByUuid = mutableMapOf<String, Long>()
            var nextPosition = (local.habitRows.maxOfOrNull { it.position } ?: -1) + 1

            // Defer physical habit deletion until known check-ins have been
            // reconciled below. Unknown/legacy rows are removed with the habit
            // only after the planner has confirmed the habit deletion.
            val removedHabitRows = local.habitRows.filter { it.uuid !in targetHabits }

            for ((uuid, targetHabit) in targetHabits) {
                val localRow = localRowsByUuid[uuid]
                val sourceRow = when {
                    localIdentityByUuid[uuid] == targetHabit -> localRow
                    remoteIdentityByUuid[uuid] == targetHabit -> remoteRowsByUuid[uuid]
                    else -> remoteRowsByUuid[uuid] ?: localRow
                } ?: error("合并习惯缺少数据库行：${targetHabit.displayName}")

                if (localRow == null) {
                    val values = sourceRow.toContentValues().apply {
                        applyPortableSettings(targetHabit.settings)
                        put("position", nextPosition++)
                    }
                    val id = db.insertOrThrow("Habits", null, values)
                    habitIdByUuid[uuid] = id
                    habitsInserted++
                } else {
                    habitIdByUuid[uuid] = localRow.id ?: error("本机习惯缺少数据库 ID")
                    if (localIdentityByUuid[uuid] != targetHabit) {
                        val values = sourceRow.toContentValues().apply {
                            applyPortableSettings(targetHabit.settings)
                            // Position is device-local ordering, not a portable
                            // field. Keep the current device's arrangement.
                            remove("position")
                        }
                        check(db.update(
                            "Habits", values, "id = ?",
                            arrayOf(localRow.id!!.toString())
                        ) == 1) { "更新习惯设置失败：${targetHabit.displayName}" }
                        settingsUpdated++
                    }
                }
            }

            val uuidByLocalId = local.habitRows.associate { row ->
                (row.id ?: error("本机习惯缺少数据库 ID")) to
                    (row.uuid ?: error("本机习惯缺少 UUID"))
            }
            val localKnownRows = mutableMapOf<Pair<String, String>, org.isoron.uhabits.core.database.EntryData>()
            local.entryRows.forEach { row ->
                if (row.value == Entry.UNKNOWN) return@forEach
                val habitId = row.habitId ?: error("本机打卡缺少习惯 ID")
                val uuid = uuidByLocalId[habitId] ?: error("本机打卡引用了不存在的习惯")
                localKnownRows[uuid to SyncDayKey.fromTimestamp(row.timestamp)] = row
            }

            // Propagate resolved deletions of known check-ins. UNKNOWN rows are
            // intentionally retained because they are not check-in values.
            localKnownRows.forEach { (key, row) ->
                if (key !in targetEntries) {
                    check(db.delete("Repetitions", "id = ?", arrayOf(row.id.toString())) == 1) {
                        "删除打卡记录失败：${key.second}"
                    }
                }
            }

            for ((key, targetEntry) in targetEntries) {
                val habitId = habitIdByUuid[key.first]
                    ?: error("打卡记录找不到对应习惯：${key.first}")
                val existing = localKnownRows[key]
                if (existing == null) {
                    val values = ContentValues().apply {
                        put("habit", habitId)
                        put("timestamp", SyncDayKey.toTimestamp(targetEntry.dayKey))
                        put("value", targetEntry.value)
                        put("notes", targetEntry.notes)
                    }
                    db.insertOrThrow("Repetitions", null, values)
                    entriesInserted++
                } else if (existing.value != targetEntry.value || existing.notes != targetEntry.notes) {
                    val values = ContentValues().apply {
                        put("value", targetEntry.value)
                        put("notes", targetEntry.notes)
                    }
                    check(db.update(
                        "Repetitions", values, "id = ?",
                        arrayOf(existing.id.toString())
                    ) == 1) { "更新打卡记录失败：${targetEntry.dayKey}" }
                    entriesUpdated++
                }
            }

            removedHabitRows.forEach { row ->
                val id = row.id ?: error("待删除习惯缺少本机 ID")
                // Remove any UNKNOWN/legacy repetitions that are not part of
                // the portable check-in identity set, then remove the habit.
                db.delete("Repetitions", "habit = ?", arrayOf(id.toString()))
                check(db.delete("Habits", "id = ?", arrayOf(id.toString())) == 1) {
                    "删除习惯失败：${row.name}"
                }
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshInMemoryModels()
        return Result(habitsInserted, settingsUpdated, entriesInserted, entriesUpdated)
    }

    /**
     * Sync writes directly to SQLite, bypassing the in-memory Habit/Entry caches.
     * Reload on the main thread so an already-open second device immediately
     * displays the merged check-ins instead of waiting for an app restart.
     */
    private fun refreshInMemoryModels() {
        Handler(Looper.getMainLooper()).post {
            val app = HabitsApplication.component
            val list = app.habitList as? SQLiteHabitList ?: return@post
            list.reload()
            list.toList().forEach { it.recompute() }
            TimeRecordWidgetProvider.updateAll(app.appContext)
        }
    }

    private fun ContentValues.applyPortableSettings(settings: Map<String, String>) {
        if (settings.isEmpty()) return
        settings["name"]?.let { put("name", it) }
        settings["description"]?.let { put("description", it) }
        settings["question"]?.let { put("question", it) }
        settings["freqNum"]?.toIntOrNull()?.let { put("freq_num", it) }
        settings["freqDen"]?.toIntOrNull()?.let { put("freq_den", it) }
        settings["color"]?.toIntOrNull()?.let { put("color", it) }
        settings["reminderHour"]?.let {
            if (it == "null") putNull("reminder_hour")
            else put("reminder_hour", it.toIntOrNull() ?: error("提醒小时字段无效"))
        }
        settings["reminderMin"]?.let {
            if (it == "null") putNull("reminder_min")
            else put("reminder_min", it.toIntOrNull() ?: error("提醒分钟字段无效"))
        }
        settings["reminderDays"]?.toIntOrNull()?.let { put("reminder_days", it) }
        settings["highlight"]?.toIntOrNull()?.let { put("highlight", it) }
        settings["archived"]?.toIntOrNull()?.let { put("archived", it) }
        settings["type"]?.toIntOrNull()?.let { put("type", it) }
        settings["targetValue"]?.toDoubleOrNull()?.let { put("target_value", it) }
        settings["targetType"]?.toIntOrNull()?.let { put("target_type", it) }
        settings["unit"]?.let { put("unit", it) }
        settings["category"]?.let { put("category", it) }
    }

    private fun org.isoron.uhabits.core.database.HabitData.toContentValues() =
        ContentValues().apply {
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
