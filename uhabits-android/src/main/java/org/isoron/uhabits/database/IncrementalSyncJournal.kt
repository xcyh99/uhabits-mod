package org.isoron.uhabits.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import org.isoron.uhabits.utils.DatabaseUtils

/**
 * Durable per-device operation journal.
 *
 * The migration triggers capture all habit and repetition mutations. Incoming
 * operations are applied transactionally with capture suppressed, and the
 * applied-operation ledger makes replay idempotent.
 */
class IncrementalSyncJournal(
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

    fun deviceId(): String = db.rawQuery(
        "SELECT device_id FROM sync_local_state WHERE singleton_id = 1",
        null
    ).use { cursor ->
        check(cursor.moveToFirst()) { "本设备同步标识尚未初始化" }
        cursor.getString(0)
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

    /**
     * Applies one remote device batch atomically. A malformed operation rolls
     * back the complete batch, so the caller can safely retry it.
     */
    fun applyRemoteBatch(peerDeviceId: String, operations: List<Operation>): Int {
        require(peerDeviceId.isNotBlank())
        require(operations.all { it.deviceId == peerDeviceId })
        val ordered = operations.sortedBy { it.operationId }
        val currentCursor = peerCursor(peerDeviceId)
        require(ordered.isEmpty() || ordered.first().operationId <= currentCursor + 1L) {
            "远端操作批次存在序号缺口"
        }

        var appliedCount = 0
        db.beginTransaction()
        try {
            db.execSQL(
                "UPDATE sync_runtime_state SET suppress_capture = 1 WHERE singleton_id = 1"
            )
            for (operation in ordered) {
                val alreadyApplied = db.rawQuery(
                    "SELECT 1 FROM sync_applied_operations WHERE operation_uuid = ?",
                    arrayOf(operation.operationUuid)
                ).use { it.moveToFirst() }
                if (alreadyApplied) continue

                applyOperation(operation)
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
            val localId = findHabitId(uuid) ?: return
            db.delete("Repetitions", "habit = ?", arrayOf(localId.toString()))
            db.delete("Habits", "id = ?", arrayOf(localId.toString()))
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
        val localId = findHabitId(uuid)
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
