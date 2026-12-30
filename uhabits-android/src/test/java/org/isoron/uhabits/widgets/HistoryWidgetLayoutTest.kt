package org.isoron.uhabits.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryWidgetLayoutTest {
    @Test
    fun manualWidthTierRoundsUpForLauncherOuterMargins() {
        assertEquals(5, HistoryWidget.calculateManualWidthSpan(900, 1000, 5))
        assertEquals(4, HistoryWidget.calculateManualWidthSpan(750, 1000, 5))
        assertEquals(3, HistoryWidget.calculateManualWidthSpan(550, 1000, 5))
        assertEquals(1, HistoryWidget.calculateManualWidthSpan(100, 1000, 5))
    }

    @Test
    fun historyRowCountGrowsWithWidgetHeightWithoutAThreeRowLimit() {
        assertEquals(1, HistoryWidget.calculateHistoryRowCount(2))
        assertEquals(1, HistoryWidget.calculateHistoryRowCount(3))
        assertEquals(2, HistoryWidget.calculateHistoryRowCount(4))
        assertEquals(2, HistoryWidget.calculateHistoryRowCount(5))
        assertEquals(3, HistoryWidget.calculateHistoryRowCount(6))
        assertEquals(4, HistoryWidget.calculateHistoryRowCount(8))
        assertEquals(5, HistoryWidget.calculateHistoryRowCount(10))
        assertEquals(8, HistoryWidget.calculateHistoryRowCount(16))
    }
    @Test
    fun fixedHistoryRowHeightDoesNotChangeAsWidgetHeightAddsRows() {
        val originalSingleRowHeight = 130
        val gridCellHeight = 65
        for (span in 2..6) {
            val totalHeight = originalSingleRowHeight + (span - 2) * gridCellHeight
            assertEquals(
                originalSingleRowHeight,
                HistoryWidget.calculateFixedHistoryRowHeight(
                    totalHeightPx = totalHeight,
                    heightSpan = span,
                    gridCellHeightPx = gridCellHeight,
                    minimumRowHeightPx = 40
                )
            )
        }
    }

    @Test
    fun manualWeekCountUsesConfiguredValueAndFiveWeekExtendedDefaults() {
        assertEquals(20, HistoryWidget.resolveManualWeekCount(5, 20))
        assertEquals(22, HistoryWidget.resolveManualWeekCount(5, 22))
        assertEquals(18, HistoryWidget.resolveManualWeekCount(5, 18))
        assertEquals(19, HistoryWidget.resolveManualWeekCount(5, null))
        assertEquals(24, HistoryWidget.resolveManualWeekCount(6, null))
        assertEquals(29, HistoryWidget.resolveManualWeekCount(7, null))
        assertEquals(34, HistoryWidget.resolveManualWeekCount(8, null))
        assertEquals(21, HistoryWidget.resolveManualWeekCount(6, 21))
    }

}
