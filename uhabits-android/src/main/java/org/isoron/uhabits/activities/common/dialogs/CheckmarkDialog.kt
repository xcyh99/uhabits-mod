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

package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View.GONE
import android.view.View.VISIBLE
import android.graphics.drawable.GradientDrawable
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.appcompat.widget.SwitchCompat
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry.Companion.NO
import org.isoron.uhabits.core.models.Entry.Companion.SKIP
import org.isoron.uhabits.core.models.Entry.Companion.UNKNOWN
import org.isoron.uhabits.core.models.Entry.Companion.YES_MANUAL
import org.isoron.uhabits.databinding.CheckmarkPopupBinding
import org.isoron.uhabits.utils.InterfaceUtils.getFontAwesome
import org.isoron.uhabits.utils.sres
import org.isoron.uhabits.utils.SpecialDateMarkerStore

class CheckmarkDialog : AppCompatDialogFragment() {
    var onToggle: (Int, String) -> Unit = { _, _ -> }
    var onDismiss: () -> Unit = {}
    var onMarkerChanged: () -> Unit = {}

    private var followJournalColor = true
    private var customMarkerColor = 0xFFFFC107.toInt()
    private var markerEnabled = false
    private var markerChanged = false
    private var habitColor = 0xFFFFC107.toInt()

    private var dismissedViaSaveAction = false
    private var originalNotes: String = ""
    private var originalValue: Int = 0
    private var habitId: Long = -1L
    private var selectedDate: String = ""
    private lateinit var view: CheckmarkPopupBinding

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val appComponent = (requireActivity().application as HabitsApplication).component
        val prefs = appComponent.preferences
        view = CheckmarkPopupBinding.inflate(LayoutInflater.from(context))
        val color = requireArguments().getInt("color")
        habitColor = color
        arrayOf(view.yesBtn, view.skipBtn).forEach {
            it.setTextColor(color)
        }
        arrayOf(view.noBtn, view.unknownBtn).forEach {
            it.setTextColor(view.root.sres.getColor(R.attr.contrast60))
        }
        arrayOf(view.yesBtn, view.noBtn, view.skipBtn, view.unknownBtn).forEach {
            it.typeface = getFontAwesome(requireContext())
        }
        originalNotes = requireArguments().getString("notes")!!
        originalValue = requireArguments().getInt("value")
        habitId = requireArguments().getLong("habitId", -1L)
        selectedDate = requireArguments().getString("date").orEmpty()
        markerEnabled = SpecialDateMarkerStore.isEnabled(requireContext(), habitId, selectedDate)
        SpecialDateMarkerStore.get(requireContext(), habitId, selectedDate)?.let {
            followJournalColor = it.followsJournalColor
            customMarkerColor = android.graphics.Color.argb(
                255,
                (it.color.red * 255).toInt(),
                (it.color.green * 255).toInt(),
                (it.color.blue * 255).toInt()
            )
        }
        view.notes.setText(originalNotes)
        view.specialDateToggle.isChecked = markerEnabled
        updateSpecialDateColorLabel()
        view.specialDateToggle.setOnCheckedChangeListener { _, checked ->
            markerEnabled = checked
            saveMarker()
        }
        view.specialDateColorChoice.setOnClickListener { showSpecialDateColorSettings() }
        if (!prefs.isSkipEnabled) view.skipBtn.visibility = GONE
        if (!prefs.areQuestionMarksEnabled) view.unknownBtn.visibility = GONE
        view.booleanButtons.visibility = VISIBLE
        val dialog = Dialog(requireContext())
        dialog.setContentView(view.root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
        }
        fun onClick(v: Int) {
            dismissedViaSaveAction = true
            val notes = view.notes.text.toString().trim()
            onToggle(v, notes)
            requireDialog().dismiss()
        }
        view.yesBtn.setOnClickListener { onClick(YES_MANUAL) }
        view.noBtn.setOnClickListener { onClick(NO) }
        view.skipBtn.setOnClickListener { onClick(SKIP) }
        view.unknownBtn.setOnClickListener { onClick(UNKNOWN) }
        view.notes.setOnEditorActionListener { v, actionId, event ->
            onClick(requireArguments().getInt("value"))
            true
        }

        return dialog
    }

    private fun updateSpecialDateColorLabel() {
        view.specialDateColorChoice.text = if (followJournalColor) {
            "跟随日记颜色  ›"
        } else {
            "自选颜色  ›"
        }
        val swatchColor = if (followJournalColor) habitColor else customMarkerColor
        view.specialDateColorSwatch.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(swatchColor)
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), 0xFF888888.toInt())
        }
    }

    private fun saveMarker() {
        if (habitId <= 0L || selectedDate.isBlank()) return
        SpecialDateMarkerStore.set(
            requireContext(),
            habitId,
            selectedDate,
            markerEnabled,
            followJournalColor,
            customMarkerColor
        )
        markerChanged = true
        (requireActivity().application as HabitsApplication).component.widgetUpdater.updateWidgets()
    }

    private fun showSpecialDateColorSettings() {
        val palette = try {
            org.isoron.uhabits.utils.StyledResources(requireContext()).getPalette()
                .mapIndexed { index, color -> "项目色 ${index + 1}" to color }
        } catch (_: Exception) {
            emptyList()
        }
        val favorites = SpecialDateMarkerStore.getFavorites(requireContext())
            .map { "常用：${it.first}" to it.second }
        val presets = palette + favorites
        val labels = listOf("跟随日记颜色", "自选颜色…") + presets.map { it.first }
        AlertDialog.Builder(requireContext())
            .setTitle("特殊日期颜色")
            .setItems(labels.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        followJournalColor = true
                        updateSpecialDateColorLabel()
                        saveMarker()
                    }
                    1 -> openCustomMarkerColorPicker()
                    else -> {
                        followJournalColor = false
                        customMarkerColor = presets[which - 2].second
                        updateSpecialDateColorLabel()
                        saveMarker()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openCustomMarkerColorPicker() {
        ColorPickerDialog().apply {
            setInitialColor(customMarkerColor)
            setDialogTitle("自选特殊日期颜色")
            setListener { picked ->
                followJournalColor = false
                customMarkerColor = picked.argb
                updateSpecialDateColorLabel()
                saveMarker()
                val nameInput = EditText(requireContext()).apply {
                    hint = "常用颜色名称（可留空）"
                    setSingleLine(true)
                }
                AlertDialog.Builder(requireContext())
                    .setTitle("保存为常用颜色")
                    .setView(nameInput)
                    .setNegativeButton("暂不保存", null)
                    .setPositiveButton("保存") { _, _ ->
                        SpecialDateMarkerStore.saveFavorite(
                            requireContext(),
                            nameInput.text.toString(),
                            customMarkerColor
                        )
                    }
                    .show()
            }
        }.show(childFragmentManager, "specialDateColorPicker")
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)

        if (!dismissedViaSaveAction) {
            val currentNotes = view.notes.text.toString().trim()
            if (currentNotes != originalNotes) {
                onToggle(originalValue, currentNotes)
            }
        }
        onDismiss()
        if (markerChanged) onMarkerChanged()
    }
}
