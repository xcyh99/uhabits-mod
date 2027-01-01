package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.content.Context
import android.view.Gravity
import android.view.View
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
        val visibility = orderedSections.associate { it.key to DetailPageSectionPreferences.isVisible(prefs, it.key) }
            .toMutableMap()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()

        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(4))
        }
        orderedSections.forEach { section ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                tag = section.key
                minimumHeight = dp(52)
                setPadding(dp(4), dp(2), dp(4), dp(2))
            }
            row.addView(Switch(context).apply {
                text = section.title
                textSize = 14f
                isChecked = visibility[section.key] ?: true
                setOnCheckedChangeListener { _, checked -> visibility[section.key] = checked }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            row.addView(TextView(context).apply {
                text = "☰"
                textSize = 22f
                gravity = Gravity.CENTER
                contentDescription = "长按拖动调整顺序"
                setPadding(dp(12), 0, dp(8), 0)
            }, LinearLayout.LayoutParams(dp(52), dp(48)))
            row.setOnLongClickListener { dragged ->
                val clip = ClipData.newPlainText("detail-section", section.key)
                dragged.startDragAndDrop(clip, View.DragShadowBuilder(dragged), dragged, 0)
            }
            rows.addView(row, LinearLayout.LayoutParams(-1, dp(52)))
        }

        rows.setOnDragListener { container, event ->
            when (event.action) {
                android.view.DragEvent.ACTION_DRAG_STARTED -> event.localState is View
                android.view.DragEvent.ACTION_DROP -> {
                    val dragged = event.localState as? View ?: return@setOnDragListener false
                    val from = rows.indexOfChild(dragged)
                    if (from < 0) return@setOnDragListener false
                    var target = rows.childCount
                    for (index in 0 until rows.childCount) {
                        val child = rows.getChildAt(index)
                        if (event.y < child.top + child.height / 2f) {
                            target = index
                            break
                        }
                    }
                    rows.removeView(dragged)
                    if (target > from) target--
                    rows.addView(dragged, target.coerceIn(0, rows.childCount))
                    true
                }
                android.view.DragEvent.ACTION_DRAG_ENDED -> true
                else -> true
            }
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(rows)
            layoutParams = LinearLayout.LayoutParams(-1, dp(520))
        }
        AlertDialog.Builder(context)
            .setTitle("详情页板块管理")
            .setMessage("开关控制显示或隐藏；长按右侧 ☰ 可拖动排序。所有项目共用这一套设置，隐藏板块不会删除数据。")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val order = (0 until rows.childCount).mapNotNull { rows.getChildAt(it).tag as? String }
                DetailPageSectionPreferences.save(prefs, order, visibility)
            }
            .show()
    }
}
