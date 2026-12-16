package org.isoron.uhabits.activities.settings

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "振动设置"
        intensity = prefs.getInt("vibration_intensity", 180).coerceIn(0, 255)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(Color.rgb(250, 250, 250))
        }
        val heading = TextView(this).apply {
            text = "振动强度"
            textSize = 20f
            setTextColor(Color.rgb(30, 30, 30))
        }
        valueLabel = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.rgb(95, 95, 95))
            setPadding(0, dp(18), 0, dp(4))
            text = "强度：$intensity / 255"
        }
        val seekBar = SeekBar(this).apply {
            max = 255
            progress = intensity
            contentDescription = "振动强度"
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
            setTextColor(Color.rgb(120, 120, 120))
            setPadding(0, dp(8), 0, dp(28))
        }
        val testButton = Button(this).apply {
            text = "测试振动"
            isAllCaps = false
            setOnClickListener { testVibration() }
        }

        root.addView(heading, matchWidthWrap())
        root.addView(valueLabel, matchWidthWrap())
        root.addView(seekBar, matchWidthWrap())
        root.addView(hint, matchWidthWrap())
        root.addView(testButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        setContentView(root)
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
