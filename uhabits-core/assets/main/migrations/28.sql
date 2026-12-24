-- Durable local change journal for multi-device incremental sync.
-- Each device keeps its own append-only operation stream. Deletions are
-- represented explicitly as tombstones; absence is never interpreted as delete.

CREATE TABLE IF NOT EXISTS sync_local_state (
    singleton_id INTEGER PRIMARY KEY CHECK (singleton_id = 1),
    device_id TEXT NOT NULL,
    next_remote_poll_at INTEGER NOT NULL DEFAULT 0
);

INSERT OR IGNORE INTO sync_local_state(singleton_id, device_id)
VALUES (1, lower(hex(randomblob(16))));

CREATE TABLE IF NOT EXISTS sync_runtime_state (
    singleton_id INTEGER PRIMARY KEY CHECK (singleton_id = 1),
    suppress_capture INTEGER NOT NULL DEFAULT 0
);

INSERT OR IGNORE INTO sync_runtime_state(singleton_id, suppress_capture)
VALUES (1, 0);

CREATE TABLE IF NOT EXISTS sync_operations (
    operation_id INTEGER PRIMARY KEY AUTOINCREMENT,
    operation_uuid TEXT NOT NULL UNIQUE DEFAULT (lower(hex(randomblob(16)))),
    device_id TEXT NOT NULL,
    entity_type TEXT NOT NULL CHECK (entity_type IN ('habit', 'entry')),
    entity_key TEXT NOT NULL,
    action TEXT NOT NULL CHECK (action IN ('UPSERT', 'DELETE')),
    payload_json TEXT NOT NULL,
    created_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_sync_operations_device_id
ON sync_operations(device_id, operation_id);

CREATE INDEX IF NOT EXISTS idx_sync_operations_entity
ON sync_operations(entity_type, entity_key, operation_id);

CREATE TABLE IF NOT EXISTS sync_applied_operations (
    operation_uuid TEXT PRIMARY KEY,
    source_device_id TEXT NOT NULL,
    source_operation_id INTEGER NOT NULL,
    applied_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_sync_applied_source
ON sync_applied_operations(source_device_id, source_operation_id);

CREATE TABLE IF NOT EXISTS sync_peer_cursors (
    peer_device_id TEXT PRIMARY KEY,
    last_received_operation_id INTEGER NOT NULL DEFAULT 0,
    last_successful_sync_at INTEGER NOT NULL DEFAULT 0
);

ALTER TABLE sync_peer_cursors ADD COLUMN local_checkpoint_operation_id INTEGER NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS sync_habit_aliases (
    peer_device_id TEXT NOT NULL,
    remote_habit_uuid TEXT NOT NULL,
    local_habit_id INTEGER NOT NULL,
    created_at INTEGER NOT NULL,
    PRIMARY KEY(peer_device_id, remote_habit_uuid)
);

CREATE INDEX IF NOT EXISTS idx_sync_habit_alias_local
ON sync_habit_aliases(local_habit_id);

CREATE TABLE IF NOT EXISTS sync_conflicts (
    conflict_id TEXT PRIMARY KEY,
    entity_type TEXT NOT NULL,
    entity_key TEXT NOT NULL,
    local_operation_uuid TEXT,
    remote_operation_uuid TEXT,
    local_payload_json TEXT NOT NULL,
    remote_payload_json TEXT NOT NULL,
    conflict_kind TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RESOLVED_LOCAL', 'RESOLVED_REMOTE', 'DEFERRED')),
    resolution TEXT,
    created_at INTEGER NOT NULL,
    resolved_at INTEGER
);

ALTER TABLE sync_conflicts ADD COLUMN local_action TEXT;
ALTER TABLE sync_conflicts ADD COLUMN remote_action TEXT;
ALTER TABLE sync_conflicts ADD COLUMN remote_device_id TEXT;
ALTER TABLE sync_conflicts ADD COLUMN remote_operation_id INTEGER;

CREATE INDEX IF NOT EXISTS idx_sync_conflicts_status
ON sync_conflicts(status, created_at);

CREATE TRIGGER IF NOT EXISTS sync_habits_insert
AFTER INSERT ON Habits
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT device_id, 'habit', COALESCE(NEW.uuid, CAST(NEW.id AS TEXT)), 'UPSERT',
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

CREATE TRIGGER IF NOT EXISTS sync_habits_update
AFTER UPDATE ON Habits
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT device_id, 'habit', COALESCE(NEW.uuid, CAST(NEW.id AS TEXT)), 'UPSERT',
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

CREATE TRIGGER IF NOT EXISTS sync_habits_delete
AFTER DELETE ON Habits
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT device_id, 'habit', COALESCE(OLD.uuid, CAST(OLD.id AS TEXT)), 'DELETE',
        json_object('id', OLD.id, 'uuid', OLD.uuid, 'name', OLD.name),
        CAST(strftime('%s','now') AS INTEGER) * 1000
    FROM sync_local_state WHERE singleton_id = 1;
END;

CREATE TRIGGER IF NOT EXISTS sync_entries_insert
AFTER INSERT ON Repetitions
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT device_id, 'entry',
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
END;

CREATE TRIGGER IF NOT EXISTS sync_entries_update
AFTER UPDATE ON Repetitions
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT device_id, 'entry',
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
END;

CREATE TRIGGER IF NOT EXISTS sync_entries_delete
AFTER DELETE ON Repetitions
WHEN (SELECT suppress_capture FROM sync_runtime_state WHERE singleton_id = 1) = 0
BEGIN
    INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
    SELECT device_id, 'entry',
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


-- Seed the journal once so devices upgraded from older app versions can
-- contribute their existing habits and check-ins to a shared sync space.
INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
SELECT state.device_id, 'habit', COALESCE(h.uuid, CAST(h.id AS TEXT)), 'UPSERT',
    json_object(
        'id', h.id, 'uuid', h.uuid, 'name', h.name,
        'description', h.description, 'question', h.question,
        'freq_num', h.freq_num, 'freq_den', h.freq_den,
        'color', h.color, 'position', h.position,
        'reminder_hour', h.reminder_hour, 'reminder_min', h.reminder_min,
        'reminder_days', h.reminder_days, 'highlight', h.highlight,
        'archived', h.archived, 'type', h.type,
        'target_value', h.target_value, 'target_type', h.target_type,
        'unit', h.unit, 'category', h.category
    ),
    CAST(strftime('%s','now') AS INTEGER) * 1000
FROM Habits h CROSS JOIN sync_local_state state
WHERE state.singleton_id = 1;

INSERT INTO sync_operations(device_id, entity_type, entity_key, action, payload_json, created_at)
SELECT state.device_id, 'entry',
    COALESCE(h.uuid, CAST(r.habit AS TEXT)) || ':' || CAST(r.timestamp AS TEXT),
    'UPSERT',
    json_object(
        'habit_id', r.habit,
        'habit_uuid', h.uuid,
        'timestamp', r.timestamp,
        'value', r.value,
        'notes', r.notes
    ),
    CAST(strftime('%s','now') AS INTEGER) * 1000
FROM Repetitions r
LEFT JOIN Habits h ON h.id = r.habit
CROSS JOIN sync_local_state state
WHERE state.singleton_id = 1;
