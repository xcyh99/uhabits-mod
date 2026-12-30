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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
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
        val maximumCheck = android.widget.CheckBox(this).apply { text = "这是当前方向的最大尺寸"; setTextColor(fg) }
        val historyLabel = label("", 12f, muted)
        val resultLabel = label("", 14f)
        val profileLabel = label("", 14f)
        var orientationButton: Button? = null

        fun samplesKey() = "samples_${selected.id}_$orientation"
        fun samples(): JSONArray = runCatching { JSONArray(prefs.getString(samplesKey(), "[]")) }.getOrDefault(JSONArray())
        fun minRecord(a: JSONArray): JSONObject? {
            for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                if (it.optString("orientation", "portrait") == orientation && it.optInt("columns") == 1 && it.optInt("rows") == 1) return it
            }
            return null
        }
        fun maxRecord(a: JSONArray): JSONObject? {
            var best: JSONObject? = null
            var area = 0
            for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                val c = it.optInt("columns"); val r = it.optInt("rows")
                if (it.optString("orientation", "portrait") == orientation && it.optBoolean("isMaximum", false) && c * r > area) { best = it; area = c * r }
            }
            return best
        }
        fun average(a: JSONObject, minKey: String, maxKey: String): Float {
            val x = a.optInt(minKey); val y = a.optInt(maxKey)
            return if (x > 0 && y > 0) (x + y) / 2f else maxOf(x, y).toFloat()
        }
        fun refresh() {
            deviceLabel.text = "当前设备：${Build.MANUFACTURER} ${Build.MODEL}\n屏幕：${resources.displayMetrics.widthPixels}×${resources.displayMetrics.heightPixels}px；密度：${String.format(java.util.Locale.US, "%.2f", density)}\n桌面环境识别码：$deviceFingerprint"
            systemLabel.text = if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                "尚未检测到已添加的测量组件。请先添加组件，再从桌面组件本身点击进入测量。"
            } else "系统尺寸范围：宽 $minW–$maxW dp；高 $minH–$maxH dp\n系统参数是尺寸范围，仅用于大致估算。"
            val a = samples()
            val small = minRecord(a)
            val large = maxRecord(a)
            orientationButton?.text = "测量方向：${if (orientation == "portrait") "竖屏" else "横屏"}（点击选择）"
            when {
                small == null -> {
                    nextLabel.text = "建议先将组件调整为1列×1行，记录最小基准；之后可测量2×2等任意尺寸。"
                    columnsInput.setText("1"); rowsInput.setText("1")
                }
                large == null -> {
                    nextLabel.text = "1×1已记录。你可以继续测量任意尺寸；测量最大尺寸时勾选“这是当前方向的最大尺寸”。"
                    columnsInput.setText(if (orientation == "portrait") "5" else "6")
                    rowsInput.setText(if (orientation == "portrait") "6" else "5")
                }
                else -> {
                    nextLabel.text = "已记录1×1最小基准和你指定的最大尺寸；仍可继续添加普通测量记录。"
                    columnsInput.setText(large.optInt("columns").toString())
                    rowsInput.setText(large.optInt("rows").toString())
                }
            }
            maximumCheck.isChecked = false
            val records = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            historyLabel.text = if (records.isEmpty()) "当前${if (orientation == "portrait") "竖屏" else "横屏"}尚无测量记录。"
                else "当前方向记录：${records.joinToString("；") { r -> "${r.optInt("columns")}×${r.optInt("rows")}${if (r.optBoolean("isMaximum")) "（最大）" else ""}：宽${r.optInt("minWidth")}–${r.optInt("maxWidth")}dp，高${r.optInt("minHeight")}–${r.optInt("maxHeight")}dp" }}"
            profileLabel.text = "当前配置：${selected.name}\n${if (selected.imported) "导入的独立配置，不会自动套用到当前设备" else "与当前设备特征自动匹配"}"
            if (small != null && large != null) {
                val dx = large.optInt("columns") - 1
                val dy = large.optInt("rows") - 1
                val horizontal = if (dx > 0) (average(large, "minWidth", "maxWidth") - average(small, "minWidth", "maxWidth")) / dx else 0f
                val vertical = if (dy > 0) (average(large, "minHeight", "maxHeight") - average(small, "minHeight", "maxHeight")) / dy else 0f
                resultLabel.text = "横向每增加一格约：${String.format(java.util.Locale.US, "%.1f dp", horizontal)}\n纵向每增加一格约：${String.format(java.util.Locale.US, "%.1f dp", vertical)}\n这是近似换算值，用于大致判断组件占用格数。"
            } else resultLabel.text = "记录1×1最小尺寸和你指定的最大尺寸后，这里显示每格宽、高的近似值。"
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
        section("当前设备")
        root.addView(deviceLabel)
        section("系统读取的尺寸参数")
        root.addView(systemLabel)
        root.addView(label("请按当前方向的实际桌面格数记录。1×1作为最小基准；只有勾选“这是当前方向的最大尺寸”，该组才作为最大基准。2×2等未勾选记录仅作为普通测量。", 12f, muted))
        section("当前方向测量结果")
        root.addView(historyLabel)
        root.addView(resultLabel)
        button("查看每组测量的详细宽高") {
            val data = samples()
            val records = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            val details = if (records.isEmpty()) "尚无记录" else records.joinToString("\\n\\n") { r ->
                "${r.optInt("columns")}×${r.optInt("rows")}格${if (r.optBoolean("isMaximum")) "（最大尺寸）" else ""}\\n宽度：${r.optInt("minWidth")}–${r.optInt("maxWidth")} dp\\n高度：${r.optInt("minHeight")}–${r.optInt("maxHeight")} dp"
            }
            AlertDialog.Builder(this).setTitle("${if (orientation == "portrait") "竖屏" else "横屏"}测量明细")
                .setMessage(details).setPositiveButton("知道了", null).show()
        }

        root.addView(nextLabel)
        root.addView(columnsInput, LinearLayout.LayoutParams(-1, dp(50)))
        root.addView(rowsInput, LinearLayout.LayoutParams(-1, dp(50)))
        root.addView(maximumCheck)
        button("记录当前尺寸") {
            val c = columnsInput.text.toString().toIntOrNull()
            val r = rowsInput.text.toString().toIntOrNull()
            val a = samples()
            when {
                c == null || r == null || c !in 1..20 || r !in 1..20 ->
                    Toast.makeText(this, "请输入1到20之间的有效行列数。", Toast.LENGTH_SHORT).show()
                maximumCheck.isChecked && c == 1 && r == 1 ->
                    Toast.makeText(this, "1×1是最小基准，不能同时标记为最大尺寸。", Toast.LENGTH_SHORT).show()
                widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || (minW == 0 && maxW == 0 && minH == 0 && maxH == 0) ->
                    Toast.makeText(this, "没有读取到桌面尺寸。请从桌面测量组件点击进入后再记录。", Toast.LENGTH_LONG).show()
                else -> {
                    if (maximumCheck.isChecked) {
                        for (i in 0 until a.length()) a.optJSONObject(i)?.put("isMaximum", false)
                    }
                    val item = JSONObject().apply {
                        put("orientation", orientation); put("isMaximum", maximumCheck.isChecked)
                        put("columns", c); put("rows", r)
                        put("minWidth", minW); put("maxWidth", maxW)
                        put("minHeight", minH); put("maxHeight", maxH)
                        put("density", density); put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                        put("fingerprint", deviceFingerprint); put("profileId", selected.id)
                        put("recordedAt", System.currentTimeMillis())
                    }
                    val index = (0 until a.length()).firstOrNull { i ->
                        val old = a.optJSONObject(i)
                        old != null && old.optString("orientation", "portrait") == orientation && old.optInt("columns") == c && old.optInt("rows") == r
                    }
                    if (index == null) a.put(item) else a.put(index, item)
                    prefs.edit().putString(samplesKey(), a.toString()).apply()
                    refresh()
                    Toast.makeText(this, "本组数据已自动保存。", Toast.LENGTH_SHORT).show()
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
                .setMessage("只清除当前配置中的测量记录和进度，不影响其他配置、习惯数据或应用设置。")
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
