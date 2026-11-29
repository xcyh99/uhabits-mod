package org.isoron.uhabits.weather

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.style.RelativeSizeSpan
import android.text.style.SuperscriptSpan
import android.util.TypedValue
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

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val cached = WeatherRepository.load(context)
        ids.forEach { id ->
            manager.updateAppWidget(id, createWeatherViews(context, manager.getAppWidgetOptions(id), cached))
        }

        // Refresh once for this update batch. The repository returns cached data on network failure.
        WeatherRepository.fetch(context) { fresh ->
            if (fresh != null) {
                ids.forEach { id ->
                    manager.updateAppWidget(id, createWeatherViews(context, manager.getAppWidgetOptions(id), fresh))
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
        manager.updateAppWidget(
            appWidgetId,
            createWeatherViews(context, newOptions, WeatherRepository.load(context))
        )
    }

    private fun createWeatherViews(
        context: Context,
        options: Bundle,
        snapshot: WeatherSnapshot?
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_weather_line_test)

        val widgetPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val widgetWidthDp = getWidgetWidthDp(options)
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

        if (widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_HEADER_BORDER, false)) {
            views.setInt(R.id.weather_header, "setBackgroundResource", R.drawable.weather_widget_row_border)
        }
        if (widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_FORECAST_BORDER, false)) {
            views.setInt(R.id.weather_day_desc_row, "setBackgroundResource", R.drawable.weather_widget_row_border)
        }
        // The third border belongs to the complete chart row, not the inset plot
        // rectangle inside the bitmap. This makes its top and bottom align with
        // the forecast row and the widget's outer bottom edge respectively.
        if (widgetPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_SHOW_PLOT_BOUNDS, false)) {
            views.setInt(R.id.weather_line_test_area, "setBackgroundResource", R.drawable.weather_widget_row_border)
        }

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
        // The complete widget (except the city label, which has its own
        // PendingIntent below) opens the weather main/detail page.
        views.setOnClickPendingIntent(R.id.weather_widget_root, clickIntent)

        // Tapping only the city name opens the component settings.
        val openSettings = Intent(context, WeatherWidgetSettingsActivity::class.java)
        val settingsIntent = PendingIntent.getActivity(
            context,
            7002,
            openSettings,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.weather_city, settingsIntent)

        if (snapshot == null || snapshot.days.isEmpty()) {
            views.setTextViewText(R.id.weather_city, "天气")
            views.setTextViewText(R.id.weather_updated, "正在获取预报")
            views.setTextViewText(R.id.weather_current_desc, "…")
            views.setTextViewText(R.id.weather_current_temp, "--°")
            views.setTextViewText(R.id.weather_humidity_value, "--%")
            views.setTextViewText(R.id.weather_wind_value, "--")
            views.setTextViewText(R.id.weather_rain_value, "--%")
            setDailyTemperatures(views, List(7) { null }, widgetWidthDp)
            clearChartImage(context, views, widgetWidthDp, options)
            return views
        }

        views.setTextViewText(R.id.weather_city, snapshot.city)
        val updated = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(snapshot.fetchedAt))
        views.setTextViewText(R.id.weather_updated, "更新于 $updated")
        views.setTextViewText(R.id.weather_current_desc, WeatherRepository.weatherIcon(snapshot.currentCode))
        views.setTextViewText(R.id.weather_current_temp, "${snapshot.currentTemperature}°")
        views.setTextViewText(R.id.weather_humidity_value, "${snapshot.humidity}%")
        views.setTextViewText(R.id.weather_wind_value, "${snapshot.wind} km/h")
        views.setTextViewText(R.id.weather_rain_value, "${snapshot.days.first().rain}%")

        val days = snapshot.days.take(7)
        for (i in 0..6) {
            val day = days.getOrNull(i)
            if (day == null) {
                views.setTextViewText(dayIds[i], "--")
                views.setTextViewText(iconIds[i], "·")
            } else {
                val useWeekdayLabels = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(WeatherWidgetSettingsActivity.PREF_USE_WEEKDAY_LABELS, false)
                views.setTextViewText(dayIds[i], WeatherRepository.dayLabel(day.date, i, useWeekdayLabels = useWeekdayLabels))
                views.setTextViewText(iconIds[i], WeatherRepository.weatherIcon(day.code))
            }
        }

        // Use one shared layout decision for all seven forecast columns:
        // one line when every pair fits; otherwise two lines; if even one
        // two-line value is too wide, shrink all seven columns by the same amount.
        val temperaturePairs = (0..6).map { index ->
            days.getOrNull(index)?.let { it.high to it.low }
        }
        setDailyTemperatures(views, temperaturePairs, widgetWidthDp)

        // One bitmap contains both curves and uses one shared temperature range.
        if (days.size == 7) {
            val density = context.resources.displayMetrics.density
            val widthPx = (widgetWidthDp * density).roundToInt().coerceAtLeast(1)
            val heightPx = getChartHeightPx(options, density)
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
        } else {
            clearChartImage(context, views, widgetWidthDp, options)
        }
        return views
    }

    /**
     * All seven columns share the same line count and font size. The degree
     * sign is superscripted and reduced so it consumes less horizontal space.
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
        val columnWidthPx = ((widgetWidthDp - DAILY_ROW_HORIZONTAL_PADDING_DP) / 7f *
            density).coerceAtLeast(1f)
        val measurePaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = DAILY_TEMPERATURE_BASE_SP * scaledDensity
        }

        val widestPair = values.maxOf { (high, low) -> measurePaint.measureText("$high°/$low°") }
        val oneLine = widestPair <= columnWidthPx

        val textSizeSp = if (oneLine) {
            DAILY_TEMPERATURE_BASE_SP
        } else {
            // Two lines must occupy about the same visual height as one normal line.
            // Start smaller even when each number fits horizontally, then shrink
            // the shared size further only when a column is exceptionally narrow.
            val widestSingle = values.maxOf { (high, low) ->
                maxOf(measurePaint.measureText("$high°"), measurePaint.measureText("$low°"))
            }
            if (widestSingle <= columnWidthPx) {
                DAILY_TEMPERATURE_TWO_LINE_SP
            } else {
                (DAILY_TEMPERATURE_TWO_LINE_SP * columnWidthPx / widestSingle)
                    .coerceIn(DAILY_TEMPERATURE_MIN_SP, DAILY_TEMPERATURE_TWO_LINE_SP)
            }
        }

        for (index in 0..6) {
            val (high, low) = values[index]
            val text = SpannableStringBuilder()
            appendTemperature(text, high)
            if (oneLine) {
                text.append("/")
                appendTemperature(text, low)
            } else {
                text.append("\n")
                appendTemperature(text, low)
            }
            views.setTextViewText(tempIds[index], text)
            views.setTextViewTextSize(
                tempIds[index],
                TypedValue.COMPLEX_UNIT_SP,
                textSizeSp
            )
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

    private fun getChartHeightPx(options: Bundle, density: Float): Int {
        val widgetHeightDp = getWidgetHeightDp(options)
        // The header and seven-day forecast row use fixed heights. The chart
        // consumes all remaining vertical space, matching the weighted layout.
        val chartHeightDp = (widgetHeightDp - FIXED_CONTENT_HEIGHT_DP - CHART_VERTICAL_PADDING_DP)
            .coerceAtLeast(CHART_MIN_HEIGHT_DP)
        return (chartHeightDp * density).roundToInt().coerceAtLeast(1)
    }

    private fun clearChartImage(context: Context, views: RemoteViews, widgetWidthDp: Int, options: Bundle) {
        val density = context.resources.displayMetrics.density
        val widthPx = (widgetWidthDp * density).roundToInt().coerceAtLeast(1)
        val heightPx = getChartHeightPx(options, density)
        views.setImageViewBitmap(
            R.id.weather_temperature_chart,
            WeatherLineBitmapRenderer.empty(widthPx, heightPx)
        )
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
        private const val DEFAULT_WIDGET_HEIGHT_DP = 161
        private const val FIXED_CONTENT_HEIGHT_DP = 103
        private const val CHART_VERTICAL_PADDING_DP = 4
        private const val CHART_MIN_HEIGHT_DP = 54
        private const val DAILY_TEMPERATURE_BASE_SP = 9f
        private const val DAILY_TEMPERATURE_TWO_LINE_SP = 6.5f
        private const val DAILY_TEMPERATURE_MIN_SP = 5.5f
        private const val DAILY_ROW_HORIZONTAL_PADDING_DP = 10f
        private const val DEGREE_SIGN_SCALE = 0.62f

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
    }
}
