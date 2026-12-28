package org.isoron.uhabits.activities.settings

import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.MultiWidgetDisplayMode
import org.isoron.uhabits.widgets.StackWidgetType

class MultiHabitWidgetSettingsActivity : AppCompatActivity() {
    private val density by lazy { resources.displayMetrics.density }
    private fun dp(value: Int) = (value * density).toInt()
    private val widgetPreferences by lazy { (application as HabitsApplication).component.widgetPreferences }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "组合组件设置"
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.rgb(35, 38, 44)
        val secondary = if (dark) Color.rgb(190, 194, 202) else Color.rgb(100, 105, 114)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        val managerButton = Button(this).apply {
            text = "桌面组合组件管理"
            setOnClickListener {
                startActivity(Intent(this@MultiHabitWidgetSettingsActivity, MultiHabitWidgetManagementActivity::class.java))
            }
        }
        root.addView(managerButton, LinearLayout.LayoutParams(-1, dp(50)))

        val sectionTitle = TextView(this).apply {
            text = "历史组合组件·层叠模式标记点设置"
            textSize = 16f
            setTextColor(primary)
            setPadding(0, dp(22), 0, dp(6))
        }
        root.addView(sectionTitle)
        root.addView(TextView(this).apply {
            text = "以下两项只作用于历史组合组件的层叠模式，不影响标记打卡组合组件或其他组合组件。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(10))
        })

        val positionButton = Button(this).apply {
            text = "标记点垂直位置：${formatPosition(widgetPreferences.getHistoryStackMarkerPositionDp())} dp"
            setOnClickListener { showPositionDialog() }
        }
        root.addView(positionButton, LinearLayout.LayoutParams(-1, dp(48)))

        val colorButton = Button(this).apply {
            text = "标记点颜色来源：${colorSourceLabel()}"
            setOnClickListener {
                showColorSourceDialog {
                    text = "标记点颜色来源：${colorSourceLabel()}"
                }
            }
        }
        root.addView(colorButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(6)
        })
        setContentView(root)
    }

    private fun formatPosition(value: Float): String = String.format(java.util.Locale.US, "%.1f", value)

    private fun colorSourceLabel(): String =
        if (widgetPreferences.getHistoryStackMarkerColorSource() == 1) "标题颜色" else "项目颜色"

    private fun showPositionDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
            setText(formatPosition(widgetPreferences.getHistoryStackMarkerPositionDp()))
            selectAll()
            hint = "0.0–30.0"
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(4))
            addView(input, LinearLayout.LayoutParams(-1, dp(52)))
            addView(TextView(this@MultiHabitWidgetSettingsActivity).apply {
                text = "单位 dp，支持一位小数，范围 0.0–30.0。默认 1.0 dp。"
                textSize = 12f
                setPadding(0, dp(6), 0, 0)
            })
        }
        AlertDialog.Builder(this)
            .setTitle("设置历史组合组件标记点位置")
            .setView(panel)
            .setNegativeButton("取消", null)
            .setNeutralButton("恢复默认") { _, _ ->
                widgetPreferences.setHistoryStackMarkerPositionDp(1.0f)
                refreshHistoryStackWidgets()
                recreate()
            }
            .setPositiveButton("保存") { _, _ ->
                val value = input.text.toString().trim().toFloatOrNull()
                if (value == null || !value.isFinite() || value !in 0f..30f) {
                    Toast.makeText(this, "请输入 0.0 到 30.0 之间的数字", Toast.LENGTH_SHORT).show()
                } else {
                    val rounded = kotlin.math.round(value * 10f) / 10f
                    widgetPreferences.setHistoryStackMarkerPositionDp(rounded)
                    refreshHistoryStackWidgets()
                    recreate()
                }
            }
            .show()
    }

    private fun showColorSourceDialog(onChanged: () -> Unit) {
        val group = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(4))
        }
        val project = RadioButton(this).apply {
            id = ViewGroup.generateViewId()
            text = "根据项目颜色"
        }
        val title = RadioButton(this).apply {
            id = ViewGroup.generateViewId()
            text = "根据标题颜色"
        }
        group.addView(project)
        group.addView(title)
        if (widgetPreferences.getHistoryStackMarkerColorSource() == 1) title.isChecked = true else project.isChecked = true
        AlertDialog.Builder(this)
            .setTitle("选择历史组合组件标记点颜色")
            .setView(group)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                widgetPreferences.setHistoryStackMarkerColorSource(if (title.isChecked) 1 else 0)
                refreshHistoryStackWidgets()
                onChanged()
            }
            .show()
    }

    /** Refresh only HISTORY collection widgets whose saved display mode is STACK. */
    private fun refreshHistoryStackWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, HistoryWidgetProvider::class.java)
        val ids = manager.getAppWidgetIds(provider)
        ids.forEach { widgetId ->
            val habitIds = widgetPreferences.getHabitIdsFromWidgetId(widgetId)
            val mode = MultiWidgetDisplayMode.fromValue(widgetPreferences.getWidgetDisplayMode(widgetId))
            if (habitIds.size > 1 && mode == MultiWidgetDisplayMode.STACK) {
                manager.notifyAppWidgetViewDataChanged(
                    widgetId,
                    StackWidgetType.getStackWidgetAdapterViewId(StackWidgetType.HISTORY)
                )
            }
        }
    }
}
