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
    private var positionMarker: String? = null
    private var useFlipperMarkerStyle: Boolean = false

    fun setPositionMarker(marker: String?, flipperStyle: Boolean = false) {
        positionMarker = marker
        useFlipperMarkerStyle = flipperStyle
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
            val markerId = if (useFlipperMarkerStyle) {
                R.id.widgetPositionMarkerFlipper
            } else {
                R.id.widgetPositionMarker
            }
            remoteViews.setTextViewText(markerId, marker)
            val titleColor = view.findViewById<TextView>(R.id.label)?.currentTextColor
            if (titleColor != null) {
                remoteViews.setTextColor(markerId, titleColor)
            }
            remoteViews.setViewVisibility(markerId, View.VISIBLE)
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

    private fun getBitmapFromView(view: View): Bitmap {
        view.invalidate()
        val width = max(1, view.measuredWidth)
        val height = max(1, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        return bitmap
    }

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

    /**
     * Builds a wrap-content collection item for ListView/GridView. The normal widget
     * wrapper fills the whole widget viewport, which is unsuitable as a list row.
     */
    fun getCollectionItemRemoteViews(width: Int, height: Int): RemoteViews {
        val view = buildView()!!
        measureView(view, width, height)
        refreshData(view)
        if (view.isLayoutRequested) measureView(view, width, height)
        val remoteViews = RemoteViews(context.packageName, R.layout.widget_collection_item)
        remoteViews.setImageViewBitmap(R.id.imageView, getBitmapFromView(view))
        positionMarker?.let { marker ->
            remoteViews.setTextViewText(R.id.widgetPositionMarker, marker)
            val titleColor = view.findViewById<TextView>(R.id.label)?.currentTextColor
            if (titleColor != null) {
                remoteViews.setTextColor(R.id.widgetPositionMarker, titleColor)
            }
            remoteViews.setViewVisibility(R.id.widgetPositionMarker, View.VISIBLE)
        }
        return remoteViews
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
