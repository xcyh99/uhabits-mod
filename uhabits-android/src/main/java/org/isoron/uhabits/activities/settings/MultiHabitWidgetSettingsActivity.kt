package org.isoron.uhabits.activities.settings

import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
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
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.MultiWidgetDisplayMode
import org.isoron.uhabits.widgets.StackWidgetType
import java.util.Locale
import kotlin.math.round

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

        root.addView(TextView(this).apply {
            text = "历史组合组件"
            textSize = 16f
            setTextColor(primary)
            setPadding(0, dp(22), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "标记点垂直位置（dp）"
            textSize = 14f
            setTextColor(primary)
        })
        val positionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        val positionInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            textSize = 16f
            setText(formatPosition(widgetPreferences.getHistoryStackMarkerPositionDp()))
            hint = "0.0–30.0"
            setSelectAllOnFocus(true)
        }
        positionRow.addView(positionInput, LinearLayout.LayoutParams(dp(112), dp(48)))
        positionRow.addView(TextView(this).apply {
            text = "  dp（支持一位小数，默认 6.0）"
            textSize = 12f
            setTextColor(secondary)
        })
        root.addView(positionRow)

        var lastSavedPosition = widgetPreferences.getHistoryStackMarkerPositionDp()
        val saveHandler = Handler(Looper.getMainLooper())
        fun savePosition(normalizeText: Boolean = false) {
            val raw = positionInput.text.toString().trim().toFloatOrNull()
            if (raw == null || !raw.isFinite() || raw !in 0f..30f) {
                if (normalizeText) positionInput.error = "请输入 0.0–30.0"
                return
            }
            val value = round(raw * 10f) / 10f
            positionInput.error = null
            if (value != lastSavedPosition) {
                widgetPreferences.setHistoryStackMarkerPositionDp(value)
                lastSavedPosition = value
                refreshHistoryStackWidgets()
            }
            if (normalizeText) {
                val formatted = formatPosition(value)
                if (positionInput.text.toString() != formatted) {
                    positionInput.setText(formatted)
                    positionInput.setSelection(formatted.length)
                }
            }
        }
        val delayedSave = Runnable { savePosition() }
        positionInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                saveHandler.removeCallbacks(delayedSave)
                saveHandler.postDelayed(delayedSave, 400L)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        positionInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveHandler.removeCallbacks(delayedSave)
                savePosition(normalizeText = true)
                positionInput.clearFocus()
                true
            } else false
        }
        positionInput.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                saveHandler.removeCallbacks(delayedSave)
                savePosition(normalizeText = true)
            }
        }

        root.addView(TextView(this).apply {
            text = "标记点颜色来源"
            textSize = 14f
            setTextColor(primary)
            setPadding(0, dp(6), 0, dp(4))
        })
        val colorGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val project = RadioButton(this).apply {
            id = View.generateViewId()
            text = "根据项目颜色"
            textSize = 14f
        }
        val titleColor = RadioButton(this).apply {
            id = View.generateViewId()
            text = "根据标题颜色"
            textSize = 14f
        }
        colorGroup.addView(project)
        colorGroup.addView(titleColor)
        val initialSource = widgetPreferences.getHistoryStackMarkerColorSource()
        colorGroup.check(if (initialSource == 1) titleColor.id else project.id)
        colorGroup.setOnCheckedChangeListener { _, checkedId ->
            val newSource = if (checkedId == titleColor.id) 1 else 0
            if (newSource != widgetPreferences.getHistoryStackMarkerColorSource()) {
                widgetPreferences.setHistoryStackMarkerColorSource(newSource)
                refreshHistoryStackWidgets()
            }
        }
        root.addView(colorGroup)

        root.addView(TextView(this).apply {
            text = "标记组合组件·层叠模式标记点设置"
            textSize = 16f
            setTextColor(primary)
            setPadding(0, dp(22), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "标记点垂直位置（dp）"
            textSize = 14f
            setTextColor(primary)
        })
        val checkmarkPositionInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            textSize = 16f
            setText(formatPosition(widgetPreferences.getCheckmarkStackMarkerPositionDp()))
            hint = "0.0–30.0"
            setSelectAllOnFocus(true)
        }
        root.addView(checkmarkPositionInput, LinearLayout.LayoutParams(dp(112), dp(48)))
        var lastSavedCheckmarkPosition = widgetPreferences.getCheckmarkStackMarkerPositionDp()
        val checkmarkSaveHandler = Handler(Looper.getMainLooper())
        fun saveCheckmarkPosition(normalizeText: Boolean = false) {
            val raw = checkmarkPositionInput.text.toString().trim().toFloatOrNull()
            if (raw == null || !raw.isFinite() || raw !in 0f..30f) {
                if (normalizeText) checkmarkPositionInput.error = "请输入 0.0–30.0"
                return
            }
            val value = round(raw * 10f) / 10f
            checkmarkPositionInput.error = null
            if (value != lastSavedCheckmarkPosition) {
                widgetPreferences.setCheckmarkStackMarkerPositionDp(value)
                lastSavedCheckmarkPosition = value
                refreshCheckmarkStackWidgets()
            }
            if (normalizeText) {
                val formatted = formatPosition(value)
                if (checkmarkPositionInput.text.toString() != formatted) {
                    checkmarkPositionInput.setText(formatted)
                    checkmarkPositionInput.setSelection(formatted.length)
                }
            }
        }
        val delayedCheckmarkSave = Runnable { saveCheckmarkPosition() }
        checkmarkPositionInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                checkmarkSaveHandler.removeCallbacks(delayedCheckmarkSave)
                checkmarkSaveHandler.postDelayed(delayedCheckmarkSave, 400L)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        checkmarkPositionInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                checkmarkSaveHandler.removeCallbacks(delayedCheckmarkSave)
                saveCheckmarkPosition(normalizeText = true)
                checkmarkPositionInput.clearFocus()
                true
            } else false
        }
        checkmarkPositionInput.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                checkmarkSaveHandler.removeCallbacks(delayedCheckmarkSave)
                saveCheckmarkPosition(normalizeText = true)
            }
        }

        fun addCheckmarkColorSourceGroup(label: String, initialSource: Int, onSave: (Int) -> Unit) {
            root.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(primary)
                setPadding(0, dp(8), 0, dp(4))
            })
            val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
            val projectOption = RadioButton(this).apply {
                id = View.generateViewId()
                text = "根据项目颜色"
                textSize = 14f
            }
            val titleOption = RadioButton(this).apply {
                id = View.generateViewId()
                text = "根据标题颜色"
                textSize = 14f
            }
            group.addView(projectOption)
            group.addView(titleOption)
            group.check(if (initialSource == 0) projectOption.id else titleOption.id)
            group.setOnCheckedChangeListener { _, checkedId ->
                onSave(if (checkedId == titleOption.id) 1 else 0)
            }
            root.addView(group)
        }
        addCheckmarkColorSourceGroup("未打卡标记点颜色来源", widgetPreferences.getCheckmarkStackUnmarkedMarkerColorSource()) { source ->
            if (source != widgetPreferences.getCheckmarkStackUnmarkedMarkerColorSource()) {
                widgetPreferences.setCheckmarkStackUnmarkedMarkerColorSource(source)
                refreshCheckmarkStackWidgets()
            }
        }
        addCheckmarkColorSourceGroup("已打卡标记点颜色来源", widgetPreferences.getCheckmarkStackCompletedMarkerColorSource()) { source ->
            if (source != widgetPreferences.getCheckmarkStackCompletedMarkerColorSource()) {
                widgetPreferences.setCheckmarkStackCompletedMarkerColorSource(source)
                refreshCheckmarkStackWidgets()
            }
        }
        setContentView(root)
    }

    private fun formatPosition(value: Float): String = String.format(Locale.US, "%.1f", value)

    /** Refresh only CHECKMARK collection widgets whose saved display mode is STACK. */
    private fun refreshCheckmarkStackWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, CheckmarkWidgetProvider::class.java)
        manager.getAppWidgetIds(provider).forEach { widgetId ->
            val habitIds = widgetPreferences.getHabitIdsFromWidgetId(widgetId)
            val mode = MultiWidgetDisplayMode.fromValue(widgetPreferences.getWidgetDisplayMode(widgetId))
            if (habitIds.size > 1 && mode == MultiWidgetDisplayMode.STACK) {
                manager.notifyAppWidgetViewDataChanged(
                    widgetId,
                    StackWidgetType.getStackWidgetAdapterViewId(StackWidgetType.CHECKMARK)
                )
            }
        }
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
