/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.io

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.io.UserFile

/**
 * A GenericImporter decides which implementation of AbstractImporter is able to
 * handle a given file and delegates to it the task of importing the data.
 */
@Inject
class GenericImporter(
    private val loopDBImporter: LoopDBImporter,
    rewireDBImporter: RewireDBImporter,
    tickmateDBImporter: TickmateDBImporter,
    habitBullCSVImporter: HabitBullCSVImporter,
    habitsCSVImporter: HabitsCSVImporter
) : AbstractImporter() {

    var importers: List<AbstractImporter> = listOf(
        loopDBImporter,
        rewireDBImporter,
        tickmateDBImporter,
        habitBullCSVImporter,
        habitsCSVImporter
    )

    val lastImportStage: String
        get() = loopDBImporter.lastImportStage

    fun reloadHabitListCache() {
        loopDBImporter.reloadHabitListCache()
    }

    override suspend fun canHandle(file: UserFile): Boolean {
        for (importer in importers) {
            if (importer.canHandle(file)) {
                return true
            }
        }
        return false
    }

    override suspend fun importHabitsFromFile(file: UserFile) =
        importHabitsFromFile(file, HabitImportMode.MERGE)

    suspend fun importHabitsFromFile(file: UserFile, mode: HabitImportMode) {
        // A backup file belongs to exactly one importer. Continuing through the
        // list makes later importers inspect an already-imported binary database;
        // the CSV importer would read the entire SQLite file as text and can OOM.
        for (importer in importers) {
            if (importer.canHandle(file)) {
                if (importer === loopDBImporter) {
                    loopDBImporter.importHabitsFromFile(file, mode)
                } else {
                    require(mode == HabitImportMode.MERGE) {
                        "覆盖恢复只支持十字习惯数据库备份"
                    }
                    importer.importHabitsFromFile(file)
                }
                return
            }
        }
    }
}
