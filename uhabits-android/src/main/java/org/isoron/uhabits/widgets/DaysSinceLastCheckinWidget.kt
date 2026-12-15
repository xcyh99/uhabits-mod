package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.views.WidgetTheme
import org.isoron.uhabits.utils.StyledResources
import kotlin.math.min

class DaysSinceLastCheckinWidget(
    context: Context,
    id: Int,
    private val habit: Habit
) : BaseWidget(context, id, false) {
    override val defaultHeight: Int = 80
    override val defaultWidth: Int = 80

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun refreshData(widgetView: View) {
        (widgetView as DaysSinceLastCheckinView).apply {
            habitName = habit.name
            defaultFootprintWidth = defaultWidth.toFloat()
            defaultFootprintHeight = defaultHeight.toFloat()
            dayCount = habit.computedEntries.getKnown()
                .filter { it.completed && it.value != Entry.SKIP }
                .maxByOrNull { it.date }
                ?.date
                ?.daysUntil(getToday())
            activeColor = WidgetTheme().color(habit.color).toInt()
            footerColor = Color.parseColor("#B8B8B8")
            footerText = "天未打卡"
            cardBackgroundColor = StyledResources(context).getColor(R.attr.cardBgColor)
            backgroundAlpha = preferedBackgroundAlpha
            refresh()
        }
    }

    override fun buildView(): View = DaysSinceLastCheckinView(context)
}

internal class DaysSinceLastCheckinView(context: Context) : View(context) {
    var dayCount: Int? = null
    var habitName: String = ""
    var activeColor: Int = Color.WHITE
    var footerColor: Int = Color.WHITE
    var footerText: String = "天未打卡"
    var cardBackgroundColor: Int = Color.DKGRAY
    var backgroundAlpha: Int = 255
    var defaultFootprintWidth: Float = 80f
    var defaultFootprintHeight: Float = 80f
    var upperSpacingPreferenceKey: String = "widget_unmarked_upper_spacing_ratio"
    var lowerSpacingPreferenceKey: String = "widget_unmarked_lower_spacing_ratio"
    var digitSpacingWeightPreferenceKey: String = "widget_unmarked_digit_spacing_weight"
    var digitWidthScalePreferenceKey: String = "widget_unmarked_digit_width_scale"
    var horizontalPaddingPreferenceKey: String = "widget_unmarked_horizontal_padding_dp"
    // Explicit overrides keep the settings preview in lockstep with the values being edited.
    var digitSpacingWeightOverride: Float? = null
    var digitWidthScaleOverride: Float? = null
    var horizontalPaddingOverride: Float? = null
    var numberTypefaceOverride: Typeface? = null
    var numberTypefacePreferenceKey: String = "widget_unmarked_number_font_path"
    var numberOutlineEnabledPreferenceKey: String = "widget_unmarked_number_outline_enabled"
    var numberOutlineColorPreferenceKey: String = "widget_unmarked_number_outline_color"
    var numberOutlineWidthPreferenceKey: String = "widget_unmarked_number_outline_width_dp"
    var numberOutlineEnabledOverride: Boolean? = null
    var numberOutlineColorOverride: Int? = null
    var numberOutlineWidthOverride: Float? = null
    // Optional overrides let fullscreen rows reuse this exact widget renderer.
    var numberTextOverride: String? = null
    var upperSpacingRatioOverride: Float? = null
    var lowerSpacingRatioOverride: Float? = null
    var numberSizeLimitOverride: Float? = null
    // Full-screen live digits use the tallest glyph in 0-9 as a stable height reference.
    var stableDigitHeightOverride: Boolean = false
    // When enabled, each glyph is centered in a fixed-width slot. The slot width
    // is based on the widest decimal digit, so changing 0 to 1 cannot resize
    // neighboring digits or move their centers.
    var stableDynamicLayoutOverride: Boolean = false
    // Full-screen negative side padding expands by its actual dp amount, not to the full viewport.
    var boundedHorizontalPaddingExpansionOverride: Boolean = false
    var letterSpacingOverride: Float? = null
    // Dedicated clock/fullscreen mode: render only numeric ink, without title/footer layout.
    var digitOnlyLayoutOverride: Boolean = false
    // Positive dp reserves space above/below digits; negative dp lets the fitted glyph grow.
    var numberVerticalPaddingOverride: Float? = null
    // Independent outer viewport spacing for digit-only layouts, expressed as a height ratio.
    var digitOnlyVerticalPaddingPercentOverride: Float? = null
    var digitOnlyUpperPaddingPercentOverride: Float? = null
    var digitOnlyLowerPaddingPercentOverride: Float? = null

    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val cardRect = RectF()

    fun refresh() {
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val inset = 2f * density
        cardRect.set(inset, inset, width - inset, height - inset)
        val bg = (cardBackgroundColor and 0x00FFFFFF) or
            ((Color.alpha(cardBackgroundColor) * backgroundAlpha / 255) shl 24)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
        canvas.drawRoundRect(cardRect, 12f * density, 12f * density, bgPaint)

        val number = numberTextOverride ?: dayCount?.toString() ?: "—"
        val storedFontPath = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getString(numberTypefacePreferenceKey, "").orEmpty()
        val selectedTypeface = numberTypefaceOverride ?: try {
            if (storedFontPath.isNotBlank()) Typeface.createFromFile(storedFontPath)
            else Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        } catch (_: Exception) {
            Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        }
        numberPaint.typeface = selectedTypeface
        outlinePaint.typeface = selectedTypeface
        val horizontalPaddingDp = (horizontalPaddingOverride
            ?: androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getFloat(horizontalPaddingPreferenceKey, 7f))
            .coerceIn(-20f, 20f)
        val horizontalPadding = horizontalPaddingDp * density
        // Negative values extend the target ink width beyond the View. The View clip
        // trims the font's outer side-bearing whitespace before any digit ink.
        val maxTextWidth = (width - horizontalPadding * 2f).coerceAtLeast(1f)
        // Keep the title inside its original safe area; this setting affects digits only.
        val titleMaxTextWidth = (width - 14f * density).coerceAtLeast(1f)

        // B87: preserve B86 number rendering and fitting rules, changing only
        // the vertical layout. The title ink sits at the top, the footer ink at
        // the bottom, and the number uses all remaining middle space.
        val referenceNumberSize = min(
            defaultFootprintWidth * density * 0.86f,
            defaultFootprintHeight * density * 0.94f
        ).coerceAtLeast(1f)
        var titleScaleFactor = 1f

        titlePaint.color = activeColor
        labelPaint.color = footerColor
        val verticalGap = if (digitOnlyLayoutOverride) 0f else 0.5f * density
        val spacingPreferences =
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val upperSpacingRatio = (upperSpacingRatioOverride
            ?: spacingPreferences.getFloat(upperSpacingPreferenceKey, 0f))
            .coerceIn(0f, 0.25f)
        val lowerSpacingRatio = (lowerSpacingRatioOverride
            ?: spacingPreferences.getFloat(lowerSpacingPreferenceKey, 0f))
            .coerceIn(0f, 0.25f)

        fun spacingGaps(
            titleBounds: android.graphics.Rect,
            footerBounds: android.graphics.Rect
        ): Pair<Float, Float> {
            if (digitOnlyLayoutOverride) {
                val legacyInset = (digitOnlyVerticalPaddingPercentOverride ?: 0f).coerceIn(-0.30f, 0.30f)
                val upperInset = height * (digitOnlyUpperPaddingPercentOverride ?: legacyInset).coerceIn(-0.30f, 0.30f)
                val lowerInset = height * (digitOnlyLowerPaddingPercentOverride ?: legacyInset).coerceIn(-0.30f, 0.30f)
                return Pair(upperInset, lowerInset)
            }
            val freeHeight = (
                height - titleBounds.height() - footerBounds.height() - 2f * verticalGap
            ).coerceAtLeast(1f)
            return Pair(
                verticalGap + freeHeight * upperSpacingRatio,
                verticalGap + freeHeight * lowerSpacingRatio
            )
        }

        fun updateLineSizes(scale: Float) {
            titlePaint.textSize = 9f * density * scale
            labelPaint.textSize = 7f * density * scale
        }

        var title = habitName
        updateLineSizes(titleScaleFactor)
        while (title.isNotEmpty() && titlePaint.measureText("$title…") > titleMaxTextWidth) {
            title = title.dropLast(1)
        }
        if (title != habitName) title += "…"

        val gapCount = (number.length - 1).coerceAtLeast(0)
        val digitSpacingDp = when (number.length) {
            2 -> 0.4f
            3 -> 0.3f
            4 -> 0.2f
            else -> 0f
        }
        // Positive values add the original dp-based spacing. Negative values
        // close the font's built-in side bearings by advancing the next digit
        // into the previous digit's advance width (up to 20%).
        val digitSpacingWeight = (digitSpacingWeightOverride
            ?: spacingPreferences.getFloat(digitSpacingWeightPreferenceKey, 1f))
            .coerceIn(-0.2f, 1f)
        fun fitNumberSize(rowHeight: Float): Float {
            val verticalInset = if (digitOnlyLayoutOverride) {
                (numberVerticalPaddingOverride ?: 0f).coerceIn(-12f, 12f) * density
            } else 2f * density
            val safeInkHeight = (rowHeight - 2f * verticalInset).coerceAtLeast(1f)
            var low = 1f
            var high = (safeInkHeight * 3f).coerceAtLeast(2f)
            repeat(24) {
                val candidate = (low + high) / 2f
                numberPaint.textSize = candidate
                val inkBounds = android.graphics.Rect()
                val heightSample = if (stableDigitHeightOverride) "0123456789" else number
                numberPaint.getTextBounds(heightSample, 0, heightSample.length, inkBounds)
                if (inkBounds.height() <= safeInkHeight) low = candidate else high = candidate
            }
            return min(low, numberSizeLimitOverride?.coerceAtLeast(1f) ?: Float.MAX_VALUE)
        }

        fun measureVerticalSpace(): Triple<Float, Float, Float> {
            val titleBounds = android.graphics.Rect()
            val footerBounds = android.graphics.Rect()
            titlePaint.getTextBounds(title, 0, title.length, titleBounds)
            labelPaint.getTextBounds(footerText, 0, footerText.length, footerBounds)
            val titleBaseline = if (digitOnlyLayoutOverride) 0f else -titleBounds.top.toFloat()
            val labelBaseline = if (digitOnlyLayoutOverride) height.toFloat() else height - footerBounds.bottom.toFloat()
            val titleInkBottom = titleBaseline + titleBounds.bottom
            val footerInkTop = labelBaseline + footerBounds.top
            val gaps = spacingGaps(titleBounds, footerBounds)
            val numberTop = titleInkBottom + gaps.first
            val numberBottom = footerInkTop - gaps.second
            return Triple(
                titleBaseline,
                labelBaseline,
                (numberBottom - numberTop).coerceAtLeast(1f)
            )
        }

        var vertical = measureVerticalSpace()
        var numberSize = fitNumberSize(vertical.third)

        titleScaleFactor =
            (1f + 0.2f * (numberSize / referenceNumberSize - 1f)).coerceAtLeast(1f)
        updateLineSizes(titleScaleFactor)
        title = habitName
        while (title.isNotEmpty() && titlePaint.measureText("$title…") > titleMaxTextWidth) {
            title = title.dropLast(1)
        }
        if (title != habitName) title += "…"
        vertical = measureVerticalSpace()
        numberSize = fitNumberSize(vertical.third)

        val titleBaseline = vertical.first
        val labelBaseline = vertical.second
        val titleBoundsForCenter = android.graphics.Rect()
        val footerBoundsForCenter = android.graphics.Rect()
        titlePaint.getTextBounds(title, 0, title.length, titleBoundsForCenter)
        labelPaint.getTextBounds(footerText, 0, footerText.length, footerBoundsForCenter)
        val finalGaps = spacingGaps(titleBoundsForCenter, footerBoundsForCenter)
        val numberTopLimit = titleBaseline + titleBoundsForCenter.bottom + finalGaps.first
        val numberBottomLimit = labelBaseline + footerBoundsForCenter.top - finalGaps.second
        val availableNumberHeight = (numberBottomLimit - numberTopLimit).coerceAtLeast(1f)
        numberSize = fitNumberSize(availableNumberHeight)

        if (!digitOnlyLayoutOverride) canvas.drawText(title, width / 2f, titleBaseline, titlePaint)
        // Keep each digit at the same natural width regardless of digit count.
        // Only the final safety-fit below may uniformly scale the whole number if it cannot fit.
        // Preserve the user's independent glyph-width setting.
        val digitWidthScaleLimit = (digitWidthScaleOverride
            ?: spacingPreferences.getFloat(digitWidthScalePreferenceKey, 1.18f))
            .coerceIn(0.5f, 5f)
        val initialDigitWidthScale = digitWidthScaleLimit
        numberPaint.textScaleX = initialDigitWidthScale
        outlinePaint.textScaleX = initialDigitWidthScale
        numberPaint.textSize = numberSize
        // All day-count variants (elapsed, countdown and unmarked) route
        // glyph measurement and spacing through the same shared numeric core.
        fun measureGlyphWidths(): List<Float> =
            SharedDigitLayout.calculateVariableLayout(
                numberPaint, number, digitSpacingDp, digitSpacingWeight, density,
                letterSpacingOverride ?: 0f
            ).glyphWidths
        fun calculateDigitGaps(widths: List<Float>): List<Float> =
            SharedDigitLayout.calculateDigitGaps(
                numberPaint, widths, digitSpacingDp, digitSpacingWeight, density,
                letterSpacingOverride ?: 0f
            )
        var glyphWidths = measureGlyphWidths()
        var digitGaps = calculateDigitGaps(glyphWidths)
        var dynamicSlotWidth = 0f
        var totalNumberWidth: Float
        if (stableDynamicLayoutOverride) {
            // Use the shared digit-slot engine so the day-count widgets, fullscreen
            // clock rows, and smart digital clock use the same width/spacing model.
            val slotLayout = SharedDigitLayout.calculateFixedSlots(
                paint = numberPaint,
                digitCount = number.length,
                maxWidth = maxTextWidth,
                digitSpacingDp = digitSpacingDp,
                digitSpacingWeight = digitSpacingWeight,
                density = density,
                letterSpacingEm = letterSpacingOverride ?: 0f
            )
            numberPaint.textScaleX *= slotLayout.fitScale
            outlinePaint.textScaleX = numberPaint.textScaleX
            dynamicSlotWidth = slotLayout.slotWidth
            glyphWidths = measureGlyphWidths()
            digitGaps = List((number.length - 1).coerceAtLeast(0)) { slotLayout.fixedGap }
            totalNumberWidth = slotLayout.totalWidth
        } else {
            totalNumberWidth = glyphWidths.sum() + digitGaps.sum()
        }

        // Negative fullscreen padding is a small, linear ink-width correction:
        // -1 dp adds only 2 dp to the whole digit run. It must never trigger
        // "fill the entire viewport" scaling. Other widget instances retain
        // their legacy behavior unless this override is enabled.
        if (!stableDynamicLayoutOverride && horizontalPaddingDp < 0f) {
            if (boundedHorizontalPaddingExpansionOverride) {
                val targetAdvanceWidth = totalNumberWidth + (-horizontalPadding * 2f)
                if (totalNumberWidth > 0f && targetAdvanceWidth > totalNumberWidth) {
                    var lowScale = numberPaint.textScaleX
                    var highScale = 5f
                    repeat(24) {
                        val candidate = (lowScale + highScale) / 2f
                        numberPaint.textScaleX = candidate
                        outlinePaint.textScaleX = candidate
                        val candidateWidths = measureGlyphWidths()
                        val candidateGaps = calculateDigitGaps(candidateWidths)
                        val candidateTotal = candidateWidths.sum() + candidateGaps.sum()
                        if (candidateTotal <= targetAdvanceWidth) lowScale = candidate
                        else highScale = candidate
                    }
                    numberPaint.textScaleX = lowScale
                    outlinePaint.textScaleX = lowScale
                    glyphWidths = measureGlyphWidths()
                    digitGaps = calculateDigitGaps(glyphWidths)
                    totalNumberWidth = glyphWidths.sum() + digitGaps.sum()
                }
            } else {
                val targetAdvanceWidth = width.toFloat() - 2f * horizontalPadding
                if (totalNumberWidth < targetAdvanceWidth) {
                    var lowScale = numberPaint.textScaleX
                    var highScale = 5f
                    repeat(24) {
                        val candidate = (lowScale + highScale) / 2f
                        numberPaint.textScaleX = candidate
                        outlinePaint.textScaleX = candidate
                        val candidateWidths = measureGlyphWidths()
                        val candidateGaps = calculateDigitGaps(candidateWidths)
                        val candidateTotal = candidateWidths.sum() + candidateGaps.sum()
                        if (candidateTotal <= targetAdvanceWidth) lowScale = candidate
                        else highScale = candidate
                    }
                    numberPaint.textScaleX = lowScale
                    outlinePaint.textScaleX = lowScale
                    glyphWidths = measureGlyphWidths()
                    digitGaps = calculateDigitGaps(glyphWidths)
                    totalNumberWidth = glyphWidths.sum() + digitGaps.sum()
                }
            }
        }

        // Preserve the original safety-fit and centering behavior.
        if (!stableDynamicLayoutOverride && horizontalPaddingDp >= 0f && totalNumberWidth > maxTextWidth) {
            // Negative gaps are proportional to glyph advances. The previous
            // fit calculation compressed glyphs against the full available
            // width but ignored the negative gaps, leaving unused side space
            // after compression. Include negative gaps in the scalable width.
            val fitScale = calculateDigitFitScale(
                glyphWidths,
                digitGaps,
                maxTextWidth
            )
            numberPaint.textScaleX *= fitScale
            outlinePaint.textScaleX *= fitScale
            glyphWidths = measureGlyphWidths()
            digitGaps = calculateDigitGaps(glyphWidths)
            totalNumberWidth = glyphWidths.sum() + digitGaps.sum()
        }

        numberPaint.color = activeColor
        outlinePaint.textSize = numberSize
        val outlinePreferences = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val customOutlineEnabled = numberOutlineEnabledOverride
            ?: outlinePreferences.getBoolean(numberOutlineEnabledPreferenceKey, false)
        // The switch controls all second-row outlines: off means no outline at all.
        val drawOutline = customOutlineEnabled
        outlinePaint.color = if (customOutlineEnabled) {
            numberOutlineColorOverride
                ?: outlinePreferences.getInt(numberOutlineColorPreferenceKey, Color.WHITE)
        } else {
            Color.WHITE
        }
        outlinePaint.strokeWidth = if (customOutlineEnabled) {
            (numberOutlineWidthOverride
                ?: outlinePreferences.getFloat(numberOutlineWidthPreferenceKey, 0.8f)) * density
        } else {
            0.6f * density
        }
        val numberInkBounds = android.graphics.Rect()
        val baselineSample = if (stableDynamicLayoutOverride) "0123456789" else number
        numberPaint.getTextBounds(baselineSample, 0, baselineSample.length, numberInkBounds)
        val numberCenterY = (numberTopLimit + numberBottomLimit) / 2f
        val numberBaseline = numberCenterY -
            (numberInkBounds.top + numberInkBounds.bottom) / 2f
        var numberX = (width - totalNumberWidth) / 2f
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        number.forEachIndexed { index, character ->
            val glyph = character.toString()
            val glyphX = if (stableDynamicLayoutOverride) {
                numberX + (dynamicSlotWidth - glyphWidths[index]) / 2f
            } else numberX
            if (drawOutline) canvas.drawText(glyph, glyphX, numberBaseline, outlinePaint)
            // A restrained same-color glow adds depth without changing the digit fill.
            val glowColor = (activeColor and 0x00FFFFFF) or (96 shl 24)
            numberPaint.setShadowLayer(2.2f * density, 0f, 0f, glowColor)
            canvas.drawText(glyph, glyphX, numberBaseline, numberPaint)
            numberPaint.clearShadowLayer()
            numberX += (if (stableDynamicLayoutOverride) dynamicSlotWidth else glyphWidths[index]) +
                digitGaps.getOrElse(index) { 0f }
        }
        canvas.restore()
        if (!digitOnlyLayoutOverride) canvas.drawText(footerText, width / 2f, labelBaseline, labelPaint)
    }
}
