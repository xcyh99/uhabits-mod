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

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import android.util.TypedValue
import androidx.appcompat.app.AlertDialog
import android.provider.OpenableColumns
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import me.tatarka.inject.annotations.Inject
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import org.isoron.platform.gui.toInt
import org.isoron.platform.io.JavaUserFile
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.CategoryDialog
import org.isoron.uhabits.activities.common.dialogs.CheckmarkDialog
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialogFactory
import org.isoron.uhabits.activities.common.dialogs.ConfirmDeleteDialog
import org.isoron.uhabits.activities.common.dialogs.NumberDialog
import org.isoron.uhabits.activities.habits.edit.HabitTypeDialog
import org.isoron.uhabits.activities.habits.list.views.HabitCardListAdapter
import org.isoron.uhabits.core.commands.ArchiveHabitsCommand
import org.isoron.uhabits.core.commands.ChangeHabitColorCommand
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.DeleteHabitsCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.commands.UnarchiveHabitsCommand
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.callbacks.CheckMarkDialogCallback
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import org.isoron.uhabits.core.ui.callbacks.OnColorPickedCallback
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.COULD_NOT_EXPORT
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.COULD_NOT_GENERATE_BUG_REPORT
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.DATABASE_REPAIRED
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.FILE_NOT_RECOGNIZED
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.IMPORT_FAILED
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.IMPORT_SUCCESSFUL
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsMenuBehavior
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsSelectionMenuBehavior
import org.isoron.uhabits.core.utils.MidnightTimer
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.tasks.ExportDBTaskFactory
import org.isoron.uhabits.tasks.ImportDataTask
import org.isoron.uhabits.tasks.ImportDataTaskFactory
import org.isoron.uhabits.utils.ColorUtils
import org.isoron.uhabits.utils.copyTo
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.restartWithFade
import org.isoron.uhabits.utils.showMessage
import org.isoron.uhabits.utils.showSendEmailScreen
import org.isoron.uhabits.utils.showSendFileScreen
import org.isoron.uhabits.utils.tracePerformanceSection
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

const val RESULT_IMPORT_DATA = 101
const val RESULT_EXPORT_CSV = 102
const val RESULT_EXPORT_DB = 103
const val RESULT_EXPORT_LEGACY_DB = 109
const val RESULT_BUG_REPORT = 104
const val RESULT_REPAIR_DB = 105
const val REQUEST_OPEN_DOCUMENT = 106
const val REQUEST_SETTINGS = 107
const val RESULT_IMPORT_DOWNLOADED_DATABASE = 110
const val EXTRA_WEB_DAV_IMPORT_FILE = "org.isoron.uhabits.EXTRA_WEB_DAV_IMPORT_FILE"

@Inject
@ActivityScope
class ListHabitsScreen(
    @ActivityContext val context: Context,
    private val commandRunner: CommandRunner,
    private val midnightTimer: MidnightTimer,
    private val intentFactory: IntentFactory,
    private val themeSwitcher: ThemeSwitcher,
    private val adapter: HabitCardListAdapter,
    private val allHabits: HabitList,
    private val taskRunner: TaskRunner,
    private val exportDBFactory: ExportDBTaskFactory,
    private val importTaskFactory: ImportDataTaskFactory,
    private val colorPickerFactory: ColorPickerDialogFactory,
    private val behavior: Lazy<ListHabitsBehavior>,
    private val preferences: Preferences,
    private val rootView: Lazy<ListHabitsRootView>
) : CommandRunner.Listener,
    MidnightTimer.MidnightListener,
    ListHabitsBehavior.Screen,
    ListHabitsMenuBehavior.Screen,
    ListHabitsSelectionMenuBehavior.Screen {

    val activity = (context as AppCompatActivity)

    fun onAttached() {
        commandRunner.addListener(this)
        midnightTimer.addListener(this)
    }

    private var refreshPosted = false
    private val refreshRunnable = Runnable {
        refreshPosted = false
        if (!activity.isFinishing && !activity.isDestroyed) {
            val state = tracePerformanceSection("ListHabitsScreen.buildState") {
                ListHabitsPresenter.buildState(
                    allHabits = allHabits,
                    filter = adapter.filter,
                    primaryOrder = adapter.primaryOrder,
                    secondaryOrder = adapter.secondaryOrder,
                    checkmarkCount = MAX_CHECKMARK_COUNT,
                    theme = themeSwitcher.currentTheme!!
                )
            }
            tracePerformanceSection("ListHabitsScreen.renderState") {
                adapter.setState(state)
            }
        }
    }

    fun onDetached() {
        activity.window.decorView.removeCallbacks(refreshRunnable)
        refreshPosted = false
        commandRunner.removeListener(this)
        midnightTimer.removeListener(this)
    }

    override fun refresh() {
        // Multiple refresh requests can arrive together (for example when a
        // command finishes while the activity is returning to the foreground).
        // Build the latest state once on the next frame instead of repeating
        // the full list calculation in the same UI frame.
        if (refreshPosted) return
        refreshPosted = true
        activity.window.decorView.postOnAnimation(refreshRunnable)
    }

    override fun atMidnight() {
        activity.runOnUiThread {
            // MidnightTimer has already advanced the logical date. Rebuild derived
            // completion and unmarked-streak data for every habit before drawing.
            tracePerformanceSection("ListHabitsScreen.midnightRecompute") {
                allHabits.forEach { it.recompute() }
            }
            refresh()
        }
    }

    override fun onCommandFinished(command: Command) {
        val msg = getExecuteString(command)
        if (msg != null) activity.showMessage(msg)
        refresh()
    }

    fun onResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            REQUEST_OPEN_DOCUMENT -> onOpenDocumentResult(resultCode, data)
            REQUEST_SETTINGS -> onSettingsResult(resultCode, data)
        }
    }

    private fun onOpenDocumentResult(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return

        val uri = data?.data
        if (uri == null) {
            activity.showMessage(activity.resources.getString(R.string.could_not_import))
            return
        }

        var tempFile: File? = null
        try {
            val input = activity.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open selected backup file")
            val importedFile = File.createTempFile("import", ".db", activity.cacheDir)
            tempFile = importedFile
            input.use { source ->
                importedFile.outputStream().use { output -> source.copyTo(output) }
            }
            onImportData(JavaUserFile(importedFile.toPath())) { importedFile.delete() }
        } catch (e: Exception) {
            tempFile?.delete()
            activity.showMessage(activity.resources.getString(R.string.could_not_import))
            e.printStackTrace()
        }
    }

    /** Imports a downloaded WebDAV database using the normal transactional importer. */
    fun importDownloadedDatabase(file: File) {
        if (!file.isFile || file.length() <= 0L) {
            file.delete()
            activity.showMessage("下载的数据库文件为空，未执行导入")
            return
        }
        onImportData(JavaUserFile(file.toPath())) { file.delete() }
    }

    private fun onSettingsResult(resultCode: Int, data: Intent?) {
        when (resultCode) {
            RESULT_IMPORT_DOWNLOADED_DATABASE -> {
                val path = data?.getStringExtra(EXTRA_WEB_DAV_IMPORT_FILE)
                if (path.isNullOrBlank()) {
                    activity.showMessage("下载完成，但没有收到待导入文件路径")
                } else {
                    importDownloadedDatabase(File(path))
                }
            }
            RESULT_IMPORT_DATA -> showImportScreen()
            RESULT_EXPORT_CSV -> behavior.value.onExportCSV()
            RESULT_EXPORT_DB -> onExportDB(legacyCompatible = false)
            RESULT_EXPORT_LEGACY_DB -> onExportDB(legacyCompatible = true)
            RESULT_BUG_REPORT -> behavior.value.onSendBugReport()
            RESULT_REPAIR_DB -> behavior.value.onRepairDB()
        }
    }

    override fun applyTheme() {
        themeSwitcher.apply()
        activity.restartWithFade(ListHabitsActivity::class.java)
    }

    override fun showAboutScreen() {
        val intent = intentFactory.startAboutActivity(activity)
        activity.startActivity(intent)
    }

    override fun showSelectHabitTypeDialog() {
        val dialog = HabitTypeDialog()
        dialog.show(activity.supportFragmentManager, "habitType")
    }

    override fun showDeleteConfirmationScreen(callback: OnConfirmedCallback, quantity: Int) {
        ConfirmDeleteDialog(activity, callback, quantity).dismissCurrentAndShow()
    }

    override fun showEditHabitsScreen(selected: List<Habit>) {
        val intent = intentFactory.startEditActivity(activity, selected[0])
        activity.startActivity(intent)
    }

    override fun showFAQScreen() {
        val intent = intentFactory.viewFAQ(activity)
        activity.startActivity(intent)
    }

    override fun showHabitScreen(habitId: Long) {
        val intent = intentFactory.startShowHabitActivity(activity, habitId)
        activity.startActivity(intent)
    }

    fun showImportScreen() {
        val intent = intentFactory.openDocument()
        activity.startActivityForResult(intent, REQUEST_OPEN_DOCUMENT)
    }

    override fun showIntroScreen() {
        val intent = intentFactory.startIntroActivity(activity)
        activity.startActivity(intent)
    }

    override fun showMessage(m: ListHabitsBehavior.Message) {
        activity.showMessage(
            activity.resources.getString(
                when (m) {
                    COULD_NOT_EXPORT -> R.string.could_not_export
                    IMPORT_SUCCESSFUL -> R.string.habits_imported
                    IMPORT_FAILED -> R.string.could_not_import
                    DATABASE_REPAIRED -> R.string.database_repaired
                    COULD_NOT_GENERATE_BUG_REPORT -> R.string.bug_report_failed
                    FILE_NOT_RECOGNIZED -> R.string.file_not_recognized
                }
            )
        )
    }

    override fun showSendBugReportToDeveloperScreen(log: String) {
        val to = R.string.bugReportTo
        val subject = R.string.bugReportSubject
        activity.showSendEmailScreen(to, subject, log)
    }

    override fun showSendFileScreen(filename: String) {
        shareExportedBackup(filename)
    }

    override fun showConfetti(color: PaletteColor, x: Float, y: Float) {
        if (x == 0f && y == 0f) return
        if (preferences.isConfettiAnimationDisabled) return
        if (Settings.Global.getFloat(
                activity.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        ) {
            return
        }
        val baseColor = themeSwitcher.currentTheme!!.color(color).toInt()
        rootView.value.konfettiView.start(
            Party(
                speed = 0f,
                maxSpeed = 16f,
                damping = 0.9f,
                spread = 360,
                angle = 0,
                colors = listOf(
                    ColorUtils.changeHue(baseColor, 180f),
                    ColorUtils.changeHue(baseColor, 20f),
                    ColorUtils.changeHue(baseColor, -20f),
                    baseColor
                ),
                position = Position.Absolute(x, y),
                emitter = Emitter(duration = 25, TimeUnit.MILLISECONDS).max(25),
                timeToLive = 0
            )
        )
    }

    override fun showSettingsScreen() {
        val intent = intentFactory.startSettingsActivity(activity)
        activity.startActivityForResult(intent, REQUEST_SETTINGS)
    }

    override fun showColorPicker(defaultColor: PaletteColor, callback: OnColorPickedCallback) {
        val picker = colorPickerFactory.create(defaultColor, themeSwitcher.currentTheme!!)
        picker.setListener(callback)
        picker.dismissCurrentAndShow(activity.supportFragmentManager, "picker")
    }

    override fun showCategoryInput(current: String, onConfirmed: (String) -> Unit) {
        val fm = (context as AppCompatActivity).supportFragmentManager
        val dialog = CategoryDialog()
        dialog.arguments = Bundle().apply {
            putString("category", current)
        }
        dialog.onConfirmed = onConfirmed
        dialog.dismissCurrentAndShow(fm, "categoryDialog")
    }

    override fun showNumberPopup(
        value: Double,
        notes: String,
        callback: NumberPickerCallback
    ) {
        val fm = (context as AppCompatActivity).supportFragmentManager
        val dialog = NumberDialog()
        dialog.arguments = Bundle().apply {
            putDouble("value", value)
            putString("notes", notes)
        }
        dialog.onToggle = { v, n -> callback.onNumberPicked(v, n) }
        dialog.dismissCurrentAndShow(fm, "numberDialog")
    }

    override fun showCheckmarkPopup(
        selectedValue: Int,
        notes: String,
        color: PaletteColor,
        callback: CheckMarkDialogCallback
    ) {
        val theme = rootView.value.currentTheme()
        val fm = (context as AppCompatActivity).supportFragmentManager
        val dialog = CheckmarkDialog()
        dialog.arguments = Bundle().apply {
            putInt("color", theme.color(color).toInt())
            putInt("value", selectedValue)
            putString("notes", notes)
        }
        dialog.onToggle = { v, n -> callback.onNotesSaved(v, n) }
        dialog.dismissCurrentAndShow(fm, "checkmarkDialog")
    }

    private fun getExecuteString(command: Command): String? {
        when (command) {
            is ArchiveHabitsCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_archived,
                    command.selected.size
                )
            }

            is ChangeHabitColorCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_changed,
                    command.selected.size
                )
            }

            is CreateHabitCommand -> {
                return activity.resources.getString(R.string.toast_habit_created)
            }

            is DeleteHabitsCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_deleted,
                    command.selected.size
                )
            }

            is EditHabitCommand -> {
                return activity.resources.getQuantityString(R.plurals.toast_habits_changed, 1)
            }

            is UnarchiveHabitsCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_unarchived,
                    command.selected.size
                )
            }

            else -> return null
        }
    }

    private fun onImportData(file: org.isoron.platform.io.UserFile, onFinished: () -> Unit) {
        taskRunner.execute(
            importTaskFactory.create(file) { result, diagnostic ->
                when (result) {
                    ImportDataTask.SUCCESS -> {
                        refresh()
                        activity.showMessage(activity.resources.getString(R.string.habits_imported))
                    }

                    ImportDataTask.NOT_RECOGNIZED -> {
                        activity.showMessage(activity.resources.getString(R.string.file_not_recognized))
                    }

                    else -> {
                        refresh()
                        if (diagnostic.isNullOrBlank()) {
                            activity.showMessage(activity.resources.getString(R.string.could_not_import))
                        } else {
                            val density = activity.resources.displayMetrics.density
                            val messageView = TextView(activity).apply {
                                text = "导入失败：\n$diagnostic"
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                setTextIsSelectable(true)
                                setPadding(
                                    (16 * density).toInt(),
                                    (12 * density).toInt(),
                                    (16 * density).toInt(),
                                    (12 * density).toInt()
                                )
                            }
                            val scrollView = ScrollView(activity).apply {
                                isFillViewport = true
                                addView(
                                    messageView,
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT
                                    )
                                )
                            }
                            AlertDialog.Builder(activity)
                                .setTitle("导入失败（完整错误信息）")
                                .setView(scrollView, (8 * density).toInt(), 0, (8 * density).toInt(), 0)
                                .setPositiveButton("知道了", null)
                                .show()
                        }
                    }
                }
                onFinished()
            }
        )
    }

    private fun onExportDB(legacyCompatible: Boolean) {
        taskRunner.execute(
            exportDBFactory.create({ filename ->
                if (filename != null) {
                    shareExportedBackup(filename)
                } else {
                    activity.showMessage(activity.resources.getString(R.string.could_not_export))
                }
            }, legacyCompatible)
        )
    }

    private fun shareExportedBackup(filename: String) {
        try {
            val file = File(filename)
            val uri = FileProvider.getUriForFile(
                activity,
                "${activity.packageName}",
                file
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(activity.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(
                Intent.createChooser(sendIntent, activity.getString(R.string.export))
            )
        } catch (e: Exception) {
            activity.showMessage(activity.getString(R.string.could_not_export))
            e.printStackTrace()
        }
    }
}
