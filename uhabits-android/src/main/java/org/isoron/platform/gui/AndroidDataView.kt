/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.platform.gui

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One scroll state shared by all wrapped rows of a calendar.
 *
 * The state stores a single pixel position for the whole calendar strip. Each
 * AndroidDataView is only a viewport onto a consecutive segment of that strip.
 * A standalone AndroidDataView owns a private controller, as used by the editor.
 */
class CalendarScrollController(context: Context) {
    internal val scroller = OverScroller(context)
    internal val views = mutableListOf<AndroidDataView>()
    internal var owner: AndroidDataView? = null
    internal var scrollPositionPx = 0f
    internal var baseDataOffset = 0
    internal var columnWidthPx = 0f
    internal var flingStarted = false
    internal var snapping = false
    internal var snapTargetPositionPx = 0f
    internal var lastScrollDirection = 1

    internal fun attach(view: AndroidDataView) {
        if (!views.contains(view)) views.add(view)
        if (owner == null) owner = view
    }

    internal fun detach(view: AndroidDataView) {
        views.remove(view)
        if (owner === view) owner = views.firstOrNull { it.calendarSegmentIndex == 0 } ?: views.firstOrNull()
    }

    internal fun stopMotion() {
        scroller.forceFinished(true)
        flingStarted = false
        snapping = false
    }

    internal fun refreshAll() {
        views.toList().forEach {
            it.applyControllerPosition()
            it.postInvalidateOnAnimation()
        }
    }

    internal fun requestAnimation() {
        owner?.postInvalidateOnAnimation()
    }
}

/**
 * Pixel-continuous horizontal scrolling. During movement the shared position
 * is not quantized to weeks; only the final snap chooses the nearest week.
 */
class AndroidDataView(
    context: Context,
    attrs: AttributeSet? = null
) : AndroidView<DataView>(context, attrs), GestureDetector.OnGestureListener {

    private val detector = GestureDetector(context, this)
    private val privateController = CalendarScrollController(context)
    private var scrollController = privateController

    /** Disable drag/fling handling for static views such as desktop widgets. */
    var touchGesturesEnabled = true
        set(value) {
            field = value
            if (!value) scrollController.stopMotion()
        }
    internal var calendarSegmentIndex = 0
        private set
    private var calendarSegmentColumnCount = 0
    private var pendingDataPosition: Pair<Int, Float>? = null

    var onDataOffsetChanged: ((Int) -> Unit)? = null
    var onScrollPositionChanged: ((Int, Float) -> Unit)? = null
    var onDataDrawn: (() -> Unit)? = null

    init {
        privateController.attach(this)
    }

    /** Attach this row as a viewport onto the same continuous calendar strip. */
    fun useSharedCalendarScrollController(
        controller: CalendarScrollController,
        segmentIndex: Int,
        segmentColumnCount: Int
    ) {
        val safeIndex = segmentIndex.coerceAtLeast(0)
        val safeColumnCount = segmentColumnCount.coerceAtLeast(0)
        val changed = scrollController !== controller ||
            calendarSegmentIndex != safeIndex ||
            calendarSegmentColumnCount != safeColumnCount
        if (changed) {
            if (scrollController !== controller) {
                scrollController.detach(this)
                scrollController = controller
                scrollController.attach(this)
            }
            calendarSegmentIndex = safeIndex
            calendarSegmentColumnCount = safeColumnCount
            if (safeIndex == 0) scrollController.owner = this
        }

        // Re-apply the row's own segment offset even when the controller
        // binding itself has not changed. Initial layout/state updates can
        // reset a chart's dataOffset after the first binding; without this
        // idempotent check, every row can temporarily render segment zero
        // until a later user interaction causes another redraw.
        if (applyControllerPosition()) postInvalidateOnAnimation()
        else if (changed) postInvalidateOnAnimation()
    }

    /** Direction of the one shared physical scroll, used for exact 50% ties. */
    val physicalScrollDirection: Int
        get() = scrollController.lastScrollDirection

    /** Raw pixel remainder inside the current week column. */
    val fractionalOffsetPx: Float
        get() {
            val width = columnWidthPx()
            if (width <= 1f) return 0f
            val anchor = floor(scrollController.scrollPositionPx / width).toInt().coerceAtLeast(0)
            return scrollController.scrollPositionPx - anchor * width
        }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!touchGesturesEnabled) return false
        val handled = detector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> if (!scrollController.flingStarted) startSnapToColumn()
            MotionEvent.ACTION_CANCEL -> if (!scrollController.flingStarted) startSnapToColumn()
        }
        return handled
    }

    override fun onDown(e: MotionEvent): Boolean {
        scrollController.stopMotion()
        return true
    }

    override fun onShowPress(e: MotionEvent) = Unit
    override fun onSingleTapUp(e: MotionEvent): Boolean = handleClick(e, true)
    override fun onLongPress(e: MotionEvent) { handleClick(e) }

    override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
        if (abs(dx) > abs(dy)) {
            parent?.requestDisallowInterceptTouchEvent(true)
            scrollController.stopMotion()
            val previousPosition = scrollController.scrollPositionPx
            // The latest-date edge is the zero point: a leftward gesture cannot
            // move the calendar past today.
            scrollController.scrollPositionPx =
                (scrollController.scrollPositionPx - dx).coerceAtLeast(0f)
            if (scrollController.scrollPositionPx != previousPosition) {
                scrollController.lastScrollDirection =
                    if (scrollController.scrollPositionPx > previousPosition) 1 else -1
            }
            scrollController.refreshAll()
        }
        return true
    }

    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float
    ): Boolean {
        if (abs(velocityX) <= abs(velocityY) || columnWidthPx() <= 1f) return false
        scrollController.flingStarted = true
        scrollController.snapping = false
        scrollController.lastScrollDirection = if (velocityX >= 0f) 1 else -1
        scrollController.scroller.fling(
            scrollController.scrollPositionPx.roundToInt().coerceAtLeast(0),
            0,
            velocityX.toInt(),
            0,
            0,
            Int.MAX_VALUE,
            0,
            0
        )
        scrollController.requestAnimation()
        return true
    }

    override fun computeScroll() {
        if (!touchGesturesEnabled) return
        // Only the controller's owner advances the one shared OverScroller.
        if (scrollController.owner !== this) return
        val active = scrollController.scroller.computeScrollOffset()
        if (active) {
            val nextPosition = scrollController.scroller.currX.toFloat().coerceAtLeast(0f)
            if (nextPosition != scrollController.scrollPositionPx) {
                scrollController.lastScrollDirection =
                    if (nextPosition > scrollController.scrollPositionPx) 1 else -1
            }
            scrollController.scrollPositionPx = nextPosition
            scrollController.refreshAll()
        }
        if (!active || scrollController.scroller.isFinished) {
            if (scrollController.flingStarted) {
                scrollController.flingStarted = false
                startSnapToColumn()
            } else if (scrollController.snapping) {
                scrollController.snapping = false
                scrollController.scrollPositionPx = scrollController.snapTargetPositionPx
                scrollController.refreshAll()
            }
        } else {
            scrollController.requestAnimation()
        }
    }

    fun resetDataOffset() = scrollToDataOffset(0)

    /** Set the base whole-week position and reset the shared pixel remainder. */
    fun scrollToDataOffset(offset: Int) = scrollToDataPosition(offset, 0f)

    /**
     * Compatibility entry point. For a shared row, the supplied local offset is
     * converted back to the strip's base offset before updating the one state.
     */
    fun scrollToDataPosition(
        offset: Int,
        fractionalPixels: Float,
        physicalDirection: Int? = null
    ) {
        val data = view ?: return
        physicalDirection?.let {
            if (it == -1 || it == 1) scrollController.lastScrollDirection = it
        }
        val safeOffset = max(0, offset - calendarSegmentIndex * calendarSegmentColumnCount)
        val width = columnWidthPx()
        if (width <= 1f) {
            data.dataOffset = max(0, offset)
            pendingDataPosition = offset to fractionalPixels.coerceAtLeast(0f)
            postInvalidate()
            return
        }
        scrollController.stopMotion()
        scrollController.baseDataOffset = safeOffset
        scrollController.columnWidthPx = width
        scrollController.scrollPositionPx = fractionalPixels.coerceIn(0f, width - 0.001f)
        scrollController.refreshAll()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val density = resources.displayMetrics.density
        view?.horizontalPixelOffset = (fractionalOffsetPx / density).toDouble()
        super.onDraw(canvas)
        onDataDrawn?.invoke()
        val pending = pendingDataPosition ?: return
        pendingDataPosition = null
        scrollToDataPosition(pending.first, pending.second)
    }

    internal fun applyControllerPosition(): Boolean {
        val data = view ?: return false
        val width = columnWidthPx()
        if (width <= 1f) return false
        scrollController.columnWidthPx = width
        val wholeColumns = floor(scrollController.scrollPositionPx / width).toInt().coerceAtLeast(0)
        val newOffset = max(
            0,
            scrollController.baseDataOffset + calendarSegmentIndex * calendarSegmentColumnCount + wholeColumns
        )
        val corrected = data.dataOffset != newOffset
        if (corrected) {
            data.dataOffset = newOffset
            onDataOffsetChanged?.invoke(newOffset)
        }
        val remainder = scrollController.scrollPositionPx - wholeColumns * width
        onScrollPositionChanged?.invoke(newOffset, remainder)
        return corrected
    }

    private fun columnWidthPx(): Float {
        val data = view ?: return 0f
        return (data.dataColumnWidth * resources.displayMetrics.density.toDouble()).toFloat()
    }

    /** Resolve the nearest whole week only after dragging/flinging has ended. */
    private fun nearestColumnIndex(positionPx: Float, width: Float): Int {
        if (width <= 1f) return 0
        val raw = positionPx / width
        val lower = floor(raw).toInt()
        val fraction = raw - lower
        val selected = when {
            fraction < 0.5f -> lower
            fraction > 0.5f -> lower + 1
            scrollController.lastScrollDirection >= 0 -> lower + 1
            else -> lower
        }
        return selected.coerceAtLeast(0)
    }

    private fun startSnapToColumn() {
        val width = columnWidthPx()
        if (width <= 1f) return
        val target = nearestColumnIndex(scrollController.scrollPositionPx, width) * width
        val delta = target.roundToInt() - scrollController.scrollPositionPx.roundToInt()
        if (abs(delta) <= 1) {
            scrollController.snapping = false
            scrollController.scrollPositionPx = target
            scrollController.refreshAll()
            return
        }
        scrollController.snapTargetPositionPx = target
        scrollController.snapping = true
        scrollController.scroller.startScroll(
            scrollController.scrollPositionPx.roundToInt().coerceAtLeast(0),
            0,
            delta,
            0,
            160
        )
        scrollController.requestAnimation()
    }

    private fun handleClick(e: MotionEvent, isSingleTap: Boolean = false): Boolean {
        val x: Float
        val y: Float
        try {
            val pointerId = e.getPointerId(0)
            x = e.getX(pointerId)
            y = e.getY(pointerId)
        } catch (ex: RuntimeException) {
            return false
        }
        val adjustedX = x / canvas.innerDensity
        if (isSingleTap) view?.onClick(adjustedX, y / canvas.innerDensity)
        else view?.onLongClick(adjustedX, y / canvas.innerDensity)
        return true
    }
}
