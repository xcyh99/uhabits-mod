CREATE TRIGGER IF NOT EXISTS sync_entries_delete
AFTER DELETE ON Repetitions
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(operation_uuid, device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT lower(hex(randomblob(16))), device_id, 'entry',
        COALESCE((SELECT uuid FROM Habits WHERE id = OLD.habit), CAST(OLD.habit AS TEXT))
            || ':' || CAST(OLD.timestamp AS TEXT),
        'DELETE',
        json_object(
            'habit_id', OLD.habit,
            'habit_uuid', (SELECT uuid FROM Habits WHERE id = OLD.habit),
            'timestamp', OLD.timestamp, 'value', OLD.value, 'notes', OLD.notes
        ),
        CAST(strftime('%s','now') AS INTEGER) * 1000
    FROM sync_local_state WHERE singleton_id = 1;
END;
