package com.shizi.changliang

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var minutesInput: EditText
    private var pendingMode: String? = null
    private var pendingDuration: Long = 0L
    private var pendingStop: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        renderState()
    }

    override fun onResume() {
        super.onResume()
        if (Settings.System.canWrite(this)) {
            KeepAliveController.refreshOrExpire(this)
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

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(26), dp(22), dp(20))
            setBackgroundColor(Color.rgb(22, 24, 28))
        }
        val title = TextView(this).apply {
            text = "长亮"
            textSize = 28f
            setTextColor(Color.WHITE)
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
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(22))
        }
        root.addView(detail, matchWrap())

        addAction(root, "一直亮", Color.rgb(255, 213, 79)) {
            activate(KeepAlivePolicy.MODE_ALWAYS, 0L)
        }
        addAction(root, "10 分钟", Color.WHITE) {
            activate(KeepAlivePolicy.MODE_TIMER, 10L * 60_000L)
        }
        addAction(root, "30 分钟", Color.WHITE) {
            activate(KeepAlivePolicy.MODE_TIMER, 30L * 60_000L)
        }

        minutesInput = EditText(this).apply {
            hint = "自定义分钟数"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 16f
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(Color.rgb(48, 51, 57))
        }
        root.addView(minutesInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(12) })
        addAction(root, "开始定时", Color.WHITE) {
            val minutes = minutesInput.text.toString().toLongOrNull()
            if (minutes == null || minutes !in 1L..1440L) {
                Toast.makeText(this, "请输入 1–1440 分钟", Toast.LENGTH_SHORT).show()
            } else {
                activate(KeepAlivePolicy.MODE_TIMER, minutes * 60_000L)
            }
        }
        addAction(root, "关闭长亮", Color.LTGRAY) {
            if (!Settings.System.canWrite(this)) {
                pendingStop = true
                requestWriteSettings(null, 0L)
            } else {
                KeepAliveController.stop(this)
                renderState()
            }
        }

        val permission = TextView(this).apply {
            text = "首次使用需要允许修改系统设置。长亮结束或手动关闭时，会恢复原来的屏幕休眠时间。"
            textSize = 12f
            setTextColor(Color.rgb(170, 175, 185))
            setPadding(0, dp(20), 0, dp(10))
        }
        root.addView(permission, matchWrap())
        val device = TextView(this).apply {
            text = deviceGuidance()
            textSize = 12f
            setTextColor(Color.rgb(145, 155, 170))
        }
        root.addView(device, matchWrap())
        setContentView(root)
    }

    private fun addAction(root: LinearLayout, label: String, textColor: Int, action: () -> Unit) {
        val button = Button(this).apply {
            text = label
            setTextColor(textColor)
            textSize = 16f
            setOnClickListener { action() }
        }
        root.addView(button, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(7) })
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
        status.setTextColor(if (active) Color.rgb(255, 213, 79) else Color.LTGRAY)
        detail.text = when (mode) {
            KeepAlivePolicy.MODE_ALWAYS -> "模式：一直亮"
            KeepAlivePolicy.MODE_TIMER -> {
                val left = (KeepAliveController.endAt(this) - System.currentTimeMillis()).coerceAtLeast(0L)
                val mins = (left + 59_999L) / 60_000L
                "定时剩余：${mins} 分钟"
            }
            else -> if (Settings.System.canWrite(this)) "当前未开启" else "请先授权修改系统设置"
        }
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