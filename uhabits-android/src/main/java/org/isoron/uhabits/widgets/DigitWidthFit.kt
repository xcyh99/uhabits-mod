package org.isoron.uhabits.widgets

/**
 * Compatibility wrapper for existing call sites. The actual fitting rule is
 * maintained in SharedDigitLayout so every numeric surface has one source.
 */
internal fun calculateDigitFitScale(
    glyphWidths: List<Float>,
    digitGaps: List<Float>,
    maxTextWidth: Float
): Float = SharedDigitLayout.calculateFitScale(glyphWidths, digitGaps, maxTextWidth)
