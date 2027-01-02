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
package org.isoron.uhabits.activities.habits.show

import android.content.ContentUris
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.text.InputType
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.AndroidDirFinder
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.HabitsDirFinder
import org.isoron.uhabits.activities.common.dialogs.CheckmarkDialog
import org.isoron.uhabits.activities.common.dialogs.ConfirmDeleteDialog
import org.isoron.uhabits.activities.common.dialogs.HistoryEditorDialog
import org.isoron.uhabits.activities.common.dialogs.NumberDialog
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitMatcher
import org.isoron.uhabits.core.models.ReverseHabitFactory
import org.isoron.uhabits.activities.settings.DetailPageSectionPreferences
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.callbacks.CheckMarkDialogCallback
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitMenuPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryNote
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitPresenter
import org.isoron.uhabits.core.ui.views.OnDateClickedListener
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.dismissCurrentDialog
import org.isoron.uhabits.utils.showMessage
import org.isoron.uhabits.utils.showSendFileScreen
import org.isoron.uhabits.widgets.WidgetUpdater

class ShowHabitActivity : AppCompatActivity(), CommandRunner.Listener {

    private lateinit var commandRunner: CommandRunner
    private lateinit var menu: ShowHabitMenu
    private lateinit var view: ShowHabitView
    private lateinit var habit: Habit
    private lateinit var habitList: HabitList
    private lateinit var preferences: Preferences
    private lateinit var themeSwitcher: AndroidThemeSwitcher
    private lateinit var widgetUpdater: WidgetUpdater

    private val scope = CoroutineScope(Dispatchers.Main)
    private lateinit var presenter: ShowHabitPresenter
    private lateinit var menuPresenter: ShowHabitMenuPresenter
    private var refreshGeneration = 0
    private val screen = Screen()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appComponent = (applicationContext as HabitsApplication).component
        habitList = appComponent.habitList
        habit = habitList.getById(ContentUris.parseId(intent.data!!))!!
        preferences = appComponent.preferences
        commandRunner = appComponent.commandRunner
        widgetUpdater = appComponent.widgetUpdater

        themeSwitcher = AndroidThemeSwitcher(this, preferences)
        themeSwitcher.apply()

        presenter = ShowHabitPresenter(
            commandRunner = commandRunner,
            habit = habit,
            habitList = habitList,
            preferences = preferences,
            screen = screen
        )

        view = ShowHabitView(this)
        view.setAnniversaryFirstWeekday(preferences.firstWeekdayInt)
        view.setTitleClickListener {
            val titlePreferences = getSharedPreferences("detail_habit_navigation", MODE_PRIVATE)
            val refreshMode = if (titlePreferences.contains("title_click_refresh_mode")) {
                titlePreferences.getInt("title_click_refresh_mode", 1)
            } else if (titlePreferences.getBoolean("title_click_refresh_all", true)) {
                1
            } else {
                0
            }
            when (refreshMode) {
                0 -> view.returnCalendarToToday()
                1 -> view.returnAllDateChartsToToday()
                else -> Unit
            }
        }

        menuPresenter = ShowHabitMenuPresenter(
            commandRunner = commandRunner,
            habit = habit,
            habitList = habitList,
            screen = screen,
            system = HabitsDirFinder(AndroidDirFinder(this)),
            taskRunner = appComponent.taskRunner
        )

        menu = ShowHabitMenu(
            activity = this,
            presenter = menuPresenter,
            preferences = preferences
        )

        view.setListener(presenter)
        view.setNoteEditListeners(
            onDescriptionClick = { showDescriptionNoteEditor() },
            onHistoryNoteClick = { note -> showHistoryNoteEditor(note) }
        )
        view.applyRootViewInsets()
        setContentView(view)
    }

    fun compactToolbarActionSpacing() {
        view.compactToolbarActionSpacing()
    }

    fun currentHabitColorInt(): Int = view.currentTheme().color(habit.color).toInt()

    override fun onCreateOptionsMenu(m: Menu): Boolean {
        return menu.onCreateOptionsMenu(m)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return menu.onOptionsItemSelected(item)
    }

    override fun onResume() {
        super.onResume()
        (application as HabitsApplication).refreshTodayIfNeeded()
        // Rebuild this habit's derived streak intervals whenever its detail page
        // becomes active. This prevents a cached interval ending yesterday from
        // surviving when today's UNKNOWN day should extend it.
        habit.recompute()
        commandRunner.addListener(this)
        supportFragmentManager.findFragmentByTag("historyEditor")?.let {
            (it as HistoryEditorDialog).setOnDateClickedListener(presenter.historyCardPresenter)
        }
        screen.refresh()
        view.refreshDetailSections()
        // Settings screens update marker preferences while this Activity remains
        // alive. Reload the marker map directly on return instead of waiting for
        // the process or detail page to be recreated.
        view.refreshSpecialDateMarkers()
    }

    override fun onPause() {
        dismissCurrentDialog()
        commandRunner.removeListener(this)
        super.onPause()
    }

    override fun onCommandFinished(command: Command) {
        screen.refresh()
    }

    private fun createNoteEditor(initialText: String): EditText = EditText(this).apply {
        setText(initialText)
        setSelection(text.length)
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        minLines = 3
        maxLines = 8
        setPadding(
            (20 * resources.displayMetrics.density).toInt(),
            (8 * resources.displayMetrics.density).toInt(),
            (20 * resources.displayMetrics.density).toInt(),
            (8 * resources.displayMetrics.density).toInt()
        )
    }

    private fun showDescriptionNoteEditor() {
        val editor = createNoteEditor(habit.description)
        AlertDialog.Builder(this)
            .setTitle(R.string.description_notes)
            .setView(editor)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val component = (application as HabitsApplication).component
                val modified = component.modelFactory.buildHabit().apply {
                    copyFrom(habit)
                    description = editor.text.toString().trim()
                }
                commandRunner.run(EditHabitCommand(component.habitList, habit.id!!, modified))
            }
            .show()
    }

    private fun showHistoryNoteEditor(note: HistoryNote) {
        val entry = habit.originalEntries.getKnown()
            .firstOrNull { it.date.toString() == note.date } ?: return
        val editor = createNoteEditor(note.text)
        AlertDialog.Builder(this)
            .setTitle(note.date)
            .setView(editor)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val component = (application as HabitsApplication).component
                commandRunner.run(
                    CreateRepetitionCommand(
                        component.habitList,
                        habit,
                        entry.date,
                        entry.value,
                        editor.text.toString().trim()
                    )
                )
            }
            .show()
    }

    inner class Screen : ShowHabitMenuPresenter.Screen, ShowHabitPresenter.Screen {
        override fun updateWidgets() {
            widgetUpdater.updateWidgets()
        }

        override fun refresh() {
            val requestedHabit = habit
            val generation = ++refreshGeneration
            scope.launch {
                val currentTheme = themeSwitcher.currentTheme!!
                val state = ShowHabitPresenter.buildState(
                    habit = requestedHabit,
                    preferences = preferences,
                    theme = currentTheme
                )
                val detailPrefs = getSharedPreferences("detail_habit_navigation", MODE_PRIVATE)
                val needsReverseState = !requestedHabit.isNumerical &&
                    DetailPageSectionPreferences.reversibleSectionKeys.any { key ->
                        DetailPageSectionPreferences.displayMode(detailPrefs, requestedHabit.id!!, key) in setOf(
                            DetailPageSectionPreferences.DisplayMode.REVERSE,
                            DetailPageSectionPreferences.DisplayMode.BOTH
                        )
                    }
                val reverseState = if (needsReverseState) {
                    ReverseHabitFactory.create(requestedHabit)?.let { reverseHabit ->
                        ShowHabitPresenter.buildState(
                            habit = reverseHabit,
                            preferences = preferences,
                            theme = currentTheme
                        )
                    }
                } else null
                if (generation != refreshGeneration || isFinishing || isDestroyed) return@launch
                view.setState(state, reverseState)
                // Ask the same presenter used by the main habit table for its
                // final row sequence. Navigation consumes only those resulting IDs;
                // it does not implement its own sort or category ordering.
                val matcher = if (preferences.areQuestionMarksEnabled) {
                    HabitMatcher(
                        isArchivedAllowed = preferences.showArchived,
                        isEnteredAllowed = preferences.showCompleted
                    )
                } else {
                    HabitMatcher(
                        isArchivedAllowed = preferences.showArchived,
                        isCompletedAllowed = preferences.showCompleted
                    )
                }
                val tableState = ListHabitsPresenter.buildState(
                    allHabits = habitList,
                    filter = matcher,
                    primaryOrder = preferences.defaultPrimaryOrder,
                    secondaryOrder = preferences.defaultSecondaryOrder,
                    checkmarkCount = 1,
                    theme = themeSwitcher.currentTheme!!
                )
                if (generation != refreshGeneration || isFinishing || isDestroyed) return@launch
                val orderedVisibleHabits = tableState.items.mapNotNull { habitList.getById(it.id) }
                val currentHabitId = requestedHabit.id!!
                view.setHabitNavigation(orderedVisibleHabits, currentHabitId) { selected ->
                    if (selected.id != habit.id) switchHabitInPlace(selected)
                }
            }
        }

        private fun switchHabitInPlace(selected: Habit) {
            // Keep the existing Activity and view tree alive. Recreate only the
            // habit-bound presenters; fixed controls and card views stay attached.
            habit = selected
            habit.recompute()

            presenter = ShowHabitPresenter(
                commandRunner = commandRunner,
                habit = selected,
                habitList = habitList,
                preferences = preferences,
                screen = screen
            )
            view.setListener(presenter)

            menuPresenter = ShowHabitMenuPresenter(
                commandRunner = commandRunner,
                habit = selected,
                habitList = habitList,
                screen = screen,
                system = HabitsDirFinder(AndroidDirFinder(this@ShowHabitActivity)),
                taskRunner = (application as HabitsApplication).component.taskRunner
            )
            menu = ShowHabitMenu(
                activity = this@ShowHabitActivity,
                presenter = menuPresenter,
                preferences = preferences
            )
            invalidateOptionsMenu()
            refresh()
        }

        override fun showHistoryEditorDialog(listener: OnDateClickedListener, dataOffset: Int) {
            val dialog = HistoryEditorDialog()
            dialog.arguments = Bundle().apply {
                putLong("habit", habit.id!!)
                putInt("dataOffset", dataOffset)
            }
            dialog.setOnDateClickedListener(listener)
            dialog.show(supportFragmentManager, "historyEditor")
        }

        override fun showFeedback() {
            window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }

        override fun showNumberPopup(
            value: Double,
            notes: String,
            callback: NumberPickerCallback
        ) {
            val dialog = NumberDialog()
            dialog.arguments = Bundle().apply {
                putDouble("value", value)
                putString("notes", notes)
            }
            dialog.onToggle = { v, n -> callback.onNumberPicked(v, n) }
            dialog.dismissCurrentAndShow(supportFragmentManager, "numberDialog")
        }

        override fun showCheckmarkPopup(
            date: org.isoron.platform.time.LocalDate,
            habitId: Long,
            selectedValue: Int,
            notes: String,
            color: PaletteColor,
            callback: CheckMarkDialogCallback
        ) {
            val theme = view.currentTheme()
            val dialog = CheckmarkDialog()
            dialog.arguments = Bundle().apply {
                putInt("color", theme.color(color).toInt())
                putInt("value", selectedValue)
                putString("notes", notes)
                putLong("habitId", habitId)
                putString("date", date.toCSVString())
            }
            dialog.onToggle = { v, n -> callback.onNotesSaved(v, n) }
            dialog.onMarkerChanged = {
                // The expanded editor and the underlying detail calendar are
                // separate DataViews. Refresh both explicitly: ShowHabitState
                // equality can otherwise skip rebinding the detail card.
                view.refreshSpecialDateMarkers()
                (supportFragmentManager.findFragmentByTag("historyEditor") as? HistoryEditorDialog)
                    ?.refreshSpecialDateMarkers()
                widgetUpdater.updateWidgets()
            }
            dialog.dismissCurrentAndShow(supportFragmentManager, "checkmarkDialog")
        }

        private fun getPopupAnchor(): View? {
            val dialog =
                supportFragmentManager.findFragmentByTag("historyEditor") as HistoryEditorDialog?
            return dialog?.dataView
        }

        override fun showEditHabitScreen(habit: Habit) {
            startActivity(IntentFactory().startEditActivity(this@ShowHabitActivity, habit))
        }

        override fun showMessage(m: ShowHabitMenuPresenter.Message?) {
            when (m) {
                ShowHabitMenuPresenter.Message.COULD_NOT_EXPORT -> {
                    showMessage(resources.getString(R.string.could_not_export))
                }

                ShowHabitMenuPresenter.Message.HABIT_ARCHIVED -> {
                    showMessage(
                        resources.getQuantityString(
                            R.plurals.toast_habits_archived,
                            1
                        )
                    )
                }

                ShowHabitMenuPresenter.Message.HABIT_UNARCHIVED -> {
                    showMessage(
                        resources.getQuantityString(
                            R.plurals.toast_habits_unarchived,
                            1
                        )
                    )
                }

                else -> {}
            }
        }

        override fun showSendFileScreen(filename: String) {
            this@ShowHabitActivity.showSendFileScreen(filename)
        }

        override fun showDeleteConfirmationScreen(callback: OnConfirmedCallback) {
            ConfirmDeleteDialog(this@ShowHabitActivity, callback, 1).dismissCurrentAndShow()
        }

        override fun close() {
            this@ShowHabitActivity.finish()
        }
    }
}
