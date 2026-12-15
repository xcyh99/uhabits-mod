package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.DigitalClockWidgetProvider

/** Central settings page for all home-screen widgets; individual widget settings live here. */
class DesktopWidgetSettingsActivity : AppCompatActivity() {
    private val store by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
    private var shortcutCountLabel: TextView? = null
    private val slots = listOf(
        Slot("hour", "小时区域", "单独设置点击小时数字后打开的目标"),
        Slot("minute", "分钟区域", "单独设置点击分钟数字后打开的目标"),
        Slot("date", "日期星期区域", "点击日期或星期后打开")
    )
    private data class Slot(val key: String, val title: String, val hint: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let {
            AndroidThemeSwitcher(this, it).apply()
        }
        super.onCreate(savedInstanceState)
        val openControlPage = intent.getBooleanExtra(EXTRA_OPEN_CONTROL_PAGE, false)
        title = if (openControlPage) "快捷时钟设置" else "桌面组件设置"
        if (openControlPage) render() else renderLandingPage()
    }

    /**
     * First-level landing page. Keep this separate from the existing control page so
     * future widget types can be added here without crowding the settings controls.
     */
    private fun renderLandingPage() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(28))
            setBackgroundColor(resolvePageBackground())
        }
        root.addView(TextView(this).apply {
            text = "桌面组件设置"
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(resolvePrimaryText())
            setPadding(dp(2), dp(18), dp(2), dp(9))
        })
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(15), dp(14), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (isDark()) Color.rgb(45, 48, 55) else Color.WHITE)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (isDark()) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@DesktopWidgetSettingsActivity, DesktopWidgetSettingsActivity::class.java)
                    .putExtra(EXTRA_OPEN_CONTROL_PAGE, true))
            }
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(TextView(this).apply {
            text = "快捷时钟设置"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(resolvePrimaryText())
        })
        labels.addView(TextView(this).apply {
            text = "设置快捷时钟的显示、布局和点击区域"
            textSize = 12f
            setTextColor(resolveSecondaryText())
            setPadding(0, dp(3), 0, 0)
        })
        item.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        item.addView(TextView(this).apply {
            text = "›"
            textSize = 27f
            setTextColor(resolveSecondaryText())
            gravity = android.view.Gravity.CENTER
        })
        root.addView(item, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val pictureItem = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(15), dp(14), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (isDark()) Color.rgb(45, 48, 55) else Color.WHITE)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (isDark()) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@DesktopWidgetSettingsActivity,
                    PictureShortcutWidgetSettingsActivity::class.java))
            }
        }
        val pictureLabels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pictureLabels.addView(TextView(this).apply {
            text = "图片组件设置"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(resolvePrimaryText())
        })
        pictureLabels.addView(TextView(this).apply {
            text = "管理已添加的图片组件，修改图片和左右点击目标"
            textSize = 12f
            setTextColor(resolveSecondaryText())
            setPadding(0, dp(3), 0, 0)
        })
        pictureItem.addView(pictureLabels, LinearLayout.LayoutParams(0, -2, 1f))
        pictureItem.addView(TextView(this).apply {
            text = "›"
            textSize = 27f
            setTextColor(resolveSecondaryText())
            gravity = android.view.Gravity.CENTER
        })
        root.addView(pictureItem, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        updateWidget()
        shortcutCountLabel?.text = visibleShortcutCount().toString() + "个快捷"
    }

    private fun visibleShortcutCount(): Int {
        val limit = store.getInt("digital_clock_shortcut_count", 4).coerceIn(0, 8)
        return (1..8).count { slot -> store.getBoolean("digital_clock_shortcut_enabled_$slot", slot <= 4) }.coerceAtMost(limit)
    }

    private fun render() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(18))
            setBackgroundColor(resolvePageBackground())
        }
        var currentSection: LinearLayout? = null

        // Compact cards keep related controls visible together; no accordion layers.
        fun section(title: String, hint: String? = null) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(7), dp(10), dp(5))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (isDark()) Color.rgb(39, 42, 49) else Color.WHITE)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), if (isDark()) Color.rgb(65, 69, 77) else Color.rgb(228, 230, 234))
                }
            }
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(1), dp(1), dp(1), dp(4))
            }
            heading.addView(TextView(this).apply {
                text = title
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(resolvePrimaryText())
            })
            if (!hint.isNullOrBlank()) {
                heading.addView(TextView(this).apply {
                    text = hint
                    textSize = 10f
                    setTextColor(resolveSecondaryText())
                    setPadding(0, dp(1), 0, 0)
                })
            }
            card.addView(heading, LinearLayout.LayoutParams(-1, -2))
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
            currentSection = card
        }

        fun addDivider() {
            currentSection?.addView(android.view.View(this).apply {
                setBackgroundColor(if (isDark()) Color.rgb(62, 65, 72) else Color.rgb(237, 238, 241))
            }, LinearLayout.LayoutParams(-1, dp(1)))
        }

        fun actionCard(title: String, summary: String, rightText: String? = null, enabled: Boolean = true, action: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(1), dp(5), dp(1), dp(5))
                isClickable = enabled
                isFocusable = enabled
                alpha = if (enabled) 1f else 0.38f
                if (enabled) setOnClickListener { action() }
            }
            val textColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            textColumn.addView(TextView(this).apply {
                text = title
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(resolvePrimaryText())
            })
            if (summary.isNotBlank()) {
                textColumn.addView(TextView(this).apply {
                    text = summary
                    textSize = 10f
                    setTextColor(resolveSecondaryText())
                    setPadding(0, 0, 0, 0)
                })
            }
            row.addView(textColumn, LinearLayout.LayoutParams(0, -2, 1f))
            if (!rightText.isNullOrBlank()) {
                val countView = TextView(this).apply {
                    text = rightText
                    textSize = 10f
                    setTextColor(Color.rgb(76, 175, 80))
                    setPadding(dp(4), 0, dp(5), 0)
                }
                if (title == "快捷方式管理") shortcutCountLabel = countView
                row.addView(countView)
            }
            row.addView(TextView(this).apply {
                text = "›"
                textSize = 18f
                setTextColor(resolveSecondaryText())
                gravity = android.view.Gravity.CENTER
            })
            currentSection?.addView(row, LinearLayout.LayoutParams(-1, -2))
            addDivider()
        }

        // ① Widget actions
        section("组件", "添加或预览快捷时钟")
        actionCard("添加到桌面", "将快捷时钟添加到手机桌面") { pinWidget() }
        actionCard("预览效果", "查看当前设置，不会修改参数") { showWidgetPreview() }

        // ② Layout mode selection and the matching design entries belong together.
        section("排版模式", "先选择当前使用的排版，再进入对应设计")
        val modeGroup = android.widget.RadioGroup(this).apply {
            orientation = android.widget.RadioGroup.HORIZONTAL
            setPadding(dp(5), dp(1), dp(5), dp(1))
        }
        val nativeMode = android.widget.RadioButton(this).apply {
            id = android.view.View.generateViewId()
            text = "原生层"
            textSize = 12f
            setTextColor(resolvePrimaryText())
        }
        val smartMode = android.widget.RadioButton(this).apply {
            id = android.view.View.generateViewId()
            text = "智能层"
            textSize = 12f
            setTextColor(resolvePrimaryText())
        }
        modeGroup.addView(nativeMode, android.widget.RadioGroup.LayoutParams(0, -2, 1f))
        modeGroup.addView(smartMode, android.widget.RadioGroup.LayoutParams(0, -2, 1f))
        val selectedLayer = store.getInt(KEY_LAYOUT_MODE, 0).coerceIn(0, 1)
        modeGroup.check(if (selectedLayer == 1) smartMode.id else nativeMode.id)
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            val next = if (checkedId == smartMode.id) 1 else 0
            if (store.getInt(KEY_LAYOUT_MODE, 0) != next) {
                store.edit().putInt(KEY_LAYOUT_MODE, next).apply()
                updateWidget()
                render()
            }
        }
        currentSection?.addView(modeGroup, LinearLayout.LayoutParams(-1, -2))
        addDivider()
        actionCard(
            "原生层排版设计",
            if (selectedLayer == 0) "当前模式 · 点击进入设置" else "当前未启用 · 暂不可进入设置",
            enabled = selectedLayer == 0
        ) { showNativeLayerSettings() }
        actionCard(
            "智能层排版设计",
            if (selectedLayer == 1) "当前模式 · 点击进入设置" else "当前未启用 · 暂不可进入设置",
            enabled = selectedLayer == 1
        ) { showSmartLayerSettings() }

        // ③ Shared layout and display controls.
        section("布局与显示", "四行布局及日期显示的统一设置")
        actionCard("四行高度", "小时、分钟、日期和快捷入口的显示窗口") { showRowSettings() }
        actionCard("日期与快捷入口垂直位置", "小时、分钟的垂直移动已归入原生层设置") { showVerticalOffsetSettings() }
        actionCard("四行白边设置", "分别开关小时、分钟、日期、快捷入口白边") { showBorderSettingsDialog() }
        actionCard("日期字体与字号", "小时、分钟字体已归入各自的原生层、智能层设置") { showFontSettingsDialog() }
        actionCard("日期排版设置", "日期星期字符间距与横向变形") {
            showRowSpacingSettings("date", "第三行 · 日期星期")
        }

        // ④ Color and background
        section("颜色与背景", "集中管理组件各行颜色、底色和透明度")
        actionCard("颜色设置", "小时、分钟、日期分别设置颜色") { showColorSettings() }
        actionCard("背景颜色与透明度", "调整组件底色和透明程度") { showBackgroundSettings() }

        // ⑤ Time/date and shortcuts
        section("时间与快捷入口", "时间格式与桌面第四行快捷方式")
        actionCard("时间制式与日期格式", "设置12/24小时制和日期星期显示格式") { showTimeDateSettings() }
        actionCard("快捷方式管理", "设置0～8个快捷方式，调整显示、排序、编辑和删除",
            rightText = visibleShortcutCount().toString() + "个快捷") {
            startActivity(Intent(this, DigitalClockShortcutManagementActivity::class.java))
        }

        // ⑥ Tap targets and maintenance
        section("点击区域与其他", "设置不同区域的点击目标，或恢复快捷时钟默认值")
        slots.filter { it.key == "hour" || it.key == "minute" || it.key == "date" }.forEach { slot ->
            val legacyTimeTarget = if (slot.key == "hour" || slot.key == "minute") {
                store.getString("digital_clock_target_time", null)
            } else null
            val current = (store.getString(key(slot.key), null) ?: legacyTimeTarget)
                ?.let(::targetLabel) ?: "未设置"
            actionCard(slot.title, "当前：$current") { chooseTarget(slot) }
        }
        actionCard("恢复快捷时钟默认设置", "只重置快捷时钟，不影响其他组件或参数中心") {
            confirmReset()
        }

        root.addView(TextView(this).apply {
            text = "白字权重、白边、颜色阈值等显示参数仍由「参数中心」统一管理。"
            textSize = 11f
            setTextColor(resolveSecondaryText())
            setPadding(dp(2), dp(3), dp(2), 0)
        })
        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun createCompactFontAdapter(): android.widget.ArrayAdapter<String> =
        object : android.widget.ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            listOf("系统默认", "Roboto Light")
        ) {
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                super.getView(position, convertView, parent).apply {
                    (this as? TextView)?.textSize = 12f
                }

            override fun getDropDownView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                super.getDropDownView(position, convertView, parent).apply {
                    (this as? TextView)?.textSize = 12f
                }
        }

    private fun showFontSettingsDialog() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(4), dp(14), dp(4)) }
        panel.addView(TextView(this).apply {
            text = "小时、分钟字体已分别归入原生层和智能层设置；这里仅保留日期字体与日期字号。"
            textSize = 11f; setTextColor(resolveSecondaryText())
        })
        panel.addView(TextView(this).apply { text = "日期字体"; textSize = 12f; setTextColor(resolvePrimaryText()); setPadding(0, dp(4), 0, 0) })
        val dateFont = android.widget.Spinner(this).apply {
            adapter = createCompactFontAdapter()
            setSelection(if (store.getString("digital_clock_date_font_family", "default") == "roboto_light") 1 else 0)
        }
        panel.addView(dateFont, LinearLayout.LayoutParams(-1, dp(36)))
        val dateRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        dateRow.addView(TextView(this).apply { text = "日期字号（sp）"; textSize = 12f; setTextColor(resolvePrimaryText()) }, LinearLayout.LayoutParams(0, -2, 1f))
        val dateSize = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true); gravity = android.view.Gravity.CENTER; textSize = 12f
            setText(store.getFloat(KEY_DATE_SIZE, 15f).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() })
        }
        dateRow.addView(dateSize, LinearLayout.LayoutParams(dp(72), dp(36))); panel.addView(dateRow)
        val dialog = AlertDialog.Builder(this).setTitle("日期字体与字号").setView(panel)
            .setNegativeButton("取消", null).setPositiveButton("保存", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val size = dateSize.text.toString().trim().toFloatOrNull()
                if (size == null || size !in 1f..300f) { dateSize.error = "请输入 1～300"; return@setOnClickListener }
                store.edit().putString("digital_clock_date_font_family", if (dateFont.selectedItemPosition == 1) "roboto_light" else "default")
                    .putFloat(KEY_DATE_SIZE, size).apply()
                updateWidget(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showBorderSettingsDialog() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(6), dp(20), dp(4))
        }
        panel.addView(TextView(this).apply {
            text = "四行白边分别控制，勾选后点击保存生效。"
            textSize = 10f
            setTextColor(resolveSecondaryText())
            setPadding(0, 0, 0, dp(8))
        })
        val defaults = store.getBoolean(KEY_ROW_BORDER_ENABLED, true)
        val specs = listOf(
            "小时白边" to "digital_clock_hour_border_enabled",
            "分钟白边" to "digital_clock_minute_border_enabled",
            "日期白边" to "digital_clock_date_border_enabled",
            "快捷入口白边" to "digital_clock_shortcut_border_enabled"
        )
        val toggles = specs.map { (label, prefKey) ->
            val toggle = android.widget.CheckBox(this).apply {
                text = label
                textSize = 12f
                setTextColor(resolvePrimaryText())
                isChecked = store.getBoolean(prefKey, defaults)
                setPadding(0, dp(7), 0, dp(7))
            }
            panel.addView(toggle, LinearLayout.LayoutParams(-1, -2))
            prefKey to toggle
        }
        AlertDialog.Builder(this)
            .setTitle("白边设置")
            .setView(panel)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val editor = store.edit()
                toggles.forEach { (key, toggle) -> editor.putBoolean(key, toggle.isChecked) }
                editor.apply()
                updateWidget()
                Toast.makeText(this, "四行白边设置已保存", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showWidgetPreview() {
        val previewLayout = if (store.getString(KEY_DIGITAL_FONT, "default") == "roboto_light") R.layout.widget_digital_clock_roboto_light else R.layout.widget_digital_clock
        val preview = LayoutInflater.from(this).inflate(previewLayout, null, false)
        preview.findViewById<TextView>(R.id.digital_clock_time).apply {
            textSize = store.getFloat(KEY_HOUR_SIZE, 48f)
            setTextColor(store.getInt(KEY_HOUR_COLOR, store.getInt(KEY_TIME_COLOR, Color.WHITE)))
        }
        preview.findViewById<TextView>(R.id.digital_clock_minute).apply {
            textSize = store.getFloat(KEY_MINUTE_SIZE, 48f)
            setTextColor(store.getInt(KEY_MINUTE_COLOR, store.getInt(KEY_TIME_COLOR, Color.WHITE)))
        }
        listOf(
            Triple(R.id.digital_clock_time, "hour", -0.04f),
            Triple(R.id.digital_clock_minute, "minute", -0.04f),
            Triple(R.id.digital_clock_date, "date", -0.04f)
        ).forEach { (id, rowKey, defaultSpacing) ->
            val spacing = store.getFloat("digital_clock_${rowKey}_letter_spacing", defaultSpacing)
            val enabled = store.getBoolean("digital_clock_${rowKey}_transform_enabled", false)
            val scale = if (enabled) store.getFloat("digital_clock_${rowKey}_horizontal_scale", 0.90f) else 1f
            preview.findViewById<TextView>(id).apply {
                letterSpacing = spacing
                scaleX = scale
            }
        }
        val previewBorderDefaults = store.getBoolean(KEY_ROW_BORDER_ENABLED, true)
        val previewBorderRows = listOf(
            R.id.digital_clock_time to "digital_clock_hour_border_enabled",
            R.id.digital_clock_minute to "digital_clock_minute_border_enabled",
            R.id.digital_clock_date to "digital_clock_date_border_enabled",
            R.id.digital_clock_shortcut_row to "digital_clock_shortcut_border_enabled"
        )
        previewBorderRows.forEach { (id, prefKey) ->
            val enabled = store.getBoolean(prefKey, previewBorderDefaults)
            preview.findViewById<android.view.View>(id).setBackgroundResource(if (enabled) R.drawable.digital_clock_row_border else android.R.color.transparent)
        }
        preview.findViewById<android.widget.TextClock>(R.id.digital_clock_date).apply {
            textSize = store.getFloat(KEY_DATE_SIZE, 15f)
            setTextColor(store.getInt(KEY_DATE_COLOR, Color.LTGRAY))
            val format = store.getString(KEY_DATE_FORMAT, "M月d日  EEEE")
            format12Hour = format
            format24Hour = format
        }
        listOf(
            R.id.digital_clock_time to "digital_clock_hour_offset_y",
            R.id.digital_clock_minute to "digital_clock_minute_offset_y",
            R.id.digital_clock_date to "digital_clock_date_offset_y",
            R.id.digital_clock_shortcut_row to "digital_clock_shortcut_offset_y"
        ).forEach { (viewId, prefKey) ->
            preview.findViewById<android.view.View>(viewId).translationY =
                store.getInt(prefKey, 0).coerceIn(-40, 40) * resources.displayMetrics.density
        }
        AlertDialog.Builder(this)
            .setTitle("快捷时钟预览")
            .setView(preview)
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("恢复快捷时钟默认设置")
            .setMessage("将清除时间、日期星期和四个快捷入口的自定义点击目标，恢复默认行为。不会影响其他组件或参数中心。")
            .setNegativeButton("取消", null)
            .setPositiveButton("恢复默认") { _, _ ->
                slots.forEach { store.edit().remove(key(it.key)).apply() }
                store.edit().remove("digital_clock_target_time").apply()
                val resetKeys = listOf(KEY_HOUR_SIZE, KEY_MINUTE_SIZE, KEY_DATE_SIZE, KEY_TIME_COLOR, KEY_HOUR_COLOR, KEY_MINUTE_COLOR, KEY_DATE_COLOR, KEY_DATE_FORMAT,
                    KEY_TIME_MODE, KEY_BG_COLOR, KEY_BG_ALPHA, KEY_SHORTCUT_COUNT,
                    KEY_HOUR_HEIGHT, KEY_MINUTE_HEIGHT, KEY_DATE_HEIGHT, KEY_SHORTCUT_HEIGHT, KEY_HOUR_WEIGHT, KEY_MINUTE_WEIGHT, KEY_DATE_WEIGHT, KEY_SHORTCUT_WEIGHT,
                    "digital_clock_letter_spacing", "digital_clock_transform_enabled", "digital_clock_horizontal_scale",
                    "digital_clock_hour_offset_y", "digital_clock_minute_offset_y", "digital_clock_date_offset_y", "digital_clock_shortcut_offset_y",
                    KEY_LAYOUT_MODE, KEY_KEEP_DIGIT_RATIO, KEY_DIGITAL_FONT) +
                    listOf("hour", "minute", "date").flatMap { row ->
                        listOf("digital_clock_${row}_letter_spacing", "digital_clock_${row}_transform_enabled", "digital_clock_${row}_horizontal_scale")
                    } +
listOf("hour", "minute").flatMap { row ->
                        listOf("smart_size", "smart_vertical_padding", "smart_digit_vertical_padding_dp", "smart_spacing_weight", "smart_character_spacing", "smart_width_scale").map { suffix -> "digital_clock_${row}_${suffix}" }
                    } + listOf("digital_clock_smart_horizontal_padding", "digital_clock_hour_smart_horizontal_padding")
                resetKeys.forEach { store.edit().remove(it).apply() }
                updateWidget()
                render()
                Toast.makeText(this, "快捷时钟设置已恢复默认", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun chooseTarget(slot: Slot) {
        FeatureShortcutPicker.show(
            context = this,
            title = "设置" + slot.title + "的点击目标",
            entries = FeatureShortcutCatalog.getSelectedEntries(this),
            includeNone = true
        ) { selectedKey ->
            store.edit().putString(key(slot.key), selectedKey).apply()
            updateWidget()
            render()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun targetLabel(value: String): String {
        if (value == "none") return "不设置"
        if (value.startsWith("feature:")) {
            return FeatureShortcutCatalog.getCachedEntry(this, value.removePrefix("feature:"))?.name ?: "十字习惯功能"
        }
        if (value.startsWith("system:")) return "手机系统设置"
        if (value.startsWith("app:")) {
            val component = ComponentName.unflattenFromString(value.removePrefix("app:")) ?: return "手机应用"
            return runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(component.packageName, 0)).toString() }.getOrDefault("手机应用")
        }
        return "未设置"
    }

    private fun pinWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, DigitalClockWidgetProvider::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
            if (!manager.requestPinAppWidget(provider, null, null)) {
                Toast.makeText(this, "桌面未接受添加请求，请从桌面组件列表中添加快捷时钟。", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "请长按桌面空白处，在组件列表中添加十字习惯快捷时钟。", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, DigitalClockWidgetProvider::class.java))
        if (ids.isNotEmpty()) DigitalClockWidgetProvider.updateAll(this, manager, ids)
    }



    private fun showSizeSettings() {
        val items = arrayOf("小时字号", "分钟字号", "日期星期字号")
        AlertDialog.Builder(this).setTitle("字号设置")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> chooseSize("小时字号", KEY_HOUR_SIZE, 48f)
                    1 -> chooseSize("分钟字号", KEY_MINUTE_SIZE, 48f)
                    2 -> chooseSize("日期星期字号", KEY_DATE_SIZE, 15f)
                }
            }.setNegativeButton("关闭", null).show()
    }

    private fun showColorSettings() {
        val items = arrayOf("小时数字颜色", "分钟数字颜色", "日期星期颜色")
        AlertDialog.Builder(this).setTitle("颜色设置")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> chooseColor("小时数字颜色", KEY_HOUR_COLOR, Color.WHITE)
                    1 -> chooseColor("分钟数字颜色", KEY_MINUTE_COLOR, Color.WHITE)
                    2 -> chooseColor("日期星期颜色", KEY_DATE_COLOR, Color.LTGRAY)
                }
            }.setNegativeButton("关闭", null).show()
    }

    private fun showTimeDateSettings() {
        val items = arrayOf("日期显示格式", "时间制式")
        AlertDialog.Builder(this).setTitle("时间与日期")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> chooseDateFormat()
                    1 -> chooseTimeMode()
                }
            }.setNegativeButton("关闭", null).show()
    }

    private fun chooseSize(title: String, key: String, defaultValue: Float) {
        val current = store.getFloat(key, defaultValue)
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(if (current % 1f == 0f) current.toInt().toString() else current.toString())
            setSelection(text.length)
            hint = "输入 1～300"
        }
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((24 * resources.displayMetrics.density).toInt(), 0, (24 * resources.displayMetrics.density).toInt(), 0)
            addView(input)
            addView(android.widget.TextView(this@DesktopWidgetSettingsActivity).apply {
                text = "直接输入字号，单位 sp；允许范围 1～300。小时和分钟分别保存、分别生效。"
                textSize = 12f
                setTextColor(resolveSecondaryText())
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("应用", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().toFloatOrNull()
                if (value == null || value !in 1f..300f) {
                    input.error = "请输入 1～300 之间的数字"
                    return@setOnClickListener
                }
                store.edit().putFloat(key, value).apply()
                updateWidget()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun chooseColor(title: String, key: String, defaultValue: Int) {
        val picker = org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog().apply {
            setInitialColor(store.getInt(key, defaultValue))
            setDialogTitle(title)
            setListener { color ->
                store.edit().putInt(key, color.argb).apply()
                updateWidget()
            }
        }
        picker.show(supportFragmentManager, "digital_clock_color_picker_$key")
    }

    private fun chooseDateFormat() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val current = store.getString(KEY_DATE_FORMAT, "M月d日  EEEE") ?: "M月d日  EEEE"
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(4), dp(22), dp(4))
        }
        val input = android.widget.EditText(this).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            hint = "例如：M/d（EEE）"
            setText(current)
            setSelection(text.length)
            textSize = 12f
        }
        container.addView(TextView(this).apply {
            text = "日期格式代码"
            textSize = 10f
            setTextColor(resolveSecondaryText())
            setPadding(0, dp(4), 0, dp(4))
        })
        container.addView(input, LinearLayout.LayoutParams(-1, -2))

        container.addView(TextView(this).apply {
            text = "实时预览（按手机当前日期和语言显示）"
            textSize = 12f
            setTextColor(resolveSecondaryText())
            setPadding(0, dp(12), 0, dp(3))
        })
        val preview = android.widget.TextClock(this).apply {
            textSize = 22f
            setTextColor(resolvePrimaryText())
            format12Hour = current
            format24Hour = current
            setPadding(0, dp(3), 0, dp(8))
        }
        val previewStatus = TextView(this).apply {
            textSize = 11f
            setTextColor(resolveSecondaryText())
        }
        container.addView(preview)
        container.addView(previewStatus)

        fun refreshPreview(pattern: String) {
            if (pattern.isBlank()) {
                previewStatus.text = "格式不能为空"
                return
            }
            runCatching {
                preview.format12Hour = pattern
                preview.format24Hour = pattern
                previewStatus.text = "预览使用 Android 原生 TextClock 格式"
            }.onFailure {
                previewStatus.text = "当前格式无法预览，请检查格式代码"
            }
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshPreview(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        container.addView(TextView(this).apply {
            text = "原生格式代码说明"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(resolvePrimaryText())
            setPadding(0, dp(13), 0, dp(5))
        })
        container.addView(TextView(this).apply {
            text = "y / yy / yyyy：年份（两位或四位）\n" +
                "M / MM：月份（不补零 / 补零）\n" +
                "d / dd：日期（不补零 / 补零）\n" +
                "EEE：星期短格式，简体中文环境通常显示“周三”\n" +
                "EEEE：星期完整名称，通常显示“星期三”\n" +
                "EEEEE：星期窄格式，通常显示“三”\n\n" +
                "汉字、数字、空格、斜杠和括号可以直接组合。若要把英文字母作为普通文字显示，请用单引号括起来。星期文字会受手机系统语言影响。"
            textSize = 12f
            setTextColor(resolveSecondaryText())
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        container.addView(TextView(this).apply {
            text = "常用格式（点击即可填入）"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(resolvePrimaryText())
            setPadding(0, dp(13), 0, dp(5))
        })
        val examples = listOf(
            "月/日（短星期）" to "M/d（EEE）",
            "月/日（窄星期）" to "M/d（EEEEE）",
            "年月日（完整星期）" to "yyyy年M月d日 EEEE",
            "数字日期" to "yyyy-MM-dd"
        )
        examples.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { (label, pattern) ->
                row.addView(android.widget.Button(this).apply {
                    text = "$label\n$pattern"
                    textSize = 11f
                    setOnClickListener {
                        input.setText(pattern)
                        input.setSelection(input.text.length)
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (pair.indexOfFirst { it.second == pattern } == 0) rightMargin = dp(5) else leftMargin = dp(5)
                })
            }
            if (pair.size == 1) row.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f))
            container.addView(row)
        }
        refreshPreview(current)

        val dialog = AlertDialog.Builder(this)
            .setTitle("日期显示格式")
            .setView(android.widget.ScrollView(this).apply { addView(container) })
            .setNegativeButton("取消", null)
            .setPositiveButton("保存格式", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pattern = input.text.toString()
                if (pattern.isBlank()) {
                    input.error = "请输入日期格式"
                    return@setOnClickListener
                }
                store.edit().putString(KEY_DATE_FORMAT, pattern).apply()
                updateWidget()
                dialog.dismiss()
                showTimeDateSettings()
            }
        }
        dialog.show()
    }


    private fun chooseTimeMode() {
        val labels = arrayOf("跟随手机系统", "12 小时制", "24 小时制")
        val selected = store.getInt(KEY_TIME_MODE, 0).coerceIn(0, 2)
        AlertDialog.Builder(this).setTitle("时间制式")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                store.edit().putInt(KEY_TIME_MODE, which).apply()
                updateWidget()
                dialog.dismiss()
                showTimeDateSettings()
            }.setNegativeButton("取消", null).show()
    }

    private fun chooseShortcutCount() {
        val values = (0..8).toList()
        val current = store.getInt(KEY_SHORTCUT_COUNT, 4).coerceIn(0, 8)
        val labels = values.map { if (it == 0) "不显示快捷入口" else "$it 个" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("快捷入口数量")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                store.edit().putInt(KEY_SHORTCUT_COUNT, values[which]).apply()
                updateWidget()
                dialog.dismiss()
                render()
            }.setNegativeButton("取消", null).show()
    }


    private fun showRowSettings() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        panel.addView(TextView(this).apply {
            text = "行高只决定每一行可显示的窗口高度。小时、分钟的字号和排版参数由当前选择的原生层或智能层分别管理；日期和快捷入口保持原有设置。"
            textSize = 10f; setTextColor(resolveSecondaryText()); setPadding(0, 0, 0, dp(10))
        })
        val rowSpecs = listOf(
            Triple("第一行 · 小时", KEY_HOUR_HEIGHT, 48),
            Triple("第二行 · 分钟", KEY_MINUTE_HEIGHT, 48),
            Triple("第三行 · 日期星期", KEY_DATE_HEIGHT, 27),
            Triple("第四行 · 快捷入口", KEY_SHORTCUT_HEIGHT, 37)
        )
        val inputs = rowSpecs.map { (label, prefKey, defaultValue) ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(0, dp(5), 0, dp(5)) }
            line.addView(TextView(this).apply { text = label; textSize = 12f; setTextColor(resolvePrimaryText()) }, LinearLayout.LayoutParams(0, -2, 1f))
            val input = android.widget.EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER; setSingleLine(true); setEms(5)
                gravity = android.view.Gravity.CENTER; hint = "整数 dp"; setText(store.getInt(prefKey, defaultValue).toString())
            }
            line.addView(input, LinearLayout.LayoutParams(dp(100), -2)); panel.addView(line); input
        }
        val dialog = AlertDialog.Builder(this).setTitle("四行高度（整数输入）").setView(panel)
            .setNegativeButton("取消", null).setPositiveButton("应用", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = inputs.map { input -> input.text.toString().trim().toIntOrNull().also { if (it == null || it !in 0..2000) input.error = "请输入 0～2000 的整数 dp" } }
                if (values.any { it == null }) return@setOnClickListener
                rowSpecs.forEachIndexed { index, spec -> store.edit().putInt(spec.second, values[index]!!).apply() }
                updateWidget(); dialog.dismiss(); Toast.makeText(this, "四行高度已保存", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun showNativeLayerSettings() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4)) }
        val saves = mutableListOf<() -> Unit>()
        fun section(title: String) {
            panel.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(resolveSecondaryText()); setPadding(0, dp(5), 0, dp(1)) })
        }
        fun addSlider(label: String, min: Int, max: Int, initial: Int, format: (Int) -> String, onSave: (Int) -> Unit): android.widget.SeekBar {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            val name = TextView(this).apply { text = label; textSize = 12f; setTextColor(resolvePrimaryText()) }
            val value = TextView(this).apply { textSize = 12f; gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL; setTextColor(resolvePrimaryText()); minWidth = dp(60) }
            row.addView(name, LinearLayout.LayoutParams(0, dp(20), 1f)); row.addView(value, LinearLayout.LayoutParams(dp(66), dp(20))); panel.addView(row)
            val seek = android.widget.SeekBar(this).apply { this.max = max - min; progress = initial.coerceIn(min, max) - min; setPadding(0, 0, 0, 0); minimumHeight = dp(18) }
            fun refresh(v: Int) { value.text = format(v) }
            refresh(seek.progress + min)
            seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) { refresh(progress + min) }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
            panel.addView(seek, LinearLayout.LayoutParams(-1, dp(22)))
            saves.add { onSave(seek.progress + min) }
            return seek
        }
        section("字体选择（原生层小时、分钟共用）")
        val font = android.widget.Spinner(this).apply {
            adapter = createCompactFontAdapter()
            setSelection(if (store.getString("digital_clock_native_font_family", "default") == "roboto_light") 1 else 0)
        }
        panel.addView(font, LinearLayout.LayoutParams(-1, dp(34)))
        saves.add { store.edit().putString("digital_clock_native_font_family", if (font.selectedItemPosition == 1) "roboto_light" else "default").apply() }
        listOf(Triple("小时", "hour", KEY_HOUR_SIZE), Triple("分钟", "minute", KEY_MINUTE_SIZE)).forEach { (title, row, sizeKey) ->
            section("—— $title ——")
            addSlider("垂直移动", -40, 40, store.getInt("digital_clock_${row}_offset_y", 0), { "$it dp" }) {
                store.edit().putInt("digital_clock_${row}_offset_y", it).apply()
            }
            addSlider("字体大小", 1, 300, store.getFloat(sizeKey, 48f).toInt(), { "$it sp" }) {
                store.edit().putFloat(sizeKey, it.toFloat()).apply()
            }
            addSlider("字符间距", -20, 20, (store.getFloat("digital_clock_${row}_letter_spacing", -0.04f) * 100).toInt(), {
                String.format(java.util.Locale.US, "%.2f em", it / 100f)
            }) { store.edit().putFloat("digital_clock_${row}_letter_spacing", it / 100f).apply() }
            val enabledKey = "digital_clock_${row}_transform_enabled"
            val scaleKey = "digital_clock_${row}_horizontal_scale"
            val transform = android.widget.Switch(this).apply { text = "启用横向变形"; textSize = 12f; setTextColor(resolvePrimaryText()); isChecked = store.getBoolean(enabledKey, false) }
            panel.addView(transform)
            val scaleSeek = addSlider("横向比例", 60, 120, (store.getFloat(scaleKey, 0.90f) * 100).toInt(), { "$it%" }) {}
            scaleSeek.isEnabled = transform.isChecked
            scaleSeek.alpha = if (transform.isChecked) 1f else 0.4f
            transform.setOnCheckedChangeListener { _, checked -> scaleSeek.isEnabled = checked; scaleSeek.alpha = if (checked) 1f else 0.4f }
            saves.add { store.edit().putBoolean(enabledKey, transform.isChecked).putFloat(scaleKey, (scaleSeek.progress + 60) / 100f).apply() }
        }
        val dialog = AlertDialog.Builder(this).setTitle("原生层设置")
            .setView(android.widget.ScrollView(this).apply { addView(panel) })
            .setNegativeButton("取消", null).setPositiveButton("保存", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                saves.forEach { it() }; updateWidget(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showSmartLayerSettings() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4)) }
        val saves = mutableListOf<() -> Unit>()
        fun section(title: String) {
            panel.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(resolveSecondaryText()); setPadding(0, dp(5), 0, dp(1)) })
        }
        fun addSlider(label: String, min: Int, max: Int, initial: Int, format: (Int) -> String, onSave: (Int) -> Unit) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            val name = TextView(this).apply { text = label; textSize = 12f; setTextColor(resolvePrimaryText()) }
            val value = TextView(this).apply { textSize = 12f; gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL; setTextColor(resolvePrimaryText()); minWidth = dp(60) }
            row.addView(name, LinearLayout.LayoutParams(0, dp(20), 1f)); row.addView(value, LinearLayout.LayoutParams(dp(66), dp(20))); panel.addView(row)
            val seek = android.widget.SeekBar(this).apply { this.max = max - min; progress = initial.coerceIn(min, max) - min; setPadding(0, 0, 0, 0); minimumHeight = dp(18) }
            fun refresh(v: Int) { value.text = format(v) }
            refresh(seek.progress + min)
            seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) { refresh(progress + min) }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
            panel.addView(seek, LinearLayout.LayoutParams(-1, dp(22)))
            saves.add { onSave(seek.progress + min) }
        }
        fun addPairedPadding(row: String) {
            val oldKey = "digital_clock_${row}_smart_vertical_padding"
            val topKey = "digital_clock_${row}_smart_vertical_padding_top"
            val bottomKey = "digital_clock_${row}_smart_vertical_padding_bottom"
            val topSyncKey = "digital_clock_${row}_smart_vertical_padding_top_sync"
            val bottomSyncKey = "digital_clock_${row}_smart_vertical_padding_bottom_sync"
            val edit = store.edit()
            val oldValue = store.getInt(oldKey, 0).coerceIn(-30, 30)
            if (!store.contains(topKey)) edit.putInt(topKey, oldValue)
            if (!store.contains(bottomKey)) edit.putInt(bottomKey, oldValue)
            if (!store.contains(topSyncKey)) edit.putBoolean(topSyncKey, true)
            if (!store.contains(bottomSyncKey)) edit.putBoolean(bottomSyncKey, true)
            edit.apply()
            val topSeek = android.widget.SeekBar(this).apply { max = 60; progress = store.getInt(topKey, oldValue) + 30; setPadding(0,0,0,0) }
            val bottomSeek = android.widget.SeekBar(this).apply { max = 60; progress = store.getInt(bottomKey, oldValue) + 30; setPadding(0,0,0,0) }
            val topValue = TextView(this).apply { textSize = 11f; setTextColor(resolvePrimaryText()); minWidth = dp(42) }
            val bottomValue = TextView(this).apply { textSize = 11f; setTextColor(resolvePrimaryText()); minWidth = dp(42) }
            val topSync = android.widget.CheckBox(this).apply { text = "同步"; textSize = 11f; isChecked = store.getBoolean(topSyncKey, true); setTextColor(resolvePrimaryText()); setPadding(0,0,0,0) }
            val bottomSync = android.widget.CheckBox(this).apply { text = "同步"; textSize = 11f; isChecked = store.getBoolean(bottomSyncKey, true); setTextColor(resolvePrimaryText()); setPadding(0,0,0,0) }
            fun line(label: String, value: TextView, seek: android.widget.SeekBar, check: android.widget.CheckBox) {
                val rowView = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
                rowView.addView(TextView(this).apply { text = label; textSize = 11f; setTextColor(resolvePrimaryText()) }, LinearLayout.LayoutParams(dp(72), dp(24)))
                rowView.addView(seek, LinearLayout.LayoutParams(0, dp(24), 1f))
                rowView.addView(value, LinearLayout.LayoutParams(dp(42), dp(24)))
                rowView.addView(check, LinearLayout.LayoutParams(dp(58), dp(28)))
                panel.addView(rowView)
            }
            fun refresh() { topValue.text = "${topSeek.progress - 30}%"; bottomValue.text = "${bottomSeek.progress - 30}%" }
            var syncing = false
            topSeek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser && topSync.isChecked && bottomSync.isChecked && !syncing) { syncing = true; bottomSeek.progress = p; syncing = false }
                    refresh()
                }
                override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
            })
            bottomSeek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser && topSync.isChecked && bottomSync.isChecked && !syncing) { syncing = true; topSeek.progress = p; syncing = false }
                    refresh()
                }
                override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
            })
            topSync.setOnCheckedChangeListener { _, checked -> store.edit().putBoolean(topSyncKey, checked).apply() }
            bottomSync.setOnCheckedChangeListener { _, checked -> store.edit().putBoolean(bottomSyncKey, checked).apply() }
            refresh()
            line("上空间留白", topValue, topSeek, topSync)
            line("下空间留白", bottomValue, bottomSeek, bottomSync)
            saves.add {
                val top = topSeek.progress - 30
                val bottom = bottomSeek.progress - 30
                store.edit().putInt(topKey, top).putInt(bottomKey, bottom)
                    .putBoolean(topSyncKey, topSync.isChecked).putBoolean(bottomSyncKey, bottomSync.isChecked).apply()
            }
        }
        // Font family is the seventh item and remains shared by the two shortcut-clock rows.
        section("字体选择")
        val font = android.widget.Spinner(this).apply {
            adapter = createCompactFontAdapter()
            setSelection(if (store.getString("digital_clock_smart_font_family", "default") == "roboto_light") 1 else 0)
        }
        panel.addView(font, LinearLayout.LayoutParams(-1, dp(34)))
        saves.add { store.edit().putString("digital_clock_smart_font_family", if (font.selectedItemPosition == 1) "roboto_light" else "default").apply() }

        listOf(Triple("小时", "hour", 48), Triple("分钟", "minute", 48)).forEach { (title, row, defaultSize) ->
            section("—— $title ——")
            // 六项均为独立滑动条，分别保存到小时/分钟自己的偏好键。
            addSlider("字体大小", 1, 300, store.getInt("digital_clock_${row}_smart_size", defaultSize), { "$it sp" }) {
                store.edit().putInt("digital_clock_${row}_smart_size", it).apply()
            }
            addSlider("横向比例", 50, 500, store.getInt("digital_clock_${row}_smart_width_scale", 500), { "$it%" }) {
                store.edit().putInt("digital_clock_${row}_smart_width_scale", it).apply()
            }
            addPairedPadding(row)
            addSlider("字符垂直留白", -12, 12, store.getInt("digital_clock_${row}_smart_digit_vertical_padding_dp", 0), { "${it} dp" }) {
                store.edit().putInt("digital_clock_${row}_smart_digit_vertical_padding_dp", it.coerceIn(-12, 12)).apply()
            }
            addSlider("数字间距权重", -20, 100, store.getInt("digital_clock_${row}_smart_spacing_weight", 100), { "$it%" }) {
                store.edit().putInt("digital_clock_${row}_smart_spacing_weight", it).apply()
            }
            addSlider("字符间距", -50, 50, store.getInt("digital_clock_${row}_smart_character_spacing", 0), {
                String.format(java.util.Locale.US, "%+.2f em", it / 100f)
            }) { store.edit().putInt("digital_clock_${row}_smart_character_spacing", it).apply() }
        }
        val dialog = AlertDialog.Builder(this).setTitle("智能层设置")
            .setView(android.widget.ScrollView(this).apply { addView(panel) })
            .setNegativeButton("取消", null).setPositiveButton("保存", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                saves.forEach { it() }; updateWidget(); dialog.dismiss()
                Toast.makeText(this, "智能层设置已保存", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
        // Use nearly the full device width so the smart-layer sliders,
        // especially the paired upper/lower padding controls, remain practical.
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels - dp(16)).coerceAtLeast(dp(280)),
            android.view.WindowManager.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showRowBorderSettings() {
        val toggle = android.widget.CheckBox(this).apply {
            text = "四行全部显示白色边框"
            textSize = 12f
            setTextColor(resolvePrimaryText())
            isChecked = store.getBoolean(KEY_ROW_BORDER_ENABLED, true)
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, (12 * resources.displayMetrics.density).toInt(), pad, (12 * resources.displayMetrics.density).toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("四行白色边框")
            .setMessage("边框只用于标示每一行的范围，不改变行高、字号、文字位置或快捷图标尺寸。")
            .setView(toggle)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                store.edit().putBoolean(KEY_ROW_BORDER_ENABLED, toggle.isChecked).apply()
                updateWidget()
                render()
                Toast.makeText(this, if (toggle.isChecked) "四行白边已开启" else "四行白边已关闭", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showVerticalOffsetSettings() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val specs = listOf(
            Triple("第三行 · 日期星期", "digital_clock_date_offset_y", 0),
            Triple("第四行 · 快捷图标", "digital_clock_shortcut_offset_y", 0)
        )
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(6), dp(16), dp(6)) }
        panel.addView(TextView(this).apply {
            text = "这里只保留日期和快捷图标的位置设置。小时、分钟的垂直移动已分别放入原生层设置。"
            textSize = 12f; setTextColor(resolveSecondaryText()); setPadding(0, 0, 0, dp(6))
        })
        val bars = specs.map { (label, key, defaultValue) ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(3), 0, dp(5)) }
            val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            val value = TextView(this).apply { text = "${store.getInt(key, defaultValue)} dp"; textSize = 12f; setTextColor(resolvePrimaryText()) }
            header.addView(TextView(this).apply { text = label; textSize = 12f; setTextColor(resolvePrimaryText()) }, LinearLayout.LayoutParams(0, -2, 1f))
            header.addView(value); row.addView(header)
            val bar = android.widget.SeekBar(this).apply { max = 80; progress = store.getInt(key, defaultValue).coerceIn(-40, 40) + 40 }
            bar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) { value.text = "${progress - 40} dp" }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
            row.addView(bar); panel.addView(row); key to bar
        }
        AlertDialog.Builder(this).setTitle("日期与快捷入口垂直位置").setView(panel)
            .setNegativeButton("取消", null).setPositiveButton("保存") { _, _ ->
                val editor = store.edit(); bars.forEach { (key, bar) -> editor.putInt(key, bar.progress - 40) }
                editor.apply(); updateWidget()
            }.show()
    }

    private fun showSpacingAndTransformSettings() {
        val rows = listOf(
            Triple("第一行 · 小时", "hour", -0.04f),
            Triple("第二行 · 分钟", "minute", -0.04f)
        )
        val rowLabels = rows.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("独立字符间距与数字变形")
            .setItems(rowLabels) { _, which -> showRowSpacingSettings(rows[which].second, rows[which].first) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showRowSpacingSettings(rowKey: String, rowTitle: String) {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val spacingKey = "digital_clock_${rowKey}_letter_spacing"
        val enabledKey = "digital_clock_${rowKey}_transform_enabled"
        val scaleKey = "digital_clock_${rowKey}_horizontal_scale"
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        fun card(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (isDark()) Color.rgb(48, 51, 58) else Color.rgb(245, 247, 250))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), if (isDark()) Color.rgb(75, 79, 88) else Color.rgb(225, 229, 235))
            }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(12)
            panel.addView(this, lp)
        }
        fun label(parent: LinearLayout, value: String, size: Float = 14f, color: Int = resolvePrimaryText()) {
            parent.addView(TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
            })
        }
        label(panel, "仅调整$rowTitle，另外两行不会受到影响。", 10f, resolveSecondaryText())
        val spacingCard = card()
        label(spacingCard, "字符间距", 12f)
        val spacingValue = TextView(this).apply {
            textSize = 12f
            setTextColor(resolvePrimaryText())
            setPadding(0, dp(6), 0, dp(2))
        }
        spacingCard.addView(spacingValue)
        label(spacingCard, "范围 -0.20 ～ 0.20；越小字符越紧", 12f, resolveSecondaryText())
        val spacingSeek = android.widget.SeekBar(this).apply {
            max = 40
            progress = ((store.getFloat(spacingKey, -0.04f).coerceIn(-0.20f, 0.20f) + 0.20f) * 100f).toInt()
        }
        spacingCard.addView(spacingSeek)
        val transformCard = card()
        label(transformCard, "横向变形", 12f)
        val transformSwitch = android.widget.Switch(this).apply {
            text = "只对${rowTitle}启用"
            setTextColor(resolvePrimaryText())
            isChecked = store.getBoolean(enabledKey, false)
        }
        transformCard.addView(transformSwitch)
        val scaleValue = TextView(this).apply {
            textSize = 12f
            setTextColor(resolvePrimaryText())
            setPadding(0, dp(6), 0, dp(2))
        }
        label(transformCard, "宽度比例", 12f)
        transformCard.addView(scaleValue)
        label(transformCard, "0.60 为压窄，1.00 为原宽，1.20 为拉宽", 12f, resolveSecondaryText())
        val scaleSeek = android.widget.SeekBar(this).apply {
            max = 60
            progress = ((store.getFloat(scaleKey, 0.90f).coerceIn(0.60f, 1.20f) - 0.60f) * 100f).toInt()
        }
        transformCard.addView(scaleSeek)
        fun updateSpacingLabel(progress: Int) {
            spacingValue.text = String.format(java.util.Locale.US, "%.2f", progress / 100f - 0.20f)
        }
        fun updateScaleLabel(progress: Int) {
            scaleValue.text = String.format(java.util.Locale.US, "%.2f", progress / 100f + 0.60f)
        }
        spacingSeek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) = updateSpacingLabel(progress)
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })
        scaleSeek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) = updateScaleLabel(progress)
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })
        updateSpacingLabel(spacingSeek.progress)
        updateScaleLabel(scaleSeek.progress)
        fun refreshScale() {
            scaleSeek.isEnabled = transformSwitch.isChecked
            scaleValue.alpha = if (transformSwitch.isChecked) 1f else 0.4f
            scaleSeek.alpha = if (transformSwitch.isChecked) 1f else 0.4f
        }
        transformSwitch.setOnCheckedChangeListener { _, _ -> refreshScale() }
        refreshScale()
        val scroll = android.widget.ScrollView(this).apply {
            addView(panel)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(rowTitle)
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setNeutralButton("恢复本行默认", null)
            .setPositiveButton("保存设置", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                spacingSeek.progress = 16
                transformSwitch.isChecked = false
                scaleSeek.progress = 30
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val spacing = spacingSeek.progress / 100f - 0.20f
                val scale = scaleSeek.progress / 100f + 0.60f
                store.edit()
                    .putFloat(spacingKey, spacing)
                    .putBoolean(enabledKey, transformSwitch.isChecked)
                    .putFloat(scaleKey, scale)
                    .apply()
                updateWidget()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showBackgroundSettings() {
        val choices = arrayOf("选择背景颜色", "调整背景透明度")
        AlertDialog.Builder(this).setTitle("背景设置")
            .setItems(choices) { _, which ->
                if (which == 0) chooseBackgroundColor() else chooseBackgroundAlpha()
            }.setNegativeButton("关闭", null).show()
    }

    private fun chooseBackgroundColor() {
        val current = store.getInt(KEY_BG_COLOR, Color.rgb(35, 45, 60))
        val picker = org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog().apply {
            setInitialColor(current)
            setDialogTitle("选择组件背景颜色")
            setListener { color ->
                store.edit().putInt(KEY_BG_COLOR, color.argb).apply()
                updateWidget()
            }
        }
        picker.show(supportFragmentManager, "digital_clock_background_picker")
    }

    private fun chooseBackgroundAlpha() {
        val seek = android.widget.SeekBar(this).apply {
            max = 100
            progress = store.getInt(KEY_BG_ALPHA, 90).coerceIn(0, 100)
        }
        AlertDialog.Builder(this).setTitle("背景透明度")
            .setMessage("0% 为完全透明，100% 为完全不透明。")
            .setView(seek)
            .setPositiveButton("应用") { _, _ ->
                store.edit().putInt(KEY_BG_ALPHA, seek.progress).apply()
                updateWidget()
            }.setNegativeButton("取消", null).show()
    }

    private fun key(slot: String) = "digital_clock_target_$slot"

    companion object {
        private const val EXTRA_OPEN_CONTROL_PAGE = "open_time_widget_control_page"
        private const val KEY_HOUR_SIZE = "digital_clock_hour_size"
        private const val KEY_MINUTE_SIZE = "digital_clock_minute_size"
        private const val KEY_DATE_SIZE = "digital_clock_date_size"
        private const val KEY_DIGITAL_FONT = "digital_clock_font_family"
        private const val KEY_TIME_COLOR = "digital_clock_time_color"
        private const val KEY_HOUR_COLOR = "digital_clock_hour_color"
        private const val KEY_MINUTE_COLOR = "digital_clock_minute_color"
        private const val KEY_DATE_COLOR = "digital_clock_date_color"
        private const val KEY_DATE_FORMAT = "digital_clock_date_format"
        private const val KEY_TIME_MODE = "digital_clock_time_mode"
        private const val KEY_BG_COLOR = "digital_clock_bg_color"
        private const val KEY_BG_ALPHA = "digital_clock_bg_alpha"
        private const val KEY_SHORTCUT_COUNT = "digital_clock_shortcut_count"
        private const val KEY_HOUR_HEIGHT = "digital_clock_hour_height"
        private const val KEY_MINUTE_HEIGHT = "digital_clock_minute_height"
        private const val KEY_DATE_HEIGHT = "digital_clock_date_height"
        private const val KEY_SHORTCUT_HEIGHT = "digital_clock_shortcut_height"
        private const val KEY_HOUR_WEIGHT = "digital_clock_hour_weight"
        private const val KEY_MINUTE_WEIGHT = "digital_clock_minute_weight"
        private const val KEY_DATE_WEIGHT = "digital_clock_date_weight"
        private const val KEY_SHORTCUT_WEIGHT = "digital_clock_shortcut_weight"
        private const val KEY_LAYOUT_MODE = "digital_clock_layout_mode"
        private const val KEY_KEEP_DIGIT_RATIO = "digital_clock_keep_digit_ratio"
        private const val KEY_ROW_BORDER_ENABLED = "digital_clock_row_border_enabled"
        private const val KEY_HOUR_OFFSET_Y = "digital_clock_hour_offset_y"
        private const val KEY_MINUTE_OFFSET_Y = "digital_clock_minute_offset_y"
        private const val KEY_DATE_OFFSET_Y = "digital_clock_date_offset_y"
        private const val KEY_SHORTCUT_OFFSET_Y = "digital_clock_shortcut_offset_y"
    }
    private fun resolvePageBackground() = org.isoron.uhabits.utils.StyledResources(this).getColor(R.attr.contrast0)
    private fun resolvePrimaryText(): Int = if (isDark()) Color.WHITE else Color.BLACK
    private fun resolveSecondaryText(): Int = if (isDark()) Color.LTGRAY else Color.DKGRAY
    private fun isDark() = androidx.core.graphics.ColorUtils.calculateLuminance(resolvePageBackground()) < 0.5
}
