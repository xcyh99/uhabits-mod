package org.isoron.uhabits.activities.settings
import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.json.JSONArray
import org.json.JSONObject
class DesktopMeasurementActivity : AppCompatActivity() {
 companion object { const val EXTRA_WIDGET_ID="desktop_measurement_widget_id"; private const val PREFS="desktop_measurement_calibration"; private const val KEY_SAMPLES="samples_v1" }
 override fun onCreate(savedInstanceState: Bundle?) {
  (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this,it).apply() }
  super.onCreate(savedInstanceState); title="桌面测量组件"
  val density=resources.displayMetrics.density; fun dp(v:Int)=(v*density).toInt()
  val dark=(resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES
  val fg=if(dark) Color.WHITE else Color.BLACK; val secondary=if(dark) Color.LTGRAY else Color.DKGRAY
  val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(16),dp(18),dp(24)); setBackgroundColor(if(dark) Color.rgb(20,22,28) else Color.rgb(247,248,250)) }
  fun label(s:String,size:Float=14f,color:Int=fg)=TextView(this).apply { text=s;textSize=size;setTextColor(color);setPadding(0,dp(5),0,dp(5)) }
  root.addView(label("调整桌面上的测量组件大小，然后确认它实际占用的列数和行数。",14f,secondary))
  val id=intent.getIntExtra(EXTRA_WIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
  val o=if(id!=AppWidgetManager.INVALID_APPWIDGET_ID) AppWidgetManager.getInstance(this).getAppWidgetOptions(id) else Bundle()
  val minW=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,0);val maxW=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,0)
  val minH=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0);val maxH=o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,0)
  root.addView(label("系统读取的尺寸参数（dp）",17f))
  root.addView(label("竖屏参考：宽 "+minW+" × 高 "+maxH+" dp\n横屏参考：宽 "+maxW+" × 高 "+minH+" dp",16f))
  root.addView(label("系统提供的是尺寸范围，不一定是桌面实际边界。请按桌面显示的格数填写，并用多组数据校准。",13f,secondary))
  root.addView(label("本次实际占用格数",17f))
  val cols=EditText(this).apply { hint="横向列数，例如 2";inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText("2");isSingleLine=true }
  val rows=EditText(this).apply { hint="纵向行数，例如 2";inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText("2");isSingleLine=true }
  root.addView(cols,LinearLayout.LayoutParams(-1,dp(52)));root.addView(rows,LinearLayout.LayoutParams(-1,dp(52)))
  val prefs=getSharedPreferences(PREFS,MODE_PRIVATE);val history=label("",13f,secondary);val estimate=label("",14f,fg)
  fun refreshHistory() {
   val a=runCatching { JSONArray(prefs.getString(KEY_SAMPLES,"[]")) }.getOrDefault(JSONArray())
   val lines=(0 until a.length()).mapNotNull { n -> a.optJSONObject(n)?.let { s -> "第${n+1}组：${s.optInt("columns")}列 × ${s.optInt("rows")}行；宽 ${s.optInt("minWidth")}–${s.optInt("maxWidth")}dp；高 ${s.optInt("minHeight")}–${s.optInt("maxHeight")}dp" } }
   history.text=if(lines.isEmpty()) "尚无测量记录。" else "已记录 ${lines.size} 组数据：\n"+lines.joinToString("\n")
   fun avg(v: List<Float>) = if(v.isEmpty()) "数据不足" else String.format(java.util.Locale.US,"%.1f dp/格",v.average())
   val pw=mutableListOf<Float>(); val ph=mutableListOf<Float>(); val lw=mutableListOf<Float>(); val lh=mutableListOf<Float>()
   for(i in 0 until a.length()) a.optJSONObject(i)?.let { v ->
    val c=v.optInt("columns"); val r=v.optInt("rows")
    if(c>0 && r>0) { if(v.optInt("minWidth")>0) pw.add(v.optInt("minWidth").toFloat()/c); if(v.optInt("maxHeight")>0) ph.add(v.optInt("maxHeight").toFloat()/r); if(v.optInt("maxWidth")>0) lw.add(v.optInt("maxWidth").toFloat()/c); if(v.optInt("minHeight")>0) lh.add(v.optInt("minHeight").toFloat()/r) }
   }
   estimate.text="竖屏每格：横向 "+avg(pw)+"；纵向 "+avg(ph)+"\n横屏每格：横向 "+avg(lw)+"；纵向 "+avg(lh)+"\n这是系统尺寸参数折算的初步值，需要多组数据校准。"
  }
  root.addView(Button(this).apply { text="记录当前尺寸";setOnClickListener {
   val c=cols.text.toString().toIntOrNull();val r=rows.text.toString().toIntOrNull()
   if(c==null||r==null||c !in 1..20||r !in 1..20){Toast.makeText(this@DesktopMeasurementActivity,"请填写有效列数和行数（1–20）",Toast.LENGTH_SHORT).show();return@setOnClickListener}
   val a=runCatching { JSONArray(prefs.getString(KEY_SAMPLES,"[]")) }.getOrDefault(JSONArray())
   a.put(JSONObject().apply { put("columns",c);put("rows",r);put("minWidth",minW);put("maxWidth",maxW);put("minHeight",minH);put("maxHeight",maxH);put("density",resources.displayMetrics.density);put("recordedAt",System.currentTimeMillis()) })
   prefs.edit().putString(KEY_SAMPLES,a.toString()).apply();refreshHistory()
   Toast.makeText(this@DesktopMeasurementActivity,"已记录第${a.length()}组尺寸",Toast.LENGTH_SHORT).show()
  } },LinearLayout.LayoutParams(-1,dp(52)))
  root.addView(Button(this).apply { text="重新读取尺寸";setOnClickListener { recreate() } },LinearLayout.LayoutParams(-1,dp(48)))
  root.addView(label("每格尺寸初步校准",17f));root.addView(estimate);root.addView(label("测量记录",17f));root.addView(history);refreshHistory()
  setContentView(ScrollView(this).apply { isFillViewport=true;addView(root) })
 }
}
