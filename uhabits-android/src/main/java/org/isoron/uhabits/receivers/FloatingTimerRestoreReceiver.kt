package org.isoron.uhabits.receivers

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import org.isoron.uhabits.activities.settings.FloatingTimerService
import org.isoron.uhabits.weather.WeatherWidgetProvider
import org.isoron.uhabits.widgets.BatchAddWidgetProvider
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import org.isoron.uhabits.widgets.CheckmarkWidgetProvider
import org.isoron.uhabits.widgets.DaysSinceLastCheckinWidgetProvider
import org.isoron.uhabits.widgets.DigitalClockWidgetProvider
import org.isoron.uhabits.widgets.FrequencyWidgetProvider
import org.isoron.uhabits.widgets.HistoryWidgetProvider
import org.isoron.uhabits.widgets.PictureShortcutWidgetProvider
import org.isoron.uhabits.widgets.ScoreWidgetProvider
import org.isoron.uhabits.widgets.StreakWidgetProvider
import org.isoron.uhabits.widgets.TargetWidgetProvider
import org.isoron.uhabits.widgets.TimeRecordWidgetProvider
import org.isoron.uhabits.widgets.UnmarkedStreakWidgetProvider

/**
 * Recreates persisted floating-clock windows after an in-place application update.
 * Only clocks explicitly saved as visible are restored.
 */
class FloatingTimerRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_MY_PACKAGE_REPLACED && action != Intent.ACTION_BOOT_COMPLETED) return

        // An APK replacement can leave the launcher's old RemoteViews and collection
        // adapters attached to the previous app process. Rebuild every installed widget
        // once after an update; ordinary refresh paths keep their anti-flicker behavior.
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) refreshAllWidgets(context)

        // Floating windows additionally require overlay permission; widget rebuilding does not.
        if (!Settings.canDrawOverlays(context)) return

        val prefs = context.getSharedPreferences("floating_timer_multi", Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("ids", emptySet()).orEmpty()
        val hasVisibleClock = ids.any { id -> prefs.getBoolean("clock_${id}_visible", false) }
        if (!hasVisibleClock) return

        val serviceIntent = Intent(context, FloatingTimerService::class.java)
            .setAction(FloatingTimerService.ACTION_REFRESH)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }

    private fun refreshAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val providers: List<Class<*>> = listOf(
            CheckmarkWidgetProvider::class.java,
            DaysSinceLastCheckinWidgetProvider::class.java,
            HistoryWidgetProvider::class.java,
            ScoreWidgetProvider::class.java,
            StreakWidgetProvider::class.java,
            UnmarkedStreakWidgetProvider::class.java,
            FrequencyWidgetProvider::class.java,
            TargetWidgetProvider::class.java,
            BigClockWidgetProvider::class.java,
            DigitalClockWidgetProvider::class.java,
            TimeRecordWidgetProvider::class.java,
            PictureShortcutWidgetProvider::class.java,
            BatchAddWidgetProvider::class.java,
            WeatherWidgetProvider::class.java
        )
        providers.forEach { providerClass ->
            val widgetIds = manager.getAppWidgetIds(ComponentName(context, providerClass))
            if (widgetIds.isEmpty()) return@forEach
            context.sendBroadcast(Intent(context, providerClass).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, widgetIds)
            })
        }
    }
}
