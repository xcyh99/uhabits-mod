package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources

/** Compact manager with global defaults and per-clock overrides. */
class FloatingTimerManagementActivity : AppCompatActivity() {
    private val multi by lazy { getSharedPreferences("floating_timer_multi", MODE_PRIVATE) }
    private val ids: List<String> get() = multi.getStringSet("ids", emptySet())?.toList()?.sorted() ?: emptyList()
    private fun key(id: String, field: String) = "clock_${id}_${field}"
    private val defaultBackground = 0xFF59417D.toInt()
    private var sourceClockId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        super.onCreate(savedInstanceState)
        migrateLegacyStrokeSettings()
        title = "悬浮时钟管理"
        if (ids.isEmpty()) {
            val selectedMode = org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedMode(this, -1)
            val selectedGroup = org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedGroup(this, -1, selectedMode)
            createConfig(selectedMode.takeIf { it == "clock" || it == "up" || it == "down" } ?: "up", selectedGroup)
        }
        val requestedId = intent.getStringExtra(FloatingTimerService.EXTRA_ID)?.takeIf { ids.contains(it) }
        val requestedMode = intent.getStringExtra(FloatingTimerService.EXTRA_MODE)
        val requestedGroup = intent.getIntExtra(FloatingTimerService.EXTRA_GROUP, -1)
        sourceClockId = requestedId ?: if (
            (requestedMode == "clock" || requestedMode == "up" || requestedMode == "down") && requestedGroup in 0..2
        ) {
            ids.firstOrNull {
                multi.getString(key(it, "mode"), "down") == requestedMode &&
                    multi.getInt(key(it, "group"), 0) == requestedGroup
            } ?: createConfig(requestedMode, requestedGroup)
        } else null
        renderPage()
    }

    private fun migrateLegacyStrokeSettings() {
        if (!multi.getBoolean("global_text_stroke_width_migrated_v1", false)) {
            if (!multi.getBoolean("global_text_stroke_enabled", false)) {
                multi.edit().putInt("global_text_stroke_width", 0).apply()
            }
            multi.edit().putBoolean("global_text_stroke_width_migrated_v1", true).apply()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun isDark() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    private fun primary() = if (isDark()) Color.WHITE else Color.BLACK
    private fun secondary() = if (isDark()) 0xFFB8BEC9.toInt() else 0xFF555555.toInt()
    private fun panelColor() = if (isDark()) 0xFF303238.toInt() else Color.WHITE

    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 12f
        minHeight = dp(32)
        minimumHeight = dp(32)
        setPadding(dp(6), 0, dp(6), 0)
        setOnClickListener { action() }
    }

    private fun heading(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(primary())
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(secondary())
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(3), dp(6), dp(4))
        background = GradientDrawable().apply {
            setColor(panelColor())
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), if (isDark()) 0xFF555963.toInt() else 0xFFE0E0E0.toInt())
        }
    }

    private fun createConfig(mode: String, group: Int): String {
        val id = "fc_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val globalBg = multi.getInt("global_background", defaultBackground)
        val globalText = multi.getInt("global_text_color", Color.WHITE)
        multi.edit()
            .putStringSet("ids", (ids + id).toMutableSet())
            .putString(key(id, "mode"), mode)
            .putInt(key(id, "group"), group.coerceIn(0, 2))
            .putInt(key(id, "background"), globalBg)
            .putInt(key(id, "alpha"), multi.getInt("global_background_alpha", 220))
            .putInt(key(id, "text_color"), globalText)
            .putBoolean(key(id, "follow_global_background"), true)
            .putBoolean(key(id, "follow_global_text_color"), true)
            .putBoolean(key(id, "follow_global_text_stroke_color"), true)
            .putInt(key(id, "x"), multi.getInt("global_default_x", 80) + if (multi.getBoolean("global_allow_overlap", true)) ids.size * multi.getInt("global_multi_gap", 8) else 0)
            .putInt(key(id, "y"), multi.getInt("global_default_y", 240) + ids.size * (if (multi.getBoolean("global_allow_overlap", true)) multi.getInt("global_multi_gap", 8) else multi.getInt("global_font_size", 18) + 2 * multi.getInt("global_pad_v", 6) + multi.getInt("global_multi_gap", 8)))
            .putBoolean(key(id, "visible"), false)
            .apply()
        return id
    }

    private fun refreshOverlay() {
        if (ids.any { multi.getBoolean(key(it, "visible"), false) }) sendService(FloatingTimerService.ACTION_REFRESH, null)
    }

    private fun sendService(action: String, id: String?) {
        val intent = Intent(this, FloatingTimerService::class.java).setAction(action)
        if (id != null) intent.putExtra(FloatingTimerService.EXTRA_ID, id)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun addSeek(parent: LinearLayout, title: String, pref: String, min: Int, max: Int, suffix: String = "", default: Int) {
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val value = TextView(this).apply { setTextColor(secondary()); textSize = 12f; gravity = Gravity.END }
        line.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(primary()) }, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(value, LinearLayout.LayoutParams(dp(54), -2))
        parent.addView(line)
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = (multi.getInt(pref, default).coerceIn(min, max) - min)
            minimumHeight = dp(20)
            setPadding(0, 0, 0, 0)
        }
        fun show(v: Int) { value.text = "$v$suffix" }
        show(seek.progress + min)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + min
                show(v)
                if (fromUser) multi.edit().putInt(pref, v).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { refreshOverlay() }
        })
        parent.addView(seek, LinearLayout.LayoutParams(-1, dp(26)))
    }

    private fun addDecimalSeek(parent: LinearLayout, title: String, pref: String, min: Float, max: Float, step: Float, suffix: String, default: Float) {
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val value = TextView(this).apply { setTextColor(secondary()); textSize = 12f; gravity = Gravity.END }
        line.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(primary()) }, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(value, LinearLayout.LayoutParams(dp(54), -2))
        parent.addView(line)
        val steps = ((max - min) / step + 0.5f).toInt()
        val stored = (multi.all[pref] as? Number)?.toFloat() ?: default
        val seek = SeekBar(this).apply {
            this.max = steps
            progress = (((stored.coerceIn(min, max) - min) / step) + 0.5f).toInt().coerceIn(0, steps)
            minimumHeight = dp(20)
            setPadding(0, 0, 0, 0)
        }
        fun show(v: Float) { value.text = String.format(java.util.Locale.US, "%.1f%s", v, suffix) }
        show(min + seek.progress * step)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = min + progress * step
                show(v)
                if (fromUser) multi.edit().putFloat(pref, v).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { refreshOverlay() }
        })
        parent.addView(seek, LinearLayout.LayoutParams(-1, dp(26)))
    }

    private fun addSwitch(parent: LinearLayout, title: String, pref: String, default: Boolean = false) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(primary()) }, LinearLayout.LayoutParams(0, dp(34), 1f))
        row.addView(Switch(this).apply {
            isChecked = multi.getBoolean(pref, default)
            setOnCheckedChangeListener { _, checked ->
                multi.edit().putBoolean(pref, checked).apply()
                refreshOverlay()
            }
        })
        parent.addView(row)
    }

    private fun addGlobalColor(parent: LinearLayout, title: String, pref: String, default: Int) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(primary()) }, LinearLayout.LayoutParams(0, dp(34), 1f))
        val sample = View(this)
        fun paint() {
            sample.background = GradientDrawable().apply {
                setColor(multi.getInt(pref, default))
                cornerRadius = dp(4).toFloat()
                setStroke(dp(1), if (isDark()) 0xFF858B96.toInt() else 0xFF777777.toInt())
            }
        }
        paint()
        row.addView(sample, LinearLayout.LayoutParams(dp(28), dp(22)).apply { marginEnd = dp(8) })
        row.addView(button("选择") { chooseGlobalColor(pref, title, default) })
        parent.addView(row)
    }

    private fun chooseGlobalColor(pref: String, title: String, default: Int) {
        val tag = "floating_global_color_$pref"
        if (supportFragmentManager.isStateSaved || supportFragmentManager.findFragmentByTag(tag) != null) return
        ColorPickerDialog().apply {
            setInitialColor(multi.getInt(pref, default))
            setDialogTitle(title)
            setListener { picked ->
                multi.edit().putInt(pref, picked.argb).apply()
                refreshOverlay()
                renderPage()
            }
        }.show(supportFragmentManager, tag)
    }

    private fun renderPage() {
        val bg = StyledResources(this).getColor(R.attr.contrast0)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(16))
            setBackgroundColor(bg)
        }
        root.addView(TextView(this).apply {
            text = "悬浮时钟管理"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary())
        })
        root.addView(label("管理悬浮时钟；全局参数统一设置。"))
        root.addView(button("＋ 添加悬浮时钟") {
            val selectedMode = org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedMode(this, -1)
            val group = org.isoron.uhabits.widgets.BigClockWidgetProvider.getSelectedGroup(this, -1, selectedMode)
            createConfig(selectedMode.takeIf { it == "clock" || it == "up" || it == "down" } ?: "up", group)
            renderPage()
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8); bottomMargin = dp(6) })

        // Keep the six global-setting cards and the per-clock cards on the exact same width.
        fun addManagementCard(card: LinearLayout, bottomSpacingDp: Int) {
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
                bottomMargin = dp(bottomSpacingDp)
            })
        }

        // Six setting groups are nested inside one compact global-settings panel.
        val globalContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun globalSection(number: Int, title: String, subtitle: String, build: (LinearLayout) -> Unit) {
            val section = card()
            val header = heading("$number  $title  ▾").apply {
                setPadding(0, dp(3), 0, dp(3))
            }
            section.addView(header)
            val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            build(content)
            section.addView(content)
            content.visibility = View.GONE
            header.setOnClickListener {
                val expand = content.visibility != View.VISIBLE
                content.visibility = if (expand) View.VISIBLE else View.GONE
                header.text = "$number  $title  " + if (expand) "▴" else "▾"
            }
            globalContent.addView(section, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }

        globalSection(1, "尺寸与间距", "窗口大小、内边距与圆角") { section ->
            addSeek(section, "最小宽度", "global_min_width", 0, 320, "dp", 0)
            addSeek(section, "最小高度", "global_min_height", 0, 160, "dp", 0)
            addSwitch(section, "固定宽度", "global_fixed_width_enabled", false)
            addSeek(section, "固定宽度数值", "global_fixed_width", 40, 500, "dp", 180)
            addSwitch(section, "固定高度", "global_fixed_height_enabled", false)
            addSeek(section, "固定高度数值", "global_fixed_height", 24, 180, "dp", 48)
            addSeek(section, "水平内边距", "global_pad_h", 0, 30, "dp", 10)
            addSeek(section, "垂直内边距", "global_pad_v", 0, 24, "dp", 6)
            addSeek(section, "圆角大小", "global_corner_radius", 0, 30, "dp", 10)
        }
        globalSection(2, "字体与文字", "字号、粗细、组别标识与对齐") { section ->
            addSeek(section, "字体字号", "global_font_size", 10, 40, "sp", 18)
            addSeek(section, "字体粗细", "global_font_weight", 0, 2, "", 1)
            addSeek(section, "字符间距", "global_letter_spacing", -100, 100, "%", 0)
            addSeek(section, "冒号间距", "global_colon_spacing", -100, 100, "%", -35)
            addSwitch(section, "显示时钟/正/倒计时组别标识", "global_label_enabled", true)
            addSeek(section, "汉字字号比例（时/倒/正）", "global_label_hanzi_scale", 0, 100, "%", 55)
            addSeek(section, "组号字号比例（1/2/3）", "global_label_number_scale", 0, 100, "%", 72)
            addSeek(section, "标识与时间间距", "global_label_gap", 0, 8, "dp", 1)
            addSeek(section, "文字水平对齐（0左/1中/2右）", "global_text_h_align", 0, 2, "", 1)
            addSeek(section, "文字垂直对齐（0上/1中/2下）", "global_text_v_align", 0, 2, "", 1)
            addGlobalColor(section, "默认字体颜色", "global_text_color", Color.WHITE)
        }
        globalSection(3, "颜色与外观", "颜色、透明度、数字描边与边框") { section ->
            addSwitch(section, "跟随大字钟桌面组件对应组的颜色", "global_follow_big_clock_color", false)
            addGlobalColor(section, "默认背景颜色", "global_background", defaultBackground)
            addSeek(section, "默认背景透明度", "global_background_alpha", 0, 255, "", 220)
            addGlobalColor(section, "数字描边颜色", "global_text_stroke_color", Color.BLACK)
            addSeek(section, "数字描边宽度", "global_text_stroke_width", 0, 5, "dp", 0)
            addSwitch(section, "显示边框", "global_border_enabled", false)
            addGlobalColor(section, "边框颜色", "global_border_color", Color.WHITE)
            addDecimalSeek(section, "边框宽度", "global_border_width", 0f, 5f, 0.1f, "dp", 1f)
        }
        globalSection(4, "触控与操作", "触摸区域、拖动与长按") { section ->
            addSeek(section, "透明触摸区域", "global_touch_area", 24, 64, "dp", 44)
            addSeek(section, "长按响应时间", "global_long_press_ms", 300, 1200, "ms", 650)
            addSwitch(section, "允许拖动", "global_drag_enabled", true)
            addSwitch(section, "允许长按打开管理", "global_long_press_enabled", true)
        }
        globalSection(5, "位置与行为", "默认位置、屏幕边缘、多个窗口与自动隐藏") { section ->
            addSwitch(section, "拖动结束后吸附屏幕边缘", "global_snap_enabled", false)
            addSeek(section, "吸附边缘（0自动/1左/2右）", "global_snap_edge", 0, 2, "", 0)
            addSeek(section, "屏幕边缘间距", "global_edge_margin", 0, 32, "dp", 8)
            addSeek(section, "默认水平位置", "global_default_x", 0, 500, "dp", 80)
            addSeek(section, "默认垂直位置", "global_default_y", 0, 900, "dp", 240)
            addSeek(section, "多个悬浮时钟排列间距", "global_multi_gap", 0, 40, "dp", 8)
            addSwitch(section, "允许多个悬浮时钟重叠", "global_allow_overlap", true)
            addSwitch(section, "自动隐藏悬浮时钟", "global_auto_hide_enabled", false)
            addSeek(section, "自动隐藏等待时间", "global_auto_hide_seconds", 5, 300, "秒", 30)
            addSwitch(section, "限制在屏幕可见范围内", "global_keep_inside_screen", true)
            addSwitch(section, "屏幕旋转后自动调整位置", "global_rotation_adjust", true)
        }
        globalSection(6, "通用与恢复", "恢复全局默认值或清除单个时钟的覆盖") { section ->
            section.addView(button("恢复全局默认值") {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("恢复全局默认值")
                    .setMessage("只恢复全局参数，不会清除各个悬浮时钟的单项覆盖。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复") { _, _ -> resetGlobalDefaults(); renderPage() }
                    .show()
            })
            section.addView(button("全部悬浮时钟恢复跟随全局") {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("全部恢复跟随全局")
                    .setMessage("清除所有悬浮时钟的单项覆盖，并让颜色也跟随全局默认值。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复") { _, _ ->
                        ids.forEach { id ->
                            multi.all.keys.filter { it.startsWith("clock_${id}_override_") }.forEach { multi.edit().remove(it).apply() }
                            multi.edit().putBoolean(key(id, "follow_global_background"), true)
                                .putBoolean(key(id, "follow_global_text_color"), true)
                                .putBoolean(key(id, "follow_global_text_stroke_color"), true).apply()
                        }
                        refreshOverlay()
                        renderPage()
                    }.show()
            })
        }

        val globalCard = card()
        val globalHeader = heading("全局设置  ▾")
        globalCard.addView(globalHeader)
        globalCard.addView(globalContent)
        globalContent.visibility = View.GONE
        globalHeader.setOnClickListener {
            val expand = globalContent.visibility != View.VISIBLE
            globalContent.visibility = if (expand) View.VISIBLE else View.GONE
            globalHeader.text = "全局设置  " + if (expand) "▴" else "▾"
        }
        addManagementCard(globalCard, 5)

        ids.forEachIndexed { index, id ->
            val mode = multi.getString(key(id, "mode"), "down") ?: "down"
            val group = multi.getInt(key(id, "group"), 0).coerceIn(0, 2)
            val visible = multi.getBoolean(key(id, "visible"), false)
            val item = card()
            val groupTag = when (mode) {
                "clock" -> "时" + listOf("一", "二", "三")[group]
                "up" -> "正" + listOf("一", "二", "三")[group]
                else -> "倒" + listOf("一", "二", "三")[group]
            }
            val itemHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            itemHeader.addView(TextView(this).apply {
                text = "悬浮时钟 ${index + 1}"
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary())
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            var visibleState = visible
            val statusView = TextView(this).apply {
                text = if (visibleState) "显示中" else "未显示"
                textSize = 12f
                setTextColor(if (visibleState) Color.rgb(76, 175, 80) else secondary())
                setPadding(dp(3), 0, dp(5), 0)
            }
            itemHeader.addView(statusView)
            lateinit var visibilityButton: Button
            val sourceSelected = sourceClockId == id
            val applyItemState = {
                val green = 0xFF2E7D32.toInt()
                val rowFill = if (visibleState) {
                    if (isDark()) 0xFF203A2A.toInt() else 0xFFE5F3E8.toInt()
                } else panelColor()
                val neutralStroke = if (isDark()) 0xFF555963.toInt() else 0xFFE0E0E0.toInt()
                item.background = GradientDrawable().apply {
                    setColor(rowFill)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(if (sourceSelected) 2 else 1),
                        if (sourceSelected) 0xFF2878D0.toInt() else if (visibleState) green else neutralStroke)
                }
                val defaultButtonTint = StyledResources(this).getColor(androidx.appcompat.R.attr.colorAccent)
                visibilityButton.backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (visibleState) green else defaultButtonTint
                )
                visibilityButton.setTextColor(Color.WHITE)
            }
            visibilityButton = button(if (visibleState) "隐藏" else "显示") {
                sendService(if (visibleState) FloatingTimerService.ACTION_HIDE else FloatingTimerService.ACTION_SHOW, id)
                visibleState = !visibleState
                multi.edit().putBoolean(key(id, "visible"), visibleState).apply()
                statusView.text = if (visibleState) "显示中" else "未显示"
                statusView.setTextColor(if (visibleState) Color.rgb(76, 175, 80) else secondary())
                visibilityButton.text = if (visibleState) "隐藏" else "显示"
                applyItemState()
            }
            applyItemState()
            itemHeader.addView(TextView(this).apply {
                text = groupTag
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary())
                gravity = Gravity.CENTER
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = GradientDrawable().apply {
                    setColor(if (isDark()) 0xFF393440.toInt() else 0xFFF0ECF5.toInt())
                    cornerRadius = dp(7).toFloat()
                    setStroke(dp(1), if (isDark()) 0xFF655B70.toInt() else 0xFFD8D0E2.toInt())
                }
            })
            itemHeader.addView(visibilityButton)
            val arrow = TextView(this).apply {
                text = "▾"
                textSize = 12f
                setTextColor(secondary())
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(2), 0)
            }
            itemHeader.addView(arrow)
            item.addView(itemHeader)
            item.addView(button("绑定数据组") { chooseBinding(id) })
            addSwitch(item, "背景颜色跟随全局默认", key(id, "follow_global_background"), false)
            addSwitch(item, "字体颜色跟随全局默认", key(id, "follow_global_text_color"), false)
            addSwitch(item, "描边颜色跟随全局默认", key(id, "follow_global_text_stroke_color"), true)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("背景颜色") { chooseColor(id, "background", "悬浮时钟背景颜色") }, LinearLayout.LayoutParams(0, dp(38), 1f))
            row.addView(button("字体颜色") { chooseColor(id, "text_color", "悬浮时钟字体颜色") }, LinearLayout.LayoutParams(0, dp(38), 1f))
            row.addView(button("描边颜色") { chooseColor(id, "text_stroke_color", "悬浮时钟描边颜色") }, LinearLayout.LayoutParams(0, dp(38), 1f))
            item.addView(row)
            item.addView(label("单项覆盖（关闭即跟随全局）"))
            addOverrideSeek(item, id, "alpha", "背景透明度", 0, 255, "", 220)
            addOverrideSeek(item, id, "font_size", "字号", 10, 40, "sp", 18)
            addOverrideSeek(item, id, "font_weight", "字体粗细（0常规/1中等/2加粗）", 0, 2, "", 1)
            addOverrideSeek(item, id, "text_stroke_width", "描边粗细", 0, 5, "dp", 1)
            item.addView(button("本悬浮时钟恢复跟随全局") {
                listOf("font_size", "font_weight", "alpha", "text_stroke_width").forEach {
                    multi.edit().remove(key(id, "override_$it")).apply()
                }
                multi.edit().putBoolean(key(id, "follow_global_background"), true)
                    .putBoolean(key(id, "follow_global_text_color"), true)
                    .putBoolean(key(id, "follow_global_text_stroke_color"), true).apply()
                refreshOverlay()
                renderPage()
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(button("删除") {
                androidx.appcompat.app.AlertDialog.Builder(this@FloatingTimerManagementActivity)
                    .setTitle("删除悬浮时钟")
                    .setMessage("只删除这个悬浮窗口配置，不会删除大字钟的计时数据。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除") { _, _ ->
                        sendService(FloatingTimerService.ACTION_REMOVE, id)
                        val edit = multi.edit().putStringSet("ids", (ids - id).toMutableSet())
                        multi.all.keys.filter { it.startsWith("clock_${id}_") }.forEach { edit.remove(it) }
                        edit.apply()
                        renderPage()
                    }.show()
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            item.addView(actions)
            // Entry highlighting is independent from expansion: all five cards
            // keep their original order and remain folded until the user taps a header.
            for (i in 1 until item.childCount) item.getChildAt(i).visibility = View.GONE
            arrow.text = "▾"
            itemHeader.setOnClickListener {
                val expand = item.getChildAt(1).visibility != View.VISIBLE
                for (i in 1 until item.childCount) item.getChildAt(i).visibility = if (expand) View.VISIBLE else View.GONE
                arrow.text = if (expand) "▴" else "▾"
            }
            addManagementCard(item, 8)
        }

        root.addView(button("允许显示在其他应用上层") {
            if (!Settings.canDrawOverlays(this@FloatingTimerManagementActivity)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else Toast.makeText(this@FloatingTimerManagementActivity, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show()
        })
        addSwitch(root, "悬浮时钟隐藏秒", "global_hide_seconds", false)
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun resetGlobalDefaults() {
        val defaults = mapOf(
            "global_font_size" to 18, "global_font_weight" to 1, "global_letter_spacing" to 0, "global_colon_spacing" to -35,
            "global_pad_h" to 10, "global_pad_v" to 6, "global_corner_radius" to 10,
            "global_background" to defaultBackground, "global_text_color" to Color.WHITE,
            "global_background_alpha" to 220, "global_border_color" to Color.WHITE,
            "global_border_width" to 1, "global_label_hanzi_scale" to 55,
            "global_label_number_scale" to 72, "global_label_gap" to 1,
            "global_touch_area" to 44, "global_long_press_ms" to 650,
            "global_edge_margin" to 8, "global_multi_gap" to 8, "global_auto_hide_seconds" to 30,
            "global_default_x" to 80, "global_default_y" to 240, "global_min_width" to 0,
            "global_min_height" to 0, "global_fixed_width" to 180, "global_fixed_height" to 48,
            "global_text_h_align" to 1, "global_text_v_align" to 1,
            "global_text_stroke_color" to Color.BLACK, "global_text_stroke_width" to 0,
            "global_snap_edge" to 0
        )
        val booleans = mapOf(
            "global_border_enabled" to false, "global_label_enabled" to true,
            "global_drag_enabled" to true, "global_long_press_enabled" to true,
            "global_snap_enabled" to false, "global_allow_overlap" to true,
            "global_auto_hide_enabled" to false, "global_keep_inside_screen" to true,
            "global_rotation_adjust" to true, "global_fixed_width_enabled" to false,
            "global_fixed_height_enabled" to false, "global_hide_seconds" to false
        )
        val edit = multi.edit()
        defaults.forEach { (k, v) -> edit.putInt(k, v) }
        booleans.forEach { (k, v) -> edit.putBoolean(k, v) }
        edit.apply()
        refreshOverlay()
    }

    private fun addOverrideSeek(parent: LinearLayout, id: String, field: String, title: String, min: Int, max: Int, suffix: String, default: Int) {
        val overrideKey = key(id, "override_$field")
        val valueKey = key(id, field)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(primary()) }, LinearLayout.LayoutParams(0, dp(38), 1f))
        val toggle = Switch(this).apply {
            isChecked = multi.getBoolean(overrideKey, false)
            text = "单独"
        }
        row.addView(toggle)
        parent.addView(row)
        val value = TextView(this).apply { textSize = 12f; setTextColor(secondary()) }
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = multi.getInt(valueKey, default).coerceIn(min, max) - min
            isEnabled = toggle.isChecked
        }
        fun updateText(v: Int) {
            val globalPref = if (field == "alpha") "global_background_alpha" else "global_$field"
            value.text = if (toggle.isChecked) "单独设置：$v$suffix" else "跟随全局：${multi.getInt(globalPref, default)}$suffix"
        }
        updateText(seek.progress + min)
        parent.addView(value)
        parent.addView(seek, LinearLayout.LayoutParams(-1, dp(26)))
        toggle.setOnCheckedChangeListener { _, checked ->
            multi.edit().putBoolean(overrideKey, checked).apply()
            seek.isEnabled = checked
            updateText(seek.progress + min)
            refreshOverlay()
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + min
                updateText(v)
                if (fromUser) multi.edit().putInt(valueKey, v).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { refreshOverlay() }
        })
    }

    private fun chooseBinding(id: String) {
        val choices = arrayOf("时钟 · 第1组", "时钟 · 第2组", "时钟 · 第3组", "正计时 · 第1组", "正计时 · 第2组", "正计时 · 第3组", "倒计时 · 第1组", "倒计时 · 第2组", "倒计时 · 第3组")
        val currentMode = multi.getString(key(id, "mode"), "down")
        val currentGroup = multi.getInt(key(id, "group"), 0)
        val modeIndex = when (currentMode) { "clock" -> 0; "up" -> 1; else -> 2 }
        val selected = modeIndex * 3 + currentGroup
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("选择联动的数据组")
            .setSingleChoiceItems(choices, selected) { dialog, which ->
                val selectedMode = when (which / 3) { 0 -> "clock"; 1 -> "up"; else -> "down" }
                multi.edit().putString(key(id, "mode"), selectedMode)
                    .putInt(key(id, "group"), which % 3).apply()
                dialog.dismiss()
                refreshOverlay()
                renderPage()
            }.setNegativeButton("取消", null).show()
    }

    private fun chooseColor(id: String, field: String, title: String) {
        val defaultColor = when (field) {
            "background" -> multi.getInt("global_background", defaultBackground)
            "text_color" -> multi.getInt("global_text_color", Color.WHITE)
            else -> multi.getInt("global_text_stroke_color", Color.BLACK)
        }
        val tag = "floating_clock_${field}_${id}"
        if (supportFragmentManager.isStateSaved || supportFragmentManager.findFragmentByTag(tag) != null) return
        ColorPickerDialog().apply {
            setInitialColor(multi.getInt(key(id, field), defaultColor))
            setDialogTitle(title)
            setListener { picked ->
                multi.edit().putInt(key(id, field), picked.argb)
                    .putBoolean(key(id, when (field) {
                        "background" -> "follow_global_background"
                        "text_color" -> "follow_global_text_color"
                        else -> "follow_global_text_stroke_color"
                    }), false)
                    .apply()
                refreshOverlay()
                renderPage()
            }
        }.show(supportFragmentManager, tag)
    }
}
