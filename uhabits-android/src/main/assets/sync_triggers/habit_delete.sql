CREATE TRIGGER IF NOT EXISTS sync_habits_delete
AFTER DELETE ON Habits
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(operation_uuid, device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT lower(hex(randomblob(16))), device_id, 'habit', COALESCE(OLD.uuid, CAST(OLD.id AS TEXT)), 'DELETE',
        json_object(
            'id', OLD.id, 'uuid', OLD.uuid, 'name', OLD.name,
            'description', OLD.description, 'question', OLD.question,
            'freq_num', OLD.freq_num, 'freq_den', OLD.freq_den,
            'type', OLD.type, 'category', OLD.category
        ),
        CAST(strftime('%s','now') AS INTEGER) * 1000
    FROM sync_local_state WHERE singleton_id = 1;
END;
