package org.isoron.uhabits.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitWidthFitTest {
    @Test
    fun negativeGapsAreIncludedWhenCompressingAnOverwideDigitRun() {
        val glyphWidths = listOf(40f, 40f, 40f, 40f)
        val negativeGaps = listOf(-8f, -8f, -8f)

        val scale = calculateDigitFitScale(glyphWidths, negativeGaps, 120f)
        val fittedWidth = glyphWidths.sum() * scale + negativeGaps.sum() * scale

        assertTrue(scale < 1f)
        assertEquals(120f, fittedWidth, 0.01f)
    }

    @Test
    fun positiveGapsRemainFixedWhenGlyphsAreCompressed() {
        val glyphWidths = listOf(40f, 40f, 40f, 40f)
        val positiveGaps = listOf(1f, 1f, 1f)

        val scale = calculateDigitFitScale(glyphWidths, positiveGaps, 120f)
        val fittedWidth = glyphWidths.sum() * scale + positiveGaps.sum()

        assertTrue(scale < 1f)
        assertEquals(120f, fittedWidth, 0.01f)
    }

    @Test
    fun alreadyFittingDigitRunIsNotExpandedBySafetyFit() {
        val scale = calculateDigitFitScale(
            listOf(20f, 20f),
            listOf(-2f),
            100f
        )

        assertEquals(1f, scale, 0f)
    }
}
