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
    fun manualRowsUseTheSameWidthDerivedHeightAndFixedGap() {
        assertEquals(205, HistoryWidget.calculateManualRowHeight(205, 1, 5))
        assertEquals(100, HistoryWidget.calculateManualRowHeight(205, 2, 5))
        assertEquals(100, HistoryWidget.calculateManualRowHeight(310, 3, 5))
    }

    @Test
    fun manualRowsOnlyHideRowsWhenTheirWidthDerivedHeightCannotFit() {
        assertEquals(2, HistoryWidget.calculateManualVisibleRowCount(205, 2, 5, 100))
        assertEquals(1, HistoryWidget.calculateManualVisibleRowCount(195, 2, 5, 100))
        assertEquals(0, HistoryWidget.calculateManualVisibleRowCount(99, 2, 5, 100))
        assertEquals(3, HistoryWidget.calculateManualVisibleRowCount(310, 3, 5, 100))
        assertEquals(2, HistoryWidget.calculateManualVisibleRowCount(290, 3, 5, 100))
        // Three 100px rows plus two fixed 5px gaps fit in 310px,
        // independently of the arbitrary old "baseline" threshold.
        assertEquals(3, HistoryWidget.calculateManualVisibleRowCount(310, 3, 5, 100))
    }
}
