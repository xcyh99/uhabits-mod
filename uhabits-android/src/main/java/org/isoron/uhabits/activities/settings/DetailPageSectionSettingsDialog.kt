package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.content.Context
import android.graphics.Point
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** Compact manager for shared section order/visibility and scoped display modes. */
internal object DetailPageSectionSettingsDialog {
    fun show(context: Context, habitId: Long, isNumericalHabit: Boolean = false) {
        val prefs = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
        if (habitId > 0L) DetailPageSectionPreferences.migrateLegacyProjectModes(prefs, habitId)
        val orderedSections = DetailPageSectionPreferences.orderedSections(prefs)
        val visibility = orderedSections.associate {
            it.key to DetailPageSectionPreferences.isVisible(prefs, it.key)
        }.toMutableMap()
        var scope = DetailPageSectionPreferences.selectedScope(prefs)
        val displayModes = orderedSections.associate { section ->
            section.key to DetailPageSectionPreferences.displayModeForScope(
                prefs, scope, habitId, section.key
            )
        }.toMutableMap()
        val modeSpinners = mutableMapOf<String, Spinner>()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(2))
        }
        val scopeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(2))
        }
        scopeRow.addView(TextView(context).apply {
            text = "应用范围"
            textSize = 12f
        }, LinearLayout.LayoutParams(dp(66), dp(32)))
        val scopeModes = DetailPageSectionPreferences.Scope.values()
        val scopeAdapter = object : ArrayAdapter<String>(
            context, 0, scopeModes.map { it.label }
        ) {
            private fun makeView(position: Int): TextView = TextView(context).apply {
                text = getItem(position)
                textSize = 12f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(6), 0)
            }
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup) =
                makeView(position)
            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup) =
                makeView(position).apply { setPadding(dp(10), dp(6), dp(10), dp(6)) }
        }
        val scopeSpinner = Spinner(context).apply {
            adapter = scopeAdapter
            minimumHeight = dp(30)
            setPadding(dp(4), 0, dp(4), 0)
            setSelection(scopeModes.indexOf(scope))
        }
        scopeRow.addView(scopeSpinner, LinearLayout.LayoutParams(0, dp(30), 1f))
        content.addView(scopeRow, LinearLayout.LayoutParams(-1, dp(34)))

        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), 0, dp(2), 0)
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

        val modeLabels = DetailPageSectionPreferences.DisplayMode.values().map { it.label }
        val modeAdapter = object : ArrayAdapter<String>(context, 0, modeLabels) {
            private fun makeView(position: Int, dropdown: Boolean): TextView = TextView(context).apply {
                text = getItem(position)
                textSize = 12f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(if (dropdown) 10 else 6), dp(if (dropdown) 4 else 0),
                    dp(if (dropdown) 10 else 6), dp(if (dropdown) 4 else 0))
            }
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup) =
                makeView(position, false)
            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup) =
                makeView(position, true)
        }

        orderedSections.forEach { section ->
            val row = LinearLayout(context).apply {
                tag = section.key
                orientation = LinearLayout.VERTICAL
                minimumHeight = dp(54)
            }
            val topRow = FrameLayout(context).apply { minimumHeight = dp(30) }
            topRow.addView(Switch(context).apply {
                text = section.title
                textSize = 13f
                isChecked = visibility[section.key] ?: true
                setPadding(0, 0, 0, 0)
                setOnCheckedChangeListener { _, checked -> visibility[section.key] = checked }
            }, FrameLayout.LayoutParams(-1, dp(30), Gravity.CENTER_VERTICAL).apply {
                leftMargin = dp(2)
                rightMargin = dp(2)
            })
            val handle = TextView(context).apply {
                text = "☰"
                textSize = 18f
                gravity = Gravity.CENTER
                contentDescription = "长按拖动调整顺序"
                setPadding(dp(6), 0, dp(6), 0)
                isLongClickable = true
            }
            handle.setOnLongClickListener {
                val anchorX = row.width / 2
                val anchorY = row.height / 2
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
            topRow.addView(handle, FrameLayout.LayoutParams(dp(36), dp(30), Gravity.CENTER))
            row.addView(topRow, LinearLayout.LayoutParams(-1, dp(30)))

            if (section.key in DetailPageSectionPreferences.reversibleSectionKeys && habitId > 0L && !isNumericalHabit) {
                val spinner = Spinner(context).apply {
                    adapter = modeAdapter
                    minimumHeight = dp(24)
                    setPadding(dp(4), 0, dp(4), 0)
                    setSelection(DetailPageSectionPreferences.DisplayMode.values()
                        .indexOf(displayModes[section.key] ?: DetailPageSectionPreferences.DisplayMode.FORWARD))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            displayModes[section.key] = DetailPageSectionPreferences.DisplayMode.values()[position]
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    }
                }
                modeSpinners[section.key] = spinner
                row.addView(spinner, LinearLayout.LayoutParams(-1, dp(24)).apply {
                    leftMargin = dp(2)
                    rightMargin = dp(42)
                })
            } else {
                row.addView(TextView(context).apply {
                    text = if (isNumericalHabit && section.key in DetailPageSectionPreferences.reversibleSectionKeys)
                        "数值型项目不支持反向" else "正向显示"
                    textSize = 10f
                    setPadding(dp(4), 0, 0, 0)
                }, LinearLayout.LayoutParams(-1, dp(24)))
            }

            row.setOnDragListener { target, event -> handleDrag(event, target) }
            rows.addView(row, LinearLayout.LayoutParams(-1, dp(54)))
        }
        rows.setOnDragListener { _, event -> handleDrag(event, null) }

        scopeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                scope = scopeModes[position]
                orderedSections.forEach { section ->
                    val mode = DetailPageSectionPreferences.displayModeForScope(
                        prefs, scope, habitId, section.key
                    )
                    displayModes[section.key] = mode
                    modeSpinners[section.key]?.setSelection(
                        DetailPageSectionPreferences.DisplayMode.values().indexOf(mode)
                    )
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(rows)
            layoutParams = LinearLayout.LayoutParams(-1, dp(400))
            setOnDragListener { _, event -> handleDrag(event, null) }
        }
        content.addView(scroll)

        val dialog = AlertDialog.Builder(context)
            .setTitle("详情页板块管理")
            .setMessage("板块顺序和显示开关为总体设置；显示方式可选择总体统一，或只修改当前项目。未单独设置的项目继承总体规则。")
            .setView(content)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val order = (0 until rows.childCount)
                    .mapNotNull { rows.getChildAt(it).tag as? String }
                DetailPageSectionPreferences.save(prefs, order, visibility)
                DetailPageSectionPreferences.saveSelectedScope(prefs, scope)
                displayModes.forEach { (key, mode) ->
                    DetailPageSectionPreferences.saveDisplayMode(prefs, scope, habitId, key, mode)
                }
            }
            .show()
        dialog.findViewById<TextView>(android.R.id.message)?.textSize = 11f
    }
}
