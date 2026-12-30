package org.isoron.uhabits.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryWidgetLayoutTest {
    @Test
    fun manualRowsShareOneHeightAndKeepTheConfiguredGap() {
        assertEquals(205, HistoryWidget.calculateManualRowHeight(205, 1, 5))
        assertEquals(100, HistoryWidget.calculateManualRowHeight(205, 2, 5))
        assertEquals(100, HistoryWidget.calculateManualRowHeight(310, 3, 5))
    }

    @Test
    fun additionalRowsAreRejectedWhenTheyWouldShrinkBelowTheBaseline() {
        assertEquals(2, HistoryWidget.calculateManualVisibleRowCount(205, 2, 5, 100))
        assertEquals(1, HistoryWidget.calculateManualVisibleRowCount(195, 2, 5, 100))
        assertEquals(3, HistoryWidget.calculateManualVisibleRowCount(310, 3, 5, 100))
        assertEquals(2, HistoryWidget.calculateManualVisibleRowCount(290, 3, 5, 100))
    }
}
