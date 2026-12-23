package org.isoron.uhabits.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.widget.RemoteViews
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.settings.BigClockActivity
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import org.isoron.uhabits.activities.settings.BigClockFullscreenActivity

/** One compact desktop clock with three modes and three selectable groups per mode. */
// 115.95: stable original display layout; number and caption have independent click actions.
class BigClockWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences(BigClockActivity.PREFS, Context.MODE_PRIVATE)
        when (intent.action) {
            ACTION_MODE -> {
                val mode = intent.getStringExtra(EXTRA_MODE)?.takeIf { it in MODES }
                if (mode != null) {
                    val widgetId = intent.getIntExtra(EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                    saveSelectedMode(context, widgetId, mode)
                    updateAll(context)
                }
            }
            ACTION_GROUP -> {
                val widgetId = intent.getIntExtra(EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val mode = getSelectedMode(context, widgetId)
                val index = intent.getIntExtra(EXTRA_GROUP, 0).coerceIn(0, 2)
                saveSelectedGroup(context, widgetId, mode, index)
                updateAll(context)
            }
            ACTION_FORMAT_REFRESH -> {
                val widgetId = intent.getIntExtra(EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    updateWidget(context, AppWidgetManager.getInstance(context), widgetId)
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        updateWidget(context, manager, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { scheduleFormatRefresh(context, it, null) }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        private const val ACTION_MODE = "org.isoron.uhabits.BIG_CLOCK_WIDGET_MODE"
        private const val ACTION_GROUP = "org.isoron.uhabits.BIG_CLOCK_WIDGET_GROUP"
        private const val ACTION_FORMAT_REFRESH = "org.isoron.uhabits.BIG_CLOCK_WIDGET_FORMAT_REFRESH"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_GROUP = "group"
        const val EXTRA_APPWIDGET_ID = "big_clock_app_widget_id"
        const val KEY_DISPLAY_NUMBER_ACTION = "widget_big_clock_display_number_action"
        const val KEY_DISPLAY_LABEL_ACTION = "widget_big_clock_display_label_action"
        const val DISPLAY_ACTION_NONE = 0
        const val DISPLAY_ACTION_DETAIL = 1
        const val DISPLAY_ACTION_FULLSCREEN = 2
        private const val INVALID_WIDGET_ID = AppWidgetManager.INVALID_APPWIDGET_ID
        private val MODES = setOf("clock", "up", "down")
        private val MODE_IDS = intArrayOf(R.id.big_clock_tab_clock, R.id.big_clock_tab_up, R.id.big_clock_tab_down)
        private val GROUP_IDS = intArrayOf(R.id.big_clock_group_1, R.id.big_clock_group_2, R.id.big_clock_group_3)
        private val MODE_BORDER_IDS = intArrayOf(R.id.big_clock_tab_clock_border, R.id.big_clock_tab_up_border, R.id.big_clock_tab_down_border)
        private val GROUP_BORDER_IDS = intArrayOf(R.id.big_clock_group_1_border, R.id.big_clock_group_2_border, R.id.big_clock_group_3_border)

        private fun createSelectionBorder(context: Context, color: Int, widthDp: Float): Bitmap {
            val density = context.resources.displayMetrics.density
            val bitmap = Bitmap.createBitmap((120 * density).toInt().coerceAtLeast(1), (80 * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = widthDp.coerceIn(1f, 4f) * density
                this.color = color
            }
            val inset = paint.strokeWidth / 2f + density
            canvas.drawRoundRect(RectF(inset, inset, bitmap.width - inset, bitmap.height - inset), 6f * density, 6f * density, paint)
            return bitmap
        }

        private fun preferences(context: Context) =
            context.getSharedPreferences(BigClockActivity.PREFS, Context.MODE_PRIVATE)

        private fun globalMode(prefs: android.content.SharedPreferences): String =
            prefs.getString("mode", prefs.getString("page_default_mode", "clock"))?.takeIf { it in MODES } ?: "clock"

        private fun globalGroup(prefs: android.content.SharedPreferences, mode: String): Int =
            prefs.getInt("${mode}_selected_group", prefs.getInt("page_default_group", 0)).coerceIn(0, 2)

        private const val HOUR_MILLIS = 60L * 60L * 1000L
        private const val TEN_HOURS_MILLIS = 10L * HOUR_MILLIS

        private fun hourPrefix(millis: Long, style: Int): String {
            val hours = millis.coerceAtLeast(0L) / HOUR_MILLIS
            return when {
                hours == 0L -> when (style.coerceIn(0, 2)) {
                    0 -> "00:"
                    1 -> "0:"
                    else -> ""
                }
                style == 0 && hours < 10L -> "0"
                else -> ""
            }
        }

        private fun nextHourFormatBoundary(millis: Long, style: Int, increasing: Boolean): Long? {
            val value = millis.coerceAtLeast(0L)
            return if (increasing) {
                when {
                    value < HOUR_MILLIS -> HOUR_MILLIS
                    style == 0 && value < TEN_HOURS_MILLIS -> TEN_HOURS_MILLIS
                    else -> null
                }
            } else {
                when {
                    style == 0 && value >= TEN_HOURS_MILLIS -> TEN_HOURS_MILLIS
                    value >= HOUR_MILLIS -> HOUR_MILLIS
                    else -> null
                }
            }
        }

        private fun scheduleFormatRefresh(context: Context, widgetId: Int, triggerAtMillis: Long?) {
            val intent = Intent(context, BigClockWidgetProvider::class.java).apply {
                action = ACTION_FORMAT_REFRESH
                putExtra(EXTRA_APPWIDGET_ID, widgetId)
                data = android.net.Uri.parse("bigclock://format/$widgetId")
            }
            val pending = PendingIntent.getBroadcast(
                context, 8920 + widgetId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (triggerAtMillis == null) {
                alarm.cancel(pending)
            } else {
                val trigger = triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 1000L)
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                } catch (_: SecurityException) {
                    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                }
            }
        }

        private fun widgetModeKey(id: Int) = "widget_${id}_display_mode"
        private fun widgetGroupKey(id: Int, mode: String) = "widget_${id}_${mode}_selected_group"
        private fun standaloneModeKey() = "standalone_display_mode"
        private fun standaloneGroupKey(mode: String) = "standalone_${mode}_selected_group"

        fun getSelectedMode(context: Context, widgetId: Int): String {
            val prefs = preferences(context)
            if (prefs.getBoolean("display_linked", true)) return globalMode(prefs)
            if (widgetId == INVALID_WIDGET_ID) {
                return prefs.getString(standaloneModeKey(), globalMode(prefs))?.takeIf { it in MODES } ?: "clock"
            }
            return prefs.getString(widgetModeKey(widgetId), globalMode(prefs))?.takeIf { it in MODES } ?: "clock"
        }

        fun getSelectedGroup(context: Context, widgetId: Int, mode: String): Int {
            val prefs = preferences(context)
            if (prefs.getBoolean("display_linked", true)) return globalGroup(prefs, mode)
            return if (widgetId == INVALID_WIDGET_ID) {
                prefs.getInt(standaloneGroupKey(mode), globalGroup(prefs, mode)).coerceIn(0, 2)
            } else {
                prefs.getInt(widgetGroupKey(widgetId, mode), globalGroup(prefs, mode)).coerceIn(0, 2)
            }
        }

        fun saveSelectedMode(context: Context, widgetId: Int, mode: String) {
            if (mode !in MODES) return
            val prefs = preferences(context)
            val key = when {
                prefs.getBoolean("display_linked", true) -> "mode"
                widgetId == INVALID_WIDGET_ID -> standaloneModeKey()
                else -> widgetModeKey(widgetId)
            }
            prefs.edit().putString(key, mode).apply()
        }

        fun saveSelectedGroup(context: Context, widgetId: Int, mode: String, group: Int) {
            if (mode !in MODES) return
            val prefs = preferences(context)
            val key = when {
                prefs.getBoolean("display_linked", true) -> "${mode}_selected_group"
                widgetId == INVALID_WIDGET_ID -> standaloneGroupKey(mode)
                else -> widgetGroupKey(widgetId, mode)
            }
            prefs.edit().putInt(key, group.coerceIn(0, 2)).apply()
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BigClockWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun displayActionPendingIntent(context: Context, widgetId: Int, mode: String, group: Int, action: Int, isLabel: Boolean): PendingIntent? {
            if (action == DISPLAY_ACTION_NONE) return null
            val requestCode = 8900 + widgetId * 2 + (if (isLabel) 1 else 0)
            val intent = when (action) {
                DISPLAY_ACTION_DETAIL -> Intent(context, BigClockActivity::class.java).apply {
                    putExtra(EXTRA_APPWIDGET_ID, widgetId)
                    putExtra(BigClockActivity.EXTRA_OPEN_MODE, mode)
                    putExtra(BigClockActivity.EXTRA_OPEN_GROUP, group)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                DISPLAY_ACTION_FULLSCREEN -> Intent(context, BigClockFullscreenActivity::class.java).apply {
                    putExtra(BigClockFullscreenActivity.EXTRA_MODE, mode)
                    putExtra(BigClockFullscreenActivity.EXTRA_GROUP, group)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                else -> return null
            }.apply { data = android.net.Uri.parse("bigclock://display/" + widgetId + "/" + (if (isLabel) "label" else "number") + "/" + mode + "/" + group) }
            return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun setPausedWidgetText(
            views: RemoteViews,
            millis: Long,
            paused: Boolean,
            suffix: String = "×",
            shrinkSuffix: Boolean = true,
            hourStyle: Int = 2,
            symbolSizeSp: Int = 0,
            baseSizeSp: Int = 88
        ) {
            if (!paused) {
                views.setViewVisibility(R.id.big_clock_paused, android.view.View.GONE)
                views.setViewVisibility(R.id.big_clock_chronometer, android.view.View.VISIBLE)
                return
            }
            val safeMillis = millis.coerceAtLeast(0L)
            val seconds = if (suffix == "+") (safeMillis + 999L) / 1000L else safeMillis / 1000L
            val elapsedText = android.text.format.DateUtils.formatElapsedTime(seconds)
            val displayText = hourPrefix(seconds * 1000L, hourStyle) + elapsedText
            val text = android.text.SpannableString(displayText + suffix)
            // Pause glyphs use the same size as the timer digits, but always normal weight.
            // The overtime plus is not a pause glyph and keeps its existing styling.
            if (suffix.isNotEmpty() && suffix != "+") {
                text.setSpan(
                    android.text.style.StyleSpan(android.graphics.Typeface.NORMAL),
                    displayText.length,
                    text.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                if (symbolSizeSp > 0) {
                    text.setSpan(
                        android.text.style.RelativeSizeSpan(symbolSizeSp.toFloat() / baseSizeSp.coerceAtLeast(1).toFloat()),
                        displayText.length,
                        text.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }

            views.setTextViewText(R.id.big_clock_paused, text)
            views.setViewVisibility(R.id.big_clock_chronometer, android.view.View.GONE)
            views.setViewVisibility(R.id.big_clock_paused, android.view.View.VISIBLE)
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
            org.isoron.uhabits.notifications.BigClockTimebase.migrateLegacyAnchors(context)
            val prefs = preferences(context)
            val mode = getSelectedMode(context, id)
            val group = getSelectedGroup(context, id, mode)
            val borderWidthDp = prefs.getFloat("selection_border_width_dp", 2f).coerceIn(1f, 4f)
            val options = manager.getAppWidgetOptions(id)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val layoutId = if (minWidth > minHeight * 1.3f) R.layout.widget_big_clock_horizontal else R.layout.widget_big_clock
            val views = RemoteViews(context.packageName, layoutId)
            val musicOn = mode == "down" &&
                prefs.getBoolean(BigClockAlarmReceiver.KEY_SOUND_ENABLED, false) &&
                prefs.getBoolean(BigClockAlarmReceiver.soundEnabledKey(group), false)
            views.setTextViewText(R.id.big_clock_alarm_music, "♫")
            val alertActive = prefs.getBoolean(BigClockAlarmReceiver.KEY_ALERT_ACTIVE, false)
            val originalMusicColor = prefs.getInt("big_clock_alarm_music_color", 0xFF00C853.toInt())
            val orangePhase = (SystemClock.elapsedRealtime() / 1000L) % 2L == 0L
            views.setTextColor(R.id.big_clock_alarm_music, if (alertActive && orangePhase) 0xFFFF6A00.toInt() else originalMusicColor)
            views.setViewVisibility(R.id.big_clock_alarm_music_touch_target, if (musicOn) android.view.View.VISIBLE else android.view.View.GONE)
            views.setViewVisibility(R.id.big_clock_alarm_music, if (musicOn) android.view.View.VISIBLE else android.view.View.GONE)
            val stopAlertIntent = Intent(context, BigClockAlarmReceiver::class.java).apply {
                action = BigClockAlarmReceiver.ACTION_STOP_ALERT
                data = android.net.Uri.parse("bigclock://stop-alert/$id")
            }
            val stopAlertPending = PendingIntent.getBroadcast(
                context, 9900 + id, stopAlertIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val compact = minWidth < 150
            val labels = arrayOf("时", "正", "倒")
            MODE_IDS.forEachIndexed { index, viewId ->
                val active = MODES.elementAt(index) == mode
                views.setTextViewText(viewId, labels[index])
                views.setTextColor(viewId, if (active) Color.WHITE else 0xCCFFFFFF.toInt())
                if (active) {
                    val borderColor = prefs.getInt(
                        arrayOf("selection_border_clock", "selection_border_up", "selection_border_down")[index],
                        intArrayOf(Color.WHITE, 0xFF4CAF50.toInt(), 0xFFF44336.toInt())[index]
                    )
                    views.setImageViewBitmap(MODE_BORDER_IDS[index], createSelectionBorder(context, borderColor, borderWidthDp))
                    views.setViewVisibility(MODE_BORDER_IDS[index], android.view.View.VISIBLE)
                } else {
                    views.setViewVisibility(MODE_BORDER_IDS[index], android.view.View.GONE)
                    views.setInt(viewId, "setBackgroundColor", Color.TRANSPARENT)
                }
            }
            GROUP_IDS.forEachIndexed { index, viewId ->
                val active = index == group
                views.setTextViewText(viewId, (index + 1).toString())
                views.setTextColor(viewId, if (active) Color.WHITE else 0xCCFFFFFF.toInt())
                if (active) {
                    val borderColor = prefs.getInt(
                        "selection_border_group_${index + 1}",
                        intArrayOf(Color.WHITE, 0xFF4CAF50.toInt(), 0xFFF44336.toInt())[index]
                    )
                    views.setImageViewBitmap(GROUP_BORDER_IDS[index], createSelectionBorder(context, borderColor, borderWidthDp))
                    views.setViewVisibility(GROUP_BORDER_IDS[index], android.view.View.VISIBLE)
                } else {
                    views.setViewVisibility(GROUP_BORDER_IDS[index], android.view.View.GONE)
                    views.setInt(viewId, "setBackgroundColor", Color.TRANSPARENT)
                }
                val intent = Intent(context, BigClockWidgetProvider::class.java).apply {
                    action = ACTION_GROUP
                    putExtra(EXTRA_GROUP, index)
                    putExtra(EXTRA_APPWIDGET_ID, id)
                    data = android.net.Uri.parse("bigclock://group/$id/$index")
                }
                val pending = PendingIntent.getBroadcast(
                    context, 8910 + id * 3 + index, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(viewId, pending)
            }

            val cityName = prefs.getString("clock_city_name_${group + 1}", if (group == 0) "本地时间" else "未设置") ?: "未设置"
            when (mode) {
                "clock" -> {
                    scheduleFormatRefresh(context, id, null)
                    views.setViewVisibility(R.id.big_clock_wall_time, android.view.View.VISIBLE)
                    views.setViewVisibility(R.id.big_clock_chronometer, android.view.View.GONE)
                    views.setViewVisibility(R.id.big_clock_paused, android.view.View.GONE)
                    views.setCharSequence(R.id.big_clock_wall_time, "setFormat12Hour", "hh:mm:ss a")
                    views.setCharSequence(R.id.big_clock_wall_time, "setFormat24Hour", "HH:mm:ss")
                    val zone = prefs.getString("clock_city_zone_${group + 1}", java.util.TimeZone.getDefault().id)
                    if (!zone.isNullOrBlank()) views.setString(R.id.big_clock_wall_time, "setTimeZone", zone)
                    views.setTextViewText(R.id.big_clock_city, cityName)
                }
                "up" -> {
                    val base = prefs.getLong("up_base_${group + 1}", 0L)
                    val running = prefs.getBoolean("up_running_${group + 1}", false)
                    // Sample both clocks together, then preserve the exact millisecond
                    // phase when mapping the wall-clock timer onto Chronometer's monotonic clock.
                    val wallNow = System.currentTimeMillis()
                    val elapsedNow = SystemClock.elapsedRealtime()
                    val elapsed = base + if (running) (wallNow - prefs.getLong("up_anchor_${group + 1}", 0L)).coerceAtLeast(0L) else 0L
                    views.setViewVisibility(R.id.big_clock_wall_time, android.view.View.GONE)
                    views.setViewVisibility(R.id.big_clock_chronometer, android.view.View.VISIBLE)
                    val hourStyle = prefs.getInt("hour_display_widget", 2).coerceIn(0, 2)
                    val nextBoundary = nextHourFormatBoundary(elapsed, hourStyle, increasing = true)
                    val nextFormatRefresh = if (running && nextBoundary != null) {
                        System.currentTimeMillis() + (nextBoundary - elapsed)
                    } else null
                    scheduleFormatRefresh(context, id, nextFormatRefresh)
                    val chronometerFormat = hourPrefix(elapsed, hourStyle) + "%s"
                    views.setChronometer(R.id.big_clock_chronometer, elapsedNow - elapsed, chronometerFormat, running)
                    views.setChronometerCountDown(R.id.big_clock_chronometer, false)
                    setPausedWidgetText(views, elapsed, !running, suffix = prefs.getString("pause_symbol_widget", "") ?: "", hourStyle = prefs.getInt("hour_display_widget", 2),
                        symbolSizeSp = if (prefs.getBoolean("pause_symbol_follow_widget", true)) 0 else prefs.getInt("pause_symbol_size_widget", 0),
                        baseSizeSp = if (layoutId == R.layout.widget_big_clock_horizontal) 80 else 88)
                    views.setTextViewText(R.id.big_clock_city, "第${group + 1}组正计时")
                }
                else -> {
                    // The widget can be the only visible Big Clock surface. Re-arm the
                    // independent alarm from persisted timer state whenever it is refreshed.
                    BigClockAlarmReceiver.checkCountdown(context, group)
                    val base = prefs.getLong("down_base_${group + 1}", prefs.getLong("down_duration_${group + 1}", 0L))
                    val running = prefs.getBoolean("down_running_${group + 1}", false)
                    // Keep the full remaining duration: truncating it moves the target
                    // earlier and makes the desktop countdown run ahead of the other views.
                    val wallNow = System.currentTimeMillis()
                    val elapsedNow = SystemClock.elapsedRealtime()
                    val elapsed = if (running) (wallNow - prefs.getLong("down_anchor_${group + 1}", 0L)).coerceAtLeast(0L) else 0L
                    val raw = base - elapsed
                    if (running && raw > 0L) BigClockAlarmReceiver.schedule(context, group, raw)
                    views.setViewVisibility(R.id.big_clock_wall_time, android.view.View.GONE)
                    views.setViewVisibility(R.id.big_clock_chronometer, android.view.View.VISIBLE)
                    val continueAfterZero = prefs.getInt(BigClockAlarmReceiver.KEY_AFTER_ZERO_MODE, 0) == 1
                    if (raw < 0L && continueAfterZero) {
                        // A paused overtime countdown stores its negative remaining value in base.
                        // Keep showing the overtime duration instead of clamping it back to 00:00.
                        val overrun = (-raw).coerceAtLeast(1L)
                        // Chronometer formats whole seconds by flooring; round overtime up.
                        val displayedOverrun = ((overrun + 999L) / 1000L) * 1000L
                        val hourStyle = prefs.getInt("hour_display_widget", 2).coerceIn(0, 2)
                        val nextBoundary = nextHourFormatBoundary(displayedOverrun, hourStyle, increasing = true)
                        val nextFormatRefresh = if (running && nextBoundary != null) {
                            System.currentTimeMillis() + (nextBoundary - displayedOverrun)
                        } else null
                        scheduleFormatRefresh(context, id, nextFormatRefresh)
                        if (running) {
                            val chronometerFormat = hourPrefix(displayedOverrun, hourStyle) + "%s+"
                            views.setChronometer(R.id.big_clock_chronometer, elapsedNow - displayedOverrun, chronometerFormat, true)
                            views.setChronometerCountDown(R.id.big_clock_chronometer, false)
                            views.setViewVisibility(R.id.big_clock_paused, android.view.View.GONE)
                            views.setViewVisibility(R.id.big_clock_chronometer, android.view.View.VISIBLE)
                        } else {
                            setPausedWidgetText(views, overrun, true, suffix = "+", shrinkSuffix = false, hourStyle = prefs.getInt("hour_display_widget", 2))
                        }
                    } else {
                        val remaining = raw.coerceAtLeast(0L)
                        val hourStyle = prefs.getInt("hour_display_widget", 2).coerceIn(0, 2)
                        val nextBoundary = nextHourFormatBoundary(remaining, hourStyle, increasing = false)
                        val nextFormatRefresh = if (running && remaining > 0L && nextBoundary != null) {
                            System.currentTimeMillis() + (remaining - nextBoundary)
                        } else null
                        scheduleFormatRefresh(context, id, nextFormatRefresh)
                        val timerRunning = running && remaining > 0L
                        val chronometerFormat = hourPrefix(remaining, hourStyle) + "%s"
                        views.setChronometer(
                            R.id.big_clock_chronometer,
                            elapsedNow + remaining,
                            chronometerFormat,
                            timerRunning
                        )
                        views.setChronometerCountDown(R.id.big_clock_chronometer, true)
                        setPausedWidgetText(views, remaining, !timerRunning, suffix = prefs.getString("pause_symbol_widget", "") ?: "", hourStyle = prefs.getInt("hour_display_widget", 2),
                        symbolSizeSp = if (prefs.getBoolean("pause_symbol_follow_widget", true)) 0 else prefs.getInt("pause_symbol_size_widget", 0),
                        baseSizeSp = if (layoutId == R.layout.widget_big_clock_horizontal) 80 else 88)
                    }
                    val cycleActive = prefs.getBoolean("down_cycle_master_enabled", false) &&
                        (prefs.getString("down_cycle_mode_${group + 1}", "off") ?: "off") != "off"
                    val groupNumber = if (cycleActive) arrayOf("①", "②", "③")[group] else (group + 1).toString()
                    views.setTextViewText(R.id.big_clock_city, "第${groupNumber}组倒计时")
                }
            }

            // The nine text colors belong to the desktop widget only.
            // The detail/full-screen activities keep their existing independent styling.
            val widgetTextColor = prefs.getInt("widget_text_color_${mode}_${group + 1}", Color.WHITE)
            views.setTextColor(R.id.big_clock_wall_time, widgetTextColor)
            views.setTextColor(R.id.big_clock_chronometer, widgetTextColor)
            views.setTextColor(R.id.big_clock_paused, widgetTextColor)

            val bg = prefs.getInt("background_color", 0xFF33343A.toInt())
            val alpha = prefs.getInt("background_alpha", 190).coerceIn(0, 255)
            val color = Color.argb(alpha, Color.red(bg), Color.green(bg), Color.blue(bg))
            views.setInt(R.id.big_clock_root, "setBackgroundColor", color)

            val numberAction = prefs.getInt(KEY_DISPLAY_NUMBER_ACTION, DISPLAY_ACTION_DETAIL)
            val labelAction = prefs.getInt(KEY_DISPLAY_LABEL_ACTION, DISPLAY_ACTION_FULLSCREEN)
            val numberPending = displayActionPendingIntent(context, id, mode, group, numberAction, false)
            numberPending?.let {
                views.setOnClickPendingIntent(R.id.big_clock_wall_time, it)
                views.setOnClickPendingIntent(R.id.big_clock_chronometer, it)
                // Paused timers use a separate TextView; keep its number tap action identical.
                views.setOnClickPendingIntent(R.id.big_clock_paused, it)
            }
            // The marker's overlay occupies the same area as the number. While idle,
            // route that overlay to the exact same action as the number beneath it.
            views.setOnClickPendingIntent(
                R.id.big_clock_alarm_music_touch_target,
                if (musicOn && alertActive) stopAlertPending else if (musicOn) numberPending else null
            )
            displayActionPendingIntent(context, id, mode, group, labelAction, true)?.let {
                views.setOnClickPendingIntent(R.id.big_clock_city, it)
            }
            listOf("clock", "up", "down").forEachIndexed { index, item ->
                val intent = Intent(context, BigClockWidgetProvider::class.java).apply {
                    action = ACTION_MODE
                    putExtra(EXTRA_MODE, item)
                    putExtra(EXTRA_APPWIDGET_ID, id)
                    data = android.net.Uri.parse("bigclock://mode/$id/$index")
                }
                val pending = PendingIntent.getBroadcast(
                    context, 8800 + id * 3 + index, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(MODE_IDS[index], pending)
            }
            manager.updateAppWidget(id, views)
        }
    }
}
