package org.isoron.uhabits.activities.settings

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.preference.PreferenceManager
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import java.util.Locale

/** One foreground service owns any number of independently configured floating clocks. */
class FloatingTimerService : Service() {
    companion object {
        const val ACTION_SETUP = "org.isoron.uhabits.FLOAT_TIMER_SETUP"
        const val ACTION_START = "org.isoron.uhabits.FLOAT_TIMER_START"
        const val ACTION_STOP = "org.isoron.uhabits.FLOAT_TIMER_STOP"
        const val ACTION_SHOW = "org.isoron.uhabits.FLOAT_TIMER_SHOW"
        const val ACTION_HIDE = "org.isoron.uhabits.FLOAT_TIMER_HIDE"
        const val ACTION_REMOVE = "org.isoron.uhabits.FLOAT_TIMER_REMOVE"
        const val ACTION_REFRESH = "org.isoron.uhabits.FLOAT_TIMER_REFRESH"
        const val EXTRA_ID = "floating_clock_id"
        const val EXTRA_MODE = "floating_clock_mode"
        const val EXTRA_GROUP = "floating_clock_group"
        private const val CHANNEL = "floating_timer"
        private const val NOTIFICATION_ID = 7312
        private const val PREF = "floating_timer_state"
        private const val MULTI_PREF = "floating_timer_multi"
        private val TEMPLATES = intArrayOf(0xFF59417D.toInt(), 0xFF315C88.toInt(), 0xFF315D50.toInt(), 0xFF55545B.toInt(), 0xFF855C43.toInt(), 0xFF8B4050.toInt(), 0xFF252525.toInt(), 0xFFE5E1D8.toInt())
    }

    private data class WindowState(
        val view: TextView,
        val params: WindowManager.LayoutParams,
        val id: String
    )

    private val handler = Handler(Looper.getMainLooper())
    private val windows = linkedMapOf<String, WindowState>()
    private lateinit var windowManager: WindowManager
    private val legacy by lazy { getSharedPreferences(PREF, MODE_PRIVATE) }
    private val multi by lazy { getSharedPreferences(MULTI_PREF, MODE_PRIVATE) }
    private val big by lazy { getSharedPreferences("big_clock_state", MODE_PRIVATE) }

    private val ticker = object : Runnable {
        override fun run() {
            windows.values.toList().forEach { updateWindow(it) }
            if (windows.isNotEmpty()) handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            windows.keys.toList().forEach { removeWindow(it) }
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("悬浮时钟")
            .setContentText("正在管理悬浮时钟窗口")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIFICATION_ID, notification)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        when (intent?.action) {
            ACTION_HIDE -> intent.getStringExtra(EXTRA_ID)?.let { hideWindow(it) }
            ACTION_REMOVE -> intent.getStringExtra(EXTRA_ID)?.let { removeConfig(it) }
            ACTION_REFRESH -> refreshWindows()
            ACTION_SHOW -> {
                val id = intent.getStringExtra(EXTRA_ID)
                val mode = intent.getStringExtra(EXTRA_MODE)
                val group = intent.getIntExtra(EXTRA_GROUP, -1)
                val target = if (!id.isNullOrBlank()) id else findOrCreateForSelection(mode, group)
                showWindow(target)
            }
            ACTION_SETUP -> {
                ensureDefaultConfig()
                showManagement()
            }
            else -> {
                ensureDefaultConfig()
                val id = intent?.getStringExtra(EXTRA_ID) ?: ids().firstOrNull() ?: createConfig("down", 0)
                showWindow(id)
                if (intent?.action == null && legacy.getBoolean("open_management_on_start", false)) showManagement()
            }
        }
        scheduleTicker()
        return START_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "悬浮时钟", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun ids(): List<String> = multi.getStringSet("ids", emptySet())?.toList()?.sorted() ?: emptyList()

    private fun saveIds(values: Collection<String>) {
        multi.edit().putStringSet("ids", values.toMutableSet()).apply()
    }

    private fun key(id: String, field: String) = "clock_${id}_${field}"

    private fun createConfig(mode: String, group: Int): String {
        val id = "fc_${System.currentTimeMillis()}_${(1000..9999).random()}"
        val currentMode = if (mode == "down") "down" else "up"
        val g = group.coerceIn(0, 2)
        val selectedColor = TEMPLATES[0]
        multi.edit()
            .putStringSet("ids", (ids() + id).toMutableSet())
            .putString(key(id, "mode"), currentMode)
            .putInt(key(id, "group"), g)
            .putInt(key(id, "background"), selectedColor)
            .putInt(key(id, "alpha"), 220)
            .putInt(key(id, "text_color"), if (currentMode == "down") Color.WHITE else Color.WHITE)
            .putInt(key(id, "x"), 80 + ids().size * 18)
            .putInt(key(id, "y"), 240 + ids().size * 24)
            .putBoolean(key(id, "visible"), false)
            .apply()
        return id
    }

    private fun findOrCreateForSelection(mode: String?, group: Int): String {
        if (mode == "up" || mode == "down") {
            val match = ids().firstOrNull {
                multi.getString(key(it, "mode"), "down") == mode &&
                    multi.getInt(key(it, "group"), 0) == group.coerceIn(0, 2)
            }
            if (match != null) return match
            return createConfig(mode, group.coerceIn(0, 2))
        }
        return ids().firstOrNull() ?: createConfig("down", 0)
    }

    private fun ensureDefaultConfig() {
        if (ids().isNotEmpty()) return
        val mode = legacy.getString("mode", "down") ?: "down"
        val selectedMode = BigClockWidgetProvider.getSelectedMode(this, -1)
        val selectedGroup = BigClockWidgetProvider.getSelectedGroup(this, -1, selectedMode)
        val id = createConfig(if (selectedMode == "down" || selectedMode == "up") selectedMode else mode, selectedGroup)
        multi.edit()
            .putInt(key(id, "x"), legacy.getInt("x", 80))
            .putInt(key(id, "y"), legacy.getInt("y", 240))
            .putBoolean(key(id, "visible"), false)
            .apply()
    }

    private fun showManagement() {
        startActivity(Intent(this, FloatingTimerManagementActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private fun showWindow(id: String) {
        if (windows.containsKey(id)) {
            multi.edit().putBoolean(key(id, "visible"), true).apply()
            return
        }
        if (!ids().contains(id)) return
        val view = TextView(this).apply {
            textSize = 20f
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(18, 12, 18, 12)
            elevation = 10f
            setTextColor(multi.getInt(key(id, "text_color"), Color.WHITE))
            applyBackground(id)
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = multi.getInt(key(id, "x"), 80)
            y = multi.getInt(key(id, "y"), 240)
        }
        val state = WindowState(view, p, id)
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    view.setTag(R.id.floating_timer_touch_down_x, event.rawX)
                    view.setTag(R.id.floating_timer_touch_down_y, event.rawY)
                    view.setTag(R.id.floating_timer_touch_start_x, p.x)
                    view.setTag(R.id.floating_timer_touch_start_y, p.y)
                    view.setTag(R.id.floating_timer_touch_moved, false)
                    handler.postDelayed({
                        if (view.getTag(R.id.floating_timer_touch_moved) != true) {
                            showManagementFor(id)
                        }
                    }, 650L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - (view.getTag(R.id.floating_timer_touch_down_x) as? Float ?: event.rawX)).toInt()
                    val dy = (event.rawY - (view.getTag(R.id.floating_timer_touch_down_y) as? Float ?: event.rawY)).toInt()
                    if (kotlin.math.abs(dx) > 7 || kotlin.math.abs(dy) > 7) view.setTag(R.id.floating_timer_touch_moved, true)
                    if (view.getTag(R.id.floating_timer_touch_moved) == true) {
                        handler.removeCallbacksAndMessages(null)
                        p.x = (view.getTag(R.id.floating_timer_touch_start_x) as? Int ?: p.x) + dx
                        p.y = (view.getTag(R.id.floating_timer_touch_start_y) as? Int ?: p.y) + dy
                        try { windowManager.updateViewLayout(view, p) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacksAndMessages(null)
                    if (view.getTag(R.id.floating_timer_touch_moved) == true) {
                        multi.edit().putInt(key(id, "x"), p.x).putInt(key(id, "y"), p.y).apply()
                    } else toggleBoundTimer(id)
                    true
                }
                else -> true
            }
        }
        try {
            windowManager.addView(view, p)
            windows[id] = state
            multi.edit().putBoolean(key(id, "visible"), true).apply()
            updateWindow(state)
        } catch (_: Exception) {
            Toast.makeText(this, "无法显示悬浮时钟，请检查悬浮窗权限", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyBackground(id: String) {
        val color = multi.getInt(key(id, "background"), TEMPLATES[0])
        val alpha = multi.getInt(key(id, "alpha"), 220).coerceIn(0, 255)
        val drawable = GradientDrawable().apply {
            setColor(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)))
            cornerRadius = 14f
        }
        windows[id]?.view?.background = drawable
    }

    private fun updateWindow(window: WindowState) {
        val id = window.id
        val mode = multi.getString(key(id, "mode"), "down") ?: "down"
        val group = multi.getInt(key(id, "group"), 0).coerceIn(0, 2) + 1
        val down = mode == "down"
        val prefix = if (down) "down" else "up"
        val running = big.getBoolean("${prefix}_running_${group}", false)
        val base = if (down) big.getLong("down_base_${group}", big.getLong("down_duration_${group}", 0L))
            else big.getLong("up_base_${group}", 0L)
        val anchor = big.getLong("${prefix}_anchor_${group}", 0L)
        val delta = if (running) (SystemClock.elapsedRealtime() - anchor).coerceAtLeast(0L) else 0L
        val ms = if (down) (base - delta).coerceAtLeast(0L) else (base + delta).coerceAtLeast(0L)
        val total = ms / 1000L
        val mark = if (running) "" else " Ⅱ"
        window.view.text = String.format(Locale.getDefault(), "%02d:%02d:%02d%s", total / 3600, (total % 3600) / 60, total % 60, mark)
        window.view.setTextColor(multi.getInt(key(id, "text_color"), Color.WHITE))
        applyBackground(id)
        if (down && running && ms == 0L) {
            big.edit().putBoolean("down_running_${group}", false).putLong("down_base_${group}", 0L).apply()
            BigClockWidgetProvider.updateAll(this)
        }
    }

    private fun toggleBoundTimer(id: String) {
        val mode = multi.getString(key(id, "mode"), "down") ?: "down"
        val group = multi.getInt(key(id, "group"), 0).coerceIn(0, 2) + 1
        val down = mode == "down"
        val prefix = if (down) "down" else "up"
        val runningKey = "${prefix}_running_${group}"
        val baseKey = "${prefix}_base_${group}"
        val anchorKey = "${prefix}_anchor_${group}"
        val running = big.getBoolean(runningKey, false)
        val base = if (down) big.getLong(baseKey, big.getLong("down_duration_${group}", 0L)) else big.getLong(baseKey, 0L)
        val anchor = big.getLong(anchorKey, 0L)
        val delta = if (running) (SystemClock.elapsedRealtime() - anchor).coerceAtLeast(0L) else 0L
        val current = if (down) (base - delta).coerceAtLeast(0L) else base + delta
        val resume = if (down && !running && current <= 0L) big.getLong("down_duration_${group}", 0L) else current
        big.edit().putLong(baseKey, resume).putLong(anchorKey, SystemClock.elapsedRealtime())
            .putBoolean(runningKey, !running && resume > 0L).apply()
        if (down) {
            if (!running && resume > 0L) org.isoron.uhabits.notifications.BigClockAlarmReceiver.schedule(this, resume)
            else org.isoron.uhabits.notifications.BigClockAlarmReceiver.cancel(this)
        }
        BigClockWidgetProvider.updateAll(this)
        windows.values.toList().forEach { updateWindow(it) }
    }

    private fun showManagementFor(id: String) {
        startActivity(Intent(this, FloatingTimerManagementActivity::class.java)
            .putExtra(EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private fun hideWindow(id: String) {
        windows.remove(id)?.let { try { windowManager.removeView(it.view) } catch (_: Exception) {} }
        multi.edit().putBoolean(key(id, "visible"), false).apply()
        if (windows.isEmpty()) stopSelf()
    }

    private fun removeWindow(id: String) {
        windows.remove(id)?.let { try { windowManager.removeView(it.view) } catch (_: Exception) {} }
    }

    private fun removeConfig(id: String) {
        removeWindow(id)
        saveIds(ids().filterNot { it == id })
        val edit = multi.edit()
        listOf("mode", "group", "background", "alpha", "text_color", "x", "y", "visible").forEach { edit.remove(key(id, it)) }
        edit.apply()
        if (ids().isEmpty()) stopSelf()
    }

    private fun refreshWindows() {
        windows.values.toList().forEach { updateWindow(it) }
        ids().filter { multi.getBoolean(key(it, "visible"), false) && !windows.containsKey(it) }.forEach { showWindow(it) }
        windows.keys.toList().filter { !multi.getBoolean(key(it, "visible"), false) }.forEach { removeWindow(it) }
    }

    private fun scheduleTicker() {
        handler.removeCallbacks(ticker)
        if (windows.isNotEmpty()) handler.postDelayed(ticker, 1000L)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        windows.values.toList().forEach { try { windowManager.removeView(it.view) } catch (_: Exception) {} }
        windows.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
