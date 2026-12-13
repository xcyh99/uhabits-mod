package org.isoron.uhabits.weather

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
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.style.RelativeSizeSpan
import android.text.style.SuperscriptSpan
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import org.isoron.uhabits.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Weather widget: cached-first rendering with an asynchronous forecast refresh.
 *
 * The high and low curves are drawn together into one bitmap and delivered
 * through an ImageView in RemoteViews, keeping the widget host-compatible.
 */
class WeatherWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                scheduleAutoRefresh(context)
            }
            ACTION_SELECT_DAY -> {
                val tappedDate = intent.getStringExtra(EXTRA_SELECTED_DATE) ?: return
                val currentSelectedDate = prefs.getString(PREF_SELECTED_DATE, WeatherRepository.todayDate())
                // Tapping the already-selected non-today date toggles the selection off.
                // Returning to today clears the green selection marker and restores today's data.
                val selectedDate = if (
                    tappedDate != WeatherRepository.todayDate() && tappedDate == currentSelectedDate
                ) {
                    WeatherRepository.todayDate()
                } else {
                    tappedDate
                }
                val editor = prefs.edit()
                    .putString(PREF_SELECTED_DATE, selectedDate)
                    .putInt(PREF_HOURLY_OFFSET, 0)
                if (selectedDate == WeatherRepository.todayDate()) {
                    editor.remove(PREF_SELECTED_AT).apply()
                    cancelAutoReset(context)
                } else {
                    editor.putLong(PREF_SELECTED_AT, System.currentTimeMillis()).apply()
                    scheduleAutoReset(context)
                }
                updateWeatherWidgets(context)
            }
            ACTION_AUTO_RESET_DAY -> {
                resetSelectedDay(context)
                updateWeatherWidgets(context)
            }
            Intent.ACTION_USER_PRESENT -> {
                val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                val selectedDate = prefs.getString(PREF_SELECTED_DATE, WeatherRepository.todayDate())
                if (selectedDate != WeatherRepository.todayDate()) {
                    resetSelectedDay(context)
                    updateWeatherWidgets(context)
                }
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                resetSelectedDay(context)
                scheduleAutoRefresh(context)
                updateWeatherWidgets(context)
            }
            ACTION_RESCHEDULE_AUTO_RESET -> {
                scheduleAutoReset(context)
                updateWeatherWidgets(context)
            }
            ACTION_SHIFT_HOURLY_WINDOW -> {
                val direction = intent.getIntExtra(EXTRA_HOURLY_SHIFT, 0).coerceIn(-1, 1)
                val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                val current = prefs.getInt(PREF_HOURLY_OFFSET, 0).coerceAtLeast(0)
                val step = prefs.getInt(PREF_HOURLY_PAGE_STEP, 1).coerceAtLeast(1)
                val maxOffset = prefs.getInt(PREF_HOURLY_MAX_OFFSET, 0).coerceAtLeast(0)
                val next = when {
                    direction > 0 -> minOf(((current / step) + 1) * step, maxOffset)
                    direction < 0 -> (((current - 1).coerceAtLeast(0) / step) * step)
                    else -> current
                }
                prefs.edit().putInt(PREF_HOURLY_OFFSET, next).apply()
                updateWeatherWidgets(context)
            }
            ACTION_RESCHEDULE_AUTO_UPDATE -> {
                scheduleAutoRefresh(context)
                updateWeatherWidgets(context)
            }
            ACTION_AUTO_REFRESH_WEATHER -> {
                val scope = prefs.getString(
                    WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_SCOPE,
                    WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_CURRENT
                ) ?: WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_CURRENT
                val pendingResult = goAsync()
                Thread {
                    val cities = if (scope == WeatherWidgetSettingsActivity.AUTO_UPDATE_SCOPE_ALL) {
                        WeatherCityStore.cities(context)
                    } else {
                        WeatherRepository.currentUsingCities(context)
                    }
                    WeatherRepository.refreshCities(context, cities) {
                        try {
                            updateWeatherWidgets(context)
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }.start()
            }
            ACTION_SHARED_CACHE_UPDATED, ACTION_UPDATE_STALE_COLOR -> {
                updateWeatherWidgets(context)
            }
            ACTION_REFRESH_WEATHER -> {
                // Show green feedback immediately, then restore the data-driven color
                // exactly one second after the tap, independent of network duration.
                val refreshStartedAt = System.currentTimeMillis()
                val mainHandler = Handler(Looper.getMainLooper())
                updateWeatherWidgets(context, isRefreshing = true)
                WeatherRepository.fetch(context, force = true) { refreshedSnapshot ->
                    // Keep green for the full second if the request finishes quickly.
                    // If it takes longer, its result is rendered as soon as it arrives.
                    val remainingFeedbackMs =
                        (1_000L - (System.currentTimeMillis() - refreshStartedAt)).coerceAtLeast(0L)
                    mainHandler.postDelayed({
                        updateWeatherWidgets(context, refreshedSnapshot, isRefreshing = false)
                    }, remainingFeedbackMs)
                }
            }
            else -> return
        }
    }

    /**
     * Never leave the launcher on the provider's initial "loading" layout when
     * rendering fails. Build the full RemoteViews off-host, then submit it; if
     * either rendering or the Binder update fails, submit a tiny safe fallback.
     */
    private fun updateWeatherWidgetSafely(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        options: Bundle,
        snapshot: WeatherSnapshot?,
        isRefreshing: Boolean = false
    ) {
        try {
            val rendered = createWeatherViews(context, options, snapshot, isRefreshing)
            manager.updateAppWidget(appWidgetId, rendered)
        } catch (error: Throwable) {
            Log.e("WeatherWidgetProvider", "Weather widget render failed for id=$appWidgetId", error)
            try {
                val fallback = RemoteViews(context.packageName, R.layout.widget_weather_loading)
                fallback.setTextViewText(R.id.weather_loading_text, "天气组件暂不可用，点击打开天气")
                val openWeather = PendingIntent.getActivity(
                    context,
                    7300 + appWidgetId,
                    Intent(context, WeatherDetailActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                fallback.setOnClickPendingIntent(R.id.weather_loading_text, openWeather)
                manager.updateAppWidget(appWidgetId, fallback)
            } catch (fallbackError: Throwable) {
                Log.e("WeatherWidgetProvider", "Weather widget fallback update failed for id=$appWidgetId", fallbackError)
            }
        }
    }

    private fun updateWeatherWidgets(
        context: Context,
        supplied: WeatherSnapshot? = null,
        isRefreshing: Boolean = false
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, WeatherWidgetProvider::class.java))
        val readHistory = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
        val snapshot = supplied ?: WeatherRepository.load(context, readHistory)
        ids.forEach { id ->
            updateWeatherWidgetSafely(
                context, manager, id, manager.getAppWidgetOptions(id), snapshot, isRefreshing
            )
        }
    }

    private fun staleColorPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            STALE_COLOR_REQUEST_CODE,
            Intent(context, WeatherWidgetProvider::class.java).setAction(ACTION_UPDATE_STALE_COLOR),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleStaleColorUpdate(context: Context, fetchedAt: Long, thresholdHours: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = staleColorPendingIntent(context)
        alarmManager.cancel(pendingIntent)
        if (fetchedAt <= 0L) return
        val triggerAt = fetchedAt + thresholdHours.coerceIn(1, 24) * 60L * 60L * 1000L
        if (triggerAt <= System.currentTimeMillis()) return
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
    }

    private fun resetSelectedDay(context: Context) {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(PREF_SELECTED_DATE, WeatherRepository.todayDate())
            .remove(PREF_SELECTED_AT)
            .apply()
        cancelAutoReset(context)
    }

    private fun autoResetPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, AUTO_RESET_REQUEST_CODE,
            Intent(context, WeatherWidgetProvider::class.java).setAction(ACTION_AUTO_RESET_DAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun cancelAutoReset(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(autoResetPendingIntent(context))
    }

    private fun scheduleAutoReset(context: Context) {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val minutes = prefs.getInt(WeatherWidgetSettingsActivity.PREF_AUTO_RESET_MINUTES, 5)
        val selected = prefs.getString(PREF_SELECTED_DATE, WeatherRepository.todayDate())
        val selectedAt = prefs.getLong(PREF_SELECTED_AT, 0L)
        cancelAutoReset(context)
        if (minutes <= 0 || selected == WeatherRepository.todayDate() || selectedAt <= 0L) return
        val triggerAt = selectedAt + minutes * 60_000L
        if (triggerAt <= System.currentTimeMillis()) {
            resetSelectedDay(context)
            updateWeatherWidgets(context)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            autoResetPendingIntent(context)
        )
    }

    private fun autoRefreshPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, AUTO_REFRESH_REQUEST_CODE,
            Intent(context, WeatherWidgetProvider::class.java).setAction(ACTION_AUTO_REFRESH_WEATHER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleAutoRefresh(context: Context) {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = autoRefreshPendingIntent(context)
        alarmManager.cancel(pendingIntent)
        if (!prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_ENABLED, false)) return
        val hours = prefs.getInt(
            WeatherWidgetSettingsActivity.PREF_AUTO_UPDATE_HOURS,
            WeatherWidgetSettingsActivity.DEFAULT_AUTO_UPDATE_HOURS
        ).coerceIn(1, 168)
        val intervalMillis = hours * 60L * 60L * 1000L
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + intervalMillis,
            intervalMillis,
            pendingIntent
        )
    }

    private fun normalizeSelectedDate(context: Context) {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val selected = prefs.getString(PREF_SELECTED_DATE, WeatherRepository.todayDate())
        val selectedAt = prefs.getLong(PREF_SELECTED_AT, 0L)
        val minutes = prefs.getInt(WeatherWidgetSettingsActivity.PREF_AUTO_RESET_MINUTES, 5)
        if (selected != WeatherRepository.todayDate() && selectedAt <= 0L) {
            // Migrate a day selection saved by an older build that had no inactivity timestamp.
            resetSelectedDay(context)
            return
        }
        if (selected != WeatherRepository.todayDate() && minutes > 0 && selectedAt > 0L &&
            System.currentTimeMillis() - selectedAt >= minutes * 60_000L) {
            resetSelectedDay(context)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        scheduleAutoRefresh(context)
        val readHistory = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
        val cached = WeatherRepository.load(context, readHistory)
        ids.forEach { id ->
            updateWeatherWidgetSafely(context, manager, id, manager.getAppWidgetOptions(id), cached)
        }

        // Refresh once for this update batch. The repository returns cached data on network failure.
        WeatherRepository.fetch(context) { fresh ->
            if (fresh != null) {
                ids.forEach { id ->
                    updateWeatherWidgetSafely(context, manager, id, manager.getAppWidgetOptions(id), fresh)
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateWeatherWidgetSafely(
            context,
            manager,
            appWidgetId,
            newOptions,
            WeatherRepository.load(
                context,
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
            )
        )
    }

    /**
     * First-row width policy only: restore all optional units, then hide them
     * in the agreed order when their fixed XML text sizes cannot fit.
     * No automatic font resizing, wrapping, inset adjustment, or alignment.
     */
    private fun applyHeaderPriorityLayout(
        context: Context,
        views: RemoteViews,
        widgetWidthDp: Int,
        headerHeightDp: Int,
        city: String,
        updated: String,
        description: String,
        high: String,
        low: String,
        humidity: String,
        rain: String,
        wind: String
    ) {
        val density = context.resources.displayMetrics.density
        val scaledDensity = context.resources.displayMetrics.scaledDensity
        val fixedHeaderHeightPx = (headerHeightDp * density).roundToInt()

        // The first, third, and fourth units have fixed 33dp widths.
        // The second (description) unit takes all remaining width.
        val cityWidthDp = 33f
        val temperatureWidthDp = 33f
        val detailWidthDp = 33f

        // Restore all units first; each render recalculates the priority from
        // the full layout so hidden units return when sufficient width exists.
        views.setViewVisibility(R.id.weather_city_area, View.VISIBLE)
        views.setViewVisibility(R.id.weather_header_divider_left, View.VISIBLE)
        views.setViewVisibility(R.id.weather_detail_info, View.VISIBLE)
        views.setViewVisibility(R.id.weather_header_divider_right, View.VISIBLE)
        views.setViewVisibility(R.id.weather_current_temp_area, View.VISIBLE)
        views.setViewVisibility(R.id.weather_header_divider_temperature, View.VISIBLE)
        views.setViewVisibility(R.id.weather_current_desc, View.VISIBLE)

        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG)
        fun measure(text: String, sizeSp: Float, bold: Boolean = false): Float {
            paint.textSize = sizeSp * scaledDensity
            paint.typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            return paint.measureText(text) / density
        }

        var visibleDividers = 3
        var visibleFixedWidth = cityWidthDp + temperatureWidthDp + detailWidthDp
        fun descriptionAvailableWidthDp(): Float =
            (widgetWidthDp - 10f - visibleDividers - visibleFixedWidth).coerceAtLeast(0f)

        // The second unit uses its available space first. Only when its actual
        // description cannot fit do the fixed side units yield, in this order:
        // fourth unit, first unit, then third unit.
        val descriptionRequiredWidth = measure(description, 26f, bold = true) + 2f
        // App-widget hosts can make the real content area slightly narrower than
        // the width reported in options. Keep an additional safety allowance so
        // the centered description is never left partially clipped at the edges.
        val descriptionSafetyWidthDp = 8f
        fun descriptionNeedsMoreWidth(): Boolean =
            descriptionAvailableWidthDp() + 0.5f <
                descriptionRequiredWidth + descriptionSafetyWidthDp

        val detailRequiredWidth = maxOf(
            measure("湿", 8f) + measure(humidity, 16f) + 2f,
            measure("降", 8f) + measure(rain, 16f) + 2f,
            measure("风", 8f) + measure(wind, 16f) + 2f
        ) + 1f
        val descriptionAvailableInitially = descriptionAvailableWidthDp()
        val detailNeedsMoreWidth = detailWidthDp + 0.5f < detailRequiredWidth
        val descriptionNeedsMoreInitially = descriptionNeedsMoreWidth()
        Log.d(
            "WeatherWidgetLayoutDiag",
            "headerInput widthDp=$widgetWidthDp description='${description}' " +
                "descriptionMeasuredDp=$descriptionRequiredWidth " +
                "descriptionAvailableDp=$descriptionAvailableInitially " +
                "descriptionSafetyDp=$descriptionSafetyWidthDp " +
                "detailMeasuredRequiredDp=$detailRequiredWidth detailFixedDp=$detailWidthDp " +
                "detailNeedsMore=$detailNeedsMoreWidth descriptionNeedsMore=$descriptionNeedsMoreInitially"
        )
        // Priority 2: hide the fourth unit first.
        val hideDetail = detailWidthDp + 0.5f < detailRequiredWidth || descriptionNeedsMoreWidth()
        if (hideDetail) {
            views.setViewVisibility(R.id.weather_detail_info, View.GONE)
            views.setViewVisibility(R.id.weather_header_divider_right, View.GONE)
            visibleFixedWidth -= detailWidthDp
            visibleDividers--
        }

        val cityRequiredWidth = maxOf(
            measure(city, 10f, bold = true),
            measure(updated, 8f),
            measure("999H", 8f)
        ) + 2f
        // Priority 3: hide the first unit only after the fourth has yielded.
        val hideCity = cityWidthDp + 0.5f < cityRequiredWidth || descriptionNeedsMoreWidth()
        if (hideCity) {
            views.setViewVisibility(R.id.weather_city_area, View.GONE)
            views.setViewVisibility(R.id.weather_header_divider_left, View.GONE)
            visibleFixedWidth -= cityWidthDp
            visibleDividers--
        }

        val temperatureRequiredWidth = maxOf(
            measure("$high°", 16f, bold = true),
            measure("$low°", 16f, bold = true)
        ) + 2f
        // Priority 4: the third unit is the last one to be hidden.
        val hideTemperature = temperatureWidthDp + 0.5f < temperatureRequiredWidth || descriptionNeedsMoreWidth()
        if (hideTemperature) {
            views.setViewVisibility(R.id.weather_current_temp_area, View.GONE)
            views.setViewVisibility(R.id.weather_header_divider_temperature, View.GONE)
        }

        // Only after all three side units have yielded does the description
        // receive any font-size reduction. Preserve 26sp whenever it fits.
        val onlyDescriptionRemains = hideDetail && hideCity && hideTemperature
        val availableDescriptionWidth = (
            widgetWidthDp - 10f -
                (if (hideCity) 0f else cityWidthDp) -
                (if (hideDetail) 0f else detailWidthDp) -
                (if (hideTemperature) 0f else temperatureWidthDp) -
                (if (hideCity) 0f else 1f) -
                (if (hideDetail) 0f else 1f) -
                (if (hideTemperature) 0f else 1f)
            ).coerceAtLeast(0f)
        val baseDescriptionWidth = measure(description, 26f, bold = true) + 2f
        if (onlyDescriptionRemains && availableDescriptionWidth + 0.5f < baseDescriptionWidth) {
            var fittedSizeSp = 26f
            while (fittedSizeSp > 14f &&
                measure(description, fittedSizeSp, bold = true) + 2f > availableDescriptionWidth
            ) {
                fittedSizeSp -= 1f
            }
            views.setTextViewTextSize(R.id.weather_current_desc, TypedValue.COMPLEX_UNIT_SP, fittedSizeSp)
            val stillNeedsSecondLine =
                measure(description, fittedSizeSp, bold = true) + 2f > availableDescriptionWidth
            // Keep the configured row height. A long name may wrap to two lines,
            // but it is clipped within the fixed row rather than expanding the widget.
            views.setInt(R.id.weather_current_desc, "setMaxLines", if (stillNeedsSecondLine) 2 else 1)
            views.setBoolean(R.id.weather_current_desc, "setSingleLine", !stillNeedsSecondLine)
            views.setInt(R.id.weather_current_desc, "setHeight", fixedHeaderHeightPx)
        } else {
            views.setTextViewTextSize(R.id.weather_current_desc, TypedValue.COMPLEX_UNIT_SP, 26f)
            views.setInt(R.id.weather_current_desc, "setMaxLines", 1)
            views.setBoolean(R.id.weather_current_desc, "setSingleLine", true)
            views.setInt(R.id.weather_current_desc, "setHeight", fixedHeaderHeightPx)
        }

        // Hide only the painted line, retaining each divider's original 1dp slot.
        val dividerPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val showHeaderDividers = dividerPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_ALL_BORDERS, true) &&
            dividerPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HEADER_DIVIDERS, true)
        val dividerColor = if (showHeaderDividers) 0x667D91A8 else Color.TRANSPARENT
        views.setInt(R.id.weather_header_divider_left, "setBackgroundColor", dividerColor)
        views.setInt(R.id.weather_header_divider_temperature, "setBackgroundColor", dividerColor)
        views.setInt(R.id.weather_header_divider_right, "setBackgroundColor", dividerColor)

        Log.d(
            "WeatherWidgetLayoutDiag",
            "headerResult descriptionAvailableDp=${descriptionAvailableWidthDp()} " +
                "cityRequiredDp=$cityRequiredWidth temperatureRequiredDp=$temperatureRequiredWidth " +
                "hiddenUnits=fourth:$hideDetail,first:$hideCity,third:$hideTemperature"
        )
    }

    private fun createWeatherViews(
        context: Context,
        options: Bundle,
        snapshot: WeatherSnapshot?,
        isRefreshing: Boolean = false
    ): RemoteViews {
        normalizeSelectedDate(context)
        val views = RemoteViews(context.packageName, R.layout.widget_weather_line_test)

        val widgetPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val widgetMinWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val widgetMaxWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val widgetWidthDp = getWidgetWidthDp(options)
        Log.d(
            "WeatherWidgetLayoutDiag",
            "widgetOptions minWidthDp=$widgetMinWidthDp maxWidthDp=$widgetMaxWidthDp " +
                "selectedWidthDp=$widgetWidthDp density=${context.resources.displayMetrics.density}"
        )
        val staleHours = widgetPrefs.getInt(
            WeatherWidgetSettingsActivity.PREF_STALE_HOURS,
            WeatherWidgetSettingsActivity.DEFAULT_STALE_HOURS
        ).coerceIn(1, 24)
        val backgroundPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        if (backgroundPrefs.contains(WeatherWidgetSettingsActivity.PREF_BACKGROUND_COLOR) ||
            backgroundPrefs.contains(WeatherWidgetSettingsActivity.PREF_BACKGROUND_ALPHA)) {
            val baseColor = backgroundPrefs.getInt(
                WeatherWidgetSettingsActivity.PREF_BACKGROUND_COLOR, Color.rgb(34, 41, 53)
            )
            val alphaPercent = backgroundPrefs.getInt(
                WeatherWidgetSettingsActivity.PREF_BACKGROUND_ALPHA,
                WeatherWidgetSettingsActivity.DEFAULT_BACKGROUND_ALPHA
            ).coerceIn(0, 100)
            val widgetColor = Color.argb(
                (alphaPercent * 255 / 100),
                Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)
            )
            views.setInt(R.id.weather_widget_root, "setBackgroundColor", widgetColor)
            // The header's original translucent overlay would tint the selected color.
            views.setInt(R.id.weather_header, "setBackgroundColor", Color.TRANSPARENT)
        }

        val density = context.resources.displayMetrics.density
        fun setTextHeight(viewId: Int, heightDp: Int) {
            if (viewId == 0) return
            val heightPx = (heightDp.coerceAtLeast(1) * density).roundToInt()
            views.setInt(viewId, "setHeight", heightPx)
        }
        fun setHourlyRowHeight(
            rowId: Int,
            previousId: Int,
            nextId: Int,
            prefix: String,
            heightKey: String,
            defaultHeight: Int
        ) {
            val rowHeightDp = widgetPrefs.getInt(heightKey, defaultHeight).coerceIn(24, 300)
            val timeHeightDp = (rowHeightDp * 0.25f).roundToInt().coerceAtLeast(1)
            val iconHeightDp = (rowHeightDp * 0.45f).roundToInt().coerceAtLeast(1)
            val tempHeightDp = (rowHeightDp - timeHeightDp - iconHeightDp).coerceAtLeast(1)
            views.setViewPadding(rowId, (4f * density).roundToInt(), 0, (4f * density).roundToInt(), 0)
            setTextHeight(previousId, rowHeightDp)
            setTextHeight(nextId, rowHeightDp)
            views.setTextViewTextSize(previousId, TypedValue.COMPLEX_UNIT_SP, (rowHeightDp * 0.34f).coerceIn(9f, 18f))
            views.setTextViewTextSize(nextId, TypedValue.COMPLEX_UNIT_SP, (rowHeightDp * 0.34f).coerceIn(9f, 18f))
            for (index in 0..7) {
                val timeId = context.resources.getIdentifier("${prefix}time_${index}", "id", context.packageName)
                val iconId = context.resources.getIdentifier("${prefix}icon_${index}", "id", context.packageName)
                val tempId = context.resources.getIdentifier("${prefix}temp_${index}", "id", context.packageName)
                if (timeId == 0 || iconId == 0 || tempId == 0) continue
                setTextHeight(timeId, timeHeightDp)
                setTextHeight(iconId, iconHeightDp)
                setTextHeight(tempId, tempHeightDp)
                views.setTextViewTextSize(timeId, TypedValue.COMPLEX_UNIT_SP, (timeHeightDp * 0.72f).coerceIn(6f, 8f))
                views.setTextViewTextSize(iconId, TypedValue.COMPLEX_UNIT_SP, (iconHeightDp * 0.76f).coerceIn(8f, 17f))
                views.setTextViewTextSize(tempId, TypedValue.COMPLEX_UNIT_SP, (tempHeightDp * 0.72f).coerceIn(6f, 9f))
            }
        }
        val showHeader = widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HEADER, true)
        val showForecast = widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_FORECAST, true)
        val showChart = widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_CHART, true)
        val showHourly = widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HOURLY, true)
        val showHourlyContinuation = widgetPrefs.getBoolean(
            WeatherWidgetSettingsActivity.PREF_SHOW_HOURLY_CONTINUATION, true
        )
        val readHistory = widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
        val historyStartDays = widgetPrefs.getInt(WeatherWidgetSettingsActivity.PREF_HISTORY_START_DAYS, 1)
        val chartAuto = widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_CHART_AUTO_HEIGHT, true)
        // The header row is fixed to the exact height selected in widget settings.
        // Long weather names may use two lines inside this height, but can never enlarge it.
        val headerHeightDp = widgetPrefs.getInt(
            WeatherWidgetSettingsActivity.PREF_HEADER_HEIGHT,
            WeatherWidgetSettingsActivity.DEFAULT_HEADER_HEIGHT
        ).coerceIn(24, 300)
        val cityLineHeightDp = (headerHeightDp * 0.34f).roundToInt().coerceAtLeast(1)
        val updatedLineHeightDp = (headerHeightDp * 0.33f).roundToInt().coerceAtLeast(1)
        val elapsedLineHeightDp = (headerHeightDp - cityLineHeightDp - updatedLineHeightDp).coerceAtLeast(1)
        fun applyMetricDisplay(
            labelId: Int,
            valueId: Int,
            label: String,
            value: String
        ) {
            views.setTextViewText(labelId, label)
            views.setTextViewText(valueId, value)
        }

        fun applyLeftHeaderPriority(cityText: String, updatedText: String, elapsedText: String) {
            views.setViewVisibility(R.id.weather_city, View.VISIBLE)
            views.setViewVisibility(R.id.weather_updated, View.VISIBLE)
            views.setViewVisibility(R.id.weather_elapsed, View.VISIBLE)
            views.setTextViewText(R.id.weather_city, cityText)
            views.setTextViewText(R.id.weather_updated, updatedText)
            views.setTextViewText(R.id.weather_elapsed, elapsedText)
        }
        views.setViewVisibility(R.id.weather_header, if (showHeader) android.view.View.VISIBLE else android.view.View.GONE)
        views.setViewVisibility(R.id.weather_day_desc_row, if (showForecast) android.view.View.VISIBLE else android.view.View.GONE)
        views.setViewVisibility(R.id.weather_hourly_row, if (showHourly) android.view.View.VISIBLE else android.view.View.GONE)
        views.setViewVisibility(
            R.id.weather_hourly_continuation_row,
            if (showHourlyContinuation) android.view.View.VISIBLE else android.view.View.GONE
        )
        views.setViewVisibility(R.id.weather_line_test_area, if (showChart && chartAuto) android.view.View.VISIBLE else android.view.View.GONE)
        views.setViewVisibility(R.id.weather_line_test_area_fixed, if (showChart && !chartAuto) android.view.View.VISIBLE else android.view.View.GONE)
        views.setViewVisibility(R.id.weather_remaining_space, if (showChart && chartAuto) android.view.View.GONE else android.view.View.VISIBLE)

        // Rows 1, 2, 4 and 5 are built to the configured height.
        // The chart remains the special case: it fills remaining space in auto mode.
        views.setViewPadding(R.id.weather_header, (5f * density).roundToInt(), 0, (5f * density).roundToInt(), 0)
        // Set an exact height, not a minimum: content must never push this row taller.
        val fixedHeaderHeightPx = (headerHeightDp * density).roundToInt()
        views.setInt(R.id.weather_header, "setMinimumHeight", fixedHeaderHeightPx)
        setTextHeight(R.id.weather_current_desc, headerHeightDp)
        val temperatureLineHeightDp = (headerHeightDp / 2f).roundToInt().coerceAtLeast(1)
        setTextHeight(R.id.weather_current_high, temperatureLineHeightDp)
        setTextHeight(R.id.weather_current_low, temperatureLineHeightDp)
        setTextHeight(R.id.weather_header_divider_left, headerHeightDp)
        setTextHeight(R.id.weather_header_divider_temperature, headerHeightDp)
        setTextHeight(R.id.weather_header_divider_right, headerHeightDp)
        setTextHeight(R.id.weather_city, cityLineHeightDp)
        setTextHeight(R.id.weather_updated, updatedLineHeightDp)
        setTextHeight(R.id.weather_elapsed, elapsedLineHeightDp)

        val forecastHeightDp = widgetPrefs.getInt(
            WeatherWidgetSettingsActivity.PREF_FORECAST_HEIGHT,
            WeatherWidgetSettingsActivity.DEFAULT_FORECAST_HEIGHT
        ).coerceIn(24, 300)
        val dayLabelHeightDp = (forecastHeightDp * 0.23f).roundToInt().coerceAtLeast(1)
        // Tighten the vertical gaps around the icon; give the temperature row more room.
        val dayIconHeightDp = (forecastHeightDp * 0.39f).roundToInt().coerceAtLeast(1)
        val dayTempHeightDp = (forecastHeightDp - dayLabelHeightDp - dayIconHeightDp).coerceAtLeast(1)
        views.setViewPadding(R.id.weather_day_desc_row, 0, 0, 0, 0)
        fun fitForecastTextSizes() {
            for (index in 0..6) {
                val dayId = context.resources.getIdentifier("weather_day_${index}", "id", context.packageName)
                val iconId = context.resources.getIdentifier("weather_icon_${index}", "id", context.packageName)
                val tempId = context.resources.getIdentifier("weather_desc_${index}", "id", context.packageName)
                val columnWidthDp = ((widgetWidthDp - DAILY_ROW_HORIZONTAL_PADDING_DP) / 7f).coerceAtLeast(1f)
                val iconSizeByHeight = (dayIconHeightDp * 0.88f).coerceIn(8f, 20f)
                // Seven forecast columns become very narrow in 1- and 2-cell widgets.
                // Fit the emoji to the actual column width as well as its row height.
                val iconSizeByWidth = (columnWidthDp * 0.90f).coerceIn(6f, 20f)
                if (dayId != 0) views.setTextViewTextSize(dayId, TypedValue.COMPLEX_UNIT_SP, (dayLabelHeightDp * 0.72f).coerceIn(6f, 10f))
                if (iconId != 0) views.setTextViewTextSize(iconId, TypedValue.COMPLEX_UNIT_SP, minOf(iconSizeByHeight, iconSizeByWidth))
                // Temperature size is calculated once for all seven columns in setDailyTemperatures().
            }
        }
        for (index in 0..6) {
            val dayId = context.resources.getIdentifier("weather_day_${index}", "id", context.packageName)
            val iconId = context.resources.getIdentifier("weather_icon_${index}", "id", context.packageName)
            val tempId = context.resources.getIdentifier("weather_desc_${index}", "id", context.packageName)
            setTextHeight(dayId, dayLabelHeightDp)
            setTextHeight(iconId, dayIconHeightDp)
            setTextHeight(tempId, dayTempHeightDp)
        }

        setHourlyRowHeight(
            R.id.weather_hourly_row, R.id.weather_hourly_previous, R.id.weather_hourly_next_first,
            "weather_hour_", WeatherWidgetSettingsActivity.PREF_HOURLY_HEIGHT,
            WeatherWidgetSettingsActivity.DEFAULT_HOURLY_HEIGHT
        )
        setHourlyRowHeight(
            R.id.weather_hourly_continuation_row, R.id.weather_hourly_previous_second, R.id.weather_hourly_next,
            "weather_hour_cont_", WeatherWidgetSettingsActivity.PREF_HOURLY_CONTINUATION_HEIGHT,
            WeatherWidgetSettingsActivity.DEFAULT_HOURLY_CONTINUATION_HEIGHT
        )

        val openDetails = Intent(context, WeatherDetailActivity::class.java)
            .putExtra(WeatherDetailActivity.EXTRA_FROM_WIDGET, true)
        // Always return to the weather home page, even if the detail activity
        // is already alive with a previously selected day.
        openDetails.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        val clickIntent = PendingIntent.getActivity(
            context,
            7001,
            openDetails,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // The second header region opens the weather main page.
        views.setOnClickPendingIntent(R.id.weather_current_desc, clickIntent)

        // The fourth-priority metadata region refreshes weather immediately.
        val refreshIntent = Intent(context, WeatherWidgetProvider::class.java)
            .setAction(ACTION_REFRESH_WEATHER)
        val refreshPendingIntent = PendingIntent.getBroadcast(
            context, 7002, refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.weather_city_area, refreshPendingIntent)

        // The three third-priority metric regions open component settings.
        val openSettings = Intent(context, WeatherWidgetSettingsActivity::class.java).apply {
            action = "org.isoron.habits.action.OPEN_WEATHER_WIDGET_SETTINGS"
            // Widget clicks originate outside the app's Activity stack. Always bring
            // the settings screen itself to the foreground, never the app home screen.
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        val settingsIntent = PendingIntent.getActivity(
            context, 7003, openSettings,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.weather_current_temp_area, settingsIntent)
        views.setOnClickPendingIntent(R.id.weather_humidity_area, settingsIntent)
        views.setOnClickPendingIntent(R.id.weather_rain_area, settingsIntent)
        views.setOnClickPendingIntent(R.id.weather_wind_area, settingsIntent)
        // The complete fourth unit, including its blank space, always opens weather settings.
        views.setOnClickPendingIntent(R.id.weather_detail_info, settingsIntent)

        if (snapshot == null || snapshot.days.isEmpty()) {
            scheduleStaleColorUpdate(context, 0L, staleHours)
            val refreshColor = if (isRefreshing) REFRESHING_TEXT_COLOR else STALE_TEXT_COLOR
            applyLeftHeaderPriority("天气", "--:--", "--")
            views.setTextColor(R.id.weather_city, refreshColor)
            views.setTextColor(R.id.weather_updated, refreshColor)
            views.setTextColor(R.id.weather_elapsed, refreshColor)
            views.setTextViewText(R.id.weather_current_desc, "…")
            views.setTextViewText(R.id.weather_current_high, "--")
            views.setTextViewText(R.id.weather_current_low, "--")
            applyMetricDisplay(R.id.weather_humidity_label, R.id.weather_humidity_value, "湿", "--")
            applyMetricDisplay(R.id.weather_rain_label, R.id.weather_rain_value, "降", "--")
            applyMetricDisplay(R.id.weather_wind_label, R.id.weather_wind_value, "风", "--")
            applyHeaderPriorityLayout(
                context, views, widgetWidthDp, headerHeightDp, "天气", "--:--", "…",
                "--", "--", "--", "--", "--"
            )
            setDailyTemperatures(views, List(7) { null }, widgetWidthDp)
            fitForecastTextSizes()
            applyDaySelection(
                views, emptyList(), null, widgetPrefs, widgetWidthDp,
                context.resources.displayMetrics.density
            )
            setHourlyForecast(context, views, emptyList(), WeatherRepository.todayDate(), widgetWidthDp, showHourly, showHourlyContinuation)
            clearChartImage(context, views, widgetWidthDp, options)
            applyRowBorders(views, widgetPrefs, backgroundPrefs.contains(WeatherWidgetSettingsActivity.PREF_BACKGROUND_COLOR) ||
                backgroundPrefs.contains(WeatherWidgetSettingsActivity.PREF_BACKGROUND_ALPHA))
            return views
        }

        val now = System.currentTimeMillis()
        val staleAfterMillis = staleHours * 60L * 60L * 1000L
        val isStale = snapshot.fetchedAt <= 0L || now - snapshot.fetchedAt >= staleAfterMillis
        val statusColor = when {
            isRefreshing -> REFRESHING_TEXT_COLOR
            isStale -> STALE_TEXT_COLOR
            else -> Color.WHITE
        }
        scheduleStaleColorUpdate(context, snapshot.fetchedAt, staleHours)
        val updated = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(snapshot.fetchedAt))
        val elapsedHours = ((now - snapshot.fetchedAt).coerceAtLeast(0L) / (60L * 60L * 1000L)).toInt()
        val elapsedLabel = if (elapsedHours < 1) "刚刚" else "${elapsedHours.coerceAtMost(999)}H"
        applyLeftHeaderPriority(snapshot.city.substringBefore(" · ").trim().ifBlank { snapshot.city }, updated, elapsedLabel)
        views.setTextColor(R.id.weather_city, statusColor)
        views.setTextColor(R.id.weather_updated, statusColor)
        views.setTextColor(R.id.weather_elapsed, statusColor)
        // The forecast row and the temperature chart keep the same seven-day slice.
        // Only the selected-day detail rows follow the user's tap.
        val days = WeatherRepository.displayDays(snapshot, readHistory, historyStartDays)
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val selectedDate = prefs.getString(PREF_SELECTED_DATE, WeatherRepository.todayDate())
        val selectedDay = days.firstOrNull { it.date == selectedDate }
            ?: days.firstOrNull { it.date == WeatherRepository.todayDate() }
            ?: days.firstOrNull()
        val selectedHours = selectedDay?.let { WeatherRepository.dayHours(snapshot, it.date) }.orEmpty()
        val noonHumidity = selectedHours.minByOrNull { hour ->
            kotlin.math.abs(hour.time.substringAfter('T').take(2).toIntOrNull()?.minus(12) ?: 24)
        }?.humidity
        val noonWind = selectedHours.minByOrNull { hour ->
            kotlin.math.abs(hour.time.substringAfter('T').take(2).toIntOrNull()?.minus(12) ?: 24)
        }?.wind
        // Today uses the API current observation; future dates use the noon hourly forecast.
        val selectedHumidity = if (selectedDay?.date == WeatherRepository.todayDate()) {
            snapshot.humidity
        } else {
            noonHumidity
        }
        // The selected date's highest hourly precipitation probability is shown.
        val selectedRainProbability = selectedHours.maxOfOrNull { it.rain } ?: selectedDay?.rain

        val selectedWeatherText = selectedDay?.let { WeatherRepository.weatherText(it.code) } ?: "天气"
        val highText = selectedDay?.high?.toString() ?: "--"
        val lowText = selectedDay?.low?.toString() ?: "--"
        views.setTextViewText(R.id.weather_current_desc, selectedWeatherText)
        views.setTextViewText(R.id.weather_current_high, highText)
        views.setTextViewText(R.id.weather_current_low, lowText)

        // Third-priority metric titles are always one character, in fixed order:
        // humidity, precipitation, wind. Their numeric text is slightly smaller.
        applyMetricDisplay(
            R.id.weather_humidity_label, R.id.weather_humidity_value,
            "湿", selectedHumidity?.toString() ?: "--"
        )
        applyMetricDisplay(
            R.id.weather_rain_label, R.id.weather_rain_value,
            "降", selectedRainProbability?.toString() ?: "--"
        )
        applyMetricDisplay(
            R.id.weather_wind_label, R.id.weather_wind_value,
            "风", noonWind?.toString() ?: "--"
        )
        applyHeaderPriorityLayout(
            context, views, widgetWidthDp, headerHeightDp,
            snapshot.city.substringBefore(" · ").trim().ifBlank { snapshot.city }, updated, selectedWeatherText, highText, lowText,
            selectedHumidity?.toString() ?: "--", selectedRainProbability?.toString() ?: "--",
            noonWind?.toString() ?: "--"
        )

        applyDaySelection(views, days, selectedDate, widgetPrefs, widgetWidthDp, context.resources.displayMetrics.density)
        for (i in 0..6) {
            val day = days.getOrNull(i)
            if (day == null) {
                views.setTextViewText(dayIds[i], "--")
                views.setViewVisibility(iconIds[i], View.INVISIBLE)
            } else {
                val useWeekdayLabels = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(WeatherWidgetSettingsActivity.PREF_USE_WEEKDAY_LABELS, false)
                views.setTextViewText(dayIds[i], WeatherRepository.dayLabel(day.date, useWeekdayLabels = useWeekdayLabels))
                views.setViewVisibility(iconIds[i], View.VISIBLE)
                views.setImageViewBitmap(
                    iconIds[i],
                    WeatherIconRenderer.bitmap(
                        context, day.code,
                        (26f * context.resources.displayMetrics.density).toInt(),
                        darkTheme = true
                    )
                )
                val selectDayIntent = Intent(context, WeatherWidgetProvider::class.java).apply {
                    action = ACTION_SELECT_DAY
                    putExtra(EXTRA_SELECTED_DATE, day.date)
                }
                val selectDayPendingIntent = PendingIntent.getBroadcast(
                    context,
                    7100 + i,
                    selectDayIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(todayCellIds[i], selectDayPendingIntent)
            }
        }

        // Use one shared layout decision for all seven forecast columns:
        // one line when every pair fits; otherwise two lines; if even one
        // two-line value is too wide, shrink all seven columns by the same amount.
        val temperaturePairs = (0..6).map { index ->
            days.getOrNull(index)?.let { it.high to it.low }
        }
        setDailyTemperatures(views, temperaturePairs, widgetWidthDp)
        fitForecastTextSizes()
        setHourlyForecast(
            context, views, snapshot.hours, selectedDay?.date ?: WeatherRepository.todayDate(),
            widgetWidthDp, showHourly, showHourlyContinuation
        )

        // One bitmap contains both curves and uses one shared temperature range.
        if (days.size == 7) {
            val density = context.resources.displayMetrics.density
            val widthPx = (widgetWidthDp * density).roundToInt().coerceAtLeast(1)
            val heightPx = getChartHeightPx(options, density, widgetPrefs)
            val curveGain = androidx.preference.PreferenceManager
                .getDefaultSharedPreferences(context)
                .getFloat(
                    WeatherWidgetSettingsActivity.PREF_CURVE_GAIN,
                    WeatherWidgetSettingsActivity.DEFAULT_CURVE_GAIN
                ).coerceIn(
                    WeatherWidgetSettingsActivity.MIN_GAIN,
                    WeatherWidgetSettingsActivity.SLIDER_MAX_GAIN
                )
            val showPlotBounds = androidx.preference.PreferenceManager
                .getDefaultSharedPreferences(context)
                .getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_PLOT_BOUNDS, false)
            val bitmap = WeatherLineBitmapRenderer.render(
                highs = days.map { it.high },
                lows = days.map { it.low },
                widthPx = widthPx,
                heightPx = heightPx,
                density = density,
                curveGain = curveGain,
                // The white boundary is now drawn around the full chart row
                // by RemoteViews, not inside this bitmap.
                showPlotBounds = false
            )
            views.setImageViewBitmap(R.id.weather_temperature_chart, bitmap)
            views.setImageViewBitmap(R.id.weather_temperature_chart_fixed, bitmap)
        } else {
            clearChartImage(context, views, widgetWidthDp, options)
        }
        // Apply all row borders after content and image actions. This keeps
        // the five independent switches as the final background operations
        // in the RemoteViews action list on Android 10 launchers.
        applyRowBorders(views, widgetPrefs, backgroundPrefs.contains(WeatherWidgetSettingsActivity.PREF_BACKGROUND_COLOR) ||
            backgroundPrefs.contains(WeatherWidgetSettingsActivity.PREF_BACKGROUND_ALPHA))
        return views
    }

    private fun applyDaySelection(
        views: RemoteViews,
        days: List<WeatherDay>,
        selectedDate: String?,
        prefs: android.content.SharedPreferences,
        widgetWidthDp: Int,
        density: Float
    ) {
        val today = WeatherRepository.todayDate()
        val firstDayIsToday = days.firstOrNull()?.date == today
        val showTodayBorder = prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_TODAY_BORDER, true) &&
            !(prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_HIDE_TODAY_BORDER_WHEN_FIRST, true) &&
                firstDayIsToday)
        val borderBitmap = if (showTodayBorder) {
            createTodayBorderBitmap(
                widgetWidthDp, density,
                prefs.getFloat(
                    WeatherWidgetSettingsActivity.PREF_TODAY_BORDER_WIDTH,
                    WeatherWidgetSettingsActivity.DEFAULT_TODAY_BORDER_WIDTH
                ),
                prefs.getInt(
                    WeatherWidgetSettingsActivity.PREF_TODAY_BORDER_COLOR,
                    WeatherWidgetSettingsActivity.DEFAULT_TODAY_BORDER_COLOR
                )
            )
        } else null

        todayCellIds.forEachIndexed { index, viewId ->
            val date = days.getOrNull(index)?.date
            val overlayId = todayBorderOverlayIds[index]
            when {
                date == today && borderBitmap != null -> {
                    views.setInt(viewId, "setBackgroundColor", Color.TRANSPARENT)
                    views.setImageViewBitmap(overlayId, borderBitmap)
                    views.setViewVisibility(overlayId, View.VISIBLE)
                }
                date == today -> {
                    views.setInt(viewId, "setBackgroundColor", Color.TRANSPARENT)
                    views.setViewVisibility(overlayId, View.GONE)
                }
                date != null && date == selectedDate -> {
                    views.setViewVisibility(overlayId, View.GONE)
                    views.setInt(viewId, "setBackgroundResource", R.drawable.weather_selected_day_border)
                }
                else -> {
                    views.setViewVisibility(overlayId, View.GONE)
                    views.setInt(viewId, "setBackgroundColor", Color.TRANSPARENT)
                }
            }
        }
    }

    private fun createTodayBorderBitmap(
        widgetWidthDp: Int,
        density: Float,
        borderWidthDp: Float,
        color: Int
    ): Bitmap {
        val widthPx = (widgetWidthDp / 7f * density).roundToInt().coerceAtLeast(1)
        val heightPx = (57f * density).roundToInt().coerceAtLeast(1)
        val strokePx = (borderWidthDp.coerceIn(0.5f, 5f) * density).coerceAtLeast(1f)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            this.color = color
        }
        val halfStroke = strokePx / 2f
        canvas.drawRoundRect(
            RectF(halfStroke, halfStroke, widthPx - halfStroke, heightPx - halfStroke),
            3f * density, 3f * density, paint
        )
        return bitmap
    }

    private fun applyRowBorders(
        views: RemoteViews,
        prefs: android.content.SharedPreferences,
        hasCustomBackground: Boolean
    ) {
        val allBorders = prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_ALL_BORDERS, true)
        val headerBorder = allBorders && prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HEADER_BORDER, false)
        if (headerBorder) {
            views.setInt(R.id.weather_header, "setBackgroundResource", R.drawable.weather_widget_row_border)
        } else if (hasCustomBackground) {
            views.setInt(R.id.weather_header, "setBackgroundColor", Color.TRANSPARENT)
        } else {
            views.setInt(R.id.weather_header, "setBackgroundColor", Color.argb(0x33, 47, 72, 100))
        }

        val forecastBorder = allBorders && prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_FORECAST_BORDER, false)
        views.setInt(
            R.id.weather_day_desc_row,
            if (forecastBorder) "setBackgroundResource" else "setBackgroundColor",
            if (forecastBorder) R.drawable.weather_widget_row_border else Color.TRANSPARENT
        )

        val chartBorder = allBorders && prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_PLOT_BOUNDS, false)
        val chartBackgroundMethod = if (chartBorder) "setBackgroundResource" else "setBackgroundColor"
        val chartBackgroundValue = if (chartBorder) R.drawable.weather_widget_row_border else Color.TRANSPARENT
        views.setInt(R.id.weather_line_test_area, chartBackgroundMethod, chartBackgroundValue)
        views.setInt(R.id.weather_line_test_area_fixed, chartBackgroundMethod, chartBackgroundValue)

        val hourlyBorder = allBorders && prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HOURLY_BORDER, false)
        views.setInt(
            R.id.weather_hourly_row,
            if (hourlyBorder) "setBackgroundResource" else "setBackgroundColor",
            if (hourlyBorder) R.drawable.weather_widget_row_border else Color.TRANSPARENT
        )
        val continuationBorder = allBorders && prefs.getBoolean(
            WeatherWidgetSettingsActivity.PREF_SHOW_HOURLY_CONTINUATION_BORDER, false
        )
        views.setInt(
            R.id.weather_hourly_continuation_row,
            if (continuationBorder) "setBackgroundResource" else "setBackgroundColor",
            if (continuationBorder) R.drawable.weather_widget_row_border else Color.TRANSPARENT
        )
    }

    private fun setHourlyForecast(
        context: Context,
        views: RemoteViews,
        hours: List<WeatherHour>,
        selectedDate: String,
        widgetWidthDp: Int,
        showFirstRow: Boolean,
        showSecondRow: Boolean
    ) {
        val visibleRows = if (showFirstRow && showSecondRow) 2 else 1
        val arrowSlots = if (visibleRows == 1) 2 else 1
        val count = ((widgetWidthDp - HOURLY_HORIZONTAL_PADDING_DP -
            HOURLY_ARROW_WIDTH_DP * arrowSlots) / HOURLY_CELL_MIN_WIDTH_DP)
            .coerceIn(HOURLY_MIN_COUNT, HOURLY_MAX_COUNT)
        val pageSize = count * visibleRows
        val today = selectedDate == WeatherRepository.todayDate()
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
        }
        val now = Date()
        val dateHours = hours.mapNotNull { hour ->
            runCatching { formatter.parse(hour.time) }.getOrNull()?.let { it to hour }
        }.sortedBy { it.first.time }

        // Keep missing hours as empty slots instead of compressing the timeline.
        // This preserves the real clock sequence and prevents later records from
        // shifting into an earlier hour's position.
        fun buildHourlySlots(records: List<Pair<Date, WeatherHour>>): List<WeatherHour?> {
            if (records.isEmpty()) return emptyList()
            val sorted = records.sortedBy { it.first.time }
            val byTime = sorted.associate { it.first.time to it.second }
            val firstTime = sorted.first().first.time
            val lastTime = sorted.last().first.time
            val slots = mutableListOf<WeatherHour?>()
            var slotTime = firstTime
            while (slotTime <= lastTime) {
                slots.add(byTime[slotTime])
                slotTime += 60L * 60L * 1000L
            }
            return slots
        }

        // For today, allow the real forecast to cross midnight, but never beyond
        // tomorrow 23:00. Tomorrow becomes reachable only when the API actually
        // supplies at least one hourly record for tomorrow. The final boundary
        // is the last real record within that allowed range.
        val timeline: List<WeatherHour?> = if (today) {
            val shanghaiZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
            val shanghaiCalendar = java.util.Calendar.getInstance(shanghaiZone).apply {
                time = now
            }
            // Start at the current Shanghai clock hour, not "now minus 30 minutes".
            // This avoids dropping the entire current-day forecast when the device
            // clock/time-zone and the API's Shanghai-local hourly labels differ.
            shanghaiCalendar.set(java.util.Calendar.MINUTE, 0)
            shanghaiCalendar.set(java.util.Calendar.SECOND, 0)
            shanghaiCalendar.set(java.util.Calendar.MILLISECOND, 0)
            val currentHourStart = shanghaiCalendar.timeInMillis
            val todayStart = shanghaiCalendar.clone() as java.util.Calendar
            todayStart.set(java.util.Calendar.HOUR_OF_DAY, 0)
            val tomorrowCalendar = shanghaiCalendar.clone() as java.util.Calendar
            tomorrowCalendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
            val tomorrowStart = tomorrowCalendar.timeInMillis
            tomorrowCalendar.set(java.util.Calendar.HOUR_OF_DAY, 23)
            tomorrowCalendar.set(java.util.Calendar.MINUTE, 0)
            val tomorrowEnd = tomorrowCalendar.timeInMillis

            val todayRecords = dateHours.filter { (time, _) ->
                time.time >= currentHourStart && time.time < tomorrowStart
            }
            val tomorrowRecords = dateHours.filter { (time, _) ->
                time.time >= tomorrowStart && time.time <= tomorrowEnd
            }
            val allowedRecords = if (tomorrowRecords.isNotEmpty()) {
                todayRecords + tomorrowRecords
            } else {
                todayRecords
            }
            buildHourlySlots(allowedRecords)
        } else {
            // A selected historical/future date remains confined to its own
            // actual hourly range; gaps are blank and adjacent dates are excluded.
            buildHourlySlots(
                dateHours.filter { (_, hour) -> hour.time.startsWith(selectedDate) }
                    .take(24)
            )
        }

        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val maxOffset = (timeline.size - pageSize).coerceAtLeast(0)
        val offset = prefs.getInt(PREF_HOURLY_OFFSET, 0).coerceIn(0, maxOffset)
        prefs.edit()
            .putInt(PREF_HOURLY_OFFSET, offset)
            .putInt(PREF_HOURLY_PAGE_STEP, count)
            .putInt(PREF_HOURLY_MAX_OFFSET, maxOffset)
            .apply()
        val visible = timeline.drop(offset).take(pageSize)

        fun fillRow(
            cellIds: IntArray,
            timeIds: IntArray,
            iconIds: IntArray,
            tempIds: IntArray,
            rowVisible: Boolean,
            startIndex: Int
        ) {
            for (index in 0 until HOURLY_MAX_COUNT) {
                val dataIndex = startIndex + index
                if (!rowVisible || index >= count || dataIndex >= visible.size) {
                    views.setViewVisibility(cellIds[index], View.GONE)
                    continue
                }
                val hour = visible[dataIndex]
                views.setViewVisibility(cellIds[index], View.VISIBLE)
                if (hour == null) {
                    // Keep the clock slot in place, but leave its content empty.
                    views.setTextViewText(timeIds[index], "")
                    views.setViewVisibility(iconIds[index], View.INVISIBLE)
                    views.setTextViewText(tempIds[index], "")
                } else {
                    views.setTextViewText(timeIds[index], hour.time.substringAfter('T').take(2) + "时")
                    views.setViewVisibility(iconIds[index], View.VISIBLE)
                    views.setImageViewBitmap(
                        iconIds[index],
                        WeatherIconRenderer.bitmap(
                            context, hour.code,
                            (22f * context.resources.displayMetrics.density).toInt(),
                            darkTheme = true
                        )
                    )
                    views.setTextViewText(tempIds[index], styleDegreeMarks("${hour.temperature}°"))
                }
            }
        }

        fillRow(hourlyCellIds, hourlyTimeIds, hourlyIconIds, hourlyTempIds, showFirstRow, 0)
        val secondStart = if (showFirstRow) count else 0
        fillRow(
            hourlyContinuationCellIds,
            hourlyContinuationTimeIds,
            hourlyContinuationIconIds,
            hourlyContinuationTempIds,
            showSecondRow,
            secondStart
        )

        // Keep controls inside the hourly rows. With two rows, previous is at
        // the first row's left edge and next at the second row's right edge.
        // With one row, both controls move to that visible row.
        val firstRowVisible = showFirstRow
        val secondRowVisible = showSecondRow
        val showFirstPrevious = firstRowVisible && offset > 0
        val showFirstNext = firstRowVisible && !secondRowVisible && offset < maxOffset
        val showSecondPrevious = secondRowVisible && !firstRowVisible && offset > 0
        val showSecondNext = secondRowVisible && offset < maxOffset

        views.setViewVisibility(R.id.weather_hourly_previous,
            if (showFirstPrevious) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.weather_hourly_next_first,
            if (showFirstNext) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.weather_hourly_previous_second,
            if (showSecondPrevious) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.weather_hourly_next,
            if (showSecondNext) View.VISIBLE else View.GONE)

        fun bindShift(viewId: Int, direction: Int, requestCode: Int) {
            val intent = Intent(context, WeatherWidgetProvider::class.java).apply {
                action = ACTION_SHIFT_HOURLY_WINDOW
                putExtra(EXTRA_HOURLY_SHIFT, direction)
            }
            val pending = PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(viewId, pending)
        }
        bindShift(R.id.weather_hourly_previous, -1, 7301)
        bindShift(R.id.weather_hourly_next_first, 1, 7302)
        bindShift(R.id.weather_hourly_previous_second, -1, 7303)
        bindShift(R.id.weather_hourly_next, 1, 7304)
    }

    /**
     * All seven columns share one line count and font size. Degree marks use
     * the original 113 styling (62% size, superscript) and remain visible when
     * the available column width can accommodate them.
     */
    private fun setDailyTemperatures(
        views: RemoteViews,
        pairs: List<Pair<Int, Int>?>,
        widgetWidthDp: Int
    ) {
        val values = pairs.map { pair ->
            (pair?.first?.toString() ?: "--") to (pair?.second?.toString() ?: "--")
        }
        val density = android.content.res.Resources.getSystem().displayMetrics.density
        val scaledDensity = android.content.res.Resources.getSystem().displayMetrics.scaledDensity
        val columnWidthPx = (((widgetWidthDp - DAILY_ROW_HORIZONTAL_PADDING_DP) / 7f) - 1.5f)
            .coerceAtLeast(1f) * density
        val measurePaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = DAILY_TEMPERATURE_BASE_SP * scaledDensity
        }
        val degreeWidth = measurePaint.measureText("°") * DEGREE_SIGN_SCALE
        fun measuredTemperature(value: String, includeDegree: Boolean): Float =
            measurePaint.measureText(value) + if (includeDegree) degreeWidth else 0f

        // Keep the original 113 maximum (9sp). The degree mark is included
        // in width calculations at its original 62% relative size.
        val widestPair = values.maxOf { (high, low) ->
            measuredTemperature(high, true) + measurePaint.measureText("/") +
                measuredTemperature(low, true)
        }
        val oneLine = widestPair <= columnWidthPx

        val twoLineSizeSp = if (oneLine) {
            DAILY_TEMPERATURE_BASE_SP
        } else {
            val widestSingleAtBase = values.maxOf { (high, low) ->
                maxOf(measuredTemperature(high, true), measuredTemperature(low, true))
            }
            val baseTwoLineWidth = widestSingleAtBase * DAILY_TEMPERATURE_TWO_LINE_SP /
                DAILY_TEMPERATURE_BASE_SP
            if (baseTwoLineWidth <= columnWidthPx) {
                DAILY_TEMPERATURE_TWO_LINE_SP
            } else {
                (DAILY_TEMPERATURE_TWO_LINE_SP * columnWidthPx / widestSingleAtBase)
                    .coerceIn(DAILY_TEMPERATURE_MIN_SP, DAILY_TEMPERATURE_TWO_LINE_SP)
            }
        }

        // If even the smallest permitted two-line value cannot fit with °,
        // preserve readable temperature digits and omit only the degree mark.
        val showDegree = oneLine || values.all { (high, low) ->
            maxOf(
                measuredTemperature(high, true),
                measuredTemperature(low, true)
            ) * twoLineSizeSp / DAILY_TEMPERATURE_BASE_SP <= columnWidthPx
        }

        for (index in 0..6) {
            val (high, low) = values[index]
            val text = SpannableStringBuilder()
            if (showDegree) appendTemperature(text, high) else text.append(high)
            if (oneLine) {
                text.append("/")
                if (showDegree) appendTemperature(text, low) else text.append(low)
            } else {
                text.append("\n")
                if (showDegree) appendTemperature(text, low) else text.append(low)
            }
            views.setTextViewText(tempIds[index], text)
            views.setTextViewTextSize(
                tempIds[index],
                TypedValue.COMPLEX_UNIT_SP,
                twoLineSizeSp
            )
        }
    }

    private fun styleDegreeMarks(value: String): SpannableStringBuilder {
        return SpannableStringBuilder(value).apply {
            var degreeStart = indexOf("°")
            while (degreeStart >= 0) {
                val degreeEnd = degreeStart + 1
                setSpan(
                    RelativeSizeSpan(DEGREE_SIGN_SCALE),
                    degreeStart,
                    degreeEnd,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                setSpan(
                    SuperscriptSpan(),
                    degreeStart,
                    degreeEnd,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                degreeStart = indexOf("°", degreeEnd)
            }
        }
    }

    private fun appendTemperature(target: SpannableStringBuilder, value: String) {
        target.append(value)
        val degreeStart = target.length
        target.append("°")
        target.setSpan(
            RelativeSizeSpan(DEGREE_SIGN_SCALE),
            degreeStart,
            target.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        target.setSpan(
            SuperscriptSpan(),
            degreeStart,
            target.length,
            SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    private fun getChartHeightPx(
        options: Bundle,
        density: Float,
        prefs: android.content.SharedPreferences
    ): Int {
        val chartAuto = prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_CHART_AUTO_HEIGHT, true)
        val chartHeightDp = if (!chartAuto) {
            (prefs.getInt(
                WeatherWidgetSettingsActivity.PREF_CHART_HEIGHT,
                WeatherWidgetSettingsActivity.DEFAULT_CHART_HEIGHT
            ).coerceIn(24, 300) - CHART_VERTICAL_PADDING_DP).coerceAtLeast(1)
        } else {
            val total = getWidgetHeightDp(options)
            val header = if (prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HEADER, true))
                prefs.getInt(WeatherWidgetSettingsActivity.PREF_HEADER_HEIGHT, WeatherWidgetSettingsActivity.DEFAULT_HEADER_HEIGHT) else 0
            val forecast = if (prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_FORECAST, true))
                prefs.getInt(WeatherWidgetSettingsActivity.PREF_FORECAST_HEIGHT, WeatherWidgetSettingsActivity.DEFAULT_FORECAST_HEIGHT) else 0
            val hourly = if (prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HOURLY, true))
                prefs.getInt(WeatherWidgetSettingsActivity.PREF_HOURLY_HEIGHT, WeatherWidgetSettingsActivity.DEFAULT_HOURLY_HEIGHT) else 0
            val hourlyContinuation = if (prefs.getBoolean(
                    WeatherWidgetSettingsActivity.PREF_SHOW_HOURLY_CONTINUATION, true
                )) prefs.getInt(
                    WeatherWidgetSettingsActivity.PREF_HOURLY_CONTINUATION_HEIGHT,
                    WeatherWidgetSettingsActivity.DEFAULT_HOURLY_CONTINUATION_HEIGHT
                ) else 0
            (total - header - forecast - hourly - hourlyContinuation - CHART_VERTICAL_PADDING_DP)
                .coerceAtLeast(CHART_MIN_HEIGHT_DP)
        }
        return (chartHeightDp * density).roundToInt().coerceAtLeast(1)
    }

    private fun clearChartImage(context: Context, views: RemoteViews, widgetWidthDp: Int, options: Bundle) {
        val density = context.resources.displayMetrics.density
        val widthPx = (widgetWidthDp * density).roundToInt().coerceAtLeast(1)
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val heightPx = getChartHeightPx(options, density, prefs)
        val empty = WeatherLineBitmapRenderer.empty(widthPx, heightPx)
        views.setImageViewBitmap(R.id.weather_temperature_chart, empty)
        views.setImageViewBitmap(R.id.weather_temperature_chart_fixed, empty)
    }

    private fun getWidgetWidthDp(options: Bundle): Int {
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        return when {
            minWidth > 0 -> minWidth
            maxWidth > 0 -> maxWidth
            else -> 50
        }
    }

    private fun getWidgetHeightDp(options: Bundle): Int {
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return when {
            maxHeight > 0 -> maxHeight
            minHeight > 0 -> minHeight
            else -> DEFAULT_WIDGET_HEIGHT_DP
        }
    }

    companion object {
        private const val ACTION_SELECT_DAY = "org.isoron.habits.action.SELECT_WEATHER_DAY"
        private const val ACTION_AUTO_RESET_DAY = "org.isoron.habits.action.AUTO_RESET_WEATHER_DAY"
        private const val ACTION_REFRESH_WEATHER = "org.isoron.habits.action.REFRESH_WEATHER"
        private const val ACTION_UPDATE_STALE_COLOR = "org.isoron.habits.action.UPDATE_WEATHER_STALE_COLOR"
        const val ACTION_SHARED_CACHE_UPDATED = "org.isoron.habits.action.SHARED_WEATHER_CACHE_UPDATED"
        private const val STALE_COLOR_REQUEST_CODE = 7202
        private const val STALE_TEXT_COLOR = 0xFFFF5555.toInt()
        private const val ACTION_RESCHEDULE_AUTO_RESET = "org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_RESET"
        private const val EXTRA_SELECTED_DATE = "weather_selected_date"
        private const val EXTRA_HOURLY_SHIFT = "weather_hourly_shift"
        private const val PREF_HOURLY_OFFSET = "weather_widget_hourly_offset"
        private const val PREF_HOURLY_PAGE_STEP = "weather_widget_hourly_page_step"
        private const val PREF_HOURLY_MAX_OFFSET = "weather_widget_hourly_max_offset"
        private const val ACTION_SHIFT_HOURLY_WINDOW = "org.isoron.habits.action.SHIFT_WEATHER_HOURLY_WINDOW"
        private const val PREF_SELECTED_DATE = "weather_widget_selected_date"
        private const val PREF_SELECTED_AT = "weather_widget_selected_at"
        private const val AUTO_RESET_REQUEST_CODE = 7201
        private const val AUTO_REFRESH_REQUEST_CODE = 7203
        private const val ACTION_RESCHEDULE_AUTO_UPDATE = "org.isoron.habits.action.RESCHEDULE_WEATHER_AUTO_UPDATE"
        private const val ACTION_AUTO_REFRESH_WEATHER = "org.isoron.habits.action.AUTO_REFRESH_WEATHER"
        private const val DEFAULT_WIDGET_HEIGHT_DP = 161
        private const val CHART_VERTICAL_PADDING_DP = 4
        private const val CHART_MIN_HEIGHT_DP = 32
        private const val DAILY_TEMPERATURE_BASE_SP = 9f
        private const val DAILY_TEMPERATURE_TWO_LINE_SP = 6.5f
        private const val DAILY_TEMPERATURE_MIN_SP = 5.5f
        private const val DAILY_ROW_HORIZONTAL_PADDING_DP = 10f
        private const val HOURLY_HORIZONTAL_PADDING_DP = 8
        private const val HOURLY_ARROW_WIDTH_DP = 20
        private const val HOURLY_CELL_MIN_WIDTH_DP = 34
        private const val HOURLY_MIN_COUNT = 3
        private const val HOURLY_MAX_COUNT = 8
        private const val DEGREE_SIGN_SCALE = 0.62f
        private const val REFRESHING_TEXT_COLOR = 0xFF43D17A.toInt()

        private val todayCellIds = intArrayOf(
            R.id.weather_day_cell_0, R.id.weather_day_cell_1, R.id.weather_day_cell_2,
            R.id.weather_day_cell_3, R.id.weather_day_cell_4, R.id.weather_day_cell_5,
            R.id.weather_day_cell_6
        )
        private val todayBorderOverlayIds = intArrayOf(
            R.id.weather_today_border_overlay_0, R.id.weather_today_border_overlay_1,
            R.id.weather_today_border_overlay_2, R.id.weather_today_border_overlay_3,
            R.id.weather_today_border_overlay_4, R.id.weather_today_border_overlay_5,
            R.id.weather_today_border_overlay_6
        )
        private val dayIds = intArrayOf(
            R.id.weather_day_0, R.id.weather_day_1, R.id.weather_day_2,
            R.id.weather_day_3, R.id.weather_day_4, R.id.weather_day_5,
            R.id.weather_day_6
        )
        private val iconIds = intArrayOf(
            R.id.weather_icon_0, R.id.weather_icon_1, R.id.weather_icon_2,
            R.id.weather_icon_3, R.id.weather_icon_4, R.id.weather_icon_5,
            R.id.weather_icon_6
        )
        private val tempIds = intArrayOf(
            R.id.weather_desc_0, R.id.weather_desc_1, R.id.weather_desc_2,
            R.id.weather_desc_3, R.id.weather_desc_4, R.id.weather_desc_5,
            R.id.weather_desc_6
        )
        private val hourlyCellIds = intArrayOf(
            R.id.weather_hour_cell_0, R.id.weather_hour_cell_1, R.id.weather_hour_cell_2,
            R.id.weather_hour_cell_3, R.id.weather_hour_cell_4, R.id.weather_hour_cell_5,
            R.id.weather_hour_cell_6, R.id.weather_hour_cell_7
        )
        private val hourlyTimeIds = intArrayOf(
            R.id.weather_hour_time_0, R.id.weather_hour_time_1, R.id.weather_hour_time_2,
            R.id.weather_hour_time_3, R.id.weather_hour_time_4, R.id.weather_hour_time_5,
            R.id.weather_hour_time_6, R.id.weather_hour_time_7
        )
        private val hourlyIconIds = intArrayOf(
            R.id.weather_hour_icon_0, R.id.weather_hour_icon_1, R.id.weather_hour_icon_2,
            R.id.weather_hour_icon_3, R.id.weather_hour_icon_4, R.id.weather_hour_icon_5,
            R.id.weather_hour_icon_6, R.id.weather_hour_icon_7
        )
        private val hourlyTempIds = intArrayOf(
            R.id.weather_hour_temp_0, R.id.weather_hour_temp_1, R.id.weather_hour_temp_2,
            R.id.weather_hour_temp_3, R.id.weather_hour_temp_4, R.id.weather_hour_temp_5,
            R.id.weather_hour_temp_6, R.id.weather_hour_temp_7
        )
        private val hourlyContinuationCellIds = intArrayOf(
            R.id.weather_hour_cont_cell_0, R.id.weather_hour_cont_cell_1,
            R.id.weather_hour_cont_cell_2, R.id.weather_hour_cont_cell_3,
            R.id.weather_hour_cont_cell_4, R.id.weather_hour_cont_cell_5,
            R.id.weather_hour_cont_cell_6, R.id.weather_hour_cont_cell_7
        )
        private val hourlyContinuationTimeIds = intArrayOf(
            R.id.weather_hour_cont_time_0, R.id.weather_hour_cont_time_1,
            R.id.weather_hour_cont_time_2, R.id.weather_hour_cont_time_3,
            R.id.weather_hour_cont_time_4, R.id.weather_hour_cont_time_5,
            R.id.weather_hour_cont_time_6, R.id.weather_hour_cont_time_7
        )
        private val hourlyContinuationIconIds = intArrayOf(
            R.id.weather_hour_cont_icon_0, R.id.weather_hour_cont_icon_1,
            R.id.weather_hour_cont_icon_2, R.id.weather_hour_cont_icon_3,
            R.id.weather_hour_cont_icon_4, R.id.weather_hour_cont_icon_5,
            R.id.weather_hour_cont_icon_6, R.id.weather_hour_cont_icon_7
        )
        private val hourlyContinuationTempIds = intArrayOf(
            R.id.weather_hour_cont_temp_0, R.id.weather_hour_cont_temp_1,
            R.id.weather_hour_cont_temp_2, R.id.weather_hour_cont_temp_3,
            R.id.weather_hour_cont_temp_4, R.id.weather_hour_cont_temp_5,
            R.id.weather_hour_cont_temp_6, R.id.weather_hour_cont_temp_7
        )
    }
}
