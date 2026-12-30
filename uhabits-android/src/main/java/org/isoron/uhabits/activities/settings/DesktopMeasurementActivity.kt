package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class DesktopMeasurementActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_WIDGET_ID = "desktop_measurement_widget_id"
        private const val PREFS = "desktop_measurement_calibration"
        private val STEPS = listOf(1 to 1, 6 to 5)
    }

    private fun deviceKey(): String {
        val dm = resources.displayMetrics
        val home = runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName ?: "unknown-home"
        }.getOrDefault("unknown-home")
        val raw = listOf(Build.MANUFACTURER, Build.MODEL, dm.widthPixels, dm.heightPixels,
            String.format(java.util.Locale.US, "%.2f", dm.density), home).joinToString("|")
        val hash = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return hash.take(12).joinToString("") { "%02x".format(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "桌面测量组件"
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val fg = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val key = "samples_" + deviceKey()
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(24))
            setBackgroundColor(if (dark) Color.rgb(20, 22, 28) else Color.rgb(247, 248, 250))
        }
        fun label(value: String, size: Float = 14f, color: Int = fg) =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, dp(5), 0, dp(5)) }
        fun section(value: String) {
            root.addView(label(value, 17f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, dp(12), 0, dp(6)) })
        }
        val device = label("当前设备：$deviceName\n屏幕：${resources.displayMetrics.widthPixels}×${resources.displayMetrics.heightPixels}px；密度：${String.format(java.util.Locale.US, "%.2f", density)}\n桌面环境：${key.removePrefix("samples_")}", 13f, secondary)
        root.addView(device)

        val id = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val options = if (id != AppWidgetManager.INVALID_APPWIDGET_ID) AppWidgetManager.getInstance(this).getAppWidgetOptions(id) else Bundle()
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        section("系统读取的尺寸参数")
        root.addView(label("最小宽度：$minW dp；最大宽度：$maxW dp\n最小高度：$minH dp；最大高度：$maxH dp", 14f))
        root.addView(label("注意：系统参数是桌面提供的尺寸范围，不一定等于组件实际边界。请按桌面实际占格填写。", 12f, secondary))

        section("测量引导")
        root.addView(label("只需完成两个基准测量：先测1×1，再测当前桌面允许的最大尺寸（例如6×5）。每完成一步，进度自动更新；两步完成即达到100%。", 13f, secondary))
        val progressText = label("", 16f)
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val nextText = label("", 15f)
        val cols = EditText(this).apply { hint = "实际横向列数"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; isSingleLine = true }
        val rows = EditText(this).apply { hint = "实际纵向行数"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; isSingleLine = true }
        root.addView(progressText)
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(4); bottomMargin = dp(8) })
        root.addView(nextText)
        cols.setText("1"); rows.setText("1")
        root.addView(cols, LinearLayout.LayoutParams(-1, dp(50)))
        root.addView(rows, LinearLayout.LayoutParams(-1, dp(50)))
        val history = label("", 12f, secondary)
        val estimate = label("", 14f)

        fun samples(): JSONArray = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrDefault(JSONArray())
        fun completed(a: JSONArray): Set<Pair<Int, Int>> {
            val found = mutableSetOf<Pair<Int, Int>>()
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { found.add(it.optInt("columns") to it.optInt("rows")) }
            return found
        }
        fun refresh() {
            val a = samples()
            val done = completed(a).intersect(STEPS.toSet()).size
            val pct = (done * 100) / STEPS.size
            progress.progress = pct
            progressText.text = "测量完成度：$pct%（已完成 $done / ${STEPS.size} 个标准步骤）"
            val next = STEPS.firstOrNull { it !in completed(a) }
            if (next == null) {
                nextText.text = "✓ 测量已完成！当前设备的最小尺寸和最大尺寸基准测量已完成，达到100%，无需继续重复测量。中间尺寸将根据两端数据估算；若桌面存在特殊间距或取整规则，后续可按需增加验证测量。"
                cols.setText("1"); rows.setText("1")
            } else {
                nextText.text = "下一步：请把桌面测量组件调整为 ${next.first}列 × ${next.second}行，然后填写实际格数并点击记录。若桌面最大尺寸不是6×5，请填写桌面实际允许的最大列数和行数。"
                cols.setText(next.first.toString()); rows.setText(next.second.toString())
            }
            val lines = (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { "${it.optInt("columns")}×${it.optInt("rows")}" } }
            history.text = if (lines.isEmpty()) "尚无测量记录。" else "已保存记录（${lines.size}组）：${lines.joinToString("、")}"
            estimate.text = "当前设备独立配置：${key.removePrefix("samples_")}\n校准状态：${if (pct == 100) "标准步骤完成" else "测量进行中"}"
        }
        root.addView(Button(this).apply {
            text = "记录当前尺寸"
            setOnClickListener {
                val c = cols.text.toString().toIntOrNull()
                val r = rows.text.toString().toIntOrNull()
                if (c == null || r == null || c !in 1..20 || r !in 1..20) {
                    Toast.makeText(this@DesktopMeasurementActivity, "请填写有效列数和行数（1–20）", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val a = samples()
                a.put(JSONObject().apply {
                    put("columns", c); put("rows", r)
                    put("minWidth", minW); put("maxWidth", maxW); put("minHeight", minH); put("maxHeight", maxH)
                    put("density", density); put("device", deviceName); put("deviceKey", key)
                    put("recordedAt", System.currentTimeMillis())
                })
                prefs.edit().putString(key, a.toString()).apply()
                refresh()
                Toast.makeText(this@DesktopMeasurementActivity, "本组测量已自动保存", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(10) })
        root.addView(Button(this).apply { text = "重新读取系统尺寸"; setOnClickListener { recreate() } }, LinearLayout.LayoutParams(-1, dp(46)))
        section("测量记录")
        root.addView(history)
        section("当前设备配置")
        root.addView(estimate)
        root.addView(Button(this).apply {
            text = "重置当前设备测量数据"
            setOnClickListener {
                AlertDialog.Builder(this@DesktopMeasurementActivity)
                    .setTitle("确认重置当前设备？")
                    .setMessage("只会删除当前设备这套桌面环境的测量记录和校准进度，不影响其他设备、习惯数据或应用设置。此操作无法撤销。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认重置") { _, _ ->
                        prefs.edit().remove(key).apply()
                        refresh()
                        Toast.makeText(this@DesktopMeasurementActivity, "当前设备测量数据已重置", Toast.LENGTH_SHORT).show()
                    }.show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        refresh()
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
}
