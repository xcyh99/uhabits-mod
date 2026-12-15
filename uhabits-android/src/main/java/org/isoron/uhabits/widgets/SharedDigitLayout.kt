package org.isoron.uhabits.widgets

import android.graphics.Paint
import kotlin.math.min

/**
 * Shared fixed-slot decimal digit measurement used by the day-count canvas renderer
 * and the smart digital-clock TextClock rows.
 *
 * The width is based on the widest decimal glyph rather than the currently visible
 * digits, so a changing value does not make its digit slots jump horizontally.
 */
internal object SharedDigitLayout {
    /** Measures a TextView-native digit run without changing its font spacing. */
    fun measureNativeRunWidth(paint: Paint, text: String): Float =
        paint.measureText(text)

    data class VariableResult(
        val glyphWidths: List<Float>,
        val digitGaps: List<Float>,
        val totalWidth: Float
    )

    /**
     * Natural-width layout for widgets that retain their independent legacy
     * glyph sizing. Measurement and spacing still come from this shared core.
     */
    fun calculateVariableLayout(
        paint: Paint,
        text: String,
        digitSpacingDp: Float,
        digitSpacingWeight: Float,
        density: Float,
        letterSpacingEm: Float
    ): VariableResult {
        val widths = text.map { paint.measureText(it.toString()) }
        val gaps = calculateDigitGaps(
            paint, widths, digitSpacingDp, digitSpacingWeight, density, letterSpacingEm
        )
        return VariableResult(widths, gaps, widths.sum() + gaps.sum())
    }

    fun calculateDigitGaps(
        paint: Paint,
        glyphWidths: List<Float>,
        digitSpacingDp: Float,
        digitSpacingWeight: Float,
        density: Float,
        letterSpacingEm: Float
    ): List<Float> =
        (0 until (glyphWidths.size - 1).coerceAtLeast(0)).map { index ->
            val baseGap = if (digitSpacingWeight >= 0f) {
                digitSpacingDp * digitSpacingWeight * density
            } else {
                -((glyphWidths[index] + glyphWidths[index + 1]) / 2f) * -digitSpacingWeight
            }
            baseGap + letterSpacingEm * paint.textSize * paint.textScaleX
        }

    /** Shared safety-fit equation for natural-width digit runs. */
    fun calculateFitScale(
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

    data class Result(
        val fitScale: Float,
        val slotWidth: Float,
        val fixedGap: Float,
        val totalWidth: Float
    )

    fun calculateFixedSlots(
        paint: Paint,
        digitCount: Int,
        maxWidth: Float,
        digitSpacingDp: Float,
        digitSpacingWeight: Float,
        density: Float,
        letterSpacingEm: Float
    ): Result {
        val count = digitCount.coerceAtLeast(0)
        val widestDigit = "0123456789"
            .map { paint.measureText(it.toString()) }
            .maxOrNull() ?: 0f
        val baseGap = if (digitSpacingWeight >= 0f) {
            digitSpacingDp * digitSpacingWeight * density
        } else {
            -widestDigit * -digitSpacingWeight
        }
        val requestedGap = baseGap +
            letterSpacingEm * paint.textSize * paint.textScaleX
        val requestedWidth = widestDigit * count +
            requestedGap * (count - 1).coerceAtLeast(0)
        // Fit fixed digit slots in both directions. Previously this only shrank
        // oversized digits; smaller digits stayed at natural width and left wide
        // side margins in the smart digital clock. Allow a bounded horizontal
        // expansion so the numeric run uses the available row width.
        val fit = if (requestedWidth > 0f) {
            min(5f, maxWidth / requestedWidth)
        } else {
            1f
        }
        val slotWidth = widestDigit * fit
        val fixedGap = if (digitSpacingWeight >= 0f) {
            digitSpacingDp * digitSpacingWeight * density
        } else {
            -slotWidth * -digitSpacingWeight
        } + letterSpacingEm * paint.textSize * paint.textScaleX * fit
        return Result(
            fitScale = fit,
            slotWidth = slotWidth,
            fixedGap = fixedGap,
            totalWidth = slotWidth * count + fixedGap * (count - 1).coerceAtLeast(0)
        )
    }
}

// 117.5 smart digital-clock edge-fit validation.
