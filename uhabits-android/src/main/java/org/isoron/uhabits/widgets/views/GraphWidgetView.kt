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
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.uhabits.R

class GraphWidgetView(context: Context?, val dataView: View) : HabitWidgetView(context) {
    private lateinit var title: TextView
    fun setTitle(text: String?) {
        title.text = text
    }

    fun setTitleColor(color: Int) {
        title.setTextColor(color)
    }

    fun setCardBackgroundStyle(color: Int, alpha: Int) {
        setWidgetBackgroundColor(color, alpha)
    }

    /**
     * Manual history calendars use the available vertical space for square cells.
     * Their outer top/bottom padding is therefore reduced to zero; the title and
     * calendar have no extra spacer between them. Other graph widgets retain the
     * layout XML's original padding.
     */
    fun useCompactHistoryCalendarSpacing() {
        val innerFrame = findViewById<View>(R.id.innerFrame) as LinearLayout
        innerFrame.setPadding(
            innerFrame.paddingLeft,
            0,
            innerFrame.paddingRight,
            0
        )
        val params = dataView.layoutParams as LinearLayout.LayoutParams
        params.topMargin = 0
        dataView.layoutParams = params
    }

    override val innerLayoutId: Int
        get() = R.layout.widget_graph

    private fun init() {
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        dataView.layoutParams = params
        val innerFrame = findViewById<View>(R.id.innerFrame) as ViewGroup
        innerFrame.addView(dataView)
        title = findViewById<View>(R.id.title) as TextView
        title.visibility = VISIBLE
    }

    init {
        init()
    }
}
