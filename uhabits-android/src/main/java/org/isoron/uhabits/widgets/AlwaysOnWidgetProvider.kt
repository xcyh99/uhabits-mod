package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.AlwaysOnService
import org.isoron.uhabits.activities.settings.AlwaysOnSettingsActivity

class AlwaysOnWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE) {
            val prefs = context.getSharedPreferences(AlwaysOnService.PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)) {
                context.startService(
                    Intent(context, AlwaysOnService::class.java)
                        .setAction(AlwaysOnService.ACTION_STOP)
                )
            } else if (!Settings.System.canWrite(context)) {
                context.startActivity(
                    Intent(context, AlwaysOnSettingsActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } else {
                context.startForegroundService(
                    Intent(context, AlwaysOnService::class.java)
                        .setAction(AlwaysOnService.ACTION_START)
                )
            }
            updateAll(context)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(context)

    companion object {
        private const val ACTION_TOGGLE = "org.isoron.uhabits.ALWAYS_ON_WIDGET_TOGGLE"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, AlwaysOnWidgetProvider::class.java)
            val prefs = context.getSharedPreferences(AlwaysOnService.PREFS, Context.MODE_PRIVATE)
            val active = prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)
            val minutes = prefs.getInt(AlwaysOnService.KEY_DURATION, 0)
            val activeColor = 0xFFFFD600.toInt()

            manager.getAppWidgetIds(component).forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_always_on)
                views.setImageViewResource(
                    R.id.always_on_bulb,
                    if (active) R.drawable.ic_bulb_on else R.drawable.ic_bulb_off
                )
                views.setTextViewText(R.id.always_on_label, if (active) "长亮中" else "屏幕长亮")
                val stateColor = if (active) activeColor else 0xFF9E9E9E.toInt()
                views.setTextColor(R.id.always_on_label, stateColor)
                views.setTextViewText(
                    R.id.always_on_duration,
                    if (!active) "点击开启" else if (minutes <= 0) "一直亮" else "${minutes}分钟"
                )
                views.setTextColor(
                    R.id.always_on_duration,
                    stateColor
                )

                // Give every widget instance a distinct PendingIntent identity.
                // This prevents launchers from reusing a stale click intent and
                // routing a tap to the app's normal launcher entry.
                val toggle = Intent(context, AlwaysOnWidgetProvider::class.java)
                    .setAction(ACTION_TOGGLE)
                    .setPackage(context.packageName)
                    .setData(Uri.parse("shizi://always-on-widget/$id"))
                val click = PendingIntent.getBroadcast(
                    context,
                    id,
                    toggle,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.always_on_root, click)
                manager.updateAppWidget(id, views)
            }
        }
    }
}
