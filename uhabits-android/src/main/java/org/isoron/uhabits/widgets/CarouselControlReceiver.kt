package org.isoron.uhabits.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import org.isoron.uhabits.HabitsApplication

/**
 * Handles the enhanced carousel's navigation and pause controls.
 * Partial RemoteViews updates preserve the existing remote adapter and its data.
 */
class CarouselControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val app = context.applicationContext as HabitsApplication
        val widgetPreferences = app.component.widgetPreferences
        val total = widgetPreferences.getHabitIdsFromWidgetId(widgetId).size
        if (total <= 0) return

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val indexKey = indexKey(widgetId)
        val currentIndex = prefs.getInt(indexKey, 0).coerceIn(0, total - 1)
        val views = RemoteViews(context.packageName, R.layout.multi_habit_enhanced_flipper_widget)

        when (intent.action) {
            ACTION_PREVIOUS -> {
                val next = (currentIndex - 1 + total) % total
                prefs.edit().putInt(indexKey, next).apply()
                views.showPrevious(R.id.multiHabitCollectionView)
                views.setTextViewText(R.id.carouselPage, "${next + 1} / $total")
            }
            ACTION_NEXT -> {
                val next = (currentIndex + 1) % total
                prefs.edit().putInt(indexKey, next).apply()
                views.showNext(R.id.multiHabitCollectionView)
                views.setTextViewText(R.id.carouselPage, "${next + 1} / $total")
            }
            ACTION_TOGGLE_PAUSE -> {
                val paused = !prefs.getBoolean(pausedKey(widgetId), false)
                prefs.edit().putBoolean(pausedKey(widgetId), paused).apply()
                val interval = prefs.getInt(intervalKey(widgetId), 5).coerceIn(3, 60)
                views.setFlipping(R.id.multiHabitCollectionView, !paused, interval * 1000)
                views.setTextColor(
                    R.id.carouselPage,
                    if (paused) Color.RED else Color.WHITE
                )
            }
            else -> return
        }
        AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(widgetId, views)
    }

    companion object {
        const val PREFS = "multi_widget_carousel"
        const val EXTRA_WIDGET_ID = "carousel_widget_id"
        const val ACTION_PREVIOUS = "org.isoron.uhabits.CAROUSEL_PREVIOUS"
        const val ACTION_NEXT = "org.isoron.uhabits.CAROUSEL_NEXT"
        const val ACTION_TOGGLE_PAUSE = "org.isoron.uhabits.CAROUSEL_TOGGLE_PAUSE"

        fun intervalKey(id: Int) = "carousel_interval_$id"
        fun pausedKey(id: Int) = "carousel_paused_$id"
        fun arrowsKey(id: Int) = "carousel_arrows_$id"
        fun separateNavigationKey(id: Int) = "carousel_separate_navigation_$id"
        private fun indexKey(id: Int) = "carousel_index_$id"
    }
}
