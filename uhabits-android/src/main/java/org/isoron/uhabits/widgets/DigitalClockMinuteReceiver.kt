package org.isoron.uhabits.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Refreshes the bitmap-rendered smart clock at the next minute boundary. */
class DigitalClockMinuteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, DigitalClockWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            DigitalClockWidgetProvider.updateAll(context, manager, ids)
        }
    }
}
