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
import android.os.Handler
import android.os.Looper
import android.content.Context
import android.util.Log
import org.isoron.platform.time.computeToday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.platform.time.setToday
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.database.UnsupportedDatabaseVersionException
import org.isoron.uhabits.core.models.Habit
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
        // Keep a durable marker so the first foreground Activity can refresh launcher
        // widgets after the restored database and application component are fully ready.
        val restoredFromFullBackup = runCatching {
            FullBackupManager(context).applyPendingRestoreIfPresent()
        }.onFailure {
            Log.e("HabitsApplication", "Pending full backup restore failed", it)
        }.getOrDefault(false)
        if (restoredFromFullBackup) {
            runCatching {
                File(context.filesDir, "pending_full_restore_widget_refresh").writeText("pending")
            }.onFailure {
                Log.e("HabitsApplication", "Could not persist full-restore widget refresh marker", it)
            }
        }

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
        for (habit in habitList) recomputeHabitStatistics(habit)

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
            // Keep the ordinary cold-start path lightweight. Full-restore refresh is
            // handled separately below, after the database and application component
            // are ready, using the same simplified updater path as manual refresh.
            TimeRecordWidgetProvider.updateAll(this)
            StatusBarDaysNotifier.update(this)
        }

        // Refresh automatically in the background after restore. A single early
        // broadcast can race launcher/RemoteViews startup, so submit the same simple
        // refresh sequence several times while the durable marker remains present.
        // This does not require the user to open the main screen or tap manual refresh.
        val restoreRefreshMarker = File(filesDir, "pending_full_restore_widget_refresh")
        if (restoreRefreshMarker.isFile) {
            val refreshHandler = Handler(Looper.getMainLooper())
            val retryDelaysMs = longArrayOf(2000L, 8000L, 20000L)

            fun submitRestoreRefreshAttempt(attemptIndex: Int) {
                if (!restoreRefreshMarker.isFile) return
                refreshHandler.postDelayed({
                    if (!restoreRefreshMarker.isFile) return@postDelayed
                    val attemptNumber = attemptIndex + 1
                    org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                        this,
                        "FULL_RESTORE_AUTO_REFRESH attempt=\$attemptNumber/\${retryDelaysMs.size} delayMs=\${retryDelaysMs[attemptIndex]}"
                    )
                    val submitted = runCatching {
                        widgetUpdater.updateWidgetsAfterFullRestore { success ->
                            refreshHandler.post {
                                org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                                    this,
                                    "FULL_RESTORE_AUTO_REFRESH attempt=\$attemptNumber requestsSubmitted success=\$success"
                                )
                                if (attemptIndex < retryDelaysMs.lastIndex) {
                                    // Repeat even after an apparently successful submission:
                                    // Android exposes no reliable signal that the launcher has
                                    // finished rendering the updated RemoteViews.
                                    submitRestoreRefreshAttempt(attemptIndex + 1)
                                } else {
                                    val finalSuccess = success && runCatching {
                                        TimeRecordWidgetProvider.updateAll(this)
                                        StatusBarDaysNotifier.update(this)
                                    }.isSuccess
                                    if (finalSuccess) {
                                        val cleared = restoreRefreshMarker.delete()
                                        org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                                            this,
                                            "FULL_RESTORE_AUTO_REFRESH finished markerCleared=\$cleared"
                                        )
                                    } else {
                                        org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                                            this,
                                            "FULL_RESTORE_AUTO_REFRESH failed markerRetained=true"
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (submitted.isFailure) {
                        org.isoron.uhabits.widgets.ComboWidgetTrace.logError(
                            this,
                            "FULL_RESTORE_AUTO_REFRESH schedule attempt=\$attemptNumber",
                            submitted.exceptionOrNull()!!
                        )
                        if (attemptIndex < retryDelaysMs.lastIndex) {
                            submitRestoreRefreshAttempt(attemptIndex + 1)
                        } else {
                            org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                                this,
                                "FULL_RESTORE_AUTO_REFRESH exhausted markerRetained=true"
                            )
                        }
                    }
                }, retryDelaysMs[attemptIndex])
            }

            submitRestoreRefreshAttempt(0)
        }    }


    /**
     * Recomputes derived statistics only when the habit has source data or is numerical.
     * An empty yes/no habit has no computed entries, scores, or streaks to derive; its
     * default empty model state already represents the correct result. Skipping that
     * work avoids scanning and rebuilding a 31-day zero-score window for every empty
     * yes/no habit during cold start and logical-day rollover.
     */
    private fun recomputeHabitStatistics(habit: Habit) {
        if (habit.isNumerical || habit.originalEntries.getKnown().isNotEmpty()) {
            habit.recompute()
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
        component.habitList.toList().forEach { recomputeHabitStatistics(it) }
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
