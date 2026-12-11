package org.isoron.uhabits.activities.settings

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher

/** Settings reserved for the big clock detail page, separate from widget appearance. */
class BigClockPageSettingsActivity : AppCompatActivity() {
    private val state by lazy { getSharedPreferences(BigClockActivity.PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preferences = (application as HabitsApplication).component.preferences
        AndroidThemeSwitcher(this, preferences).apply()
        super.onCreate(savedInstanceState)
        title = "大字钟页面设置"
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.LTGRAY else Color.DKGRAY
        fun themedSpinnerAdapter(items: List<String>) = object : ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item, items
        ) {
            private fun row(position: Int): TextView = TextView(this@BigClockPageSettingsActivity).apply {
                text = getItem(position)
                textSize = 15f
                setTextColor(primary)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setBackgroundColor(if (dark) Color.rgb(48, 50, 56) else Color.WHITE)
            }
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                row(position)
            override fun getDropDownView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                row(position)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(if (dark) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249))
        }
        root.addView(TextView(this).apply {
            text = "大字钟页面参数"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(8), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "这里管理打开大字钟详细页面时的默认显示方式。后续页面专属参数也统一放在这里，与桌面组件外观设置分开。"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(18))
        })
        root.addView(TextView(this).apply {
            text = "默认打开功能"
            textSize = 15f
            setTextColor(primary)
        })
        val modes = listOf("当前时间", "正计时", "倒计时")
        val modeKeys = listOf("clock", "up", "down")
        val modeSpinner = Spinner(this).apply {
            adapter = themedSpinnerAdapter(modes)
            setSelection(modeKeys.indexOf(state.getString("page_default_mode", "clock")).coerceAtLeast(0), false)
        }
        root.addView(modeSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(TextView(this).apply {
            text = "默认组"
            textSize = 15f
            setTextColor(primary)
            setPadding(0, dp(14), 0, 0)
        })
        val groupSpinner = Spinner(this).apply {
            adapter = themedSpinnerAdapter((1..3).map { "第${it}组" })
            setSelection((state.getInt("page_default_group", 0)).coerceIn(0, 2), false)
        }
        root.addView(groupSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        modeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                state.edit().putString("page_default_mode", modeKeys[position]).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        groupSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                state.edit().putInt("page_default_group", position).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        root.addView(TextView(this).apply {
            text = "以上为页面级默认参数，不会改变桌面组件的背景颜色和透明度。"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(12), 0, 0)
        })
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
    }
}
