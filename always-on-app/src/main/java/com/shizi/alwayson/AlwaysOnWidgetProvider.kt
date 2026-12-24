package com.shizi.alwayson

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.RemoteViews

class AlwaysOnWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TOGGLE) return
        val prefs = context.getSharedPreferences(AlwaysOnService.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)) {
            context.startService(Intent(context, AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_STOP))
        } else if (!Settings.System.canWrite(context)) {
            context.startActivity(
                Intent(context, AlwaysOnActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } else {
            if (prefs.getInt(AlwaysOnService.KEY_DURATION, 0) == -1) {
                prefs.edit().putInt(AlwaysOnService.KEY_DURATION, 0).apply()
            }
            context.startForegroundService(
                Intent(context, AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_START)
            )
        }
        updateAll(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(context)

    companion object {
        private const val ACTION_TOGGLE = "com.shizi.alwayson.WIDGET_TOGGLE"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, AlwaysOnWidgetProvider::class.java)
            val prefs = context.getSharedPreferences(AlwaysOnService.PREFS, Context.MODE_PRIVATE)
            val active = prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)
            val minutes = prefs.getInt(AlwaysOnService.KEY_DURATION, 0)
            manager.getAppWidgetIds(component).forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_always_on)
                views.setImageViewResource(
                    R.id.always_on_bulb,
                    if (active) R.drawable.ic_bulb_on else R.drawable.ic_bulb_off
                )
                views.setTextViewText(R.id.always_on_label, if (active) "常亮中" else "长亮")
                views.setTextColor(R.id.always_on_label, if (active) ACTIVE_COLOR else INACTIVE_TEXT)
                views.setTextViewText(
                    R.id.always_on_duration,
                    if (active) if (minutes == 0) "一直亮" else "${minutes}分钟"
                    else if (minutes == -1) "已关闭" else if (minutes == 0) "点击开启" else "${minutes}分钟"
                )
                views.setTextColor(R.id.always_on_duration, if (active) ACTIVE_COLOR else SUB_TEXT)
                val toggle = Intent(context, AlwaysOnWidgetProvider::class.java).setAction(ACTION_TOGGLE)
                views.setOnClickPendingIntent(
                    R.id.always_on_root,
                    PendingIntent.getBroadcast(
                        context, id, toggle,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                manager.updateAppWidget(id, views)
            }
        }

        private const val ACTIVE_COLOR = 0xFFFFD600.toInt()
        private const val INACTIVE_TEXT = 0xFFFFFFFF.toInt()
        private const val SUB_TEXT = 0xFFBDBDBD.toInt()
    }
}
