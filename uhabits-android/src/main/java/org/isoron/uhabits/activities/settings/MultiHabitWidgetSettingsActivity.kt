package org.isoron.uhabits.activities.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.MultiWidgetDisplayMode
import org.isoron.uhabits.widgets.StackMarkerPositionSettings
import org.isoron.uhabits.widgets.StackWidgetType

class MultiHabitWidgetSettingsActivity : AppCompatActivity() {
    private val density by lazy { resources.displayMetrics.density }
    private fun dp(value: Int) = (value * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "组合组件设置"
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val backgroundColor = if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val textColor = if (dark) Color.WHITE else Color.BLACK
        val secondaryColor = if (dark) Color.LTGRAY else Color.DKGRAY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(backgroundColor)
        }

        val managerButton = Button(this).apply {
            text = "桌面组合组件管理"
            setOnClickListener {
                startActivity(Intent(this@MultiHabitWidgetSettingsActivity, MultiHabitWidgetManagementActivity::class.java))
            }
        }
        root.addView(managerButton, LinearLayout.LayoutParams(-1, dp(50)))

        root.addView(TextView(this).apply {
            text = "层叠模式标记小点设置"
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(dp(2), dp(24), dp(2), dp(6))
        })
        root.addView(TextView(this).apply {
            text = "分别调整两类组合组件在层叠模式下的小点垂直位置，单位 dp，支持 0.1dp 微调，范围 0～30dp。"
            textSize = 13f
            setTextColor(secondaryColor)
            setPadding(dp(2), 0, dp(2), dp(12))
        })

        addPositionSetting(
            root = root,
            dark = dark,
            title = "历史组合组件·层叠模式标记小点垂直位置",
            key = StackMarkerPositionSettings.KEY_HISTORY,
            defaultValue = StackMarkerPositionSettings.DEFAULT_HISTORY_DP,
            providerClass = HistoryWidgetProvider::class.java,
            widgetType = StackWidgetType.HISTORY
        )
        addPositionSetting(
            root = root,
            dark = dark,
            title = "标记打卡组合组件·层叠模式标记小点垂直位置",
            key = StackMarkerPositionSettings.KEY_CHECKMARK,
            defaultValue = StackMarkerPositionSettings.DEFAULT_CHECKMARK_DP,
            providerClass = CheckmarkWidgetProvider::class.java,
            widgetType = StackWidgetType.CHECKMARK
        )

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun addPositionSetting(
        root: LinearLayout,
        dark: Boolean,
        title: String,
        key: String,
        defaultValue: Float,
        providerClass: Class<*>,
        widgetType: StackWidgetType
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (dark) Color.rgb(45, 48, 55) else Color.WHITE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(70, 74, 82) else Color.rgb(230, 233, 238))
            }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
        })
        val preferences = PreferenceManager.getDefaultSharedPreferences(this)
        val edit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
            textSize = 16f
            setText(preferences.getFloat(key, defaultValue).coerceIn(
                StackMarkerPositionSettings.MIN_DP,
                StackMarkerPositionSettings.MAX_DP
            ).let { formatDp(it) })
            hint = "输入 0～30，例如 6.2"
            setSelectAllOnFocus(true)
        }
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(edit, LinearLayout.LayoutParams(0, dp(52), 1f))
            addView(TextView(this@MultiHabitWidgetSettingsActivity).apply {
                text = "dp"
                textSize = 14f
                setTextColor(if (dark) Color.LTGRAY else Color.DKGRAY)
                setPadding(dp(8), 0, 0, 0)
            })
        }
        card.addView(inputRow)
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        buttons.addView(Button(this).apply {
            text = "保存"
            setOnClickListener {
                val raw = edit.text.toString().trim()
                val value = raw.toFloatOrNull()
                val hasAtMostOneDecimal = !raw.contains('.') || raw.substringAfter('.').length == 1
                if (value == null || value !in StackMarkerPositionSettings.MIN_DP..StackMarkerPositionSettings.MAX_DP ||
                    !hasAtMostOneDecimal || raw.substringAfter('.', "").any { !it.isDigit() }) {
                    Toast.makeText(this@MultiHabitWidgetSettingsActivity, "请输入 0～30 之间的数值，最多保留一位小数。", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                preferences.edit().putFloat(key, value).apply()
                edit.setText(formatDp(value))
                refreshStackWidgets(providerClass, widgetType)
                Toast.makeText(this@MultiHabitWidgetSettingsActivity, "位置已保存，桌面组件正在刷新。", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        buttons.addView(Button(this).apply {
            text = "恢复默认值"
            setOnClickListener {
                preferences.edit().remove(key).apply()
                edit.setText(formatDp(defaultValue))
                refreshStackWidgets(providerClass, widgetType)
                Toast.makeText(this@MultiHabitWidgetSettingsActivity, "已恢复默认位置。", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(8) })
        card.addView(buttons)
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })
    }

    private fun formatDp(value: Float): String {
        return if (value % 1f == 0f) value.toInt().toString() else String.format(java.util.Locale.US, "%.1f", value)
    }

    private fun refreshStackWidgets(providerClass: Class<*>, widgetType: StackWidgetType) {
        val app = application as HabitsApplication
        val widgetPreferences = app.component.widgetPreferences
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, providerClass))
        val adapterViewId = StackWidgetType.getCollectionAdapterViewId(MultiWidgetDisplayMode.STACK, widgetType)
        ids.forEach { widgetId ->
            val isStackCollection = widgetPreferences.getHabitIdsFromWidgetId(widgetId).size > 1 &&
                MultiWidgetDisplayMode.fromValue(widgetPreferences.getWidgetDisplayMode(widgetId)) ==
                MultiWidgetDisplayMode.STACK
            if (isStackCollection) {
                manager.notifyAppWidgetViewDataChanged(widgetId, adapterViewId)
            }
        }
    }
}
