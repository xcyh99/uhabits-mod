# Full-app backup module rules

This document governs the portable `.uhabitsbackup` format only. It does not change the legacy database export, database import, or WebDAV database synchronization paths.

## One full-backup pipeline

- Local manual backup and local automatic backup both use `FullBackupManager.createBackup()`.
- WebDAV full-backup upload uses the same `FullBackupManager.createBackup()`.
- Local restore and validation of downloaded WebDAV archives use `FullBackupManager.inspectBackup()` and the same restore pipeline.
- WebDAV settings-only backup remains a separate, intentionally limited feature.

The main SQLite database is a core payload managed directly by `FullBackupManager`. Data stored in the existing main database is therefore included without adding another module.

## When a feature needs a module

Every feature change must first identify where its persistent data lives:

1. Data in the main SQLite database is already included.
2. Data in AndroidX default shared preferences is already included by the `app_preferences` module, except device-local values.
3. Data in a separate SharedPreferences file, JSON file, or other persistent store must be represented by a `FullBackupModule` and added to `FullBackupModuleRegistry.create()`.
4. Pure in-memory state and Android Launcher-owned layout are not app-persisted data and are not portable backup payloads.

A module must declare:
- a stable unique `id`;
- stable archive `entries` paths;
- `export` and `validate` logic;
- a pre-restore `snapshot`;
- `restore` and `rollback` logic.

The manager automatically includes registered module payloads in the archive, SHA-256 checksums, manifest, validation, restore staging, and failure rollback. A module must not modify the live app data during export or validation.

## Backup scope and completeness

Archives declare the `portable_app_data` scope. `module_manifest_version: 1` archives are checked against the modules they declared when created; optional modules introduced in later app versions may be absent. `module_manifest_version: 2` and later archives are checked against the modules registered by the creating app version. Each later manifest version records newly added required modules, so older complete archives remain restorable while new archives must include all modules available when they were created.

The portable scope includes app-owned records and settings, including the main habit database and registered configuration modules. It deliberately excludes photos and other media files, image thumbnails, weather forecast cache, temporary files, logs, and device-local permissions/secrets. A picture-widget source URI may be retained as a configuration reference, but the referenced image bytes and external URI grants are not portable.

- Diagnostic traces are strictly device-local and are not backed up. Both the operation-center log screen and the desktop-widget maintenance screen use the same `ComboWidgetTrace` file (`filesDir/combo_widget_trace.log`); this file is not a registered backup module and is never copied into the archive. Its independent `diagnostic_trace_settings` SharedPreferences file (including the recording-enabled switch state) is also excluded; only AndroidX default shared preferences are exported by `app_preferences`.

## Compatibility rules

- A newly added module is optional by default: leave `requiredEntries` empty unless a deliberate format migration makes it mandatory.
- Existing core modules that every supported archive must contain explicitly declare their entries as required.
- If any entry of a multi-entry module is present, all of that module's entries must be present.
- Keep the archive format version when adding optional modules. Increment `module_manifest_version` when changing the completeness contract; version 1 archives remain valid if they omit modules added later.
- Unknown module IDs or payload paths are rejected rather than silently restoring only part of a newer backup.
- Device-bound secrets, SAF folder grants, and ringtone URIs remain device-local. Floating-clock window coordinates and each clock's visibility are included in the full backup and restored as saved. When restoring to a device with a different screen size, a saved coordinate may need to be repositioned by the user.

## Restore safety

Before applying a restore, the manager validates the archive and stages it. Before changing live data, it snapshots every module that will be restored. If database or module restoration fails, it attempts to restore the database and module snapshots and keeps the staged archive for retry.

## Current registered modules

The current registry includes:

- `time_records`: separate time-record data.
- `time_record_widget_links`: time-record widget association settings.
- `picture_widget_configurations`: picture-widget settings, click targets, split ratios, display mode and source URI references. Image files and thumbnails are not copied into the archive.
- `habit_widget_configurations`: habit-widget configuration.
- `simple_widget_instances`: app-managed widget instance metadata.
- `weather_homepage_cities`: weather homepage city list, manual ordering, selected city, manual default city and per-city forecast-day overrides.
- `weather_manual_location`: desktop weather widget's manually selected city and coordinates; forecast JSON, request metadata and timestamps remain transient local cache.
- `big_clock_state`: all persisted big-clock settings and state, including all three groups for clock/up/down, fullscreen row styling and layout, native/smart adaptation, touch actions, pause markers and symbol history, watermark, city/target histories, and desktop-widget settings. Portable exports freeze running timers at their current elapsed/remaining values; restored timers are paused. Older version-1 big-clock payloads remain supported.
- `big_clock_fullscreen_profiles`: all saved fullscreen appearance profiles and their names.
- `floating_timer_multi`: complete global and per-floating-clock settings, including appearance, typography, sizing, interaction, mode/group configuration, window coordinates, and each clock's visibility. These values are preserved and restored as saved.
- `desktop_widget_refresh_settings`: selected daily, install, boot and manual desktop-widget refresh modes, plus install/boot delay values from the dedicated `desktop_widget_refresh_settings` SharedPreferences file.
- `app_preferences`: serializable values from AndroidX default shared preferences, except device-local values.
- `detail_page_sections`: global project detail-page section visibility and ordering from the separate `detail_habit_navigation` SharedPreferences file.
- `feature_settings`: counter values and settings, long-light widget color/opacity, puzzle-game sound setting, and portable long-light preferences (`last_mode`, `last_duration`, `auto_stop_screen_off`). Active long-light mode, timer end time, and original system screen-off timeout remain device/runtime-local.
- `floating_timer`: complete legacy floating-timer settings and portable timer mode/remaining or elapsed value, including its saved screen coordinates; portable restores are paused.

The main SQLite database is included separately by `FullBackupManager`. Photos, thumbnails, forecast caches, temporary files and logs are not added as backup payloads. Device-bound secrets, SAF folder grants and ringtone URIs remain local; floating-clock coordinates and visibility are backed up.

The desktop doodle currently has no persisted drawing history to back up. Android Launcher widget placement is owned by the Launcher and is not portable app data.
