CREATE TRIGGER IF NOT EXISTS sync_entries_insert
AFTER INSERT ON Repetitions
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(operation_uuid, device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT lower(hex(randomblob(16))), device_id, 'entry',
        COALESCE((SELECT uuid FROM Habits WHERE id = NEW.habit), CAST(NEW.habit AS TEXT))
            || ':' || CAST(NEW.timestamp AS TEXT),
        'UPSERT',
        json_object(
            'habit_id', NEW.habit,
            'habit_uuid', (SELECT uuid FROM Habits WHERE id = NEW.habit),
            'timestamp', NEW.timestamp, 'value', NEW.value, 'notes', NEW.notes
        ),
        CAST(strftime('%s','now') AS INTEGER) * 1000
    FROM sync_local_state WHERE singleton_id = 1;
END;;