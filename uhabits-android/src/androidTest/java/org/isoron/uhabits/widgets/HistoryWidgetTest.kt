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
import androidx.preference.PreferenceManager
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
    fun testHistoryWidgetShowsAtMostFourContinuousRows() {
        val density = targetContext.resources.displayMetrics.density
        val widthPx = 400
        val heightPx = (900f * density + 0.5f).toInt()
        val multiRowWidget = HistoryWidget(targetContext, 1, habit)
        val multiRowView = multiRowWidget.createViewForTesting(widthPx, heightPx)
        multiRowView.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        multiRowView.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        try {
            // The first draw measures each chart's actual week-column count.
            multiRowView.draw(Canvas(bitmap))
            // The first row assigns fixed week offsets to all visible rows.
            // Draw once more to verify the final continuous sequence.
            multiRowView.draw(Canvas(bitmap))

            fun collectRows(view: View): List<AndroidDataView> {
                val result = mutableListOf<AndroidDataView>()
                if (view is AndroidDataView && view.view is HistoryChart &&
                    view.visibility == View.VISIBLE && view.height > 0
                ) {
                    result.add(view)
                }
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) {
                        result.addAll(collectRows(view.getChildAt(index)))
                    }
                }
                return result
            }

            val rows = collectRows(multiRowView.dataView)
            assertEquals("A sufficiently tall history widget must show four rows", 4, rows.size)
            assertTrue("No calendar row may extend beyond the widget's content bounds",
                rows.all { it.top >= 0 && it.bottom <= multiRowView.dataView.height })
            assertTrue("All visible calendar rows must have equal heights",
                rows.map { it.height }.distinct().size == 1)
            assertTrue("Static calendar rows must not accept touch/scroll gestures",
                rows.all { !it.touchGesturesEnabled })

            val columns = (rows.first().view as HistoryChart).visibleColumnCount
            assertTrue("Calendar rows must have measured week columns", columns > 0)
            rows.forEachIndexed { index, row ->
                val chart = row.view as HistoryChart
                assertEquals(
                    "Row $index must continue exactly after the previous row's weeks",
                    index * columns,
                    chart.dataOffset
                )
                if (index > 0) {
                    assertEquals(
                        "Calendar rows must be vertically consecutive without overlap",
                        rows[index - 1].bottom,
                        row.top
                    )
                }
            }
        } finally {
            bitmap.recycle()
        }
    }


    @Test
    fun testSixCellFourRowsOptionHidesTitleAndShowsFourRows() {
        val store = PreferenceManager.getDefaultSharedPreferences(targetContext)
        store.edit()
            .putFloat(HistoryWidget.KEY_MANUAL_CELL_HEIGHT_DP, 100f)
            .putBoolean(HistoryWidget.KEY_SIX_CELL_FOUR_ROWS_ENABLED, true)
            .apply()
        val density = targetContext.resources.displayMetrics.density
        val widthPx = 400
        val heightPx = (600f * density + 0.5f).toInt()
        val sixCellWidget = HistoryWidget(targetContext, 3, habit)
        val sixCellView = sixCellWidget.createViewForTesting(widthPx, heightPx)
        sixCellView.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        sixCellView.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        try {
            sixCellView.draw(Canvas(bitmap))
            sixCellView.draw(Canvas(bitmap))
            assertEquals(
                "The six-cell option must hide the title to free vertical space",
                View.GONE,
                sixCellView.findViewById<View>(R.id.title).visibility
            )
            val rows = mutableListOf<AndroidDataView>()
            fun collect(view: View) {
                if (view is AndroidDataView && view.view is HistoryChart && view.height > 0) rows.add(view)
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) collect(view.getChildAt(index))
                }
            }
            collect(sixCellView.dataView)
            assertEquals("Six-cell mode should attempt four complete calendar rows", 4, rows.size)
            assertTrue("Every row must retain a safe minimum height",
                rows.all { it.height >= (40f * density).toInt() })
            assertTrue("No row may extend outside the calendar viewport",
                rows.all { it.top >= 0 && it.bottom <= sixCellView.dataView.height })
        } finally {
            bitmap.recycle()
            store.edit().remove(HistoryWidget.KEY_SIX_CELL_FOUR_ROWS_ENABLED).apply()
        }
    }

    @Test
    fun testForceFourRowsWorksForWideSixCellWidgetWithCompressedHeight() {
        val store = PreferenceManager.getDefaultSharedPreferences(targetContext)
        store.edit()
            .putFloat(HistoryWidget.KEY_MANUAL_CELL_HEIGHT_DP, 100f)
            .putBoolean(HistoryWidget.KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED, true)
            .apply()
        val density = targetContext.resources.displayMetrics.density
        // A five-column-wide widget may report a compressed height of 519dp
        // even though it occupies six launcher rows.
        val widthPx = targetContext.resources.displayMetrics.widthPixels
        val heightPx = (519f * density + 0.5f).toInt()
        val wideWidget = HistoryWidget(targetContext, 5, habit)
        val wideView = wideWidget.createViewForTesting(widthPx, heightPx)
        wideView.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        wideView.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        try {
            wideView.draw(Canvas(bitmap))
            wideView.draw(Canvas(bitmap))
            assertEquals(
                "Force-four-rows must hide the title at six-cell height",
                View.GONE,
                wideView.findViewById<View>(R.id.title).visibility
            )
            val rows = mutableListOf<AndroidDataView>()
            fun collect(view: View) {
                if (view is AndroidDataView && view.view is HistoryChart && view.height > 0) rows.add(view)
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) collect(view.getChildAt(index))
                }
            }
            collect(wideView.dataView)
            assertEquals("A forced six-cell widget must show four rows", 4, rows.size)
            assertTrue("Forced rows must remain inside the calendar viewport",
                rows.all { it.top >= 0 && it.bottom <= wideView.dataView.height })
            assertTrue("Forced rows must have a positive measured height", rows.all { it.height > 0 })
        } finally {
            bitmap.recycle()
            store.edit().remove(HistoryWidget.KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED).apply()
        }
    }

    @Test
    fun testForceFourRowsDoesNotApplyAtFiveCellHeight() {
        val store = PreferenceManager.getDefaultSharedPreferences(targetContext)
        store.edit()
            .putFloat(HistoryWidget.KEY_MANUAL_CELL_HEIGHT_DP, 100f)
            .putBoolean(HistoryWidget.KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED, true)
            .apply()
        val density = targetContext.resources.displayMetrics.density
        val widthPx = targetContext.resources.displayMetrics.widthPixels
        val heightPx = (419f * density + 0.5f).toInt()
        val fiveCellWidget = HistoryWidget(targetContext, 6, habit)
        val fiveCellView = fiveCellWidget.createViewForTesting(widthPx, heightPx)
        try {
            assertEquals(
                "A five-cell-high widget must keep its title; width cannot trigger force-four-rows",
                View.VISIBLE,
                fiveCellView.findViewById<View>(R.id.title).visibility
            )
        } finally {
            store.edit().remove(HistoryWidget.KEY_SIX_CELL_FORCE_FOUR_ROWS_ENABLED).apply()
        }
    }

    @Test
    fun testSixCellFourRowsOptionCanBeDisabled() {
        val store = PreferenceManager.getDefaultSharedPreferences(targetContext)
        store.edit()
            .putFloat(HistoryWidget.KEY_MANUAL_CELL_HEIGHT_DP, 100f)
            .putBoolean(HistoryWidget.KEY_SIX_CELL_FOUR_ROWS_ENABLED, false)
            .apply()
        val density = targetContext.resources.displayMetrics.density
        val widthPx = 400
        val heightPx = (600f * density + 0.5f).toInt()
        val sixCellWidget = HistoryWidget(targetContext, 4, habit)
        val sixCellView = sixCellWidget.createViewForTesting(widthPx, heightPx)
        sixCellView.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        sixCellView.layout(0, 0, widthPx, heightPx)
        try {
            assertEquals(
                "With the option disabled, the title must remain visible",
                View.VISIBLE,
                sixCellView.findViewById<View>(R.id.title).visibility
            )
        } finally {
            store.edit().remove(HistoryWidget.KEY_SIX_CELL_FOUR_ROWS_ENABLED).apply()
        }
    }

    @Test
    fun testShortHistoryWidgetCreatesOnlyOneCalendarRow() {
        val density = targetContext.resources.displayMetrics.density
        val widthPx = 400
        val heightPx = (180f * density + 0.5f).toInt()
        val shortWidget = HistoryWidget(targetContext, 2, habit)
        val shortView = shortWidget.createViewForTesting(widthPx, heightPx)
        shortView.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        shortView.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        try {
            shortView.draw(Canvas(bitmap))
            val rows = mutableListOf<AndroidDataView>()
            fun collect(view: View) {
                if (view is AndroidDataView && view.view is HistoryChart) rows.add(view)
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) collect(view.getChildAt(index))
                }
            }
            collect(shortView.dataView)
            assertEquals("A two-cell history widget must create only one row", 1, rows.size)
            assertTrue("The single row must remain visible", rows.single().visibility == View.VISIBLE)
            assertTrue("The static row must not accept touch/scroll gestures", !rows.single().touchGesturesEnabled)
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val PATH = "widgets/HistoryWidget/"
    }
}
