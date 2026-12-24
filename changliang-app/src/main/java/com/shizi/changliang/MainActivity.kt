package com.shizi.changliang

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var minutesInput: EditText
    private lateinit var rootView: LinearLayout
    private var pendingMode: String? = null
    private var pendingDuration: Long = 0L
    private var pendingStop: Boolean = false

    private val prefs by lazy { getSharedPreferences("long_light_appearance", MODE_PRIVATE) }
    private val defaultBackgroundColor = Color.rgb(32, 37, 43)
    private val defaultBackgroundAlpha = 80
    private val backgroundColor: Int
        get() = prefs.getInt("background_color", defaultBackgroundColor)
    private val backgroundAlpha: Int
        get() = prefs.getInt("background_alpha", defaultBackgroundAlpha)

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
        rootView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(26), dp(22), dp(20))
        }
        val title = TextView(this).apply {
            text = "长亮"
            textSize = 28f
            gravity = Gravity.CENTER
        }
        rootView.addView(title, matchWrap())
        val appearance = Button(this).apply {
            text = "底色设置"
            textSize = 14f
            setOnClickListener { showBackgroundSettings() }
        }
        rootView.addView(appearance, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42)
        ).apply { topMargin = dp(8) })

        status = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(8))
        }
        rootView.addView(status, matchWrap())
        detail = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(22))
        }
        rootView.addView(detail, matchWrap())

        addAction(rootView, "一直亮", Color.rgb(255, 213, 79)) {
            activate(KeepAlivePolicy.MODE_ALWAYS, 0L)
        }
        addAction(rootView, "10 分钟", textColorForBackground()) {
            activate(KeepAlivePolicy.MODE_TIMER, 10L * 60_000L)
        }
        addAction(rootView, "30 分钟", textColorForBackground()) {
            activate(KeepAlivePolicy.MODE_TIMER, 30L * 60_000L)
        }

        minutesInput = EditText(this).apply {
            hint = "自定义分钟数"
            setHintTextColor(Color.GRAY)
            setTextColor(textColorForBackground())
            textSize = 16f
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(compositeColor(Color.rgb(48, 51, 57), 220))
        }
        rootView.addView(minutesInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(12) })
        addAction(rootView, "开始定时", textColorForBackground()) {
            val minutes = minutesInput.text.toString().toLongOrNull()
            if (minutes == null || minutes !in 1L..1440L) {
                Toast.makeText(this, "请输入 1–1440 分钟", Toast.LENGTH_SHORT).show()
            } else {
                activate(KeepAlivePolicy.MODE_TIMER, minutes * 60_000L)
            }
        }
        addAction(rootView, "关闭长亮", textColorForBackground()) {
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
            setPadding(0, dp(20), 0, dp(10))
        }
        rootView.addView(permission, matchWrap())
        val device = TextView(this).apply {
            text = deviceGuidance()
            textSize = 12f
        }
        rootView.addView(device, matchWrap())
        setContentView(rootView)
        applyBackground()
    }

    private fun showBackgroundSettings() {
        var selectedColor = backgroundColor
        var selectedAlpha = backgroundAlpha
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val colorLabel = TextView(this).apply {
            text = "选择底色"
            textSize = 15f
        }
        content.addView(colorLabel)

        // Continuous color field: drag the selector anywhere on the gradient.
        val picker = object : View(this) {
            private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            private var bitmap: Bitmap? = null
            private var markerX = 0.5f
            private var markerY = 0.5f

            init {
                val hsv = FloatArray(3)
                val r = Color.red(selectedColor) / 255f
                val g = Color.green(selectedColor) / 255f
                val b = Color.blue(selectedColor) / 255f
                Color.RGBToHSV((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), hsv)
                markerX = hsv[0] / 360f
                markerY = 1f - hsv[1]
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                if (w <= 0 || h <= 0) return
                val pixels = IntArray(w * h)
                val hsv = FloatArray(3)
                hsv[2] = 1f
                for (y in 0 until h) {
                    hsv[1] = 1f - y.toFloat() / (h - 1).coerceAtLeast(1)
                    for (x in 0 until w) {
                        hsv[0] = x.toFloat() / (w - 1).coerceAtLeast(1) * 360f
                        pixels[y * w + x] = Color.HSVToColor(hsv)
                    }
                }
                bitmap = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            }

            fun setSelectedColor(color: Int) {
                val hsv = FloatArray(3)
                Color.colorToHSV(color, hsv)
                markerX = hsv[0] / 360f
                markerY = 1f - hsv[1]
                selectedColor = color
                invalidate()
            }

            private fun updateFromTouch(x: Float, y: Float) {
                markerX = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                markerY = (y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                val hsv = floatArrayOf(markerX * 360f, 1f - markerY, 1f)
                selectedColor = Color.HSVToColor(hsv)
                invalidate()
            }

            override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE,
                    android.view.MotionEvent.ACTION_UP -> {
                        updateFromTouch(event.x, event.y)
                        return true
                    }
                }
                return true
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                bitmap?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) }
                val x = markerX * width
                val y = markerY * height
                markerPaint.style = Paint.Style.STROKE
                markerPaint.strokeWidth = dp(2).toFloat()
                markerPaint.color = Color.BLACK
                canvas.drawCircle(x, y, dp(10).toFloat(), markerPaint)
                markerPaint.color = Color.WHITE
                canvas.drawCircle(x, y, dp(8).toFloat(), markerPaint)
            }
        }
        content.addView(picker, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(180)
        ).apply { topMargin = dp(8) })

        val alphaTitle = TextView(this).apply {
            text = "透明度：$selectedAlpha%（100% 为完全不透明）"
            textSize = 14f
            setPadding(0, dp(12), 0, dp(2))
        }
        content.addView(alphaTitle)
        val alphaSeek = SeekBar(this).apply {
            max = 100
            progress = selectedAlpha
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    selectedAlpha = progress
                    alphaTitle.text = "透明度：$selectedAlpha%（100% 为完全不透明）"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        content.addView(alphaSeek)

        val reset = Button(this).apply {
            text = "恢复默认"
            setOnClickListener {
                selectedColor = defaultBackgroundColor
                selectedAlpha = defaultBackgroundAlpha
                picker.setSelectedColor(defaultBackgroundColor)
                alphaSeek.progress = selectedAlpha
                alphaTitle.text = "透明度：$selectedAlpha%（100% 为完全不透明）"
            }
        }
        content.addView(reset, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(8) })

        AlertDialog.Builder(this)
            .setTitle("底色设置")
            .setView(content)
            .setNegativeButton("取消", null)
            .setPositiveButton("应用") { _, _ ->
                prefs.edit()
                    .putInt("background_color", selectedColor)
                    .putInt("background_alpha", selectedAlpha)
                    .apply()
                applyBackground()
            }
            .show()
    }

    private fun applyBackground() {
        if (!::rootView.isInitialized) return
        val effective = compositeColor(backgroundColor, backgroundAlpha * 255 / 100)
        rootView.setBackgroundColor(effective)
        val textColor = if (luminance(effective) > 0.55) Color.BLACK else Color.WHITE
        status.setTextColor(if (status.text.toString().contains("常亮中")) Color.rgb(120, 75, 0) else textColor)
        detail.setTextColor(textColor)
        for (i in 0 until rootView.childCount) {
            val child = rootView.getChildAt(i)
            if (child is Button) {
                // Keep the "一直亮" action's existing warm-yellow emphasis.
                child.setTextColor(if (i == 4) Color.rgb(255, 213, 79) else textColor)
            } else if (child is TextView && child !== status && child !== detail) {
                child.setTextColor(textColor)
            }
        }
        if (::minutesInput.isInitialized) minutesInput.setTextColor(textColor)
    }

    private fun compositeColor(foreground: Int, alpha: Int): Int {
        val a = alpha.coerceIn(0, 255) / 255f
        val base = Color.rgb(22, 24, 28)
        fun mix(f: Int, b: Int) = (f * a + b * (1f - a)).toInt().coerceIn(0, 255)
        return Color.rgb(
            mix(Color.red(foreground), Color.red(base)),
            mix(Color.green(foreground), Color.green(base)),
            mix(Color.blue(foreground), Color.blue(base))
        )
    }

    private fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val v = value / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(Color.red(color)) +
            0.7152 * channel(Color.green(color)) +
            0.0722 * channel(Color.blue(color))
    }

    private fun textColorForBackground(): Int {
        val effective = compositeColor(backgroundColor, backgroundAlpha * 255 / 100)
        return if (luminance(effective) > 0.55) Color.BLACK else Color.WHITE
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
        status.setTextColor(if (active) Color.rgb(255, 213, 79) else textColorForBackground())
        detail.text = when (mode) {
            KeepAlivePolicy.MODE_ALWAYS -> "模式：一直亮"
            KeepAlivePolicy.MODE_TIMER -> {
                val left = (KeepAliveController.endAt(this) - System.currentTimeMillis()).coerceAtLeast(0L)
                val mins = (left + 59_999L) / 60_000L
                "定时剩余：${mins} 分钟"
            }
            else -> if (Settings.System.canWrite(this)) "当前未开启" else "请先授权修改系统设置"
        }
        applyBackground()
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