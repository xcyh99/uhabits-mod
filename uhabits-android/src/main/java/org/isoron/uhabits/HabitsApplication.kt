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

package org.isoron.uhabits

import android.app.Application
import android.content.Context
import android.util.Log
import org.isoron.platform.time.computeToday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.platform.time.setToday
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.database.UnsupportedDatabaseVersionException
import org.isoron.uhabits.core.reminders.ReminderScheduler
import org.isoron.uhabits.core.ui.NotificationTray
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.database.FullBackupManager
import org.isoron.uhabits.widgets.TimeRecordWidgetProvider
import org.isoron.uhabits.utils.WebDavCredentialsStore
import org.isoron.uhabits.widgets.WidgetUpdater
import org.isoron.uhabits.notifications.StatusBarDaysNotifier
import java.io.File

/**
 * The Android application for Loop Habit Tracker.
 */
class HabitsApplication : Application() {

    private lateinit var context: Context
    private lateinit var widgetUpdater: WidgetUpdater
    private lateinit var reminderScheduler: ReminderScheduler
    private lateinit var notificationTray: NotificationTray

    override fun onCreate() {
        super.onCreate()
        context = this

        // Migrate any legacy plaintext WebDAV credentials into Android Keystore-backed storage.
        runCatching { WebDavCredentialsStore(context).load() }

        if (isTestMode()) {
            val db = DatabaseUtils.getDatabaseFile(context)
            if (db.exists()) db.delete()
        }

        // Apply a staged full restore before SQLite opens the live database.
        runCatching { FullBackupManager(context).applyPendingRestoreIfPresent() }
            .onFailure { Log.e("HabitsApplication", "Pending full backup restore failed", it) }

        try {
            DatabaseUtils.initializeDatabase(context)
        } catch (e: UnsupportedDatabaseVersionException) {
            val db = DatabaseUtils.getDatabaseFile(context)
            db.renameTo(File(db.absolutePath + ".invalid"))
            DatabaseUtils.initializeDatabase(context)
        }

        val db = DatabaseUtils.getDatabaseFile(this)
        HabitsApplication.component = HabitsApplicationComponent::class.create(
            appContext = context,
            dbFile = db
        )

        val prefs = component.preferences
        // Any preview left by a previous process is interrupted and must be discarded
        // before the first Activity or widget reads the effective parameter.
        prefs.recoverInterruptedHistoryChartWhiteWeightPreview()
        prefs.recoverInterruptedCheckmarkWhiteWeightPreview()
        prefs.lastAppVersion = BuildConfig.VERSION_CODE

        setToday(computeToday(component.preferences.midnightDelayHours, 0))
        setFirstWeekday(prefs.firstWeekday)

        val habitList = component.habitList
        // Habit statistics only need a full startup recomputation when the logical
        // day or app data/model version changes. Recomputing every habit on every
        // process recreation makes widget restoration unnecessarily slow.
        val startupCache = getSharedPreferences("startup_optimization", Context.MODE_PRIVATE)
        val logicalToday = getToday()
        val lastRecomputedDay = startupCache.getString("last_habit_recompute_day", null)
        val lastRecomputedVersion = startupCache.getInt("last_habit_recompute_version", -1)
        val shouldRecomputeHabits =
            lastRecomputedDay != logicalToday.toString() ||
                lastRecomputedVersion != BuildConfig.VERSION_CODE
        val recomputeStartedAt = android.os.SystemClock.elapsedRealtime()
        if (shouldRecomputeHabits) {
            for (h in habitList) h.recompute()
            startupCache.edit()
                .putString("last_habit_recompute_day", logicalToday.toString())
                .putInt("last_habit_recompute_version", BuildConfig.VERSION_CODE)
                .apply()
        }
        Log.i(
            "HabitsApplication",
            "Startup habit recompute ${if (shouldRecomputeHabits) "completed" else "skipped"} " +
                "habits=${habitList.size()} elapsedMs=${android.os.SystemClock.elapsedRealtime() - recomputeStartedAt} " +
                "logicalDay=$logicalToday"
        )

        widgetUpdater = component.widgetUpdater.apply {
            startListening()
            scheduleStartDayWidgetUpdate()
        }

        reminderScheduler = component.reminderScheduler
        reminderScheduler.startListening()

        notificationTray = component.notificationTray
        notificationTray.startListening()

        val taskRunner = component.taskRunner
        taskRunner.execute {
            reminderScheduler.scheduleAll()
            // The launcher keeps widget instances while the app process may be recreated.
            // A blanket refresh here rebinds every multi-habit RemoteViews collection,
            // causing the home screen to show a partial stack while cards reload.
            // ListHabitsActivity.onResume() performs the appropriate refresh when the
            // user opens the app, including a full refresh if the logical day changed.
            TimeRecordWidgetProvider.updateAll(this)
            StatusBarDaysNotifier.update(this)
        }
    }


    /**
     * Refreshes the app-wide logical date after returning from background.
     * Derived habit statistics must be recomputed when the logical day changes;
     * otherwise charts can remain one day behind while headers show the new date.
     */
    fun refreshTodayIfNeeded(): Boolean {
        val nextToday = computeToday(component.preferences.midnightDelayHours, 0)
        if (nextToday == getToday()) return false
        setToday(nextToday)
        component.habitList.toList().forEach { it.recompute() }
        return true
    }

    override fun onTerminate() {
        reminderScheduler.stopListening()
        widgetUpdater.stopListening()
        notificationTray.stopListening()
        super.onTerminate()
    }

    val component: HabitsApplicationComponent
        get() = HabitsApplication.component

    companion object {
        lateinit var component: HabitsApplicationComponent

        fun isTestMode(): Boolean {
            return try {
                Class.forName("org.isoron.uhabits.BaseAndroidTest")
                true
            } catch (e: ClassNotFoundException) {
                false
            }
        }
    }
}
