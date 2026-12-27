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

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitNotFoundException
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.preferences.WidgetPreferences
import org.isoron.uhabits.utils.InterfaceUtils.dpToPixels
import java.util.ArrayList

abstract class BaseWidgetProvider : AppWidgetProvider() {
    /** Collection widgets must keep the launcher update broadcast alive until their RemoteViews are submitted. */
    protected open val keepUpdateBroadcastAlive: Boolean = false

    override fun onReceive(context: Context, intent: android.content.Intent) {
        ComboWidgetTrace.log(context, "provider=${javaClass.simpleName} onReceive action=${intent.action} ids=${intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)?.contentToString()}")
        super.onReceive(context, intent)
    }

    private lateinit var habits: HabitList
    lateinit var preferences: Preferences
        private set
    private lateinit var widgetPrefs: WidgetPreferences
    fun getDimensionsFromOptions(
        ctx: Context,
        options: Bundle,
        widgetId: Int,
        fallback: WidgetDimensions
    ): WidgetDimensions {
        val maxWidth = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat()
        ).toInt()
        val maxHeight = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
        ).toInt()
        val minWidth = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        ).toInt()
        val minHeight = dpToPixels(
            ctx,
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat()
        ).toInt()

        // Some launchers briefly send incomplete widget options during restore,
        // resize, or process recreation. A zero/tiny dimension would otherwise
        // produce a nearly 1px bitmap. Keep the last known good size per widget.
        val stored = ctx.getSharedPreferences("widget_dimensions", Context.MODE_PRIVATE)
        val minimumValidSize = dpToPixels(ctx, 40f).toInt().coerceAtLeast(1)
        fun resolve(key: String, candidate: Int, defaultValue: Int): Int {
            if (candidate >= minimumValidSize) return candidate
            return stored.getInt("widget_${widgetId}_${key}", defaultValue)
                .takeIf { it >= minimumValidSize } ?: defaultValue
        }

        val resolved = WidgetDimensions(
            resolve("portrait_width", minWidth, fallback.portraitWidth),
            resolve("portrait_height", maxHeight, fallback.portraitHeight),
            resolve("landscape_width", maxWidth, fallback.landscapeWidth),
            resolve("landscape_height", minHeight, fallback.landscapeHeight)
        )
        stored.edit()
            .putInt("widget_${widgetId}_portrait_width", resolved.portraitWidth)
            .putInt("widget_${widgetId}_portrait_height", resolved.portraitHeight)
            .putInt("widget_${widgetId}_landscape_width", resolved.landscapeWidth)
            .putInt("widget_${widgetId}_landscape_height", resolved.landscapeHeight)
            .apply()
        return resolved
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle
    ) {
        try {
            ComboWidgetTrace.log(context, "provider=${javaClass.simpleName} onAppWidgetOptionsChanged widgetId=$widgetId options=$options")
            updateDependencies(context)
            context.setTheme(R.style.WidgetTheme)

            // Launcher implementations may dispatch this callback again when the
            // widget is shown, even though its actual cell dimensions did not change.
            // Re-submitting RemoteViews in that case rebinds the collection adapter
            // and can make multi-habit cards briefly disappear/reload.
            val dimensionPrefs = context.getSharedPreferences("widget_dimensions", Context.MODE_PRIVATE)
            val prefix = "widget_${widgetId}_"
            val previousPortraitWidth = dimensionPrefs.getInt(prefix + "portrait_width", Int.MIN_VALUE)
            val previousPortraitHeight = dimensionPrefs.getInt(prefix + "portrait_height", Int.MIN_VALUE)
            val previousLandscapeWidth = dimensionPrefs.getInt(prefix + "landscape_width", Int.MIN_VALUE)
            val previousLandscapeHeight = dimensionPrefs.getInt(prefix + "landscape_height", Int.MIN_VALUE)

            val widget = getWidgetFromId(context, widgetId)
            val dims = getDimensionsFromOptions(context, options, widgetId, widget.defaultDimensions())
            widget.setDimensions(dims)

            val dimensionsChanged =
                previousPortraitWidth != dims.portraitWidth ||
                previousPortraitHeight != dims.portraitHeight ||
                previousLandscapeWidth != dims.landscapeWidth ||
                previousLandscapeHeight != dims.landscapeHeight

            if (!dimensionsChanged) {
                Log.i("ShiziWidget", "Skip unchanged options callback for widgetId=$widgetId")
                return
            }

            updateAppWidget(manager, widget)
        } catch (e: RuntimeException) {
            ComboWidgetTrace.logError(context, "${javaClass.simpleName} widgetId=$widgetId", e)
            drawErrorWidget(context, manager, widgetId, e)
            e.printStackTrace()
        }
    }

    override fun onDeleted(context: Context?, ids: IntArray?) {
        if (context == null) throw RuntimeException("context is null")
        if (ids == null) throw RuntimeException("ids is null")
        updateDependencies(context)
        for (id in ids) {
            try {
                val widget = getWidgetFromId(context, id)
                widget.delete()
            } catch (e: HabitNotFoundException) {
                // The selected habit may already have been removed. Its widget
                // preferences still belong to this launcher instance and must not
                // survive deletion, otherwise a later reused AppWidget ID can
                // inherit an unrelated stale habit mapping.
                ComboWidgetTrace.log(context, "provider=${javaClass.simpleName} deleted widgetId=$id with missing habit; clearing stale preferences")
                e.printStackTrace()
            } finally {
                // Clear by the actual launcher widget ID even if constructing the
                // widget failed before BaseWidget.delete() could run.
                widgetPrefs.removeWidget(id)
            }
        }
    }

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray
    ) {
        ComboWidgetTrace.log(
            context,
            "provider=${javaClass.simpleName} onUpdate ids=${widgetIds.contentToString()} " +
                "keepBroadcastAlive=${keepUpdateBroadcastAlive}"
        )
        if (!keepUpdateBroadcastAlive) {
            updateDependencies(context)
            context.setTheme(R.style.WidgetTheme)
            Thread {
                if (Looper.myLooper() == null) Looper.prepare()
                for (id in widgetIds) update(context, manager, id)
            }.start()
            return
        }

        // AppWidgetProvider dispatches onUpdate from its broadcast receiver. Keep
        // this broadcast pending while the collection RemoteViews (including the
        // RemoteAdapter and click-intent template) are actually submitted. A
        // detached worker could otherwise outlive the receiver process and leave
        // the launcher showing only its empty/loading surface after boot.
        val pendingResult = goAsync()
        try {
            Thread({
                try {
                    if (Looper.myLooper() == null) Looper.prepare()
                    updateDependencies(context)
                    context.setTheme(R.style.WidgetTheme)
                    for (id in widgetIds) update(context, manager, id)
                } catch (e: Exception) {
                    ComboWidgetTrace.logError(context, "${javaClass.simpleName} async onUpdate", e)
                } finally {
                    pendingResult.finish()
                }
            }, "CollectionWidgetUpdate-${javaClass.simpleName}").start()
        } catch (e: Exception) {
            pendingResult.finish()
            ComboWidgetTrace.logError(context, "${javaClass.simpleName} could not start update worker", e)
        }
    }

    /**
     * Synchronous, per-instance refresh used by the explicit fault-recovery flow.
     * Unlike the normal launcher callback, this returns only after each app-side
     * RemoteViews build/update attempt has completed.
     */
    fun refreshNow(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray
    ): List<Int> {
        if (Looper.myLooper() == null) Looper.prepare()
        updateDependencies(context)
        context.setTheme(R.style.WidgetTheme)
        val failedIds = mutableListOf<Int>()
        widgetIds.forEach { id ->
            if (!update(context, manager, id)) failedIds.add(id)
        }
        return failedIds
    }

    protected fun getHabitsFromWidgetId(widgetId: Int): List<Habit> {
        val selectedIds = widgetPrefs.getHabitIdsFromWidgetId(widgetId)
        val selectedHabits = ArrayList<Habit>(selectedIds.size)
        for (id in selectedIds) {
            val h = habits.getById(id) ?: throw HabitNotFoundException()
            selectedHabits.add(h)
        }
        return selectedHabits
    }

    protected abstract fun getWidgetFromId(
        context: Context,
        id: Int
    ): BaseWidget

    private fun drawErrorWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        e: RuntimeException
    ) {
        val errorView = RemoteViews(context.packageName, R.layout.widget_error)
        val detail = if (e is HabitNotFoundException) {
            context.getString(R.string.habit_not_found)
        } else {
            e.javaClass.simpleName + ": " + (e.message ?: "no detail")
        }
        Log.e("ShiziWidget", "Widget " + widgetId + " failed to render: " + detail, e)
        errorView.setCharSequence(R.id.label, "setText", detail)
        manager.updateAppWidget(widgetId, errorView)
    }

    private fun update(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int
    ): Boolean {
        return try {
            val widget = getWidgetFromId(context, widgetId)
            val options = manager.getAppWidgetOptions(widgetId)
            widget.setDimensions(getDimensionsFromOptions(context, options, widgetId, widget.defaultDimensions()))
            updateAppWidget(manager, widget)
            ComboWidgetTrace.log(context, "provider=${javaClass.simpleName} widgetId=$widgetId RemoteViews submitted")
            true
        } catch (e: RuntimeException) {
            ComboWidgetTrace.logError(context, "${javaClass.simpleName} widgetId=${widgetId} render/update", e)
            // A generic error RemoteViews replaces the collection root layout and
            // drops its RemoteAdapter + PendingIntent template. Preserve the last
            // submitted collection surface so recovery can retry a safe rebind.
            if (!isMultiHabitCollection(widgetId)) {
                runCatching { drawErrorWidget(context, manager, widgetId, e) }
                    .onFailure { ComboWidgetTrace.logError(context, "${javaClass.simpleName} widgetId=${widgetId} fallback", it) }
            } else {
                ComboWidgetTrace.log(context, "COLLECTION_UPDATE preserve_existing_remoteviews widgetId=${widgetId}")
            }
            e.printStackTrace()
            false
        }
    }

    private fun isMultiHabitCollection(widgetId: Int): Boolean =
        runCatching { widgetPrefs.getHabitIdsFromWidgetId(widgetId).size > 1 }.getOrDefault(false)

    private fun updateDependencies(context: Context) {
        val app = context.applicationContext as HabitsApplication
        habits = app.component.habitList
        preferences = app.component.preferences
        widgetPrefs = app.component.widgetPreferences
    }

    companion object {
        fun updateAppWidget(
            manager: AppWidgetManager,
            widget: BaseWidget
        ) {
            val landscape = widget.landscapeRemoteViews
            val portrait = widget.portraitRemoteViews
            val views = RemoteViews(landscape, portrait)
            manager.updateAppWidget(widget.id, views)
        }
    }
}
