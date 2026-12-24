package org.isoron.uhabits.core.sync

/**
 * Three-way full-snapshot merge.
 *
 * The base is the last common full snapshot for a device pair. Comparing both
 * current snapshots with that base distinguishes an actual deletion from a
 * record that simply was not present in the other device's latest snapshot.
 * No operation journal, trigger, or per-row incremental log is required.
 */
data class ThreeWaySyncConflict(
    val id: String,
    val entity: String,
    val key: String,
    val reason: String,
    val localPresent: Boolean,
    val remotePresent: Boolean
)

data class ThreeWaySyncPlan(
    val automaticallyMerged: TwoWaySyncMergeProjection.Snapshot,
    val conflicts: List<ThreeWaySyncConflict>
) {
    val canApplyWithoutChoices: Boolean get() = conflicts.isEmpty()
}

data class ThreeWaySyncChoice(
    val conflictId: String,
    val keep: SyncConflictSide
)

object ThreeWaySyncPlanner {
    fun build(
        base: TwoWaySyncMergeProjection.Snapshot,
        local: TwoWaySyncMergeProjection.Snapshot,
        remote: TwoWaySyncMergeProjection.Snapshot
    ): ThreeWaySyncPlan {
        val baseHabits = uniqueBy(base.habits, { it.uuid }, "base habits")
        val localHabits = uniqueBy(local.habits, { it.uuid }, "local habits")
        val remoteHabits = uniqueBy(remote.habits, { it.uuid }, "remote habits")
        val baseEntries = uniqueBy(base.entries, { it.habitUuid to it.dayKey }, "base entries")
        val localEntries = uniqueBy(local.entries, { it.habitUuid to it.dayKey }, "local entries")
        val remoteEntries = uniqueBy(remote.entries, { it.habitUuid to it.dayKey }, "remote entries")

        val conflicts = mutableListOf<ThreeWaySyncConflict>()
        val mergedHabits = mutableListOf<SyncHabitIdentity>()
        val habitKeys = (baseHabits.keys + localHabits.keys + remoteHabits.keys).toSortedSet()
        for (key in habitKeys) {
            val merged = mergeHabit(
                key, baseHabits[key], localHabits[key], remoteHabits[key], conflicts
            )
            if (merged != null) mergedHabits += merged
        }

        val mergedEntries = mutableListOf<SyncEntryIdentity>()
        val entryKeys = (baseEntries.keys + localEntries.keys + remoteEntries.keys)
            .toSortedSet(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
        for (key in entryKeys) {
            val b = baseEntries[key]
            val l = localEntries[key]
            val r = remoteEntries[key]
            val chosen = when {
                l == r -> l
                l == b -> r
                r == b -> l
                else -> {
                    conflicts += conflict(
                        "entry:${key.first}:${key.second}", "entry",
                        "${key.first}|${key.second}",
                        if (l == null || r == null) "一台设备删除了打卡，另一台设备同时修改了这条打卡"
                        else "两台设备同时修改了同一天的打卡内容",
                        l != null, r != null
                    )
                    null
                }
            }
            if (chosen != null) mergedEntries += chosen
        }

        // A deletion of a habit must not silently orphan a new check-in from
        // the other side. Mark that check-in as a conflict instead.
        val mergedHabitIds = mergedHabits.mapTo(HashSet()) { it.uuid }
        val orphaned = mergedEntries.filter { it.habitUuid !in mergedHabitIds }
        orphaned.forEach { entry ->
            mergedEntries.remove(entry)
            val id = "entry:${entry.habitUuid}:${entry.dayKey}"
            if (conflicts.none { it.id == id }) {
                conflicts += conflict(
                    id, "entry", "${entry.habitUuid}|${entry.dayKey}",
                    "习惯删除与新增打卡发生关联冲突",
                    localEntries.containsKey(entry.habitUuid to entry.dayKey),
                    remoteEntries.containsKey(entry.habitUuid to entry.dayKey)
                )
            }
        }

        return ThreeWaySyncPlan(
            automaticallyMerged = TwoWaySyncMergeProjection.Snapshot(
                habits = mergedHabits.sortedBy { it.uuid },
                entries = mergedEntries.sortedWith(
                    compareBy<SyncEntryIdentity> { it.habitUuid }.thenBy { it.dayKey }
                )
            ),
            conflicts = conflicts.distinctBy { it.id }.sortedBy { it.id }
        )
    }

    private fun mergeHabit(
        uuid: String,
        base: SyncHabitIdentity?,
        local: SyncHabitIdentity?,
        remote: SyncHabitIdentity?,
        conflicts: MutableList<ThreeWaySyncConflict>
    ): SyncHabitIdentity? {
        when {
            local == remote -> return local
            local == base -> return remote
            remote == base -> return local
            local == null || remote == null -> {
                conflicts += conflict(
                    "habit:$uuid", "habit", uuid,
                    if (local == null || remote == null) "一台设备删除了习惯，另一台设备同时修改了它"
                    else "两台设备同时修改了同一习惯",
                    local != null, remote != null
                )
                return null
            }
        }

        // Both devices changed the same habit. Merge non-overlapping setting
        // fields independently; only fields changed differently on both sides
        // become user-selectable conflicts.
        if (base == null || base.settings.isEmpty() ||
            local.settings.isEmpty() || remote.settings.isEmpty()
        ) {
            conflicts += conflict(
                "habit:$uuid", "habit", uuid,
                "两台设备同时修改了同一习惯，当前快照缺少字段级基准",
                true, true
            )
            return null
        }

        val mergedSettings = linkedMapOf<String, String>()
        val fields = (base.settings.keys + local.settings.keys + remote.settings.keys).toSortedSet()
        for (field in fields) {
            val b = base.settings[field]
            val l = local.settings[field]
            val r = remote.settings[field]
            val chosen = when {
                l == r -> l
                l == b -> r
                r == b -> l
                else -> {
                    conflicts += conflict(
                        "habit-field:$uuid:$field", "habit_field", "$uuid|$field",
                        "同一习惯的“$field”字段在两台设备上被分别修改",
                        true, true
                    )
                    b
                }
            }
            if (chosen != null) mergedSettings[field] = chosen
        }

        val displayName = mergedSettings["name"] ?: local.displayName
        return SyncHabitIdentity(
            uuid = uuid,
            matchKey = displayName.trim().lowercase(),
            displayName = displayName,
            settingsFingerprint = settingsFingerprint(mergedSettings),
            settings = mergedSettings
        )
    }

    /**
     * Applies explicit per-conflict choices. A deleted record is represented
     * by absence on the selected side, so delete-vs-edit is resolved without
     * inventing a replacement row. Every conflict must be selected exactly once.
     */
    fun resolve(
        plan: ThreeWaySyncPlan,
        local: TwoWaySyncMergeProjection.Snapshot,
        remote: TwoWaySyncMergeProjection.Snapshot,
        choices: List<ThreeWaySyncChoice>
    ): TwoWaySyncMergeProjection.Snapshot {
        val required = plan.conflicts.map { it.id }.toSet()
        val supplied = choices.map { it.conflictId }
        require(supplied.size == supplied.toSet().size) { "同一项同步冲突不能重复选择" }
        require(supplied.toSet() == required) { "每一项同步冲突都必须明确选择保留本机或另一设备版本" }

        val habits = plan.automaticallyMerged.habits.associateBy { it.uuid }.toMutableMap()
        val entries = plan.automaticallyMerged.entries.associateBy { it.habitUuid to it.dayKey }.toMutableMap()
        val localHabits = local.habits.associateBy { it.uuid }
        val remoteHabits = remote.habits.associateBy { it.uuid }
        val localEntries = local.entries.associateBy { it.habitUuid to it.dayKey }
        val remoteEntries = remote.entries.associateBy { it.habitUuid to it.dayKey }
        val choiceById = choices.associateBy { it.conflictId }

        for (conflict in plan.conflicts) {
            val keepLocal = choiceById.getValue(conflict.id).keep == SyncConflictSide.LOCAL
            when (conflict.entity) {
                "habit" -> {
                    val selected = if (keepLocal) localHabits[conflict.key] else remoteHabits[conflict.key]
                    if (selected == null) habits.remove(conflict.key)
                    else habits[conflict.key] = selected
                }
                "habit_field" -> {
                    val parts = conflict.key.split("|", limit = 2)
                    require(parts.size == 2) { "习惯字段冲突标识无效" }
                    val uuid = parts[0]
                    val field = parts[1]
                    val localValue = localHabits[uuid]?.settings?.get(field)
                    val remoteValue = remoteHabits[uuid]?.settings?.get(field)
                    val selectedValue = if (keepLocal) localValue else remoteValue
                    val current = habits[uuid]
                        ?: localHabits[uuid] ?: remoteHabits[uuid]
                        ?: error("找不到发生字段冲突的习惯：$uuid")
                    val settings = current.settings.toMutableMap()
                    if (selectedValue == null) settings.remove(field) else settings[field] = selectedValue
                    val displayName = settings["name"] ?: current.displayName
                    habits[uuid] = current.copy(
                        matchKey = displayName.trim().lowercase(),
                        displayName = displayName,
                        settingsFingerprint = settingsFingerprint(settings),
                        settings = settings
                    )
                }
                "entry" -> {
                    val parts = conflict.key.split("|", limit = 2)
                    require(parts.size == 2) { "打卡冲突标识无效" }
                    val key = parts[0] to parts[1]
                    val selected = if (keepLocal) localEntries[key] else remoteEntries[key]
                    if (selected == null) entries.remove(key)
                    else entries[key] = selected
                }
                else -> error("未知的同步冲突类型：${conflict.entity}")
            }
        }

        val habitIds = habits.keys
        require(entries.values.all { it.habitUuid in habitIds }) {
            "冲突选择导致打卡记录关联到已删除的习惯，请重新选择"
        }
        return TwoWaySyncMergeProjection.Snapshot(
            habits = habits.values.sortedBy { it.uuid },
            entries = entries.values.sortedWith(
                compareBy<SyncEntryIdentity> { it.habitUuid }.thenBy { it.dayKey }
            )
        )
    }

    private fun settingsFingerprint(settings: Map<String, String>): String =
        settings.entries.sortedBy { it.key }.joinToString(separator = "") {
            "${it.key.length}:${it.key}${it.value.length}:${it.value}"
        }

    private fun conflict(
        id: String,
        entity: String,
        key: String,
        reason: String,
        localPresent: Boolean,
        remotePresent: Boolean
    ) = ThreeWaySyncConflict(id, entity, key, reason, localPresent, remotePresent)

    private fun <K, V> uniqueBy(
        values: List<V>,
        keyOf: (V) -> K,
        label: String
    ): Map<K, V> {
        val result = LinkedHashMap<K, V>()
        values.forEach { value ->
            require(!result.containsKey(keyOf(value))) { "$label contains duplicate keys" }
            result[keyOf(value)] = value
        }
        return result
    }
}
