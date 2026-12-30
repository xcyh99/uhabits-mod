package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.HistoryWidget
import org.isoron.uhabits.widgets.HistoryWidgetProvider

class HistoryWidgetSettingsActivity : AppCompatActivity() {
    private data class WeekInput(val span: Int, val input: EditText)

    private val weekInputs = mutableListOf<WeekInput>()
    private var selectedMode = HistoryWidget.WIDTH_MODE_ADAPTIVE
    private lateinit var widthRows: LinearLayout
    private lateinit var gridColumnsInput: EditText
    private lateinit var cellHeightInput: EditText
    private lateinit var modeGroup: RadioGroup
    private var manualButtonId = View.NO_ID
    private var adaptiveButtonId = View.NO_ID

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitsApplication
        AndroidThemeSwitcher(this, app.component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "历史组件设置"

        val store = PreferenceManager.getDefaultSharedPreferences(this)
        selectedMode = store.getInt(HistoryWidget.KEY_WIDTH_MODE, HistoryWidget.WIDTH_MODE_ADAPTIVE)
        val savedColumns = store.getInt(HistoryWidget.KEY_SCREEN_GRID_COLUMNS, 5).coerceAtLeast(1)
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.rgb(30, 32, 36)
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        val panel = if (dark) Color.rgb(45, 48, 55) else Color.WHITE
        val stroke = if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }

        // Compare launcher-grid width derived from screen resolution with the
        // width derived from the user's measured widget outer footprint.
        val calibrationStatus = TextView(this).apply {
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (dark) Color.rgb(55, 35, 38) else Color.rgb(255, 240, 240))
                cornerRadius = dp(8).toFloat()
            }
        }
        run {
            val calibration = getSharedPreferences("desktop_measurement_calibration", MODE_PRIVATE)
            val dm = resources.displayMetrics
            val home = runCatching {
                packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    ?.activityInfo?.packageName ?: "unknown-home"
            }.getOrDefault("unknown-home")
            val androidId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown-device"
            val raw = listOf(androidId, android.os.Build.MANUFACTURER, android.os.Build.MODEL,
                minOf(dm.widthPixels, dm.heightPixels), maxOf(dm.widthPixels, dm.heightPixels),
                String.format(java.util.Locale.US, "%.2f", dm.density), home).joinToString("|")
            val fingerprint = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).take(12)
                .joinToString("") { "%02x".format(it) }
            val profiles = runCatching { org.json.JSONArray(calibration.getString("profiles_v1", "[]")) }
                .getOrDefault(org.json.JSONArray())
            val profile = (0 until profiles.length()).mapNotNull { profiles.optJSONObject(it) }
                .firstOrNull { it.optString("fingerprint") == fingerprint }
            val profileId = profile?.let {
                calibration.getString("current_profile_v1_$fingerprint", it.optString("id")) ?: it.optString("id")
            }
            val orientation = if (dm.widthPixels >= dm.heightPixels) "landscape" else "portrait"
            val records = profileId?.let {
                runCatching { org.json.JSONArray(calibration.getString("samples_${it}_$orientation", "[]")) }
                    .getOrDefault(org.json.JSONArray())
            } ?: org.json.JSONArray()
            val entries = (0 until records.length()).mapNotNull { records.optJSONObject(it) }
            val maximum = entries.firstOrNull { it.optString("measurementType") == "MAXIMUM" }
                ?: entries.firstOrNull { !it.has("measurementType") }
            val minimum = entries.firstOrNull { it.optString("measurementType") == "MINIMUM" }
            val selected = maximum ?: minimum
            val screenWidthDp = dm.widthPixels / dm.density
            val gridColumns = savedColumns.coerceAtLeast(1)
            val screenCellWidth = screenWidthDp / gridColumns
            val measuredWidthDp = selected?.optDouble("widthDp", 0.0)?.toFloat() ?: 0f
            val measuredColumns = selected?.optInt("columns", 0) ?: 0
            val measuredHeightDp = selected?.optDouble("heightDp", 0.0)?.toFloat() ?: 0f
            val measuredRows = selected?.optInt("rows", 0) ?: 0
            val measuredCellWidth = if (measuredWidthDp > 0f && measuredColumns > 0) measuredWidthDp / measuredColumns else 0f
            val measuredCellHeight = if (measuredHeightDp > 0f && measuredRows > 0) measuredHeightDp / measuredRows else 0f
            val source = if (maximum != null) "最大尺寸测量" else "最小尺寸测量"
            calibrationStatus.setTextColor(Color.rgb(220, 55, 55))
            calibrationStatus.text = buildString {
                append("屏幕分辨率计算：横向总宽度 ${String.format(java.util.Locale.US, "%.1f", screenWidthDp)} dp ÷ ${gridColumns}列 = 每格 ${String.format(java.util.Locale.US, "%.1f", screenCellWidth)} dp\\n")
                if (measuredCellWidth > 0f) {
                    append("测量组件计算：外框宽度 ${String.format(java.util.Locale.US, "%.1f", measuredWidthDp)} dp ÷ ${measuredColumns}列 = 每格 ${String.format(java.util.Locale.US, "%.1f", measuredCellWidth)} dp（${source}）\\n")
                    append("横向两种算法差值：${String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(screenCellWidth - measuredCellWidth))} dp\\n")
                } else {
                    append("测量组件计算：暂无有效宽度测量记录\\n")
                }
                if (measuredCellHeight > 0f) {
                    append("测量组件纵向：外框高度 ${String.format(java.util.Locale.US, "%.1f", measuredHeightDp)} dp ÷ ${measuredRows}行 = 每格 ${String.format(java.util.Locale.US, "%.1f", measuredCellHeight)} dp")
                } else {
                    append("测量组件纵向：暂无有效高度测量记录")
                }
                append("\\n以上测量结果仅供参考，不会自动参与历史组件行高计算。")
            }
        }
        root.addView(calibrationStatus, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })

        root.addView(TextView(this).apply {
            text = "历史组件每格高度（手动设置）"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(8), dp(2), dp(6))
        })
        cellHeightInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
            textSize = 16f
            hint = "输入每格高度，默认100"
            setText(String.format(java.util.Locale.US, "%.1f", store.getFloat(HistoryWidget.KEY_MANUAL_CELL_HEIGHT_DP, 100f)))
            setSelection(text.length)
        }
        root.addView(cellHeightInput, LinearLayout.LayoutParams(dp(150), dp(48)))
        root.addView(TextView(this).apply {
            text = "单位dp。此数值是历史组件实际采用的每格高度，范围30～200dp。测量数据只显示作参考，不会自动修改这里的数值。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(3), dp(2), dp(10))
        })

        root.addView(TextView(this).apply {
            text = "自适应模式沿用原来的系统日历布局；手动模式由你填写桌面横向总格数，再分别设置每种组件宽度的每行周数。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(10))
        })

        modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        val adaptive = RadioButton(this).apply {
            adaptiveButtonId = View.generateViewId()
            id = adaptiveButtonId
            text = "自适应（恢复原有系统布局）"
            textSize = 14f
            setTextColor(primary)
            setPadding(dp(4), dp(5), dp(4), dp(5))
        }
        val manual = RadioButton(this).apply {
            manualButtonId = View.generateViewId()
            id = manualButtonId
            text = "手动设置（按横向格数）"
            textSize = 14f
            setTextColor(primary)
            setPadding(dp(4), dp(5), dp(4), dp(5))
        }
        modeGroup.addView(adaptive)
        modeGroup.addView(manual)
        modeGroup.check(if (selectedMode == HistoryWidget.WIDTH_MODE_MANUAL) manualButtonId else adaptiveButtonId)
        root.addView(modeGroup, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "桌面横向总格数"
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(2), dp(10), dp(2), dp(6))
        })
        val gridRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        gridColumnsInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setText(savedColumns.toString())
            textSize = 16f
            hint = "默认5格"
            setSelection(text.length)
        }
        gridRow.addView(gridColumnsInput, LinearLayout.LayoutParams(dp(100), dp(48)))
        gridRow.addView(TextView(this).apply {
            text = "格"
            textSize = 14f
            setTextColor(secondary)
            setPadding(dp(8), 0, dp(12), 0)
        })
        gridRow.addView(Button(this).apply {
            text = "生成对应档位"
            setOnClickListener {
                val count = gridColumnsInput.text.toString().toIntOrNull()
                if (count == null || count <= 0) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "请输入大于0的横向格数", Toast.LENGTH_SHORT).show()
                } else {
                    renderWeekRows(count, store, primary, secondary, panel, stroke)
                }
            }
        }, LinearLayout.LayoutParams(0, dp(46), 1f))
        root.addView(gridRow, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "填写几格，下面就生成几档。默认5格；不限制最大格数。屏幕横向分辨率和组件实际宽度会用于估算组件占用格数。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(5), dp(2), dp(10))
        })

        widthRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(widthRows, LinearLayout.LayoutParams(-1, -2))
        renderWeekRows(savedColumns, store, primary, secondary, panel, stroke)

        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            selectedMode = if (checkedId == manualButtonId) {
                HistoryWidget.WIDTH_MODE_MANUAL
            } else {
                HistoryWidget.WIDTH_MODE_ADAPTIVE
            }
        }

        root.addView(Button(this).apply {
            text = "保存并刷新历史组件"
            setOnClickListener {
                val columns = gridColumnsInput.text.toString().toIntOrNull()
                if (columns == null || columns <= 0) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "请输入大于0的横向格数", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (weekInputs.size != columns) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "格数已变化，请先点击“生成对应档位”并检查周数", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val values = weekInputs.map { item -> item.span to item.input.text.toString().toIntOrNull() }
                if (selectedMode == HistoryWidget.WIDTH_MODE_MANUAL &&
                    values.any { it.second == null || it.second!! <= 0 }
                ) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "手动模式请为每个格数档位填写大于0的周数", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val manualCellHeight = cellHeightInput.text.toString().toFloatOrNull()
                if (manualCellHeight == null || manualCellHeight !in 30f..200f) {
                    Toast.makeText(this@HistoryWidgetSettingsActivity, "每格高度请输入30～200之间的dp数值", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val editor = store.edit()
                    .putInt(HistoryWidget.KEY_WIDTH_MODE, selectedMode)
                    .putInt(HistoryWidget.KEY_SCREEN_GRID_COLUMNS, columns)
                    .putFloat(HistoryWidget.KEY_MANUAL_CELL_HEIGHT_DP, manualCellHeight)
                values.forEach { (span, value) ->
                    if (value != null && value > 0) {
                        editor.putInt("${HistoryWidget.KEY_WEEK_COUNT_PREFIX}$span", value)
                    }
                }
                editor.apply()
                refreshHistoryWidgets()
                Toast.makeText(this@HistoryWidgetSettingsActivity, "历史组件设置已保存并刷新", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })

        root.addView(Button(this).apply {
            text = "恢复默认周数"
            setOnClickListener {
                val editor = store.edit()
                weekInputs.forEach { item ->
                    val defaultValue = HistoryWidget.defaultWeeksForSpan(item.span)
                    if (defaultValue != null) {
                        editor.putInt("${HistoryWidget.KEY_WEEK_COUNT_PREFIX}${item.span}", defaultValue)
                        item.input.setText(defaultValue.toString())
                    }
                }
                editor.apply()
                refreshHistoryWidgets()
                Toast.makeText(this@HistoryWidgetSettingsActivity, "1～5格默认周数已恢复；其他档位保持原值", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })

        root.addView(TextView(this).apply {
            text = "已知默认周数：1格1周、2格6周、3格10周、4格15周、5格19周。新增的第6格及以后档位由你自行填写。恢复默认只恢复有明确默认值的周数，不改变总格数和模式。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(2), dp(10), dp(2), 0)
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun renderWeekRows(
        count: Int,
        store: android.content.SharedPreferences,
        primary: Int,
        secondary: Int,
        panel: Int,
        stroke: Int
    ) {
        widthRows.removeAllViews()
        weekInputs.clear()
        for (span in 1..count) {
            val defaultValue = HistoryWidget.defaultWeeksForSpan(span)
            val savedValue = store.getInt("${HistoryWidget.KEY_WEEK_COUNT_PREFIX}$span", defaultValue ?: 0)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(7), dp(12), dp(7))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(panel)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), stroke)
                }
            }
            row.addView(TextView(this).apply {
                text = "宽度 $span 格"
                textSize = 14f
                setTextColor(primary)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                setEms(4)
                textSize = 16f
                hint = if (defaultValue == null) "填写周数" else "周数"
                if (savedValue > 0) setText(savedValue.toString())
                setSelection(text.length)
            }
            weekInputs.add(WeekInput(span, input))
            row.addView(input, LinearLayout.LayoutParams(dp(92), dp(44)))
            row.addView(TextView(this).apply {
                text = "周"
                textSize = 13f
                setTextColor(secondary)
                setPadding(dp(8), 0, 0, 0)
            })
            widthRows.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
        }
    }

    private fun refreshHistoryWidgets() {
        val component = ComponentName(this, HistoryWidgetProvider::class.java)
        val ids = AppWidgetManager.getInstance(this).getAppWidgetIds(component)
        if (ids.isEmpty()) return
        sendBroadcast(
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .setComponent(component)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        )
    }
}
