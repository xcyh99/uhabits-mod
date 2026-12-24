package com.shizi.changliang

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews

class KeepAliveWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        update(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val active = KeepAliveController.isActive(context)
            val views = RemoteViews(context.packageName, R.layout.widget_keep_alive)
            views.setImageViewResource(
                R.id.widget_bulb,
                if (active) R.drawable.ic_bulb_on else R.drawable.ic_bulb_off
            )
            views.setTextViewText(R.id.widget_status, if (active) "常亮中" else "已关闭")
            views.setTextColor(
                R.id.widget_status,
                if (active) Color.rgb(255, 213, 79) else Color.rgb(176, 176, 176)
            )
            val intent = Intent(context, WidgetActionReceiver::class.java)
                .setAction("com.shizi.changliang.ACTION_TOGGLE")
            val pending = PendingIntent.getBroadcast(
                context, 702, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            ids.forEach { manager.updateAppWidget(it, views) }
        }
    }
}