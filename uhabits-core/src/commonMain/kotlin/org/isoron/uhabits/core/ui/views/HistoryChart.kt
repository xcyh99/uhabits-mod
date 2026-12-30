/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.core.ui.views

import org.isoron.platform.gui.Canvas
import org.isoron.platform.gui.Color
import org.isoron.platform.gui.DataView
import org.isoron.platform.gui.TextAlign
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.LocalDateFormatter
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.views.DarkTheme
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class SpecialDateMarker(
    val followsJournalColor: Boolean,
    val color: Color,
    val cornerPosition: String = "top_left"
)

interface OnDateClickedListener {
    fun onDateShortPress(date: LocalDate) {}
    fun onDateLongPress(date: LocalDate) {}
}

class HistoryChart(
    var dateFormatter: LocalDateFormatter,
    var firstWeekday: DayOfWeek,
    var paletteColor: PaletteColor,
    var series: List<Square>,
    var defaultSquare: Square,
    var notesIndicators: List<Boolean>,
    var theme: Theme,
    var today: LocalDate,
    var onDateClickedListener: OnDateClickedListener = object : OnDateClickedListener {},
    var padding: Double = 0.0,
    var compactWeekdayLabels: Boolean = false,
    var whitePreferenceWeight: Double = 6.6,
    /** Optional fixed number of week columns for history-widget rows. */
    var targetVisibleColumnCount: Int? = null,
    /** Fill the widget width in adaptive mode while retaining its width-derived week count. */
    var widthFillAdaptive: Boolean = false
) : DataView {

    /** Special folded-corner markers keyed by ISO date (yyyy-MM-dd). */
    var specialDateMarkers: Map<String, SpecialDateMarker> = emptyMap()

    enum class Square {
        ON,
        OFF,
        GREY,
        DIMMED,
        HATCHED
    }

    var squareSpacing = 1.0
    override var dataOffset = 0
    override var horizontalPixelOffset = 0.0

    private var squareSize = 0.0
    private var width = 0.0
    private var height = 0.0
    private var nColumns = 0
    private var topLeftOffset = 0
    private var topLeftDate = LocalDate(2020, 1, 1)
    private var lastPrintedMonth = ""
    private var lastPrintedYear = ""
    private var headerOverflow = 0.0
    private var weekdayColumnWidth = 0.0
    private var horizontalContentOffset = 0.0

    override val dataColumnWidth: Double
        get() = squareSize

    /** Number of week columns currently visible at this chart's measured width. */
    val visibleColumnCount: Int
        get() = nColumns

    /** Current square side in logical canvas units, available after the first draw. */
    val visibleSquareSize: Double
        get() = squareSize

    /** Exact vertical extent needed for the seven weekday rows and month header. */
    val visibleContentHeight: Double
        get() = squareSize * 8.0 + padding * 2.0

    /**
     * Exact calendar height required when square size is limited by the
     * available horizontal width for the configured number of week columns.
     * Unlike visibleContentHeight, this value does not shrink when the row
     * viewport is temporarily measured shorter.
     */
    val visibleWidthLimitedContentHeight: Double
        get() {
            val columns = targetVisibleColumnCount?.coerceAtLeast(1) ?: return 0.0
            if (width <= 0.0) return 0.0
            val widthLimitedSquare = ((width - 2.0 * padding - weekdayColumnWidth) / columns)
                .coerceAtLeast(0.0)
            return widthLimitedSquare * 8.0 + padding * 2.0
        }

    /** Called when the user taps the weekday-name column in the calendar. */
    var onWeekdayLabelClick: (() -> Unit)? = null

    override fun onClick(x: Double, y: Double) {
        if (isWeekdayLabelHit(x, y)) {
            onWeekdayLabelClick?.invoke()
            return
        }
        onDateClicked(x, y, false)
    }

    override fun onLongClick(x: Double, y: Double) {
        if (isWeekdayLabelHit(x, y)) {
            onWeekdayLabelClick?.invoke()
            return
        }
        onDateClicked(x, y, true)
    }

    private fun isWeekdayLabelHit(x: Double, y: Double): Boolean {
        if (width <= 0.0 || squareSize <= 0.0) return false
        val row = ((y - padding) / squareSize).toInt()
        val weekdayColumnLeft = padding + horizontalContentOffset + nColumns * squareSize
        val weekdayColumnRight = if (targetVisibleColumnCount == null) {
            width - padding
        } else {
            weekdayColumnLeft + weekdayColumnWidth
        }
        // Row 0 is the month-header row; rows 1..7 are weekday labels.
        return x >= weekdayColumnLeft && x <= weekdayColumnRight && row in 0..7
    }

    private fun onDateClicked(x: Double, y: Double, isLongClick: Boolean) {
        if (width <= 0.0) throw IllegalStateException("onClick must be called after draw(canvas)")
        // floor is required here: a partially visible leading column has a negative x index.
        val col = floor((x - padding - horizontalContentOffset - horizontalPixelOffset) / squareSize).toInt()
        val row = ((y - padding) / squareSize).toInt()
        val offset = col * 7 + (row - 1)
        if (x - padding - horizontalContentOffset < 0 || row == 0 || row > 7 || col >= nColumns) return
        val clickedDate = topLeftDate.plus(offset)
        if (clickedDate.isNewerThan(today)) return
        if (isLongClick) {
            onDateClickedListener.onDateLongPress(clickedDate)
        } else {
            onDateClickedListener.onDateShortPress(clickedDate)
        }
    }

    override fun draw(canvas: Canvas) {
        width = canvas.getWidth()
        height = canvas.getHeight()

        canvas.setColor(theme.cardBackgroundColor)
        canvas.fill()

        // The date-number font follows the fixed calendar cell size, not
        // the current widget viewport height. Resizing the widget therefore
        // cannot enlarge or shrink the numbers in an otherwise identical row.
        val targetColumns = targetVisibleColumnCount?.coerceAtLeast(1)
        // Manual widgets must use a width-derived font even during the first
        // measure pass, when the row viewport temporarily has the full widget height.
        val initialFontSize = if (targetColumns != null) {
            min(14.0, ((width - 2.0 * padding) / (targetColumns + 0.25)) * 0.48)
        } else {
            min(14.0, height * 0.06)
        }
        canvas.setFontSize(initialFontSize)

        weekdayColumnWidth = calculateWeekdayColumnWidth(canvas)
        val availableCalendarWidth = (width - 2 * padding - weekdayColumnWidth).coerceAtLeast(0.0)
        if (targetColumns != null) {
            // Manual history rows use the configured week count and fill the
            // available width. A short viewport clips the calendar; it never
            // scales the square cells down to fit its height.
            nColumns = targetColumns
            squareSize = availableCalendarWidth / targetColumns
        } else {
            val heightBasedSquare = round((height - 2 * padding) / 8.0)
            if (widthFillAdaptive && heightBasedSquare > 0.0 && availableCalendarWidth > 0.0) {
                // Adaptive mode first determines the week count from the
                // established height-based cell size, then slightly enlarges
                // the cells so the selected weeks span the full widget width.
                // All rows share the same measured row height and therefore
                // resolve to the same week count.
                val fittedColumns = floor(availableCalendarWidth / heightBasedSquare).toInt()
                if (fittedColumns >= 1) {
                    nColumns = fittedColumns
                    // This can enlarge cells to remove the unused strip, never shrink them.
                    squareSize = availableCalendarWidth / nColumns
                } else {
                    // If even one full-size column cannot fit, retain its size
                    // and let the widget viewport crop the overflow.
                    nColumns = 1
                    squareSize = heightBasedSquare
                }
            } else {
                squareSize = heightBasedSquare
                nColumns = calcNumOfColumns(weekdayColumnWidth)
            }
        }

        // Keep manual-widget date numbers tied to the width-derived cell size,
        // not the temporary viewport height from the first measure pass.
        // Adaptive widgets retain the original height-based font formula; their
        // parent now keeps that row height fixed as more history rows are added.
        if (targetColumns != null) {
            canvas.setFontSize(min(14.0, (squareSize * 8.0 + 2.0 * padding) * 0.06))
        } else if (widthFillAdaptive) {
            canvas.setFontSize(min(14.0, height * 0.06))
        }

        // History desktop widget rows start at the same left inset; they are
        // not centered or reduced to preserve an unused strip at either edge.
        // Ordinary in-app HistoryChart instances keep their established layout.
        horizontalContentOffset = if (targetColumns != null || widthFillAdaptive) 0.0 else 0.0
        val firstWeekdayOffset = (
            today.dayOfWeek.daysSinceSunday -
                firstWeekday.daysSinceSunday + 7
            ) % 7
        topLeftOffset = (nColumns - 1 + dataOffset) * 7 + firstWeekdayOffset
        topLeftDate = today.minus(topLeftOffset)

        lastPrintedYear = ""
        lastPrintedMonth = ""
        headerOverflow = 0.0

        // During a fractional scroll, the previous week column slides in
        // from the left. Draw that neighboring column too; the Android view's
        // viewport clips it naturally, so only the actually exposed pixels show.
        // It is not an additional layout column and disappears at an exact
        // whole-column position.
        val firstDrawnColumn = if (horizontalPixelOffset > 0.0) -1 else 0
        canvas.withClipRect(
            padding + horizontalContentOffset,
            padding,
            padding + horizontalContentOffset + nColumns * squareSize,
            height - padding
        ) {
            for (column in firstDrawnColumn until nColumns) {
                val topOffset = topLeftOffset - 7 * column
                val topDate = topLeftDate.plus(7 * column)
                drawColumn(canvas, column, topDate, topOffset)
            }
        }

        // Draw week day names
        canvas.setColor(theme.mediumContrastTextColor)
        repeat(7) { row ->
            val date = topLeftDate.plus(row)
            val weekdayLabel = weekdayDisplayName(date)
            if (compactWeekdayLabels) {
                // Anchor compact weekday labels to the right edge so the
                // unused width is not left after the labels.
                canvas.setTextAlign(TextAlign.RIGHT)
                canvas.drawText(
                    weekdayLabel,
                    if (targetColumns != null) {
                        padding + horizontalContentOffset + nColumns * squareSize + weekdayColumnWidth
                    } else {
                        width - padding
                    },
                    padding + squareSize * (row + 1) + squareSize / 2
                )
            } else {
                canvas.setTextAlign(TextAlign.LEFT)
                canvas.drawText(
                    weekdayLabel,
                    padding + nColumns * squareSize + 1.5,
                    padding + squareSize * (row + 1) + squareSize / 2
                )
            }
        }
    }

    private fun calcNumOfColumns(weekdayColumnWidth: Double) =
        floor((width - 2 * padding - weekdayColumnWidth) / squareSize).toInt()

    private fun weekdayDisplayName(weekday: DayOfWeek): String {
        if (shouldUseNarrowWeekdayName()) {
            return dateFormatter.narrowWeekdayName(weekday)
        }
        return dateFormatter.shortWeekdayName(weekday)
    }

    private fun weekdayDisplayName(localDate: LocalDate): String {
        if (compactWeekdayLabels || shouldUseNarrowWeekdayName()) {
            return dateFormatter.narrowWeekdayName(localDate)
        }
        return dateFormatter.shortWeekdayName(localDate)
    }

    private fun calculateWeekdayColumnWidth(canvas: Canvas): Double {
        val labelGap = if (compactWeekdayLabels) 0.25 else 1.5
        val labels = if (compactWeekdayLabels) {
            (0 until 7).map { offset ->
                dateFormatter.narrowWeekdayName(LocalDate(2020, 1, 5 + offset))
            }
        } else {
            DayOfWeek.values().map { weekdayDisplayName(it) }
        }
        return labels.map { canvas.measureText(it) + labelGap }.maxOrNull() ?: 0.0
    }

    private fun shouldUseNarrowWeekdayName(): Boolean {
        // based off 80dp minWidth in widget_history_info.xml
        return width < 80
    }
    private fun drawColumn(
        canvas: Canvas,
        column: Int,
        topDate: LocalDate,
        topOffset: Int
    ) {
        drawHeader(canvas, column, topDate)
        repeat(7) { row ->
            val offset = topOffset - row
            val date = topDate.plus(row)
            if (offset < 0) return
            drawSquare(
                canvas,
                padding + horizontalContentOffset + column * squareSize + horizontalPixelOffset,
                padding + (row + 1) * squareSize,
                squareSize - squareSpacing,
                squareSize - squareSpacing,
                date,
                offset
            )
        }
    }

    private fun drawHeader(canvas: Canvas, column: Int, date: LocalDate) {
        canvas.setColor(theme.mediumContrastTextColor)
        val monthText = dateFormatter.shortMonthName(date)
        val yearText = date.year.toString()
        val headerText: String
        when {
            monthText != lastPrintedMonth -> {
                headerText = monthText
                lastPrintedMonth = monthText
            }
            yearText != lastPrintedYear -> {
                headerText = yearText
                lastPrintedYear = headerText
            }
            else -> {
                headerText = ""
            }
        }
        canvas.setTextAlign(TextAlign.LEFT)
        canvas.drawText(
            headerText,
            headerOverflow + padding + column * squareSize + horizontalPixelOffset,
            padding + squareSize / 2
        )

        headerOverflow += canvas.measureText(headerText) + 0.1 * squareSize
        headerOverflow = max(0.0, headerOverflow - squareSize)
    }

    /**
     * Returns the exact text color used for today's date number in this chart.
     * HistoryCardPresenter supplies entries newest-first, so today's square is first.
     * This is shared with the stack navigation markers to keep their colors
     * identical to the corresponding history calendar date numbers.
     */
    fun getTodayDateTextColor(): Color {
        // HistoryCardPresenter supplies entries newest-first; index zero is today.
        val value = series.firstOrNull() ?: defaultSquare
        return getDateTextColor(value, getSquareColor(value))
    }

    private fun getSquareColor(value: Square): Color {
        val color = theme.color(paletteColor)
        return when (value) {
            Square.ON -> color
            Square.OFF -> theme.lowContrastTextColor
            Square.GREY -> theme.mediumContrastTextColor
            Square.DIMMED, Square.HATCHED -> color.blendWith(theme.cardBackgroundColor, 0.5)
        }
    }

    private fun getDateTextColor(value: Square, squareColor: Color): Color {
        return if (value == Square.ON) {
            if (WeightedTextColor.shouldUseWhiteText(
                    squareColor.red,
                    squareColor.green,
                    squareColor.blue,
                    whitePreferenceWeight
                )
            ) Color.WHITE else Color.BLACK
        } else if (theme.cardBackgroundColor == Color.TRANSPARENT) {
            theme.highContrastTextColor
        } else {
            val c1 = squareColor.contrast(theme.cardBackgroundColor)
            val c2 = squareColor.contrast(theme.mediumContrastTextColor)
            if (c1 > c2) theme.cardBackgroundColor else theme.mediumContrastTextColor
        }
    }

    private fun drawSquare(
        canvas: Canvas,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        date: LocalDate,
        offset: Int
    ) {
        val value = if (offset >= series.size) defaultSquare else series[offset]
        val hasNotes = if (offset >= notesIndicators.size) false else notesIndicators[offset]
        val circleColor: Color
        // Keep the configured habit color available for note indicators on non-ON days.
        val color = theme.color(paletteColor)
        val squareColor = getSquareColor(value)

        canvas.setColor(squareColor)
        canvas.fillRoundRect(x, y, width, height, width * 0.15)

        // Calendar squares use a dedicated, stricter near-black threshold
        // and thinner outline than the other charts.
        if (value == Square.ON && theme.shouldUseCalendarLightOutline(squareColor)) {
            canvas.setColor(Color.WHITE)
            canvas.setStrokeWidth(theme.calendarOutlineWidth)
            canvas.drawRect(x + 0.5, y + 0.5, width - 1.0, height - 1.0)
        }

        if (value == Square.HATCHED) {
            canvas.setStrokeWidth(0.75)
            canvas.setColor(theme.cardBackgroundColor)
            var k = width / 10
            repeat(5) {
                canvas.drawLine(x + k, y, x, y + k)
                canvas.drawLine(
                    x + width - k,
                    y + height,
                    x + width,
                    y + height - k
                )
                k += width / 5
            }
        }

        // Choose completed-square date text by weighted black/white contrast.
        // A larger white preference weight makes white text appear more often.
        // Keep the existing handling for transparent cards and other square states.
        val textColor = getDateTextColor(value, squareColor)

        val specialMarker = specialDateMarkers[date.toCSVString()]
        if (specialMarker != null) {
            val markerColor = if (specialMarker.followsJournalColor) {
                if (value == Square.ON) textColor else color
            } else {
                specialMarker.color
            }
            val markerSize = min(width, height) * 0.42
            canvas.setColor(markerColor)
            // Match the calendar square's 15% rounded outer corner.
            // No crease/shadow line: keep the marker as a clean solid fold.
            val markerX = if (specialMarker.cornerPosition == "bottom_right") x + width - markerSize else x
            val markerY = if (specialMarker.cornerPosition == "bottom_left" || specialMarker.cornerPosition == "bottom_right") {
                y + height - markerSize
            } else y
            canvas.fillRoundedCornerTriangle(markerX, markerY, markerSize, width * 0.15, specialMarker.cornerPosition)
        }

        canvas.setColor(textColor)
        canvas.setTextAlign(TextAlign.CENTER)
        canvas.drawText(date.day.toString(), x + width / 2, y + width / 2)

        if (hasNotes) {
            circleColor = if (value == Square.ON) {
                // On completed squares, the note dot must match the date text
                // exactly (including its fully opaque black/white color).
                textColor
            } else {
                // Preserve the original configured habit color on all other
                // square states; do not alter uncompleted-day indicators.
                color
            }
            canvas.setColor(circleColor)
            canvas.fillCircle(x + width - width / 5, y + width / 5, width / 12)
        }
    }
}
