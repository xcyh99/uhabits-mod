package org.isoron.uhabits.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.HabitsApplication

/**
 * Handles manual page changes for the enhanced multi-habit page widget.
 */
class CarouselControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val app = context.applicationContext as HabitsApplication
        val total = app.component.widgetPreferences.getHabitIdsFromWidgetId(widgetId).size
        if (total <= 0) return

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val indexKey = indexKey(widgetId)
        val currentIndex = prefs.getInt(indexKey, 0).coerceIn(0, total - 1)
        val nextIndex = when (intent.action) {
            ACTION_PREVIOUS -> (currentIndex - 1 + total) % total
            ACTION_NEXT -> (currentIndex + 1) % total
            else -> return
        }

        prefs.edit().putInt(indexKey, nextIndex).apply()

        val views = RemoteViews(context.packageName, R.layout.multi_habit_enhanced_flipper_widget)
        views.setDisplayedChild(R.id.multiHabitCollectionView, nextIndex)
        views.setTextViewText(R.id.carouselPage, "${nextIndex + 1} / $total")
        AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(widgetId, views)
    }

    companion object {
        const val PREFS = "multi_widget_carousel"
        const val EXTRA_WIDGET_ID = "carousel_widget_id"
        const val ACTION_PREVIOUS = "org.isoron.uhabits.CAROUSEL_PREVIOUS"
        const val ACTION_NEXT = "org.isoron.uhabits.CAROUSEL_NEXT"

        fun indexKey(id: Int) = "carousel_index_$id"
    }
}
