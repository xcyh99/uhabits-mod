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
