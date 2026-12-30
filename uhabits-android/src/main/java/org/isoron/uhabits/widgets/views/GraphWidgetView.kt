/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.widgets.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.uhabits.R

class GraphWidgetView(context: Context?, val dataView: View) : HabitWidgetView(context) {
    private lateinit var title: TextView
    private var calibrationOverlay: CalibrationLinesOverlay? = null
    private var calibrationOverlayParent: ViewGroup? = null

    /** Temporary, non-interactive overlay above the rendered history calendar. */
    fun setCalibrationOverlay(enabled: Boolean, cellHeightDp: Float) {
        calibrationOverlay?.let { overlay ->
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
        calibrationOverlay = null
        calibrationOverlayParent = null
        if (!enabled) return

        // The launcher may center the widget bitmap inside a larger desktop
        // cell. Calibration must therefore use the rendered widget content
        // frame, not the launcher cell or an outer host coordinate. R.id.frame
        // is the actual root of this widget's rendered component.
        val componentFrame = findViewById<View>(R.id.frame) as? ViewGroup ?: return
        val overlay = CalibrationLinesOverlay(context, cellHeightDp).apply {
            tag = "history_calibration_overlay"
        }
        calibrationOverlay = overlay
        calibrationOverlayParent = componentFrame
        componentFrame.addView(
            overlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
            }
        )
    }

    /** Tighten title-to-calendar and outer vertical margins only when needed. */
    fun setCompactCalendarSpacing(compact: Boolean) {
        val innerFrame = findViewById<View>(R.id.innerFrame) as? ViewGroup ?: return
        val density = resources.displayMetrics.density
        // Compact mode spends the vertical whitespace first: zero outer
        // top/bottom inset, then a smaller title with tight font metrics.
        val top = if (compact) 0 else (4f * density).toInt()
        val bottom = if (compact) 0 else (8f * density).toInt()
        innerFrame.setPadding(
            innerFrame.paddingLeft,
            top,
            innerFrame.paddingRight,
            bottom
        )
        title.includeFontPadding = !compact
        title.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            if (compact) 10f else resources.getDimension(R.dimen.smallTextSize) /
                resources.displayMetrics.scaledDensity
        )
        title.setLineSpacing(0f, if (compact) 0.88f else 1f)
        title.requestLayout()
        requestLayout()
    }

    fun setTitle(text: String?) {
        title.text = text
    }

    fun setTitleColor(color: Int) {
        title.setTextColor(color)
    }

    fun setCardBackgroundStyle(color: Int, alpha: Int) {
        setWidgetBackgroundColor(color, alpha)
    }

    override val innerLayoutId: Int
        get() = R.layout.widget_graph

    private fun init() {
        // The title occupies its own measured height. Give the calendar the
        // actual remaining vertical space instead of MATCH_PARENT, which made
        // it extend underneath the title and beyond the widget's bottom edge.
        dataView.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
        val innerFrame = findViewById<View>(R.id.innerFrame) as LinearLayout
        innerFrame.addView(dataView)
        title = findViewById<View>(R.id.title) as TextView
        title.visibility = VISIBLE
    }

    init {
        init()
    }
}


private class CalibrationLinesOverlay(context: Context, cellHeightDp: Float) : View(context) {
    private val density = resources.displayMetrics.density
    private val spacingPx = (cellHeightDp.coerceIn(30f, 200f) * density).coerceAtLeast(1f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(244, 55, 55)
        style = Paint.Style.STROKE
        strokeWidth = (1.2f * density).coerceAtLeast(1f)
        pathEffect = DashPathEffect(floatArrayOf(7f * density, 4f * density), 0f)
    }
    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Draw from the top edge of the actual component frame. The overlay
        // is hosted inside R.id.frame, so it follows the widget when the
        // launcher centers the bitmap within a larger desktop cell.
        val halfStroke = paint.strokeWidth / 2f
        var y = halfStroke
        while (y <= height.toFloat()) {
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
            y += spacingPx
        }
    }
}
