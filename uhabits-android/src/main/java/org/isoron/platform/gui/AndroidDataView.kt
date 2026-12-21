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
 * Pixel-based horizontal scrolling. Calendar data stays indexed by whole weeks;
 * the remaining pixel offset is applied as a canvas translation.
 */
class AndroidDataView(
    context: Context,
    attrs: AttributeSet? = null
) : AndroidView<DataView>(context, attrs), GestureDetector.OnGestureListener {

    private val detector = GestureDetector(context, this)
    private val scroller = OverScroller(context)
    var onDataOffsetChanged: ((Int) -> Unit)? = null
    var onScrollPositionChanged: ((Int, Float) -> Unit)? = null
    var onDataDrawn: (() -> Unit)? = null

    private var scrollPositionPx = 0f
    private var pendingDataPosition: Pair<Int, Float>? = null
    private var flingStarted = false
    private var snapping = false
    private var snapTargetPositionPx = 0f
    /** Last physical scroll direction; resolves an exact 50% tie consistently. */
    private var lastScrollDirection = 1

    /** Direction is shared by stacked calendar rows so an exact 50% tie
     * resolves identically no matter which row receives the next gesture. */
    val physicalScrollDirection: Int
        get() = lastScrollDirection

    /**
     * Continuous pixel remainder inside the current week column.
     * The whole-column index advances only at a full-column boundary while moving;
     * the 50% nearest-column decision is reserved for the final snap.
     */
    val fractionalOffsetPx: Float
        get() {
            val width = columnWidthPx()
            if (width <= 1f) return 0f
            val anchor = floor(scrollPositionPx / width).toInt().coerceAtLeast(0)
            return scrollPositionPx - anchor * width
        }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = detector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> if (!flingStarted) startSnapToColumn()
            MotionEvent.ACTION_CANCEL -> if (!flingStarted) startSnapToColumn()
        }
        return handled
    }

    override fun onDown(e: MotionEvent): Boolean {
        scroller.forceFinished(true)
        flingStarted = false
        snapping = false
        return true
    }

    override fun onShowPress(e: MotionEvent) = Unit
    override fun onSingleTapUp(e: MotionEvent): Boolean = handleClick(e, true)
    override fun onLongPress(e: MotionEvent) { handleClick(e) }

    override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
        if (abs(dx) > abs(dy)) {
            parent?.requestDisallowInterceptTouchEvent(true)
            scroller.forceFinished(true)
            flingStarted = false
            snapping = false
            val previousPosition = scrollPositionPx
            val movingTowardToday = dx > 0f && view?.dataOffset == 0
            if (movingTowardToday) {
                // The newest edge is a hard boundary. A fractional remainder
                // must not let a leftward gesture pull today's calendar away.
                lastScrollDirection = -1
                scrollPositionPx = 0f
            } else {
                scrollPositionPx = (scrollPositionPx - dx).coerceAtLeast(0f)
                if (scrollPositionPx != previousPosition) {
                    lastScrollDirection = if (scrollPositionPx > previousPosition) 1 else -1
                }
            }
            updateDataOffset()
            postInvalidateOnAnimation()
        }
        return true
    }

    override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
        if (abs(velocityX) <= abs(velocityY) || columnWidthPx() <= 1f) return false
        // A leftward fling at the newest edge cannot reveal dates newer
        // than today. Clear any stale fractional remainder instead of
        // allowing the edge to drift before the final snap.
        if (velocityX < 0f && view?.dataOffset == 0) {
            lastScrollDirection = -1
            scroller.forceFinished(true)
            flingStarted = false
            snapping = false
            scrollPositionPx = 0f
            updateDataOffset()
            postInvalidate()
            return true
        }
        flingStarted = true
        snapping = false
        lastScrollDirection = if (velocityX >= 0f) 1 else -1
        scroller.fling(
            scrollPositionPx.roundToInt().coerceAtLeast(0), 0, velocityX.toInt(), 0,
            0, Int.MAX_VALUE, 0, 0
        )
        postInvalidateOnAnimation()
        return true
    }

    override fun computeScroll() {
        val active = scroller.computeScrollOffset()
        if (active) {
            val nextPosition = scroller.currX.toFloat().coerceAtLeast(0f)
            if (nextPosition != scrollPositionPx) {
                lastScrollDirection = if (nextPosition > scrollPositionPx) 1 else -1
            }
            scrollPositionPx = nextPosition
            updateDataOffset()
        }
        if (!active || scroller.isFinished) {
            if (flingStarted) {
                flingStarted = false
                startSnapToColumn()
            } else if (snapping) {
                snapping = false
                scrollPositionPx = snapTargetPositionPx
                updateDataOffset()
                postInvalidate()
            }
        } else {
            postInvalidateOnAnimation()
        }
    }

    fun resetDataOffset() = scrollToDataOffset(0)
    fun scrollToDataOffset(offset: Int) = scrollToDataPosition(offset, 0f)

    /** Synchronize whole-column offset and fractional pixel remainder. */
    fun scrollToDataPosition(
        offset: Int,
        fractionalPixels: Float,
        physicalDirection: Int? = null
    ) {
        val data = view ?: return
        physicalDirection?.let {
            if (it == -1 || it == 1) lastScrollDirection = it
        }
        val safeOffset = max(0, offset)
        val width = columnWidthPx()
        if (width <= 1f) {
            data.dataOffset = safeOffset
            pendingDataPosition = safeOffset to fractionalPixels.coerceAtLeast(0f)
            postInvalidate()
            return
        }
        // Keep the raw 0..one-column pixel remainder during all movement.
        // The 50% threshold is evaluated only by startSnapToColumn() after
        // the drag/fling has ended; synchronized rows never make their own
        // midpoint decision.
        val remainder = fractionalPixels.coerceIn(0f, width - 0.001f)
        pendingDataPosition = null
        scroller.forceFinished(true)
        flingStarted = false
        snapping = false
        scrollPositionPx = safeOffset * width + remainder
        scroller.startScroll(scrollPositionPx.roundToInt(), 0, 0, 0, 0)
        scroller.computeScrollOffset()
        if (data.dataOffset != safeOffset) {
            data.dataOffset = safeOffset
            onDataOffsetChanged?.invoke(safeOffset)
        }
        onScrollPositionChanged?.invoke(safeOffset, remainder)
        postInvalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        view?.horizontalPixelOffset = (fractionalOffsetPx / resources.displayMetrics.density).toDouble()
        super.onDraw(canvas)
        onDataDrawn?.invoke()
        val pending = pendingDataPosition ?: return
        pendingDataPosition = null
        scrollToDataPosition(pending.first, pending.second)
    }

    private fun columnWidthPx(): Float {
        val data = view ?: return 0f
        return (data.dataColumnWidth * resources.displayMetrics.density.toDouble()).toFloat()
    }

    private fun updateDataOffset() {
        val data = view ?: return
        val width = columnWidthPx()
        if (width <= 1f) return
        // Keep the content continuous while dragging/flinging: advance the data
        // index only after a complete week column has passed. The nearest-column
        // (50%) choice happens once, when the gesture settles.
        val newOffset = floor(scrollPositionPx / width).toInt().coerceAtLeast(0)
        val remainder = scrollPositionPx - newOffset * width
        if (newOffset != data.dataOffset) {
            data.dataOffset = newOffset
            onDataOffsetChanged?.invoke(newOffset)
        }
        onScrollPositionChanged?.invoke(newOffset, remainder)
    }

    /**
     * Select the visible week only after crossing half of its square width.
     * At an exact tie, retain the most recent physical scroll direction.
     */
    private fun nearestColumnIndex(positionPx: Float, width: Float): Int {
        if (width <= 1f) return 0
        val raw = positionPx / width
        val lower = floor(raw).toInt()
        val fraction = raw - lower
        val selected = when {
            fraction < 0.5f -> lower
            fraction > 0.5f -> lower + 1
            lastScrollDirection >= 0 -> lower + 1
            else -> lower
        }
        return selected.coerceAtLeast(0)
    }

    private fun startSnapToColumn() {
        val width = columnWidthPx()
        if (width <= 1f) return
        val atNewestEdgeMovingTowardToday =
            view?.dataOffset == 0 && lastScrollDirection < 0
        val target = if (atNewestEdgeMovingTowardToday) {
            0f
        } else {
            nearestColumnIndex(scrollPositionPx, width) * width
        }
        val delta = target.roundToInt() - scrollPositionPx.roundToInt()
        if (abs(delta) <= 1) {
            snapping = false
            scrollPositionPx = target
            updateDataOffset()
            postInvalidate()
            return
        }
        snapTargetPositionPx = target
        snapping = true
        scroller.startScroll(scrollPositionPx.roundToInt().coerceAtLeast(0), 0, delta, 0, 160)
        postInvalidateOnAnimation()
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
