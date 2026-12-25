package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.animation.LayoutTransition
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources

/**
 * One-page manager for the app toolbar's four-square shortcut popup.
 * It deliberately reuses the legacy preference keys so existing user
 * configuration survives the UI migration.
 */
class FeatureShortcutMenuManagementActivity : AppCompatActivity() {
    private val store by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private val order = mutableListOf<String>()
    private lateinit var list: LinearLayout
    private lateinit var countSummary: TextView
    private val rowViews = linkedMapOf<String, LinearLayout>()
    private var maxCount = 4
    private var primary = Color.BLACK
    private var secondary = Color.DKGRAY
    private var dark = false

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "快捷菜单管理"
        val bg = StyledResources(this).getColor(org.isoron.uhabits.R.attr.contrast0)
        dark = androidx.core.graphics.ColorUtils.calculateLuminance(bg) < .5
        primary = if (dark) Color.WHITE else Color.BLACK
        secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        maxCount = store.getInt(KEY_COUNT, 4).coerceIn(1, 30)
        val saved = store.getString("feature_shortcuts_order", null)?.split("|")?.filter { it.isNotBlank() }
            ?: store.getStringSet("feature_shortcuts", emptySet())?.toList().orEmpty()
        val valid = FeatureShortcutCatalog.getSelectableEntries(this).map { it.key }.toSet()
        order.addAll(saved.distinct().filter { it in valid })
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(18))
            setBackgroundColor(bg)
        }
        val countCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBackground()
        }
        countCard.addView(TextView(this).apply {
            text = "显示数量上限"
            textSize = 15f
            setTextColor(primary)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val countText = TextView(this).apply {
            text = "$maxCount 项  ›"
            textSize = 15f
            setTextColor(primary)
        }
        countCard.addView(countText)
        countCard.setOnClickListener { chooseCount { maxCount = it; countText.text = "$it 项  ›"; persist(); render() } }
        root.addView(countCard)
        root.addView(TextView(this).apply {
            text = "勾选决定是否显示；长按右侧手柄拖动排序。编辑可修改名称和图标样式。删除只会从快捷菜单移除，不会删除原功能。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(8), dp(2), dp(10))
        })
        countSummary = TextView(this).apply {
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        root.addView(countSummary)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutTransition = LayoutTransition().apply {
                setDuration(LayoutTransition.CHANGING, 180)
                setDuration(LayoutTransition.CHANGE_APPEARING, 180)
                setDuration(LayoutTransition.CHANGE_DISAPPEARING, 180)
                enableTransitionType(LayoutTransition.CHANGING)
            }
            setOnDragListener { _, event ->
                if (event.action == DragEvent.ACTION_DRAG_ENDED) {
                    persist()
                    rowViews.values.forEach { row ->
                        row.alpha = 1f
                        row.translationZ = 0f
                    }
                }
                true
            }
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(list) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply {
            text = "＋ 添加快捷项目"
            isAllCaps = false
            setOnClickListener { addEntry() }
        }, LinearLayout.LayoutParams(-1, dp(48)))
        setContentView(root)
        render()
    }

    private fun render() {
        list.removeAllViews()
        rowViews.clear()
        val hidden = store.getStringSet(KEY_HIDDEN, emptySet())?.toMutableSet() ?: mutableSetOf()
        val catalog = FeatureShortcutCatalog.getCachedEntries(this).associateBy { it.key }
        if (order.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "还没有添加快捷项目。点击下方“添加快捷项目”开始设置。"
                textSize = 14f
                setTextColor(secondary)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(30), dp(12), dp(30))
            })
        }
        order.forEachIndexed { index, key ->
            val entry = catalog[key] ?: return@forEachIndexed
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                // Keep a stable row box while dragging so the handle and drag
                // shadow share the same vertical center.
                minimumHeight = dp(60)
                setPadding(dp(7), dp(6), dp(5), dp(6))
                background = cardBackground()
                setOnDragListener { _, event ->
                    when (event.action) {
                        DragEvent.ACTION_DRAG_STARTED -> event.localState is String
                        DragEvent.ACTION_DRAG_ENTERED -> {
                            val draggedKey = event.localState as? String
                            if (draggedKey != null && draggedKey != key) {
                                setBackgroundColor(if (dark) Color.rgb(76, 78, 87) else Color.rgb(232, 239, 250))
                                moveDraggedRow(draggedKey, key)
                            }
                            true
                        }
                        DragEvent.ACTION_DRAG_EXITED -> {
                            background = cardBackground()
                            true
                        }
                        DragEvent.ACTION_DRAG_ENDED -> {
                            background = cardBackground()
                            persist()
                            rowViews.values.forEach { it.alpha = 1f; it.translationZ = 0f }
                            true
                        }
                        DragEvent.ACTION_DROP -> {
                            persist()
                            true
                        }
                        else -> true
                    }
                }
            }
            val check = CheckBox(this).apply {
                isChecked = key !in hidden
                buttonTintList = android.content.res.ColorStateList.valueOf(if (isChecked) Color.rgb(180, 135, 35) else secondary)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) hidden.remove(key) else hidden.add(key)
                    store.edit().putStringSet(KEY_HIDDEN, hidden).apply()
                    updateVisibleCount()
                }
            }
            row.addView(check, LinearLayout.LayoutParams(dp(34), dp(44)))
            row.addView(TextView(this).apply {
                textSize = 13f
                setTextColor(secondary)
                gravity = Gravity.CENTER
                width = dp(22)
                text = (index + 1).toString()
                tag = "shortcut-position"
            })
            val titleView = TextView(this).apply {
                val custom = store.getString("feature_shortcut_title_$key", "")?.trim().orEmpty()
                text = custom.ifBlank { entry.title }
                textSize = 15f
                setTextColor(primary)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(5), 0, dp(4), 0)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            row.addView(titleView, LinearLayout.LayoutParams(0, dp(44), 1f))

            lateinit var dragHandle: TextView
            dragHandle = TextView(this).apply {
                text = "☷"
                textSize = 23f
                gravity = Gravity.CENTER
                setTextColor(secondary)
                contentDescription = "长按拖动排序"
                setOnLongClickListener {
                    val clip = ClipData.newPlainText("shortcut-key", key)
                    // Use row-local coordinates for the touch hotspot. Mixing
                    // screen coordinates with an animated/reordered row can make
                    // the shadow jump when the drag starts or when rows move.
                    val shadow = object : View.DragShadowBuilder(row) {
                        override fun onProvideShadowMetrics(
                            outShadowSize: android.graphics.Point,
                            outShadowTouchPoint: android.graphics.Point
                        ) {
                            outShadowSize.set(row.width, row.height)
                            outShadowTouchPoint.set(
                                (dragHandle.x + dragHandle.width / 2f).toInt()
                                    .coerceIn(0, row.width),
                                (dragHandle.y + dragHandle.height / 2f).toInt()
                                    .coerceIn(0, row.height)
                            )
                        }
                    }
                    val started = startDragAndDrop(clip, shadow, key, 0)
                    if (started) {
                        row.alpha = .42f
                        row.translationZ = dp(8).toFloat()
                    }
                    started
                }
            }
            row.addView(dragHandle, LinearLayout.LayoutParams(dp(40), dp(48)).apply {
                gravity = Gravity.CENTER_VERTICAL
            })
            // The handle is deliberately positioned at the horizontal midpoint
            // of the row, rather than at the far-right edge.
            row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            row.addView(TextView(this).apply {
                text = "编辑"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(150, 115, 35))
                setPadding(dp(5), dp(10), dp(5), dp(10))
                setOnClickListener { editEntry(key, entry.title) }
            })
            row.addView(TextView(this).apply {
                text = "删除"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(210, 75, 75))
                setPadding(dp(5), dp(10), dp(5), dp(10))
                setOnClickListener { confirmDelete(key) }
            })
            rowViews[key] = row
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            row.post {
                val params = titleView.layoutParams as LinearLayout.LayoutParams
                params.width = (row.width / 2 - row.paddingLeft - dp(34 + 22 + 20))
                    .coerceAtLeast(dp(48))
                params.weight = 0f
                titleView.layoutParams = params
            }
        }
        updateVisibleCount()
    }

    /**
     * Reorders the actual row views while Android's full-row drag shadow follows
     * the finger. LayoutTransition animates the other rows into their new places.
     */
    private fun moveDraggedRow(draggedKey: String, targetKey: String) {
        val from = order.indexOf(draggedKey)
        val to = order.indexOf(targetKey)
        if (from < 0 || to < 0 || from == to) return
        val movedKey = order.removeAt(from)
        order.add(to, movedKey)
        val movedView = rowViews[movedKey] ?: return
        list.removeView(movedView)
        list.addView(movedView, to)
        rowViews.values.forEach { row ->
            row.findViewWithTag<TextView>("shortcut-position")?.text =
                (list.indexOfChild(row) + 1).toString()
        }
    }

    private fun updateVisibleCount() {
        val hidden = store.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()
        val visible = order.count { it !in hidden }
        val label = findCountSummary()
        label?.text = "当前勾选 $visible 项；菜单最多显示 $maxCount 项"
    }

    private fun findCountSummary(): TextView? = countSummary

    private fun addEntry() {
        val existing = order.toSet()
        val candidates = FeatureShortcutCatalog.getSelectableEntries(this).filter { it.key !in existing }
        if (candidates.isEmpty()) {
            Toast.makeText(this, "没有可添加的候选项目，请先在快捷入口管理中扫描或勾选", Toast.LENGTH_LONG).show()
            return
        }
        FeatureShortcutPicker.show(this, "添加快捷项目", candidates, targetKey = { it.key }) { key ->
            if (key !in order) {
                order.add(key)
                val hidden = store.getStringSet(KEY_HIDDEN, emptySet())?.toMutableSet() ?: mutableSetOf()
                hidden.remove(key)
                store.edit().putStringSet(KEY_HIDDEN, hidden).apply()
                persist()
                render()
            }
        }
    }

    private fun editEntry(key: String, defaultName: String) {
        val name = EditText(this).apply {
            setSingleLine(true)
            hint = defaultName
            setText(store.getString("feature_shortcut_title_$key", ""))
        }
        val labels = arrayOf("仅文字", "十字图标", "设置图标", "日历图标", "图表图标", "计时图标", "打卡图标", "历史图标", "相册图片")
        val icon = Spinner(this).apply {
            adapter = ArrayAdapter(this@FeatureShortcutMenuManagementActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            setSelection(store.getInt("feature_shortcut_icon_$key", 0).coerceIn(labels.indices))
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(this@FeatureShortcutMenuManagementActivity).apply { text = "显示名称"; setTextColor(primary) })
            addView(name)
            addView(TextView(this@FeatureShortcutMenuManagementActivity).apply {
                text = "显示方式 / 图标"
                setTextColor(primary)
                setPadding(0, dp(12), 0, 0)
            })
            addView(icon)
            addView(Button(this@FeatureShortcutMenuManagementActivity).apply {
                text = "设置自定义图片图标…"
                isAllCaps = false
                setOnClickListener {
                    icon.setSelection(8)
                    startActivity(
                        Intent(this@FeatureShortcutMenuManagementActivity, DigitalClockShortcutIconActivity::class.java)
                            .putExtra(DigitalClockShortcutIconActivity.EXTRA_FEATURE_KEY, key)
                    )
                }
            }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
            addView(TextView(this@FeatureShortcutMenuManagementActivity).apply {
                text = "可选择本机图片，并在图标设置页预览、恢复或调整显示方式。"
                textSize = 11f
                setTextColor(secondary)
            })
        }
        AlertDialog.Builder(this).setTitle("编辑快捷项目").setView(body)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                store.edit()
                    .putString("feature_shortcut_title_$key", name.text.toString().trim())
                    .putInt("feature_shortcut_icon_$key", icon.selectedItemPosition)
                    .apply()
                render()
            }.show()
    }

    private fun confirmDelete(key: String) {
        AlertDialog.Builder(this).setTitle("移除快捷项目？")
            .setMessage("只从APP快捷菜单中移除，不会删除对应的功能或数据。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                order.remove(key)
                val hidden = store.getStringSet(KEY_HIDDEN, emptySet())?.toMutableSet() ?: mutableSetOf()
                hidden.remove(key)
                store.edit().putStringSet(KEY_HIDDEN, hidden).apply()
                persist()
                render()
            }.show()
    }

    private fun chooseCount(onChosen: (Int) -> Unit) {
        val values = (1..12).map { "$it 项" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("快捷菜单显示数量")
            .setSingleChoiceItems(values, (maxCount - 1).coerceIn(0, values.lastIndex)) { dialog, which ->
                dialog.dismiss()
                onChosen(which + 1)
            }.setNegativeButton("取消", null).show()
    }

    private fun persist() {
        store.edit()
            .putString("feature_shortcuts_order", order.joinToString("|"))
            .putStringSet("feature_shortcuts", order.toSet())
            .putInt(KEY_COUNT, maxCount)
            .apply()
    }

    private fun cardBackground() = android.graphics.drawable.GradientDrawable().apply {
        setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
        cornerRadius = dp(10).toFloat()
        setStroke(dp(1), if (dark) Color.rgb(75, 78, 86) else Color.rgb(225, 228, 233))
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val KEY_HIDDEN = "feature_shortcuts_hidden"
        const val KEY_COUNT = "feature_shortcuts_max_count"
    }
}
