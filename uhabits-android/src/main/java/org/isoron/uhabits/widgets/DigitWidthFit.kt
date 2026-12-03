package org.isoron.uhabits.widgets

import kotlin.math.min

/**
 * Returns the uniform glyph scale needed to fit a digit run into its safe width.
 *
 * Negative digit gaps scale together with glyph advances, while positive dp
 * gaps remain fixed. Both must be included in the safety-fit equation.
 */
internal fun calculateDigitFitScale(
    glyphWidths: List<Float>,
    digitGaps: List<Float>,
    maxTextWidth: Float
): Float {
    val positiveGapWidth = digitGaps.filter { it > 0f }.sum()
    val negativeGapWidth = digitGaps.filter { it < 0f }.sum()
    val scalableWidth = (glyphWidths.sum() + negativeGapWidth).coerceAtLeast(1f)
    val availableScalableWidth = (maxTextWidth - positiveGapWidth).coerceAtLeast(1f)
    return min(1f, availableScalableWidth / scalableWidth)
}
