package org.isoron.uhabits.activities.settings
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.widgets.AlwaysOnWidgetProvider
class AlwaysOnSettingsActivity:AppCompatActivity(){
 private val prefs by lazy{getSharedPreferences(AlwaysOnService.PREFS,MODE_PRIVATE)}
 private lateinit var duration:EditText; private lateinit var status:TextView
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState);title="桌面长亮设置"
  val dark=(resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES
  val fg=if(dark) Color.WHITE else Color.BLACK;val sub=if(dark) Color.LTGRAY else Color.DKGRAY
  val root=LinearLayout(this).apply{orientation=1;setPadding(dp(18),dp(14),dp(18),dp(24));setBackgroundColor(if(dark) Color.rgb(25,27,31) else Color.rgb(246,247,249))}
  root.addView(TextView(this).apply{text="桌面长亮设置";textSize=21f;setTypeface(null,Typeface.BOLD);setTextColor(fg)})
  root.addView(TextView(this).apply{text="点亮灯泡后保持屏幕亮起。手动按电源键熄屏时，长亮自动取消。";textSize=14f;setTextColor(sub);setPadding(0,dp(8),0,dp(12))})
  root.addView(TextView(this).apply{text="长亮时长";textSize=16f;setTypeface(null,Typeface.BOLD);setTextColor(fg)})
  val group=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  val saved=prefs.getInt(AlwaysOnService.KEY_DURATION,0)
  group.addView(RadioButton(this).apply{text="一直亮";id=100;isChecked=saved==0;setTextColor(fg)})
  group.addView(RadioButton(this).apply{text="自定义分钟数";id=101;isChecked=saved>0;setTextColor(fg)})
  root.addView(group)
  duration=EditText(this).apply{hint="输入分钟数，例如 30";inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText(if(saved>0)saved.toString() else "30");setTextColor(fg)}
  root.addView(duration,LinearLayout.LayoutParams(-1,dp(48)))
  root.addView(TextView(this).apply{text="权限与后台运行";textSize=16f;setTypeface(null,Typeface.BOLD);setTextColor(fg);setPadding(0,dp(18),0,dp(6))})
  status=TextView(this).apply{textSize=13f;setTextColor(sub)};root.addView(status)
  fun btn(label:String,action:()->Unit){root.addView(Button(this).apply{text=label;setOnClickListener{action()}},LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(6)})}
  btn("授权：修改系统设置"){startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:$packageName")))}
  btn("电池优化设置"){
   val pm=getSystemService(PowerManager::class.java)
   val i=if(android.os.Build.VERSION.SDK_INT>=23 && !pm.isIgnoringBatteryOptimizations(packageName)) Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:$packageName")) else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
   runCatching{startActivity(i)}
  }
  btn("华为自启动 / 后台运行设置"){
   val i=Intent().setComponent(ComponentName("com.huawei.systemmanager","com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"))
   if(i.resolveActivity(packageManager)!=null) startActivity(i) else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))
  }
  btn("保存长亮时长"){
   val mins=if(group.checkedRadioButtonId==100) 0 else duration.text.toString().toIntOrNull()?.coerceIn(1,1440)
   if(mins==null){Toast.makeText(this,"请输入 1–1440 分钟",Toast.LENGTH_SHORT).show();return@btn}
   prefs.edit().putInt(AlwaysOnService.KEY_DURATION,mins).apply();Toast.makeText(this,"设置已保存",Toast.LENGTH_SHORT).show()
  }
  btn("添加长亮桌面组件"){
   val m=android.appwidget.AppWidgetManager.getInstance(this)
   if(m.isRequestPinAppWidgetSupported)m.requestPinAppWidget(ComponentName(this,AlwaysOnWidgetProvider::class.java),null,null)
   else Toast.makeText(this,"请到桌面长按空白处添加“屏幕长亮”",Toast.LENGTH_LONG).show()
  }
  setContentView(ScrollView(this).apply{isFillViewport=true;addView(root)})
 }
 override fun onResume(){super.onResume();if(::status.isInitialized){
  val write=Settings.System.canWrite(this);val pm=getSystemService(PowerManager::class.java);val battery=android.os.Build.VERSION.SDK_INT<23||pm.isIgnoringBatteryOptimizations(packageName)
  status.text="修改系统设置："+(if(write)"已授权" else "未授权（必需）")+"\n电池优化豁免："+(if(battery)"已允许" else "未允许（建议）")+"\n后台自启动：请在华为系统管理中检查并允许。"
 }}
}