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

package org.isoron.uhabits.activities.habits.list

import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import java.util.Calendar as JavaCalendar
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat.checkSelfPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.BaseExceptionHandler
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.ThemeSwitcher.Companion.THEME_DARK
import org.isoron.uhabits.core.utils.MidnightTimer
import org.isoron.uhabits.database.AutoBackup
import org.isoron.uhabits.inject.HabitsActivityComponent
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.dismissCurrentDialog
import org.isoron.uhabits.utils.restartWithFade

class ListHabitsActivity : AppCompatActivity(), Preferences.Listener {

    var pureBlack: Boolean = false
    lateinit var appComponent: HabitsApplicationComponent
    lateinit var component: HabitsActivityComponent
    lateinit var taskRunner: TaskRunner
    lateinit var rootView: ListHabitsRootView
    lateinit var screen: ListHabitsScreen
    lateinit var prefs: Preferences
    lateinit var midnightTimer: MidnightTimer
    private val scope = CoroutineScope(Dispatchers.Main)

    private var permissionAlreadyRequested = false
    private var restoreWidgetRefreshScheduled = false
    private val permissionLauncher =
        registerForActivityResult(RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                scheduleReminders()
            } else {
                Log.i("ListHabitsActivity", "POST_NOTIFICATIONS denied")
            }
        }

    private lateinit var menu: ListHabitsMenu

    override fun onQuestionMarksChanged() {
        invalidateOptionsMenu()
        menu.behavior.onPreferencesChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.action == org.isoron.uhabits.activities.settings.DesktopShortcutActivity.ACTION_OPEN_DESKTOP_SHORTCUT) {
            openDesktopShortcutTarget(intent)
            finish()
            return
        }

        val launchPreferences = (application as HabitsApplication).component.preferences
        if (launchPreferences.isHistoryChartWhiteWeightPreviewPending ||
            launchPreferences.isCheckmarkWhiteWeightPreviewPending ||
            launchPreferences.pendingWhiteOutlinePreview() != null) {
            startActivity(Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                .putExtra("manage_parameter_preview", true))
            finish()
            return
        }

        if (savedInstanceState == null && intent?.action == Intent.ACTION_MAIN) {
            val launchPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            val mode = launchPrefs.getString("startup_page_mode", "main") ?: "main"
            val target = when (mode) {
                "last" -> launchPrefs.getString("startup_page_last", "main") ?: "main"
                "custom" -> launchPrefs.getString("startup_page_custom", "timeRecords") ?: "timeRecords"
                else -> "main"
            }
            if (target != "main") {
                val destination = when (target) {
                    "timeRecords" -> Intent(this, org.isoron.uhabits.activities.timerecords.TimeRecordsActivity::class.java)
                    "settings", "featureCenter" -> Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java).apply {
                        if (target == "featureCenter") putExtra("open_feature_center", true)
                    }
                    else -> null
                }
                if (destination != null) {
                    startActivity(destination)
                    finish()
                    return
                }
            }
        }

        appComponent = (applicationContext as HabitsApplication).component
        component = HabitsActivityComponent::class.create(
            parent = appComponent,
            activityContext = this
        )
        component.themeSwitcher.apply()

        prefs = appComponent.preferences
        prefs.addListener(this)
        pureBlack = prefs.isPureBlackEnabled
        midnightTimer = appComponent.midnightTimer
        rootView = component.listHabitsRootView
        screen = component.listHabitsScreen
        taskRunner = appComponent.taskRunner
        menu = component.listHabitsMenu
        Thread.setDefaultUncaughtExceptionHandler(BaseExceptionHandler(this))
        component.listHabitsBehavior.onStartup()
        rootView.applyRootViewInsets()
        setContentView(rootView)
    }

    override fun onPause() {
        org.isoron.uhabits.widgets.ComboWidgetTrace.log(
            this,
            "Activity onPause activity=${javaClass.simpleName} isFinishing=${isFinishing} taskId=${taskId}"
        )
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            .edit().putString("startup_page_last", "main").apply()
        org.isoron.uhabits.notifications.StatusBarDaysNotifier.update(this)
        midnightTimer.onPause()
        screen.onDetached()
        dismissCurrentDialog()
        super.onPause()
    }

    override fun onResume() {
        org.isoron.uhabits.widgets.ComboWidgetTrace.log(
            this,
            "Activity onResume activity=${javaClass.simpleName} taskId=${taskId} intentAction=${intent?.action}"
        )
        (application as HabitsApplication).refreshTodayIfNeeded()
        // Refresh configurable drawing thresholds and widths after returning from Settings.
        component.themeSwitcher.apply()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            .edit().putString("startup_page_last", "main").apply()
        screen.refresh()
        org.isoron.uhabits.notifications.StatusBarDaysNotifier.update(this)
        screen.onAttached()
        rootView.postInvalidate()
        midnightTimer.onResume()

        if (appComponent.reminderScheduler.hasHabitsWithReminders()) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                scheduleReminders()
            } else {
                if (checkSelfPermission(this, POST_NOTIFICATIONS) == PERMISSION_GRANTED) {
                    scheduleReminders()
                } else {
                    // If we have not requested the permission yet, request it. Otherwide do
                    // nothing. This check is necessary to avoid an infinite onResume loop in case
                    // the user denies the permission.
                    if (!permissionAlreadyRequested) {
                        Log.i("ListHabitsActivity", "Requestion permission: POST_NOTIFICATIONS")
                        permissionLauncher.launch(POST_NOTIFICATIONS)
                        permissionAlreadyRequested = true
                    }
                }
            }
        }

        val logicalDayCalendar = JavaCalendar.getInstance().apply {
            add(JavaCalendar.HOUR_OF_DAY, -prefs.midnightDelayHours)
        }
        val logicalDayKey = "${logicalDayCalendar.get(JavaCalendar.YEAR)}-" +
            "${logicalDayCalendar.get(JavaCalendar.MONTH)}-" +
            "${logicalDayCalendar.get(JavaCalendar.DAY_OF_MONTH)}"
        val widgetRefreshPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
        val previousLogicalDay = widgetRefreshPrefs.getString("widget_resume_logical_day", null)
        org.isoron.uhabits.widgets.ComboWidgetTrace.log(
            this,
            "Activity resume widget decision previousLogicalDay=${previousLogicalDay ?: "none"} " +
                "currentLogicalDay=${logicalDayKey} logicalDayChanged=${previousLogicalDay != null && previousLogicalDay != logicalDayKey}"
        )
        // First launch only records the date; do not rebuild combo cards on app open.
        val logicalDayChanged = previousLogicalDay != null && previousLogicalDay != logicalDayKey
        widgetRefreshPrefs.edit().putString("widget_resume_logical_day", logicalDayKey).apply()

        // Re-arm the next boundary whenever the app returns to the foreground.
        // This also recovers if the OS cleared or deferred a previous alarm.
        appComponent.widgetUpdater.scheduleStartDayWidgetUpdate()

        // A full restore replaces SQLite outside CommandRunner. Its one-shot
        // widget refresh is deferred to onPostResume, after the caller Activity
        // is fully foregrounded. Skip the ordinary resume refresh for this pass.
        val restoreRefreshPending =
            java.io.File(filesDir, "pending_full_restore_widget_refresh").isFile

        taskRunner.run {
            try {
                AutoBackup(this@ListHabitsActivity).run()
                if (!restoreRefreshPending) {
                    appComponent.widgetUpdater.updateWidgetsOnResume(logicalDayChanged)
                }
            } catch (e: Exception) {
                Log.e("ListHabitsActivity", "TaskRunner failed", e)
            }
        }
        if (prefs.theme == THEME_DARK && prefs.isPureBlackEnabled != pureBlack) {
            restartWithFade(ListHabitsActivity::class.java)
        }
        parseIntents()
        super.onResume()
    }

    override fun onPostResume() {
        super.onPostResume()
        val marker = java.io.File(filesDir, "pending_full_restore_widget_refresh")
        if (!marker.isFile || restoreWidgetRefreshScheduled) return

        restoreWidgetRefreshScheduled = true
        appComponent.widgetUpdater.updateWidgetsAfterFullRestore { success ->
            runOnUiThread {
                if (success) {
                    org.isoron.uhabits.widgets.TimeRecordWidgetProvider.updateAll(this@ListHabitsActivity)
                    org.isoron.uhabits.notifications.StatusBarDaysNotifier.update(this@ListHabitsActivity)
                    marker.delete()
                    org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                        this@ListHabitsActivity,
                        "FULL_RESTORE_WIDGET_REFRESH_REQUESTS_SENT markerCleared=true"
                    )
                } else {
                    // Keep the marker so the next foreground resume can retry.
                    org.isoron.uhabits.widgets.ComboWidgetTrace.log(
                        this@ListHabitsActivity,
                        "FULL_RESTORE_WIDGET_REFRESH_REQUESTS_FAILED markerRetained=true"
                    )
                }
                restoreWidgetRefreshScheduled = false
            }
        }
    }

    private fun openDesktopShortcutTarget(source: Intent) {
        val target = source.getStringExtra(
            org.isoron.uhabits.activities.settings.DesktopShortcutActivity.EXTRA_TARGET
        ) ?: "__settings"

        if (target.startsWith("habit:")) {
            val habitId = target.removePrefix("habit:").toLongOrNull()
            val habitExists = habitId?.let {
                (application as HabitsApplication).component.habitList.getById(it) != null
            } ?: false
            if (habitId != null && habitExists) {
                startActivity(
                    Intent(this, org.isoron.uhabits.activities.habits.show.ShowHabitActivity::class.java)
                        .setData(android.net.Uri.parse("content://org.isoron.uhabits/habit/$habitId"))
                )
            } else {
                android.widget.Toast.makeText(this, "这个习惯可能已删除，请重新设置快捷方式", android.widget.Toast.LENGTH_LONG).show()
                startActivity(Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java))
            }
            return
        }

        // Manifest-discovered Activity pages (including in-Activity subpages)
        // open directly with their declared intent extras.
        val discovered = org.isoron.uhabits.activities.settings.FeatureShortcutCatalog.createIntent(this, target)
        if (discovered != null) {
            if (target == "weatherForecast") {
                discovered.putExtra(
                    org.isoron.uhabits.weather.WeatherDetailActivity.EXTRA_FROM_DESKTOP_SHORTCUT,
                    true
                )
            }
            startActivity(discovered)
            return
        }

        when {
            target == "timeRecords" -> startActivity(Intent(this, org.isoron.uhabits.activities.timerecords.TimeRecordsActivity::class.java))
            target == "__feature_center" -> startActivity(
                Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                    .putExtra("open_feature_center", true)
            )
            target == "__settings" -> startActivity(
                Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
            )
            target == "system:settings" -> startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            target.startsWith("app:") -> {
                val component = android.content.ComponentName.unflattenFromString(target.removePrefix("app:"))
                if (component != null) runCatching {
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    android.widget.Toast.makeText(this, "该应用当前无法打开，可能已卸载", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            else -> startActivity(
                Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                    .putExtra("open_preference_key", target)
            )
        }
    }

    private fun scheduleReminders() {
        appComponent.reminderScheduler.scheduleAll()
    }

    override fun onCreateOptionsMenu(m: Menu): Boolean {
        menu.onCreate(menuInflater, m)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        invalidateOptionsMenu()
        return menu.onItemSelected(item)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        screen.onResult(request, result, data)
    }

    private fun parseIntents() {
        if (intent == null) return
        val downloadedDatabasePath = intent.getStringExtra(EXTRA_WEB_DAV_IMPORT_FILE)
        if (!downloadedDatabasePath.isNullOrBlank()) {
            intent.removeExtra(EXTRA_WEB_DAV_IMPORT_FILE)
            screen.importDownloadedDatabase(java.io.File(downloadedDatabasePath))
            intent = null
            return
        }
        if (intent.action == ACTION_EDIT) {
            val habitId = intent.extras?.getLong("habit")
            val timestampMillis = intent.extras?.getLong("timestamp")
            if (habitId != null && timestampMillis != null) {
                val date = LocalDate.fromUnixTime(timestampMillis)
                component.listHabitsBehavior.onEdit(habitId, date, 0f, 0f)
            }
        }
        intent = null
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)

        if (!intent?.getStringExtra(EXTRA_WEB_DAV_IMPORT_FILE).isNullOrBlank()) {
            parseIntents()
            return
        }

        if (intent?.action == org.isoron.uhabits.activities.settings.DesktopShortcutActivity.ACTION_OPEN_DESKTOP_SHORTCUT) {
            openDesktopShortcutTarget(intent)
            return
        }

        // A launcher tap can bring this task forward while a preview is awaiting a decision.
        if (intent?.action == Intent.ACTION_MAIN && (prefs.isHistoryChartWhiteWeightPreviewPending ||
                prefs.pendingWhiteOutlinePreview() != null)) {
            startActivity(Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                .putExtra("manage_parameter_preview", true))
            return
        }

        // A launcher tap can bring an existing task to the foreground instead of
        // creating the activity again. Re-apply the configured startup destination
        // whenever the launcher delivers a new MAIN intent to this singleTask root.
        if (intent?.action == Intent.ACTION_MAIN) {
            val launchPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            val mode = launchPrefs.getString("startup_page_mode", "main") ?: "main"
            val target = when (mode) {
                "last" -> launchPrefs.getString("startup_page_last", "main") ?: "main"
                "custom" -> launchPrefs.getString("startup_page_custom", "timeRecords") ?: "timeRecords"
                else -> "main"
            }
            val destination = when (target) {
                "timeRecords" -> Intent(this, org.isoron.uhabits.activities.timerecords.TimeRecordsActivity::class.java)
                "settings", "featureCenter" -> Intent(this, org.isoron.uhabits.activities.settings.SettingsActivity::class.java).apply {
                    if (target == "featureCenter") putExtra("open_feature_center", true)
                }
                else -> null
            }
            if (destination != null) startActivity(destination)
        }
    }

    companion object {
        const val ACTION_EDIT = "org.isoron.uhabits.ACTION_EDIT"
    }
}
