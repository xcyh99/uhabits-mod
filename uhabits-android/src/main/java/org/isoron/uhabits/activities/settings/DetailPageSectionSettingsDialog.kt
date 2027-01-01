package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.content.Context
import android.graphics.Point
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** Dialog for toggling and long-press dragging the shared detail-page sections. */
internal object DetailPageSectionSettingsDialog {
    fun show(context: Context) {
        val prefs = context.getSharedPreferences("detail_habit_navigation", Context.MODE_PRIVATE)
        val orderedSections = DetailPageSectionPreferences.orderedSections(prefs)
        val visibility = orderedSections.associate {
            it.key to DetailPageSectionPreferences.isVisible(prefs, it.key)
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
            val row = FrameLayout(context).apply {
                tag = section.key
                minimumHeight = dp(40)
            }
            row.addView(Switch(context).apply {
                text = section.title
                textSize = 14f
                isChecked = visibility[section.key] ?: true
                setOnCheckedChangeListener { _, checked ->
                    visibility[section.key] = checked
                }
            }, FrameLayout.LayoutParams(-1, dp(38), Gravity.CENTER_VERTICAL).apply { leftMargin = dp(4); rightMargin = dp(4) })
            val handle = TextView(context).apply {
                text = "☰"
                textSize = 22f
                gravity = Gravity.CENTER
                contentDescription = "长按拖动调整顺序"
                setPadding(dp(8), 0, dp(8), 0)
                isLongClickable = true
                setOnLongClickListener {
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
            }
            row.addView(handle, FrameLayout.LayoutParams(dp(44), dp(38), Gravity.CENTER))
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
            .setMessage("开关控制显示或隐藏；长按正中间 ☰ 可拖动排序。所有项目共用这一套设置，隐藏板块不会删除数据。")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val order = (0 until rows.childCount)
                    .mapNotNull { rows.getChildAt(it).tag as? String }
                DetailPageSectionPreferences.save(prefs, order, visibility)
            }
            .show()
        dialog.findViewById<TextView>(android.R.id.message)?.textSize = 12f
    }
}
