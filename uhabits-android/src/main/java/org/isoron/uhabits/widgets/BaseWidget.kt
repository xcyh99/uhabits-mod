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
package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec
import android.widget.RemoteViews
import android.widget.TextView
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.preferences.WidgetPreferences
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.widgets.views.GraphWidgetView
import org.isoron.uhabits.intents.PendingIntentFactory
import org.isoron.uhabits.utils.ColorUtils.getContrastingTextColor
import org.isoron.uhabits.utils.StyledResources
import kotlin.math.max

internal const val STACK_MARKER_TITLE_COLOR = Int.MIN_VALUE

abstract class BaseWidget(val context: Context, val id: Int, val stacked: Boolean) {
    private val widgetPrefs: WidgetPreferences
    protected val prefs: Preferences
    protected val pendingIntentFactory: PendingIntentFactory
    protected val commandRunner: CommandRunner

    /** Resolve the widget theme from the app preference, falling back to the system theme. */
    protected val isDarkWidgetTheme: Boolean
        get() = when (prefs.theme) {
            ThemeSwitcher.THEME_DARK -> true
            ThemeSwitcher.THEME_LIGHT -> false
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }

    protected fun applyWidgetTitleColor(view: GraphWidgetView) {
        val cardBackground = StyledResources(context).getColor(R.attr.cardBgColor)
        view.setTitleColor(getContrastingTextColor(cardBackground, preferedBackgroundAlpha, isDarkWidgetTheme))
    }
    private var dimensions: WidgetDimensions
    private var positionMarker: CharSequence? = null
    private var stackMarkerColors: List<Int>? = null
    private var useFlipperMarkerStyle: Boolean = false
    private var useManualNavigationMarkers: Boolean = false
    private var useHistoryStackMarkerPosition: Boolean = false
    private var historyStackMarkerTopPaddingDp: Float = 6f
    private var useCheckmarkStackMarkerPosition: Boolean = false
    private var checkmarkStackMarkerTopPaddingDp: Float = 5f
    private var manualMarkerStatuses: List<Boolean>? = null
    private var manualMarkerCurrentIndex: Int = 0

    fun setPositionMarker(
        marker: CharSequence?,
        flipperStyle: Boolean = false,
        manualNavigation: Boolean = false,
        historyStackPosition: Boolean = false,
        checkmarkStackPosition: Boolean = false
    ) {
        positionMarker = marker
        useFlipperMarkerStyle = flipperStyle
        useManualNavigationMarkers = manualNavigation
        useHistoryStackMarkerPosition = historyStackPosition
        useCheckmarkStackMarkerPosition = checkmarkStackPosition
    }

    /**
     * Optional per-position colors for the native STACK marker row.
     * Set only by history stack items; all other widget types and display
     * modes continue using the original single marker text color.
     */
    fun setStackMarkerColors(colors: List<Int>?) {
        stackMarkerColors = colors
    }

    /** Vertical offset for the HISTORY/STACK marker only, in dp. */
    fun setHistoryStackMarkerTopPaddingDp(value: Float) {
        historyStackMarkerTopPaddingDp = value.coerceIn(0f, 30f)
    }

    fun setCheckmarkStackMarkerTopPaddingDp(value: Float) {
        checkmarkStackMarkerTopPaddingDp = value.coerceIn(0f, 30f)
    }

    fun setManualMarkerStatuses(completed: List<Boolean>, currentIndex: Int) {
        manualMarkerStatuses = completed
        manualMarkerCurrentIndex = currentIndex
    }

    /**
     * True when this widget is still using its configured default footprint.
     * The measured View can be larger than the nominal 1x1 size because of
     * launcher/wrapper sizing, so drawing mode must not be inferred from View bounds.
     */
    protected val isDefaultWidgetDimensions: Boolean
        get() = dimensions.portraitWidth == defaultWidth &&
            dimensions.portraitHeight == defaultHeight &&
            dimensions.landscapeWidth == defaultWidth &&
            dimensions.landscapeHeight == defaultHeight

    fun delete() {
        widgetPrefs.removeWidget(id)
    }

    val landscapeRemoteViews: RemoteViews
        get() = getRemoteViews(
            dimensions.landscapeWidth,
            dimensions.landscapeHeight
        )

    abstract fun getOnClickPendingIntent(context: Context): PendingIntent?
    val portraitRemoteViews: RemoteViews
        get() = getRemoteViews(
            dimensions.portraitWidth,
            dimensions.portraitHeight
        )

    abstract fun refreshData(widgetView: View)
    fun setDimensions(dimensions: WidgetDimensions) {
        this.dimensions = dimensions
    }

    fun defaultDimensions(): WidgetDimensions = WidgetDimensions(
        defaultWidth,
        defaultHeight,
        defaultWidth,
        defaultHeight
    )

    protected abstract fun buildView(): View?
    protected abstract val defaultHeight: Int
    protected abstract val defaultWidth: Int
    private fun adjustRemoteViewsPadding(
        remoteViews: RemoteViews,
        view: View,
        width: Int,
        height: Int
    ) {
        val imageWidth = view.measuredWidth
        val imageHeight = view.measuredHeight
        val p = calculatePadding(width, height, imageWidth, imageHeight)
        remoteViews.setViewPadding(R.id.buttonOverlay, p[0], p[1], p[2], p[3])
    }

    private fun buildRemoteViews(
        view: View,
        remoteViews: RemoteViews,
        width: Int,
        height: Int
    ) {
        val bitmap = getBitmapFromView(view)
        remoteViews.setImageViewBitmap(R.id.imageView, bitmap)
        positionMarker?.let { marker ->
            val markerId = when {
                useHistoryStackMarkerPosition -> R.id.widgetPositionMarkerHistoryStack
                useCheckmarkStackMarkerPosition -> R.id.widgetPositionMarkerCheckmarkStack
                useFlipperMarkerStyle -> R.id.widgetPositionMarkerFlipper
                else -> R.id.widgetPositionMarker
            }
            val titleColor = view.findViewById<TextView>(R.id.label)?.currentTextColor
            val stackColors = stackMarkerColors
            if (stackColors != null && !useFlipperMarkerStyle && !useManualNavigationMarkers) {
                val markerText = marker.toString()
                val coloredMarker = SpannableString(markerText)
                stackColors.take(markerText.length).forEachIndexed { index, color ->
                    val resolvedColor = if (color == STACK_MARKER_TITLE_COLOR) {
                        titleColor ?: android.graphics.Color.WHITE
                    } else color
                    coloredMarker.setSpan(
                        ForegroundColorSpan(resolvedColor),
                        index,
                        index + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                remoteViews.setTextViewText(markerId, coloredMarker)
            } else {
                remoteViews.setTextViewText(markerId, marker)
                if (titleColor != null) {
                    remoteViews.setTextColor(markerId, titleColor)
                }
            }
            remoteViews.setViewVisibility(markerId, View.VISIBLE)
            if (useHistoryStackMarkerPosition) {
                val topPadding = (historyStackMarkerTopPaddingDp * context.resources.displayMetrics.density + 0.5f).toInt()
                remoteViews.setViewPadding(markerId, 0, topPadding, 0, 0)
            } else if (useCheckmarkStackMarkerPosition) {
                val topPadding = (checkmarkStackMarkerTopPaddingDp * context.resources.displayMetrics.density + 0.5f).toInt()
                remoteViews.setViewPadding(markerId, 0, topPadding, 0, 0)
            }
            if (useManualNavigationMarkers) {
                // Recreate the original marker row at the same top position, with
                // equal outer diameters for filled and hollow circles. Completed
                // habits get a separate small dot above their corresponding circle.
                remoteViews.setViewVisibility(markerId, View.GONE)
                val statuses = manualMarkerStatuses
                if (statuses != null && statuses.isNotEmpty()) {
                    val density = context.resources.displayMetrics.density
                    val scaledDensity = context.resources.displayMetrics.scaledDensity
                    val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 5f * scaledDensity
                        typeface = android.graphics.Typeface.DEFAULT
                    }
                    val markerText = marker.toString()
                    val bitmapWidth = kotlin.math.ceil(markerPaint.measureText(markerText)).toInt().coerceAtLeast(1)
                    val outerRadius = 2f * density
                    val outlineWidth = 0.5f * density
                    val statusHalfHeight = 1f * density
                    val statusHalfWidth = 2.5f * density
                    val statusGap = 1f * density
                    // Keep the completed-status indicator centered at the original
                    // dot position; the main circle row remains fixed.
                    val statusBottom = 1.5f * density
                    val statusCenterY = statusBottom - statusHalfHeight
                    val centerY = outerRadius + statusGap + statusBottom
                    val bitmapHeight = kotlin.math.ceil(centerY + outerRadius).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = titleColor ?: android.graphics.Color.WHITE
                    }
                    statuses.forEachIndexed { index, completed ->
                        val charStart = index * 2
                        val prefixWidth = markerPaint.measureText(markerText.substring(0, charStart))
                        val symbolWidth = markerPaint.measureText(markerText.substring(charStart, charStart + 1))
                        val centerX = prefixWidth + symbolWidth / 2f

                        dotPaint.style = if (index == manualMarkerCurrentIndex) {
                            Paint.Style.FILL
                        } else {
                            Paint.Style.STROKE
                        }
                        dotPaint.strokeWidth = outlineWidth
                        val circleRadius = if (index == manualMarkerCurrentIndex) {
                            outerRadius
                        } else {
                            outerRadius - outlineWidth / 2f
                        }
                        canvas.drawCircle(centerX, centerY, circleRadius, dotPaint)

                        if (completed) {
                            dotPaint.style = Paint.Style.FILL
                            canvas.drawRoundRect(
                                centerX - statusHalfWidth,
                                statusCenterY - statusHalfHeight,
                                centerX + statusHalfWidth,
                                statusCenterY + statusHalfHeight,
                                statusHalfHeight,
                                statusHalfHeight,
                                dotPaint
                            )
                        }
                    }
                    remoteViews.setImageViewBitmap(R.id.widgetManualPositionMarkers, bitmap)
                    remoteViews.setViewVisibility(R.id.widgetManualPositionMarkers, View.VISIBLE)
                }

                if (titleColor != null) {
                    remoteViews.setTextColor(R.id.widgetManualPreviousMarker, titleColor)
                    remoteViews.setTextColor(R.id.widgetManualNextMarker, titleColor)
                }
                remoteViews.setTextViewText(R.id.widgetManualPreviousMarker, "◀")
                remoteViews.setTextViewText(R.id.widgetManualNextMarker, "▶")
                remoteViews.setViewVisibility(R.id.widgetManualPreviousMarker, View.VISIBLE)
                remoteViews.setViewVisibility(R.id.widgetManualNextMarker, View.VISIBLE)
            }
        }
        adjustRemoteViewsPadding(remoteViews, view, width, height)
        val onClickIntent = getOnClickPendingIntent(context)
        if (onClickIntent != null) remoteViews.setOnClickPendingIntent(R.id.button, onClickIntent)
    }

    private fun calculatePadding(
        entireWidth: Int,
        entireHeight: Int,
        imageWidth: Int,
        imageHeight: Int
    ): IntArray {
        val w = ((entireWidth.toFloat() - imageWidth) / 2).toInt()
        val h = ((entireHeight.toFloat() - imageHeight) / 2).toInt()
        return intArrayOf(w, h, w, h)
    }

    private fun getBitmapFromView(view: View): Bitmap = renderWidgetViewToBitmap(view)

    protected open fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val view = buildView()!!
        measureView(view, width, height)
        refreshData(view)
        if (view.isLayoutRequested) measureView(view, width, height)
        val remoteViews = RemoteViews(context.packageName, R.layout.widget_wrapper)
        buildRemoteViews(view, remoteViews, width, height)
        return remoteViews
    }

    private fun measureView(view: View, w: Int, h: Int) {
        var width = w
        var height = h
        val inflater = LayoutInflater.from(context)
        val entireView = inflater.inflate(R.layout.widget_wrapper, null)
        var specWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        var specHeight = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        entireView.measure(specWidth, specHeight)
        entireView.layout(
            0,
            0,
            entireView.measuredWidth,
            entireView.measuredHeight
        )
        val imageView = entireView.findViewById<View>(R.id.imageView)
        width = imageView.measuredWidth
        height = imageView.measuredHeight
        specWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        specHeight = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        view.measure(specWidth, specHeight)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    protected val preferedBackgroundAlpha: Int
        get() {
            return if (stacked) {
                255
            } else {
                prefs.widgetOpacity
            }
        }

    init {
        val app = context.applicationContext as HabitsApplication
        widgetPrefs = app.component.widgetPreferences
        prefs = app.component.preferences
        commandRunner = app.component.commandRunner
        pendingIntentFactory = app.component.pendingIntentFactory
        dimensions = WidgetDimensions(
            defaultWidth,
            defaultHeight,
            defaultWidth,
            defaultHeight
        )
    }
}


/** Shared RemoteViews transport used by BaseWidget and custom widget rows. */
internal fun renderWidgetViewToBitmap(view: View): Bitmap {
    view.invalidate()
    val width = max(1, view.measuredWidth)
    val height = max(1, view.measuredHeight)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    return bitmap
}
