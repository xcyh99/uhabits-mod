package org.isoron.uhabits.database

import android.content.ContentValues
import android.content.Context
import android.provider.Settings
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import org.isoron.uhabits.core.sync.SyncConflictMode
import org.isoron.uhabits.utils.DatabaseUtils
import java.security.MessageDigest

/**
 * Durable per-device operation journal.
 *
 * The migration triggers capture all habit and repetition mutations. Incoming
 * operations are applied transactionally with capture suppressed, and the
 * applied-operation ledger makes replay idempotent.
 */
class IncrementalSyncJournal(
    private val context: Context,
    private val db: SQLiteDatabase = DatabaseUtils.openDatabase()
) {
    data class Operation(
        val operationId: Long,
        val operationUuid: String,
        val deviceId: String,
        val entityType: String,
        val entityKey: String,
        val action: String,
        val payloadJson: String,
        val createdAt: Long
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("operation_id", operationId)
            put("operation_uuid", operationUuid)
            put("device_id", deviceId)
            put("entity_type", entityType)
            put("entity_key", entityKey)
            put("action", action)
            put("payload", JSONObject(payloadJson))
            put("created_at", createdAt)
        }

        companion object {
            fun fromJson(json: JSONObject): Operation = Operation(
                operationId = json.getLong("operation_id"),
                operationUuid = json.getString("operation_uuid"),
                deviceId = json.getString("device_id"),
                entityType = json.getString("entity_type"),
                entityKey = json.getString("entity_key"),
                action = json.getString("action"),
                payloadJson = json.getJSONObject("payload").toString(),
                createdAt = json.getLong("created_at")
            )
        }
    }

    fun deviceId(): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty()
        check(androidId.isNotBlank()) { "无法读取本设备的稳定标识，暂时不能启用多设备同步" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("shizi-habits-sync:$androidId".toByteArray(Charsets.UTF_8))
        val installationId = digest.take(16).joinToString("") { "%02x".format(it) }

        db.beginTransaction()
        try {
            val storedId = db.rawQuery(
                "SELECT device_id FROM sync_local_state WHERE singleton_id = 1",
                null
            ).use { cursor ->
                check(cursor.moveToFirst()) { "本设备同步标识尚未初始化" }
                cursor.getString(0)
            }
            if (storedId != installationId) {
                // A restored database may carry another device's identity.
                // Rebind its existing journal to this installation while
                // retaining operation UUIDs for replay deduplication.
                db.execSQL(
                    "UPDATE sync_local_state SET device_id = ? WHERE singleton_id = 1",
                    arrayOf(installationId)
                )
                db.execSQL(
                    "UPDATE sync_operations SET device_id = ? WHERE device_id = ?",
                    arrayOf(installationId, storedId)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return installationId
    }

    fun latestOperationId(): Long = db.rawQuery(
        "SELECT COALESCE(MAX(operation_id), 0) FROM sync_operations WHERE device_id = ?",
        arrayOf(deviceId())
    ).use { cursor ->
        check(cursor.moveToFirst())
        cursor.getLong(0)
    }

    fun readOperations(afterOperationId: Long, limit: Int = 200): List<Operation> {
        require(afterOperationId >= 0L)
        require(limit in 1..1000)
        val result = mutableListOf<Operation>()
        db.rawQuery(
            """SELECT operation_id, operation_uuid, device_id, entity_type,
               entity_key, action, payload_json, created_at
               FROM sync_operations
               WHERE device_id = ? AND operation_id > ?
               ORDER BY operation_id ASC LIMIT ?""",
            arrayOf(deviceId(), afterOperationId.toString(), limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += Operation(
                    operationId = cursor.getLong(0),
                    operationUuid = cursor.getString(1),
                    deviceId = cursor.getString(2),
                    entityType = cursor.getString(3),
                    entityKey = cursor.getString(4),
                    action = cursor.getString(5),
                    payloadJson = cursor.getString(6),
                    createdAt = cursor.getLong(7)
                )
            }
        }
        return result
    }

    fun peerCursor(peerDeviceId: String): Long = db.rawQuery(
        "SELECT last_received_operation_id FROM sync_peer_cursors WHERE peer_device_id = ?",
        arrayOf(peerDeviceId)
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getLong(0) else 0L
    }

    private fun peerCheckpoint(peerDeviceId: String): Long = db.rawQuery(
        "SELECT local_checkpoint_operation_id FROM sync_peer_cursors WHERE peer_device_id = ?",
        arrayOf(peerDeviceId)
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getLong(0) else 0L
    }

    /** Stores how far this peer confirms it has received our local operation stream. */
    fun updatePeerAcknowledgement(peerDeviceId: String, acknowledgedLocalOperationId: Long) {
        require(acknowledgedLocalOperationId >= 0L)
        val values = ContentValues().apply {
            put("peer_device_id", peerDeviceId)
            put("local_checkpoint_operation_id", acknowledgedLocalOperationId)
            put("last_successful_sync_at", System.currentTimeMillis())
        }
        val exists = db.rawQuery(
            "SELECT 1 FROM sync_peer_cursors WHERE peer_device_id = ?",
            arrayOf(peerDeviceId)
        ).use { it.moveToFirst() }
        if (exists) {
            db.update("sync_peer_cursors", values, "peer_device_id = ?", arrayOf(peerDeviceId))
        } else {
            values.put("last_received_operation_id", 0L)
            db.insertOrThrow("sync_peer_cursors", null, values)
        }
    }

    /**
     * Applies one remote device batch atomically. A malformed operation rolls
     * back the complete batch, so the caller can safely retry it.
     */
    fun applyRemoteBatch(
        peerDeviceId: String,
        operations: List<Operation>,
        conflictMode: SyncConflictMode = SyncConflictMode.SMART_AUTO
    ): Int {
        require(peerDeviceId.isNotBlank())
        require(operations.all { it.deviceId == peerDeviceId })
        val localDeviceId = deviceId()
        val ordered = operations.sortedBy { it.operationId }
        val currentCursor = peerCursor(peerDeviceId)
        val firstUnseen = ordered.firstOrNull { it.operationId > currentCursor }
        require(firstUnseen == null || firstUnseen.operationId == currentCursor + 1L) {
            "远端操作批次存在序号缺口"
        }
        for (index in 1 until ordered.size) {
            require(ordered[index].operationId == ordered[index - 1].operationId + 1L) {
                "远端同步批次内部存在序号缺口"
            }
        }

        var appliedCount = 0
        db.beginTransaction()
        try {
            db.execSQL(
                "UPDATE sync_runtime_state SET suppress_capture = 1 WHERE singleton_id = 1"
            )
            for (operation in ordered) {
                val alreadyApplied = db.rawQuery(
                    """SELECT 1 WHERE EXISTS (
                        SELECT 1 FROM sync_applied_operations WHERE operation_uuid = ?
                    ) OR EXISTS (
                        SELECT 1 FROM sync_operations WHERE operation_uuid = ?
                    )""",
                    arrayOf(operation.operationUuid, operation.operationUuid)
                ).use { it.moveToFirst() }
                if (alreadyApplied) {
                    // A restored database can contain the same original
                    // operation UUID under a new installation identity.
                    // Treat its own copied journal entries as already known.
                    val applied = ContentValues().apply {
                        put("operation_uuid", operation.operationUuid)
                        put("source_device_id", peerDeviceId)
                        put("source_operation_id", operation.operationId)
                        put("applied_at", System.currentTimeMillis())
                    }
                    db.insertWithOnConflict(
                        "sync_applied_operations", null, applied, SQLiteDatabase.CONFLICT_IGNORE
                    )
                    continue
                }

                val localChange = findConcurrentLocalChange(
                    operation,
                    peerCheckpoint(peerDeviceId),
                    localDeviceId
                )
                val payload = JSONObject(operation.payloadJson)
                val legacyMatch = if (
                    operation.entityType == "habit" &&
                    findHabitId(payload.optString("uuid")) == null &&
                    findHabitAlias(peerDeviceId, payload.optString("uuid")) == null
                ) findPotentialLegacyHabit(payload) else null
                val missingHabit = operation.entityType == "entry" &&
                    !hasLocalHabitFor(operation)
                val requiresManual = conflictMode == SyncConflictMode.MANUAL_CONFIRM
                val conservativeHold = conflictMode == SyncConflictMode.CONSERVATIVE &&
                    (operation.entityType == "habit" || missingHabit)
                val effectiveLocalChange = localChange ?: legacyMatch
                if (localChange != null && localChange.second == operation.action &&
                    localChange.third == operation.payloadJson
                ) {
                    // Both devices independently produced the same final state.
                } else if (missingHabit || effectiveLocalChange != null ||
                    requiresManual || conservativeHold
                ) {
                    storeConflict(
                        operation = operation,
                        localOperation = effectiveLocalChange,
                        kind = when {
                            missingHabit -> "MISSING_HABIT_DEPENDENCY"
                            legacyMatch != null && operation.action == "DELETE" -> "LEGACY_HABIT_DELETE"
                            legacyMatch != null -> "LEGACY_HABIT_MATCH"
                            requiresManual -> "MANUAL_CONFIRM"
                            conservativeHold -> "CONSERVATIVE_REVIEW"
                            else -> "CONCURRENT_CHANGE"
                        }
                    )
                } else {
                    applyOperation(operation)
                }
                val applied = ContentValues().apply {
                    put("operation_uuid", operation.operationUuid)
                    put("source_device_id", peerDeviceId)
                    put("source_operation_id", operation.operationId)
                    put("applied_at", System.currentTimeMillis())
                }
                db.insertOrThrow("sync_applied_operations", null, applied)
                appliedCount++
            }
            if (ordered.isNotEmpty()) {
                val lastId = ordered.last().operationId
                val cursorValues = ContentValues().apply {
                    put("peer_device_id", peerDeviceId)
                    put("last_received_operation_id", lastId)
                    put("last_successful_sync_at", System.currentTimeMillis())
                }
                val cursorExists = db.rawQuery(
                    "SELECT 1 FROM sync_peer_cursors WHERE peer_device_id = ?",
                    arrayOf(peerDeviceId)
                ).use { it.moveToFirst() }
                if (cursorExists) {
                    db.update(
                        "sync_peer_cursors",
                        cursorValues,
                        "peer_device_id = ?",
                        arrayOf(peerDeviceId)
                    )
                } else {
                    db.insertOrThrow("sync_peer_cursors", null, cursorValues)
                }
            }
            db.execSQL(
                "UPDATE sync_runtime_state SET suppress_capture = 0 WHERE singleton_id = 1"
            )
            db.setTransactionSuccessful()
        } finally {
            // The update is inside the transaction: rollback restores the
            // previous suppression state if any operation fails.
            db.endTransaction()
        }
        return appliedCount
    }

    private fun findConcurrentLocalChange(
        remote: Operation,
        checkpoint: Long,
        localDeviceId: String
    ): Triple<String, String, String>? {
        val localEntityKey = localEntityKeyForRemote(remote)
        return db.rawQuery(
            """SELECT operation_uuid, action, payload_json FROM sync_operations
               WHERE device_id = ? AND entity_type = ? AND entity_key = ?
                 AND operation_id > ?
               ORDER BY operation_id DESC LIMIT 1""",
            arrayOf(localDeviceId, remote.entityType, localEntityKey, checkpoint.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2))
            } else null
        }
    }

    private fun localEntityKeyForRemote(operation: Operation): String {
        val payload = JSONObject(operation.payloadJson)
        val remoteHabitUuid = when (operation.entityType) {
            "habit" -> payload.optString("uuid")
            "entry" -> payload.optString("habit_uuid")
            else -> return operation.entityKey
        }
        if (remoteHabitUuid.isBlank()) return operation.entityKey
        val localId = findHabitId(remoteHabitUuid)
            ?: findHabitAlias(operation.deviceId, remoteHabitUuid)
            ?: return operation.entityKey
        val localUuid = db.rawQuery(
            "SELECT uuid FROM Habits WHERE id = ? LIMIT 1",
            arrayOf(localId.toString())
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: return operation.entityKey
        return if (operation.entityType == "habit") {
            localUuid
        } else {
            "$localUuid:${payload.getLong("timestamp")}"
        }
    }

    private fun hasLocalHabitFor(operation: Operation): Boolean {
        val payload = JSONObject(operation.payloadJson)
        val uuid = when (operation.entityType) {
            "habit" -> payload.optString("uuid")
            "entry" -> payload.optString("habit_uuid")
            else -> ""
        }
        return uuid.isNotBlank() &&
            (findHabitId(uuid) != null || findHabitAlias(operation.deviceId, uuid) != null)
    }

    private fun findPotentialLegacyHabit(payload: JSONObject): Triple<String, String, String>? {
        val name = payload.optString("name")
        if (name.isBlank()) return null
        val candidates = mutableListOf<JSONObject>()
        db.rawQuery(
            """SELECT id, uuid, name, description, question, category, freq_num,
               freq_den, type, color, position, reminder_hour, reminder_min,
               reminder_days, highlight, archived, target_value, target_type, unit
               FROM Habits
               WHERE name = ? AND category = ? AND freq_num = ? AND freq_den = ?
                 AND type = ?""",
            arrayOf(
                name,
                payload.optString("category"),
                payload.optInt("freq_num", 1).toString(),
                payload.optInt("freq_den", 1).toString(),
                payload.optInt("type").toString()
            )
        ).use { cursor ->
            while (cursor.moveToNext()) {
                candidates += JSONObject().apply {
                    put("id", cursor.getLong(0))
                    put("uuid", cursor.getString(1))
                    put("name", cursor.getString(2))
                    put("description", cursor.getString(3))
                    put("question", cursor.getString(4))
                    put("category", cursor.getString(5))
                    put("freq_num", cursor.getInt(6))
                    put("freq_den", cursor.getInt(7))
                    put("type", cursor.getInt(8))
                    put("color", cursor.getInt(9))
                    put("position", cursor.getInt(10))
                    if (cursor.isNull(11)) putNull("reminder_hour") else put("reminder_hour", cursor.getInt(11))
                    if (cursor.isNull(12)) putNull("reminder_min") else put("reminder_min", cursor.getInt(12))
                    put("reminder_days", cursor.getInt(13))
                    put("highlight", cursor.getInt(14))
                    put("archived", cursor.getInt(15))
                    put("target_value", cursor.getDouble(16))
                    put("target_type", cursor.getInt(17))
                    put("unit", cursor.getString(18))
                }
            }
        }
        if (candidates.size != 1) return null
        val candidate = candidates.single()
        val localId = candidate.getLong("id")
        return Triple("legacy:$localId", "UPSERT", candidate.toString())
    }

    private fun findHabitAlias(peerDeviceId: String, remoteUuid: String): Long? =
        db.rawQuery(
            """SELECT local_habit_id FROM sync_habit_aliases
               WHERE peer_device_id = ? AND remote_habit_uuid = ?""",
            arrayOf(peerDeviceId, remoteUuid)
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    private fun storeConflict(
        operation: Operation,
        localOperation: Triple<String, String, String>?,
        kind: String
    ) {
        val values = ContentValues().apply {
            put("conflict_id", operation.operationUuid)
            put("entity_type", operation.entityType)
            put("entity_key", operation.entityKey)
            if (localOperation != null) {
                put("local_operation_uuid", localOperation.first)
                put("local_action", localOperation.second)
                put("local_payload_json", localOperation.third)
            } else {
                putNull("local_operation_uuid")
                putNull("local_action")
                put("local_payload_json", "{}")
            }
            put("remote_operation_uuid", operation.operationUuid)
            put("remote_action", operation.action)
            put("remote_device_id", operation.deviceId)
            put("remote_operation_id", operation.operationId)
            put("remote_payload_json", operation.payloadJson)
            put("conflict_kind", kind)
            put("status", "PENDING")
            put("created_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("sync_conflicts", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Resolve a stored conflict without replaying or duplicating its operation. */
    fun resolveConflict(conflictId: String, keepRemote: Boolean) {
        db.beginTransaction()
        try {
            val conflict = db.rawQuery(
                """SELECT entity_type, entity_key, remote_action, remote_device_id,
                   remote_operation_id, remote_payload_json, conflict_kind, local_payload_json
                   FROM sync_conflicts WHERE conflict_id = ? AND status = 'PENDING'""",
                arrayOf(conflictId)
            ).use { cursor ->
                if (!cursor.moveToFirst()) null else {
                    val payload = JSONObject(cursor.getString(5))
                    val kind = cursor.getString(6)
                    val localPayload = JSONObject(cursor.getString(7))
                    if (kind == "LEGACY_HABIT_MATCH" || kind == "LEGACY_HABIT_DELETE") {
                        val localId = localPayload.getLong("id")
                        if (keepRemote) payload.put("resolved_local_habit_id", localId)
                        else {
                            val alias = ContentValues().apply {
                                put("peer_device_id", cursor.getString(3))
                                put("remote_habit_uuid", payload.getString("uuid"))
                                put("local_habit_id", localId)
                                put("created_at", System.currentTimeMillis())
                            }
                            db.insertWithOnConflict(
                                "sync_habit_aliases", null, alias, SQLiteDatabase.CONFLICT_REPLACE
                            )
                        }
                    }
                    Operation(
                        operationId = cursor.getLong(4),
                        operationUuid = conflictId,
                        deviceId = cursor.getString(3),
                        entityType = cursor.getString(0),
                        entityKey = cursor.getString(1),
                        action = cursor.getString(2),
                        payloadJson = payload.toString(),
                        createdAt = System.currentTimeMillis()
                    )
                }
            } ?: error("冲突不存在或已经处理")
            if (keepRemote) {
                db.execSQL(
                    "UPDATE sync_runtime_state SET suppress_capture = 1 WHERE singleton_id = 1"
                )
                applyOperation(conflict)
                db.execSQL(
                    "UPDATE sync_runtime_state SET suppress_capture = 0 WHERE singleton_id = 1"
                )
            }
            val values = ContentValues().apply {
                put("status", if (keepRemote) "RESOLVED_REMOTE" else "RESOLVED_LOCAL")
                put("resolution", if (keepRemote) "REMOTE" else "LOCAL")
                put("resolved_at", System.currentTimeMillis())
            }
            db.update("sync_conflicts", values, "conflict_id = ?", arrayOf(conflictId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun pendingConflicts(): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        db.rawQuery(
            """SELECT conflict_id, entity_type, entity_key, conflict_kind,
               local_action, local_payload_json, remote_action, remote_payload_json,
               remote_device_id, created_at
               FROM sync_conflicts WHERE status = 'PENDING' ORDER BY created_at""",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += JSONObject().apply {
                    put("conflict_id", cursor.getString(0))
                    put("entity_type", cursor.getString(1))
                    put("entity_key", cursor.getString(2))
                    put("conflict_kind", cursor.getString(3))
                    put("local_action", cursor.getString(4))
                    put("local_payload", JSONObject(cursor.getString(5)))
                    put("remote_action", cursor.getString(6))
                    put("remote_payload", JSONObject(cursor.getString(7)))
                    put("remote_device_id", cursor.getString(8))
                    put("created_at", cursor.getLong(9))
                }
            }
        }
        return result
    }

    private fun applyOperation(operation: Operation) {
        val payload = JSONObject(operation.payloadJson)
        when (operation.entityType) {
            "habit" -> applyHabit(operation, payload)
            "entry" -> applyEntry(operation, payload)
            else -> error("未知同步数据类型：${operation.entityType}")
        }
    }

    private fun applyHabit(operation: Operation, payload: JSONObject) {
        val uuid = payload.optString("uuid").takeIf { it.isNotBlank() }
            ?: operation.entityKey.takeIf { it.isNotBlank() }
            ?: error("习惯缺少跨设备唯一标识，已停止合并以保护数据")
        if (operation.action == "DELETE") {
            val localId = findHabitId(uuid) ?: findHabitAlias(operation.deviceId, uuid) ?: return
            db.delete("Repetitions", "habit = ?", arrayOf(localId.toString()))
            db.delete("Habits", "id = ?", arrayOf(localId.toString()))
            db.delete("sync_habit_aliases", "local_habit_id = ?", arrayOf(localId.toString()))
            return
        }
        require(operation.action == "UPSERT")
        val values = ContentValues().apply {
            put("name", payload.optString("name"))
            put("description", payload.optString("description"))
            put("question", payload.optString("question"))
            put("freq_num", payload.optInt("freq_num", 1))
            put("freq_den", payload.optInt("freq_den", 1))
            put("color", payload.optInt("color"))
            put("position", payload.optInt("position"))
            putNullableInt("reminder_hour", payload, "reminder_hour")
            putNullableInt("reminder_min", payload, "reminder_min")
            put("reminder_days", payload.optInt("reminder_days"))
            put("highlight", payload.optInt("highlight"))
            put("archived", payload.optInt("archived"))
            put("type", payload.optInt("type"))
            put("target_value", payload.optDouble("target_value"))
            put("target_type", payload.optInt("target_type"))
            put("unit", payload.optString("unit"))
            put("uuid", uuid)
            put("category", payload.optString("category"))
        }
        val resolvedLocalId = payload.optLong("resolved_local_habit_id", 0L)
        val localId = if (resolvedLocalId > 0L) resolvedLocalId
            else findHabitId(uuid) ?: findHabitAlias(operation.deviceId, uuid)
        if (localId == null) {
            db.insertOrThrow("Habits", null, values)
        } else {
            db.update("Habits", values, "id = ?", arrayOf(localId.toString()))
        }
    }

    private fun applyEntry(operation: Operation, payload: JSONObject) {
        val habitUuid = payload.optString("habit_uuid")
            .takeIf { it.isNotBlank() }
            ?: error("打卡记录缺少习惯 UUID，已停止合并以保护数据")
        val timestamp = payload.getLong("timestamp")
        val habitId = findHabitId(habitUuid)
            ?: findHabitAlias(operation.deviceId, habitUuid)
            ?: error("找不到打卡记录所属习惯，等待习惯数据同步后重试")
        if (operation.action == "DELETE") {
            db.delete(
                "Repetitions",
                "habit = ? AND timestamp = ?",
                arrayOf(habitId.toString(), timestamp.toString())
            )
            return
        }
        require(operation.action == "UPSERT")
        val values = ContentValues().apply {
            put("habit", habitId)
            put("timestamp", timestamp)
            put("value", payload.optInt("value"))
            put("notes", payload.optString("notes"))
        }
        val existingId = db.rawQuery(
            "SELECT id FROM Repetitions WHERE habit = ? AND timestamp = ? LIMIT 1",
            arrayOf(habitId.toString(), timestamp.toString())
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
        if (existingId == null) {
            db.insertOrThrow("Repetitions", null, values)
        } else {
            db.update("Repetitions", values, "id = ?", arrayOf(existingId.toString()))
        }
    }

    private fun findHabitId(uuid: String): Long? = db.rawQuery(
        "SELECT id FROM Habits WHERE uuid = ? LIMIT 1",
        arrayOf(uuid)
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    private fun ContentValues.putNullableInt(key: String, json: JSONObject, source: String) {
        if (json.isNull(source)) putNull(key) else put(key, json.getInt(source))
    }
}
