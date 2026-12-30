package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.DesktopMeasurementWidgetProvider
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

class DesktopMeasurementActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_WIDGET_ID = "desktop_measurement_widget_id"
        private const val PREFS = "desktop_measurement_calibration"
        private const val PROFILES = "profiles_v1"
        private const val CURRENT_PROFILE = "current_profile_v1"
        private const val REQUEST_EXPORT = 7311
        private const val REQUEST_IMPORT = 7312
    }

    private data class Profile(val id: String, var name: String, val fingerprint: String, val imported: Boolean = false)
    private var exportPayload: String? = null

    private fun fingerprint(): String {
        val dm = resources.displayMetrics
        val home = runCatching {
            packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                ?.activityInfo?.packageName ?: "unknown-home"
        }.getOrDefault("unknown-home")
        val androidId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown-device"
        val raw = listOf(androidId, Build.MANUFACTURER, Build.MODEL, minOf(dm.widthPixels, dm.heightPixels), maxOf(dm.widthPixels, dm.heightPixels),
            String.format(java.util.Locale.US, "%.2f", dm.density), home).joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).take(12)
            .joinToString("") { "%02x".format(it) }
    }

    private fun updateHistoryCellHeightCache(prefs: android.content.SharedPreferences, profileId: String, orientation: String) {
        val records = runCatching {
            JSONArray(prefs.getString("samples_${profileId}_${orientation}", "[]"))
        }.getOrDefault(JSONArray())
        val entries = (0 until records.length()).mapNotNull { records.optJSONObject(it) }
        val selected = entries.firstOrNull { it.optString("measurementType") == "MINIMUM" }
            ?: entries.firstOrNull { it.optString("measurementType") == "MAXIMUM" }
            ?: entries.firstOrNull { !it.has("measurementType") }
        val rows = selected?.optInt("rows", 0) ?: 0
        val height = selected?.optDouble("heightDp", 0.0)?.toFloat() ?: 0f
        val cache = getSharedPreferences("history_widget_measurement_cache", MODE_PRIVATE)
        val key = "cell_height_dp_${orientation}"
        if (rows > 0 && height > 0f) {
            cache.edit().putFloat(key, (height / rows).coerceIn(30f, 200f)).apply()
        } else {
            cache.edit().remove(key).apply()
        }
    }

    private fun readProfiles(prefs: android.content.SharedPreferences): MutableList<Profile> {
        val array = runCatching { JSONArray(prefs.getString(PROFILES, "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let {
                val id = it.optString("id")
                if (id.isBlank()) null else Profile(id, it.optString("name", "设备配置"),
                    it.optString("fingerprint"), it.optBoolean("imported"))
            }
        }.toMutableList()
    }

    private fun writeProfiles(prefs: android.content.SharedPreferences, list: List<Profile>) {
        val array = JSONArray()
        list.forEach { p -> array.put(JSONObject().apply {
            put("id", p.id); put("name", p.name); put("fingerprint", p.fingerprint); put("imported", p.imported)
        }) }
        prefs.edit().putString(PROFILES, array.toString()).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "桌面测量组件"
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val fg = if (dark) Color.WHITE else Color.BLACK
        val muted = if (dark) Color.LTGRAY else Color.DKGRAY
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val deviceFingerprint = fingerprint()
        val allProfiles = readProfiles(prefs)
        var current = allProfiles.firstOrNull { !it.imported && it.fingerprint == deviceFingerprint }
        if (current == null) {
            current = Profile(UUID.randomUUID().toString(), "${Build.MANUFACTURER} ${Build.MODEL}", deviceFingerprint)
            allProfiles.add(current)
            writeProfiles(prefs, allProfiles)
        }
        val currentSelectionKey = "${CURRENT_PROFILE}_$deviceFingerprint"
        var selected = allProfiles.firstOrNull { it.id == prefs.getString(currentSelectionKey, null) } ?: current
        prefs.edit().putString(currentSelectionKey, selected.id).apply()
        var orientation = prefs.getString("orientation_${selected.id}", "portrait") ?: "portrait"
        var measurementType = "MAXIMUM"

        val root = LinearLayout(this).apply {
            this.orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(24))
            setBackgroundColor(if (dark) Color.rgb(20, 22, 28) else Color.rgb(247, 248, 250))
        }
        fun label(value: String = "", size: Float = 14f, color: Int = fg) =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, dp(5), 0, dp(5)) }
        fun section(value: String) {
            root.addView(label(value, 17f).apply {
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(6))
            })
        }
        fun button(caption: String, action: () -> Unit) {
            root.addView(Button(this).apply { text = caption; setOnClickListener { action() } },
                LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(5) })
        }

        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, DesktopMeasurementWidgetProvider::class.java)
        val requestedId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val widgetId = if (requestedId != AppWidgetManager.INVALID_APPWIDGET_ID) requestedId
            else manager.getAppWidgetIds(provider).firstOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val options = if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) manager.getAppWidgetOptions(widgetId) else Bundle()
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)

        val deviceLabel = label("", 13f, muted)
        val systemLabel = label("", 14f)
        val nextLabel = label("", 15f)
        val columnsInput = EditText(this).apply { hint = "实际横向列数"; inputType = InputType.TYPE_CLASS_NUMBER; isSingleLine = true }
        val rowsInput = EditText(this).apply { hint = "实际纵向行数"; inputType = InputType.TYPE_CLASS_NUMBER; isSingleLine = true }
        val historyLabel = label("", 12f, muted)
        val resultLabel = label("", 15f)
        val profileLabel = label("", 14f)
        var orientationButton: Button? = null
        var measurementTypeButton: Button? = null

        fun samplesKey() = "samples_${selected.id}_${orientation}"
        fun samples(): JSONArray = runCatching { JSONArray(prefs.getString(samplesKey(), "[]")) }.getOrDefault(JSONArray())
        fun measuredRecord(a: JSONArray, type: String): JSONObject? = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.firstOrNull {
            val savedType = it.optString("measurementType", if (it.optBoolean("isMaximum", true)) "MAXIMUM" else "MAXIMUM")
            savedType == type
        } ?: if (type == "MAXIMUM") a.optJSONObject(0)?.takeIf { !it.has("measurementType") } else null
        fun measuredWidth(record: JSONObject): Float {
            val saved = record.optDouble("widthDp", 0.0).toFloat()
            if (saved > 0f) return saved
            return if (record.optString("orientation") == "landscape") record.optInt("maxWidth").toFloat()
                else record.optInt("minWidth").toFloat()
        }
        fun measuredHeight(record: JSONObject): Float {
            val saved = record.optDouble("heightDp", 0.0).toFloat()
            if (saved > 0f) return saved
            return if (record.optString("orientation") == "landscape") record.optInt("minHeight").toFloat()
                else record.optInt("maxHeight").toFloat()
        }
        fun refresh() {
            // Compute/cache only while the measurement screen is open. Widget refreshes only read a float.
            updateHistoryCellHeightCache(prefs, selected.id, "portrait")
            updateHistoryCellHeightCache(prefs, selected.id, "landscape")
            deviceLabel.text = "当前设备：${Build.MANUFACTURER} ${Build.MODEL}\n屏幕：${resources.displayMetrics.widthPixels}×${resources.displayMetrics.heightPixels}px；密度：${String.format(java.util.Locale.US, "%.2f", density)}\n桌面环境识别码：$deviceFingerprint"
            systemLabel.text = if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                "尚未检测到已添加的测量组件。请先添加组件，再从桌面组件本身点击进入测量。"
            } else "系统读取范围：宽度 $minW–$maxW dp；高度 $minH–$maxH dp"
            orientationButton?.text = "测量方向：${if (orientation == "portrait") "竖屏" else "横屏"}（点击选择）"
            measurementTypeButton?.text = "测量尺寸类型：${if (measurementType == "MINIMUM") "最小尺寸（1×1）" else "最大尺寸"}（点击选择）"
            val defaultColumns = if (orientation == "portrait") 5 else 6
            val defaultRows = if (orientation == "portrait") 6 else 5
            val record = measuredRecord(samples(), measurementType)
            if (record == null) {
                nextLabel.text = if (measurementType == "MINIMUM")
                    "请将组件调整到最小的1×1尺寸，填写该尺寸对应的桌面总列数和总行数，再记录。"
                else "请将组件拉到当前方向允许的最大尺寸，填写该尺寸对应的桌面总列数和总行数，再记录。"
                columnsInput.setText(defaultColumns.toString())
                rowsInput.setText(defaultRows.toString())
                historyLabel.text = "当前${if (orientation == "portrait") "竖屏" else "横屏"}：尚未保存${if (measurementType == "MINIMUM") "最小尺寸" else "最大尺寸"}测量"
                resultLabel.text = "保存后显示组件总宽高及每列、每行的近似尺寸。"
            } else {
                val columns = record.optInt("columns").coerceAtLeast(1)
                val rows = record.optInt("rows").coerceAtLeast(1)
                val width = measuredWidth(record)
                val height = measuredHeight(record)
                columnsInput.setText(columns.toString())
                rowsInput.setText(rows.toString())
                nextLabel.text = "已保存当前方向的${if (measurementType == "MINIMUM") "最小尺寸（1×1）" else "最大尺寸"}测量。重新测量会更新此类型，不覆盖另一类型。"
                historyLabel.text = "${if (measurementType == "MINIMUM") "最小尺寸（1×1）" else "最大尺寸"}：${columns}列×${rows}行；组件约 ${String.format(java.util.Locale.US, "%.1f", width)}×${String.format(java.util.Locale.US, "%.1f", height)} dp"
                resultLabel.text = "每列宽度约：${String.format(java.util.Locale.US, "%.1f dp", width / columns)}\n每行高度约：${String.format(java.util.Locale.US, "%.1f dp", height / rows)}\n可供历史桌面组件计算日历行高。"
            }
            profileLabel.text = "当前配置：${selected.name}\n${if (selected.imported) "导入的独立配置，不会自动套用到当前设备" else "与当前设备特征自动匹配"}"
        }

        section("测量方向")
        orientationButton = Button(this).apply {
            setOnClickListener {
                val choices = arrayOf("竖屏", "横屏")
                AlertDialog.Builder(this@DesktopMeasurementActivity)
                    .setTitle("选择测量方向")
                    .setSingleChoiceItems(choices, if (orientation == "portrait") 0 else 1) { dialog, which ->
                        orientation = if (which == 0) "portrait" else "landscape"
                        prefs.edit().putString("orientation_${selected.id}", orientation).apply()
                        dialog.dismiss()
                        refresh()
                    }.setNegativeButton("取消", null).show()
            }
        }
        root.addView(orientationButton, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(5) })
        section("测量尺寸类型")
        measurementTypeButton = Button(this).apply {
            setOnClickListener {
                val choices = arrayOf("最小尺寸（1×1）", "最大尺寸")
                AlertDialog.Builder(this@DesktopMeasurementActivity)
                    .setTitle("选择测量尺寸类型")
                    .setSingleChoiceItems(choices, if (measurementType == "MINIMUM") 0 else 1) { dialog, which ->
                        measurementType = if (which == 0) "MINIMUM" else "MAXIMUM"
                        dialog.dismiss()
                        refresh()
                    }.setNegativeButton("取消", null).show()
            }
        }
        root.addView(measurementTypeButton, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(5) })
        section("当前设备")
        root.addView(deviceLabel)
        section("系统读取的组件尺寸")
        root.addView(systemLabel)
        section("组件尺寸测量")
        root.addView(label("选择最小尺寸（1×1）或最大尺寸。将组件调整到对应状态，填写该尺寸在桌面上占用的总列数和总行数。系统读取实际宽高后分别除以列数、行数，估算每格尺寸。横屏、竖屏及两种尺寸类型分别保存。", 12f, muted))
        root.addView(historyLabel)
        root.addView(resultLabel)
        root.addView(nextLabel)
        columnsInput.setText(if (orientation == "portrait") "5" else "6")
        rowsInput.setText(if (orientation == "portrait") "6" else "5")
        root.addView(columnsInput, LinearLayout.LayoutParams(-1, dp(50)))
        root.addView(rowsInput, LinearLayout.LayoutParams(-1, dp(50)))
        button("记录当前尺寸并计算每格大小") {
            val c = columnsInput.text.toString().toIntOrNull()
            val r = rowsInput.text.toString().toIntOrNull()
            when {
                c == null || r == null || c !in 1..20 || r !in 1..20 ->
                    Toast.makeText(this, "请输入1到20之间的有效列数和行数。", Toast.LENGTH_SHORT).show()
                widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || (if (orientation == "portrait") minW == 0 || maxH == 0 else maxW == 0 || minH == 0) ->
                    Toast.makeText(this, "没有读取到当前方向的组件尺寸。请从桌面测量组件点击进入后再记录。", Toast.LENGTH_LONG).show()
                else -> {
                    // AppWidgetManager's min/max keys describe the portrait/landscape
                    // size pair, not the user's selected minimum/maximum widget footprint.
                    // The footprint is selected by physically resizing the widget before recording.
                    val actualWidthDp = if (orientation == "portrait") minW else maxW
                    val actualHeightDp = if (orientation == "portrait") maxH else minH
                    val item = JSONObject().apply {
                        put("measurementType", measurementType)
                        put("isMaximum", measurementType == "MAXIMUM")
                        put("orientation", orientation)
                        put("columns", c); put("rows", r)
                        put("widthDp", actualWidthDp); put("heightDp", actualHeightDp)
                        put("minWidth", minW); put("maxWidth", maxW)
                        put("minHeight", minH); put("maxHeight", maxH)
                        put("density", density); put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                        put("fingerprint", deviceFingerprint); put("profileId", selected.id)
                        put("recordedAt", System.currentTimeMillis())
                    }
                    val updated = JSONArray()
                    val existing = samples()
                    for (i in 0 until existing.length()) {
                        val old = existing.optJSONObject(i) ?: continue
                        val oldType = old.optString("measurementType", "MAXIMUM")
                        if (oldType != measurementType) updated.put(old)
                    }
                    updated.put(item)
                    prefs.edit().putString(samplesKey(), updated.toString()).apply()
                    refresh()
                    Toast.makeText(this, "${if (measurementType == "MINIMUM") "最小尺寸" else "最大尺寸"}测量已保存，并已计算每格宽高。", Toast.LENGTH_SHORT).show()
                }
            }
        }
        button("重新读取组件尺寸") {
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) Toast.makeText(this, "请先添加桌面测量组件。", Toast.LENGTH_SHORT).show()
            else recreate()
        }

        section("设备配置管理")
        root.addView(profileLabel)
        button("切换设备配置") {
            val list = readProfiles(prefs)
            AlertDialog.Builder(this).setTitle("选择设备配置")
                .setItems(list.map { it.name + if (it.imported) "（导入）" else "" }.toTypedArray()) { _, which ->
                    selected = list[which]
                    orientation = prefs.getString("orientation_${selected.id}", "portrait") ?: "portrait"
                    prefs.edit().putString(currentSelectionKey, selected.id).apply()
                    refresh()
                }.setNegativeButton("取消", null).show()
        }
        button("新增独立配置") {
            val input = EditText(this).apply { hint = "配置名称"; setText("新设备配置") }
            AlertDialog.Builder(this).setTitle("新增设备配置").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("创建") { _, _ ->
                    val list = readProfiles(prefs)
                    selected = Profile(UUID.randomUUID().toString(), input.text.toString().ifBlank { "新设备配置" }, deviceFingerprint)
                    list.add(selected); writeProfiles(prefs, list)
                    prefs.edit().putString(currentSelectionKey, selected.id).apply()
                    refresh()
                }.show()
        }
        button("重命名当前配置") {
            val input = EditText(this).apply { setText(selected.name) }
            AlertDialog.Builder(this).setTitle("重命名配置").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("保存") { _, _ ->
                    selected.name = input.text.toString().ifBlank { selected.name }
                    val list = readProfiles(prefs)
                    list.firstOrNull { it.id == selected.id }?.name = selected.name
                    writeProfiles(prefs, list); refresh()
                }.show()
        }
        button("删除当前配置") {
            AlertDialog.Builder(this).setTitle("确认删除当前配置？")
                .setMessage("删除“${selected.name}”及其测量记录，其他配置和习惯数据不受影响。")
                .setNegativeButton("取消", null).setPositiveButton("删除") { _, _ ->
                    prefs.edit().remove(samplesKey()).apply()
                    val list = readProfiles(prefs).filterNot { it.id == selected.id }.toMutableList()
                    if (list.isEmpty()) list.add(Profile(UUID.randomUUID().toString(), "${Build.MANUFACTURER} ${Build.MODEL}", deviceFingerprint))
                    writeProfiles(prefs, list); selected = list.first()
                    prefs.edit().putString(currentSelectionKey, selected.id).apply()
                    refresh()
                }.show()
        }
        button("导出当前配置") {
            val payload = JSONObject().apply {
                put("format", "uhabits-desktop-measurement-v1")
                put("profile", JSONObject().apply {
                    put("name", selected.name); put("fingerprint", selected.fingerprint); put("imported", selected.imported)
                })
                put("samples", samples())
            }
            exportPayload = payload.toString(2)
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "桌面测量配置.json")
            }
            startActivityForResult(intent, REQUEST_EXPORT)
        }
        button("导入测量配置") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
            }
            startActivityForResult(intent, REQUEST_IMPORT)
        }
        button("重置当前配置测量数据") {
            AlertDialog.Builder(this).setTitle("确认重置当前配置？")
                .setMessage("清除当前配置当前方向的最小尺寸和最大尺寸测量数据，不影响其他方向、其他配置或习惯数据。")
                .setNegativeButton("取消", null).setPositiveButton("确认重置") { _, _ ->
                    prefs.edit().remove(samplesKey()).apply()
                    refresh()
                    Toast.makeText(this, "当前配置数据已重置。", Toast.LENGTH_SHORT).show()
                }.show()
        }

        refresh()
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        try {
            when (requestCode) {
                REQUEST_EXPORT -> {
                    val payload = exportPayload ?: error("没有可导出的内容")
                    contentResolver.openOutputStream(data.data!!)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                        ?: error("无法创建导出文件")
                    Toast.makeText(this, "当前配置已导出。", Toast.LENGTH_SHORT).show()
                }
                REQUEST_IMPORT -> {
                    val text = contentResolver.openInputStream(data.data!!)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("无法读取文件")
                    val json = JSONObject(text)
                    require(json.optString("format") == "uhabits-desktop-measurement-v1") { "文件格式不正确" }
                    val source = json.optJSONObject("profile") ?: JSONObject()
                    val records = json.optJSONArray("samples") ?: JSONArray()
                    val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                    val id = UUID.randomUUID().toString()
                    val importedOrientation = (0 until records.length()).mapNotNull { records.optJSONObject(it)?.optString("orientation") }
                        .firstOrNull { it == "portrait" || it == "landscape" } ?: "portrait"
                    val profile = Profile(id, source.optString("name", "导入配置") + "（导入）", source.optString("fingerprint"), true)
                    val list = readProfiles(prefs); list.add(profile); writeProfiles(prefs, list)
                    val portraitRecords = JSONArray()
                    val landscapeRecords = JSONArray()
                    for (i in 0 until records.length()) records.optJSONObject(i)?.let {
                        if (it.optString("orientation", "portrait") == "landscape") landscapeRecords.put(it)
                        else portraitRecords.put(it)
                    }
                    prefs.edit()
                        .putString("samples_${id}_portrait", portraitRecords.toString())
                        .putString("samples_${id}_landscape", landscapeRecords.toString())
                        .putString("orientation_${id}", importedOrientation)
                        .putString("${CURRENT_PROFILE}_${fingerprint()}", id)
                        .apply()
                    Toast.makeText(this, "已导入为独立配置，保留原设备来源，不覆盖当前设备数据。", Toast.LENGTH_LONG).show()
                    recreate()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "文件处理失败：${e.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
        }
    }
}
