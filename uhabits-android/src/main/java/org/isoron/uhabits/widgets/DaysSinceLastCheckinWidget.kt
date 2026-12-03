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
import org.isoron.uhabits.core.ui.views.ColorOutline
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

        val number = dayCount?.toString() ?: "—"
        val horizontalPadding = 7f * density
        val maxTextWidth = (width - horizontalPadding * 2f).coerceAtLeast(1f)

        // Determine the drawing mode from actual measured View bounds, not persisted
        // widget options, which some launchers may not update immediately on resize.
        val actualDefaultWidth = defaultFootprintWidth * density
        val actualDefaultHeight = defaultFootprintHeight * density
        val useDefaultFootprint =
            width <= actualDefaultWidth * 1.12f &&
            height <= actualDefaultHeight * 1.12f

        // The default 1x1 footprint keeps the verified B66 drawing sizes and positions.
        // Larger footprints scale the title/footer gently while reserving the visual emphasis
        // for the number. All three lines remain native Paint text.
        val baseNumberSize = min(width * 0.86f, height * 0.94f)
        val referenceNumberSize = min(
            defaultFootprintWidth * density * 0.86f,
            defaultFootprintHeight * density * 0.94f
        ).coerceAtLeast(1f)
        var titleScaleFactor = if (useDefaultFootprint) 1f else
            (1f + 0.2f * (baseNumberSize / referenceNumberSize - 1f)).coerceAtLeast(1f)

        titlePaint.color = activeColor
        labelPaint.color = footerColor
        val titleBaseline = height * 0.18f
        val labelBaseline = height * 0.97f + 0.5f * density
        val verticalGap = 0.5f * density

        fun updateLineSizes(scale: Float) {
            titlePaint.textSize = 9f * density * scale
            labelPaint.textSize = 7f * density * scale
        }

        fun availableNumberHeight(): Float {
            val titleBottom = titleBaseline + titlePaint.descent()
            val labelTop = labelBaseline + labelPaint.ascent()
            return (labelTop - titleBottom - verticalGap * 2f).coerceAtLeast(1f)
        }

        updateLineSizes(titleScaleFactor)
        // Fit enlarged numbers by their actual ink bounds, not the font's unused
        // ascent/descent space. This lets the second row use more of its real height.
        val gapCount = (number.length - 1).coerceAtLeast(0)
        val digitSpacingDp = when (number.length) {
            2 -> 0.4f
            3 -> 0.3f
            4 -> 0.2f
            else -> 0f
        }
        val digitSpacing = digitSpacingDp * density

        fun fitNumberSize(rowHeight: Float): Float {
            val safeInkHeight = (rowHeight - 4f * density).coerceAtLeast(1f)
            numberPaint.textScaleX = 1.18f
            var low = 1f
            var high = (safeInkHeight * 3f).coerceAtLeast(2f)
            repeat(24) {
                val candidate = (low + high) / 2f
                numberPaint.textSize = candidate
                val inkBounds = android.graphics.Rect()
                numberPaint.getTextBounds(number, 0, number.length, inkBounds)
                val textWidth = number.fold(0f) { total, character ->
                    total + numberPaint.measureText(character.toString())
                } + digitSpacing * gapCount
                if (inkBounds.height() <= safeInkHeight && textWidth <= maxTextWidth) {
                    low = candidate
                } else {
                    high = candidate
                }
            }
            return low
        }

        var availableHeight = availableNumberHeight()
        var numberSize = if (useDefaultFootprint) {
            min(baseNumberSize, availableHeight / 1.0f)
        } else {
            fitNumberSize(availableHeight)
        }

        if (!useDefaultFootprint) {
            // Keep the first and third rows' gentle B80 growth relationship.
            titleScaleFactor = (1f + 0.2f * (numberSize / referenceNumberSize - 1f))
                .coerceAtLeast(1f)
            updateLineSizes(titleScaleFactor)
            availableHeight = availableNumberHeight()
            numberSize = fitNumberSize(availableHeight)
        }

        // Keep the habit title on one centered line; truncate with an ellipsis if needed.
        var title = habitName
        while (title.isNotEmpty() && titlePaint.measureText("$title…") > maxTextWidth) {
            title = title.dropLast(1)
        }
        if (title != habitName) title += "…"
        canvas.drawText(title, width / 2f, titleBaseline, titlePaint)

        val titleBottom = titleBaseline + titlePaint.descent()
        val labelTop = labelBaseline + labelPaint.ascent()
        val numberTopLimit = titleBottom + verticalGap
        val numberBottomLimit = labelTop - verticalGap
        val availableNumberHeight = (numberBottomLimit - numberTopLimit).coerceAtLeast(1f)
        if (!useDefaultFootprint) {
            numberSize = fitNumberSize(availableNumberHeight)
        }
        // Keep each digit at the same natural width regardless of digit count.
        // Only the final safety-fit below may uniformly scale the whole number if it cannot fit.
        val digitWidthScale = 1.18f
        numberPaint.textScaleX = digitWidthScale
        outlinePaint.textScaleX = digitWidthScale
        numberPaint.textSize = numberSize
        var glyphWidths = number.map { numberPaint.measureText(it.toString()) }
        val gapCount = (number.length - 1).coerceAtLeast(0)
        // Keep digits visually separated, while reducing the gap as digit count grows.
        // This gives wider glyphs priority, especially for three- and four-digit values.
        val digitSpacingDp = when (number.length) {
            2 -> 0.4f
            3 -> 0.3f
            4 -> 0.2f
            else -> 0f
        }
        val digitSpacing = digitSpacingDp * density
        var totalNumberWidth = glyphWidths.sum() + digitSpacing * gapCount
        if (totalNumberWidth > maxTextWidth) {
            val availableGlyphWidth = (maxTextWidth - digitSpacing * gapCount).coerceAtLeast(1f)
            val fitScale = availableGlyphWidth / glyphWidths.sum().coerceAtLeast(1f)
            numberPaint.textScaleX *= fitScale
            outlinePaint.textScaleX *= fitScale
            glyphWidths = number.map { numberPaint.measureText(it.toString()) }
            totalNumberWidth = glyphWidths.sum() + digitSpacing * gapCount
        }

        numberPaint.color = activeColor
        outlinePaint.textSize = numberSize
        val bgLum = Color.luminance(cardBackgroundColor)
        val colorLum = Color.luminance(activeColor)
        val drawOutline = ColorOutline.shouldUseLightOutline(bgLum.toDouble(), colorLum.toDouble())
        val numberInkBounds = android.graphics.Rect()
        numberPaint.getTextBounds(number, 0, number.length, numberInkBounds)
        val numberCenterY = (numberTopLimit + numberBottomLimit) / 2f
        val numberBaseline = numberCenterY -
            (numberInkBounds.top + numberInkBounds.bottom) / 2f
        var numberX = (width - totalNumberWidth) / 2f
        if (drawOutline) outlinePaint.strokeWidth = 0.6f * density
        number.forEachIndexed { index, character ->
            val glyph = character.toString()
            if (drawOutline) canvas.drawText(glyph, numberX, numberBaseline, outlinePaint)
            // A restrained same-color glow adds depth without changing the digit fill.
            val glowColor = (activeColor and 0x00FFFFFF) or (96 shl 24)
            numberPaint.setShadowLayer(2.2f * density, 0f, 0f, glowColor)
            canvas.drawText(glyph, numberX, numberBaseline, numberPaint)
            numberPaint.clearShadowLayer()
            numberX += glyphWidths[index] + digitSpacing
        }
        canvas.drawText(footerText, width / 2f, labelBaseline, labelPaint)
    }
}
