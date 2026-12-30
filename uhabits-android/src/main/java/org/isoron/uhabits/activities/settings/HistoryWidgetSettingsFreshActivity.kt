package org.isoron.uhabits.activities.settings

import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Minimal launch diagnostic for the history-widget settings destination.
 * Intentionally contains no preferences, controls, custom theme setup,
 * adapters, listeners, or other initialization.
 */
class HistoryWidgetSettingsFreshActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        title = "历史组件设置"

        val page = TextView(this).apply {
            text = "历史组件设置页面已打开"
            textSize = 20f
            gravity = Gravity.CENTER
        }

        setContentView(page)
    }
}
