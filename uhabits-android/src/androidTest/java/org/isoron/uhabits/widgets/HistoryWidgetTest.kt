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
package org.isoron.uhabits.widgets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import org.isoron.platform.gui.AndroidDataView
import org.isoron.uhabits.BaseViewTest
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@MediumTest
class HistoryWidgetTest : BaseViewTest() {
    private lateinit var habit: Habit
    private lateinit var view: FrameLayout
    override fun setUp() {
        super.setUp()
        setTheme(R.style.WidgetTheme)
        prefs.widgetOpacity = 255
        habit = fixtures.createVeryLongHabit()
        val widget = HistoryWidget(targetContext, 0, habit)
        view = convertToView(widget, 400, 400)
    }

    @Test
    fun testIsInstalled() {
        assertWidgetProviderIsInstalled(HistoryWidgetProvider::class.java)
    }

    @Test
    @Throws(Exception::class)
    fun testRender() {
        assertRenders(view, PATH + "render.png")
    }


    @Test
    fun testAdditionalRowsContinueTheSameCalendarStrip() {
        val multiRowWidget = HistoryWidget(targetContext, 1, habit)
        val multiRowView = convertToView(multiRowWidget, 400, 900)
        multiRowView.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
        )
        multiRowView.layout(0, 0, 400, 900)
        val bitmap = Bitmap.createBitmap(400, 900, Bitmap.Config.ARGB_8888)
        multiRowView.draw(Canvas(bitmap))

        fun collectRows(view: View): List<AndroidDataView> {
            val result = mutableListOf<AndroidDataView>()
            if (view is AndroidDataView && view.view is HistoryChart) {
                result.add(view)
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    result.addAll(collectRows(view.getChildAt(index)))
                }
            }
            return result
        }

        val rows = collectRows(multiRowView)
        assertTrue("A tall history widget must create multiple calendar rows", rows.size >= 2)
        val columns = (rows.first().view as HistoryChart).visibleColumnCount
        assertTrue("Calendar rows must have measured week columns", columns > 0)

        rows.forEachIndexed { index, row ->
            val chart = row.view as HistoryChart
            assertEquals(
                "Row $index must continue exactly after the previous row's weeks",
                index * columns,
                chart.dataOffset
            )
        }
        bitmap.recycle()
    }

    companion object {
        private const val PATH = "widgets/HistoryWidget/"
    }
}
