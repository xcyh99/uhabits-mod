package org.isoron.uhabits.activities.settings
import android.app.*
import android.content.*
import android.os.*
import android.provider.Settings
import android.provider.Settings.System.SCREEN_OFF_TIMEOUT
import org.isoron.uhabits.widgets.AlwaysOnWidgetProvider
class AlwaysOnService:Service() {
 companion object {
  const val PREFS="desktop_always_on"; const val KEY_ACTIVE="active"; const val ACTION_START="start"; const val ACTION_STOP="stop"; const val KEY_DURATION="duration_minutes"
  private const val CHANNEL="desktop_always_on"; private const val NOTIFICATION_ID=7350
 }
 private val prefs by lazy { getSharedPreferences(PREFS,MODE_PRIVATE) }
 private val handler=Handler(Looper.getMainLooper()); private var originalTimeout:Int?=null; private var registered=false
 private val timeoutTask=Runnable { stopAndRestore() }
 private val screenReceiver=object:BroadcastReceiver(){ override fun onReceive(c:Context?,i:Intent?){ if(i?.action==Intent.ACTION_SCREEN_OFF) stopAndRestore() } }
 override fun onBind(intent:Intent?):IBinder?=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
  if(intent?.action==ACTION_STOP){stopAndRestore();return START_NOT_STICKY}
  if(!Settings.System.canWrite(this)){stopSelf();return START_NOT_STICKY}
  if(prefs.getBoolean(KEY_ACTIVE,false)){stopAndRestore();return START_NOT_STICKY}
  val nm=getSystemService(NotificationManager::class.java)
  if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(NotificationChannel(CHANNEL,"屏幕长亮",NotificationManager.IMPORTANCE_LOW))
  val b=if(Build.VERSION.SDK_INT>=26) Notification.Builder(this,CHANNEL) else Notification.Builder(this)
  val n=b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("屏幕长亮已开启").setContentText("点击桌面灯泡关闭；手动熄屏或到达时长后自动关闭").setOngoing(true).build()
  if(Build.VERSION.SDK_INT>=34) startForeground(NOTIFICATION_ID,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTIFICATION_ID,n)
  originalTimeout=runCatching{Settings.System.getInt(contentResolver,SCREEN_OFF_TIMEOUT)}.getOrNull()
  val mins=prefs.getInt(KEY_DURATION,0); val target=if(mins<=0) Int.MAX_VALUE else (mins*60000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
  if(!runCatching{Settings.System.putInt(contentResolver,SCREEN_OFF_TIMEOUT,target)}.getOrDefault(false)){stopSelf();return START_NOT_STICKY}
  prefs.edit().putInt("original_timeout",originalTimeout?:60000).putBoolean(KEY_ACTIVE,true).apply()
  val f=IntentFilter(Intent.ACTION_SCREEN_OFF)
  if(Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,f,Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screenReceiver,f)
  registered=true
  if(mins>0) handler.postDelayed(timeoutTask,mins*60000L)
  AlwaysOnWidgetProvider.updateAll(this); return START_NOT_STICKY
 }
 private fun stopAndRestore(){
  handler.removeCallbacks(timeoutTask)
  if(registered){runCatching{unregisterReceiver(screenReceiver)};registered=false}
  val old=originalTimeout?:prefs.getInt("original_timeout",-1).takeIf{it>0}
  if(old!=null && Settings.System.canWrite(this)) runCatching{Settings.System.putInt(contentResolver,SCREEN_OFF_TIMEOUT,old)}
  originalTimeout=null; prefs.edit().putBoolean(KEY_ACTIVE,false).remove("original_timeout").apply()
  AlwaysOnWidgetProvider.updateAll(this)
  if(Build.VERSION.SDK_INT>=24) stopForeground(STOP_FOREGROUND_REMOVE) else { @Suppress("DEPRECATION") stopForeground(true) }
  stopSelf()
 }
 override fun onDestroy(){
  handler.removeCallbacks(timeoutTask)
  if(registered) runCatching{unregisterReceiver(screenReceiver)}
  if(prefs.getBoolean(KEY_ACTIVE,false)){
   val old=originalTimeout?:prefs.getInt("original_timeout",-1).takeIf{it>0}
   if(old!=null && Settings.System.canWrite(this)) runCatching{Settings.System.putInt(contentResolver,SCREEN_OFF_TIMEOUT,old)}
   prefs.edit().putBoolean(KEY_ACTIVE,false).remove("original_timeout").apply(); AlwaysOnWidgetProvider.updateAll(this)
  }
  super.onDestroy()
 }
}