package org.isoron.uhabits.widgets
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.DesktopMeasurementActivity
class DesktopMeasurementWidgetProvider : AppWidgetProvider() {
 override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { ids.forEach { updateOne(context, manager, it) } }
 override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, widgetId: Int, newOptions: Bundle) { updateOne(context, manager, widgetId) }
 private fun updateOne(context: Context, manager: AppWidgetManager, id: Int) {
  val o=manager.getAppWidgetOptions(id)
  val minW=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,0); val maxW=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,0)
  val minH=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0); val maxH=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,0)
  val v=RemoteViews(context.packageName,R.layout.widget_desktop_measurement)
  v.setTextViewText(R.id.measurement_widget_caption,"桌面测量组件")
  v.setTextViewText(R.id.measurement_widget_size,"点此记录尺寸")
  v.setTextViewText(R.id.measurement_widget_bounds,"竖屏 ${minW}×${maxH} dp / 横屏 ${maxW}×${minH} dp")
  val i=Intent(context,DesktopMeasurementActivity::class.java).putExtra(DesktopMeasurementActivity.EXTRA_WIDGET_ID,id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
  v.setOnClickPendingIntent(R.id.measurement_widget_root,PendingIntent.getActivity(context,id,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
  manager.updateAppWidget(id,v)
 }
}
