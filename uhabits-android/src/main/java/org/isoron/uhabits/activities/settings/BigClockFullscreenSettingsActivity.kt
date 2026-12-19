package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialog

/** Independent appearance controls for all three fullscreen rows. */
class BigClockFullscreenSettingsActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(BigClockActivity.PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "全屏设置"
        run {
            val edit = state.edit()
            fun migrateInt(oldKey: String, nativeKey: String, smartKey: String, defaultValue: Int) {
                val value = state.getInt(oldKey, defaultValue)
                if (!state.contains(nativeKey)) edit.putInt(nativeKey, value)
                if (!state.contains(smartKey)) edit.putInt(smartKey, value)
            }
            fun migrateFloat(oldKey: String, nativeKey: String, smartKey: String) {
                val value = state.getFloat(oldKey, 0f)
                if (!state.contains(nativeKey)) edit.putFloat(nativeKey, value)
                if (!state.contains(smartKey)) edit.putFloat(smartKey, value)
            }
            fun migrateString(oldKey: String, nativeKey: String, smartKey: String, defaultValue: String) {
                val value = state.getString(oldKey, defaultValue) ?: defaultValue
                if (!state.contains(nativeKey)) edit.putString(nativeKey, value)
                if (!state.contains(smartKey)) edit.putString(smartKey, value)
            }
            migrateInt(BigClockFullscreenActivity.KEY_FIRST_SIZE, BigClockFullscreenActivity.KEY_FIRST_NATIVE_SIZE, BigClockFullscreenActivity.KEY_FIRST_SMART_SIZE, 220)
            migrateInt(BigClockFullscreenActivity.KEY_SECOND_SIZE, BigClockFullscreenActivity.KEY_SECOND_NATIVE_SIZE, BigClockFullscreenActivity.KEY_SECOND_SMART_SIZE, 220)
            migrateInt(BigClockFullscreenActivity.KEY_THIRD_SIZE, BigClockFullscreenActivity.KEY_THIRD_NATIVE_SIZE, BigClockFullscreenActivity.KEY_THIRD_SMART_SIZE, 17)
            migrateInt(BigClockFullscreenActivity.KEY_FIRST_OFFSET, BigClockFullscreenActivity.KEY_FIRST_NATIVE_OFFSET, BigClockFullscreenActivity.KEY_FIRST_NATIVE_OFFSET, 0)
            migrateInt(BigClockFullscreenActivity.KEY_SECOND_OFFSET, BigClockFullscreenActivity.KEY_SECOND_NATIVE_OFFSET, BigClockFullscreenActivity.KEY_SECOND_NATIVE_OFFSET, 0)
            migrateInt(BigClockFullscreenActivity.KEY_THIRD_OFFSET, BigClockFullscreenActivity.KEY_THIRD_NATIVE_OFFSET, BigClockFullscreenActivity.KEY_THIRD_NATIVE_OFFSET, 0)
            migrateFloat(BigClockFullscreenActivity.KEY_FIRST_LETTER_SPACING, BigClockFullscreenActivity.KEY_FIRST_NATIVE_LETTER_SPACING, BigClockFullscreenActivity.KEY_FIRST_SMART_LETTER_SPACING)
            migrateFloat(BigClockFullscreenActivity.KEY_SECOND_LETTER_SPACING, BigClockFullscreenActivity.KEY_SECOND_NATIVE_LETTER_SPACING, BigClockFullscreenActivity.KEY_SECOND_SMART_LETTER_SPACING)
            migrateFloat(BigClockFullscreenActivity.KEY_THIRD_LETTER_SPACING, BigClockFullscreenActivity.KEY_THIRD_NATIVE_LETTER_SPACING, BigClockFullscreenActivity.KEY_THIRD_SMART_LETTER_SPACING)
            migrateString(BigClockFullscreenActivity.KEY_FIRST_FONT_FAMILY, BigClockFullscreenActivity.KEY_FIRST_NATIVE_FONT_FAMILY, BigClockFullscreenActivity.KEY_FIRST_SMART_FONT_FAMILY, "sans-serif-condensed")
            migrateInt(BigClockFullscreenActivity.KEY_FIRST_FONT_WEIGHT, BigClockFullscreenActivity.KEY_FIRST_NATIVE_FONT_WEIGHT, BigClockFullscreenActivity.KEY_FIRST_SMART_FONT_WEIGHT, 700)
            migrateInt(BigClockFullscreenActivity.KEY_FIRST_WEIGHT_MODE, BigClockFullscreenActivity.KEY_FIRST_NATIVE_WEIGHT_MODE, BigClockFullscreenActivity.KEY_FIRST_SMART_WEIGHT_MODE, 1)
            migrateString(BigClockFullscreenActivity.KEY_SECOND_FONT_FAMILY, BigClockFullscreenActivity.KEY_SECOND_NATIVE_FONT_FAMILY, BigClockFullscreenActivity.KEY_SECOND_SMART_FONT_FAMILY, "sans-serif-condensed")
            migrateInt(BigClockFullscreenActivity.KEY_SECOND_FONT_WEIGHT, BigClockFullscreenActivity.KEY_SECOND_NATIVE_FONT_WEIGHT, BigClockFullscreenActivity.KEY_SECOND_SMART_FONT_WEIGHT, 700)
            migrateInt(BigClockFullscreenActivity.KEY_SECOND_WEIGHT_MODE, BigClockFullscreenActivity.KEY_SECOND_NATIVE_WEIGHT_MODE, BigClockFullscreenActivity.KEY_SECOND_SMART_WEIGHT_MODE, 1)
            migrateString(BigClockFullscreenActivity.KEY_THIRD_FONT_FAMILY, BigClockFullscreenActivity.KEY_THIRD_NATIVE_FONT_FAMILY, BigClockFullscreenActivity.KEY_THIRD_SMART_FONT_FAMILY, "sans-serif-condensed")
            migrateInt(BigClockFullscreenActivity.KEY_THIRD_FONT_WEIGHT, BigClockFullscreenActivity.KEY_THIRD_NATIVE_FONT_WEIGHT, BigClockFullscreenActivity.KEY_THIRD_SMART_FONT_WEIGHT, 400)
            migrateInt(BigClockFullscreenActivity.KEY_THIRD_WEIGHT_MODE, BigClockFullscreenActivity.KEY_THIRD_NATIVE_WEIGHT_MODE, BigClockFullscreenActivity.KEY_THIRD_SMART_WEIGHT_MODE, 1)
            // 115.89 correction: horizontal glyph scale belongs to Smart mode.
            // Earlier builds of this branch temporarily moved it to Native mode;
            // move any such saved value back without losing the user's adjustment.
            fun restoreSmartWidthScale(prefix: String, nativeKey: String) {
                val smartKey = "fullscreen_${prefix}_smart_digit_width_scale"
                if (!state.contains(smartKey) && state.contains(nativeKey)) {
                    edit.putInt(smartKey, state.getInt(nativeKey, 118).coerceIn(50, 500))
                }
                edit.remove(nativeKey)
            }
            restoreSmartWidthScale("first", "fullscreen_first_native_horizontal_scale")
            restoreSmartWidthScale("second", "fullscreen_second_native_horizontal_scale")
            restoreSmartWidthScale("third", "fullscreen_third_native_horizontal_scale")
            edit.apply()
        }
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val surface = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val controlSurface = if (dark) Color.rgb(48, 52, 60) else Color.rgb(235, 238, 242)
        val controlStroke = if (dark) Color.rgb(91, 98, 110) else Color.rgb(190, 197, 205)
        fun styleProfileButton(button: Button) {
            button.setTextColor(primary)
            button.backgroundTintList = null
            button.background = GradientDrawable().apply {
                setColor(controlSurface)
                cornerRadius = dp(7).toFloat()
                setStroke(dp(1), controlStroke)
            }
            button.minHeight = dp(42)
            button.setPadding(dp(8), 0, dp(8), 0)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(12))
            setBackgroundColor(surface)
        }
        // Fullscreen appearance profiles are stored separately from live settings.
        // Restoring defaults only clears live fullscreen keys; saved profiles remain untouched.
        val profileStore = getSharedPreferences("big_clock_fullscreen_profiles", MODE_PRIVATE)
        fun profileNames(): MutableSet<String> =
            profileStore.getStringSet("names", emptySet())?.toMutableSet() ?: mutableSetOf()
        fun captureProfile(): String {
            val snapshot = JSONObject()
            state.all.filterKeys { it.startsWith("fullscreen_") }.forEach { (key, value) ->
                val entry = JSONObject()
                when (value) {
                    is Boolean -> { entry.put("type", "b"); entry.put("value", value) }
                    is Int -> { entry.put("type", "i"); entry.put("value", value) }
                    is Long -> { entry.put("type", "l"); entry.put("value", value) }
                    is Float -> { entry.put("type", "f"); entry.put("value", value.toDouble()) }
                    is String -> { entry.put("type", "s"); entry.put("value", value) }
                    is Set<*> -> {
                        entry.put("type", "ss")
                        val array = JSONArray()
                        value.filterIsInstance<String>().forEach { array.put(it) }
                        entry.put("value", array)
                    }
                }
                if (entry.has("type")) snapshot.put(key, entry)
            }
            return snapshot.toString()
        }
        fun saveProfile(name: String) {
            val names = profileNames()
            names.add(name)
            profileStore.edit().putStringSet("names", names)
                .putString("profile:$name", captureProfile()).apply()
        }
        fun restoreSnapshot(raw: String) {
            val snapshot = JSONObject(raw)
            val edit = state.edit()
            state.all.keys.filter { it.startsWith("fullscreen_") }.forEach { edit.remove(it) }
            val keys = snapshot.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = snapshot.getJSONObject(key)
                when (entry.getString("type")) {
                    "b" -> edit.putBoolean(key, entry.getBoolean("value"))
                    "i" -> edit.putInt(key, entry.getInt("value"))
                    "l" -> edit.putLong(key, entry.getLong("value"))
                    "f" -> edit.putFloat(key, entry.getDouble("value").toFloat())
                    "s" -> edit.putString(key, entry.getString("value"))
                    "ss" -> {
                        val array = entry.getJSONArray("value")
                        val values = mutableSetOf<String>()
                        for (i in 0 until array.length()) values.add(array.getString(i))
                        edit.putStringSet(key, values)
                    }
                }
            }
            edit.apply()
            recreate()
        }
        fun applyProfile(name: String) {
            val raw = profileStore.getString("profile:$name", null) ?: return
            restoreSnapshot(raw)
        }
        fun askProfileName(title: String, initial: String = "", onDone: (String) -> Unit) {
            val input = EditText(this).apply {
                setSingleLine(true)
                setText(initial)
                hint = "输入方案名称"
                setTextColor(primary)
                setHintTextColor(secondary)
                backgroundTintList = ColorStateList.valueOf(if (dark) Color.LTGRAY else Color.DKGRAY)
                setPadding(dp(18), dp(10), dp(18), dp(10))
            }
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存") { _, _ ->
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) onDone(name)
                    else android.widget.Toast.makeText(this, "方案名称不能为空", android.widget.Toast.LENGTH_SHORT).show()
                }.show()
        }
        fun openProfileActions(name: String) {
            val actions = arrayOf("应用此方案", "覆盖保存当前设置", "重命名", "删除方案")
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle(name).setItems(actions) { _, which ->
                when (which) {
                    0 -> applyProfile(name)
                    1 -> {
                        saveProfile(name)
                        android.widget.Toast.makeText(this, "已保存：$name", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    2 -> askProfileName("重命名方案", name) { newName ->
                        val names = profileNames()
                        if (newName != name && names.contains(newName)) {
                            android.widget.Toast.makeText(this, "该名称已存在", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            val raw = profileStore.getString("profile:$name", null)
                            names.remove(name); names.add(newName)
                            val edit = profileStore.edit().putStringSet("names", names)
                                .remove("profile:$name")
                            if (raw != null) edit.putString("profile:$newName", raw)
                            edit.apply()
                        }
                    }
                    3 -> androidx.appcompat.app.AlertDialog.Builder(this)
                        .setMessage("确定删除方案“$name”吗？删除后无法恢复。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ ->
                            val names = profileNames()
                            names.remove(name)
                            profileStore.edit().putStringSet("names", names).remove("profile:$name").apply()
                        }.show()
                }
            }.show()
        }
        val profileBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        profileBar.addView(Button(this).apply {
            styleProfileButton(this)
            text = "设置方案管理"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val names = profileNames().sorted()
                if (names.isEmpty()) {
                    androidx.appcompat.app.AlertDialog.Builder(this@BigClockFullscreenSettingsActivity)
                        .setMessage("还没有保存的方案。可以点击“另存为新方案”保存当前设置。")
                        .setPositiveButton("知道了", null).show()
                } else {
                    androidx.appcompat.app.AlertDialog.Builder(this@BigClockFullscreenSettingsActivity)
                        .setTitle("选择一个方案进行管理")
                        .setItems(names.toTypedArray()) { _, which -> openProfileActions(names[which]) }
                        .setNegativeButton("取消", null).show()
                }
            }
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        profileBar.addView(Button(this).apply {
            styleProfileButton(this)
            text = "另存为新方案"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                askProfileName("保存当前设置为新方案") { name ->
                    val names = profileNames()
                    if (names.contains(name)) {
                        android.widget.Toast.makeText(this@BigClockFullscreenSettingsActivity, "该名称已存在，请换一个名称", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        saveProfile(name)
                        android.widget.Toast.makeText(this@BigClockFullscreenSettingsActivity, "已保存方案：$name", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(profileBar, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        root.addView(TextView(this).apply {
            text = "全屏数字显示"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(3), 0, dp(3))
        })
        root.addView(TextView(this).apply {
            text = "三行分别设置显示内容、字号、纵向比例、颜色等。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(6))
        })



        var sectionContainer: LinearLayout = root
        val sectionBorders = mutableMapOf<String, GradientDrawable>()
        fun setControlEnabled(view: android.view.View, enabled: Boolean) {
            fun setEnabledTree(node: android.view.View) {
                node.isEnabled = enabled
                if (node is android.view.ViewGroup) {
                    for (i in 0 until node.childCount) setEnabledTree(node.getChildAt(i))
                }
            }
            setEnabledTree(view)
            // Apply dimming once at the tracked control root; child alpha is inherited.
            view.alpha = if (enabled) 1f else 0.38f
        }
        fun beginSection(title: String, description: String, colorKey: String, defaultColor: Int = 0xFFBDBDBD.toInt()) {
            val borderDrawable = GradientDrawable().apply {
                setColor(if (dark) 0xFF23262C.toInt() else Color.WHITE)
                cornerRadius = dp(9).toFloat()
                setStroke(dp(2), this@BigClockFullscreenSettingsActivity.state.getInt(colorKey, defaultColor))
            }
            sectionBorders[colorKey] = borderDrawable
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = borderDrawable
            }
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
            }
            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            heading.addView(TextView(this).apply {
                text = title
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, 0, 0, 0)
            })
            heading.addView(TextView(this).apply {
                text = description
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, 0, 0, 0)
            })
            val indicator = TextView(this).apply {
                text = "＋"
                textSize = 12f
                setTextColor(primary)
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(2), 0)
            }
            header.addView(heading)
            header.addView(indicator, LinearLayout.LayoutParams(-2, dp(32)))
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = android.view.View.GONE
                setPadding(0, dp(2), 0, 0)
            }
            header.setOnClickListener {
                val expanded = content.visibility != android.view.View.VISIBLE
                content.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                indicator.text = if (expanded) "－" else "＋"
            }
            card.addView(header)
            card.addView(content)
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            sectionContainer = content
        }

        fun addInlineHeading(title: String, value: TextView? = null): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, 0)
            }
            row.addView(TextView(this).apply {
                text = title
                textSize = 12f
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, dp(28), 1f))
            if (value != null) row.addView(value)
            sectionContainer.addView(row)
            return row
        }

        val fontSeekBars = mutableMapOf<String, SeekBar>()
        fun addDropdownGroupTitle(title: String) {
            sectionContainer.addView(android.view.View(this).apply {
                setBackgroundColor(controlStroke)
            }, LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(5)
                bottomMargin = dp(3)
            })
            sectionContainer.addView(TextView(this).apply {
                text = title
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(secondary)
                setPadding(0, dp(2), 0, dp(2))
            })
        }


        val fontLabels = mutableMapOf<String, TextView>()
        fun addFontControl(title: String, sizeKey: String, otherSizeKey: String, minSp: Int = 40, maxSp: Int = 800, defaultSp: Int = 220) {
            val sizeLabel = TextView(this).apply {
                textSize = 12f
                setTextColor(secondary)
            }
            addInlineHeading(title, sizeLabel)
            val seek = SeekBar(this).apply {
                max = maxSp - minSp
                progress = (state.getInt(sizeKey, defaultSp).coerceIn(minSp, maxSp) - minSp)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val sp = progress + minSp
                        val edit = state.edit().putInt(sizeKey, sp)
                        if (state.getBoolean(BigClockFullscreenActivity.KEY_SYNC_SIZE, false)) {
                            edit.putInt(otherSizeKey, sp)
                            fontLabels[otherSizeKey]?.text = "字体大小：${sp} sp"
                            fontSeekBars[otherSizeKey]?.let { otherSeek ->
                                if (otherSeek.progress != progress) otherSeek.progress = progress
                            }
                        }
                        edit.apply()
                        sizeLabel.text = "字体大小：${sp} sp"
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            fontSeekBars[sizeKey] = seek
            fontLabels[sizeKey] = sizeLabel
            sizeLabel.text = "${seek.progress + minSp} sp"
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }

        fun addVerticalScaleControl(title: String, scaleKey: String) {
            val valueLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            addInlineHeading(title, valueLabel)
            val seek = SeekBar(this).apply {
                max = 450
                progress = state.getInt(scaleKey, 118).coerceIn(50, 500) - 50
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val percent = progress + 50
                        valueLabel.text = "纵向比例：${percent}%（100%为原始高度）"
                        state.edit().putInt(scaleKey, percent).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            valueLabel.text = "纵向比例：${seek.progress + 50}%（100%为原始高度）"
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }

        fun addVerticalControl(title: String, offsetKey: String) {
            val valueLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            addInlineHeading(title, valueLabel)
            val seek = SeekBar(this).apply {
                max = 400
                progress = state.getInt(offsetKey, 0).coerceIn(-200, 200) + 200
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val offset = progress - 200
                        valueLabel.text = "垂直位置：${offset} dp（负数上移，正数下移）"
                        state.edit().putInt(offsetKey, offset).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            valueLabel.text = "${seek.progress - 200} dp"
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }

        // 115.78: Keep Spinner values and popup options at the same 12sp size
        // as every other label in this settings screen.
        fun uniformSpinnerAdapter(items: List<String>): ArrayAdapter<String> =
            object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
                private fun styled(position: Int): TextView = TextView(this@BigClockFullscreenSettingsActivity).apply {
                    text = getItem(position).orEmpty()
                    textSize = 12f
                    setTextColor(primary)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    minHeight = dp(32)
                }
                override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                    styled(position)
                override fun getDropDownView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                    styled(position)
            }

        fun addSegmentControl(title: String, segmentKey: String, defaultSegment: Int) {
            val choices = listOf("时", "分", "秒")
            val spinner = Spinner(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 0)
                adapter = uniformSpinnerAdapter(choices)
                setSelection(state.getInt(segmentKey, defaultSegment).coerceIn(0, 2))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(segmentKey, position).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = title
                textSize = 12f
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            row.addView(spinner, LinearLayout.LayoutParams(dp(116), dp(32)))
            sectionContainer.addView(row)
        }

        fun addBoundsDebugControl(title: String, boundsKey: String) {
            sectionContainer.addView(CheckBox(this).apply {
                text = title
                textSize = 12f
                setTextColor(primary)
                minHeight = dp(30)
                minimumHeight = dp(30)
                setPadding(0, 0, 0, 0)
                isChecked = state.getBoolean(boundsKey, false)
                setOnCheckedChangeListener { _, checked -> state.edit().putBoolean(boundsKey, checked).apply() }
            })
        }

        fun addColorControl(title: String, colorKey: String, defaultColor: Int = 0xFFBDBDBD.toInt()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(6), 0)
                background = GradientDrawable().apply {
                    setColor(if (dark) 0xFF303238.toInt() else Color.WHITE)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), if (dark) 0xFF50545C.toInt() else 0xFFD8DADF.toInt())
                }
            }
            val name = TextView(this).apply {
                text = title
                textSize = 12f
                setTextColor(primary)
            }
            val code = TextView(this).apply {
                textSize = 12f
                setTextColor(secondary)
                gravity = Gravity.CENTER_VERTICAL
            }
            val swatch = android.view.View(this)
            fun update(color: Int) {
                code.text = String.format("#%06X", 0xFFFFFF and color)
                swatch.background = GradientDrawable().apply {
                    setColor(color)
                    cornerRadius = dp(5).toFloat()
                    setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                }
                // The section frame follows the corresponding digit color.
                sectionBorders[colorKey]?.setStroke(dp(2), color)
            }
            update(state.getInt(colorKey, defaultColor))
            row.addView(name, LinearLayout.LayoutParams(0, dp(28), 1f))
            row.addView(code, LinearLayout.LayoutParams(-2, dp(28)).apply { marginEnd = dp(6) })
            row.addView(swatch, LinearLayout.LayoutParams(dp(20), dp(20)))
            row.setOnClickListener {
                val tag = "fullscreen_color_$colorKey"
                if (supportFragmentManager.isStateSaved) return@setOnClickListener
                if (supportFragmentManager.fragments.any { it is ColorPickerDialog && it.dialog?.isShowing == true }) return@setOnClickListener
                if (supportFragmentManager.findFragmentByTag(tag) != null) return@setOnClickListener
                ColorPickerDialog().apply {
                    setInitialColor(state.getInt(colorKey, defaultColor))
                    setDialogTitle("$title 颜色")
                    setListener { picked ->
                        state.edit().putInt(colorKey, picked.argb).apply()
                        update(picked.argb)
                    }
                }.showNow(supportFragmentManager, tag)
            }
            sectionContainer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }

        fun addOutlineControls(title: String, enabledKey: String, colorKey: String, widthKey: String) {
            sectionContainer.addView(CheckBox(this).apply {
                text = title
                textSize = 12f
                setTextColor(primary)
                minHeight = dp(30)
                minimumHeight = dp(30)
                setPadding(0, 0, 0, 0)
                isChecked = state.getBoolean(enabledKey, false)
                setOnCheckedChangeListener { _, checked ->
                    state.edit().putBoolean(enabledKey, checked).apply()
                }
            })
            addColorControl("描边颜色", colorKey, Color.WHITE)
            val label = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val seek = SeekBar(this).apply {
                max = 20
                progress = state.getInt(widthKey, 2).coerceIn(0, 20)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        label.text = "描边粗细：${progress} dp（0 为关闭）"
                        state.edit().putInt(widthKey, progress).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            label.text = "描边粗细：${seek.progress} dp（0 为关闭）"
            sectionContainer.addView(label)
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }

        fun addOpacityControl(title: String, opacityKey: String) {
            val valueLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val seek = SeekBar(this).apply {
                max = 100
                progress = state.getInt(opacityKey, 100).coerceIn(0, 100)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        valueLabel.text = "文字透明度：${progress}%"
                        state.edit().putInt(opacityKey, progress).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            valueLabel.text = "${seek.progress}%"
            addInlineHeading(title, valueLabel)
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }

        val fontFamilies = listOf("系统默认", "无衬线", "无衬线紧凑", "无衬线细体", "无衬线中等", "无衬线粗黑", "衬线", "等宽")
        val fontFamilyValues = listOf("sans-serif", "sans-serif", "sans-serif-condensed", "sans-serif-light", "sans-serif-medium", "sans-serif-black", "serif", "monospace")
        fun addFontFamilyControl(title: String, familyKey: String) {
            val spinner = Spinner(this).apply {
                adapter = uniformSpinnerAdapter(fontFamilies)
                val saved = state.getString(familyKey, "sans-serif") ?: "sans-serif"
                setSelection(fontFamilyValues.indexOf(saved).coerceAtLeast(0))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putString(familyKey, fontFamilyValues[position]).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = title
                textSize = 12f
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            row.addView(spinner, LinearLayout.LayoutParams(dp(116), dp(32)))
            sectionContainer.addView(row)
        }

        fun addFontWeightModeControl(title: String, modeKey: String, weightKey: String) {
            val choices = listOf("原生字重", "统一字重")
            val label = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val seek = SeekBar(this).apply {
                max = 8
                progress = ((state.getInt(weightKey, 700).coerceIn(100, 900) / 100) - 1)
            }
            fun updateWeightUi(mode: Int) {
                val unified = mode == 1
                label.visibility = if (unified) android.view.View.VISIBLE else android.view.View.GONE
                seek.visibility = if (unified) android.view.View.VISIBLE else android.view.View.GONE
                label.text = "统一字重：${(seek.progress + 1) * 100}"
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val weight = (progress + 1) * 100
                    label.text = "统一字重：${weight}"
                    state.edit().putInt(weightKey, weight).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
            val spinner = Spinner(this).apply {
                adapter = uniformSpinnerAdapter(choices)
                setSelection(state.getInt(modeKey, 1).coerceIn(0, 1))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(modeKey, position).apply()
                        updateWeightUi(position)
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = title
                textSize = 12f
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            row.addView(spinner, LinearLayout.LayoutParams(dp(116), dp(32)))
            sectionContainer.addView(row)
            sectionContainer.addView(label)
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
            updateWeightUi(state.getInt(modeKey, 1).coerceIn(0, 1))
        }

        fun addLetterSpacingControl(title: String, spacingKey: String, valueTitle: String = "数字间距") {
            val label = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val seek = SeekBar(this).apply {
                max = 100
                progress = ((state.getFloat(spacingKey, 0f).coerceIn(-0.5f, 0.5f) * 100f).toInt() + 50)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val spacing = (progress - 50) / 100f
                        label.text = String.format(java.util.Locale.getDefault(), valueTitle + "：%+.2f em", spacing)
                        state.edit().putFloat(spacingKey, spacing).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            label.text = String.format(java.util.Locale.getDefault(), valueTitle + "：%+.2f em", (seek.progress - 50) / 100f)
            addInlineHeading(title, label)
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }

        fun addNativeDisplayModeControl(title: String, modeKey: String) {
            if (state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)) return
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = title; textSize = 12f; setTextColor(primary)
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            row.addView(Spinner(this).apply {
                adapter = uniformSpinnerAdapter(listOf("原始尺寸", "拉伸铺满", "完全适应", "居中剪裁"))
                setSelection(state.getInt(modeKey, 0).coerceIn(0, 3))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(modeKey, position).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }, LinearLayout.LayoutParams(dp(124), dp(32)))
            sectionContainer.addView(row)
        }

        fun addSmartAdaptControls(
            rowPrefix: String,
            sizeKey: String,
            otherSizeKey: String,
            familyKey: String,
            weightModeKey: String,
            weightKey: String,
            letterSpacingKey: String,
            minSp: Int = 40,
            maxSp: Int = 800,
            defaultSp: Int = 220
        ) {
            if (!state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)) return
            // Six sliders in the same order as the shortcut clock, followed by font choice.
            addFontControl("字体大小", sizeKey, otherSizeKey, minSp, maxSp, defaultSp)

            val widthKey = "fullscreen_" + rowPrefix + "_smart_digit_width_scale"
            val widthLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            addInlineHeading("横向比例", widthLabel)
            val widthSeek = SeekBar(this).apply {
                max = 450
                progress = state.getInt(widthKey, 118).coerceIn(50, 500) - 50
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val percent = progress + 50
                        widthLabel.text = "横向比例：${percent}%"
                        state.edit().putInt(widthKey, percent).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            widthLabel.text = "横向比例：${widthSeek.progress + 50}%"
            sectionContainer.addView(widthSeek, LinearLayout.LayoutParams(-1, dp(24)))

            val legacyVerticalKey = "fullscreen_" + rowPrefix + "_smart_vertical_spacing_percent"
            val upperKey = "fullscreen_" + rowPrefix + "_smart_vertical_spacing_top_percent"
            val lowerKey = "fullscreen_" + rowPrefix + "_smart_vertical_spacing_bottom_percent"
            val upperSyncKey = upperKey + "_sync"
            val lowerSyncKey = lowerKey + "_sync"
            val legacyValue = state.getInt(legacyVerticalKey, 0).coerceIn(-30, 30)
            if (!state.contains(upperKey) || !state.contains(lowerKey) || !state.contains(upperSyncKey) || !state.contains(lowerSyncKey)) {
                state.edit().apply {
                    if (!state.contains(upperKey)) putInt(upperKey, legacyValue)
                    if (!state.contains(lowerKey)) putInt(lowerKey, legacyValue)
                    if (!state.contains(upperSyncKey)) putBoolean(upperSyncKey, true)
                    if (!state.contains(lowerSyncKey)) putBoolean(lowerSyncKey, true)
                }.apply()
            }
            val upperSeek = SeekBar(this).apply { max = 60; progress = state.getInt(upperKey, legacyValue) + 30 }
            val lowerSeek = SeekBar(this).apply { max = 60; progress = state.getInt(lowerKey, legacyValue) + 30 }
            val upperLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val lowerLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val upperSync = CheckBox(this).apply { text = "同步"; textSize = 11f; isChecked = state.getBoolean(upperSyncKey, true) }
            val lowerSync = CheckBox(this).apply { text = "同步"; textSize = 11f; isChecked = state.getBoolean(lowerSyncKey, true) }
            fun addPaddingLine(label: String, seek: SeekBar, value: TextView, sync: CheckBox) {
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                line.addView(TextView(this).apply { text = label; textSize = 12f; setTextColor(secondary) }, LinearLayout.LayoutParams(dp(76), dp(24)))
                line.addView(seek, LinearLayout.LayoutParams(0, dp(24), 1f))
                line.addView(value, LinearLayout.LayoutParams(dp(42), dp(24)))
                line.addView(sync, LinearLayout.LayoutParams(dp(60), dp(28)))
                sectionContainer.addView(line)
            }
            fun refreshPaddingLabels() {
                upperLabel.text = "${upperSeek.progress - 30}%"
                lowerLabel.text = "${lowerSeek.progress - 30}%"
            }
            var syncingPadding = false
            upperSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        state.edit().putInt(upperKey, progress - 30).apply()
                        if (upperSync.isChecked && lowerSync.isChecked && !syncingPadding) {
                            syncingPadding = true
                            lowerSeek.progress = progress
                            state.edit().putInt(lowerKey, progress - 30).apply()
                            syncingPadding = false
                        }
                    }
                    refreshPaddingLabels()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
            lowerSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        state.edit().putInt(lowerKey, progress - 30).apply()
                        if (upperSync.isChecked && lowerSync.isChecked && !syncingPadding) {
                            syncingPadding = true
                            upperSeek.progress = progress
                            state.edit().putInt(upperKey, progress - 30).apply()
                            syncingPadding = false
                        }
                    }
                    refreshPaddingLabels()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
            upperSync.setOnCheckedChangeListener { _, checked -> state.edit().putBoolean(upperSyncKey, checked).apply() }
            lowerSync.setOnCheckedChangeListener { _, checked -> state.edit().putBoolean(lowerSyncKey, checked).apply() }
            refreshPaddingLabels()
            addPaddingLine("上空间留白", upperSeek, upperLabel, upperSync)
            addPaddingLine("下空间留白", lowerSeek, lowerLabel, lowerSync)
            state.edit().putInt(upperKey, upperSeek.progress - 30).putInt(lowerKey, lowerSeek.progress - 30).apply()

            val verticalKey = "fullscreen_" + rowPrefix + "_smart_digit_vertical_padding_dp"
            val verticalLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            addInlineHeading("字符垂直留白", verticalLabel)
            val verticalSeek = SeekBar(this).apply {
                max = 24
                progress = state.getInt(verticalKey, 0).coerceIn(-12, 12) + 12
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val value = progress - 12
                        verticalLabel.text = String.format("字符垂直留白：%+d dp", value)
                        state.edit().putInt(verticalKey, value).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            verticalLabel.text = String.format("字符垂直留白：%+d dp", verticalSeek.progress - 12)
            sectionContainer.addView(verticalSeek, LinearLayout.LayoutParams(-1, dp(24)))

            val spacingKey = "fullscreen_" + rowPrefix + "_smart_digit_spacing_weight"
            val spacingLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            addInlineHeading("数字间距权重", spacingLabel)
            val spacingSeek = SeekBar(this).apply {
                max = 120
                progress = state.getInt(spacingKey, 100).coerceIn(-20, 100) + 20
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val value = progress - 20
                        spacingLabel.text = "数字间距权重：${value}%"
                        state.edit().putInt(spacingKey, value).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            spacingLabel.text = "数字间距权重：${spacingSeek.progress - 20}%"
            sectionContainer.addView(spacingSeek, LinearLayout.LayoutParams(-1, dp(24)))

            addLetterSpacingControl("字符间距", letterSpacingKey, "字符间距")
            addFontFamilyControl("字体选择", familyKey)
            addFontWeightModeControl("字体粗细", weightModeKey, weightKey)
        }

        // Global fullscreen options share the same collapsible card layout as the three digit rows.
        beginSection("全局设置", "全屏通用设置", "fullscreen_global_section_color")
        sectionContainer.addView(CheckBox(this).apply {
            text = "智能模式（关闭即原生模式）"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFF44336.toInt())
            minHeight = dp(38)
            minimumHeight = dp(38)
            setPadding(0, 0, 0, 0)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)
            setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, checked).apply()
                recreate()
            }
        })
        var refreshTimeOrderControls: (() -> Unit)? = null
        sectionContainer.addView(TextView(this).apply {
            text = "满屏范围"
            textSize = 12f
            setTextColor(primary)
            setPadding(0, dp(3), 0, dp(1))
        })
        sectionContainer.addView(Spinner(this).apply {
            // Keep the stored 0/1 meanings stable for existing users and profiles:
            // 1 = 超满屏, 0 = 满屏, 2 = 次满屏.
            adapter = uniformSpinnerAdapter(listOf("超满屏", "满屏", "次满屏"))
            val savedMode = state.getInt(BigClockFullscreenActivity.KEY_FULLSCREEN_SCALE_MODE, 0).coerceIn(0, 2)
            setSelection(when (savedMode) { 1 -> 0; 0 -> 1; else -> 2 })
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    val storedMode = when (position) { 0 -> 1; 1 -> 0; else -> 2 }
                    state.edit().putInt(BigClockFullscreenActivity.KEY_FULLSCREEN_SCALE_MODE, storedMode).apply()
                    refreshTimeOrderControls?.invoke()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            }
        }, LinearLayout.LayoutParams(-1, dp(34)))
        if (state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)) {
            val strategyLabel = TextView(this).apply {
                textSize = 12f
                setTextColor(secondary)
                text = "智能适配策略"
            }
            sectionContainer.addView(strategyLabel)
            sectionContainer.addView(Spinner(this).apply {
                adapter = uniformSpinnerAdapter(listOf("自动判断（推荐）", "始终静态精调", "始终动态锁定"))
                setSelection(state.getInt(BigClockFullscreenActivity.KEY_SMART_ADAPT_STRATEGY, 0).coerceIn(0, 2))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(BigClockFullscreenActivity.KEY_SMART_ADAPT_STRATEGY, position).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }, LinearLayout.LayoutParams(-1, dp(32)))
        }
        sectionContainer.addView(CheckBox(this).apply {
            text = "第一行、第二行字号同步"
            textSize = 12f
            setTextColor(primary)
            minHeight = dp(30)
            minimumHeight = dp(30)
            setPadding(0, 0, 0, 0)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_SYNC_SIZE, false)
            setOnCheckedChangeListener { _, checked ->
                val smart = state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)
                val firstKey = if (smart) BigClockFullscreenActivity.KEY_FIRST_SMART_SIZE else BigClockFullscreenActivity.KEY_FIRST_NATIVE_SIZE
                val secondKey = if (smart) BigClockFullscreenActivity.KEY_SECOND_SMART_SIZE else BigClockFullscreenActivity.KEY_SECOND_NATIVE_SIZE
                val edit = state.edit().putBoolean(BigClockFullscreenActivity.KEY_SYNC_SIZE, checked)
                if (checked) edit.putInt(secondKey, state.getInt(firstKey, 220))
                edit.apply()
                recreate()
            }
        })
        sectionContainer.addView(TextView(this).apply {
            text = "点击区域动作（单击）"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(4), 0, dp(2))
        })
        fun legacyPauseAction(rowKey: String, defaultPause: Boolean): Int {
            val enabled = if (state.contains(rowKey)) state.getBoolean(rowKey, defaultPause)
                else state.getBoolean(BigClockFullscreenActivity.KEY_TAP_TO_TOGGLE, defaultPause)
            return if (enabled) BigClockFullscreenActivity.ACTION_PAUSE else BigClockFullscreenActivity.ACTION_NONE
        }
        val actionOptions = listOf("无", "暂停", "满屏")
        val touchActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun addTouchActionSelector(label: String, key: String, fallback: Int) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(1), 0, dp(1), 0)
            }
            cell.addView(TextView(this).apply {
                text = label
                textSize = 10f
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(secondary)
            }, LinearLayout.LayoutParams(-1, dp(17)))
            val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, actionOptions) {
                private fun styled(position: Int) = TextView(this@BigClockFullscreenSettingsActivity).apply {
                    text = getItem(position).orEmpty()
                    textSize = 11f
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                    setTextColor(primary)
                    setPadding(0, dp(2), 0, dp(2))
                    minHeight = dp(28)
                }
                override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                    styled(position)
                override fun getDropDownView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                    styled(position)
            }
            val spinner = Spinner(this).apply {
                this.adapter = adapter
                setSelection(state.getInt(key, fallback).coerceIn(0, 2))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        state.edit().putInt(key, position).apply()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                }
            }
            cell.addView(spinner, LinearLayout.LayoutParams(-1, dp(30)))
            touchActions.addView(cell, LinearLayout.LayoutParams(0, dp(47), 1f))
        }
        val firstRowFallback = legacyPauseAction(BigClockFullscreenActivity.KEY_TAP_FIRST_ROW, true)
        val secondRowFallback = legacyPauseAction(BigClockFullscreenActivity.KEY_TAP_SECOND_ROW, true)
        val thirdRowFallback = legacyPauseAction(BigClockFullscreenActivity.KEY_TAP_THIRD_ROW, false)
        val secondUpperFallback = state.getInt(BigClockFullscreenActivity.KEY_TOUCH_SECOND_ACTION, secondRowFallback)
        addTouchActionSelector("一上", BigClockFullscreenActivity.KEY_TOUCH_FIRST_UPPER_ACTION, firstRowFallback)
        addTouchActionSelector("一下", BigClockFullscreenActivity.KEY_TOUCH_FIRST_LOWER_ACTION, firstRowFallback)
        addTouchActionSelector("二上", BigClockFullscreenActivity.KEY_TOUCH_SECOND_ACTION, secondRowFallback)
        addTouchActionSelector("二下", BigClockFullscreenActivity.KEY_TOUCH_SECOND_LOWER_ACTION, secondUpperFallback)
        addTouchActionSelector("三", BigClockFullscreenActivity.KEY_TOUCH_THIRD_ACTION, thirdRowFallback)
        sectionContainer.addView(touchActions, LinearLayout.LayoutParams(-1, dp(48)))
        sectionContainer.addView(CheckBox(this).apply {
            text = "暂停标记总开关"
            textSize = 12f
            setTextColor(primary)
            minHeight = dp(28); minimumHeight = dp(28); setPadding(0, 0, 0, 0)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_PAUSE_MARKERS_ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean(BigClockFullscreenActivity.KEY_PAUSE_MARKERS_ENABLED, checked).apply()
            }
        })
        val pauseSymbolHistoryKey = "fullscreen_pause_symbol_history"
        fun readPauseSymbolHistory(): MutableList<String> {
            val raw = state.getString(pauseSymbolHistoryKey, null) ?: return mutableListOf()
            return try {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }.distinct().toMutableList()
            } catch (_: Exception) { mutableListOf() }
        }
        val pinnedPauseSymbols = setOf("▲", "▼")
        fun savePauseSymbolHistory(items: List<String>) {
            val array = JSONArray()
            items.asSequence().filter { it.isNotBlank() && it !in pinnedPauseSymbols }.distinct().take(16).forEach { array.put(it) }
            state.edit().putString(pauseSymbolHistoryKey, array.toString()).apply()
        }
        fun markerEditor(title: String, visibleKey: String, symbolKey: String, sizeKey: String, colorKey: String, alphaKey: String, offsetKey: String, defaultSymbol: String, defaultOffset: Int) {
            val symbol = EditText(this).apply { setSingleLine(true); setText(state.getString(symbolKey, defaultSymbol)); hint = "图案或表情符号"; textSize = 14f; setTextColor(primary) }
            val historyItems = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            fun renderSymbolHistory() {
                historyItems.removeAllViews()
                // Both defaults are permanently available; the current row's own
                // default is first. They are not stored in or removable from history.
                val orderedItems = listOf(defaultSymbol, if (defaultSymbol == "▲") "▼" else "▲") +
                    readPauseSymbolHistory().filterNot { it in pinnedPauseSymbols }
                orderedItems.distinct().forEach { item ->
                    val pinned = item in pinnedPauseSymbols
                    val chip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(5), 0, dp(if (pinned) 5 else 3), 0); background = GradientDrawable().apply { setColor(controlSurface); cornerRadius = dp(5).toFloat(); setStroke(dp(1), controlStroke) } }
                    chip.addView(TextView(this).apply { text = item; textSize = 16f; setTextColor(primary); gravity = Gravity.CENTER; setPadding(dp(3), 0, dp(3), 0); setOnClickListener { symbol.setText(item); symbol.setSelection(symbol.text.length) } }, LinearLayout.LayoutParams(-2, dp(30)))
                    if (!pinned) {
                        chip.addView(TextView(this).apply { text = "×"; textSize = 13f; setTextColor(secondary); gravity = Gravity.CENTER; setPadding(dp(4), 0, dp(3), 0); setOnClickListener { savePauseSymbolHistory(readPauseSymbolHistory().filterNot { it == item }); renderSymbolHistory() } }, LinearLayout.LayoutParams(dp(22), dp(30)))
                    }
                    historyItems.addView(chip, LinearLayout.LayoutParams(-2, dp(30)).apply { marginEnd = dp(4) })
                }
            }
            renderSymbolHistory()
            val size = SeekBar(this).apply { max = 152; progress = state.getInt(sizeKey, 40).coerceIn(8, 160) - 8 }
            val alpha = SeekBar(this).apply { max = 100; progress = state.getInt(alphaKey, 100).coerceIn(0, 100) }
            val offset = SeekBar(this).apply { max = 200; progress = state.getInt(offsetKey, defaultOffset).coerceIn(-100, 100) + 100 }
            val sizeText = TextView(this).apply { setTextColor(secondary); textSize = 11f }
            val alphaText = TextView(this).apply { setTextColor(secondary); textSize = 11f }
            val offsetText = TextView(this).apply { setTextColor(secondary); textSize = 11f }
            var picked = state.getInt(colorKey, 0xFFF59E0B.toInt())
            val color = Button(this).apply { text = String.format("#%06X", 0xFFFFFF and picked); textSize = 11f; isAllCaps = false; minHeight = dp(32); backgroundTintList = ColorStateList.valueOf(picked) }
            color.setOnClickListener {
                ColorPickerDialog().apply {
                    setInitialColor(picked); setDialogTitle(title + "颜色")
                    setListener { chosen -> picked = chosen.argb; color.text = String.format("#%06X", 0xFFFFFF and picked); color.backgroundTintList = ColorStateList.valueOf(picked) }
                }.showNow(supportFragmentManager, "pause_marker_" + title)
            }
            fun labels() { sizeText.text = "字号 ${size.progress + 8}sp"; alphaText.text = "透明度 ${alpha.progress}%"; offsetText.text = "位置 ${offset.progress - 100}dp" }
            val listener = object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = labels()
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            }
            size.setOnSeekBarChangeListener(listener); alpha.setOnSeekBarChangeListener(listener); offset.setOnSeekBarChangeListener(listener); labels()
            fun control(label: String, value: TextView, seek: SeekBar) = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(LinearLayout(this@BigClockFullscreenSettingsActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(TextView(this@BigClockFullscreenSettingsActivity).apply { text = label; textSize = 11f; setTextColor(primary) }, LinearLayout.LayoutParams(0, dp(20), 1f))
                    addView(value)
                })
                addView(seek, LinearLayout.LayoutParams(-1, dp(28)))
            }
            val editor = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0)
                addView(TextView(this@BigClockFullscreenSettingsActivity).apply { text = "图案"; textSize = 11f; setTextColor(secondary) })
                addView(symbol, LinearLayout.LayoutParams(-1, dp(36)))
                addView(TextView(this@BigClockFullscreenSettingsActivity).apply { text = "历史记录（上下标记共用，点符号选用，× 删除）"; textSize = 10f; setTextColor(secondary); setPadding(0, dp(3), 0, 0) })
                addView(android.widget.HorizontalScrollView(this@BigClockFullscreenSettingsActivity).apply { isHorizontalScrollBarEnabled = false; addView(historyItems) }, LinearLayout.LayoutParams(-1, dp(34)))
                addView(control("大小", sizeText, size)); addView(control("透明度", alphaText, alpha)); addView(control("上下位置", offsetText, offset))
                addView(LinearLayout(this@BigClockFullscreenSettingsActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(TextView(this@BigClockFullscreenSettingsActivity).apply { text = "颜色"; textSize = 11f; setTextColor(primary) }, LinearLayout.LayoutParams(0, dp(34), 1f))
                    addView(color, LinearLayout.LayoutParams(dp(112), dp(34)))
                })
            }
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle(title + "设置").setView(editor)
                .setNegativeButton("取消", null).setPositiveButton("保存") { _, _ ->
                    val chosenSymbol = symbol.text.toString().trim().ifEmpty { defaultSymbol }
                    val history = readPauseSymbolHistory()
                    savePauseSymbolHistory(listOf(chosenSymbol) + history.filterNot { it == chosenSymbol })
                    state.edit().putString(symbolKey, chosenSymbol)
                        .putInt(sizeKey, size.progress + 8).putInt(colorKey, picked)
                        .putInt(alphaKey, alpha.progress).putInt(offsetKey, offset.progress - 100).apply()
                }.show()
        }
        fun markerRow(title: String, visibleKey: String, symbolKey: String, sizeKey: String, colorKey: String, alphaKey: String, offsetKey: String, symbolDefault: String, offsetDefault: Int) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(CheckBox(this).apply {
                text = title; textSize = 12f; setTextColor(primary); minHeight = dp(30); minimumHeight = dp(30); setPadding(0, 0, 0, 0)
                isChecked = state.getBoolean(visibleKey, true)
                setOnCheckedChangeListener { _, checked -> state.edit().putBoolean(visibleKey, checked).apply() }
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            row.addView(Button(this).apply {
                text = state.getString(symbolKey, symbolDefault) + " 设置"; textSize = 11f; isAllCaps = false; minHeight = dp(30); setPadding(dp(5), 0, dp(5), 0)
                setOnClickListener { markerEditor(title, visibleKey, symbolKey, sizeKey, colorKey, alphaKey, offsetKey, symbolDefault, offsetDefault) }
            }, LinearLayout.LayoutParams(dp(108), dp(32)))
            sectionContainer.addView(row, LinearLayout.LayoutParams(-1, dp(33)))
        }
        markerRow("上标记", BigClockFullscreenActivity.KEY_PAUSE_TOP_VISIBLE, BigClockFullscreenActivity.KEY_PAUSE_TOP_SYMBOL, BigClockFullscreenActivity.KEY_PAUSE_TOP_SIZE, BigClockFullscreenActivity.KEY_PAUSE_TOP_COLOR, BigClockFullscreenActivity.KEY_PAUSE_TOP_OPACITY, BigClockFullscreenActivity.KEY_PAUSE_TOP_OFFSET, "▲", 0)
        markerRow("下标记", BigClockFullscreenActivity.KEY_PAUSE_BOTTOM_VISIBLE, BigClockFullscreenActivity.KEY_PAUSE_BOTTOM_SYMBOL, BigClockFullscreenActivity.KEY_PAUSE_BOTTOM_SIZE, BigClockFullscreenActivity.KEY_PAUSE_BOTTOM_COLOR, BigClockFullscreenActivity.KEY_PAUSE_BOTTOM_OPACITY, BigClockFullscreenActivity.KEY_PAUSE_BOTTOM_OFFSET, "▼", 0)
        sectionContainer.addView(CheckBox(this).apply {
            text = "暂停时数字变暗"; textSize = 12f; setTextColor(primary); minHeight = dp(28); minimumHeight = dp(28); setPadding(0, 0, 0, 0)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_DIM_DIGITS_WHEN_PAUSED, false)
            setOnCheckedChangeListener { _, checked -> state.edit().putBoolean(BigClockFullscreenActivity.KEY_DIM_DIGITS_WHEN_PAUSED, checked).apply() }
        })

        val horizontalPaddingLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
        val horizontalPaddingSeek = SeekBar(this).apply {
            max = 40
            progress = state.getInt(BigClockFullscreenActivity.KEY_SMART_HORIZONTAL_PADDING, 7).coerceIn(-20, 20) + 20
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = progress - 20
                    horizontalPaddingLabel.text = String.format("左右留白：%d dp", v)
                    state.edit().putInt(BigClockFullscreenActivity.KEY_SMART_HORIZONTAL_PADDING, v).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        horizontalPaddingLabel.text = String.format("左右留白：%d dp", horizontalPaddingSeek.progress - 20)
        if (state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)) {
            addInlineHeading("全局左右留白", horizontalPaddingLabel)
            sectionContainer.addView(horizontalPaddingSeek, LinearLayout.LayoutParams(-1, dp(24)))
        }
        // Unit watermarks are presentation overlays. Their settings share the
        // fullscreen_ prefix so saved appearance profiles capture them automatically.
        sectionContainer.addView(TextView(this).apply {
            text = "单位水印（H / M / S）"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(2), 0, 0)
        })
        sectionContainer.addView(CheckBox(this).apply {
            text = "显示右下角单位水印"
            textSize = 12f
            setTextColor(primary)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_ENABLED, checked).apply()
            }
        })
        val watermarkLanguageLabel = TextView(this).apply {
            text = "水印语言"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(2), 0, 0)
        }
        sectionContainer.addView(watermarkLanguageLabel)
        val watermarkLanguageSpinner = Spinner(this).apply {
            adapter = uniformSpinnerAdapter(listOf("英文（H / M / S）", "中文（时 / 分 / 秒）"))
            setSelection(
                if (state.getString(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_LANGUAGE, "en") == "zh") 1 else 0
            )
            setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    state.edit().putString(
                        BigClockFullscreenActivity.KEY_UNIT_WATERMARK_LANGUAGE,
                        if (position == 1) "zh" else "en"
                    ).apply()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            })
        }
        sectionContainer.addView(watermarkLanguageSpinner, LinearLayout.LayoutParams(-1, dp(32)))
        val watermarkOpacityLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
        addInlineHeading("水印透明度", watermarkOpacityLabel)
        val watermarkOpacitySeek = SeekBar(this).apply {
            max = 100
            progress = state.getInt(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_OPACITY, 28).coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    watermarkOpacityLabel.text = "透明度：${progress}%"
                    state.edit().putInt(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_OPACITY, progress).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        watermarkOpacityLabel.text = "透明度：${watermarkOpacitySeek.progress}%"
        sectionContainer.addView(watermarkOpacitySeek, LinearLayout.LayoutParams(-1, dp(24)))
        // Rows one and two share one watermark size because their frames are equal.
        // Row three has its own size because its frame is smaller.
        fun addWatermarkSizeControl(title: String, key: String) {
            val label = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            addInlineHeading(title, label)
            val seek = SeekBar(this).apply {
                max = 90
                progress = state.getInt(
                    key,
                    state.getInt(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_SIZE, 24)
                ).coerceIn(10, 100) - 10
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        label.text = "大小：${progress + 10} sp"
                        state.edit().putInt(key, progress + 10).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            label.text = "大小：${seek.progress + 10} sp"
            sectionContainer.addView(seek, LinearLayout.LayoutParams(-1, dp(24)))
        }
        addWatermarkSizeControl(
            "第一、二行水印大小（联动）",
            BigClockFullscreenActivity.KEY_UNIT_WATERMARK_SIZE_FIRST_SECOND
        )
        addWatermarkSizeControl(
            "第三行水印大小（独立）",
            BigClockFullscreenActivity.KEY_UNIT_WATERMARK_SIZE_THIRD
        )
        addColorControl("水印颜色", BigClockFullscreenActivity.KEY_UNIT_WATERMARK_COLOR, 0xFFBDBDBD.toInt())

        sectionContainer.addView(CheckBox(this).apply {
            text = "显示左上角组标题"
            textSize = 12f
            setTextColor(primary)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_GROUP_TITLE_ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean(BigClockFullscreenActivity.KEY_GROUP_TITLE_ENABLED, checked).apply()
            }
        })
        val groupTitleSizeLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
        addInlineHeading("组标题字体大小", groupTitleSizeLabel)
        val groupTitleSizeSeek = SeekBar(this).apply {
            max = 70
            progress = state.getInt(BigClockFullscreenActivity.KEY_GROUP_TITLE_SIZE, 24).coerceIn(10, 80) - 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val size = progress + 10
                    groupTitleSizeLabel.text = "字体大小：${size} sp"
                    state.edit().putInt(BigClockFullscreenActivity.KEY_GROUP_TITLE_SIZE, size).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        groupTitleSizeLabel.text = "字体大小：${groupTitleSizeSeek.progress + 10} sp"
        sectionContainer.addView(groupTitleSizeSeek, LinearLayout.LayoutParams(-1, dp(24)))
        val groupTitleOpacityLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
        addInlineHeading("组标题透明度", groupTitleOpacityLabel)
        val groupTitleOpacitySeek = SeekBar(this).apply {
            max = 100
            progress = state.getInt(BigClockFullscreenActivity.KEY_GROUP_TITLE_OPACITY, 100).coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    groupTitleOpacityLabel.text = "透明度：${progress}%"
                    state.edit().putInt(BigClockFullscreenActivity.KEY_GROUP_TITLE_OPACITY, progress).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        groupTitleOpacityLabel.text = "透明度：${groupTitleOpacitySeek.progress}%"
        sectionContainer.addView(groupTitleOpacitySeek, LinearLayout.LayoutParams(-1, dp(24)))
        addColorControl("组标题颜色", BigClockFullscreenActivity.KEY_GROUP_TITLE_COLOR, Color.WHITE)

        // The overrun plus is a watermark-layer glyph shared by 满屏 / 超满屏 / 次满屏.
        // Its color, size and opacity are one shared set of global settings.
        sectionContainer.addView(TextView(this).apply {
            text = "超时加号（水印层第二行左上角）"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(4), 0, 0)
        })
        sectionContainer.addView(CheckBox(this).apply {
            text = "显示超时加号"
            textSize = 12f
            setTextColor(primary)
            minHeight = dp(30)
            minimumHeight = dp(30)
            setPadding(0, 0, 0, 0)
            isChecked = state.getBoolean(BigClockFullscreenActivity.KEY_OVERRUN_PLUS_VISIBLE, true)
            setOnCheckedChangeListener { _, checked ->
                state.edit().putBoolean(BigClockFullscreenActivity.KEY_OVERRUN_PLUS_VISIBLE, checked).apply()
            }
        })
        val plusSizeLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
        addInlineHeading("加号大小", plusSizeLabel)
        val plusSizeSeek = SeekBar(this).apply {
            max = 152
            progress = state.getInt(BigClockFullscreenActivity.KEY_OVERRUN_PLUS_SIZE, 24).coerceIn(8, 160) - 8
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val size = progress + 8
                    plusSizeLabel.text = "大小：${size} sp"
                    state.edit().putInt(BigClockFullscreenActivity.KEY_OVERRUN_PLUS_SIZE, size).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        plusSizeLabel.text = "大小：${plusSizeSeek.progress + 8} sp"
        sectionContainer.addView(plusSizeSeek, LinearLayout.LayoutParams(-1, dp(24)))
        val plusOpacityLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
        addInlineHeading("加号透明度", plusOpacityLabel)
        val plusOpacitySeek = SeekBar(this).apply {
            max = 100
            progress = state.getInt(BigClockFullscreenActivity.KEY_OVERRUN_PLUS_OPACITY, 100).coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    plusOpacityLabel.text = "透明度：${progress}%"
                    state.edit().putInt(BigClockFullscreenActivity.KEY_OVERRUN_PLUS_OPACITY, progress).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        plusOpacityLabel.text = "透明度：${plusOpacitySeek.progress}%"
        sectionContainer.addView(plusOpacitySeek, LinearLayout.LayoutParams(-1, dp(24)))
        // Keep the color picker at the bottom of the overrun-plus controls, after its size slider.
        addColorControl("加号颜色", BigClockFullscreenActivity.KEY_OVERRUN_PLUS_COLOR, 0xFFBDBDBD.toInt())

        val smartMode = state.getBoolean(BigClockFullscreenActivity.KEY_SMART_ADAPT, true)
        beginSection("第一行设置", "独立控制第一行", BigClockFullscreenActivity.KEY_FIRST_COLOR)
        addDropdownGroupTitle("通用设置")
        addSegmentControl("显示内容", BigClockFullscreenActivity.KEY_FIRST_SEGMENT, 0)
        addBoundsDebugControl("显示第一行空间边框（白色）", BigClockFullscreenActivity.KEY_FIRST_BOUNDS_DEBUG)
        addColorControl("第一行字体颜色", BigClockFullscreenActivity.KEY_FIRST_COLOR)
        addOpacityControl("第一行文字透明度", BigClockFullscreenActivity.KEY_FIRST_OPACITY)
        addOutlineControls("启用第一行字体描边", BigClockFullscreenActivity.KEY_FIRST_OUTLINE_ENABLED, BigClockFullscreenActivity.KEY_FIRST_OUTLINE_COLOR, BigClockFullscreenActivity.KEY_FIRST_OUTLINE_WIDTH)
        addDropdownGroupTitle(if (smartMode) "智能层设置" else "原生层设置")
        if (smartMode) {
            addSmartAdaptControls("first", BigClockFullscreenActivity.KEY_FIRST_SMART_SIZE, BigClockFullscreenActivity.KEY_SECOND_SMART_SIZE, BigClockFullscreenActivity.KEY_FIRST_SMART_FONT_FAMILY, BigClockFullscreenActivity.KEY_FIRST_SMART_WEIGHT_MODE, BigClockFullscreenActivity.KEY_FIRST_SMART_FONT_WEIGHT, BigClockFullscreenActivity.KEY_FIRST_SMART_LETTER_SPACING)
        } else {
            addVerticalScaleControl("第一行纵向比例", BigClockFullscreenActivity.KEY_FIRST_NATIVE_VERTICAL_SCALE)
            addFontControl("第一行字体大小", BigClockFullscreenActivity.KEY_FIRST_NATIVE_SIZE, BigClockFullscreenActivity.KEY_SECOND_NATIVE_SIZE)
            addVerticalControl("第一行垂直位置", BigClockFullscreenActivity.KEY_FIRST_NATIVE_OFFSET)
            addFontFamilyControl("第一行字体", BigClockFullscreenActivity.KEY_FIRST_NATIVE_FONT_FAMILY)
            addFontWeightModeControl("第一行字体粗细", BigClockFullscreenActivity.KEY_FIRST_NATIVE_WEIGHT_MODE, BigClockFullscreenActivity.KEY_FIRST_NATIVE_FONT_WEIGHT)
            addLetterSpacingControl("第一行数字间距", BigClockFullscreenActivity.KEY_FIRST_NATIVE_LETTER_SPACING)
        }

        beginSection("第二行设置", "独立控制第二行，字号可与第一行同步", BigClockFullscreenActivity.KEY_SECOND_COLOR)
        addDropdownGroupTitle("通用设置")
        addSegmentControl("显示内容", BigClockFullscreenActivity.KEY_SECOND_SEGMENT, 1)
        addBoundsDebugControl("显示第二行空间边框（白色）", BigClockFullscreenActivity.KEY_SECOND_BOUNDS_DEBUG)
        addColorControl("第二行字体颜色", BigClockFullscreenActivity.KEY_SECOND_COLOR)
        addOpacityControl("第二行文字透明度", BigClockFullscreenActivity.KEY_SECOND_OPACITY)
        addOutlineControls("启用第二行字体描边", BigClockFullscreenActivity.KEY_SECOND_OUTLINE_ENABLED, BigClockFullscreenActivity.KEY_SECOND_OUTLINE_COLOR, BigClockFullscreenActivity.KEY_SECOND_OUTLINE_WIDTH)
        addDropdownGroupTitle(if (smartMode) "智能层设置" else "原生层设置")
        if (smartMode) {
            addSmartAdaptControls("second", BigClockFullscreenActivity.KEY_SECOND_SMART_SIZE, BigClockFullscreenActivity.KEY_FIRST_SMART_SIZE, BigClockFullscreenActivity.KEY_SECOND_SMART_FONT_FAMILY, BigClockFullscreenActivity.KEY_SECOND_SMART_WEIGHT_MODE, BigClockFullscreenActivity.KEY_SECOND_SMART_FONT_WEIGHT, BigClockFullscreenActivity.KEY_SECOND_SMART_LETTER_SPACING)
        } else {
            addVerticalScaleControl("第二行纵向比例", BigClockFullscreenActivity.KEY_SECOND_NATIVE_VERTICAL_SCALE)
            addFontControl("第二行字体大小", BigClockFullscreenActivity.KEY_SECOND_NATIVE_SIZE, BigClockFullscreenActivity.KEY_FIRST_NATIVE_SIZE)
            addVerticalControl("第二行垂直位置", BigClockFullscreenActivity.KEY_SECOND_NATIVE_OFFSET)
            addFontFamilyControl("第二行字体", BigClockFullscreenActivity.KEY_SECOND_NATIVE_FONT_FAMILY)
            addFontWeightModeControl("第二行字体粗细", BigClockFullscreenActivity.KEY_SECOND_NATIVE_WEIGHT_MODE, BigClockFullscreenActivity.KEY_SECOND_NATIVE_FONT_WEIGHT)
            addLetterSpacingControl("第二行数字间距", BigClockFullscreenActivity.KEY_SECOND_NATIVE_LETTER_SPACING)
        }

        beginSection("第三行设置", "独立控制底部第三行", BigClockFullscreenActivity.KEY_THIRD_COLOR, 0xFFE0E0E0.toInt())
        addDropdownGroupTitle("通用设置")
        addSegmentControl("显示内容", BigClockFullscreenActivity.KEY_THIRD_SEGMENT, 2)
        addBoundsDebugControl("显示第三行空间边框（白色）", BigClockFullscreenActivity.KEY_THIRD_BOUNDS_DEBUG)
        addColorControl("第三行字体颜色", BigClockFullscreenActivity.KEY_THIRD_COLOR)
        addOpacityControl("第三行文字透明度", BigClockFullscreenActivity.KEY_THIRD_OPACITY)
        addOutlineControls("启用第三行字体描边", BigClockFullscreenActivity.KEY_THIRD_OUTLINE_ENABLED, BigClockFullscreenActivity.KEY_THIRD_OUTLINE_COLOR, BigClockFullscreenActivity.KEY_THIRD_OUTLINE_WIDTH)
        addDropdownGroupTitle(if (smartMode) "智能层设置" else "原生层设置")
        if (smartMode) {
            addSmartAdaptControls("third", BigClockFullscreenActivity.KEY_THIRD_SMART_SIZE, BigClockFullscreenActivity.KEY_THIRD_SMART_SIZE, BigClockFullscreenActivity.KEY_THIRD_SMART_FONT_FAMILY, BigClockFullscreenActivity.KEY_THIRD_SMART_WEIGHT_MODE, BigClockFullscreenActivity.KEY_THIRD_SMART_FONT_WEIGHT, BigClockFullscreenActivity.KEY_THIRD_SMART_LETTER_SPACING, 10, 100, 17)
        } else {
            addVerticalScaleControl("第三行纵向比例", BigClockFullscreenActivity.KEY_THIRD_NATIVE_VERTICAL_SCALE)
            sectionContainer.addView(TextView(this).apply {
                text = "字体大小（10–100 sp）"
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, dp(2), 0, 0)
            })
            val thirdSizeLabel = TextView(this).apply { textSize = 12f; setTextColor(secondary) }
            val thirdSizeSeek = SeekBar(this).apply {
                max = 90
                progress = state.getInt(BigClockFullscreenActivity.KEY_THIRD_NATIVE_SIZE, 17).coerceIn(10, 100) - 10
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val size = progress + 10
                        thirdSizeLabel.text = "字体大小：${size} sp"
                        state.edit().putInt(BigClockFullscreenActivity.KEY_THIRD_NATIVE_SIZE, size).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            }
            thirdSizeLabel.text = "${thirdSizeSeek.progress + 10} sp"
            addInlineHeading("字体大小", thirdSizeLabel)
            sectionContainer.addView(thirdSizeSeek, LinearLayout.LayoutParams(-1, dp(24)))
            addVerticalControl("第三行垂直位置", BigClockFullscreenActivity.KEY_THIRD_NATIVE_OFFSET)
            addFontFamilyControl("第三行字体", BigClockFullscreenActivity.KEY_THIRD_NATIVE_FONT_FAMILY)
            addFontWeightModeControl("第三行字体粗细", BigClockFullscreenActivity.KEY_THIRD_NATIVE_WEIGHT_MODE, BigClockFullscreenActivity.KEY_THIRD_NATIVE_FONT_WEIGHT)
            addLetterSpacingControl("第三行数字间距", BigClockFullscreenActivity.KEY_THIRD_NATIVE_LETTER_SPACING)
        }

        root.addView(Button(this).apply {
            text = "恢复默认设置"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                androidx.appcompat.app.AlertDialog.Builder(this@BigClockFullscreenSettingsActivity)
                    .setTitle("恢复默认设置？")
                    .setMessage("当前全屏设置将恢复默认值。为防止误操作，恢复前会自动保存当前设置，之后可以撤销。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认恢复") { _, _ ->
                        profileStore.edit().putString("undo_last_reset", captureProfile()).apply()
                        state.edit()
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SMART_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SMART_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SMART_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_OPACITY)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_OPACITY)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_OPACITY)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SMART_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SMART_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SMART_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SMART_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SMART_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SMART_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SMART_FONT_FAMILY)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SMART_FONT_WEIGHT)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SMART_WEIGHT_MODE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_OUTLINE_ENABLED)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_OUTLINE_ENABLED)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_OUTLINE_ENABLED)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_OUTLINE_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_OUTLINE_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_OUTLINE_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_OUTLINE_WIDTH)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_OUTLINE_WIDTH)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_OUTLINE_WIDTH)
                    .remove(BigClockFullscreenActivity.KEY_SYNC_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_SMART_ADAPT)
                    .remove(BigClockFullscreenActivity.KEY_SMART_ADAPT_STRATEGY)
                    .remove(BigClockFullscreenActivity.KEY_SMART_HORIZONTAL_PADDING)
                    .remove("fullscreen_first_smart_vertical_padding")
                    .remove("fullscreen_second_smart_vertical_padding")
                    .remove("fullscreen_third_smart_vertical_padding")
                    .remove("fullscreen_first_smart_digit_vertical_padding_dp")
                    .remove("fullscreen_second_smart_digit_vertical_padding_dp")
                    .remove("fullscreen_third_smart_digit_vertical_padding_dp")
                    .remove("fullscreen_first_smart_vertical_spacing_percent")
                    .remove("fullscreen_first_smart_vertical_spacing_top_percent")
                    .remove("fullscreen_first_smart_vertical_spacing_bottom_percent")
                    .remove("fullscreen_first_smart_vertical_spacing_top_percent_sync")
                    .remove("fullscreen_first_smart_vertical_spacing_bottom_percent_sync")
                    .remove("fullscreen_second_smart_vertical_spacing_percent")
                    .remove("fullscreen_second_smart_vertical_spacing_top_percent")
                    .remove("fullscreen_second_smart_vertical_spacing_bottom_percent")
                    .remove("fullscreen_second_smart_vertical_spacing_top_percent_sync")
                    .remove("fullscreen_second_smart_vertical_spacing_bottom_percent_sync")
                    .remove("fullscreen_third_smart_vertical_spacing_percent")
                    .remove("fullscreen_third_smart_vertical_spacing_top_percent")
                    .remove("fullscreen_third_smart_vertical_spacing_bottom_percent")
                    .remove("fullscreen_third_smart_vertical_spacing_top_percent_sync")
                    .remove("fullscreen_third_smart_vertical_spacing_bottom_percent_sync")
                    .remove("fullscreen_first_smart_digit_spacing_weight")
                    .remove("fullscreen_second_smart_digit_spacing_weight")
                    .remove("fullscreen_third_smart_digit_spacing_weight")
                    .remove("fullscreen_first_smart_digit_width_scale")
                    .remove("fullscreen_second_smart_digit_width_scale")
                    .remove("fullscreen_third_smart_digit_width_scale")
                    .remove(BigClockFullscreenActivity.KEY_FIRST_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SMART_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SMART_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SMART_LETTER_SPACING)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_DISPLAY_MODE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_DISPLAY_MODE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_DISPLAY_MODE)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_NATIVE_VERTICAL_SCALE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_NATIVE_VERTICAL_SCALE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_NATIVE_VERTICAL_SCALE)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_OFFSET)
                     .remove(BigClockFullscreenActivity.KEY_THIRD_OFFSET)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_COLOR)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_SEGMENT)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_SEGMENT)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_SEGMENT)
                    .remove(BigClockFullscreenActivity.KEY_FIRST_BOUNDS_DEBUG)
                    .remove(BigClockFullscreenActivity.KEY_SECOND_BOUNDS_DEBUG)
                    .remove(BigClockFullscreenActivity.KEY_THIRD_BOUNDS_DEBUG)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_ENABLED)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_LANGUAGE)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_OPACITY)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_SIZE)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_SIZE_FIRST_SECOND)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_SIZE_THIRD)
                    .remove(BigClockFullscreenActivity.KEY_UNIT_WATERMARK_COLOR)
                    .apply()
                        recreate()
                    }.show()
            }
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        root.addView(Button(this).apply {
            text = "撤销上次恢复"
            textSize = 12f
            isAllCaps = false
            visibility = if (profileStore.contains("undo_last_reset")) android.view.View.VISIBLE else android.view.View.GONE
            setOnClickListener {
                val raw = profileStore.getString("undo_last_reset", null) ?: return@setOnClickListener
                androidx.appcompat.app.AlertDialog.Builder(this@BigClockFullscreenSettingsActivity)
                    .setTitle("撤销恢复默认？")
                    .setMessage("将还原恢复默认之前保存的全屏设置，并覆盖当前设置。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认撤销") { _, _ ->
                        profileStore.edit().remove("undo_last_reset").apply()
                        restoreSnapshot(raw)
                    }
                    .show()
            }
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(5) })

        // Compact fullscreen color presets: one preset stores exactly three row colors.
        val presetNamesKey = "fullscreen_color_preset_names"
        val presetCurrentKey = "fullscreen_color_preset_current"
        fun presetNames() = profileStore.getStringSet(presetNamesKey, emptySet())?.toMutableSet() ?: mutableSetOf()
        fun presetKey(name: String, row: Int) = "fullscreen_color_preset:" + name + ":" + row
        lateinit var refreshPresetRows: () -> Unit
        fun applyPreset(name: String) {
            state.edit()
                .putInt(BigClockFullscreenActivity.KEY_FIRST_COLOR, profileStore.getInt(presetKey(name, 0), Color.LTGRAY))
                .putInt(BigClockFullscreenActivity.KEY_SECOND_COLOR, profileStore.getInt(presetKey(name, 1), Color.LTGRAY))
                .putInt(BigClockFullscreenActivity.KEY_THIRD_COLOR, profileStore.getInt(presetKey(name, 2), Color.LTGRAY))
                .apply()
            profileStore.edit().putString(presetCurrentKey, name).apply()
            refreshPresetRows()
        }
        val presetRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun editPreset(oldName: String? = null) {
            val colors = (0..2).map { row ->
                if (oldName == null) state.getInt(
                    listOf(BigClockFullscreenActivity.KEY_FIRST_COLOR, BigClockFullscreenActivity.KEY_SECOND_COLOR, BigClockFullscreenActivity.KEY_THIRD_COLOR)[row],
                    Color.LTGRAY
                ) else profileStore.getInt(presetKey(oldName, row), Color.LTGRAY)
            }.toMutableList()
            val nameField = EditText(this).apply {
                hint = "方案名称"
                setSingleLine(true)
                setText(oldName ?: "")
                textSize = 13f
            }
            val editor = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(4), dp(18), 0)
            }
            editor.addView(nameField)
            val swatches = mutableListOf<Button>()
            val rowNames = listOf("第一行", "第二行", "第三行")
            rowNames.forEachIndexed { index, rowName ->
                val choose = Button(this).apply {
                    text = String.format("#%06X", 0xFFFFFF and colors[index])
                    textSize = 11f
                    isAllCaps = false
                    backgroundTintList = ColorStateList.valueOf(colors[index])
                    setOnClickListener {
                        ColorPickerDialog().apply {
                            setInitialColor(colors[index])
                            setDialogTitle(rowName + "颜色")
                            setListener { picked ->
                                colors[index] = picked.argb
                                text = String.format("#%06X", 0xFFFFFF and picked.argb)
                                backgroundTintList = ColorStateList.valueOf(picked.argb)
                            }
                        }.showNow(supportFragmentManager, "preset_row_" + index)
                    }
                }
                swatches.add(choose)
                editor.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(TextView(this@BigClockFullscreenSettingsActivity).apply {
                        text = rowName
                        textSize = 12f
                        setTextColor(primary)
                    }, LinearLayout.LayoutParams(0, dp(38), 1f))
                    addView(choose, LinearLayout.LayoutParams(dp(118), dp(38)))
                })
            }
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(if (oldName == null) "添加配色方案" else "编辑配色方案")
                .setView(editor)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存") { _, _ ->
                    val name = nameField.text.toString().trim()
                    val names = presetNames()
                    if (name.isEmpty()) {
                        android.widget.Toast.makeText(this, "方案名称不能为空", android.widget.Toast.LENGTH_SHORT).show()
                    } else if (name != oldName && names.contains(name)) {
                        android.widget.Toast.makeText(this, "方案名称已存在", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        val edit = profileStore.edit()
                        if (oldName != null && oldName != name) {
                            names.remove(oldName)
                            for (i in 0..2) edit.remove(presetKey(oldName, i))
                        }
                        names.add(name)
                        for (i in 0..2) edit.putInt(presetKey(name, i), colors[i])
                        edit.putStringSet(presetNamesKey, names).apply()
                        if (oldName == profileStore.getString(presetCurrentKey, "") || profileStore.getString(presetCurrentKey, "").isNullOrEmpty()) applyPreset(name)
                        else refreshPresetRows()
                    }
                }.show()
        }
        refreshPresetRows = {
            presetRows.removeAllViews()
            val current = profileStore.getString(presetCurrentKey, "")
            presetNames().sorted().forEach { name ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = GradientDrawable().apply {
                        setColor(if (dark) Color.rgb(39, 42, 48) else Color.WHITE)
                        cornerRadius = dp(6).toFloat()
                        setStroke(dp(1), controlStroke)
                    }
                    setOnClickListener { applyPreset(name) }
                    isClickable = true
                }
                val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                titleRow.addView(TextView(this).apply {
                    text = name
                    textSize = 12f
                    setTextColor(primary)
                }, LinearLayout.LayoutParams(0, dp(23), 1f))
                if (name == current) titleRow.addView(TextView(this).apply {
                    text = "使用中"
                    textSize = 10f
                    setTextColor(if (dark) 0xFF80CBC4.toInt() else 0xFF287A62.toInt())
                })
                card.addView(titleRow)
                val swatchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                for (i in 0..2) {
                    swatchRow.addView(android.view.View(this).apply {
                        background = GradientDrawable().apply {
                            setColor(profileStore.getInt(presetKey(name, i), Color.LTGRAY))
                            cornerRadius = dp(4).toFloat()
                            setStroke(dp(1), if (dark) Color.LTGRAY else Color.GRAY)
                        }
                    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(5) })
                }
                val edit = TextView(this).apply {
                    text = "编辑"
                    textSize = 11f
                    setTextColor(secondary)
                    setPadding(dp(8), 0, dp(6), 0)
                    setOnClickListener { editPreset(name) }
                }
                val delete = TextView(this).apply {
                    text = "删除"
                    textSize = 11f
                    setTextColor(if (dark) 0xFFFF8A80.toInt() else 0xFFB3261E.toInt())
                    setPadding(dp(5), 0, dp(2), 0)
                    setOnClickListener {
                        androidx.appcompat.app.AlertDialog.Builder(this@BigClockFullscreenSettingsActivity)
                            .setMessage("确定删除配色方案“" + name + "”吗？")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("删除") { _, _ ->
                                val names = presetNames()
                                names.remove(name)
                                val editStore = profileStore.edit().putStringSet(presetNamesKey, names)
                                for (i in 0..2) editStore.remove(presetKey(name, i))
                                val wasCurrent = profileStore.getString(presetCurrentKey, "") == name
                                if (wasCurrent) editStore.remove(presetCurrentKey)
                                editStore.apply()
                                if (wasCurrent && names.isNotEmpty()) applyPreset(names.first())
                                else refreshPresetRows()
                            }.show()
                    }
                }
                swatchRow.addView(edit)
                swatchRow.addView(delete)
                card.addView(swatchRow)
                presetRows.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
            }
        }
        if (presetNames().isEmpty()) {
            val defaultName = "日常彩色"
            profileStore.edit()
                .putStringSet(presetNamesKey, setOf(defaultName))
                .putString(presetCurrentKey, defaultName)
                .putInt(presetKey(defaultName, 0), state.getInt(BigClockFullscreenActivity.KEY_FIRST_COLOR, Color.LTGRAY))
                .putInt(presetKey(defaultName, 1), state.getInt(BigClockFullscreenActivity.KEY_SECOND_COLOR, Color.LTGRAY))
                .putInt(presetKey(defaultName, 2), state.getInt(BigClockFullscreenActivity.KEY_THIRD_COLOR, Color.LTGRAY))
                .apply()
        }
        val presetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = GradientDrawable().apply {
                setColor(if (dark) Color.rgb(35, 38, 44) else Color.WHITE)
                cornerRadius = dp(7).toFloat()
                setStroke(dp(1), controlStroke)
            }
        }
        presetCard.addView(TextView(this).apply {
            text = "全屏配色方案"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
        })
        presetCard.addView(presetRows)
        presetCard.addView(Button(this).apply {
            text = "＋ 添加配色方案"
            textSize = 11f
            isAllCaps = false
            minHeight = dp(32)
            setOnClickListener { editPreset() }
        }, LinearLayout.LayoutParams(-1, dp(32)).apply { topMargin = dp(2) })
        refreshPresetRows()
        root.addView(presetCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })

        root.addView(Button(this).apply {
            text = "进入全屏"
            textSize = 13f
            isAllCaps = false
            minHeight = dp(44)
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (dark) 0xFFE08A00.toInt() else 0xFF1769AA.toInt()
            )
            setOnClickListener {
                startActivity(Intent(this@BigClockFullscreenSettingsActivity, BigClockFullscreenActivity::class.java).apply {
                    putExtra(
                        BigClockFullscreenActivity.EXTRA_MODE,
                        intent.getStringExtra(BigClockFullscreenActivity.EXTRA_MODE) ?: "clock"
                    )
                    putExtra(
                        BigClockFullscreenActivity.EXTRA_GROUP,
                        intent.getIntExtra(BigClockFullscreenActivity.EXTRA_GROUP, 0)
                    )
                })
                finish()
            }
        }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })

        // Reuse the original two-button row and dimensions: one order toggle plus one merge toggle.
        val timeOrderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        lateinit var timeOrderButton: Button
        lateinit var mergeHoursButton: Button
        fun styleSelection(button: Button, active: Boolean) {
            button.background = GradientDrawable().apply {
                setColor(if (active) Color.argb(if (dark) 48 else 28, 0, 200, 83) else controlSurface)
                cornerRadius = dp(7).toFloat()
                setStroke(dp(if (active) 2 else 1), if (active) 0xFF00C853.toInt() else controlStroke)
            }
            button.setTextColor(if (active) 0xFF00C853.toInt() else primary)
        }
        fun refreshTimeOrderControlsNow() {
            val order = state.getInt(BigClockFullscreenActivity.KEY_TIME_ORDER, 0)
            val mergeEnabled = state.getBoolean(BigClockFullscreenActivity.KEY_MERGE_HOUR_INTO_MINUTES, false)
            val orderLabel = android.text.SpannableString("分秒时　时分秒")
            val activeColor = 0xFF00C853.toInt()
            val inactiveColor = if (dark) Color.LTGRAY else Color.DKGRAY
            orderLabel.setSpan(
                android.text.style.ForegroundColorSpan(if (order == 0) activeColor else inactiveColor),
                0, 3, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            orderLabel.setSpan(
                android.text.style.ForegroundColorSpan(if (order == 1) activeColor else inactiveColor),
                4, 7, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            timeOrderButton.text = orderLabel
            styleSelection(timeOrderButton, false)
            // Keep the merge option visible in normal 满屏. It is disabled (but its
            // saved checked state is retained) while H:M:S is selected.
            val showMerge = state.getInt(BigClockFullscreenActivity.KEY_FULLSCREEN_SCALE_MODE, 0) == 0
            mergeHoursButton.visibility = if (showMerge) android.view.View.VISIBLE else android.view.View.GONE
            val mergeAvailable = order == 0
            mergeHoursButton.isEnabled = mergeAvailable
            if (mergeAvailable) {
                mergeHoursButton.alpha = 1f
                styleSelection(mergeHoursButton, mergeEnabled)
            } else {
                // Disabled means neutral gray regardless of the remembered checked state.
                styleSelection(mergeHoursButton, false)
                mergeHoursButton.setTextColor(secondary)
                mergeHoursButton.alpha = 0.55f
            }
        }
        timeOrderButton = Button(this).apply {
            styleProfileButton(this)
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val next = if (state.getInt(BigClockFullscreenActivity.KEY_TIME_ORDER, 0) == 0) 1 else 0
                state.edit().putInt(BigClockFullscreenActivity.KEY_TIME_ORDER, next).apply()
                refreshTimeOrderControlsNow()
            }
        }
        mergeHoursButton = Button(this).apply {
            styleProfileButton(this)
            text = "满屏小时并入分钟"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val enabled = !state.getBoolean(BigClockFullscreenActivity.KEY_MERGE_HOUR_INTO_MINUTES, false)
                state.edit().putBoolean(BigClockFullscreenActivity.KEY_MERGE_HOUR_INTO_MINUTES, enabled).apply()
                refreshTimeOrderControlsNow()
            }
        }
        timeOrderRow.addView(timeOrderButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(5) })
        timeOrderRow.addView(mergeHoursButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(5) })
        refreshTimeOrderControls = { refreshTimeOrderControlsNow() }
        refreshTimeOrderControlsNow()
        root.addView(timeOrderRow, LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(5) })

        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }
}
