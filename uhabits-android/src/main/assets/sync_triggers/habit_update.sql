CREATE TRIGGER IF NOT EXISTS sync_habits_update
AFTER UPDATE ON Habits
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(operation_uuid, device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT lower(hex(randomblob(16))), device_id, 'habit', COALESCE(NEW.uuid, CAST(NEW.id AS TEXT)), 'UPSERT',
        json_object(
            'id', NEW.id, 'uuid', NEW.uuid, 'name', NEW.name,
            'description', NEW.description, 'question', NEW.question,
            'freq_num', NEW.freq_num, 'freq_den', NEW.freq_den,
            'color', NEW.color, 'position', NEW.position,
            'reminder_hour', NEW.reminder_hour, 'reminder_min', NEW.reminder_min,
            'reminder_days', NEW.reminder_days, 'highlight', NEW.highlight,
            'archived', NEW.archived, 'type', NEW.type,
            'target_value', NEW.target_value, 'target_type', NEW.target_type,
            'unit', NEW.unit, 'category', NEW.category
        ),
        CAST(strftime('%s','now') AS INTEGER) * 1000
    FROM sync_local_state WHERE singleton_id = 1;
END;
