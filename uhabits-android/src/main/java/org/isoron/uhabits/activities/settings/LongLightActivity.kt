package org.isoron.uhabits.activities.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import org.isoron.uhabits.longlight.KeepAliveController
import org.isoron.uhabits.longlight.KeepAlivePolicy
import org.isoron.uhabits.longlight.KeepAliveWidgetProvider
import org.isoron.uhabits.longlight.ColorPickerView

class LongLightActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var minutesInput: EditText
    private lateinit var palette: Palette
    private lateinit var widgetOpacityLabel: TextView
    private lateinit var widgetColorPreview: View
    private val widgetAppearancePrefs by lazy { getSharedPreferences("widget_appearance", MODE_PRIVATE) }
    private val defaultWidgetColor = Color.rgb(8, 15, 27)
    private var pendingMode: String? = null
    private var pendingDuration: Long = 0L
    private var pendingStop: Boolean = false
    private val actionButtons = linkedMapOf<String, Button>()

    private data class Palette(
        val background: Int,
        val surface: Int,
        val primary: Int,
        val secondary: Int,
        val hint: Int,
        val accent: Int,
        val accentText: Int,
        val statusOff: Int,
        val border: Int,
        val isLight: Boolean
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Migrate the earlier placeholder default without overwriting a user-selected color.
        if (widgetAppearancePrefs.getInt("color", defaultWidgetColor) == Color.rgb(13, 43, 91)) {
            widgetAppearancePrefs.edit().putInt("color", defaultWidgetColor).apply()
        }
        buildScreen()
        renderState()
    }

    override fun onResume() {
        super.onResume()
        if (Settings.System.canWrite(this)) {
            // Returning to the screen may update expiry/UI, but must not
            // reactivate a previous keep-awake session.
            KeepAliveController.expireIfNeeded(this)
            if (pendingStop) {
                pendingStop = false
                KeepAliveController.stop(this)
            } else {
                val mode = pendingMode
                if (mode != null) {
                    pendingMode = null
                    KeepAliveController.start(this, mode, pendingDuration)
                }
            }
        }
        renderState()
    }

    private fun resolvePalette(): Palette {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return if (night) Palette(
            background = Color.rgb(22, 24, 28),
            surface = Color.rgb(48, 52, 60),
            primary = Color.rgb(245, 247, 250),
            secondary = Color.rgb(190, 197, 207),
            hint = Color.rgb(155, 163, 175),
            accent = Color.rgb(255, 213, 79),
            accentText = Color.rgb(35, 35, 35),
            statusOff = Color.rgb(190, 197, 207),
            border = Color.rgb(75, 82, 94),
            isLight = false
        ) else Palette(
            background = Color.rgb(246, 247, 249),
            surface = Color.WHITE,
            primary = Color.rgb(35, 40, 48),
            secondary = Color.rgb(83, 91, 103),
            hint = Color.rgb(125, 133, 145),
            accent = Color.rgb(255, 213, 79),
            accentText = Color.rgb(45, 43, 35),
            statusOff = Color.rgb(92, 101, 113),
            border = Color.rgb(220, 224, 230),
            isLight = true
        )
    }

    private fun applySystemBars() {
        window.statusBarColor = palette.background
        window.navigationBarColor = palette.background
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            var flags = window.decorView.systemUiVisibility
            flags = if (palette.isLight) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                flags = if (palette.isLight) {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                } else {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                }
            }
            window.decorView.systemUiVisibility = flags
        }
    }

    private fun buildScreen() {
        palette = resolvePalette()
        applySystemBars()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(26), dp(22), dp(20))
            setBackgroundColor(palette.background)
        }
        val title = TextView(this).apply {
            text = "长亮"
            textSize = 28f
            setTextColor(palette.primary)
            gravity = Gravity.CENTER
        }
        root.addView(title, matchWrap())
        status = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(8))
        }
        root.addView(status, matchWrap())
        detail = TextView(this).apply {
            textSize = 14f
            setTextColor(palette.secondary)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(22))
        }
        root.addView(detail, matchWrap())

        addAction(root, "一直亮", "always") {
            activate(org.isoron.uhabits.longlight.KeepAlivePolicy.MODE_ALWAYS, 0L)
        }
        addAction(root, "10 分钟", "10m") {
            activate(KeepAlivePolicy.MODE_TIMER, 10L * 60_000L)
        }
        addAction(root, "30 分钟", "30m") {
            activate(KeepAlivePolicy.MODE_TIMER, 30L * 60_000L)
        }

        minutesInput = EditText(this).apply {
            hint = "自定义分钟数"
            setHintTextColor(palette.hint)
            setTextColor(palette.primary)
            textSize = 16f
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(palette.surface)
        }
        root.addView(minutesInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(12) })
        addAction(root, "开始定时", "custom") {
            val minutes = minutesInput.text.toString().toLongOrNull()
            if (minutes == null || minutes !in 1L..1440L) {
                Toast.makeText(this, "请输入 1–1440 分钟", Toast.LENGTH_SHORT).show()
            } else {
                activate(KeepAlivePolicy.MODE_TIMER, minutes * 60_000L)
            }
        }
        addAction(root, "关闭长亮", "off") {
            if (!Settings.System.canWrite(this)) {
                pendingStop = true
                requestWriteSettings(null, 0L)
            } else {
                KeepAliveController.stop(this)
                renderState()
            }
        }

        addAction(root, "添加桌面组件（1×1）") { pinWidget() }

        val permission = TextView(this).apply {
            text = "首次使用需要允许修改系统设置。长亮结束或手动关闭时，会恢复原来的屏幕休眠时间。"
            textSize = 12f
            setTextColor(palette.secondary)
            setPadding(0, dp(20), 0, dp(10))
        }
        root.addView(permission, matchWrap())
        val device = TextView(this).apply {
            text = deviceGuidance()
            textSize = 12f
            setTextColor(palette.hint)
        }
        root.addView(device, matchWrap())

        val screenOffSetting = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(18), 0, 0)
        }
        val screenOffSwitch = android.widget.Switch(this).apply {
            text = "熄屏自动关闭长亮"
            textSize = 15f
            setTextColor(palette.primary)
            isChecked = KeepAliveController.autoStopOnScreenOff(this@LongLightActivity)
            setOnCheckedChangeListener { _, checked ->
                KeepAliveController.setAutoStopOnScreenOff(this@LongLightActivity, checked)
            }
        }
        screenOffSetting.addView(screenOffSwitch, matchWrap())
        val screenOffHint = TextView(this).apply {
            text = "开启后，按电源键熄屏或屏幕自动熄灭时，都会取消长亮；再次亮屏不会自动恢复。"
            textSize = 12f
            setTextColor(palette.secondary)
            setPadding(0, dp(5), 0, 0)
        }
        screenOffSetting.addView(screenOffHint, matchWrap())
        root.addView(screenOffSetting, matchWrap())

        // Desktop widget appearance settings (not the app screen background).
        val widgetAppearance = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(22), 0, dp(8))
        }
        val widgetAppearanceTitle = TextView(this).apply {
            text = "桌面组件底色"
            textSize = 16f
            setTextColor(palette.primary)
        }
        widgetAppearance.addView(widgetAppearanceTitle, matchWrap())
        widgetColorPreview = View(this).apply {
            setBackgroundColor(widgetBackgroundColorWithAlpha())
        }
        widgetAppearance.addView(widgetColorPreview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)
        ).apply { topMargin = dp(9) })
        val chooseWidgetColor = Button(this).apply {
            text = "选择组件颜色"
            textSize = 14f
            backgroundTintList = ColorStateList.valueOf(palette.surface)
            setTextColor(palette.primary)
            setOnClickListener { showWidgetColorPicker() }
        }
        widgetAppearance.addView(chooseWidgetColor, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(7) })
        widgetOpacityLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.secondary)
            setPadding(0, dp(9), 0, dp(3))
        }
        widgetAppearance.addView(widgetOpacityLabel, matchWrap())
        val widgetOpacitySeek = SeekBar(this).apply {
            max = 100
            progress = widgetAppearancePrefs.getInt("opacity", 80).coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    widgetAppearancePrefs.edit().putInt("opacity", progress).apply()
                    updateWidgetAppearance()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        widgetAppearance.addView(widgetOpacitySeek, matchWrap())
        val resetWidgetColor = Button(this).apply {
            text = "恢复默认颜色"
            textSize = 14f
            backgroundTintList = ColorStateList.valueOf(palette.surface)
            setTextColor(palette.primary)
            setOnClickListener {
                widgetAppearancePrefs.edit().putInt("color", defaultWidgetColor).putInt("opacity", 80).apply()
                widgetOpacitySeek.progress = 80
                updateWidgetAppearance()
            }
        }
        widgetAppearance.addView(resetWidgetColor, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(5) })
        root.addView(widgetAppearance, matchWrap())
        updateWidgetAppearance()
        // The appearance controls are below the main actions; make the page scrollable
        // so they remain reachable on compact phone screens.
        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(root, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        setContentView(scroll)
    }

    private fun widgetBackgroundColorWithAlpha(): Int {
        val color = widgetAppearancePrefs.getInt("color", defaultWidgetColor)
        val opacity = widgetAppearancePrefs.getInt("opacity", 80).coerceIn(0, 100)
        return Color.argb((opacity * 255 / 100), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun showWidgetColorPicker() {
        val initial = widgetAppearancePrefs.getInt("color", defaultWidgetColor)
        val dialogPreview = View(this).apply {
            setBackgroundColor(Color.argb(
                widgetAppearancePrefs.getInt("opacity", 80).coerceIn(0, 100) * 255 / 100,
                Color.red(initial), Color.green(initial), Color.blue(initial)
            ))
        }
        val picker = org.isoron.uhabits.longlight.ColorPickerView(this, initial) { color ->
            dialogPreview.setBackgroundColor(Color.argb(
                widgetAppearancePrefs.getInt("opacity", 80).coerceIn(0, 100) * 255 / 100,
                Color.red(color), Color.green(color), Color.blue(color)
            ))
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)) }
        val dialogContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
            setBackgroundColor(palette.background)
            addView(dialogPreview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))
            addView(picker)
        }
        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(TextView(this).apply {
                text = "选择桌面组件颜色"
                textSize = 20f
                setTextColor(palette.primary)
                setPadding(dp(20), dp(16), dp(20), dp(8))
                setBackgroundColor(palette.background)
            })
            .setView(dialogContent)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                widgetAppearancePrefs.edit().putInt("color", picker.selectedColor()).apply()
                updateWidgetAppearance()
            }
            .create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(ColorDrawable(palette.background))
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                setTextColor(palette.accent)
                backgroundTintList = ColorStateList.valueOf(palette.background)
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
                setTextColor(palette.secondary)
                backgroundTintList = ColorStateList.valueOf(palette.background)
            }
        }
        dialog.show()
    }

    private fun updateWidgetAppearance() {
        if (::widgetOpacityLabel.isInitialized) {
            widgetOpacityLabel.text = "透明度：${widgetAppearancePrefs.getInt("opacity", 80).coerceIn(0, 100)}%"
        }
        if (::widgetColorPreview.isInitialized) widgetColorPreview.setBackgroundColor(widgetBackgroundColorWithAlpha())
        KeepAliveController.updateWidget(this)
    }
    private fun pinWidget() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val manager = getSystemService(android.appwidget.AppWidgetManager::class.java)
            val provider = android.content.ComponentName(this, org.isoron.uhabits.longlight.KeepAliveWidgetProvider::class.java)
            if (manager.isRequestPinAppWidgetSupported) {
                val accepted = manager.requestPinAppWidget(provider, null, null)
                Toast.makeText(this, if (accepted) "已向桌面发送添加组件请求" else "请在桌面组件列表中手动添加长亮 1×1 组件", Toast.LENGTH_LONG).show()
                return
            }
        }
        Toast.makeText(this, "请长按桌面空白处，打开窗口小工具，选择长亮 1×1 组件。", Toast.LENGTH_LONG).show()
    }

    private fun addAction(root: LinearLayout, label: String, selectionKey: String? = null, action: () -> Unit) {
        val button = Button(this).apply {
            text = label
            textSize = 16f
            backgroundTintList = ColorStateList.valueOf(palette.surface)
            setTextColor(palette.primary)
            setOnClickListener { action() }
        }
        if (selectionKey != null) actionButtons[selectionKey] = button
        root.addView(button, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(7) })
    }

    private fun updateActionSelection(mode: String) {
        val selected = when (mode) {
            KeepAlivePolicy.MODE_ALWAYS -> "always"
            KeepAlivePolicy.MODE_TIMER -> when (KeepAliveController.lastDurationMillis(this)) {
                10L * 60_000L -> "10m"
                30L * 60_000L -> "30m"
                else -> "custom"
            }
            else -> "off"
        }
        actionButtons.forEach { (key, button) ->
            val isSelected = key == selected
            button.backgroundTintList = ColorStateList.valueOf(
                if (isSelected) palette.accent else palette.surface
            )
            button.setTextColor(if (isSelected) palette.accentText else palette.primary)
        }
    }

    private fun activate(mode: String, duration: Long) {
        if (!Settings.System.canWrite(this)) {
            requestWriteSettings(mode, duration)
            return
        }
        if (KeepAliveController.start(this, mode, duration)) {
            Toast.makeText(this, "已开启", Toast.LENGTH_SHORT).show()
            renderState()
        } else {
            Toast.makeText(this, "未能开启，请检查系统设置权限", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestWriteSettings(mode: String?, duration: Long) {
        pendingMode = mode
        pendingDuration = duration
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun renderState() {
        if (!::status.isInitialized) return
        val mode = KeepAliveController.mode(this)
        val active = mode != KeepAlivePolicy.MODE_OFF
        status.text = if (active) "● 常亮中" else "○ 已关闭"
        status.setTextColor(if (active) palette.primary else palette.statusOff)
        detail.text = when (mode) {
            KeepAlivePolicy.MODE_ALWAYS -> "模式：一直亮"
            KeepAlivePolicy.MODE_TIMER -> {
                val left = (KeepAliveController.endAt(this) - System.currentTimeMillis()).coerceAtLeast(0L)
                val mins = (left + 59_999L) / 60_000L
                "定时剩余：${mins} 分钟"
            }
            else -> if (Settings.System.canWrite(this)) "当前未开启" else "请先授权修改系统设置"
        }
        updateActionSelection(mode)
        KeepAliveController.updateWidget(this)
    }

    private fun deviceGuidance(): String {
        val brand = (android.os.Build.BRAND + " " + android.os.Build.MANUFACTURER)
            .lowercase(Locale.ROOT)
        return when {
            brand.contains("huawei") || brand.contains("华为") ->
                "华为设备：若系统提前限制后台闹钟，请在应用启动管理中允许长亮自启动。"
            brand.contains("honor") || brand.contains("荣耀") ->
                "荣耀设备：若定时恢复延迟，请在应用启动管理中允许长亮后台运行。"
            brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("小米") ->
                "小米设备：若定时恢复延迟，请允许自启动并关闭长亮的省电限制。"
            brand.contains("oppo") || brand.contains("realme") || brand.contains("一加") ->
                "OPPO 系设备：若定时恢复延迟，请允许自启动并允许后台活动。"
            brand.contains("vivo") || brand.contains("iqoo") ->
                "vivo 系设备：若定时恢复延迟，请允许自启动并允许后台高耗电运行。"
            else -> "如系统省电策略导致定时恢复延迟，可在系统设置中允许长亮后台运行。"
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )
}
