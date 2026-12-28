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

package org.isoron.uhabits.widgets.activities

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.content.Intent
import android.os.Bundle
import android.widget.AbsListView.CHOICE_MODE_MULTIPLE
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.view.View
import android.widget.RadioGroup
import org.isoron.uhabits.widgets.MultiWidgetDisplayMode
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.core.preferences.WidgetPreferences
import org.isoron.uhabits.widgets.WidgetUpdater
import org.isoron.uhabits.widgets.WidgetRestoreStore

class BooleanHabitPickerDialog : HabitPickerDialog() {
    override fun shouldHideNumerical() = true
    override fun getEmptyMessage() = R.string.no_boolean_habits
}

class NumericalHabitPickerDialog : HabitPickerDialog() {
    override fun shouldHideBoolean() = true
    override fun getEmptyMessage() = R.string.no_numerical_habits
}

open class HabitPickerDialog : Activity() {

    private var widgetId = 0
    private lateinit var widgetPreferences: WidgetPreferences
    private lateinit var widgetUpdater: WidgetUpdater

    protected open fun shouldHideNumerical() = false
    protected open fun shouldHideBoolean() = false
    protected open fun getEmptyMessage() = R.string.no_habits

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (applicationContext as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).applyDialog()
        val habitList = component.habitList
        widgetPreferences = component.widgetPreferences
        widgetUpdater = component.widgetUpdater
        widgetId = intent.extras?.getInt(EXTRA_APPWIDGET_ID, INVALID_APPWIDGET_ID) ?: 0

        // Manual-add fallback for launchers that do not support requestPinAppWidget.
        // Only bind a queued restore to a fresh, still-unconfigured widget ID.
        val pendingRestore = WidgetRestoreStore.selected(this)
        val providerClass = AppWidgetManager.getInstance(this)
            .getAppWidgetInfo(widgetId)?.provider?.className
        if (pendingRestore != null &&
            pendingRestore.providerClass == providerClass &&
            widgetPreferences.getHabitIdsFromWidgetId(widgetId).isEmpty()
        ) {
            widgetPreferences.addWidget(widgetId, pendingRestore.habitIds.toLongArray())
            widgetUpdater.updateWidgets()
            WidgetRestoreStore.recordSuccessfulRestore(this, pendingRestore)
            WidgetRestoreStore.consume(this, pendingRestore.sourceWidgetId, pendingRestore.providerClass)
            WidgetRestoreStore.clearSelection(this, pendingRestore.sourceWidgetId)
            setResult(RESULT_OK, Intent().putExtra(EXTRA_APPWIDGET_ID, widgetId))
            finish()
            return
        }

        val habitIds = ArrayList<Long>()
        val habitNames = ArrayList<String>()
        for (h in habitList) {
            if (h.isArchived) continue
            if (h.isNumerical and shouldHideNumerical()) continue
            if (!h.isNumerical and shouldHideBoolean()) continue
            habitIds.add(h.id!!)
            habitNames.add(h.name)
        }

        if (habitNames.isEmpty()) {
            setContentView(R.layout.widget_empty_activity)
            findViewById<TextView>(R.id.message).setText(getEmptyMessage())
            return
        }

        setContentView(R.layout.widget_configure_activity)
        // This picker is displayed with a dialog theme. Give it a bounded,
        // screen-aware height so the habit list can scroll while the display
        // mode choices and Save button remain reachable on smaller screens.
        window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt()
                .coerceAtMost((520 * resources.displayMetrics.density).toInt()),
            (resources.displayMetrics.heightPixels * 0.85f).toInt()
        )
        val listView = findViewById<ListView>(R.id.listView)
        val saveButton = findViewById<Button>(R.id.buttonSave)
        val displayModeGroup = findViewById<RadioGroup>(R.id.displayModeGroup)
        val displayModeContainer = findViewById<View>(R.id.displayModeGroupContainer)

        with(listView) {
            adapter = ArrayAdapter(
                context,
                android.R.layout.simple_list_item_multiple_choice,
                habitNames
            )
            choiceMode = CHOICE_MODE_MULTIPLE
            itemsCanFocus = false
            setOnItemClickListener { _, _, _, _ ->
                val selectedCount = (0 until listView.count).count { listView.isItemChecked(it) }
                displayModeContainer.visibility = if (selectedCount > 1) View.VISIBLE else View.GONE
            }
        }
        saveButton.setOnClickListener {
            val selectedIds = mutableListOf<Long>()
            for (i in 0 until listView.count) {
                if (listView.isItemChecked(i)) {
                    selectedIds.add(habitIds[i])
                }
            }
            val displayMode = if (selectedIds.size > 1) {
                when (displayModeGroup.checkedRadioButtonId) {
                    R.id.radioModeFlipper -> MultiWidgetDisplayMode.FLIPPER
                    R.id.radioModeManual -> MultiWidgetDisplayMode.MANUAL
                    else -> MultiWidgetDisplayMode.STACK
                }
            } else {
                MultiWidgetDisplayMode.STACK
            }
            widgetPreferences.setWidgetDisplayMode(widgetId, displayMode.value)
            confirm(selectedIds)
        }
    }

    fun confirm(selectedIds: List<Long>) {
        widgetPreferences.addWidget(widgetId, selectedIds.toLongArray())
        widgetUpdater.updateWidgets()
        setResult(
            RESULT_OK,
            Intent().apply {
                putExtra(EXTRA_APPWIDGET_ID, widgetId)
            }
        )
        finish()
    }
}
