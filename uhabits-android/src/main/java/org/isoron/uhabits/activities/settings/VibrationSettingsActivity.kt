package org.isoron.uhabits.activities.settings

import org.isoron.uhabits.R

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Dedicated settings page for the click counter's vibration feedback. */
class VibrationSettingsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("click_counter_v1", Context.MODE_PRIVATE) }
    private var intensity = 180
    private var limitDurationTenths = 10
    private lateinit var valueLabel: TextView
    private lateinit var durationLabel: TextView
    private var darkMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        darkMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        title = "振动设置"
        intensity = prefs.getInt("vibration_intensity", 180).coerceIn(0, 255)
        limitDurationTenths = (prefs.getInt("vibration_limit_duration_ms", 1000) / 100).coerceIn(1, 50)

        val background = if (darkMode) Color.rgb(18, 18, 18) else Color.rgb(250, 250, 250)
        val primaryText = if (darkMode) Color.rgb(245, 245, 245) else Color.rgb(30, 30, 30)
        val secondaryText = if (darkMode) Color.rgb(185, 185, 185) else Color.rgb(105, 105, 105)
        val accent = if (darkMode) Color.rgb(187, 134, 252) else Color.rgb(103, 58, 183)

        window.statusBarColor = background
        window.navigationBarColor = background
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (darkMode) 0 else
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(10))
            setBackgroundColor(background)
        }
        // Keep the current page compact while allowing future settings to scroll.
        val root = android.widget.ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(background)
            addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val titleView = TextView(this).apply {
            text = "振动设置"
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(primaryText)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(5))
        }
        val heading = TextView(this).apply {
            text = "振动强度"
            textSize = 14.5f
            setTextColor(primaryText)
        }
        valueLabel = TextView(this).apply {
            textSize = 12.5f
            setTextColor(secondaryText)
            setPadding(0, dp(4), 0, 0)
            text = "强度：$intensity / 255"
        }
        val seekBar = SeekBar(this).apply {
            max = 255
            progress = intensity
            contentDescription = "振动强度"
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(if (darkMode) Color.rgb(75, 75, 75) else Color.rgb(210, 210, 210))
            thumbTintList = ColorStateList.valueOf(accent)
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                intensity = progress
                valueLabel.text = "强度：$progress / 255"
                // Deliberately no vibration while dragging; persist the selected value only.
                if (fromUser) prefs.edit().putInt("vibration_intensity", progress).apply()
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        val durationHeading = TextView(this).apply {
            text = "达到计数上限时的振动时长"
            textSize = 14.5f
            setTextColor(primaryText)
            setPadding(0, dp(9), 0, 0)
        }
        durationLabel = TextView(this).apply {
            textSize = 12.5f
            setTextColor(secondaryText)
            setPadding(0, dp(6), 0, dp(2))
            text = "时长：${"%.1f".format(limitDurationTenths / 10f)} 秒"
        }
        val durationBar = SeekBar(this).apply {
            max = 49
            progress = limitDurationTenths - 1
            contentDescription = "达到计数上限时的振动时长"
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(if (darkMode) Color.rgb(75, 75, 75) else Color.rgb(210, 210, 210))
            thumbTintList = ColorStateList.valueOf(accent)
        }
        durationBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                limitDurationTenths = progress + 1
                val seconds = limitDurationTenths / 10f
                durationLabel.text = "时长：${"%.1f".format(seconds)} 秒"
                if (fromUser) prefs.edit().putInt("vibration_limit_duration_ms", limitDurationTenths * 100).apply()
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        val hint = TextView(this).apply {
            text = "拖动滑块调整强度，调节过程中不会振动。"
            textSize = 11f
            setTextColor(secondaryText)
            setPadding(0, dp(3), 0, dp(7))
        }
        val testButton = Button(this).apply {
            text = "测试振动"
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(accent)
            setOnClickListener { testVibration() }
        }

        content.addView(titleView, matchWidthWrap())
        content.addView(heading, matchWidthWrap())
        content.addView(valueLabel, matchWidthWrap())
        content.addView(seekBar, matchWidthWrap())
        content.addView(durationHeading, matchWidthWrap())
        content.addView(durationLabel, matchWidthWrap())
        content.addView(durationBar, matchWidthWrap())
        content.addView(hint, matchWidthWrap())
        content.addView(testButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        setContentView(root)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.counter_close_enter, R.anim.counter_close_exit)
    }

    private fun testVibration() {
        if (!prefs.getBoolean("vibration_enabled", true)) {
            Toast.makeText(this, "请先在计数器页面开启振动", Toast.LENGTH_SHORT).show()
            return
        }
        if (intensity <= 0) {
            Toast.makeText(this, "当前振动强度为 0", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            @Suppress("DEPRECATION")
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= 26) {
                if (vibrator.hasAmplitudeControl()) {
                    vibrator.vibrate(VibrationEffect.createOneShot(45L, intensity.coerceIn(1, 255)))
                } else {
                    // Fallback for devices that ignore amplitude: vary the test pulse length.
                    vibrator.vibrate((12L + intensity * 100L / 255L).coerceAtLeast(12L))
                }
            } else {
                vibrator.vibrate(45L)
            }
        }.onFailure {
            Toast.makeText(this, "当前设备无法执行振动测试", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun matchWidthWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
