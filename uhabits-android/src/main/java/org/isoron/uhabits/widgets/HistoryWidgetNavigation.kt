package org.isoron.uhabits.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.receivers.WidgetReceiver

/**
 * Per-widget/per-habit week navigation for history calendars.
 * Offsets are isolated by both widget id and habit id; inactivity resets
 * every habit belonging to the widget.
 */
object HistoryWidgetNavigation {
    private const val PREFS = "history_widget_navigation"
    private const val RESET_DELAY_MS = 3 * 60 * 1000L

    fun getOffset(context: Context, widgetId: Int, habitId: Long): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(offsetKey(widgetId, habitId), 0).coerceAtLeast(0)

    fun setOffset(context: Context, widgetId: Int, habitId: Long, offset: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(offsetKey(widgetId, habitId), offset.coerceAtLeast(0)).apply()
        scheduleReset(context, widgetId)
    }

    fun attachControls(
        context: Context,
        views: RemoteViews,
        widgetId: Int,
        habitId: Long
    ) {
        views.setTextViewText(R.id.historyPreviousButton, "‹")
        views.setTextViewText(R.id.historyNextButton, "›")
        views.setViewVisibility(R.id.historyPreviousButton, View.VISIBLE)
        views.setViewVisibility(
            R.id.historyNextButton,
            if (getOffset(context, widgetId, habitId) > 0) View.VISIBLE else View.GONE
        )
        views.setOnClickPendingIntent(
            R.id.historyPreviousButton,
            navigationPendingIntent(context, widgetId, habitId, WidgetReceiver.ACTION_HISTORY_PREVIOUS)
        )
        views.setOnClickPendingIntent(
            R.id.historyNextButton,
            navigationPendingIntent(context, widgetId, habitId, WidgetReceiver.ACTION_HISTORY_NEXT)
        )
    }

    fun resetWidget(context: Context, widgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prefix = "offset_${widgetId}_"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun cancelReset(context: Context, widgetId: Int) {
        val intent = Intent(context, WidgetReceiver::class.java).apply {
            action = WidgetReceiver.ACTION_HISTORY_RESET
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        val pending = PendingIntent.getBroadcast(
            context, resetRequestCode(widgetId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
    }

    private fun scheduleReset(context: Context, widgetId: Int) {
        val intent = Intent(context, WidgetReceiver::class.java).apply {
            action = WidgetReceiver.ACTION_HISTORY_RESET
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        val pending = PendingIntent.getBroadcast(
            context, resetRequestCode(widgetId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.set(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + RESET_DELAY_MS,
            pending
        )
    }

    private fun navigationPendingIntent(
        context: Context,
        widgetId: Int,
        habitId: Long,
        action: String
    ): PendingIntent {
        val intent = Intent(context, WidgetReceiver::class.java).apply {
            this.action = action
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(WidgetReceiver.EXTRA_HISTORY_HABIT_ID, habitId)
        }
        val requestCode = ((widgetId * 31L + habitId * 2L +
            if (action == WidgetReceiver.ACTION_HISTORY_NEXT) 1L else 0L) and 0x7fffffff).toInt()
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun offsetKey(widgetId: Int, habitId: Long) = "offset_${widgetId}_${habitId}"
    private fun resetRequestCode(widgetId: Int) = 0x40000000 or (widgetId and 0x3fffffff)
}
