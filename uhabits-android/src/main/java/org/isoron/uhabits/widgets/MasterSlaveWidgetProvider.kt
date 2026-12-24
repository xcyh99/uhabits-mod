package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.MasterSlaveSyncActivity
import org.isoron.uhabits.database.MasterSlaveSyncManager

/** Compact 1x1 launcher widget showing only the current master/slave role. */
class MasterSlaveWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { updateWidget(context, manager, it) }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MasterSlaveWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(
                MasterSlaveSyncManager.PREFS_NAME,
                Context.MODE_PRIVATE
            )
            val isMaster = prefs.getBoolean(MasterSlaveSyncManager.KEY_IS_MASTER, false)
            val views = RemoteViews(context.packageName, R.layout.widget_master_slave)
            views.setTextViewText(R.id.widget_master_slave_text, if (isMaster) "主" else "副")
            val openIntent = Intent(context, MasterSlaveSyncActivity::class.java)
            val pending = PendingIntent.getActivity(
                context,
                appWidgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_master_slave_text, pending)
            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
