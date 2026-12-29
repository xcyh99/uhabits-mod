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
import android.content.res.Configuration
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Gravity
import android.view.View
import android.view.View.GONE
import android.view.View.VISIBLE
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
    private lateinit var colorDialog: AlertDialog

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
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()

        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val primaryText = if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
        val secondaryText = if (dark) 0xFFB8BEC9.toInt() else 0xFF666666.toInt()
        val surface = if (dark) 0xFF292C32.toInt() else 0xFFF5F6F8.toInt()
        val card = if (dark) 0xFF363A42.toInt() else android.graphics.Color.WHITE
        val accent = if (dark) 0xFFFFC94A.toInt() else 0xFFB77900.toInt()

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
            setBackgroundColor(surface)
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content)
        }

        fun addSection(title: String, subtitle: String? = null) {
            val heading = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(12), dp(2), dp(8))
            }
            heading.addView(TextView(context).apply {
                text = title
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primaryText)
            })
            if (subtitle != null) {
                heading.addView(TextView(context).apply {
                    text = subtitle
                    textSize = 11f
                    setTextColor(secondaryText)
                    setPadding(0, dp(3), 0, 0)
                })
            }
            content.addView(heading)
        }

        fun addChoice(
            title: String,
            subtitle: String,
            color: Int,
            selected: Boolean,
            onClick: () -> Unit
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(card)
                    setStroke(dp(if (selected) 2 else 1), if (selected) accent else
                        if (dark) 0xFF4A4F59.toInt() else 0xFFE1E4E8.toInt())
                }
                setOnClickListener { onClick() }
            }
            row.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                    marginEnd = dp(12)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(1), if (dark) 0xFF777D88.toInt() else 0xFFB8BDC5.toInt())
                }
            })
            val labels = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            labels.addView(TextView(context).apply {
                text = title
                textSize = 13f
                setTextColor(primaryText)
            })
            labels.addView(TextView(context).apply {
                text = subtitle
                textSize = 10f
                setTextColor(secondaryText)
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(labels)
            row.addView(TextView(context).apply {
                text = if (selected) "✓" else "›"
                textSize = if (selected) 17f else 22f
                setTextColor(if (selected) accent else secondaryText)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(24), -1))
            content.addView(row, LinearLayout.LayoutParams(-1, dp(58)).apply {
                bottomMargin = dp(7)
            })
        }

        addSection("颜色来源", "跟随当天日记小圆点，或为特殊日期单独指定颜色")
        addChoice(
            "跟随日记小圆点颜色",
            "自动匹配当天日记标记的实际颜色",
            habitColor,
            followJournalColor
        ) {
            followJournalColor = true
            updateSpecialDateColorLabel()
            saveMarker()
            colorDialog.dismiss()
        }

        val palette = org.isoron.uhabits.utils.SpecialDateColorPaletteStore.getColors(context)
        if (palette.isNotEmpty()) {
            addSection("常用颜色", "点击色块直接应用；长按色块可修改该位置的颜色")
            val paletteScroll = android.widget.HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
            }
            val paletteRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            palette.forEachIndexed { index, color ->
                val selected = !followJournalColor && customMarkerColor == color
                val chip = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(5), dp(7), dp(5), dp(5))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(card)
                        setStroke(dp(if (selected) 2 else 1), if (selected) accent else
                            if (dark) 0xFF4A4F59.toInt() else 0xFFE1E4E8.toInt())
                    }
                    setOnClickListener {
                        followJournalColor = false
                        customMarkerColor = color
                        updateSpecialDateColorLabel()
                        saveMarker()
                        colorDialog.dismiss()
                    }
                    setOnLongClickListener {
                        colorDialog.dismiss()
                        openPaletteSlotColorPicker(index, color)
                        true
                    }
                }
                chip.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)
                        setStroke(dp(1), if (dark) 0xFF777D88.toInt() else 0xFFB8BDC5.toInt())
                    }
                })
                chip.addView(TextView(context).apply {
                    text = "色" + (index + 1)
                    textSize = 10f
                    setTextColor(if (selected) accent else secondaryText)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                })
                paletteRow.addView(chip, LinearLayout.LayoutParams(dp(52), dp(62)).apply {
                    marginEnd = dp(6)
                })
            }
            paletteScroll.addView(paletteRow)
            content.addView(paletteScroll)
        }

        val resetPalette = TextView(context).apply {
            text = "恢复默认颜色"
            textSize = 13f
            setTextColor(accent)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                colorDialog.dismiss()
                AlertDialog.Builder(context)
                    .setTitle("恢复默认颜色")
                    .setMessage("仅恢复上方20个颜色格子的默认颜色，不影响纪念日标记和其他设置。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复") { _, _ ->
                        org.isoron.uhabits.utils.SpecialDateColorPaletteStore.reset(context)
                        requireActivity().window.decorView.post {
                            if (isAdded) showSpecialDateColorSettings()
                        }
                    }
                    .show()
            }
        }
        content.addView(resetPalette, LinearLayout.LayoutParams(-1, dp(44)))

        addChoice(
            "自定义颜色…",
            "打开调色板，可输入 HEX 色值并直接应用",
            customMarkerColor,
            false
        ) {
            colorDialog.dismiss()
            openCustomMarkerColorPicker()
        }

        colorDialog = AlertDialog.Builder(context)
            .setTitle("特殊日期颜色")
            .setView(scroll)
            .setNegativeButton("关闭", null)
            .create()
        colorDialog.show()
    }

    private fun openPaletteSlotColorPicker(index: Int, currentColor: Int) {
        ColorPickerDialog().apply {
            setInitialColor(currentColor)
            setDialogTitle("修改常用颜色 ${index + 1}")
            setListener { picked ->
                org.isoron.uhabits.utils.SpecialDateColorPaletteStore.setColor(
                    requireContext(),
                    index,
                    picked.argb
                )
                requireActivity().window.decorView.post {
                    if (isAdded) showSpecialDateColorSettings()
                }
            }
        }.show(childFragmentManager, "specialDatePaletteSlot$index")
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
                // Custom colors are applied immediately; the 20 editable slots
                // are the only persistent color favorites.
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
