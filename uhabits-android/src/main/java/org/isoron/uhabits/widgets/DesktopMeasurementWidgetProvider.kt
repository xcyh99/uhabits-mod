package org.isoron.uhabits.widgets
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.DesktopMeasurementActivity
class DesktopMeasurementWidgetProvider : AppWidgetProvider() {
 override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { ids.forEach { updateOne(context, manager, it) } }
 private fun updateOne(context: Context, manager: AppWidgetManager, id: Int) {
  val v=RemoteViews(context.packageName,R.layout.widget_desktop_measurement)
  v.setTextViewText(R.id.measurement_widget_caption,"桌面测量组件")
  v.setTextViewText(R.id.measurement_widget_size,"点击后读取当前尺寸")
  v.setTextViewText(R.id.measurement_widget_bounds,"仅测量并保存，不在后台运行")
  val i=Intent(context,DesktopMeasurementActivity::class.java).putExtra(DesktopMeasurementActivity.EXTRA_WIDGET_ID,id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
  v.setOnClickPendingIntent(R.id.measurement_widget_root,PendingIntent.getActivity(context,id,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
  manager.updateAppWidget(id,v)
 }
}
