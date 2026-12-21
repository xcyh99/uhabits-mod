package org.isoron.uhabits.activities.settings

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import androidx.preference.PreferenceManager
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import org.isoron.uhabits.widgets.BigClockWidgetProvider
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.TimeZone
import java.util.Date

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
        const val ACTION_TOGGLE_VISIBILITY = "org.isoron.uhabits.FLOAT_TIMER_TOGGLE_VISIBILITY"
        const val EXTRA_ID = "floating_clock_id"
        const val EXTRA_MODE = "floating_clock_mode"
        const val EXTRA_GROUP = "floating_clock_group"
        private const val CHANNEL = "floating_timer"
        private const val NOTIFICATION_ID = 7312
        private const val PREF = "floating_timer_state"
        private const val MULTI_PREF = "floating_timer_multi"
        private val TEMPLATES = intArrayOf(0xFF59417D.toInt(), 0xFF315C88.toInt(), 0xFF315D50.toInt(), 0xFF55545B.toInt(), 0xFF855C43.toInt(), 0xFF8B4050.toInt(), 0xFF252525.toInt(), 0xFFE5E1D8.toInt())
    }

    private class OutlinedTextView(context: Context) : TextView(context) {
        var outlineColor: Int = Color.BLACK
        var outlineWidthPx: Float = 0f
            set(value) {
                if (field != value) {
                    field = value
                    requestLayout()
                    invalidate()
                }
            }

        private val inkBounds = Rect()

        private fun measureInkBounds(): Boolean {
            val value = text?.toString().orEmpty()
            if (value.isEmpty()) return false
            paint.getTextBounds(value, 0, value.length, inkBounds)
            return !inkBounds.isEmpty
        }

        private fun strokeInset(): Int = kotlin.math.ceil(outlineWidthPx).toInt() + 1

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            if (!measureInkBounds()) return
            val desiredHeight = inkBounds.height() + strokeInset() * 2
            val compactHeight = resolveSizeAndState(desiredHeight, heightMeasureSpec, 0)
            setMeasuredDimension(measuredWidth, compactHeight)
        }

        override fun onDraw(canvas: Canvas) {
            val hasInkBounds = measureInkBounds()
            val save = canvas.save()
            if (hasInkBounds) {
                val inset = strokeInset()
                val contentHeight = inkBounds.height() + inset * 2
                val top = when (gravity and Gravity.VERTICAL_GRAVITY_MASK) {
                    Gravity.TOP -> inset
                    Gravity.BOTTOM -> height - contentHeight + inset
                    else -> (height - contentHeight) / 2 + inset
                }
                val targetBaseline = top - inkBounds.top
                val textLayoutHeight = layout?.height ?: 0
                val verticalOffset = when (gravity and Gravity.VERTICAL_GRAVITY_MASK) {
                    Gravity.BOTTOM -> height - textLayoutHeight
                    Gravity.CENTER_VERTICAL -> (height - textLayoutHeight) / 2
                    else -> 0
                }
                val actualBaseline = baseline + verticalOffset
                canvas.translate(0f, targetBaseline - actualBaseline.toFloat())
            }
            val fillColor = currentTextColor
            val oldStyle = paint.style
            val oldStrokeWidth = paint.strokeWidth
            val oldJoin = paint.strokeJoin
            if (outlineWidthPx > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeJoin = Paint.Join.ROUND
                paint.strokeWidth = outlineWidthPx * 2f
                setTextColor(outlineColor)
                super.onDraw(canvas)
            }
            paint.style = Paint.Style.FILL
            setTextColor(fillColor)
            super.onDraw(canvas)
            paint.style = oldStyle
            paint.strokeWidth = oldStrokeWidth
            paint.strokeJoin = oldJoin
            canvas.restoreToCount(save)
        }
    }

    private data class WindowState(
        val container: LinearLayout,
        val label: TextView,
        val view: TextView,
        val musicIndicator: TextView,
        val params: WindowManager.LayoutParams,
        val id: String,
        var expandedMusicTap: Boolean = false,
        var musicHitRect: Rect? = null
    )
    /** Controls the colon's own glyph/advance independently of normal character spacing. */
    private class ColonSpacingSpan(private val percent: Int) : ReplacementSpan() {
        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: android.graphics.Paint.FontMetricsInt?
        ): Int {
            val base = paint.measureText(text, start, end)
            return (base * (1f + percent.coerceIn(-100, 100) / 100f)).toInt().coerceAtLeast(1)
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val glyph = text.subSequence(start, end).toString()
            val originalWidth = paint.measureText(glyph).coerceAtLeast(1f)
            val targetWidth = (originalWidth * (1f + percent.coerceIn(-100, 100) / 100f)).coerceAtLeast(1f)
            val save = canvas.save()
            canvas.translate(x, 0f)
            canvas.scale(targetWidth / originalWidth, 1f)
            canvas.drawText(glyph, 0f, y.toFloat(), paint)
            canvas.restoreToCount(save)
        }
    }


    private val handler = Handler(Looper.getMainLooper())
    private val windows = linkedMapOf<String, WindowState>()
    private val autoHideTasks = mutableMapOf<String, Runnable>()
    private lateinit var windowManager: WindowManager
    private val legacy by lazy { getSharedPreferences(PREF, MODE_PRIVATE) }
    private val multi by lazy { getSharedPreferences(MULTI_PREF, MODE_PRIVATE) }
    private val big by lazy { getSharedPreferences("big_clock_state", MODE_PRIVATE) }

    private val ticker = object : Runnable {
        override fun run() {
            windows.values.toList().forEach { updateWindow(it) }
            scheduleTicker()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        org.isoron.uhabits.notifications.BigClockTimebase.migrateLegacyAnchors(this)
        migrateLegacyStrokeSettings()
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
            ACTION_TOGGLE_VISIBILITY -> {
                val mode = intent.getStringExtra(EXTRA_MODE)
                val group = intent.getIntExtra(EXTRA_GROUP, 0)
                val target = findOrCreateForSelection(mode, group)
                if (multi.getBoolean(key(target, "visible"), false)) hideWindow(target) else showWindow(target)
            }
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
                if (intent == null) {
                    // START_STICKY restarts have no original intent. Restore only windows
                    // whose persisted visibility flag is still true; never show a hidden one.
                    refreshWindows()
                } else {
                    ensureDefaultConfig()
                    val id = intent.getStringExtra(EXTRA_ID) ?: ids().firstOrNull() ?: createConfig("down", 0)
                    showWindow(id)
                    if (intent.action == null && legacy.getBoolean("open_management_on_start", false)) showManagement()
                }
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
        val currentMode = if (mode == "clock" || mode == "down") mode else "up"
        val g = group.coerceIn(0, 2)
        val selectedColor = multi.getInt("global_background", TEMPLATES[0])
        multi.edit()
            .putStringSet("ids", (ids() + id).toMutableSet())
            .putString(key(id, "mode"), currentMode)
            .putInt(key(id, "group"), g)
            .putInt(key(id, "background"), selectedColor)
            .putInt(key(id, "alpha"), multi.getInt("global_background_alpha", 220))
            .putInt(key(id, "text_color"), multi.getInt("global_text_color", Color.WHITE))
            .putBoolean(key(id, "follow_global_background"), true)
            .putBoolean(key(id, "follow_global_text_color"), true)
            .putBoolean(key(id, "follow_global_text_stroke_color"), true)
            .putInt(key(id, "x"), multi.getInt("global_default_x", 80) + if (multi.getBoolean("global_allow_overlap", true)) ids().size * multi.getInt("global_multi_gap", 8) else 0)
            .putInt(key(id, "y"), multi.getInt("global_default_y", 240) + ids().size * (if (multi.getBoolean("global_allow_overlap", true)) multi.getInt("global_multi_gap", 8) else multi.getInt("global_font_size", 18) + 2 * multi.getInt("global_pad_v", 6) + multi.getInt("global_multi_gap", 8)))
            .putBoolean(key(id, "visible"), false)
            .apply()
        return id
    }

    private fun findOrCreateForSelection(mode: String?, group: Int): String {
        if (mode == "clock" || mode == "up" || mode == "down") {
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
        val id = createConfig(if (selectedMode == "clock" || selectedMode == "down" || selectedMode == "up") selectedMode else mode, selectedGroup)
        multi.edit()
            .putInt(key(id, "x"), legacy.getInt("x", 80))
            .putInt(key(id, "y"), legacy.getInt("y", 240))
            .putBoolean(key(id, "visible"), false)
            .apply()
    }

    private fun showManagement() {
        val selectedMode = BigClockWidgetProvider.getSelectedMode(this, -1)
        val selectedGroup = BigClockWidgetProvider.getSelectedGroup(this, -1, selectedMode)
        startActivity(Intent(this, FloatingTimerManagementActivity::class.java)
            .putExtra(EXTRA_MODE, selectedMode.takeIf { it == "clock" || it == "up" || it == "down" } ?: "up")
            .putExtra(EXTRA_GROUP, selectedGroup)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private fun showWindow(id: String) {
        if (windows.containsKey(id)) {
            multi.edit().putBoolean(key(id, "visible"), true).apply()
            scheduleAutoHide(id)
            return
        }
        if (!ids().contains(id)) return
        val label = TextView(this).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(multi.getInt(key(id, "text_color"), Color.WHITE))
        }
        val view = OutlinedTextView(this).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(multi.getInt(key(id, "text_color"), Color.WHITE))
            maxLines = 1
        }
        val musicIndicator = TextView(this).apply {
            text = "♫"
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
            isClickable = false
            isFocusable = false
            setOnClickListener {
                val prefs = getSharedPreferences(BigClockActivity.PREFS, MODE_PRIVATE)
                if (prefs.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)) {
                    BigClockAlarmReceiver.stopAlert(this@FloatingTimerService)
                }
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(label, LinearLayout.LayoutParams(-2, -2))
            addView(view, LinearLayout.LayoutParams(-2, -2))
            addView(musicIndicator, LinearLayout.LayoutParams(-2, -2).apply {
                marginStart = (2 * resources.displayMetrics.density).toInt()
            })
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
        val state = WindowState(container, label, view, musicIndicator, p, id)
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val longPress = Runnable { if (!moved && multi.getBoolean("global_long_press_enabled", true)) showManagementFor(id) }
        val touchListener = View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = p.x
                    startY = p.y
                    moved = false
                    if (!state.expandedMusicTap && multi.getBoolean("global_long_press_enabled", true)) {
                        handler.postDelayed(longPress, multi.getInt("global_long_press_ms", 650).toLong().coerceIn(300L, 1200L))
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    val threshold = (multi.getInt("global_touch_area", 44) / 6).coerceAtLeast(4)
                    if (kotlin.math.abs(dx) > threshold || kotlin.math.abs(dy) > threshold) moved = true
                    if (moved && multi.getBoolean("global_drag_enabled", true)) {
                        handler.removeCallbacks(longPress)
                        p.x = startX + dx
                        p.y = startY + dy
                        if (multi.getBoolean("global_keep_inside_screen", true)) {
                            val dm = resources.displayMetrics
                            p.x = p.x.coerceIn(0, (dm.widthPixels - container.width).coerceAtLeast(0))
                            p.y = p.y.coerceIn(0, (dm.heightPixels - container.height).coerceAtLeast(0))
                        }
                        try { windowManager.updateViewLayout(container, p) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    if (moved) {
                        if (multi.getBoolean("global_snap_enabled", false)) {
                            val dm = resources.displayMetrics
                            val margin = (multi.getInt("global_edge_margin", 8) * dm.density).toInt()
                            val edge = multi.getInt("global_snap_edge", 0)
                            p.x = when (edge) {
                                1 -> margin
                                2 -> (dm.widthPixels - container.width - margin).coerceAtLeast(0)
                                else -> if (p.x + container.width / 2 < dm.widthPixels / 2) margin else (dm.widthPixels - container.width - margin).coerceAtLeast(0)
                            }
                            try { windowManager.updateViewLayout(container, p) } catch (_: Exception) {}
                        }
                        multi.edit().putInt(key(id, "x"), p.x).putInt(key(id, "y"), p.y).apply()
                    }
                    scheduleAutoHide(id)
                    true
                }
                else -> true
            }
        }
        container.setOnTouchListener(touchListener)
        label.setOnTouchListener(touchListener)
        view.setOnTouchListener(touchListener)
        try {
            windowManager.addView(container, p)
            windows[id] = state
            multi.edit().putBoolean(key(id, "visible"), true).apply()
            updateWindow(state)
            container.post { installMusicTouchDelegate(state) }
            scheduleAutoHide(id)
        } catch (_: Exception) {
            Toast.makeText(this, "无法显示悬浮时钟，请检查悬浮窗权限", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyBackground(id: String) {
        val color = if (multi.getBoolean(key(id, "follow_global_background"), false))
            multi.getInt("global_background", TEMPLATES[0])
        else multi.getInt(key(id, "background"), multi.getInt("global_background", TEMPLATES[0]))
        val alpha = if (multi.getBoolean(key(id, "override_alpha"), false))
            multi.getInt(key(id, "alpha"), 220).coerceIn(0, 255)
        else multi.getInt("global_background_alpha", 220).coerceIn(0, 255)
        val drawable = GradientDrawable().apply {
            setColor(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)))
            cornerRadius = 10f
        }
        val borderEnabled = multi.getBoolean("global_border_enabled", false)
        val borderColor = multi.getInt("global_border_color", Color.WHITE)
        // Read both legacy Int and current Float values without SharedPreferences type-cast failures.
        val borderWidthDp = ((multi.all["global_border_width"] as? Number)?.toFloat() ?: 1f).coerceIn(0f, 5f)
        val borderWidth = if (borderWidthDp <= 0f) 0 else (borderWidthDp * resources.displayMetrics.density + 0.5f).toInt().coerceAtLeast(1)
        val radius = multi.getInt("global_corner_radius", 10)
        drawable.cornerRadius = radius.coerceIn(0, 30) * resources.displayMetrics.density
        if (borderEnabled && borderWidth > 0) drawable.setStroke(borderWidth, borderColor)
        windows[id]?.container?.background = drawable
    }

    private fun installMusicTouchDelegate(window: WindowState) {
        val container = window.container
        if (window.musicIndicator.visibility != View.VISIBLE || !container.isAttachedToWindow) return
        container.post {
            if (window.musicIndicator.visibility != View.VISIBLE) return@post
            val iconRect = Rect()
            val digitRect = Rect()
            val labelRect = Rect()
            window.musicIndicator.getHitRect(iconRect)
            window.view.getHitRect(digitRect)
            window.label.getHitRect(labelRect)
            if (iconRect.isEmpty) return@post
            if (window.musicHitRect == iconRect && container.touchDelegate != null) return@post

            val hitRect = Rect(iconRect)
            // Double both dimensions: add half the original width/height on each side.
            hitRect.inset(-iconRect.width() / 2, -iconRect.height() / 2)
            window.musicHitRect = Rect(iconRect)

            // Preserve the floating clock's drag/long-press path. Only a
            // stationary tap in the free expanded area activates the marker.
            container.touchDelegate = object : TouchDelegate(hitRect, window.musicIndicator) {
                private var downX = 0f
                private var downY = 0f

                override fun onTouchEvent(event: MotionEvent): Boolean {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            window.expandedMusicTap =
                                hitRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !iconRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !digitRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !labelRect.contains(event.x.toInt(), event.y.toInt())
                            return false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val threshold = (multi.getInt("global_touch_area", 44) / 6).coerceAtLeast(4)
                            if (window.expandedMusicTap &&
                                (kotlin.math.abs(event.x - downX) > threshold ||
                                    kotlin.math.abs(event.y - downY) > threshold)) {
                                window.expandedMusicTap = false
                            }
                            return false
                        }
                        MotionEvent.ACTION_UP -> {
                            val shouldClick = window.expandedMusicTap &&
                                hitRect.contains(event.x.toInt(), event.y.toInt()) &&
                                window.musicIndicator.visibility == View.VISIBLE &&
                                !digitRect.contains(event.x.toInt(), event.y.toInt()) &&
                                !labelRect.contains(event.x.toInt(), event.y.toInt())
                            window.expandedMusicTap = false
                            if (shouldClick) {
                                window.musicIndicator.performClick()
                                scheduleAutoHide(window.id)
                                return true
                            }
                        }
                        MotionEvent.ACTION_CANCEL -> window.expandedMusicTap = false
                    }
                    return false
                }
            }
        }
    }

    private fun updateWindow(window: WindowState) {
        val id = window.id
        val mode = multi.getString(key(id, "mode"), "down") ?: "down"
        val groupIndex = multi.getInt(key(id, "group"), 0).coerceIn(0, 2)
        val group = groupIndex + 1
        val isClock = mode == "clock"
        val down = mode == "down"
        if (down) BigClockAlarmReceiver.checkCountdown(this, groupIndex)
        val prefix = if (down) "down" else "up"
        val running = if (isClock) false else big.getBoolean("${prefix}_running_${group}", false)
        val base = if (down) big.getLong("down_base_${group}", big.getLong("down_duration_${group}", 0L))
            else big.getLong("up_base_${group}", 0L)
        val anchor = big.getLong("${prefix}_anchor_${group}", 0L)
        val delta = if (running) (System.currentTimeMillis() - anchor).coerceAtLeast(0L) else 0L
        val raw = if (down) base - delta else base + delta
        val afterZeroMode = big.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0)
        val overrun = down && raw < 0L && afterZeroMode == 1
        val ms = if (overrun) -raw else raw.coerceAtLeast(0L)
        // Round overtime upward so the first second after zero reads 1+.
        val total = if (overrun) (ms + 999L) / 1000L else ms / 1000L
        val hideSeconds = multi.getBoolean("global_hide_seconds", false)
        val mark = when {
            overrun -> "+"
            !running -> (big.getString("pause_symbol_floating", "") ?: "")
            else -> ""
        }
        val textColor = if (multi.getBoolean("global_follow_big_clock_color", false))
            big.getInt("widget_text_color_${mode}_${group}", Color.WHITE)
        else if (multi.getBoolean(key(id, "follow_global_text_color"), false))
            multi.getInt("global_text_color", Color.WHITE)
        else multi.getInt(key(id, "text_color"), multi.getInt("global_text_color", Color.WHITE))
        val fontSize = resolvedInt(id, "font_size", "global_font_size", 18)
        val padH = multi.getInt("global_pad_h", 10)
        val weight = resolvedInt(id, "font_weight", "global_font_weight", 1)
        val spacing = multi.getInt("global_letter_spacing", 0)
        val displayText = if (isClock) {
            val zone = big.getString("clock_city_zone_${group}", TimeZone.getDefault().id) ?: TimeZone.getDefault().id
            val date = Date()
            val pattern = if (hideSeconds) "HH:mm" else "HH:mm:ss"
            SimpleDateFormat(pattern, Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone(zone) }.format(date)
        } else {
            val hours = total / 3600L
            val minutePart = (total % 3600L) / 60L
            val secondPart = total % 60L
            val hourStyle = big.getInt("hour_display_floating", 1).coerceIn(0, 2)
            val hourText = if (hourStyle == 0) String.format(Locale.getDefault(), "%02d", hours) else hours.toString()
            val digits = if (hours > 0L) {
                if (hideSeconds) String.format(Locale.getDefault(), "%s:%02d", hourText, minutePart)
                else String.format(Locale.getDefault(), "%s:%02d:%02d", hourText, minutePart, secondPart)
            } else {
                val prefix = when (hourStyle) { 0 -> "00:"; 1 -> "0:"; else -> "" }
                prefix + if (hideSeconds) String.format(Locale.getDefault(), "%02d", minutePart)
                else String.format(Locale.getDefault(), "%02d:%02d", minutePart, secondPart)
            }
            digits + mark
        }
        val colonSpacing = multi.getInt("global_colon_spacing", -35).coerceIn(-100, 100)
        window.view.text = SpannableString(displayText).apply {
            for (index in displayText.indices) {
                if (displayText[index] == ':') {
                    setSpan(ColonSpacingSpan(colonSpacing), index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            // Pause glyphs retain the timer's configured size but never inherit bold weight.
            if (mark.isNotEmpty() && mark != "+") {
                setSpan(
                    android.text.style.StyleSpan(android.graphics.Typeface.NORMAL),
                    displayText.length - mark.length,
                    displayText.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                if (!big.getBoolean("pause_symbol_follow_floating", true)) {
                    val symbolSize = big.getInt("pause_symbol_size_floating", fontSize).coerceIn(1, 200)
                    setSpan(RelativeSizeSpan(symbolSize.toFloat() / fontSize.coerceAtLeast(1).toFloat()),
                        displayText.length - mark.length, displayText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        window.view.textSize = fontSize.toFloat()
        window.musicIndicator.textSize = (fontSize * 0.72f).coerceAtLeast(10f)
        val alertActive = big.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)
        val originalMusicColor = big.getInt("big_clock_alarm_music_color", 0xFF00C853.toInt())
        val orangePhase = (SystemClock.elapsedRealtime() / 1000L) % 2L == 0L
        window.musicIndicator.setTextColor(if (alertActive && orangePhase) 0xFFFF6A00.toInt() else originalMusicColor)
        val musicOn = down && big.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false) &&
            big.getBoolean(BigClockAlarmReceiver.soundEnabledKey(groupIndex), false)
        window.musicIndicator.visibility = if (musicOn) View.VISIBLE else View.GONE
        // Idle marker is visual only; the floating clock's original drag/tap path remains in charge.
        window.musicIndicator.isClickable = musicOn && alertActive
        window.musicIndicator.isFocusable = musicOn && alertActive
        if (musicOn && alertActive) {
            installMusicTouchDelegate(window)
        } else {
            window.container.touchDelegate = null
            window.musicHitRect = null
            window.expandedMusicTap = false
        }
        window.view.letterSpacing = spacing / 100f
        window.view.typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, when (weight) { 0 -> android.graphics.Typeface.NORMAL; 2 -> android.graphics.Typeface.BOLD; else -> android.graphics.Typeface.NORMAL })
        window.view.setTextColor(textColor)
        if (window.view is OutlinedTextView) {
            window.view.outlineColor = if (multi.getBoolean(key(id, "follow_global_text_stroke_color"), true))
                multi.getInt("global_text_stroke_color", Color.BLACK)
            else multi.getInt(key(id, "text_stroke_color"), multi.getInt("global_text_stroke_color", Color.BLACK))
            window.view.outlineWidthPx = resolvedInt(id, "text_stroke_width", "global_text_stroke_width", 0)
                .coerceIn(0, 5) * resources.displayMetrics.density
            window.view.invalidate()
        }
        window.view.setPadding(0, 0, 0, 0)
        window.label.setTextColor(textColor)
        val labelEnabled = multi.getBoolean("global_label_enabled", true)
        window.label.visibility = if (labelEnabled) View.VISIBLE else View.GONE
        val labelText = SpannableString((if (isClock) "时" else if (down) "倒" else "正") + "\n" + group.toString())
        val hanziScale = multi.getInt("global_label_hanzi_scale", 55).coerceIn(0, 100)
        val numberScale = multi.getInt("global_label_number_scale", 72).coerceIn(0, 100)
        // Use the original baseline: the Hanzi size is the TextView base size,
        // and the group number is scaled relative to it. This keeps the two-line
        // label's font metrics centered consistently beside the clock digits.
        if (hanziScale > 0) {
            labelText.setSpan(
                RelativeSizeSpan(numberScale.toFloat() / hanziScale.toFloat()),
                2, labelText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            window.label.setTextSize(
                android.util.TypedValue.COMPLEX_UNIT_SP,
                fontSize * hanziScale / 100f
            )
        } else {
            labelText.setSpan(RelativeSizeSpan(0f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            labelText.setSpan(RelativeSizeSpan(numberScale / 100f), 2, labelText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            window.label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
        }
        window.label.text = labelText
        window.label.setLineSpacing(0f, 0.85f)
        window.label.setPadding(0, 0, (multi.getInt("global_label_gap", 1) * resources.displayMetrics.density).toInt(), 0)
        val touchSize = (multi.getInt("global_touch_area", 44) * resources.displayMetrics.density).toInt()
        // Minimum height is an independent visual-size setting. Do not force the
        // 44dp touch target into the window height, or zero can never become compact.
        window.container.minimumHeight = (multi.getInt("global_min_height", 0) * resources.displayMetrics.density).toInt()
        window.container.minimumWidth = maxOf(touchSize, (multi.getInt("global_min_width", 0) * resources.displayMetrics.density).toInt())
        val fixedWidth = multi.getBoolean("global_fixed_width_enabled", false)
        val fixedHeight = multi.getBoolean("global_fixed_height_enabled", false)
        val targetWidth = if (fixedWidth) (multi.getInt("global_fixed_width", 180) * resources.displayMetrics.density).toInt() else WindowManager.LayoutParams.WRAP_CONTENT
        val targetHeight = if (fixedHeight) (multi.getInt("global_fixed_height", 48) * resources.displayMetrics.density).toInt() else WindowManager.LayoutParams.WRAP_CONTENT
        if (window.params.width != targetWidth || window.params.height != targetHeight) {
            window.params.width = targetWidth
            window.params.height = targetHeight
            try { windowManager.updateViewLayout(window.container, window.params) } catch (_: Exception) {}
        }
        val horizontal = when (multi.getInt("global_text_h_align", 1)) { 0 -> Gravity.LEFT; 2 -> Gravity.RIGHT; else -> Gravity.CENTER_HORIZONTAL }
        val vertical = when (multi.getInt("global_text_v_align", 1)) { 0 -> Gravity.TOP; 2 -> Gravity.BOTTOM; else -> Gravity.CENTER_VERTICAL }
        window.view.gravity = horizontal or vertical
        window.container.gravity = Gravity.CENTER_HORIZONTAL or vertical
        window.container.setPadding(
            (if (window.label.visibility == View.VISIBLE) 0 else padH * resources.displayMetrics.density).toInt(),
            0,
            (padH * resources.displayMetrics.density).toInt(),
            0
        )
        window.view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
        applyBackground(id)
    }

    private fun scheduleAutoHide(id: String) {
        autoHideTasks.remove(id)?.let { handler.removeCallbacks(it) }
        if (!multi.getBoolean("global_auto_hide_enabled", false)) return
        val delay = multi.getInt("global_auto_hide_seconds", 30).coerceIn(5, 300) * 1000L
        val task = Runnable {
            if (multi.getBoolean(key(id, "visible"), false)) hideWindow(id)
        }
        autoHideTasks[id] = task
        handler.postDelayed(task, delay)
    }

    private fun migrateLegacyStrokeSettings() {
        if (!multi.getBoolean("global_text_stroke_width_migrated_v1", false)) {
            if (!multi.getBoolean("global_text_stroke_enabled", false)) {
                multi.edit().putInt("global_text_stroke_width", 0).apply()
            }
            multi.edit().putBoolean("global_text_stroke_width_migrated_v1", true).apply()
        }
    }

    private fun resolvedInt(id: String, field: String, globalField: String, default: Int): Int {
        return if (multi.getBoolean(key(id, "override_$field"), false)) {
            multi.getInt(key(id, field), default)
        } else multi.getInt(globalField, default)
    }

    private fun showManagementFor(id: String) {
        startActivity(Intent(this, FloatingTimerManagementActivity::class.java)
            .putExtra(EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private fun hideWindow(id: String) {
        autoHideTasks.remove(id)?.let { handler.removeCallbacks(it) }
        windows.remove(id)?.let { try { windowManager.removeView(it.container) } catch (_: Exception) {} }
        multi.edit().putBoolean(key(id, "visible"), false).apply()
        if (windows.isEmpty()) stopSelf()
    }

    private fun removeWindow(id: String) {
        autoHideTasks.remove(id)?.let { handler.removeCallbacks(it) }
        windows.remove(id)?.let { try { windowManager.removeView(it.container) } catch (_: Exception) {} }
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

    private fun nextTickerDelay(): Long =
        (1000L - (System.currentTimeMillis() % 1000L)).coerceAtLeast(1L)

    /** Keep the original colon glyph, but give it a vivid complementary hue. */
    private fun vividComplement(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + 180f) % 360f
        hsv[1] = maxOf(hsv[1], 0.92f)
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }

    private fun scheduleTicker() {
        handler.removeCallbacks(ticker)
        if (windows.isNotEmpty()) handler.postDelayed(ticker, nextTickerDelay())
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (multi.getBoolean("global_rotation_adjust", true)) {
            val dm = resources.displayMetrics
            windows.values.forEach { state ->
                state.params.x = state.params.x.coerceIn(0, (dm.widthPixels - state.container.width).coerceAtLeast(0))
                state.params.y = state.params.y.coerceIn(0, (dm.heightPixels - state.container.height).coerceAtLeast(0))
                try { windowManager.updateViewLayout(state.container, state.params) } catch (_: Exception) {}
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        autoHideTasks.values.forEach { handler.removeCallbacks(it) }
        autoHideTasks.clear()
        windows.values.toList().forEach { try { windowManager.removeView(it.container) } catch (_: Exception) {} }
        windows.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
