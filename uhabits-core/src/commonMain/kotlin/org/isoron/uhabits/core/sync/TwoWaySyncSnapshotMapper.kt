package org.isoron.uhabits.core.sync

import org.isoron.uhabits.core.database.EntryData
import org.isoron.uhabits.core.database.HabitData
import org.isoron.uhabits.core.models.Entry

/**
 * Converts database rows into portable sync identities.
 *
 * Local numeric database IDs are used only to associate repetitions with a
 * habit inside the same snapshot. They are never included in cross-device keys.
 */
object TwoWaySyncSnapshotMapper {
    fun habits(rows: List<HabitData>): List<SyncHabitIdentity> {
        require(rows.all { it.uuid?.isNotBlank() == true }) {
            "A habit has no UUID; sync must stop rather than guess its identity"
        }
        require(rows.all { it.id != null }) {
            "A habit has no local database ID"
        }
        return rows.map { row ->
            val uuid = row.uuid!!
            val settings = linkedMapOf(
                "name" to row.name,
                "description" to row.description,
                "question" to row.question,
                "freqNum" to row.freqNum.toString(),
                "freqDen" to row.freqDen.toString(),
                "color" to row.color.toString(),
                "reminderHour" to (row.reminderHour?.toString() ?: "null"),
                "reminderMin" to (row.reminderMin?.toString() ?: "null"),
                "reminderDays" to row.reminderDays.toString(),
                "highlight" to row.highlight.toString(),
                "archived" to row.archived.toString(),
                "type" to row.type.toString(),
                "targetValue" to row.targetValue.toString(),
                "targetType" to row.targetType.toString(),
                "unit" to row.unit,
                "category" to row.category
            )
            SyncHabitIdentity(
                uuid = uuid,
                matchKey = row.name.trim().lowercase(),
                displayName = row.name,
                settingsFingerprint = settings.entries.sortedBy { it.key }.joinToString(separator = "") {\n                    "${'
                settings = settings
            )
        }
    }

    fun entries(
        habitRows: List<HabitData>,
        entryRows: List<EntryData>
    ): List<SyncEntryIdentity> {
        val uuidByLocalId = habitRows.associate { row ->
            val id = row.id ?: error("A habit has no local database ID")
            val uuid = row.uuid?.takeIf { it.isNotBlank() }
                ?: error("A habit has no UUID; sync must stop rather than guess its identity")
            id to uuid
        }
        return entryRows.mapNotNull { row ->
            val habitId = row.habitId ?: error("A repetition has no habit ID")
            val habitUuid = uuidByLocalId[habitId]
                ?: error("A repetition refers to a habit missing from this snapshot")
            if (row.value == Entry.UNKNOWN) {
                null
            } else {
                SyncEntryIdentity(
                    habitUuid = habitUuid,
                    dayKey = SyncDayKey.fromTimestamp(row.timestamp),
                    value = row.value,
                    notes = row.notes
                )
            }
        }
    }

    private fun fingerprint(vararg parts: String): String =
        parts.joinToString(separator = "") { "${it.length}:$it" }
}
}{it.key.length}:${'
                settings = settings
            )
        }
    }

    fun entries(
        habitRows: List<HabitData>,
        entryRows: List<EntryData>
    ): List<SyncEntryIdentity> {
        val uuidByLocalId = habitRows.associate { row ->
            val id = row.id ?: error("A habit has no local database ID")
            val uuid = row.uuid?.takeIf { it.isNotBlank() }
                ?: error("A habit has no UUID; sync must stop rather than guess its identity")
            id to uuid
        }
        return entryRows.mapNotNull { row ->
            val habitId = row.habitId ?: error("A repetition has no habit ID")
            val habitUuid = uuidByLocalId[habitId]
                ?: error("A repetition refers to a habit missing from this snapshot")
            if (row.value == Entry.UNKNOWN) {
                null
            } else {
                SyncEntryIdentity(
                    habitUuid = habitUuid,
                    dayKey = SyncDayKey.fromTimestamp(row.timestamp),
                    value = row.value,
                    notes = row.notes
                )
            }
        }
    }

    private fun fingerprint(vararg parts: String): String =
        parts.joinToString(separator = "") { "${it.length}:$it" }
}
}{it.key}${'
                settings = settings
            )
        }
    }

    fun entries(
        habitRows: List<HabitData>,
        entryRows: List<EntryData>
    ): List<SyncEntryIdentity> {
        val uuidByLocalId = habitRows.associate { row ->
            val id = row.id ?: error("A habit has no local database ID")
            val uuid = row.uuid?.takeIf { it.isNotBlank() }
                ?: error("A habit has no UUID; sync must stop rather than guess its identity")
            id to uuid
        }
        return entryRows.mapNotNull { row ->
            val habitId = row.habitId ?: error("A repetition has no habit ID")
            val habitUuid = uuidByLocalId[habitId]
                ?: error("A repetition refers to a habit missing from this snapshot")
            if (row.value == Entry.UNKNOWN) {
                null
            } else {
                SyncEntryIdentity(
                    habitUuid = habitUuid,
                    dayKey = SyncDayKey.fromTimestamp(row.timestamp),
                    value = row.value,
                    notes = row.notes
                )
            }
        }
    }

    private fun fingerprint(vararg parts: String): String =
        parts.joinToString(separator = "") { "${it.length}:$it" }
}
}{it.value.length}:${'
                settings = settings
            )
        }
    }

    fun entries(
        habitRows: List<HabitData>,
        entryRows: List<EntryData>
    ): List<SyncEntryIdentity> {
        val uuidByLocalId = habitRows.associate { row ->
            val id = row.id ?: error("A habit has no local database ID")
            val uuid = row.uuid?.takeIf { it.isNotBlank() }
                ?: error("A habit has no UUID; sync must stop rather than guess its identity")
            id to uuid
        }
        return entryRows.mapNotNull { row ->
            val habitId = row.habitId ?: error("A repetition has no habit ID")
            val habitUuid = uuidByLocalId[habitId]
                ?: error("A repetition refers to a habit missing from this snapshot")
            if (row.value == Entry.UNKNOWN) {
                null
            } else {
                SyncEntryIdentity(
                    habitUuid = habitUuid,
                    dayKey = SyncDayKey.fromTimestamp(row.timestamp),
                    value = row.value,
                    notes = row.notes
                )
            }
        }
    }

    private fun fingerprint(vararg parts: String): String =
        parts.joinToString(separator = "") { "${it.length}:$it" }
}
}{it.value}"\n                },
                settings = settings
            )
        }
    }

    fun entries(
        habitRows: List<HabitData>,
        entryRows: List<EntryData>
    ): List<SyncEntryIdentity> {
        val uuidByLocalId = habitRows.associate { row ->
            val id = row.id ?: error("A habit has no local database ID")
            val uuid = row.uuid?.takeIf { it.isNotBlank() }
                ?: error("A habit has no UUID; sync must stop rather than guess its identity")
            id to uuid
        }
        return entryRows.mapNotNull { row ->
            val habitId = row.habitId ?: error("A repetition has no habit ID")
            val habitUuid = uuidByLocalId[habitId]
                ?: error("A repetition refers to a habit missing from this snapshot")
            if (row.value == Entry.UNKNOWN) {
                null
            } else {
                SyncEntryIdentity(
                    habitUuid = habitUuid,
                    dayKey = SyncDayKey.fromTimestamp(row.timestamp),
                    value = row.value,
                    notes = row.notes
                )
            }
        }
    }

    private fun fingerprint(vararg parts: String): String =
        parts.joinToString(separator = "") { "${it.length}:$it" }
}
