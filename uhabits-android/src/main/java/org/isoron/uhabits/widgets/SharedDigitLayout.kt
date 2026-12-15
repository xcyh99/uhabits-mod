package org.isoron.uhabits.widgets

import android.graphics.Paint

/**
 * Shared fixed-slot decimal digit measurement used by the day-count canvas renderer
 * and the smart digital-clock TextClock rows.
 *
 * The width is based on the widest decimal glyph rather than the currently visible
 * digits, so a changing value does not make its digit slots jump horizontally.
 */
internal object SharedDigitLayout {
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
        val fit = if (requestedWidth > maxWidth && requestedWidth > 0f) {
            maxWidth / requestedWidth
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
