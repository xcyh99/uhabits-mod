package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.content.Context
import android.graphics.Point
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.Spinner
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** Dialog for toggling and long-press dragging the shared detail-page sections. */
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
            setPadding(dp(16), dp(4), dp(16), dp(4))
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

        orderedSections.forEach { section ->
            val row = LinearLayout(context).apply {
                tag = section.key
                orientation = LinearLayout.VERTICAL
                minimumHeight = dp(70)
            }
            val topRow = FrameLayout(context).apply {
                minimumHeight = dp(38)
            }
            topRow.addView(Switch(context).apply {
                text = section.title
                textSize = 14f
                isChecked = visibility[section.key] ?: true
                setOnCheckedChangeListener { _, checked ->
                    visibility[section.key] = checked
                }
            }, FrameLayout.LayoutParams(-1, dp(38), Gravity.CENTER_VERTICAL).apply {
                leftMargin = dp(4)
                rightMargin = dp(4)
            })
            val handle = TextView(context).apply {
                text = "☰"
                textSize = 22f
                gravity = Gravity.CENTER
                contentDescription = "长按拖动调整顺序"
                setPadding(dp(8), 0, dp(8), 0)
                isLongClickable = true
            }
            handle.setOnLongClickListener {
                val anchorX = row.width / 2
                val anchorY = dp(19)
                val clip = ClipData.newPlainText("detail-section", section.key)
                handle.startDragAndDrop(
                    clip,
                    object : View.DragShadowBuilder(row) {
                        override fun onProvideShadowMetrics(
                            outShadowSize: Point,
                            outShadowTouchPoint: Point
                        ) {
                            outShadowSize.set(row.width, row.height)
                            outShadowTouchPoint.set(anchorX, anchorY)
                        }
                    },
                    row,
                    0
                )
            }
            topRow.addView(handle, FrameLayout.LayoutParams(dp(44), dp(38), Gravity.CENTER))
            row.addView(topRow, LinearLayout.LayoutParams(-1, dp(38)))

            if (section.key in DetailPageSectionPreferences.reversibleSectionKeys && habitId > 0L && !isNumericalHabit) {
                val modes = DetailPageSectionPreferences.DisplayMode.values()
                val adapter = ArrayAdapter(
                    context,
                    android.R.layout.simple_spinner_item,
                    modes.map { it.label }
                ).apply {
                    setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                val spinner = Spinner(context).apply {
                    this.adapter = adapter
                    setSelection(modes.indexOf(displayModes[section.key] ?: DetailPageSectionPreferences.DisplayMode.FORWARD))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            displayModes[section.key] = modes[position]
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    }
                }
                row.addView(spinner, LinearLayout.LayoutParams(-1, dp(32)).apply {
                    leftMargin = dp(4)
                    rightMargin = dp(48)
                })
            } else {
                row.addView(TextView(context).apply {
                    text = if (isNumericalHabit && section.key in DetailPageSectionPreferences.reversibleSectionKeys) "数值型项目不支持反向" else "正向显示"
                    textSize = 11f
                    setPadding(dp(4), 0, 0, 0)
                }, LinearLayout.LayoutParams(-1, dp(28)))
            }

            row.setOnDragListener { target, event -> handleDrag(event, target) }
            rows.addView(row, LinearLayout.LayoutParams(-1, dp(70)))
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
            .setMessage("开关和顺序为全局设置；每个项目可单独选择正向、反向、正向和反向或隐藏。反向只影响普通打卡项目的详情统计，不修改原始记录。长按 ☰ 可拖动排序。")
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
        dialog.findViewById<TextView>(android.R.id.message)?.textSize = 12f
    }
}
