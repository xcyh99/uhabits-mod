package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Point
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** Compact manager for shared section order/visibility and per-project display modes. */
internal object DetailPageSectionSettingsDialog {
    fun show(context: Context, habitId: Long, isNumericalHabit: Boolean = false) {
        val prefs = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
        val orderedSections = DetailPageSectionPreferences.orderedSections(prefs)
        val visibility = orderedSections.associate {
            it.key to DetailPageSectionPreferences.isVisible(prefs, it.key)
        }.toMutableMap()
        val displayModes = orderedSections.associate { section ->
            section.key to DetailPageSectionPreferences.displayMode(prefs, habitId, section.key)
        }.toMutableMap()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()

        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(2))
        }

        fun moveDraggedView(dragged: View, targetView: View?, afterTarget: Boolean): Boolean {
            val from = rows.indexOfChild(dragged)
            if (from < 0) return false
            val targetIndex = if (targetView == null) {
                rows.childCount
            } else {
                val target = rows.indexOfChild(targetView)
                if (target < 0) return false
                target + if (afterTarget) 1 else 0
            }
            rows.removeViewAt(from)
            val insertion = (if (targetIndex > from) targetIndex - 1 else targetIndex)
                .coerceIn(0, rows.childCount)
            rows.addView(dragged, insertion)
            return true
        }

        fun handleDrag(event: DragEvent, targetView: View?): Boolean {
            return when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> event.localState is View
                DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> true
                DragEvent.ACTION_DROP -> {
                    val dragged = event.localState as? View ?: return false
                    val after = targetView != null && event.y >= targetView.height / 2f
                    moveDraggedView(dragged, targetView, after)
                }
                DragEvent.ACTION_DRAG_ENDED -> true
                else -> true
            }
        }

        val allModes = DetailPageSectionPreferences.DisplayMode.values().toList()
        fun allowedModes(sectionKey: String): List<DetailPageSectionPreferences.DisplayMode> =
            if (!isNumericalHabit && sectionKey in DetailPageSectionPreferences.reversibleSectionKeys) {
                allModes
            } else {
                listOf(
                    DetailPageSectionPreferences.DisplayMode.FORWARD,
                    DetailPageSectionPreferences.DisplayMode.HIDDEN
                )
            }

        fun modeColor(mode: DetailPageSectionPreferences.DisplayMode): Int = when (mode) {
            DetailPageSectionPreferences.DisplayMode.FORWARD -> 0xFF4CAF50.toInt()
            DetailPageSectionPreferences.DisplayMode.REVERSE -> 0xFFF44336.toInt()
            DetailPageSectionPreferences.DisplayMode.BOTH -> 0xFFFFC107.toInt()
            DetailPageSectionPreferences.DisplayMode.HIDDEN -> 0xFFFFFFFF.toInt()
        }

        orderedSections.forEach { section ->
            val row = FrameLayout(context).apply {
                tag = section.key
                minimumHeight = dp(40)
            }

            val checkBox = CheckBox(context).apply {
                buttonTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(0xFF4CAF50.toInt(), 0xFF9E9E9E.toInt())
                )
                isChecked = visibility[section.key] ?: true
                contentDescription = "切换板块显示"
                setOnCheckedChangeListener { _, checked ->
                    visibility[section.key] = checked
                }
            }
            row.addView(
                checkBox,
                FrameLayout.LayoutParams(dp(32), dp(38), Gravity.START or Gravity.CENTER_VERTICAL)
            )

            val currentMode = displayModes[section.key] ?: DetailPageSectionPreferences.DisplayMode.FORWARD
            val title = TextView(context).apply {
                text = if (section.key == "notes") "备注与历史备注" else section.title
                textSize = 12f
                setTextColor(modeColor(currentMode))
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setSingleLine(true)
            }
            val titleParams = FrameLayout.LayoutParams(
                0, dp(38), Gravity.START or Gravity.CENTER_VERTICAL
            ).apply { leftMargin = dp(32) }
            row.addView(title, titleParams)
            row.addOnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
                val available = (right - left) / 2 - dp(48)
                val params = title.layoutParams as FrameLayout.LayoutParams
                if (params.width != available.coerceAtLeast(0)) {
                    params.width = available.coerceAtLeast(0)
                    title.layoutParams = params
                }
            }

            if (habitId > 0L) {
                val sectionModes = allowedModes(section.key)
                val savedMode = displayModes[section.key] ?: DetailPageSectionPreferences.DisplayMode.FORWARD
                val selectedMode = if (savedMode in sectionModes) savedMode
                    else DetailPageSectionPreferences.DisplayMode.FORWARD
                displayModes[section.key] = selectedMode
                val modeAdapter = object : ArrayAdapter<DetailPageSectionPreferences.DisplayMode>(
                    context, 0, sectionModes
                ) {
                    private fun makeView(position: Int, dropdown: Boolean): TextView =
                        TextView(context).apply {
                            val mode = getItem(position)!!
                            text = mode.label
                            textSize = 11.5f
                            setTextColor(modeColor(mode))
                            gravity = Gravity.CENTER_VERTICAL or Gravity.END
                            setPadding(
                                dp(if (dropdown) 8 else 2),
                                dp(if (dropdown) 5 else 0),
                                dp(2),
                                dp(if (dropdown) 5 else 0)
                            )
                            setSingleLine(true)
                        }

                    override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup) =
                        makeView(position, false)

                    override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup) =
                        makeView(position, true)
                }
                val spinner = Spinner(context).apply {
                    adapter = modeAdapter
                    minimumHeight = dp(30)
                    background = null
                    setPadding(0, 0, 0, 0)
                    setSelection(sectionModes.indexOf(selectedMode))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(
                            parent: AdapterView<*>?, view: View?, position: Int, id: Long
                        ) {
                            val chosen = sectionModes[position]
                            displayModes[section.key] = chosen
                            // Selecting any visible mode must also enable the global
                            // section switch; otherwise a stale unchecked switch keeps
                            // the section hidden even when its project mode is FORWARD.
                            if (chosen != DetailPageSectionPreferences.DisplayMode.HIDDEN) {
                                visibility[section.key] = true
                                checkBox.isChecked = true
                            }
                            title.setTextColor(modeColor(chosen))
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    }
                }
                // Arrow is deliberately placed on the left; the selected label is right-aligned.
                val modeControl = FrameLayout(context)
                val arrow = TextView(context).apply {
                    text = "▾"
                    textSize = 16f
                    gravity = Gravity.CENTER
                    setTextColor(0xFFBDBDBD.toInt())
                    setOnClickListener { spinner.performClick() }
                }
                modeControl.addView(
                    arrow,
                    FrameLayout.LayoutParams(dp(24), -1, Gravity.START or Gravity.CENTER_VERTICAL)
                )
                modeControl.addView(
                    spinner,
                    FrameLayout.LayoutParams(-1, -1).apply { leftMargin = dp(24) }
                )
                modeControl.setOnClickListener { spinner.performClick() }
                // Keep the control clear of the centered drag handle.
                row.addView(
                    modeControl,
                    FrameLayout.LayoutParams(dp(124), dp(38), Gravity.END or Gravity.CENTER_VERTICAL)
                        .apply { rightMargin = dp(20) }
                )
            } else {
                title.setTextColor(modeColor(currentMode))
            }

            val handle = TextView(context).apply {
                text = "☰"
                textSize = 17f
                gravity = Gravity.CENTER
                contentDescription = "长按拖动调整顺序"
                setPadding(dp(4), 0, dp(4), 0)
                isLongClickable = true
            }
            handle.setOnLongClickListener {
                val clip = ClipData.newPlainText("detail-section", section.key)
                handle.startDragAndDrop(
                    clip,
                    object : View.DragShadowBuilder(row) {
                        override fun onProvideShadowMetrics(
                            outShadowSize: Point,
                            outShadowTouchPoint: Point
                        ) {
                            outShadowSize.set(row.width, row.height)
                            outShadowTouchPoint.set(row.width / 2, row.height / 2)
                        }
                    },
                    row,
                    0
                )
            }
            row.addView(
                handle,
                FrameLayout.LayoutParams(dp(32), dp(38), Gravity.CENTER)
            )

            row.setOnDragListener { target, event -> handleDrag(event, target) }
            rows.addView(row, LinearLayout.LayoutParams(-1, dp(40)))
        }
        rows.setOnDragListener { _, event -> handleDrag(event, null) }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(rows)
            layoutParams = LinearLayout.LayoutParams(-1, dp(440))
            setOnDragListener { _, event -> handleDrag(event, null) }
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle("详情页板块管理")
            .setMessage(
                "板块开关和顺序为全局设置；正向、反向、正向和反向、隐藏按项目单独保存。" +
                    "反向只影响普通打卡项目的详情统计，不修改原始记录。勾选框控制显示，长按 ☰ 可拖动排序。"
            )
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val order = (0 until rows.childCount)
                    .mapNotNull { rows.getChildAt(it).tag as? String }
                DetailPageSectionPreferences.save(prefs, order, visibility)
                displayModes.forEach { (key, mode) ->
                    DetailPageSectionPreferences.saveDisplayMode(prefs, habitId, key, mode)
                }
            }
            .show()
        dialog.findViewById<TextView>(android.R.id.message)?.textSize = 11f
    }
}
