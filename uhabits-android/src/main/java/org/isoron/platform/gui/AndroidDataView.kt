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
import kotlin.math.max

/**
 * An AndroidView that implements scrolling.
 */
class AndroidDataView(
    context: Context,
    attrs: AttributeSet? = null
) : AndroidView<DataView>(context, attrs),
    GestureDetector.OnGestureListener,
    {

    private val detector = GestureDetector(context, this)
    private val scroller = OverScroller(context)
    var onDataOffsetChanged: ((Int) -> Unit)? = null
    var onDataDrawn: (() -> Unit)? = null
    private var pendingDataOffset: Int? = null


    override fun onTouchEvent(event: MotionEvent) = detector.onTouchEvent(event)
    override fun onDown(e: MotionEvent): Boolean {
        // Match HorizontalScrollView: a new touch interrupts the previous fling
        // at its current position instead of letting the old animation fight the finger.
        scroller.forceFinished(true)
        return true
    }
    override fun onShowPress(e: MotionEvent) = Unit

    override fun onSingleTapUp(e: MotionEvent): Boolean {
        return handleClick(e, true)
    }

    override fun onLongPress(e: MotionEvent) {
        handleClick(e)
    }

    override fun onScroll(
        e1: MotionEvent?,
        e2: MotionEvent,
        dx: Float,
        dy: Float
    ): Boolean {
        if (abs(dx) > abs(dy)) {
            val parent = parent
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        scroller.startScroll(
            scroller.currX,
            scroller.currY,
            -dx.toInt(),
            dy.toInt(),
            0
        )
        scroller.computeScrollOffset()
        updateDataOffset()
        return true
    }

    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float
    ): Boolean {
        if (abs(velocityX) <= abs(velocityY)) return false
        // Use the platform OverScroller's native fling curve and full gesture
        // velocity, like the HorizontalScrollView used by the title navigation.
        scroller.fling(
            scroller.currX,
            0,
            velocityX.toInt(),
            0,
            0,
            Integer.MAX_VALUE,
            0,
            0
        )
        postInvalidateOnAnimation()
        return true
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            updateDataOffset()
            if (!scroller.isFinished) postInvalidateOnAnimation()
        }
    }

    fun resetDataOffset() {
        scroller.forceFinished(true)
        scroller.startScroll(scroller.currX, 0, -scroller.currX, 0, 0)
        scroller.computeScrollOffset()
        updateDataOffset()
    }

    /**
     * Synchronizes the internal scroller with a chart offset changed by the
     * paired calendar row. This keeps subsequent touch scrolling continuous.
     */
    fun scrollToDataOffset(offset: Int) {
        val data = view ?: return
        val safeOffset = max(0, offset)
        // HistoryChart computes its column width on its first draw. Defer
        // synchronizing the Scroller until that measurement is available.
        if (data.dataColumnWidth <= 1.0) {
            data.dataOffset = safeOffset
            pendingDataOffset = safeOffset
            postInvalidate()
            return
        }
        val columnWidth = (data.dataColumnWidth * canvas.innerDensity).toInt().coerceAtLeast(1)
        val targetX = safeOffset * columnWidth
        scroller.forceFinished(true)
        scroller.startScroll(targetX, 0, 0, 0, 0)
        scroller.computeScrollOffset()
        if (data.dataOffset != safeOffset) {
            data.dataOffset = safeOffset
            onDataOffsetChanged?.invoke(safeOffset)
        }
        postInvalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        onDataDrawn?.invoke()
        val pending = pendingDataOffset ?: return
        pendingDataOffset = null
        scrollToDataOffset(pending)
    }

    private fun updateDataOffset() {
        view?.let { v ->
            var newDataOffset: Int =
                scroller.currX / (v.dataColumnWidth * canvas.innerDensity).toInt()
            newDataOffset = max(0, newDataOffset)
            if (newDataOffset != v.dataOffset) {
                v.dataOffset = newDataOffset
                onDataOffsetChanged?.invoke(newDataOffset)
                postInvalidate()
            }
        }
    }

    private fun handleClick(e: MotionEvent, isSingleTap: Boolean = false): Boolean {
        val x: Float
        val y: Float
        try {
            val pointerId = e.getPointerId(0)
            x = e.getX(pointerId)
            y = e.getY(pointerId)
        } catch (ex: RuntimeException) {
            // Android often throws IllegalArgumentException here. Apparently,
            // the pointer id may become invalid shortly after calling
            // e.getPointerId.
            return false
        }
        if (isSingleTap) {
            view?.onClick(x / canvas.innerDensity, y / canvas.innerDensity)
        } else {
            view?.onLongClick(x / canvas.innerDensity, y / canvas.innerDensity)
        }
        return true
    }
}
