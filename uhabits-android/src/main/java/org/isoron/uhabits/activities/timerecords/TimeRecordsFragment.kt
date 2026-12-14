/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier
 *
 * This file is part of Loop Habit Tracker.
 * Distributed under the GNU General Public License, version 3 or later.
 */
package org.isoron.uhabits.activities.timerecords

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.content.Intent
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.DayCountWidgetSettingsActivity
import android.graphics.Color
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.widgets.TimeRecordWidgetProvider
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class TimeRecordsFragment : PreferenceFragmentCompat() {
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        refreshPreferences()
    }

    override fun onResume() {
        super.onResume()
        refreshPreferences()
        openRecordFromIntent()
    }

    /**
     * Consumes the latest widget click exactly once. Also called by the Activity
     * when an existing singleTop Activity receives a replacement Intent.
     */
    fun openRecordFromIntent() {
        if (!isAdded) return
        val fragmentView = view ?: return
        val activity = requireActivity()
        val recordId = activity.intent.getStringExtra(TimeRecordsActivity.EXTRA_EDIT_RECORD_ID)
        if (recordId.isNullOrBlank()) return
        val record = TimeRecordStore.get(requireContext(), recordId)
        activity.intent.removeExtra(TimeRecordsActivity.EXTRA_EDIT_RECORD_ID)
        if (record == null) return
        fragmentView.post {
            if (isAdded) showEditor(record.type, record)
        }
    }

    private fun refreshPreferences() {
        val context = requireContext()
        val screen = preferenceManager.createPreferenceScreen(context)

        val intro = Preference(context).apply {
            title = getString(R.string.time_records_intro_title)
            summary = getString(R.string.time_records_intro_summary)
            isSelectable = false
            isIconSpaceReserved = false
        }
        screen.addPreference(intro)

        // Keep the day-widget configuration entry directly above the new-record section.
        screen.addPreference(createAction(
            "天数组件设置",
            "调整正计天、倒计天和未打卡天数组件的显示参数"
        ) {
            startActivity(Intent(requireContext(), DayCountWidgetSettingsActivity::class.java))
        })

        val addCategory = PreferenceCategory(context).apply {
            title = getString(R.string.time_records_add_category)
        }
        screen.addPreference(addCategory)
        addCategory.addPreference(createAction(
            getString(R.string.time_records_checkin),
            getString(R.string.time_records_checkin_summary)
        ) { pinCheckinWidget() })
        addCategory.addPreference(createAction(
            getString(R.string.time_records_elapsed),
            getString(R.string.time_records_elapsed_summary)
        ) { showEditor(TimeRecord.ELAPSED) })
        addCategory.addPreference(createAction(
            getString(R.string.time_records_countdown),
            getString(R.string.time_records_countdown_summary)
        ) { showEditor(TimeRecord.COUNTDOWN) })
        addCategory.addPreference(createAction(
            "日期推算",
            "独立计算两个日期和时间之间的跨度；只计算，不创建正计天或倒计天记录。"
        ) { showStandaloneDateCalculator() })
        val recordsCategory = PreferenceCategory(context).apply {
            title = getString(R.string.time_records_saved_category)
        }
        screen.addPreference(recordsCategory)
        val records = TimeRecordStore.getAll(context)
        if (records.isEmpty()) {
            recordsCategory.addPreference(Preference(context).apply {
                title = getString(R.string.time_records_empty_title)
                summary = getString(R.string.time_records_empty_summary)
                isSelectable = false
                isIconSpaceReserved = false
            })
        } else {
            records.forEach { record ->
                val startOrTarget = LocalDate.parse(record.date)
                val today = LocalDate.now()
                val days = if (record.type == TimeRecord.ELAPSED) {
                    java.time.temporal.ChronoUnit.DAYS.between(startOrTarget, today)
                } else {
                    java.time.temporal.ChronoUnit.DAYS.between(today, startOrTarget)
                }
                val status = if (record.type == TimeRecord.ELAPSED) {
                    getString(R.string.time_records_elapsed_days, days)
                } else if (days >= 0) {
                    getString(R.string.time_records_remaining_days, days)
                } else {
                    getString(R.string.time_records_overdue_days, -days)
                }
                recordsCategory.addPreference(Preference(context).apply {
                    title = record.title
                    summary = "${startOrTarget.format(dateFormatter)}  ·  $status"
                    isIconSpaceReserved = false
                    setOnPreferenceClickListener {
                        showEditor(record.type, record)
                        true
                    }
                })
            }
        }

        val widgetCategory = PreferenceCategory(context).apply {
            title = getString(R.string.time_records_widget_category)
        }
        screen.addPreference(widgetCategory)
        widgetCategory.addPreference(Preference(context).apply {
            title = getString(R.string.time_records_widget_title)
            summary = getString(R.string.time_records_widget_summary)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                pinTimeRecordWidget()
                true
            }
        })
        preferenceScreen = screen
    }

    private fun pinCheckinWidget() {
        val manager = AppWidgetManager.getInstance(requireContext())
        val provider = ComponentName(
            requireContext(),
            org.isoron.uhabits.widgets.DaysSinceLastCheckinWidgetProvider::class.java
        )
        val pinned = manager.requestPinAppWidget(provider, null, null)
        if (!pinned) {
            Toast.makeText(requireContext(), R.string.time_records_pin_not_supported, Toast.LENGTH_LONG).show()
        }
    }

    private fun pinTimeRecordWidget() {
        val manager = AppWidgetManager.getInstance(requireContext())
        val provider = ComponentName(
            requireContext(),
            TimeRecordWidgetProvider::class.java
        )
        val pinned = manager.requestPinAppWidget(provider, null, null)
        if (!pinned) {
            Toast.makeText(requireContext(), R.string.time_records_pin_not_supported, Toast.LENGTH_LONG).show()
        }
    }

    private fun createAction(title: String, summary: String, action: () -> Unit) =
        Preference(requireContext()).apply {
            this.title = title
            this.summary = summary
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                action()
                true
            }
        }

    /**
     * Lets users enter a date directly, without repeatedly paging through the calendar.
     * The calendar remains available as an optional fallback.
     */
    private fun showDateInputDialog(
        initialDate: LocalDate,
        type: String,
        onDateSelected: (LocalDate) -> Unit
    ) {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        fun dateField(hintText: String, value: Int, maxLength: Int): EditText =
            EditText(context).apply {
                hint = hintText
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                setText(value.toString())
                filters = arrayOf(android.text.InputFilter.LengthFilter(maxLength))
                textSize = 18f
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    marginEnd = dp(6)
                }
            }
        val yearInput = dateField("年", initialDate.year, 4)
        val monthInput = dateField("月", initialDate.monthValue, 2)
        val dayInput = dateField("日", initialDate.dayOfMonth, 2)
        row.addView(yearInput)
        row.addView(monthInput)
        row.addView(dayInput)

        val dialog = AlertDialog.Builder(context)
            .setTitle("直接输入日期")
            .setView(row)
            .setNegativeButton(R.string.clear_label, null)
            .setNeutralButton("打开日历") { _, _ ->
                val initial = initialDate
                val picker = DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        val chosen = LocalDate.of(year, month + 1, day)
                        val valid = if (type == TimeRecord.ELAPSED) {
                            !chosen.isAfter(LocalDate.now())
                        } else {
                            chosen.isAfter(LocalDate.now())
                        }
                        if (valid) onDateSelected(chosen) else {
                            Toast.makeText(
                                context,
                                if (type == TimeRecord.ELAPSED) R.string.time_records_start_must_be_past
                                else R.string.time_records_target_must_be_future,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    initial.year,
                    initial.monthValue - 1,
                    initial.dayOfMonth
                )
                val boundary = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (type == TimeRecord.COUNTDOWN) add(Calendar.DAY_OF_MONTH, 1)
                }
                if (type == TimeRecord.ELAPSED) {
                    picker.datePicker.maxDate = boundary.timeInMillis + 24L * 60L * 60L * 1000L - 1L
                } else {
                    picker.datePicker.minDate = boundary.timeInMillis
                }
                picker.show()
            }
            .setPositiveButton(R.string.save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val year = yearInput.text.toString().toIntOrNull()
                val month = monthInput.text.toString().toIntOrNull()
                val day = dayInput.text.toString().toIntOrNull()
                if (year == null || year !in 1..9999) {
                    yearInput.error = "请输入有效年份"
                    return@setOnClickListener
                }
                if (month == null || month !in 1..12) {
                    monthInput.error = "月份应为 1–12"
                    return@setOnClickListener
                }
                if (day == null || day !in 1..31) {
                    dayInput.error = "日期应为 1–31"
                    return@setOnClickListener
                }
                val chosen = try {
                    LocalDate.of(year, month, day)
                } catch (_: java.time.DateTimeException) {
                    dayInput.error = "这个日期不存在"
                    return@setOnClickListener
                }
                if (type == TimeRecord.ELAPSED && chosen.isAfter(LocalDate.now())) {
                    yearInput.error = getString(R.string.time_records_start_must_be_past)
                    return@setOnClickListener
                }
                if (type == TimeRecord.COUNTDOWN && !chosen.isAfter(LocalDate.now())) {
                    yearInput.error = getString(R.string.time_records_target_must_be_future)
                    return@setOnClickListener
                }
                onDateSelected(chosen)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    /**
     * Opens the date calculator as an assistant to the current elapsed/countdown
     * editor. The calculated date is returned to that editor, not saved as a
     * separate time record.
     */
    private fun showDateCalculator(
        initialDate: LocalDate,
        defaultAfter: Boolean,
        onDateSelected: (LocalDate) -> Unit
    ) {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        var baseDate = initialDate
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val baseLabel = TextView(context).apply {
            text = "推算基准"
            textSize = 14f
            setPadding(0, dp(8), 0, dp(4))
        }
        val baseGroup = RadioGroup(context).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val targetBaseButton = RadioButton(context).apply {
            id = 3
            text = "目标日期"
        }
        val todayBaseButton = RadioButton(context).apply {
            id = 4
            text = "今天"
        }
        baseGroup.addView(targetBaseButton)
        baseGroup.addView(todayBaseButton)
        // Default to today's date; users can still switch to the record's target date.
        baseGroup.check(todayBaseButton.id)

        val dateButton = TextView(context).apply {
            textSize = 16f
            setPadding(0, dp(12), 0, dp(16))
        }
        fun updateDateLabel() {
            dateButton.text = getString(
                R.string.time_records_calculator_base_date,
                baseDate.format(dateFormatter)
            )
            dateButton.isEnabled = baseGroup.checkedRadioButtonId == targetBaseButton.id
            dateButton.alpha = if (dateButton.isEnabled) 1f else 0.55f
        }
        updateDateLabel()
        baseGroup.setOnCheckedChangeListener { _, checkedId ->
            baseDate = if (checkedId == todayBaseButton.id) LocalDate.now() else initialDate
            updateDateLabel()
        }
        dateButton.setOnClickListener {
            if (baseGroup.checkedRadioButtonId != targetBaseButton.id) return@setOnClickListener
            DatePickerDialog(
                context,
                { _, year, month, day ->
                    baseDate = LocalDate.of(year, month + 1, day)
                    updateDateLabel()
                },
                baseDate.year,
                baseDate.monthValue - 1,
                baseDate.dayOfMonth
            ).show()
        }

        val daysInput = EditText(context).apply {
            hint = getString(R.string.time_records_calculator_days_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setText("100")
        }
        val directionLabel = TextView(context).apply {
            text = getString(R.string.time_records_calculator_direction)
            textSize = 14f
            setPadding(0, dp(12), 0, dp(4))
        }
        val directionGroup = RadioGroup(context).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val beforeButton = RadioButton(context).apply {
            id = 1
            text = getString(R.string.time_records_calculator_before)
        }
        val afterButton = RadioButton(context).apply {
            id = 2
            text = getString(R.string.time_records_calculator_after)
        }
        directionGroup.addView(beforeButton)
        directionGroup.addView(afterButton)
        directionGroup.check(if (defaultAfter) afterButton.id else beforeButton.id)

        container.addView(baseLabel)
        container.addView(baseGroup)
        container.addView(dateButton)
        container.addView(daysInput)
        container.addView(directionLabel)
        container.addView(directionGroup)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.time_records_date_calculator)
            .setView(container)
            .setNegativeButton(R.string.clear_label, null)
            .setPositiveButton(R.string.time_records_calculator_calculate, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val days = daysInput.text.toString().trim().toLongOrNull()
                if (days == null || days < 0L) {
                    daysInput.error = getString(R.string.time_records_calculator_invalid_days)
                    return@setOnClickListener
                }
                if (baseGroup.checkedRadioButtonId == todayBaseButton.id) {
                    // Resolve "today" at calculation time as well, so the result
                    // always uses the current local date.
                    baseDate = LocalDate.now()
                    updateDateLabel()
                }
                val result = try {
                    if (directionGroup.checkedRadioButtonId == afterButton.id) {
                        baseDate.plusDays(days)
                    } else {
                        baseDate.minusDays(days)
                    }
                } catch (_: java.time.DateTimeException) {
                    daysInput.error = getString(R.string.time_records_calculator_invalid_days)
                    return@setOnClickListener
                }
                val direction = if (directionGroup.checkedRadioButtonId == afterButton.id) {
                    getString(R.string.time_records_calculator_after)
                } else {
                    getString(R.string.time_records_calculator_before)
                }
                val resultFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA)
                AlertDialog.Builder(context)
                    .setTitle(R.string.time_records_calculator_result)
                    .setMessage(getString(
                        R.string.time_records_calculator_result_message,
                        baseDate.format(dateFormatter),
                        direction,
                        days,
                        result.format(resultFormatter)
                    ))
                    .setNegativeButton(R.string.clear_label, null)
                    .setPositiveButton(R.string.time_records_calculator_use_date) { _, _ ->
                        onDateSelected(result)
                    }
                    .show()
                dialog.dismiss()
            }
        }
        dialog.show()
    }


    /**
     * Standalone date/time span calculator. It never creates or modifies a time record.
     */
    private fun showStandaloneDateCalculator() {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        var start = LocalDateTime.now().withSecond(0).withNano(0).withHour(0).withMinute(0)
        var end = LocalDateTime.now().withSecond(0).withNano(0)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val startButton = TextView(context).apply {
            textSize = 16f
            setPadding(0, dp(12), 0, dp(12))
        }
        val endButton = TextView(context).apply {
            textSize = 16f
            setPadding(0, dp(12), 0, dp(12))
        }
        val formatter = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
        fun refreshLabels() {
            startButton.text = "开始：${start.format(formatter)}（点击修改）"
            endButton.text = "结束：${end.format(formatter)}（点击修改）"
        }
        fun editDate(value: LocalDateTime, onChanged: (LocalDateTime) -> Unit) {
            DatePickerDialog(context, { _, year, month, day ->
                onChanged(value.withDate(LocalDate.of(year, month + 1, day)))
                refreshLabels()
            }, value.year, value.monthValue - 1, value.dayOfMonth).show()
        }
        fun editTime(value: LocalDateTime, onChanged: (LocalDateTime) -> Unit) {
            TimePickerDialog(context, { _, hour, minute ->
                onChanged(value.withHour(hour).withMinute(minute))
                refreshLabels()
            }, value.hour, value.minute, true).show()
        }
        startButton.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle("修改开始时间")
                .setItems(arrayOf("选择日期", "选择时间")) { _, which ->
                    if (which == 0) editDate(start) { start = it } else editTime(start) { start = it }
                }.show()
        }
        endButton.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle("修改结束时间")
                .setItems(arrayOf("选择日期", "选择时间")) { _, which ->
                    if (which == 0) editDate(end) { end = it } else editTime(end) { end = it }
                }.show()
        }
        refreshLabels()
        container.addView(startButton)
        container.addView(endButton)

        AlertDialog.Builder(context)
            .setTitle("日期推算")
            .setView(container)
            .setNegativeButton(R.string.clear_label, null)
            .setNeutralButton("按天数推算") { _, _ ->
                showDateCalculator(LocalDate.now(), true) { calculated ->
                    AlertDialog.Builder(context)
                        .setTitle("推算结果")
                        .setMessage(calculated.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA)))
                        .setPositiveButton("完成", null)
                        .show()
                }
            }
            .setPositiveButton("计算跨度", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val calculation = DateSpanCalculator.calculate(start, end)
                        val period = calculation.calendarPeriod
                        val direction = if (calculation.isForward) "结束时间晚于开始时间" else "结束时间早于开始时间"
                        val resultText = buildString {
                            append(direction).append("\n")
                            append("日历跨度：${period.years}年${period.months}个月${period.days}天").append("\n\n")
                            append("总年数：${calculation.totalYears}年（完整年）").append("\n")
                            append("总月数：${calculation.totalMonths}个月（完整月）").append("\n")
                            append("总星期：${calculation.totalWeeks}周${calculation.remainingDays}天").append("\n")
                            append("总天数：${calculation.totalDays}天").append("\n")
                            append("总小时：${calculation.totalHours}小时").append("\n")
                            append("总分钟：${calculation.totalMinutes}分钟")
                        }
                        AlertDialog.Builder(context)
                            .setTitle("计算结果")
                            .setMessage(resultText)
                            .setPositiveButton("完成", null)
                            .show()
                        dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun LocalDateTime.withDate(date: LocalDate): LocalDateTime =
        LocalDateTime.of(date, toLocalTime())

    private fun showEditor(type: String, existing: TimeRecord? = null) {
        val context = requireContext()
        var selectedDate = existing?.date?.let(LocalDate::parse)
            ?: if (type == TimeRecord.ELAPSED) LocalDate.now() else LocalDate.now().plusDays(30)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val titleInput = EditText(context).apply {
            hint = getString(R.string.time_records_title_hint)
            setSingleLine(true)
            setText(existing?.title.orEmpty())
        }
        var selectedColor = existing?.color
            ?: if (type == TimeRecord.ELAPSED) 0xFF269B65.toInt() else 0xFFE59A23.toInt()
        val colorButton = TextView(context).apply {
            textSize = 14f
            setPadding(0, dp(8), 0, dp(12))
        }
        fun updateColorButton() {
            colorButton.text = "标题和数字颜色：#%06X".format(0xFFFFFF and selectedColor)
            colorButton.setTextColor(selectedColor)
        }
        updateColorButton()
        colorButton.setOnClickListener {
            ColorPickerDialog().apply {
                setInitialColor(selectedColor)
                setDialogTitle("选择标题和数字颜色")
                setListener { color ->
                    selectedColor = color.argb
                    updateColorButton()
                }
            }.show(childFragmentManager, "timeRecordColorPicker")
        }
        val dateButton = TextView(context).apply {
            textSize = 16f
            setPadding(0, dp(18), 0, dp(18))
        }
        fun updateDateLabel() {
            dateButton.text = getString(
                if (type == TimeRecord.ELAPSED) R.string.time_records_start_date else R.string.time_records_target_date,
                selectedDate.format(dateFormatter)
            )
        }
        updateDateLabel()
        val calculateDateButton = TextView(context).apply {
            text = getString(R.string.time_records_calculator_open)
            textSize = 14f
            setPadding(0, 0, 0, dp(12))
            setOnClickListener {
                showDateCalculator(
                    selectedDate,
                    type == TimeRecord.COUNTDOWN
                ) { calculatedDate ->
                    selectedDate = calculatedDate
                    updateDateLabel()
                }
            }
        }
        dateButton.setOnClickListener {
            showDateInputDialog(selectedDate, type) { chosen ->
                selectedDate = chosen
                updateDateLabel()
            }
        }
        container.addView(titleInput)
        container.addView(colorButton)
        container.addView(dateButton)
        container.addView(calculateDateButton)

        val dialog = AlertDialog.Builder(context)
            .setTitle(
                existing?.let { getString(R.string.time_records_edit_title) }
                    ?: getString(if (type == TimeRecord.ELAPSED) R.string.time_records_add_elapsed else R.string.time_records_add_countdown)
            )
            .setView(container)
            .setNegativeButton(R.string.clear_label, null)
            .setPositiveButton(R.string.save, null)
            .apply {
                if (existing != null) {
                    setNeutralButton(R.string.delete, null)
                }
            }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = titleInput.text.toString().trim()
                if (title.isBlank()) {
                    titleInput.error = getString(R.string.time_records_title_required)
                    return@setOnClickListener
                }
                val today = LocalDate.now()
                if (type == TimeRecord.ELAPSED && selectedDate.isAfter(today)) {
                    Toast.makeText(context, R.string.time_records_start_must_be_past, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (type == TimeRecord.COUNTDOWN && !selectedDate.isAfter(today)) {
                    Toast.makeText(context, R.string.time_records_target_must_be_future, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                TimeRecordStore.save(
                    context,
                    TimeRecord(
                        existing?.id ?: UUID.randomUUID().toString(),
                        title,
                        type,
                        selectedDate.toString(),
                        selectedColor
                    )
                )
                TimeRecordWidgetProvider.updateAll(context)
                dialog.dismiss()
                refreshPreferences()
            }
            if (existing != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    AlertDialog.Builder(context)
                        .setTitle(R.string.time_records_delete_title)
                        .setMessage(getString(R.string.time_records_delete_message, existing.title))
                        .setNegativeButton(R.string.clear_label, null)
                        .setPositiveButton(R.string.delete) { _, _ ->
                            TimeRecordStore.delete(context, existing.id)
                            TimeRecordWidgetProvider.updateAll(context)
                            refreshPreferences()
                        }
                        .show()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }
}
