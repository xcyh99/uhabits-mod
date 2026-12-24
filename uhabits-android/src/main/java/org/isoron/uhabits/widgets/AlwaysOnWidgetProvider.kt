package org.isoron.uhabits.widgets
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.AlwaysOnService
import org.isoron.uhabits.activities.settings.AlwaysOnSettingsActivity
class AlwaysOnWidgetProvider : AppWidgetProvider() {
 override fun onReceive(context: Context, intent: Intent) {
  super.onReceive(context,intent)
  if(intent.action==ACTION_TOGGLE) {
   val p=context.getSharedPreferences(AlwaysOnService.PREFS,Context.MODE_PRIVATE)
   if(p.getBoolean(AlwaysOnService.KEY_ACTIVE,false)) context.startService(Intent(context,AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_STOP))
   else if(!android.provider.Settings.System.canWrite(context)) context.startActivity(Intent(context,AlwaysOnSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
   else context.startForegroundService(Intent(context,AlwaysOnService::class.java).setAction(AlwaysOnService.ACTION_START))
   updateAll(context)
  }
 }
 override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray)=updateAll(context)
 companion object {
  private const val ACTION_TOGGLE="org.isoron.uhabits.ALWAYS_ON_WIDGET_TOGGLE"
  fun updateAll(context:Context) {
   val manager=AppWidgetManager.getInstance(context)
   val component=ComponentName(context,AlwaysOnWidgetProvider::class.java)
   val p=context.getSharedPreferences(AlwaysOnService.PREFS,Context.MODE_PRIVATE)
   val active=p.getBoolean(AlwaysOnService.KEY_ACTIVE,false)
   manager.getAppWidgetIds(component).forEach { id ->
    val v=RemoteViews(context.packageName,R.layout.widget_always_on)
    v.setImageViewResource(R.id.always_on_bulb,if(active) R.drawable.ic_bulb_on else R.drawable.ic_bulb_off)
    v.setTextViewText(R.id.always_on_label,if(active) "长亮中" else "屏幕长亮")
    val i=Intent(context,AlwaysOnWidgetProvider::class.java).setAction(ACTION_TOGGLE)
    v.setOnClickPendingIntent(R.id.always_on_root,PendingIntent.getBroadcast(context,id,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    manager.updateAppWidget(id,v)
   }
  }
 }
}