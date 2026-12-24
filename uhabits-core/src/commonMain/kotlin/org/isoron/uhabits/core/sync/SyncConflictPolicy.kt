package org.isoron.uhabits.core.sync

/**
 * User-selected policy for resolving differences found during device sync.
 *
 * This policy only classifies a merge plan. It never writes data and never
 * chooses a winner for conflicting edits.
 */
enum class SyncConflictMode(val storedValue: String) {
    SMART_AUTO("smart_auto"),
    MANUAL_CONFIRM("manual_confirm"),
    CONSERVATIVE("conservative");

    companion object {
        fun fromStoredValue(value: String?): SyncConflictMode =
            values().firstOrNull { it.storedValue == value } ?: SMART_AUTO
    }
}

data class SyncConflictPolicyDecision(
    val automaticAdditions: Int,
    val additionsRequiringConfirmation: Int,
    val identicalEntriesToDeduplicate: Int,
    val entryConflictsRequiringChoice: Int,
    val habitSettingsConflictsRequiringChoice: Int,
    val legacyMatchesRequiringChoice: Int
) {
    val requiresUserAction: Boolean
        get() = additionsRequiringConfirmation > 0 ||
            entryConflictsRequiringChoice > 0 ||
            habitSettingsConflictsRequiringChoice > 0 ||
            legacyMatchesRequiringChoice > 0
}

/**
 * Converts a symmetric snapshot plan into safe actions for the selected mode.
 *
 * SMART_AUTO automatically accepts independent additions, while keeping
 * conflicting edits and ambiguous legacy matches for the user.
 * MANUAL_CONFIRM asks before applying any non-identical additions.
 * CONSERVATIVE only auto-applies check-ins belonging to already-matched
 * habits; creating a new habit requires confirmation.
 */
object SyncConflictPolicy {
    fun evaluate(
        plan: TwoWaySyncPlan,
        mode: SyncConflictMode
    ): SyncConflictPolicyDecision {
        val localByMatchKey = plan.localOnlyHabits
            .filter { it.matchKey.isNotBlank() }
            .groupBy { it.matchKey }
        val remoteByMatchKey = plan.remoteOnlyHabits
            .filter { it.matchKey.isNotBlank() }
            .groupBy { it.matchKey }
        val sharedLegacyKeys = localByMatchKey.keys.intersect(remoteByMatchKey.keys)
        val ambiguousHabitUuids = buildSet {
            plan.possibleLegacyMatches.forEach {
                add(it.localUuid)
                add(it.remoteUuid)
            }
            sharedLegacyKeys.forEach { key ->
                addAll(localByMatchKey[key].orEmpty().map { it.uuid })
                addAll(remoteByMatchKey[key].orEmpty().map { it.uuid })
            }
        }

        val allAdditions = plan.totalLocalAdditions + plan.totalRemoteAdditions
        val safeIndependentAdditions =
            plan.localOnlyHabits.count { it.uuid !in ambiguousHabitUuids } +
                plan.remoteOnlyHabits.count { it.uuid !in ambiguousHabitUuids } +
                plan.localOnlyEntries.count { it.habitUuid !in ambiguousHabitUuids } +
                plan.remoteOnlyEntries.count { it.habitUuid !in ambiguousHabitUuids } +
                plan.localEntriesForNewHabits.count { it.habitUuid !in ambiguousHabitUuids } +
                plan.remoteEntriesForNewHabits.count { it.habitUuid !in ambiguousHabitUuids }

        val conservativeSafeAdditions =
            plan.localOnlyEntries.size + plan.remoteOnlyEntries.size

        val automatic = when (mode) {
            SyncConflictMode.SMART_AUTO -> safeIndependentAdditions
            SyncConflictMode.MANUAL_CONFIRM -> 0
            SyncConflictMode.CONSERVATIVE -> conservativeSafeAdditions
        }.coerceAtMost(allAdditions)

        return SyncConflictPolicyDecision(
            automaticAdditions = automatic,
            additionsRequiringConfirmation = (allAdditions - automatic).coerceAtLeast(0),
            identicalEntriesToDeduplicate = plan.identicalEntries,
            entryConflictsRequiringChoice = plan.conflictingEntries.size,
            habitSettingsConflictsRequiringChoice = plan.conflictingHabitSettings.size,
            legacyMatchesRequiringChoice = ambiguousHabitUuids.size
        )
    }
}
