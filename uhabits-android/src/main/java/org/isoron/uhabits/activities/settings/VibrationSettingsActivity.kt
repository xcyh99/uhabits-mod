package org.isoron.uhabits.activities.settings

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
    private lateinit var valueLabel: TextView
    private var darkMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        darkMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        title = "振动设置"
        intensity = prefs.getInt("vibration_intensity", 180).coerceIn(0, 255)

        val background = if (darkMode) Color.rgb(18, 18, 18) else Color.rgb(250, 250, 250)
        val primaryText = if (darkMode) Color.rgb(245, 245, 245) else Color.rgb(30, 30, 30)
        val secondaryText = if (darkMode) Color.rgb(185, 185, 185) else Color.rgb(105, 105, 105)
        val accent = if (darkMode) Color.rgb(187, 134, 252) else Color.rgb(103, 58, 183)

        window.statusBarColor = background
        window.navigationBarColor = background
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (darkMode) 0 else
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(background)
        }
        val titleView = TextView(this).apply {
            text = "振动设置"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(primaryText)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(24))
        }
        val heading = TextView(this).apply {
            text = "振动强度"
            textSize = 18f
            setTextColor(primaryText)
        }
        valueLabel = TextView(this).apply {
            textSize = 15f
            setTextColor(secondaryText)
            setPadding(0, dp(16), 0, dp(6))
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

        val hint = TextView(this).apply {
            text = "拖动滑块调整强度，调节过程中不会振动。"
            textSize = 13f
            setTextColor(secondaryText)
            setPadding(0, dp(8), 0, dp(28))
        }
        val testButton = Button(this).apply {
            text = "测试振动"
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(accent)
            setOnClickListener { testVibration() }
        }

        root.addView(titleView, matchWidthWrap())
        root.addView(heading, matchWidthWrap())
        root.addView(valueLabel, matchWidthWrap())
        root.addView(seekBar, matchWidthWrap())
        root.addView(hint, matchWidthWrap())
        root.addView(testButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        setContentView(root)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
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
                vibrator.vibrate(VibrationEffect.createOneShot(45L, intensity.coerceIn(1, 255)))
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
