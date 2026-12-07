package org.isoron.uhabits.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.HabitsApplication

/**
 * Controls manual and timed page changes for the enhanced carousel.
 * A single receiver owns the current page and the next scheduled advance,
 * keeping the page counter synchronized with automatic as well as manual turns.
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
        val pausedKey = pausedKey(widgetId)
        var nextIndex = currentIndex
        var paused = prefs.getBoolean(pausedKey, false)

        when (intent.action) {
            ACTION_PREVIOUS -> nextIndex = (currentIndex - 1 + total) % total
            ACTION_NEXT, ACTION_AUTO_NEXT -> {
                if (intent.action == ACTION_AUTO_NEXT && paused) return
                nextIndex = (currentIndex + 1) % total
            }
            ACTION_TOGGLE_PAUSE -> paused = !paused
            else -> return
        }

        prefs.edit()
            .putInt(indexKey, nextIndex)
            .putBoolean(pausedKey, paused)
            .apply()

        val views = RemoteViews(context.packageName, R.layout.multi_habit_enhanced_flipper_widget)
        views.setDisplayedChild(R.id.multiHabitCollectionView, nextIndex)
        views.setTextViewText(R.id.carouselPage, "${nextIndex + 1} / $total")
        views.setTextColor(
            R.id.carouselPage,
            if (paused) Color.RED else Color.WHITE
        )
        AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(widgetId, views)

        val interval = prefs.getInt(intervalKey(widgetId), 5).coerceIn(3, 60)
        schedule(context, widgetId, interval, !paused)
    }

    companion object {
        const val PREFS = "multi_widget_carousel"
        const val EXTRA_WIDGET_ID = "carousel_widget_id"
        const val ACTION_PREVIOUS = "org.isoron.uhabits.CAROUSEL_PREVIOUS"
        const val ACTION_NEXT = "org.isoron.uhabits.CAROUSEL_NEXT"
        const val ACTION_TOGGLE_PAUSE = "org.isoron.uhabits.CAROUSEL_TOGGLE_PAUSE"
        const val ACTION_AUTO_NEXT = "org.isoron.uhabits.CAROUSEL_AUTO_NEXT"

        fun intervalKey(id: Int) = "carousel_interval_$id"
        fun pausedKey(id: Int) = "carousel_paused_$id"
        fun arrowsKey(id: Int) = "carousel_arrows_$id"
        fun separateNavigationKey(id: Int) = "carousel_separate_navigation_$id"
        fun indexKey(id: Int) = "carousel_index_$id"

        fun schedule(context: Context, widgetId: Int, intervalSeconds: Int, enabled: Boolean) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, CarouselControlReceiver::class.java).apply {
                action = ACTION_AUTO_NEXT
                data = android.net.Uri.parse("uhabits-carousel://$widgetId/auto")
                putExtra(EXTRA_WIDGET_ID, widgetId)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 4,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pendingIntent)
            if (enabled) {
                alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + intervalSeconds.coerceIn(3, 60) * 1000L,
                    pendingIntent
                )
            }
        }
    }
}
