// 116.3 smart layer: dedicated fitting parameters, separate from legacy native transforms.
package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.app.AlarmManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import android.widget.RemoteViews
import androidx.preference.PreferenceManager
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.activities.settings.DesktopShortcutActivity
import org.isoron.uhabits.activities.settings.FeatureShortcutCatalog

/** Native mode remains host-managed; smart mode renders through the shared day-count template. */
class DigitalClockWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, manager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SMART_MINUTE_TICK) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, DigitalClockWidgetProvider::class.java))
            val smart = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt("digital_clock_layout_mode", 0) == 1
            if (ids.isNotEmpty() && smart) {
                updateAll(context, manager, ids)
            } else {
                cancelMinuteRefresh(context)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDisabled(context: Context) {
        cancelMinuteRefresh(context)
        super.onDisabled(context)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        updateWidget(context, manager, appWidgetId)
    }
    companion object {
        private const val ACTION_SMART_MINUTE_TICK = "org.isoron.uhabits.action.DIGITAL_CLOCK_SMART_MINUTE_TICK"
        private const val MINUTE_MS = 60_000L

        private fun minutePendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, DigitalClockWidgetProvider::class.java).setAction(ACTION_SMART_MINUTE_TICK)
            return PendingIntent.getBroadcast(
                context, 7317, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun cancelMinuteRefresh(context: Context) {
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarm.cancel(minutePendingIntent(context))
        }

        private fun updateMinuteRefresh(context: Context, enabled: Boolean) {
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pending = minutePendingIntent(context)
            if (!enabled) {
                alarm.cancel(pending)
                return
            }
            val nextMinute = (System.currentTimeMillis() / MINUTE_MS + 1L) * MINUTE_MS
            try {
                alarm.setExact(AlarmManager.RTC, nextMinute, pending)
            } catch (_: SecurityException) {
                alarm.set(AlarmManager.RTC, nextMinute, pending)
            }
        }

        private val containers = intArrayOf(
            R.id.digital_clock_shortcut1, R.id.digital_clock_shortcut2, R.id.digital_clock_shortcut3, R.id.digital_clock_shortcut4,
            R.id.digital_clock_shortcut5, R.id.digital_clock_shortcut6, R.id.digital_clock_shortcut7, R.id.digital_clock_shortcut8
        )
        private val icons = intArrayOf(
            R.id.digital_clock_shortcut1_icon, R.id.digital_clock_shortcut2_icon, R.id.digital_clock_shortcut3_icon, R.id.digital_clock_shortcut4_icon,
            R.id.digital_clock_shortcut5_icon, R.id.digital_clock_shortcut6_icon, R.id.digital_clock_shortcut7_icon, R.id.digital_clock_shortcut8_icon
        )
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val allIds = manager.getAppWidgetIds(ComponentName(context, DigitalClockWidgetProvider::class.java))
            val smart = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt("digital_clock_layout_mode", 0) == 1
            updateMinuteRefresh(context, smart && allIds.isNotEmpty())
            ids.forEach { updateWidget(context, manager, it) }
        }
        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val smartLayout = prefs.getInt("digital_clock_layout_mode", 0) == 1
            val timeFontKey = if (smartLayout) "digital_clock_smart_font_family" else "digital_clock_native_font_family"
            val timeLight = prefs.getString(timeFontKey, prefs.getString("digital_clock_font_family", "default")) == "roboto_light"
            val dateLight = prefs.getString("digital_clock_date_font_family", "default") == "roboto_light"
            val digitFontFamily = if (timeLight) "sans-serif-light" else "sans-serif"
            val layoutId = when {
                smartLayout && timeLight && dateLight -> R.layout.widget_digital_clock_smart_light_date_light
                smartLayout && timeLight -> R.layout.widget_digital_clock_smart_light_date_default
                smartLayout && dateLight -> R.layout.widget_digital_clock_smart_default_date_light
                smartLayout -> R.layout.widget_digital_clock_smart_default_date_default
                timeLight && dateLight -> R.layout.widget_digital_clock_native_light_date_light
                timeLight -> R.layout.widget_digital_clock_native_light_date_default
                dateLight -> R.layout.widget_digital_clock_native_default_date_light
                else -> R.layout.widget_digital_clock_native_default_date_default
            }
            val views = RemoteViews(context.packageName, layoutId)
            val rowBorderEnabled = prefs.getBoolean("digital_clock_row_border_enabled", true)
            // 116.3: the existing layout-mode preference now selects the two independent
            // rendering layers. 0 keeps the legacy native layout; 1 uses smart fitting.
            // Smart layer explicitly keeps each time field on one horizontal line.
            // Native rendering and its legacy transforms remain untouched.
            // Smart hour/minute rows are ImageViews containing bitmaps rendered by
            // DaysSinceLastCheckinView. Native rows remain TextClock and unchanged.
            val density = context.resources.displayMetrics.density
            val scaledDensity = context.resources.displayMetrics.scaledDensity
            val rowHeights = intArrayOf(
                prefs.getInt("digital_clock_hour_height", 48),
                prefs.getInt("digital_clock_minute_height", 48),
                prefs.getInt("digital_clock_date_height", 27),
                prefs.getInt("digital_clock_shortcut_height", 37)
            ).map { it.coerceAtLeast(0) }
            // Smart layer treats the saved font size as a ceiling and fits the
            // rendered size inside the actual row viewport. Saved preferences are untouched.
            fun fitSmartFontSize(requestedSp: Float, rowHeightDp: Int): Float {
                // Smart hour/minute rows deliberately expand beyond their nominal
                // row height. No vertical safety reserve: the weighted gaps give up
                // space first, allowing the digits to use more of the widget.
                val expandedHeightDp = rowHeightDp.coerceAtLeast(1) * 1.15f
                val maxSp = (expandedHeightDp * density / scaledDensity).coerceAtLeast(1f)
                return minOf(requestedSp, maxSp)
            }
            val hourSize = if (smartLayout) {
                val requested = prefs.getInt("digital_clock_hour_smart_size", 48).coerceIn(1, 300).toFloat()
                fitSmartFontSize(requested, rowHeights[0])
            } else prefs.getFloat("digital_clock_hour_size", 48f).coerceIn(1f, 300f)
            val minuteSize = if (smartLayout) {
                val requested = prefs.getInt("digital_clock_minute_smart_size", 48).coerceIn(1, 300).toFloat()
                fitSmartFontSize(requested, rowHeights[1])
            } else prefs.getFloat("digital_clock_minute_size", 48f).coerceIn(1f, 300f)
            val configuredDateSize = prefs.getFloat("digital_clock_date_size", 15f).coerceIn(1f, 300f)
            val dateSize = if (smartLayout) fitSmartFontSize(configuredDateSize, rowHeights[2]) else configuredDateSize
            if (!smartLayout) {
                views.setTextViewTextSize(R.id.digital_clock_time, android.util.TypedValue.COMPLEX_UNIT_SP, hourSize)
                views.setTextViewTextSize(R.id.digital_clock_minute, android.util.TypedValue.COMPLEX_UNIT_SP, minuteSize)
            }
            views.setTextViewTextSize(R.id.digital_clock_date, android.util.TypedValue.COMPLEX_UNIT_SP, dateSize)

            val widthDp = manager.getAppWidgetOptions(widgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110).coerceAtLeast(80)
            // Keep manual spacing/transforms intact; auto mode applies a safe spacing floor
            // and optionally adapts digit width to the actual widget width.
            val textRows = listOf(
                Triple(R.id.digital_clock_time, "hour", -0.04f),
                Triple(R.id.digital_clock_minute, "minute", -0.04f),
                Triple(R.id.digital_clock_date, "date", -0.04f)
            )
            textRows.forEachIndexed { index, (textId, rowKey, defaultSpacing) ->
                val savedSpacing = prefs.getFloat("digital_clock_${rowKey}_letter_spacing", defaultSpacing)
                    .coerceIn(-0.20f, 0.20f)
                val smartWeight = prefs.getInt("digital_clock_${rowKey}_smart_spacing_weight", 100).coerceIn(-20, 100)
                val letterSpacing = if (smartLayout && index < 2) {
                    val weightSpacing = ((smartWeight - 100) / 100f * 0.18f).coerceIn(-0.5f, 0f)
                    val characterSpacingEm = prefs.getInt("digital_clock_${rowKey}_smart_character_spacing", 0).coerceIn(-50, 50) / 100f
                    (weightSpacing + characterSpacingEm).coerceIn(-0.5f, 0.5f)
                } else savedSpacing
                val transformEnabled = prefs.getBoolean("digital_clock_${rowKey}_transform_enabled", false)
                val manualScale = if (transformEnabled) prefs.getFloat("digital_clock_${rowKey}_horizontal_scale", 0.90f).coerceIn(0.60f, 1.20f) else 1f
                val horizontalScale = when {
                    smartLayout -> 1f
                    else -> manualScale
                }
                if (!smartLayout || index == 2) {
                    views.setFloat(textId, "setLetterSpacing", letterSpacing)
                    // Native mode keeps its original manual transform behavior.
                    views.setFloat(textId, "setTextScaleX", horizontalScale)
                }
            }
            val hourColor = prefs.getInt("digital_clock_hour_color", prefs.getInt("digital_clock_time_color", Color.WHITE))
            val minuteColor = prefs.getInt("digital_clock_minute_color", prefs.getInt("digital_clock_time_color", Color.WHITE))
            if (!smartLayout) {
                views.setTextColor(R.id.digital_clock_time, hourColor)
                views.setTextColor(R.id.digital_clock_minute, minuteColor)
            }
            views.setTextColor(R.id.digital_clock_date, prefs.getInt("digital_clock_date_color", Color.LTGRAY))
            val dateFormat = prefs.getString("digital_clock_date_format", "M月d日  EEEE")
            views.setCharSequence(R.id.digital_clock_date, "setFormat12Hour", dateFormat)
            views.setCharSequence(R.id.digital_clock_date, "setFormat24Hour", dateFormat)
            val timeMode = prefs.getInt("digital_clock_time_mode", 0)
            if (!smartLayout) {
                when (timeMode) {
                    1 -> {
                        views.setCharSequence(R.id.digital_clock_time, "setFormat12Hour", "h")
                        views.setCharSequence(R.id.digital_clock_time, "setFormat24Hour", "h")
                    }
                    2 -> {
                        views.setCharSequence(R.id.digital_clock_time, "setFormat12Hour", "HH")
                        views.setCharSequence(R.id.digital_clock_time, "setFormat24Hour", "HH")
                    }
                    else -> {
                        views.setCharSequence(R.id.digital_clock_time, "setFormat12Hour", "h")
                        views.setCharSequence(R.id.digital_clock_time, "setFormat24Hour", "HH")
                    }
                }
            }
            if (smartLayout) {
                val now = Date()
                val hourPattern = when (timeMode) {
                    1 -> "h"
                    2 -> "HH"
                    else -> if (DateFormat.is24HourFormat(context)) "HH" else "h"
                }
                val hourText = SimpleDateFormat(hourPattern, Locale.getDefault()).format(now).padStart(2, ' ')
                val minuteText = SimpleDateFormat("mm", Locale.getDefault()).format(now)
                val rowKeys = arrayOf("hour", "minute")
                val texts = arrayOf(hourText, minuteText)
                val colors = intArrayOf(hourColor, minuteColor)
                val sizes = floatArrayOf(hourSize, minuteSize)
                val heightsForDigits = intArrayOf(rowHeights[0], rowHeights[1])
                val idsForDigits = intArrayOf(R.id.digital_clock_time, R.id.digital_clock_minute)
                rowKeys.indices.forEach { index ->
                    val rowKey = rowKeys[index]
                    val smartWeight = prefs.getInt("digital_clock_${rowKey}_smart_spacing_weight", 100).coerceIn(-20, 100)
                    val weightSpacing = ((smartWeight - 100) / 100f * 0.18f).coerceIn(-0.5f, 0f)
                    val characterSpacing = prefs.getInt("digital_clock_${rowKey}_smart_character_spacing", 0).coerceIn(-50, 50) / 100f
                    val letterSpacing = (weightSpacing + characterSpacing).coerceIn(-0.5f, 0.5f)
                    val widthScale = prefs.getInt("digital_clock_${rowKey}_smart_width_scale", 100).coerceIn(50, 500) / 100f
                    val expandedHeightDp = heightsForDigits[index].coerceAtLeast(1) * 1.15f
                    val verticalPaddingPercent = prefs.getInt("digital_clock_${rowKey}_smart_vertical_padding", 0).coerceIn(-30, 30)
                    val totalHeightPx = (expandedHeightDp * density).roundToInt().coerceAtLeast(1)
                    val verticalPaddingPx = (heightsForDigits[index] * density * verticalPaddingPercent / 100f).roundToInt()
                    val bitmapHeight = (totalHeightPx - 2 * verticalPaddingPx).coerceAtLeast(1)
                    // Reuse the exact DaysSinceLastCheckinView renderer used by
                    // unmarked / positive / negative day widgets. Only RemoteViews
                    // transport is rasterized, through BaseWidget's shared bitmap path.
                    val digitView = DaysSinceLastCheckinView(context).apply {
                        habitName = ""
                        footerText = ""
                        activeColor = colors[index]
                        footerColor = Color.TRANSPARENT
                        cardBackgroundColor = Color.TRANSPARENT
                        backgroundAlpha = 0
                        defaultFootprintWidth = widthDp.toFloat()
                        defaultFootprintHeight = bitmapHeight / density
                        numberTextOverride = texts[index]
                        upperSpacingRatioOverride = 0f
                        lowerSpacingRatioOverride = 0f
                        numberSizeLimitOverride = sizes[index] * scaledDensity
                        numberTypefaceOverride = android.graphics.Typeface.create(digitFontFamily, android.graphics.Typeface.NORMAL)
                        digitSpacingWeightOverride = 0f
                        digitWidthScaleOverride = widthScale
                        horizontalPaddingOverride = 0f
                        letterSpacingOverride = letterSpacing
                        numberOutlineEnabledOverride = false
                        numberOutlineWidthOverride = 0f
                        stableDigitHeightOverride = true
                        stableDynamicLayoutOverride = true
                    }
                    val bitmapWidth = (widthDp * density).roundToInt().coerceAtLeast(1)
                    digitView.measure(
                        android.view.View.MeasureSpec.makeMeasureSpec(bitmapWidth, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(bitmapHeight, android.view.View.MeasureSpec.EXACTLY)
                    )
                    digitView.layout(0, 0, bitmapWidth, bitmapHeight)
                    digitView.refresh()
                    views.setImageViewBitmap(idsForDigits[index], renderWidgetViewToBitmap(digitView))
                    views.setViewPadding(idsForDigits[index], 0, verticalPaddingPx, 0, verticalPaddingPx)
                }
            }
            val bg = prefs.getInt("digital_clock_bg_color", Color.rgb(35, 45, 60))
            val alpha = prefs.getInt("digital_clock_bg_alpha", 90).coerceIn(0, 100) * 255 / 100
            views.setInt(R.id.digital_clock_widget_root, "setBackgroundColor", Color.argb(alpha, Color.red(bg), Color.green(bg), Color.blue(bg)))
            val shortcutCount = prefs.getInt("digital_clock_shortcut_count", 4).coerceIn(0, 8)
            val rowIds = intArrayOf(
                R.id.digital_clock_time,
                R.id.digital_clock_minute,
                R.id.digital_clock_date,
                R.id.digital_clock_shortcut_row
            )
            val rowBorderKeys = arrayOf(
                "digital_clock_hour_border_enabled",
                "digital_clock_minute_border_enabled",
                "digital_clock_date_border_enabled",
                "digital_clock_shortcut_border_enabled"
            )
            rowIds.forEachIndexed { index, viewId ->
                val enabled = prefs.getBoolean(rowBorderKeys[index], rowBorderEnabled)
                views.setInt(viewId, "setBackgroundResource", if (enabled) R.drawable.digital_clock_row_border else android.R.color.transparent)
            }
            val offsets = intArrayOf(
                smartLayout.let { if (it) 0 else prefs.getInt("digital_clock_hour_offset_y", 0) },
                smartLayout.let { if (it) 0 else prefs.getInt("digital_clock_minute_offset_y", 0) },
                prefs.getInt("digital_clock_date_offset_y", 0),
                prefs.getInt("digital_clock_shortcut_offset_y", 0)
            )
            val heights = rowHeights
            val naturalHeightsDp = floatArrayOf(
                hourSize * scaledDensity / density * 1.05f,
                minuteSize * scaledDensity / density * 1.05f,
                dateSize * scaledDensity / density * 1.05f,
                37f
            )
            rowIds.forEachIndexed { index, viewId ->
                val rowHeight = heights[index]
                val offsetPx = (offsets[index].coerceIn(-40, 40) * density).roundToInt()
                // RemoteViews on older Android/HarmonyOS builds cannot reliably apply
                // View.setTranslationY. Asymmetric padding moves the row content while
                // keeping the widget update within the supported RemoteViews API.
                // B1: signed, equal-and-opposite padding moves the three text rows
                // while preserving the total padding budget. Keep shortcut row behavior.
                val offsetTopPadding = if (index < 3) offsetPx else (offsetPx * 2).coerceAtLeast(0)
                val offsetBottomPadding = if (index < 3) -offsetPx else (-offsetPx * 2).coerceAtLeast(0)
                views.setViewVisibility(viewId, if (rowHeight == 0 || (index == 3 && shortcutCount == 0)) android.view.View.GONE else android.view.View.VISIBLE)
                if (index < 3) {
                    // Keep the configured font size and clamp the TextClock viewport.
                    val rowHeightPx = (rowHeight * density).toInt()
                    if (!smartLayout || index >= 2) {
                        if (android.os.Build.VERSION.SDK_INT >= 31) {
                            views.setViewLayoutHeight(viewId, rowHeight.toFloat(), android.util.TypedValue.COMPLEX_UNIT_DIP)
                        } else {
                            views.setInt(viewId, "setHeight", rowHeightPx)
                        }
                    }
                    // Smart hour/minute: expand the actual row height by 15%.
                    // This consumes the flexible inter-row gaps instead of reserving
                    // blank space inside the digits. No horizontal/vertical safety inset.
                    val smartExpansionDp = if (smartLayout && index < 2) rowHeight * 0.15f else 0f
                    val smartRowHeight = rowHeight + smartExpansionDp
                    if (smartLayout && index < 2 && android.os.Build.VERSION.SDK_INT >= 31) {
                        views.setViewLayoutHeight(viewId, smartRowHeight, android.util.TypedValue.COMPLEX_UNIT_DIP)
                    }
                    // Smart hour/minute vertical padding is independently adjustable.
                    // Positive values add inner spacing; negative values reclaim it.
                    val smartVerticalPaddingPercent = if (smartLayout && index < 2) {
                        val rowKey = if (index == 0) "hour" else "minute"
                        prefs.getInt("digital_clock_${rowKey}_smart_vertical_padding", 0).coerceIn(-30, 30)
                    } else 0
                    val smartVerticalPaddingPx = (rowHeight * density * smartVerticalPaddingPercent / 100f).roundToInt()
                    if (!smartLayout || index >= 2) {
                        views.setViewPadding(
                            viewId, 0,
                            offsetTopPadding + smartVerticalPaddingPx,
                            0,
                            offsetBottomPadding + smartVerticalPaddingPx
                        )
                    }
                } else if (android.os.Build.VERSION.SDK_INT >= 31) {
                    views.setViewLayoutHeight(viewId, rowHeight.toFloat(), android.util.TypedValue.COMPLEX_UNIT_DIP)
                    val extraPaddingPx = (((rowHeight - naturalHeightsDp[index]).coerceAtLeast(0f) / 2f) * density).toInt()
                    views.setViewPadding(viewId, 0, extraPaddingPx + offsetTopPadding, 0, extraPaddingPx + offsetBottomPadding)
                } else {
                    val extraPaddingPx = (((rowHeight - naturalHeightsDp[index]).coerceAtLeast(0f) / 2f) * density).toInt()
                    views.setViewPadding(viewId, 0, extraPaddingPx + offsetTopPadding, 0, extraPaddingPx + offsetBottomPadding)
                }
            }
            val configuredCount = shortcutCount
            val savedOrder = prefs.getString("digital_clock_shortcut_order", null)
                ?.split(",")?.mapNotNull { it.toIntOrNull() }
                ?.let { saved ->
                    val valid = saved.filter { it in 1..8 }.distinct()
                    if (valid.size == 8) valid + (1..8).filterNot { it in valid } else (1..8).toList()
                } ?: (1..8).toList()
            val visibleSlots = savedOrder.filter { slot ->
                prefs.getBoolean("digital_clock_shortcut_enabled_$slot", slot <= 4)
            }.take(configuredCount)
            val count = visibleSlots.size
            views.setViewVisibility(R.id.digital_clock_shortcut_row, if (count == 0) android.view.View.GONE else android.view.View.VISIBLE)
            if (android.os.Build.VERSION.SDK_INT >= 31 && count > 0) {
                val options = manager.getAppWidgetOptions(widgetId)
                val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110).coerceAtLeast(80)
                val rowHeight = rowHeights[3].coerceAtLeast(16)
                val iconDp = minOf((widthDp / count - 4).coerceAtLeast(12), (rowHeight - 2).coerceAtLeast(12)).coerceIn(12, 64)
                icons.forEach { iconId ->
                    views.setViewLayoutWidth(iconId, iconDp.toFloat(), android.util.TypedValue.COMPLEX_UNIT_DIP)
                    views.setViewLayoutHeight(iconId, iconDp.toFloat(), android.util.TypedValue.COMPLEX_UNIT_DIP)
                }
            }
            containers.forEach { views.setViewVisibility(it, android.view.View.GONE) }
            visibleSlots.forEachIndexed { position, slot ->
                val container = containers[position]
                val icon = icons[position]
                views.setViewVisibility(container, android.view.View.VISIBLE)
                val gravity = when (position) {
                    0 -> android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
                    count - 1 -> android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
                    else -> android.view.Gravity.CENTER
                }
                views.setInt(container, "setGravity", gravity)
                val target = prefs.getString("digital_clock_target_shortcut$slot", null)
                val resolved = resolveShortcut(context, target, slot)
                val customIcon = loadCustomShortcutIcon(context, prefs, slot)
                (customIcon ?: resolved.second)?.let { views.setImageViewBitmap(icon, it) }
                views.setOnClickPendingIntent(container, createTargetPendingIntent(context, widgetId, slot + 1, target))
            }
            // Keep the former shared time target as a fallback for existing installations.
            val legacyTimeTarget = prefs.getString("digital_clock_target_time", null)
            val hourTarget = prefs.getString("digital_clock_target_hour", legacyTimeTarget)
            val minuteTarget = prefs.getString("digital_clock_target_minute", legacyTimeTarget)
            if (hourTarget != "none") {
                views.setOnClickPendingIntent(R.id.digital_clock_time, createTargetPendingIntent(context, widgetId, 0, hourTarget))
            }
            if (minuteTarget != "none") {
                views.setOnClickPendingIntent(R.id.digital_clock_minute, createTargetPendingIntent(context, widgetId, 1, minuteTarget))
            }
            val dateTarget = prefs.getString("digital_clock_target_date", null)
            if (dateTarget != "none") views.setOnClickPendingIntent(R.id.digital_clock_date, createTargetPendingIntent(context, widgetId, 2, dateTarget))
            manager.updateAppWidget(widgetId, views)
        }
        private fun loadCustomShortcutIcon(context: Context, prefs: android.content.SharedPreferences, slot: Int): Bitmap? {
            val uriText = prefs.getString("digital_clock_shortcut_icon_uri_$slot", null) ?: return null
            val source = runCatching {
                context.contentResolver.openInputStream(android.net.Uri.parse(uriText))?.use { android.graphics.BitmapFactory.decodeStream(it) }
            }.getOrNull() ?: return null
            val size = 96
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            val src = android.graphics.Rect(0, 0, source.width, source.height)
            val mode = prefs.getInt("digital_clock_shortcut_icon_mode_$slot", 0).coerceIn(0, 2)
            val dst = when (mode) {
                0 -> {
                    val scale = minOf(size.toFloat() / source.width, size.toFloat() / source.height)
                    val width = (source.width * scale).toInt().coerceAtLeast(1)
                    val height = (source.height * scale).toInt().coerceAtLeast(1)
                    android.graphics.Rect((size - width) / 2, (size - height) / 2, (size + width) / 2, (size + height) / 2)
                }
                1 -> android.graphics.Rect(0, 0, size, size)
                else -> {
                    val side = minOf(source.width, source.height)
                    val left = (source.width - side) / 2
                    val top = (source.height - side) / 2
                    src.set(left, top, left + side, top + side)
                    android.graphics.Rect(0, 0, size, size)
                }
            }
            canvas.drawBitmap(source, src, dst, paint)
            return output
        }

        private fun resolveShortcut(context: Context, value: String?, index: Int): Pair<String, Bitmap?> {
            if (value.isNullOrBlank() || value == "none") return "快捷$index" to null
            if (value.startsWith("app:")) {
                val component = ComponentName.unflattenFromString(value.removePrefix("app:"))
                if (component != null) {
                    val resolved = runCatching {
                        val info = context.packageManager.getActivityInfo(component, 0)
                        info.loadLabel(context.packageManager).toString() to drawableBitmap(info.loadIcon(context.packageManager))
                    }.getOrNull()
                    if (resolved != null) return resolved
                }
            }
            if (value == "system:settings") return "系统设置" to drawableBitmap(context.getDrawable(android.R.drawable.ic_menu_manage)!!)
            if (value.startsWith("feature:")) {
                val key = value.removePrefix("feature:")
                val entry = FeatureShortcutCatalog.getCachedEntry(context, key)
                val icon = entry?.icon?.let(::drawableBitmap)
                    ?: drawableBitmap(context.getDrawable(android.R.drawable.ic_menu_view)!!)
                return (entry?.name ?: "功能") to icon
            }
            return "快捷$index" to null
        }
        private fun drawableBitmap(drawable: Drawable): Bitmap {
            val w = drawable.intrinsicWidth.coerceAtLeast(1).coerceAtMost(96)
            val h = drawable.intrinsicHeight.coerceAtLeast(1).coerceAtMost(96)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            return bitmap
        }
        private fun createTargetPendingIntent(context: Context, widgetId: Int, slot: Int, value: String?): PendingIntent {
            val intent = when {
                value == null || value == "none" -> Intent(context, ListHabitsActivity::class.java)
                value.startsWith("app:") -> {
                    val component = ComponentName.unflattenFromString(value.removePrefix("app:"))
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(component)
                }
                value == "system:settings" -> Intent(android.provider.Settings.ACTION_SETTINGS)
                value.startsWith("feature:") -> {
                    val key = value.removePrefix("feature:")
                    FeatureShortcutCatalog.createIntent(context, key) ?: when (key) {
                        // These destinations have their own Activity. Open them directly,
                        // without starting ListHabitsActivity as a forwarding trampoline.
                        "desktopWidgetSettings" -> Intent(context, org.isoron.uhabits.activities.settings.DesktopWidgetSettingsActivity::class.java)
                        "timeRecords" -> Intent(context, org.isoron.uhabits.activities.timerecords.TimeRecordsActivity::class.java)
                        "puzzleGames" -> Intent(context, org.isoron.uhabits.activities.games.PuzzleGamesActivity::class.java)
                        "__feature_center" -> Intent(context, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                            .putExtra("open_feature_center", true)
                        "__settings" -> Intent(context, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                        // SettingsFragment still handles the selected preference's existing
                        // click action, but the main habit-list Activity is no longer launched.
                        else -> Intent(context, org.isoron.uhabits.activities.settings.SettingsActivity::class.java)
                            .putExtra("open_preference_key", key)
                    }
                }
                else -> Intent(context, ListHabitsActivity::class.java)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            return PendingIntent.getActivity(context, widgetId * 100 + slot, intent, flags)
        }
    }
}
