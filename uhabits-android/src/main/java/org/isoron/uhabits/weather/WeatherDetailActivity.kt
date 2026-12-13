package org.isoron.uhabits.weather

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.util.TypedValue
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.TextViewCompat
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources

class WeatherDetailActivity : AppCompatActivity() {
    private var snapshot: WeatherSnapshot? = null
    private var selectedDate: String? = null
    private var selectedCity: WeatherCity? = null
    private var usingCurrentLocation = false
    private var staleRunnable: Runnable? = null
    private var isRefreshing = false
    private var refreshStartedAt = 0L
    private var refreshGeneration = 0
    private var bulkRefreshActive = false
    private var bulkRefreshTotal = 0
    private var bulkRefreshCompleted = 0
    private var bulkRefreshSuccess = 0
    private var bulkRefreshFailed = 0
    private val refreshHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var content: LinearLayout
    private var weatherScrollView: ScrollView? = null
    private var hourlyScrollView: HorizontalScrollView? = null
    private var pendingHourlyScrollX: Int? = null
    private var forecastDaysScrollView: HorizontalScrollView? = null
    private var pendingForecastScrollX: Int? = null
    private val staleStatusViews = mutableListOf<TextView>()
    private var activeSpiralClock: SpiralWeatherClockView? = null
    private var addressSectionAnchor: View? = null
    private var forecastSectionAnchor: View? = null
    private var hourlySectionAnchor: View? = null
    private var relativeTimeView: TextView? = null
    private var timeTickReceiver: android.content.BroadcastReceiver? = null
    private var initialSectionPending = true
    private var shortcutLaunchSuppressAutoLocate = false
    private var sectionScrollGeneration = 0
    private var darkTheme = false
    private var combinedLayout = false
    private var pendingSectionTopScroll: String? = null
    private var mergeEntrySection: String? = null
    private var renderedCrossDayMidnight: Boolean? = null
    private var renderedMergedInfoCard: Boolean? = null
    private var renderedWeatherIconLibrary: String? = null
    private var mergedHourTimeView: TextView? = null
    private var mergedHourWeatherView: TextView? = null
    private var mergedHourTemperatureView: TextView? = null
    private var observedWeatherDate: String? = null
    private var midnightCheckRunnable: Runnable? = null
    private var preservedForecastDates: List<String>? = null
    private var selectedHourlyDate: String? = null
    private var selectedHourlyTime: String? = null
    private var hasResumedOnce = false
    private var stoppedSinceResume = false
    private var lastCurrentTimeLocateMode: Int? = null
    private var pendingCurrentTimeLocate = false
    private val primaryText: Int get() = if (darkTheme) Color.rgb(240, 242, 246) else Color.rgb(35, 43, 54)
    private val secondaryText: Int get() = if (darkTheme) Color.rgb(184, 191, 202) else Color.DKGRAY
    private val cardColor: Int get() = if (darkTheme) Color.rgb(38, 42, 50) else Color.WHITE
    private val cardStroke: Int get() = if (darkTheme) Color.rgb(66, 72, 83) else Color.rgb(230, 233, 238)
    private val selectedCardColor: Int get() = if (darkTheme) Color.rgb(39, 57, 78) else Color.rgb(231, 241, 255)
    private val highTemperatureColor: Int get() = if (darkTheme) Color.rgb(255, 177, 112) else Color.rgb(215, 112, 42)
    private val lowTemperatureColor: Int get() = if (darkTheme) Color.rgb(128, 184, 255) else Color.rgb(56, 126, 205)
    private val density by lazy { resources.displayMetrics.density }
    private fun dp(value: Int) = (value * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        val pageBackground = StyledResources(this).getColor(R.attr.contrast0)
        darkTheme = androidx.core.graphics.ColorUtils.calculateLuminance(pageBackground) < 0.5
        title = "天气"
        selectedDate = if (intent.getBooleanExtra(EXTRA_FROM_WIDGET, false)) null
            else intent.getStringExtra(EXTRA_DATE)
        shortcutLaunchSuppressAutoLocate = intent.getBooleanExtra(EXTRA_FROM_DESKTOP_SHORTCUT, false)
        val pagePrefs = PreferenceManager.getDefaultSharedPreferences(this)
        renderedWeatherIconLibrary = WeatherIconRenderer.selectedLibrary(this)
        combinedLayout = pagePrefs.getString(
            WeatherPageSettingsActivity.PREF_DEFAULT_OPEN_SECTION,
            WeatherPageSettingsActivity.SECTION_ADDRESS
        ) == WeatherPageSettingsActivity.SECTION_COMBINED
        observedWeatherDate = WeatherRepository.todayDate()
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), 0)
            setBackgroundColor(pageBackground)
        }
        weatherScrollView = ScrollView(this).apply { isFillViewport = true; addView(content) }
        setContentView(weatherScrollView)
        openInitialCity()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shortcutLaunchSuppressAutoLocate = intent.getBooleanExtra(EXTRA_FROM_DESKTOP_SHORTCUT, false)
        selectedDate = null
        selectedHourlyDate = null
        selectedHourlyTime = null
        hourlyScrollView = null
        preservedForecastDates = null
        // A fresh shortcut launch must use the saved default section, not a stale
        // current-time/manual navigation request left by the previous page session.
        sectionScrollGeneration += 1
        // Reset the previous session's vertical position immediately. The new
        // default-section request below will position the selected divider later.
        weatherScrollView?.scrollTo(0, 0)
        pendingSectionTopScroll = null
        pendingCurrentTimeLocate = false
        combinedLayout = PreferenceManager.getDefaultSharedPreferences(this).getString(
            WeatherPageSettingsActivity.PREF_DEFAULT_OPEN_SECTION,
            WeatherPageSettingsActivity.SECTION_ADDRESS
        ) == WeatherPageSettingsActivity.SECTION_COMBINED
        observedWeatherDate = WeatherRepository.todayDate()
        initialSectionPending = true
        openInitialCity()
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(this)
            val crossDayMidnightEnabled = prefs.getBoolean(
                WeatherPageSettingsActivity.PREF_SHOW_CROSS_DAY_MIDNIGHT, false
            )
            val crossDaySettingChanged = renderedCrossDayMidnight != crossDayMidnightEnabled
            val mergedInfoCardEnabled = prefs.getBoolean(
                WeatherPageSettingsActivity.PREF_SHOW_MERGED_INFO_CARD, true
            )
            val mergedInfoCardSettingChanged = renderedMergedInfoCard != mergedInfoCardEnabled
            val iconLibrary = WeatherIconRenderer.selectedLibrary(this)
            val iconLibraryChanged = renderedWeatherIconLibrary?.let { it != iconLibrary } ?: false
            val latest = selectedCity?.let { city -> WeatherRepository.loadForCity(this, city) }
            val newerWeatherData = latest != null &&
                (snapshot == null || latest.fetchedAt > snapshot!!.fetchedAt)
            if (newerWeatherData) snapshot = latest
            val locateMode = prefs.getInt(
                WeatherPageSettingsActivity.PREF_CURRENT_TIME_AUTO_LOCATE, 0
            ).coerceIn(0, 2)
            val shouldLocateNow = !shortcutLaunchSuppressAutoLocate &&
                ((!hasResumedOnce && locateMode >= 1) ||
                    (hasResumedOnce && stoppedSinceResume && locateMode >= 2))
            val locateModeChanged = lastCurrentTimeLocateMode?.let { it != locateMode } ?: false
            if (shouldLocateNow) {
                locateCurrentWeatherTime()
            } else if (locateModeChanged && locateMode == 0) {
                // Turning automatic positioning off must restore the last manual hour,
                // not leave the page at the hour selected by the previous auto-locate.
                selectedHourlyDate = null
                selectedHourlyTime = null
                pendingHourlyScrollX = null
                hourlyScrollView = null
                restoreRememberedHourlyTime()
                render()
            } else if (crossDaySettingChanged || mergedInfoCardSettingChanged || newerWeatherData || iconLibraryChanged) {
                // A display preference change rebuilds from the already-loaded snapshot;
                // it must never require a network refresh to take effect.
                render()
            }
            renderedWeatherIconLibrary = iconLibrary
            lastCurrentTimeLocateMode = locateMode
            shortcutLaunchSuppressAutoLocate = false
            hasResumedOnce = true
            stoppedSinceResume = false
        }
        staleRunnable?.let {
            refreshHandler.removeCallbacks(it)
            val nextMinute = (60000L - System.currentTimeMillis() % 60000L).coerceAtLeast(1L)
            refreshHandler.postDelayed(it, nextMinute)
        }
        checkDateRollover()
        registerTimeTickReceiver()
    }

    override fun onStop() {
        if (hasResumedOnce) stoppedSinceResume = true
        super.onStop()
    }

    private fun locateCurrentWeatherTime() {
        // Current-time navigation must leave any previously preserved historical
        // forecast window; otherwise render() can replace today's date with the
        // first date in that stale window before building the hourly timeline.
        preservedForecastDates = null
        val zone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
        val clock = java.util.Calendar.getInstance(zone)
        // Round to the nearest whole hour: 16:45 selects 17:00, not 16:00.
        if (clock.get(java.util.Calendar.MINUTE) >= 30) {
            clock.add(java.util.Calendar.HOUR_OF_DAY, 1)
        }
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = zone
        }
        val today = dateFormat.format(clock.time)
        val hour = clock.get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
        pendingCurrentTimeLocate = selectedCity == null
        selectedDate = today
        selectedHourlyDate = today
        selectedHourlyTime = "${today}T${hour}:00"
        pendingHourlyScrollX = null
        hourlyScrollView = null
        pendingSectionTopScroll = WeatherPageSettingsActivity.SECTION_HOURLY
        initialSectionPending = false
        render()
    }

    override fun onPause() {
        unregisterTimeTickReceiver()
        staleRunnable?.let { refreshHandler.removeCallbacks(it) }
        midnightCheckRunnable?.let { refreshHandler.removeCallbacks(it) }
        super.onPause()
    }

    private fun registerTimeTickReceiver() {
        if (timeTickReceiver != null) return
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                // Time broadcasts update the lightweight clock and detect a local
                // weather-date rollover without rebuilding the page every minute.
                checkDateRollover()
                activeSpiralClock?.invalidate()
            }
        }
        timeTickReceiver = receiver
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        activeSpiralClock?.invalidate()
        scheduleNextMidnightCheck()
    }

    private fun scheduleNextMidnightCheck() {
        midnightCheckRunnable?.let { refreshHandler.removeCallbacks(it) }
        val weatherTimeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
        val now = java.util.Calendar.getInstance(weatherTimeZone)
        val nextMidnight = (now.clone() as java.util.Calendar).apply {
            add(java.util.Calendar.DAY_OF_YEAR, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val delay = (nextMidnight.timeInMillis - now.timeInMillis).coerceAtLeast(1000L)
        midnightCheckRunnable = Runnable {
            checkDateRollover()
            if (timeTickReceiver != null) scheduleNextMidnightCheck()
        }
        refreshHandler.postDelayed(midnightCheckRunnable!!, delay)
    }

    private fun checkDateRollover() {
        val today = WeatherRepository.todayDate()
        val previous = observedWeatherDate ?: today
        if (today == previous) return
        observedWeatherDate = today

        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val autoSwitch = prefs.getBoolean(
            WeatherPageSettingsActivity.PREF_MIDNIGHT_AUTO_SWITCH, false
        )
        // Only follow midnight when the user was still viewing the previous
        // current day. A manually selected historical/future date is respected.
        if (!autoSwitch || selectedDate != previous) {
            preserveForecastWindow(previous)
            render()
            return
        }

        preserveForecastWindow(previous)
        val city = selectedCity
        if (city == null) {
            render()
            return
        }
        val previousSelection = selectedDate
        WeatherRepository.refreshForCity(this, city) { fresh ->
            runOnUiThread {
                if (isFinishing || selectedCity != city ||
                    observedWeatherDate != today || selectedDate != previousSelection
                ) return@runOnUiThread
                // refreshForCity reports null on network failure; unlike the cache-first
                // fetch path, it cannot mistake yesterday's saved response for new data.
                if (fresh != null && fresh.days.any { it.date == today }) {
                    snapshot = fresh
                    selectedDate = today
                    preservedForecastDates = null
                    selectedHourlyDate = null
                    selectedHourlyTime = null
                    hourlyScrollView = null
                    render()
                } else {
                    selectedDate = previousSelection
                    render()
                    Toast.makeText(
                        this, "新一天天气数据暂不可用，已保留原有显示",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun preserveForecastWindow(anchorDate: String) {
        if (preservedForecastDates != null) return
        val data = snapshot ?: return
        val anchorIndex = data.days.indexOfFirst { it.date == anchorDate }
        if (anchorIndex < 0) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val readHistory = prefs.getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
        val historyStartDays = prefs.getInt(WeatherWidgetSettingsActivity.PREF_HISTORY_START_DAYS, 1)
        val offset = if (readHistory) historyStartDays.coerceIn(1, 7) else 0
        val start = (anchorIndex - offset).coerceAtLeast(0)
        preservedForecastDates = data.days.drop(start).take(16).map { it.date }
    }

    private fun unregisterTimeTickReceiver() {
        timeTickReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        timeTickReceiver = null
        midnightCheckRunnable?.let { refreshHandler.removeCallbacks(it) }
        midnightCheckRunnable = null
    }

    private fun scheduleSectionDividerScroll(target: View, onPositioned: () -> Unit) {
        val scroll = weatherScrollView ?: return
        val generation = ++sectionScrollGeneration
        scroll.post {
            if (generation != sectionScrollGeneration) return@post
            val observer = scroll.viewTreeObserver
            val listener = object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (observer.isAlive) observer.removeOnPreDrawListener(this)
                    if (generation != sectionScrollGeneration || target.parent !== content) return true
                    // Align the divider against the ScrollView's actual visible top,
                    // rather than assuming child.top and scrollY share the same origin.
                    val targetLocation = IntArray(2)
                    val scrollLocation = IntArray(2)
                    target.getLocationOnScreen(targetLocation)
                    scroll.getLocationOnScreen(scrollLocation)
                    val viewportTop = scrollLocation[1] + scroll.paddingTop
                    val delta = targetLocation[1] - viewportTop
                    if (delta != 0) scroll.scrollBy(0, delta)
                    target.getLocationOnScreen(targetLocation)
                    // ScrollView may clamp at its natural end. Do not add artificial
                    // bottom space; retain the request until a later render can retry.
                    if (kotlin.math.abs(targetLocation[1] - viewportTop) <= dp(1)) {
                        onPositioned()
                    }
                    return true
                }
            }
            observer.addOnPreDrawListener(listener)
            scroll.invalidate()
        }
    }

    private fun restorePagePositionAfterRender(previousScrollY: Int) {
        val scroll = weatherScrollView ?: return
        val pendingSection = pendingSectionTopScroll
        // The forecast divider exists even while weather data is loading. Only the
        // hourly divider may be absent until its data-backed section is rendered.

        if (pendingSection != null) {
            val target = when (pendingSection) {
                WeatherPageSettingsActivity.SECTION_HOURLY ->
                    hourlySectionAnchor ?: if (combinedLayout) forecastSectionAnchor else null
                WeatherPageSettingsActivity.SECTION_FORECAST -> forecastSectionAnchor
                else -> forecastSectionAnchor
            }
            if (target != null) {
                // Keep the request pending until the newest rendered divider is positioned.
                scheduleSectionDividerScroll(target) {
                    if (pendingSectionTopScroll == pendingSection) pendingSectionTopScroll = null
                }
            }
        } else if (initialSectionPending) {
            val section = PreferenceManager.getDefaultSharedPreferences(this).getString(
                WeatherPageSettingsActivity.PREF_DEFAULT_OPEN_SECTION,
                WeatherPageSettingsActivity.SECTION_ADDRESS
            )
            // Address is the first section, but a reused Activity may still carry
            // the previous session's scrollY. Explicitly restore the page top.
            if (section == WeatherPageSettingsActivity.SECTION_ADDRESS) {
                val generation = ++sectionScrollGeneration
                scroll.post {
                    if (generation != sectionScrollGeneration || !initialSectionPending) return@post
                    scroll.scrollTo(0, 0)
                    if (scroll.scrollY == 0) initialSectionPending = false
                }
                return
            }
            val target = when (section) {
                WeatherPageSettingsActivity.SECTION_FORECAST -> forecastSectionAnchor
                WeatherPageSettingsActivity.SECTION_HOURLY -> hourlySectionAnchor
                WeatherPageSettingsActivity.SECTION_COMBINED -> forecastSectionAnchor
                else -> null
            }
            if (target != null) {
                // Keep the request pending across intermediate refresh renders. A newer render
                // supersedes the older scroll task instead of restoring scrollY=0 over it.
                scheduleSectionDividerScroll(target) {
                    initialSectionPending = false
                }
            }
        } else {
            // Rebuilds preserve the user's page position only when no section request is pending.
            scroll.post { scroll.scrollTo(0, previousScrollY) }
        }
    }
    private fun openInitialCity() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val auto = prefs.getString(
            WeatherWidgetSettingsActivity.PREF_LOCATION_MODE,
            WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
        ) == WeatherWidgetSettingsActivity.LOCATION_MODE_AUTO
        if (auto) {
            fetchCurrentLocation()
        } else {
            val city = WeatherCityStore.cities(this).firstOrNull {
                it.name == WeatherCityStore.selectedName(this)
            } ?: WeatherCityStore.manualDefault(this)
            chooseCity(city)
        }
    }

    private fun nextWeatherDate(date: String): String? = runCatching {
        val zone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = zone
            isLenient = false
        }
        val parsed = format.parse(date) ?: return@runCatching null
        format.format(java.util.Calendar.getInstance(zone).apply {
            time = parsed
            add(java.util.Calendar.DAY_OF_YEAR, 1)
        }.time)
    }.getOrNull()

    private fun label(text: CharSequence, size: Float = 14f, bold: Boolean = false, color: Int = primaryText): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = false
        }

    private fun weatherIconView(code: Int, sizeDp: Int): ImageView =
        ImageView(this).apply {
            setImageBitmap(WeatherIconRenderer.bitmap(this@WeatherDetailActivity, code, dp(sizeDp), darkTheme))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = WeatherRepository.weatherText(code)
        }

    private val sectionTitleColor: Int
        get() = if (darkTheme) Color.rgb(151, 158, 169) else Color.rgb(145, 151, 160)
    private val sectionDividerColor: Int
        get() = if (darkTheme) Color.rgb(66, 72, 82) else Color.rgb(225, 228, 233)

    private fun addSectionTitle(title: String) {
        content.addView(label(title, 12f, false, sectionTitleColor).apply {
            setPadding(0, dp(8), 0, dp(8))
        })
    }

    private fun addSectionDivider(): View {
        val divider = View(this).apply {
            setBackgroundColor(sectionDividerColor)
        }
        content.addView(divider, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })
        return divider
    }

    private fun actionButton(text: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(
                if (primary) Color.WHITE
                else if (darkTheme) Color.rgb(225, 232, 241) else Color.rgb(53, 76, 99)
            )
            setPadding(dp(12), 0, dp(12), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(
                    if (primary) Color.rgb(55, 125, 91)
                    else if (darkTheme) Color.rgb(48, 55, 66) else Color.rgb(242, 246, 250)
                )
                setStroke(
                    dp(1),
                    if (primary) Color.rgb(55, 125, 91)
                    else if (darkTheme) Color.rgb(76, 87, 103) else Color.rgb(220, 227, 234)
                )
            }
            minHeight = dp(38)
            setOnClickListener { onClick() }
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(13), dp(11), dp(13), dp(11))
        background = GradientDrawable().apply {
            setColor(cardColor)
            cornerRadius = dp(13).toFloat()
            setStroke(dp(1), cardStroke)
        }
    }
    
    private fun formatHourValue(value: Double?, suffix: String, decimals: Int = 0): String =
        value?.let { String.format(java.util.Locale.CHINA, "%.${decimals}f%s", it, suffix) } ?: "暂无"

    private fun showHourDetails(hour: WeatherHour) {
        val time = hour.time.substringAfter('T').take(5)
        val direction = hour.windDirection?.let {
            val directions = arrayOf("北", "东北", "东", "东南", "南", "西南", "西", "西北")
            val normalized = ((it % 360.0) + 360.0) % 360.0
            "${it.toInt()}°（${directions[(normalized / 45.0).toInt() % 8]}）"
        } ?: "暂无"
        val message = listOf(
            "天气：${WeatherRepository.weatherText(hour.code)}",
            "气温：${hour.temperature}°C",
            "体感温度：${formatHourValue(hour.apparentTemperature, "°C")}",
            "相对湿度：${hour.humidity}%",
            "降水概率：${hour.rain}%",
            "实际降水量：${formatHourValue(hour.precipitation, " mm", 1)}",
            "风速：${hour.wind} km/h",
            "风向：$direction",
            "阵风：${formatHourValue(hour.windGusts, " km/h")}",
            "紫外线指数：${formatHourValue(hour.uvIndex, "", 1)}",
            "云量：${formatHourValue(hour.cloudCover, "%")}",
            "能见度：${hour.visibility?.let { String.format(java.util.Locale.CHINA, "%.1f km", it / 1000.0) } ?: "暂无"}",
            "露点温度：${formatHourValue(hour.dewPoint, "°C", 1)}",
            "气压：${formatHourValue(hour.surfacePressure, " hPa", 1)}"
        ).joinToString("\n")
        val dialog = AlertDialog.Builder(
            this, if (darkTheme) R.style.DarkDialogWithTitle else R.style.DialogWithTitle
        ).setTitle("$time 逐小时天气详情")
            .setMessage(message)
            .setPositiveButton("关闭", null)
            .create()
        dialog.setOnShowListener {
            dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(secondaryText)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(
                if (darkTheme) Color.rgb(135, 198, 160) else Color.rgb(45, 120, 82)
            )
        }
        dialog.show()
    }

    private fun restoreRememberedHourlyTime() {
        val remembered = PreferenceManager.getDefaultSharedPreferences(this)
            .getString(PREF_LAST_HOURLY_TIME, null)
            ?.takeIf { it.matches(Regex("\\d{2}:\\d{2}")) }
            ?: return
        val date = selectedDate ?: WeatherRepository.todayDate()
        selectedHourlyDate = date
        selectedHourlyTime = "${date}T${remembered}"
    }

    private fun chooseCity(city: WeatherCity, currentLocation: Boolean = false) {
        selectedCity = city
        usingCurrentLocation = currentLocation
        WeatherCityStore.select(this, city)
        selectedDate = null
        selectedHourlyDate = null
        selectedHourlyTime = null
        hourlyScrollView = null
        pendingHourlyScrollX = null
        forecastDaysScrollView = null
        pendingForecastScrollX = null
        preservedForecastDates = null
        // A newly opened city starts at the live hour; remembered manual hours
        // remain active only while the current page session is being navigated.
        // Show this city's saved forecast immediately. Opening the page does not
        // automatically request the network unless the page option is enabled.
        snapshot = WeatherRepository.loadForCity(this, city)
        if (pendingCurrentTimeLocate) {
            // Initial automatic location can resolve asynchronously after onResume.
            // Reapply the requested current-hour selection once the city is available.
            locateCurrentWeatherTime()
        } else {
            render()
        }
        val autoUpdateOnOpen = PreferenceManager.getDefaultSharedPreferences(this)
            .getBoolean(WeatherPageSettingsActivity.PREF_AUTO_UPDATE_ON_OPEN, false)
        if (autoUpdateOnOpen || snapshot == null || (snapshot?.days?.size ?: 0) < 16) refreshCity(city)
    }

    private fun beginRefresh(): Int {
        refreshGeneration += 1
        isRefreshing = true
        refreshStartedAt = android.os.SystemClock.elapsedRealtime()
        render()
        return refreshGeneration
    }

    private fun finishRefresh(generation: Int) {
        if (generation != refreshGeneration) return
        val remaining = (1000L - (android.os.SystemClock.elapsedRealtime() - refreshStartedAt)).coerceAtLeast(0L)
        refreshHandler.postDelayed({
            if (generation == refreshGeneration) {
                isRefreshing = false
                render()
            }
        }, remaining)
    }

    private fun refreshCity(city: WeatherCity) {
        if (isRefreshing) return
        val generation = beginRefresh()
        WeatherRepository.fetchForCity(this, city) { fresh ->
            runOnUiThread {
                if (generation == refreshGeneration && selectedCity == city) {
                    if (fresh != null) snapshot = fresh
                    else Toast.makeText(this, "天气更新失败，暂时保留已有数据", Toast.LENGTH_SHORT).show()
                    render()
                }
                finishRefresh(generation)
            }
        }
    }

    private fun manualRefresh() {
        val city = selectedCity
        if (city == null) fetchCurrentLocation() else refreshCity(city)
    }

    /** Refreshes saved cities sequentially without changing the selected city. */
    private fun refreshAllCities() {
        if (isRefreshing) return
        val cities = WeatherCityStore.cities(this)
        if (cities.isEmpty()) {
            Toast.makeText(this, "没有可刷新的常用城市", Toast.LENGTH_SHORT).show()
            return
        }
        bulkRefreshActive = true
        bulkRefreshTotal = cities.size
        bulkRefreshCompleted = 0
        bulkRefreshSuccess = 0
        bulkRefreshFailed = 0
        val generation = beginRefresh()

        fun refreshNext() {
            if (generation != refreshGeneration || !bulkRefreshActive) return
            if (bulkRefreshCompleted >= bulkRefreshTotal) {
                bulkRefreshActive = false
                finishRefresh(generation)
                Toast.makeText(
                    this,
                    "全部刷新完成：成功 $bulkRefreshSuccess 个，失败 $bulkRefreshFailed 个",
                    Toast.LENGTH_LONG
                ).show()
                render()
                return
            }
            val city = cities[bulkRefreshCompleted]
            WeatherRepository.refreshForCity(this, city) { fresh ->
                runOnUiThread {
                    if (generation != refreshGeneration || !bulkRefreshActive) return@runOnUiThread
                    if (fresh != null) {
                        bulkRefreshSuccess++
                        if (!usingCurrentLocation && selectedCity == city) snapshot = fresh
                    } else {
                        bulkRefreshFailed++
                    }
                    bulkRefreshCompleted++
                    render()
                    refreshNext()
                }
            }
        }
        refreshNext()
    }

    private fun fetchCurrentLocation() {
        val hasLocationPermission =
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasLocationPermission) {
            Toast.makeText(this, "请先在天气设置中开启自动定位并授予定位权限", Toast.LENGTH_LONG).show()
            render()
            return
        }
        selectedCity = null
        WeatherCityStore.select(this, WeatherCity("", 0.0, 0.0))
        selectedDate = null
        snapshot = null
        render()
        WeatherRepository.resolveCurrentLocation(this) { city ->
            if (city == null) {
                Toast.makeText(this, "暂时无法获取当前位置，请检查定位服务", Toast.LENGTH_SHORT).show()
            } else {
                chooseCity(city, currentLocation = true)
            }
        }
    }

    private fun addCityDialog() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val inputBackground = GradientDrawable().apply {
            setColor(if (darkTheme) Color.rgb(48, 53, 63) else Color.rgb(248, 249, 251))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), if (darkTheme) Color.rgb(91, 101, 118) else Color.rgb(210, 216, 224))
        }
        val input = EditText(this).apply {
            hint = "输入地区名称，如：合"
            setSingleLine(true)
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            background = inputBackground
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        panel.addView(input, LinearLayout.LayoutParams(-1, dp(48)))
        panel.addView(label("输入一个或多个汉字，下面会自动列出匹配地区", 12f, color = secondaryText).apply {
            setPadding(0, dp(7), 0, dp(5))
        })
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val resultScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(results)
        }
        panel.addView(resultScroll, LinearLayout.LayoutParams(-1, dp(250)))
        val dialog = AlertDialog.Builder(
            this, if (darkTheme) R.style.DarkDialogWithTitle else R.style.DialogWithTitle
        ).setTitle("添加天气地区")
            .setView(panel)
            .setNegativeButton("关闭", null)
            .create()

        var requestGeneration = 0
        var pendingSearch: Runnable? = null
        val searchHandler = android.os.Handler(android.os.Looper.getMainLooper())
        fun showResults(cities: List<WeatherCity>) {
            results.removeAllViews()
            if (cities.isEmpty()) {
                results.addView(label("没有找到匹配地区", 13f, color = secondaryText).apply {
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                })
                return
            }
            cities.forEach { city ->
                val item = TextView(this).apply {
                    // Show the full location name while choosing, so same-name cities can be distinguished.
                    text = city.name
                    textSize = 15f
                    setTextColor(primaryText)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    background = GradientDrawable().apply {
                        setColor(if (darkTheme) Color.rgb(43, 49, 59) else Color.rgb(247, 249, 252))
                        cornerRadius = dp(7).toFloat()
                    }
                    setOnClickListener {
                        val saved = WeatherCityStore.add(this@WeatherDetailActivity, city)
                        dialog.dismiss()
                        chooseCity(saved)
                    }
                }
                results.addView(item, LinearLayout.LayoutParams(-1, dp(44)).apply {
                    bottomMargin = dp(5)
                })
            }
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                pendingSearch?.let(searchHandler::removeCallbacks)
                val query = s?.toString()?.trim().orEmpty()
                val generation = ++requestGeneration
                results.removeAllViews()
                if (query.isBlank()) return
                results.addView(label("正在查找地区…", 13f, color = secondaryText).apply {
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                })
                val task = Runnable {
                    WeatherCityStore.geocode(this@WeatherDetailActivity, query) { cities ->
                        if (!dialog.isShowing || generation != requestGeneration) return@geocode
                        showResults(cities)
                    }
                }
                pendingSearch = task
                searchHandler.postDelayed(task, 180L)
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        dialog.setOnShowListener {
            if (darkTheme) dialog.window?.setBackgroundDrawable(
                GradientDrawable().apply {
                    setColor(Color.rgb(34, 38, 46))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.rgb(75, 82, 95))
                }
            )
            val titleId = resources.getIdentifier("alertTitle", "id", "android")
            if (titleId != 0) dialog.findViewById<TextView>(titleId)?.setTextColor(primaryText)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(
                if (darkTheme) Color.rgb(190, 198, 210) else Color.rgb(70, 91, 112)
            )
            input.requestFocus()
        }
        dialog.setOnDismissListener { pendingSearch?.let(searchHandler::removeCallbacks) }
        dialog.show()
    }

    private fun removeCityDialog(city: WeatherCity) {
        // Removing a saved city is deliberately a one-tap action; no confirmation dialog.
        WeatherCityStore.remove(this, city)
        if (selectedCity == city) {
            WeatherCityStore.cities(this).firstOrNull()?.let { chooseCity(it) }
                ?: run { selectedCity = null; snapshot = null; render() }
        } else render()
    }

    private fun renderCityBar() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val autoPack = prefs.getBoolean(WeatherPageSettingsActivity.PREF_CITY_AUTO_PACK, true)
        val row = CityFlowLayout(this).apply {
            horizontalSpacing = dp(7)
            verticalSpacing = dp(7)
            automaticPacking = autoPack
        }
        fun chip(text: String, selected: Boolean, onClick: () -> Unit): TextView =
            TextView(this).apply {
                this.text = text
                textSize = 13f
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) Color.WHITE else primaryText)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(7), dp(12), dp(7))
                maxWidth = (resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(dp(160))
                setSingleLine(false)
                background = GradientDrawable().apply {
                    setColor(if (selected) Color.rgb(55, 125, 91) else cardColor)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), if (selected) Color.rgb(55, 125, 91) else cardStroke)
                }
                setOnClickListener { onClick() }
                layoutParams = ViewGroup.MarginLayoutParams(-2, -2)
            }

        val cities = WeatherCityStore.cities(this)
        val cityViews = mutableListOf<Pair<WeatherCity, TextView>>()
        row.addView(chip("当前位置", usingCurrentLocation) { fetchCurrentLocation() })
        val trash = chip("🗑 拖到此处删除", false) {}
        trash.visibility = View.GONE
        trash.background = GradientDrawable().apply {
            setColor(if (darkTheme) Color.rgb(105, 42, 48) else Color.rgb(255, 225, 225))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), if (darkTheme) Color.rgb(220, 105, 112) else Color.rgb(205, 65, 65))
        }
        trash.setTextColor(if (darkTheme) Color.WHITE else Color.rgb(150, 25, 25))
        trash.isClickable = false

        cities.forEach { city ->
            val view = chip(city.displayName, !usingCurrentLocation && selectedCity == city) { chooseCity(city) }
            cityViews.add(city to view)
            var downRawX = 0f
            var downRawY = 0f
            var dragging = false
            var longPress: Runnable? = null
            view.setOnTouchListener { touched, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        dragging = false
                        longPress = Runnable {
                            dragging = true
                            trash.visibility = View.VISIBLE
                            row.requestDisallowInterceptTouchEvent(true)
                            touched.alpha = 0.72f
                            touched.elevation = dp(8).toFloat()
                        }.also { refreshHandler.postDelayed(it, ViewConfiguration.getLongPressTimeout().toLong()) }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val pending = longPress
                        if (!dragging && pending != null &&
                            (kotlin.math.abs(event.rawX - downRawX) > dp(10) ||
                                kotlin.math.abs(event.rawY - downRawY) > dp(10))) {
                            refreshHandler.removeCallbacks(pending)
                            longPress = null
                        }
                        if (dragging) {
                            touched.translationX = event.rawX - downRawX
                            touched.translationY = event.rawY - downRawY
                            val loc = IntArray(2)
                            trash.getLocationOnScreen(loc)
                            val inside = trash.visibility == View.VISIBLE &&
                                event.rawX >= loc[0] && event.rawX <= loc[0] + trash.width &&
                                event.rawY >= loc[1] && event.rawY <= loc[1] + trash.height
                            trash.alpha = if (inside) 1f else 0.65f
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        longPress?.let { refreshHandler.removeCallbacks(it) }
                        if (dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                            val loc = IntArray(2)
                            trash.getLocationOnScreen(loc)
                            val droppedInTrash = trash.visibility == View.VISIBLE &&
                                event.rawX >= loc[0] && event.rawX <= loc[0] + trash.width &&
                                event.rawY >= loc[1] && event.rawY <= loc[1] + trash.height
                            touched.translationX = 0f
                            touched.translationY = 0f
                            touched.alpha = 1f
                            touched.elevation = 0f
                            trash.visibility = View.GONE
                            trash.alpha = 1f
                            row.requestDisallowInterceptTouchEvent(false)
                            if (droppedInTrash) {
                                removeCityDialog(city)
                            } else {
                                val remainingViews = cityViews.filter { it.first != city }
                                val target = remainingViews.minByOrNull { (_, candidate) ->
                                    val p = IntArray(2); candidate.getLocationOnScreen(p)
                                    val cx = p[0] + candidate.width / 2f
                                    val cy = p[1] + candidate.height / 2f
                                    kotlin.math.hypot(
                                        (event.rawX - cx).toDouble(), (event.rawY - cy).toDouble()
                                    )
                                }
                                val reordered = cities.filterNot { it == city }.toMutableList()
                                if (target == null) reordered.add(city) else {
                                    val targetIndex = reordered.indexOf(target.first).coerceAtLeast(0)
                                    val p = IntArray(2); target.second.getLocationOnScreen(p)
                                    val after = event.rawX > p[0] + target.second.width / 2f
                                    reordered.add((targetIndex + if (after) 1 else 0).coerceIn(0, reordered.size), city)
                                }
                                WeatherCityStore.saveCities(this, reordered)
                                render()
                            }
                        } else if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                            chooseCity(city)
                        } else {
                            touched.translationX = 0f
                            touched.translationY = 0f
                            touched.alpha = 1f
                            trash.visibility = View.GONE
                            row.requestDisallowInterceptTouchEvent(false)
                        }
                        true
                    }
                    else -> true
                }
            }
            row.addView(view)
        }
        row.addView(chip("＋", false) { addCityDialog() })
        row.addView(trash)
        content.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun refreshIconButton(): TextView = TextView(this).apply {
        text = "⟳"
        textSize = 25f
        gravity = Gravity.CENTER
        setTextColor(if (isRefreshing) Color.rgb(35, 125, 72)
            else if (darkTheme) Color.rgb(226, 236, 247) else Color.rgb(48, 91, 128))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (isRefreshing) Color.rgb(190, 238, 207)
                else if (darkTheme) Color.rgb(53, 62, 76) else Color.rgb(232, 241, 249))
            setStroke(dp(1), if (isRefreshing) Color.rgb(67, 170, 105)
                else if (darkTheme) Color.rgb(83, 105, 132) else Color.rgb(199, 216, 231))
        }
        contentDescription = "刷新天气"
        setOnClickListener { if (!isRefreshing) manualRefresh() }
        layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            marginStart = dp(8)
        }
    }

    private fun render() {
        val renderPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        renderedCrossDayMidnight = renderPrefs.getBoolean(
            WeatherPageSettingsActivity.PREF_SHOW_CROSS_DAY_MIDNIGHT, false
        )
        renderedMergedInfoCard = renderPrefs.getBoolean(
            WeatherPageSettingsActivity.PREF_SHOW_MERGED_INFO_CARD, true
        )
        mergedHourTimeView = null
        mergedHourWeatherView = null
        mergedHourTemperatureView = null
        val previousScrollY = weatherScrollView?.scrollY ?: 0
        pendingHourlyScrollX = hourlyScrollView?.scrollX
        hourlyScrollView = null
        pendingForecastScrollX = forecastDaysScrollView?.scrollX
        forecastDaysScrollView = null
        staleStatusViews.clear()
        activeSpiralClock = null
        addressSectionAnchor = null
        forecastSectionAnchor = null
        hourlySectionAnchor = null
        relativeTimeView = null
        content.removeAllViews()
        addSectionTitle("地址更新")
        addressSectionAnchor = content.getChildAt(content.childCount - 1)
        val data = snapshot
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // Keep the complete geocoding name in the address/update area only.
        val cityName = selectedCity?.name ?: data?.city ?: "当前位置"
        val shortCityName = selectedCity?.displayName
            ?: cityName.substringBefore(" · ").trim().ifBlank { cityName }
        val cityInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val prefs = PreferenceManager.getDefaultSharedPreferences(this@WeatherDetailActivity)
            val staleHours = prefs.getInt(
                WeatherWidgetSettingsActivity.PREF_STALE_HOURS,
                WeatherWidgetSettingsActivity.DEFAULT_STALE_HOURS
            ).coerceIn(1, 24)
            val age = (System.currentTimeMillis() - (data?.fetchedAt ?: 0L)).coerceAtLeast(0L)
            val stale = data != null && data.fetchedAt > 0L &&
                age >= staleHours * 60L * 60L * 1000L
            val infoColor = if (stale) 0xFFFF5555.toInt() else primaryText
            fun relativeText(ageMillis: Long): String {
                val minutes = ageMillis / 60000L
                return when {
                    minutes < 1L -> "刚刚更新"
                    minutes < 60L -> "${minutes}分钟前更新"
                    minutes < 1440L -> "${minutes / 60L}小时前更新"
                    else -> "${minutes / 1440L}天前更新"
                }
            }
            staleRunnable?.let { refreshHandler.removeCallbacks(it) }
            if (data != null && data.fetchedAt > 0L) {
                val staleAfter = staleHours * 60L * 60L * 1000L
                // Update only the relative-time label each minute. When the stale
                // threshold is crossed, change the affected text colors in place;
                // never rebuild the page merely because data became stale.
                var staleColorApplied = stale
                staleRunnable = object : Runnable {
                        override fun run() {
                            if (isFinishing) return
                            val currentAge = (System.currentTimeMillis() - data.fetchedAt).coerceAtLeast(0L)
                            relativeTimeView?.text = relativeText(currentAge)
                            if (!staleColorApplied && currentAge >= staleAfter) {
                                staleStatusViews.forEach { it.setTextColor(0xFFFF5555.toInt()) }
                                staleColorApplied = true
                            }
                            val nextMinute = (60000L - System.currentTimeMillis() % 60000L).coerceAtLeast(1L)
                            refreshHandler.postDelayed(this, nextMinute)
                        }
                }
                val nextMinute = (60000L - System.currentTimeMillis() % 60000L).coerceAtLeast(1L)
                refreshHandler.postDelayed(staleRunnable!!, nextMinute)
            }
            val cityNameLabel = label(cityName, 18f, true, infoColor).apply {
                setSingleLine(false)
                maxLines = Int.MAX_VALUE
                setHorizontallyScrolling(false)
            }
            staleStatusViews.add(cityNameLabel)
            addView(cityNameLabel, LinearLayout.LayoutParams(-1, -2))
            if (data != null && data.fetchedAt > 0L) {
                val exactTime = java.text.SimpleDateFormat(
                    "yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA
                ).format(java.util.Date(data.fetchedAt))
                val exactTimeLabel = label("更新时间：$exactTime", 10f, color = infoColor)
                staleStatusViews.add(exactTimeLabel)
                addView(exactTimeLabel)
                val relativeLabel = label(relativeText(age), 10f, color = infoColor)
                staleStatusViews.add(relativeLabel)
                relativeTimeView = relativeLabel
                val updateMetaRow = LinearLayout(this@WeatherDetailActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(relativeLabel, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(label("(Open-Meteo)", 8f, color = secondaryText).apply {
                        setSingleLine(true)
                    }, LinearLayout.LayoutParams(-2, -2))
                }
                addView(updateMetaRow)
            } else {
                addView(label("更新时间：暂无", 10f, color = infoColor))
                val updateMetaRow = LinearLayout(this@WeatherDetailActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(label("暂无更新时间", 10f, color = infoColor),
                        LinearLayout.LayoutParams(0, -2, 1f))
                    addView(label("(Open-Meteo)", 8f, color = secondaryText).apply {
                        setSingleLine(true)
                    }, LinearLayout.LayoutParams(-2, -2))
                }
                addView(updateMetaRow)
            }
        }
        top.addView(cityInfo, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginEnd = dp(8)
        })
        // The address column may grow vertically for long names; the two action
        // buttons remain a compact, fixed-height stack on the right.
        val settingsColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        settingsColumn.addView(actionButton("组件设置") {
            startActivity(Intent(this@WeatherDetailActivity, WeatherWidgetSettingsActivity::class.java))
        }, LinearLayout.LayoutParams(dp(104), dp(36)))
        settingsColumn.addView(actionButton("页面设置") {
            startActivity(Intent(this@WeatherDetailActivity, WeatherPageSettingsActivity::class.java))
        }, LinearLayout.LayoutParams(dp(104), dp(36)).apply { topMargin = dp(6) })
        top.addView(settingsColumn, LinearLayout.LayoutParams(dp(104), -2))
        content.addView(top)
        renderCityBar()

        val refreshRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val currentRefresh = actionButton("刷新当前城市", primary = true) { manualRefresh() }.apply {
            isEnabled = !isRefreshing
            alpha = if (isEnabled) 1f else 0.55f
        }
        val allRefresh = actionButton(
            if (bulkRefreshActive) "全部刷新 ${bulkRefreshCompleted}/${bulkRefreshTotal}" else "全部刷新"
        ) { refreshAllCities() }.apply {
            isEnabled = !isRefreshing
            alpha = if (isEnabled) 1f else 0.55f
        }
        refreshRow.addView(currentRefresh, LinearLayout.LayoutParams(0, dp(40), 1f))
        refreshRow.addView(allRefresh, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
            marginStart = dp(8)
        })
        content.addView(refreshRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        val refreshStatus = when {
            bulkRefreshActive -> "正在刷新常用城市：$bulkRefreshCompleted/$bulkRefreshTotal（成功 $bulkRefreshSuccess，失败 $bulkRefreshFailed）"
            isRefreshing -> "正在刷新当前城市…"
            bulkRefreshTotal > 0 && bulkRefreshCompleted >= bulkRefreshTotal ->
                "全部刷新完成：成功 $bulkRefreshSuccess 个，失败 $bulkRefreshFailed 个"
            else -> "可刷新当前城市，也可一次刷新全部常用城市"
        }
        content.addView(label(refreshStatus, 11f, color = secondaryText).apply {
            setPadding(0, dp(2), 0, dp(8))
        })

        forecastSectionAnchor = addSectionDivider()
        val forecastHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        forecastHeader.addView(
            label(
                if (combinedLayout) "七天天气 + 24小时天气" else "七天天气",
                12f, false, sectionTitleColor
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        forecastHeader.addView(actionButton(
            if (combinedLayout) "完整" else "合并"
        ) {
            if (combinedLayout) {
                combinedLayout = false
                pendingSectionTopScroll = mergeEntrySection
                    ?: WeatherPageSettingsActivity.SECTION_FORECAST
                mergeEntrySection = null
            } else {
                mergeEntrySection = WeatherPageSettingsActivity.SECTION_FORECAST
                combinedLayout = true
                pendingSectionTopScroll = WeatherPageSettingsActivity.SECTION_FORECAST
            }
            render()
        }.apply {
            minHeight = dp(30)
            setPadding(dp(10), 0, dp(10), 0)
        }, LinearLayout.LayoutParams(-2, dp(30)))
        content.addView(forecastHeader)

        if (data == null) {
            val loadingRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            loadingRow.addView(label("天气数据加载中…", 20f, true), LinearLayout.LayoutParams(0, -2, 1f))
            content.addView(loadingRow, LinearLayout.LayoutParams(-1, dp(54)))
            content.addView(label("页面优先读取本地缓存；可使用上方刷新按钮更新数据。", 12f, color = secondaryText))
            restorePagePositionAfterRender(previousScrollY)
            return
        }

        val currentWeatherRow = FrameLayout(this)
        // Keep the live current-weather reading at left and the city at right.
        // The compact date in the center always reflects today's date, never the
        // seven-day forecast selection.
        val liveWeatherLabel = label(
            "${data.currentTemperature}°  ${WeatherRepository.weatherText(data.currentCode)}",
            30f, true
        ).apply {
            setSingleLine(true)
            setPadding(0, dp(8), 0, dp(2))
        }
        currentWeatherRow.addView(liveWeatherLabel, FrameLayout.LayoutParams(
            -2, -2, Gravity.START or Gravity.CENTER_VERTICAL
        ))
        currentWeatherRow.addView(label(shortCityName, 30f, true).apply {
            gravity = Gravity.END
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
            setSingleLine(true)
            setPadding(dp(8), dp(8), 0, dp(2))
        }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        content.addView(currentWeatherRow, LinearLayout.LayoutParams(-1, -2))
        content.addView(label("湿度 ${data.humidity}%    风速 ${data.wind} km/h", 13f, color = secondaryText))

        // The main weather card, seven-day forecast card, and supplement card
        // share the same user-configurable background color and opacity.
        val weatherPagePrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val sharedCardColor = weatherPagePrefs.getInt(
            WeatherPageSettingsActivity.PREF_SUBCARD_COLOR,
            WeatherPageSettingsActivity.DEFAULT_SUBCARD_COLOR
        )
        val sharedCardAlpha = weatherPagePrefs.getInt(
            WeatherPageSettingsActivity.PREF_SUBCARD_ALPHA,
            WeatherPageSettingsActivity.DEFAULT_SUBCARD_ALPHA
        ).coerceIn(0, 100)
        val basePageColor = if (darkTheme) Color.rgb(25, 27, 31) else Color.rgb(246, 247, 249)
        val compositeCardColor = androidx.core.graphics.ColorUtils.compositeColors(
            Color.argb(sharedCardAlpha * 255 / 100, Color.red(sharedCardColor),
                Color.green(sharedCardColor), Color.blue(sharedCardColor)),
            basePageColor
        )
        val cardPrimary = if (
            androidx.core.graphics.ColorUtils.calculateLuminance(compositeCardColor) > 0.52
        ) Color.rgb(35, 43, 54) else Color.WHITE
        val cardSecondary = if (cardPrimary == Color.WHITE)
            Color.rgb(224, 232, 241) else Color.rgb(85, 96, 110)
        fun weatherCardBackground(cornerRadius: Int = 23): GradientDrawable =
            GradientDrawable().apply {
                setColor(Color.argb(sharedCardAlpha * 255 / 100,
                    Color.red(sharedCardColor), Color.green(sharedCardColor), Color.blue(sharedCardColor)))
                this.cornerRadius = dp(cornerRadius).toFloat()
                setStroke(dp(1), Color.argb(150, Color.red(sharedCardColor),
                    Color.green(sharedCardColor), Color.blue(sharedCardColor)))
            }

        val weatherPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val readHistory = weatherPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
        val historyStartDays = weatherPrefs.getInt(WeatherWidgetSettingsActivity.PREF_HISTORY_START_DAYS, 1)
        val globalForecastDays = PreferenceManager.getDefaultSharedPreferences(this)
            .getInt(WeatherPageSettingsActivity.PREF_FORECAST_DAYS, 7).coerceIn(7, 16)
        val forecastDayLimit = WeatherCityStore.effectiveForecastDays(this, selectedCity, globalForecastDays)
        val visibleDays = preservedForecastDates
            ?.mapNotNull { date -> data.days.firstOrNull { it.date == date } }
            ?.take(forecastDayLimit)
            ?.takeIf { it.isNotEmpty() }
            ?: WeatherRepository.displayDays(data, readHistory, historyStartDays, limit = forecastDayLimit)
        if (visibleDays.size >= 7) {
            val selected = visibleDays.firstOrNull { it.date == selectedDate }
                ?: visibleDays.firstOrNull { it.date == WeatherRepository.todayDate() }
                ?: visibleDays.first()
            selectedDate = selected.date

            // B30: the seven-day forecast is one card, styled with the same
            // configurable background as the selected-day weather card below.
            // B49: a compact dual summary belongs only to the merged layout.
            // Its date selection follows the seven-day forecast; its hour selection
            // follows the independent hourly selection state.
            val showMergedInfoCard = renderPrefs.getBoolean(
                WeatherPageSettingsActivity.PREF_SHOW_MERGED_INFO_CARD, true
            )
            if (combinedLayout && showMergedInfoCard) {
                val mergedHours = WeatherRepository.dayHours(data, selected.date)
                    .mapNotNull { hour ->
                        val hourNumber = hour.time.substringAfter('T').take(2).toIntOrNull()
                        if (hourNumber != null && hourNumber in 0..23) hourNumber to hour else null
                    }
                    .distinctBy { it.first }
                    .sortedBy { it.first }
                    .map { it.second }
                    .toMutableList()
                val mergedCrossDayEnabled = renderPrefs.getBoolean(
                    WeatherPageSettingsActivity.PREF_SHOW_CROSS_DAY_MIDNIGHT, false
                )
                val mergedNextMidnight = if (mergedCrossDayEnabled &&
                    mergedHours.any { it.time.substringAfter('T').take(2) == "23" }
                ) {
                    nextWeatherDate(selected.date)?.let { nextDate ->
                        data.hours.firstOrNull { it.time == "${nextDate}T00:00" }
                    }
                } else null
                if (mergedNextMidnight != null) mergedHours.add(mergedNextMidnight)
                val rememberedMergedHour = selectedHourlyTime?.let { remembered ->
                    val rememberedClock = remembered.substringAfter('T').take(5)
                    val wasCrossDay = selectedHourlyDate != null &&
                        remembered.substringBefore('T') != selectedHourlyDate
                    val targetDate = if (wasCrossDay) nextWeatherDate(selected.date) ?: selected.date
                        else selected.date
                    val targetTime = "${targetDate}T${rememberedClock}"
                    mergedHours.firstOrNull { it.time == targetTime }
                        ?: mergedHours.firstOrNull { it.time == "${selected.date}T${rememberedClock}" }
                }
                val currentMergedHour = if (selected.date == WeatherRepository.todayDate()) {
                    val nowHour = java.util.Calendar.getInstance(
                        java.util.TimeZone.getTimeZone("Asia/Shanghai")
                    ).get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
                    mergedHours.firstOrNull { it.time == "${selected.date}T${nowHour}:00" }
                } else null
                val initialMergedHour = currentMergedHour ?: rememberedMergedHour ?: mergedHours.firstOrNull()
                val mergedSummary = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(13), dp(11), dp(13), dp(11))
                    background = weatherCardBackground()
                    elevation = dp(3).toFloat()
                }
                // B71: preserve the merged card's fixed 52dp row height while giving
                // the date/time column one third and the weather details two thirds.
                // Weather descriptions auto-size within 16-22sp to use available width.
                val leftSummary = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val selectedWeekday = WeatherRepository.dayLabel(
                    selected.date, useWeekdayLabels = true
                )
                val selectedDayNumber = selected.date.substring(8, 10).toIntOrNull() ?: 0
                val mergedDateLabel = label(
                    "${selectedWeekday}(${selectedDayNumber})", 14.5f, true, Color.rgb(75, 160, 110)
                ).apply {
                    gravity = Gravity.CENTER
                    setSingleLine(true)
                    val styledDate = android.text.SpannableString(text)
                    styledDate.setSpan(
                        android.text.style.RelativeSizeSpan(0.85f),
                        selectedWeekday.length,
                        styledDate.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    text = styledDate
                }
                leftSummary.addView(
                    mergedDateLabel,
                    LinearLayout.LayoutParams(0, -1, 1f)
                )
                val dailyDetails = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                dailyDetails.addView(label(
                    WeatherRepository.weatherText(selected.code), 20f, true, cardPrimary
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, dp(3))
                    maxLines = 1
                    includeFontPadding = false
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        this, 16, 22, 1, TypedValue.COMPLEX_UNIT_SP
                    )
                })
                val dailyTemperature = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                dailyTemperature.addView(label("${selected.high}°", 16f, true, highTemperatureColor))
                dailyTemperature.addView(label(" / ", 12f, color = cardSecondary))
                dailyTemperature.addView(label("${selected.low}°", 16f, true, lowTemperatureColor))
                dailyDetails.addView(dailyTemperature)
                leftSummary.addView(
                    dailyDetails,
                    LinearLayout.LayoutParams(0, -1, 2f)
                )
                mergedSummary.addView(
                    leftSummary,
                    LinearLayout.LayoutParams(0, dp(52), 1f)
                )
                mergedSummary.addView(View(this).apply {
                    setBackgroundColor(cardStroke)
                }, LinearLayout.LayoutParams(dp(1), dp(48)))
                val rightSummary = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val initialTime = initialMergedHour?.let { hour ->
                    if (hour.time.substring(0, 10) != selected.date) "次日 0时"
                    else "${hour.time.substringAfter('T').take(2).toIntOrNull() ?: 0}时"
                } ?: "暂无时刻"
                mergedHourTimeView = label(initialTime, 14.5f, true, cardPrimary).apply {
                    gravity = Gravity.CENTER
                    setSingleLine(true)
                }
                rightSummary.addView(
                    mergedHourTimeView,
                    LinearLayout.LayoutParams(0, -1, 1f)
                )
                val hourlyDetails = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                mergedHourWeatherView = label(
                    initialMergedHour?.let { WeatherRepository.weatherText(it.code) } ?: "暂无天气",
                    20f, true, cardPrimary
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, dp(3))
                    maxLines = 1
                    includeFontPadding = false
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        this, 16, 22, 1, TypedValue.COMPLEX_UNIT_SP
                    )
                }
                mergedHourTemperatureView = label(
                    initialMergedHour?.let { "${it.temperature}°" } ?: "暂无",
                    16f, true, highTemperatureColor
                ).apply { gravity = Gravity.CENTER }
                hourlyDetails.addView(mergedHourWeatherView)
                hourlyDetails.addView(mergedHourTemperatureView)
                rightSummary.addView(
                    hourlyDetails,
                    LinearLayout.LayoutParams(0, -1, 2f)
                )
                mergedSummary.addView(
                    rightSummary,
                    LinearLayout.LayoutParams(0, dp(52), 1f)
                )
                content.addView(mergedSummary, LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(14)
                    bottomMargin = dp(8)
                })
            }

            val forecastCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                // The first forecast card remains visually and functionally complete in both modes.
                setPadding(dp(14), dp(13), dp(14), dp(10))
                background = weatherCardBackground()
                elevation = dp(3).toFloat()
            }
            // The daily forecast row and temperature curve share ONE horizontal
            // viewport and one 16-day content width. Initially seven days are visible;
            // swiping either row moves the other in lockstep.
            val dayColumnWidth = ((resources.displayMetrics.widthPixels - dp(32) - dp(28)) / 7)
                .coerceAtLeast(dp(20))
            val chartContentWidth = dayColumnWidth * visibleDays.size
            val forecastContent = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(chartContentWidth, -2)
            }
            val dayStrip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            visibleDays.forEachIndexed { index, forecast ->
                val isSelected = forecast.date == selectedDate
                val weekday = WeatherRepository.dayLabel(
                    forecast.date, useWeekdayLabels = true
                )
                val dateNumber = forecast.date.substring(8, 10).toIntOrNull() ?: 0
                val dateLabel = label(
                    "$weekday($dateNumber)", 13f, true,
                    if (isSelected) Color.rgb(75, 160, 110) else cardPrimary
                ).apply {
                    gravity = Gravity.CENTER
                    setSingleLine(true)
                    val styledDate = android.text.SpannableString(text)
                    styledDate.setSpan(
                        android.text.style.RelativeSizeSpan(0.78f),
                        weekday.length,
                        styledDate.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    text = styledDate
                }
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    addView(dateLabel, LinearLayout.LayoutParams(-1, dp(20)))
                    addView(weatherIconView(forecast.code, 27).apply {
                        setPadding(0, dp(3), 0, dp(3))
                    }, LinearLayout.LayoutParams(-1, dp(39)))
                    // Compact detail-page temperature row: smaller digits and slash,
                    // with degree marks raised as superscript like the widget's visual style.
                    val highText = forecast.high.toString()
                    val lowText = forecast.low.toString()
                    val temperatureText = android.text.SpannableStringBuilder().apply {
                        append(highText)
                        val highDegreeStart = length
                        append("°")
                        val slashStart = length
                        append("/")
                        val lowStart = length
                        append(lowText)
                        val lowDegreeStart = length
                        append("°")
                        setSpan(
                            android.text.style.ForegroundColorSpan(highTemperatureColor),
                            0, highText.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(
                            android.text.style.ForegroundColorSpan(lowTemperatureColor),
                            lowStart, lowStart + lowText.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        listOf(highDegreeStart, lowDegreeStart).forEach { degreeStart ->
                            setSpan(
                                android.text.style.RelativeSizeSpan(0.62f),
                                degreeStart, degreeStart + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            setSpan(
                                android.text.style.SuperscriptSpan(),
                                degreeStart, degreeStart + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }
                        setSpan(
                            android.text.style.RelativeSizeSpan(0.82f),
                            0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(
                            android.text.style.RelativeSizeSpan(0.88f),
                            slashStart, slashStart + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    addView(label(temperatureText, 13f, false, cardPrimary).apply {
                        gravity = Gravity.CENTER
                        setSingleLine(true)
                        includeFontPadding = false
                    }, LinearLayout.LayoutParams(-1, dp(18)))
                    addView(label(WeatherRepository.weatherText(forecast.code), 10f, false, cardSecondary).apply {
                        gravity = Gravity.CENTER
                        setSingleLine(true)
                        includeFontPadding = false
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(-1, dp(16)))
                    setOnClickListener {
                        selectedDate = forecast.date
                        // Re-render both synchronized rows around the selected day.
                        hourlyScrollView = null
                        render()
                    }
                }
                dayStrip.addView(item, LinearLayout.LayoutParams(dayColumnWidth, -2))
            }
            forecastContent.addView(dayStrip, LinearLayout.LayoutParams(chartContentWidth, -2))

            val chart = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                contentDescription = "未来16天高温和低温趋势，与上方天气日期同步滑动；点击节点可选择日期"
            }
            val chartDays = visibleDays
            val selectedIndex = chartDays.indexOfFirst { it.date == selectedDate }.takeIf { it >= 0 }
            val curveGain = weatherPrefs.getFloat(
                WeatherWidgetSettingsActivity.PREF_CURVE_GAIN,
                WeatherWidgetSettingsActivity.DEFAULT_CURVE_GAIN
            )
            val chartHeight = dp(142)
            chart.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    val index = ((event.x / chart.width.coerceAtLeast(1)) * chartDays.size)
                        .toInt().coerceIn(0, chartDays.lastIndex)
                    selectedDate = chartDays[index].date
                    hourlyScrollView = null
                    render()
                    true
                } else true
            }
            forecastContent.addView(chart, LinearLayout.LayoutParams(chartContentWidth, chartHeight).apply {
                topMargin = dp(3)
            })
            val forecastDaysScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
                isFillViewport = false
                addView(forecastContent, LinearLayout.LayoutParams(chartContentWidth, -2))
            }
            forecastCard.addView(forecastDaysScroll, LinearLayout.LayoutParams(-1, -2))
            forecastDaysScrollView = forecastDaysScroll
            val selectedPosition = visibleDays.indexOfFirst { it.date == selectedDate }
            forecastDaysScroll.post {
                val savedX = pendingForecastScrollX
                pendingForecastScrollX = null
                if (savedX != null) {
                    // Selection updates the chart without moving the user's forecast window.
                    forecastDaysScroll.scrollTo(savedX.coerceIn(0,
                        (forecastContent.width - forecastDaysScroll.width).coerceAtLeast(0)), 0)
                } else if (selectedPosition >= 7) {
                    forecastDaysScroll.scrollTo((selectedPosition - 6) * dayColumnWidth, 0)
                } else {
                    forecastDaysScroll.scrollTo(0, 0)
                }
            }

            // Render all available days (up to 16) using the same column pitch as
            // the date/icon strip above, so every curve node stays under its day.
            chart.post {
                if (chart.parent != null && chart.width > 0) {
                    val bitmap: Bitmap = WeatherLineBitmapRenderer.render(
                        highs = chartDays.map { it.high },
                        lows = chartDays.map { it.low },
                        widthPx = chart.width,
                        heightPx = chart.height.coerceAtLeast(1),
                        density = density,
                        curveGain = curveGain,
                        selectedIndex = selectedIndex
                    )
                    chart.setImageBitmap(bitmap)
                }
            }

            content.addView(forecastCard, LinearLayout.LayoutParams(-1, -2).apply {
                val mergedCardVisible = combinedLayout && showMergedInfoCard
                topMargin = if (mergedCardVisible) 0 else dp(14)
                bottomMargin = if (combinedLayout) 0 else dp(12)
            })
            // Use the same equal-width seven-column grid as the desktop widget:
            // node centers are x = width * (index + 0.5) / 7. No independently
            // measured child positions or coordinate conversion are involved.
            chart.post {
                if (chart.parent != null && chart.width > 0) {
                    val bitmap: Bitmap = WeatherLineBitmapRenderer.render(
                        highs = chartDays.map { it.high },
                        lows = chartDays.map { it.low },
                        widthPx = chart.width,
                        heightPx = chart.height.coerceAtLeast(1),
                        density = density,
                        curveGain = curveGain,
                        selectedIndex = selectedIndex
                    )
                    chart.setImageBitmap(bitmap)
                }
            }

            val day = selected
            val dayHours = WeatherRepository.dayHours(data, day.date)
            fun averageOf(selector: (WeatherHour) -> Double?): Double? {
                val values = dayHours.mapNotNull(selector)
                return values.takeIf { it.isNotEmpty() }?.average()
            }
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                background = weatherCardBackground()
                elevation = dp(3).toFloat()
            }
            fun cardLabel(text: String, size: Float, bold: Boolean = false): TextView =
                label(text, size, bold, cardPrimary)
            fun cardDivider(parent: LinearLayout, vertical: Boolean = false, height: Int = 54) {
                parent.addView(View(this).apply {
                    setBackgroundColor(Color.argb(105, 218, 237, 255))
                }, if (vertical) LinearLayout.LayoutParams(dp(1), dp(height)) else
                    LinearLayout.LayoutParams(-1, dp(1)).apply {
                        topMargin = dp(7)
                        bottomMargin = dp(7)
                    })
            }
            fun number(value: Double?, suffix: String, decimals: Int = 0): String =
                value?.let { String.format(java.util.Locale.CHINA, "%.${decimals}f%s", it, suffix) } ?: "暂无"

            fun withSmallerUnits(value: String): CharSequence {
                val styled = android.text.SpannableString(value)
                // Match units anywhere, including km/h before a wind direction and 小时 at the end.
                val unitPattern = Regex(" km/h| 小时| hPa|°C| mm| km|°|%")
                unitPattern.findAll(value).forEach { match ->
                    styled.setSpan(
                        android.text.style.RelativeSizeSpan(0.72f),
                        match.range.first,
                        match.range.last + 1,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                return styled
            }

            // Forecast cards use the short city label; the address/update section above retains the full geocoding name.
            val cityTitle = selectedCity?.displayName?.takeIf { it.isNotBlank() }
                ?: data.city.substringBefore(" · ").trim().ifBlank { data.city }
            val heading = android.widget.FrameLayout(this).apply {
                // B29: right-align the city name against the card's right edge.
                // Keep the full name visible without ellipsizing.
                val cityLabel = label(cityTitle, 21f, true, cardSecondary).apply {
                    maxLines = 1
                    gravity = Gravity.END
                }
                addView(cityLabel, android.widget.FrameLayout.LayoutParams(
                    -2, -2, Gravity.END or Gravity.CENTER_VERTICAL
                ))
            }
            details.addView(heading)
            cardDivider(details)

            // B28: give every supported weather code its own concise, condition-specific guidance.
            // B29 only changes the card heading alignment, wind-direction wording, and temperature labels/colors.
            val weatherDescription = when (day.code) {
                0 -> "晴空少云，日照充足，适合户外活动"
                1 -> "以晴为主，云量较少，天气较舒适"
                2 -> "云晴交替，阳光时有时无"
                3 -> "天空阴沉，日照较少，体感可能偏凉"
                45 -> "空气中有雾，能见度降低，出行留意路况"
                48 -> "有雾凇或冰晶雾，能见度较低，注意道路结冰"
                51 -> "有弱毛毛雨，雨势轻微，注意防潮"
                53 -> "有中等毛毛雨，路面渐湿，外出可备雨具"
                55 -> "有较强毛毛雨，持续湿润，建议携带雨具"
                56 -> "有弱冻毛毛雨，气温接近冰点，谨防路面结冰"
                57 -> "有强冻毛毛雨，容易形成冰层，尽量减少外出"
                61 -> "有小雨，雨势较弱，出门可备雨具"
                63 -> "有中雨，路面湿滑，外出记得带伞"
                65 -> "有大雨，降雨较明显，注意积水和出行安全"
                66 -> "有弱冻雨，物体表面可能结冰，注意防滑"
                67 -> "有强冻雨，结冰风险较高，尽量避免外出"
                71 -> "有小雪，地面可能积雪，注意保暖"
                73 -> "有中雪，积雪和湿滑风险增加，出行放慢速度"
                75 -> "有大雪，可能出现明显积雪，注意交通安全"
                77 -> "有雪粒，路面可能湿滑，注意防寒防滑"
                80 -> "有弱阵雨，降雨短暂且间歇，随身备伞"
                81 -> "有中等阵雨，短时雨势较明显，注意携带雨具"
                82 -> "有强阵雨，短时降雨猛烈，尽量避开低洼积水处"
                85 -> "有弱阵雪，间歇性飘雪，注意路面湿滑"
                86 -> "有强阵雪，短时降雪明显，注意积雪和交通安全"
                95 -> "有雷暴天气，留意雷电活动，尽量避免空旷处停留"
                96 -> "有雷暴并伴弱冰雹，注意防范高处坠物和冰雹"
                99 -> "有雷暴并伴强冰雹，及时进入坚固室内避险"
                else -> "天气情况暂不明确，留意临近天气变化"
            }
            val hero = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(9))
            }
            hero.addView(weatherIconView(day.code, 58),
                LinearLayout.LayoutParams(dp(66), dp(78)).apply { gravity = Gravity.CENTER_VERTICAL })
            val mainWeather = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(cardLabel(WeatherRepository.weatherText(day.code), 30f, true))
                addView(label(weatherDescription, 14f, false, cardSecondary).apply {
                    setPadding(0, dp(4), 0, 0)
                })
            }
            hero.addView(mainWeather, LinearLayout.LayoutParams(0, -2, 1f))
            val temperatures = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(7), 0, 0, 0)
            }
            temperatures.addView(cardLabel("${day.high}°", 30f, true).apply {
                setTextColor(highTemperatureColor)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-2, -2))
            temperatures.addView(View(this).apply {
                setBackgroundColor(Color.argb(115, 218, 237, 255))
            }, LinearLayout.LayoutParams(dp(54), dp(1)).apply {
                topMargin = dp(3)
                bottomMargin = dp(3)
            })
            temperatures.addView(cardLabel("${day.low}°", 27f, true).apply {
                setTextColor(lowTemperatureColor)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-2, -2))
            hero.addView(temperatures, LinearLayout.LayoutParams(-2, -2))
            details.addView(hero)
            cardDivider(details)

            val directionText = day.windDirectionDominant?.let {
                val directions = arrayOf("北", "东北", "东", "东南", "南", "西南", "西", "西北")
                val normalized = ((it % 360.0) + 360.0) % 360.0
                directions[(normalized / 45.0).toInt() % 8]
            } ?: "暂无"
            val humidityAverage = averageOf { it.humidity.toDouble() }
            val cloudAverage = averageOf { it.cloudCover }
            val visibilityAverage = averageOf { it.visibility }
            val uvMaximum = day.uvIndexMax ?: dayHours.mapNotNull { it.uvIndex }.maxOrNull()
            val sunrise = day.sunrise.substringAfter('T').take(5)
            val sunset = day.sunset.substringAfter('T').take(5)
            val sunshineHours = day.sunshineDuration?.div(3600.0)

            fun metricCell(parent: LinearLayout, icon: String, title: String, value: String) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(3), dp(8), dp(3), dp(8))
                }
                cell.addView(cardLabel(icon, 22f), LinearLayout.LayoutParams(dp(31), -2))
                val column = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(label(title, 11f, false, cardSecondary))
                    val valueView = cardLabel(value, 16f, true).apply {
                        setPadding(0, dp(2), 0, 0)
                        setSingleLine(true)
                    }
                    valueView.text = withSmallerUnits(value)
                    addView(valueView)
                }
                cell.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
                parent.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            fun metricRow(items: List<Triple<String, String, String>>) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                items.forEachIndexed { index, item ->
                    if (index > 0) cardDivider(row, vertical = true, height = 48)
                    metricCell(row, item.first, item.second, item.third)
                }
                details.addView(row)
            }
            // Group moisture-related readings together and wind-related readings together.
            metricRow(listOf(
                Triple("💧", "相对湿度", number(humidityAverage, "%")),
                Triple("💧", "预计降水", number(day.precipitationSum, " mm", 1)),
                Triple("🌧", "降水概率", "${day.rain}%")
            ))
            cardDivider(details)
            metricRow(listOf(
                Triple("🌬", "最大风速", "${day.wind} km/h"),
                Triple("↗", "阵风·风向", "${directionText} ${number(day.windGustsMax, " km/h")}"),
                Triple("◉", "能见度", visibilityAverage?.let {
                    String.format(java.util.Locale.CHINA, "%.1f km", it / 1000.0)
                } ?: "暂无")
            ))
            cardDivider(details)
            metricRow(listOf(
                Triple("🌡", "体感温度", "${number(day.apparentLow, "°")}~${number(day.apparentHigh, "°")}"),
                Triple("☀️", "紫外线", number(uvMaximum, "")),
                Triple("☁️", "云量", number(cloudAverage, "%"))
            ))
            cardDivider(details)

            val sunRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(5), 0, dp(2))
            }
            fun weatherTimeIcon(kind: Int): View = object : View(this) {
                private val sunPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFD6A94D.toInt()
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 1.8f * resources.displayMetrics.density
                    strokeCap = android.graphics.Paint.Cap.ROUND
                    strokeJoin = android.graphics.Paint.Join.ROUND
                }
                private val horizonPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF89939D.toInt()
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 1.8f * resources.displayMetrics.density
                    strokeCap = android.graphics.Paint.Cap.ROUND
                    strokeJoin = android.graphics.Paint.Join.ROUND
                }

                private fun drawArrow(
                    canvas: android.graphics.Canvas,
                    x: Float,
                    y: Float,
                    direction: Float
                ) {
                    val length = dp(3).toFloat()
                    val halfWidth = dp(2).toFloat()
                    val tipY = y + direction * length
                    canvas.drawLine(x, y, x, tipY, sunPaint)
                    canvas.drawLine(x, tipY, x - halfWidth, tipY - direction * halfWidth, sunPaint)
                    canvas.drawLine(x, tipY, x + halfWidth, tipY - direction * halfWidth, sunPaint)
                }

                override fun onDraw(canvas: android.graphics.Canvas) {
                    super.onDraw(canvas)
                    if (kind == 2) {
                        // Sunshine duration: a clock face plus a separate sun at upper right.
                        val clockRadius = dp(8).toFloat()
                        val clockCx = width * 0.42f
                        val clockCy = height * 0.62f
                        canvas.drawCircle(clockCx, clockCy, clockRadius, horizonPaint)
                        canvas.drawLine(
                            clockCx, clockCy, clockCx, clockCy - dp(5).toFloat(), horizonPaint
                        )
                        canvas.drawLine(
                            clockCx, clockCy, clockCx + dp(5).toFloat(), clockCy + dp(2).toFloat(),
                            horizonPaint
                        )
                        val sunCx = width * 0.76f
                        val sunCy = height * 0.27f
                        val sunRadius = dp(4).toFloat()
                        canvas.drawCircle(sunCx, sunCy, sunRadius, sunPaint)
                        for (index in 0 until 8) {
                            val angle = Math.toRadians(index * 45.0)
                            val inner = sunRadius + dp(1).toFloat()
                            val outer = sunRadius + dp(3).toFloat()
                            val x1 = sunCx + kotlin.math.cos(angle).toFloat() * inner
                            val y1 = sunCy + kotlin.math.sin(angle).toFloat() * inner
                            val x2 = sunCx + kotlin.math.cos(angle).toFloat() * outer
                            val y2 = sunCy + kotlin.math.sin(angle).toFloat() * outer
                            canvas.drawLine(x1, y1, x2, y2, sunPaint)
                        }
                        return
                    }

                    val cx = width / 2f
                    val horizon = height * 0.70f
                    val radius = dp(7).toFloat()
                    val sunBounds = android.graphics.RectF(
                        cx - radius, horizon - radius, cx + radius, horizon + radius
                    )
                    // Draw only the visible upper semicircle; the horizon forms its flat base.
                    canvas.drawArc(sunBounds, 180f, -180f, false, sunPaint)
                    canvas.drawLine(
                        dp(2).toFloat(), horizon, width - dp(2).toFloat(), horizon, horizonPaint
                    )
                    val direction = if (kind == 0) -1f else 1f
                    val rayBaseY = if (kind == 0) horizon - radius - dp(2) else horizon + radius + dp(2)
                    listOf(-1f, 0f, 1f).forEach { offset ->
                        val x = cx + offset * dp(10).toFloat()
                        val baseY = rayBaseY + if (offset == 0f) 0f else direction * dp(1).toFloat()
                        drawArrow(canvas, x, baseY, direction)
                    }
                }
            }.apply {
                contentDescription = when (kind) {
                    0 -> "日出"
                    1 -> "日落"
                    else -> "日照时长"
                }
            }
            fun sunCell(kind: Int, title: String, value: String, weight: Float) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(weatherTimeIcon(kind), LinearLayout.LayoutParams(dp(31), dp(31)))
                    val column = LinearLayout(this@WeatherDetailActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(label(title, 11f, false, cardSecondary))
                        addView(cardLabel(value, 16f, true).apply {                            text = withSmallerUnits(value)
                            setPadding(0, dp(2), 0, 0)
                            setSingleLine(true)
                        })
                    }
                    addView(column)
                }
                sunRow.addView(cell, LinearLayout.LayoutParams(0, -2, weight))
            }
            sunCell(0, "日出", sunrise, 1f)
            cardDivider(sunRow, vertical = true, height = 43)
            sunCell(1, "日落", sunset, 1f)
            cardDivider(sunRow, vertical = true, height = 43)
            sunCell(2, "日照时长", number(sunshineHours, " 小时", 1), 1.15f)
            details.addView(sunRow)
            if (!combinedLayout) content.addView(details)

            // B24: only add information that is not already present in the main card.
            // Pressure and dew point are daily averages from the selected date's hourly data.
            val pressureAverage = averageOf { it.surfacePressure }
            val dewPointAverage = averageOf { it.dewPoint }
            val subcardTextColor = cardPrimary
            val subcardSecondary = cardSecondary
            val subcard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(9), dp(12), dp(9))
                background = GradientDrawable().apply {
                    setColor(Color.argb(sharedCardAlpha * 255 / 100, Color.red(sharedCardColor),
                        Color.green(sharedCardColor), Color.blue(sharedCardColor)))
                    cornerRadius = dp(15).toFloat()
                    setStroke(dp(1), Color.argb(150, Color.red(sharedCardColor),
                        Color.green(sharedCardColor), Color.blue(sharedCardColor)))
                }
            }
            fun addSubcardMetric(icon: String, title: String, value: Double?, unit: String) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(5), dp(1), dp(5), dp(1))
                }
                val headingRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(label(icon, 17f, color = subcardTextColor))
                    addView(label(title, 12f, true, subcardSecondary).apply {
                        setPadding(dp(5), 0, 0, 0)
                    })
                }
                cell.addView(headingRow)
                val valueRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(22), dp(3), 0, 0)
                }
                val valueText = value?.let {
                    String.format(java.util.Locale.CHINA, "%.1f", it)
                } ?: "暂无"
                valueRow.addView(label(valueText, 23f, true, subcardTextColor).apply {
                    setSingleLine(true)
                })
                if (value != null) {
                    valueRow.addView(label(unit, 11f, false, subcardSecondary).apply {
                        setSingleLine(true)
                        setPadding(dp(3), dp(5), 0, 0)
                    })
                }
                cell.addView(valueRow)
                subcard.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            addSubcardMetric("◉", "气压", pressureAverage, "hPa")
            cardDivider(subcard, vertical = true, height = 42)
            addSubcardMetric("♨", "露点温度", dewPointAverage, "°C")
            if (!combinedLayout) {
                content.addView(subcard, LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(9)
                    bottomMargin = dp(3)
                })
            }

            if (!combinedLayout) {
                hourlySectionAnchor = addSectionDivider()
                val hourHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                    addView(label("24小时天气", 12f, false, sectionTitleColor),
                        LinearLayout.LayoutParams(0, -2, 1f))
                    addView(actionButton("合并") {
                        mergeEntrySection = WeatherPageSettingsActivity.SECTION_HOURLY
                        combinedLayout = true
                        pendingSectionTopScroll = WeatherPageSettingsActivity.SECTION_FORECAST
                        render()
                    }.apply {
                        minHeight = dp(30)
                        setPadding(dp(10), 0, dp(10), 0)
                    }, LinearLayout.LayoutParams(-2, dp(30)))
                }
                content.addView(hourHeader)
            }
            // B39: normalize the selected day's hourly records into one chronological
            // 00:00–23:00 sequence. Keeping the hour number alongside each record
            // makes midnight a real first entry and prevents slider/index drift.
            val hours = WeatherRepository.dayHours(data, day.date)
                .mapNotNull { hour ->
                    val hourNumber = hour.time.substringAfter('T').take(2).toIntOrNull()
                    if (hourNumber != null && hourNumber in 0..23) hourNumber to hour else null
                }
                .distinctBy { it.first }
                .sortedBy { it.first }
                .map { it.second }
                .toMutableList()
            val showCrossDayMidnight = PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(WeatherPageSettingsActivity.PREF_SHOW_CROSS_DAY_MIDNIGHT, false)
            val nextMidnightHour = if (showCrossDayMidnight &&
                hours.any { it.time.substringAfter('T').take(2) == "23" }
            ) {
                nextWeatherDate(day.date)?.let { nextDate ->
                    data.hours.firstOrNull { it.time == "${nextDate}T00:00" }
                }
            } else null
            if (nextMidnightHour != null) hours.add(nextMidnightHour)
            if (hours.isEmpty()) {
                content.addView(label("暂无逐小时数据", 13f, color = secondaryText))
            } else {
                val systemCalendar = java.util.Calendar.getInstance(
                    java.util.TimeZone.getTimeZone("Asia/Shanghai")
                )
                val currentHour = if (day.date == WeatherRepository.todayDate())
                    systemCalendar.get(java.util.Calendar.HOUR_OF_DAY).coerceIn(0, 23) else 0
                val rememberedClock = selectedHourlyTime?.substringAfter('T')?.take(5)
                val rememberedIndex = rememberedClock?.let { clock ->
                    val wasCrossDay = selectedHourlyDate != null &&
                        selectedHourlyTime?.substringBefore('T') != selectedHourlyDate
                    val targetDate = if (wasCrossDay) nextWeatherDate(day.date) ?: day.date else day.date
                    val preferred = hours.indexOfFirst { it.time == "${targetDate}T${clock}" }
                    if (preferred >= 0) preferred else {
                        hours.indexOfFirst { it.time == "${day.date}T${clock}" }
                    }
                }?.takeIf { it >= 0 }
                val targetHour = rememberedClock?.take(2)?.toIntOrNull() ?: currentHour
                var selectedIndex = rememberedIndex ?: hours.indices.minByOrNull { index ->
                    val hour = hours[index].time.substringAfter('T').take(2).toIntOrNull() ?: 0
                    kotlin.math.abs(hour - targetHour)
                } ?: 0
                val strip = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    clipChildren = false
                    clipToPadding = false
                }
                val scroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    clipToPadding = false
                    addView(strip)
                }
                hourlyScrollView = scroll
                val timeline = SeekBar(this).apply {
                    max = if (nextMidnightHour != null) 24 else 23
                    progress = if (nextMidnightHour != null &&
                        hours[selectedIndex].time == nextMidnightHour.time) 24
                    else (hours[selectedIndex].time.substringAfter('T').take(2).toIntOrNull() ?: 0)
                        .coerceIn(0, 23)
                    progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(55, 145, 104))
                    thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(55, 145, 104))
                }
                // Draw each hour label at the exact horizontal position of the
                // corresponding SeekBar thumb, using the SeekBar's real inner track.
                val ticks = object : View(this) {
                    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = secondaryText
                        textAlign = Paint.Align.CENTER
                        textSize = dp(8).toFloat()
                    }
                    override fun onDraw(canvas: Canvas) {
                        super.onDraw(canvas)
                        tickPaint.color = secondaryText
                        val fm = tickPaint.fontMetrics
                        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
                        val trackLeft = timeline.paddingLeft.toFloat()
                        val trackWidth = (timeline.width - timeline.paddingLeft - timeline.paddingRight)
                            .coerceAtLeast(0).toFloat()
                        val last = if (nextMidnightHour != null) 24 else 23
                        for (hour in 0..last) {
                            val x = trackLeft + trackWidth * hour / last.toFloat()
                            val text = if (hour == 24) "00" else hour.toString().padStart(2, '0')
                            canvas.drawText(text, x, baseline, tickPaint)
                        }
                    }
                }
                val timelineFrame = FrameLayout(this)
                val timelineBubble = label("", 11f, true, Color.WHITE).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(7).toFloat()
                        setColor(Color.rgb(55, 145, 104))
                    }
                    visibility = View.GONE
                }
                timelineFrame.addView(timeline, FrameLayout.LayoutParams(-1, dp(34), Gravity.BOTTOM))
                timelineFrame.addView(timelineBubble, FrameLayout.LayoutParams(-2, dp(23), Gravity.TOP or Gravity.START))
                fun updateTimelineBubble(progress: Int) {
                    timelineBubble.text = if (progress == 24 && nextMidnightHour != null) {
                        "次日 00:00"
                    } else {
                        String.format(java.util.Locale.CHINA, "%02d:00", progress.coerceIn(0, 23))
                    }
                    timelineBubble.post {
                        val available = (timeline.width - timeline.paddingLeft - timeline.paddingRight).coerceAtLeast(0)
                        val fraction = if (timeline.max > 0) progress.toFloat() / timeline.max else 0f
                        val thumbX = timeline.x + timeline.paddingLeft + available * fraction
                        val left = (thumbX - timelineBubble.width / 2f)
                            .coerceIn(0f, (timelineFrame.width - timelineBubble.width).coerceAtLeast(0).toFloat())
                        timelineBubble.translationX = left
                    }
                }
                val detail = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(13), dp(9), dp(13), dp(5))
                    background = HourBubbleDrawable(
                        Color.argb(sharedCardAlpha * 255 / 100, Color.red(sharedCardColor),
                            Color.green(sharedCardColor), Color.blue(sharedCardColor)),
                        Color.argb(150, Color.red(sharedCardColor),
                            Color.green(sharedCardColor), Color.blue(sharedCardColor)),
                        dp(12).toFloat(), dp(13).toFloat(), dp(17).toFloat()
                    )
                    elevation = dp(2).toFloat()
                }
                fun renderDetail(hour: WeatherHour) {
                    detail.removeAllViews()
                    val time = hour.time.substringAfter('T').take(5)
                    val weatherHeader = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    weatherHeader.addView(weatherIconView(hour.code, 27),
                        LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(7) })
                    weatherHeader.addView(label(
                        "$time  " + WeatherRepository.weatherText(hour.code),
                        17f, true, cardPrimary
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                        maxLines = 2
                        setSingleLine(false)
                        includeFontPadding = false
                    })
                    detail.addView(weatherHeader, LinearLayout.LayoutParams(-1, -2))
                    detail.addView(View(this).apply {
                        setBackgroundColor(Color.argb(90, Color.red(cardPrimary), Color.green(cardPrimary), Color.blue(cardPrimary)))
                    }, LinearLayout.LayoutParams(-1, dp(1)).apply {
                        topMargin = dp(4); bottomMargin = dp(3)
                    })
                    val direction = hour.windDirection?.let {
                        val names = arrayOf("北", "东北", "东", "东南", "南", "西南", "西", "西北")
                        val angle = ((it % 360.0) + 360.0) % 360.0
                        it.toInt().toString() + "° " + names[(angle / 45.0).toInt() % 8]
                    } ?: "暂无"
                    val pairs = listOf(
                        ("气温：" + hour.temperature + "°C") to ("体感：" + formatHourValue(hour.apparentTemperature, "°C")),
                        ("湿度：" + hour.humidity + "%") to ("降水概率：" + hour.rain + "%"),
                        ("降水量：" + formatHourValue(hour.precipitation, " mm", 1)) to ("风速：" + hour.wind + " km/h"),
                        ("风向：" + direction) to ("阵风：" + formatHourValue(hour.windGusts, " km/h")),
                        ("紫外线：" + formatHourValue(hour.uvIndex, "", 1)) to ("云量：" + formatHourValue(hour.cloudCover, "%")),
                        ("能见度：" + (hour.visibility?.let { String.format(java.util.Locale.CHINA, "%.1f km", it / 1000.0) } ?: "暂无")) to
                            ("气压：" + formatHourValue(hour.surfacePressure, " hPa", 1)),
                        ("露点：" + formatHourValue(hour.dewPoint, "°C", 1)) to ""
                    )
                    pairs.forEach { pair ->
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                        }
                        listOf(pair.first, pair.second).forEach { value ->
                            row.addView(label(value, 13.5f, color = cardPrimary).apply {
                                setPadding(dp(2), dp(2), dp(2), dp(2))
                                setSingleLine(true)
                            }, LinearLayout.LayoutParams(0, -2, 1f))
                        }
                        detail.addView(row)
                    }
                }
                // Programmatic initial positioning must not be interpreted as a
                // user swipe. Otherwise intermediate scroll callbacks can replace the
                // requested current hour with whichever card happens to pass the center.
                var restoringHourlyScroll = false
                fun center(index: Int, smooth: Boolean = true) {
                    if (index !in hours.indices || scroll.width <= 0) return
                    val child = strip.getChildAt(index)
                    val targetX = (child.left + child.width / 2 - scroll.width / 2).coerceAtLeast(0)
                    if (smooth) scroll.smoothScrollTo(targetX, 0) else scroll.scrollTo(targetX, 0)
                }
                var spiralClock: SpiralWeatherClockView? = null
                fun select(index: Int, recenter: Boolean, remember: Boolean = true) {
                    if (index !in hours.indices) return
                    selectedIndex = index
                    selectedHourlyDate = day.date
                    selectedHourlyTime = hours[index].time
                    if (remember) {
                        PreferenceManager.getDefaultSharedPreferences(this)
                            .edit()
                            .putString(PREF_LAST_HOURLY_TIME, hours[index].time.substringAfter('T').take(5))
                            .apply()
                    }
                    spiralClock?.setSelectedIndex(index)
                    for (i in hours.indices) {
                        (strip.getChildAt(i) as? LinearLayout)?.background = GradientDrawable().apply {
                            setColor(if (i == index) selectedCardColor else cardColor)
                            cornerRadius = dp(12).toFloat()
                            setStroke(dp(1), if (i == index) Color.rgb(74, 145, 190) else cardStroke)
                        }
                    }
                    val timelinePosition = if (nextMidnightHour != null &&
                        hours[index].time == nextMidnightHour.time) 24
                    else (hours[index].time.substringAfter('T').take(2).toIntOrNull() ?: 0)
                        .coerceIn(0, 23)
                    if (timeline.progress != timelinePosition) timeline.progress = timelinePosition
                    updateTimelineBubble(timelinePosition)
                    renderDetail(hours[index])
                    mergedHourTimeView?.text = if (hours[index].time.substring(0, 10) != day.date) {
                        "次日 0时"
                    } else {
                        "${hours[index].time.substringAfter('T').take(2).toIntOrNull() ?: 0}时"
                    }
                    mergedHourWeatherView?.text = WeatherRepository.weatherText(hours[index].code)
                    mergedHourTemperatureView?.text = "${hours[index].temperature}°"
                    if (recenter) center(index)
                }
                spiralClock = SpiralWeatherClockView(
                    this, hours, selectedIndex, day.date, nextMidnightHour, darkTheme
                ) { index ->
                    select(index, true)
                }.also {
                    activeSpiralClock = it
                }
                hours.forEachIndexed { index, hour ->
                    // B40: restore content-sized hourly cards and the original
                    // inner spacing; each card wraps its own weather content.
                    val item = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        background = GradientDrawable().apply {
                            setColor(if (index == selectedIndex) selectedCardColor else cardColor)
                            cornerRadius = dp(11).toFloat()
                            setStroke(dp(1), if (index == selectedIndex) Color.rgb(74, 145, 190) else cardStroke)
                        }
                        addView(label(hour.time.substringAfter('T').take(5), 10f))
                        addView(weatherIconView(hour.code, 25).apply {
                            setPadding(0, dp(4), 0, dp(4))
                        }, LinearLayout.LayoutParams(dp(32), dp(32)))
                        addView(label(hour.temperature.toString() + "°", 14f, true))
                        addView(label("雨" + hour.rain + "%", 9f, color = secondaryText))
                        addView(label("风" + hour.wind, 9f, color = secondaryText))
                        setOnClickListener { select(index, true) }
                    }
                    strip.addView(item, LinearLayout.LayoutParams(-2, -2).apply {
                        marginStart = dp(4); marginEnd = dp(4)
                    })
                }
                // Compact, consistent spacing. The timeline and its real-position
                // tick labels sit between the spiral and the horizontal hour cards.
                content.addView(spiralClock, LinearLayout.LayoutParams(-1, dp(320)).apply {
                    topMargin = if (combinedLayout) -dp(20) else -dp(10)
                    bottomMargin = dp(3)
                })
                content.addView(timelineFrame, LinearLayout.LayoutParams(-1, dp(52)))
                content.addView(ticks, LinearLayout.LayoutParams(-1, dp(15)).apply {
                    bottomMargin = dp(4)
                })
                content.addView(scroll, LinearLayout.LayoutParams(-1, -2))
                // No margin: the detailed card directly touches the hourly-card strip.
                content.addView(detail, LinearLayout.LayoutParams(-1, -2))
                timeline.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) {
                            val index = if (progress == 24 && nextMidnightHour != null) {
                                hours.indexOfFirst { it.time == nextMidnightHour.time }
                            } else {
                                val wantedTime = "${day.date}T" + progress.coerceIn(0, 23)
                                    .toString().padStart(2, '0') + ":00"
                                hours.indexOfFirst { it.time == wantedTime }
                            }
                            if (index >= 0) select(index, true)
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {
                        timelineBubble.visibility = View.VISIBLE
                        updateTimelineBubble(timeline.progress)
                    }
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        timelineBubble.visibility = View.GONE
                    }
                })
                val snapAfterFling = Runnable { center(selectedIndex) }
                // Ignore scroll callbacks while restoring a saved or initial position.
                // Only real user-driven scrolling may change the selected hour.
                scroll.setOnScrollChangeListener { _, scrollX, _, _, _ ->
                    if (restoringHourlyScroll) return@setOnScrollChangeListener
                    val centerX = scrollX + scroll.width / 2
                    var nearest = selectedIndex
                    var distance = Int.MAX_VALUE
                    for (i in hours.indices) {
                        val child = strip.getChildAt(i)
                        val d = kotlin.math.abs(child.left + child.width / 2 - centerX)
                        if (d < distance) { distance = d; nearest = i }
                    }
                    if (nearest != selectedIndex) select(nearest, false)
                    // Wait until the native fling settles, then center the nearest card.
                    scroll.removeCallbacks(snapAfterFling)
                    scroll.postDelayed(snapAfterFling, 180)
                }
                var touchStartX = 0f
                var touchStartY = 0f
                val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
                scroll.setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            touchStartX = event.x
                            touchStartY = event.y
                            // HorizontalScrollView's native OverScroller is interrupted
                            // by a new touch, allowing an immediate user-controlled stop.
                            scroll.removeCallbacks(snapAfterFling)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = kotlin.math.abs(event.x - touchStartX)
                            val dy = kotlin.math.abs(event.y - touchStartY)
                            // Let the horizontal hour strip own a horizontal finger
                            // gesture, while preserving the page's vertical scrolling.
                            if (dx > touchSlop && dx > dy) {
                                view.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                            // Scroll-change debounce performs the snap only after native fling settles.
                            // Avoid scheduling a premature snap while momentum is still active.
                        }
                    }
                    false
                }
                scroll.post {
                    // Size the invisible end spacers from the actual end-card
                    // widths, so the first and last real cards can sit exactly
                    // on the viewport center just like every card in between.
                    val firstWidth = strip.getChildAt(0)?.width ?: 0
                    val lastWidth = strip.getChildAt(strip.childCount - 1)?.width ?: 0
                    val leftSpace = ((scroll.width - firstWidth) / 2).coerceAtLeast(0)
                    val rightSpace = ((scroll.width - lastWidth) / 2).coerceAtLeast(0)
                    strip.setPadding(leftSpace, 0, rightSpace, 0)
                    strip.requestLayout()
                    // Wait for padding-induced child re-layout before calculating the
                    // center offset; otherwise the leading spacer shifts the target card.
                    strip.post {
                    val savedScrollX = pendingHourlyScrollX
                    pendingHourlyScrollX = null
                    if (savedScrollX != null) {
                        // Rebuild the selected-hour header, timeline and detail card
                        // independently from restoring the strip's exact scroll offset.
                        select(selectedIndex, false, remember = false)
                        val maxScroll = (strip.width - scroll.width).coerceAtLeast(0)
                        restoringHourlyScroll = true
                        scroll.scrollTo(savedScrollX.coerceIn(0, maxScroll), 0)
                        scroll.post { restoringHourlyScroll = false }
                    } else {
                        // Set the requested hour and center it without an animated
                        // intermediate path. The scroll listener stays suppressed until
                        // the layout has settled, so it cannot overwrite 17:00 with 14:00.
                        restoringHourlyScroll = true
                        select(selectedIndex, false, remember = false)
                        center(selectedIndex, smooth = false)
                        scroll.post { restoringHourlyScroll = false }
                    }
                    }
                }
            }
        } else {
            content.addView(label("未来七天天气数据暂不完整", 13f, color = secondaryText))
        }

        restorePagePositionAfterRender(previousScrollY)
    }

    override fun onDestroy() {
        unregisterTimeTickReceiver()
        activeSpiralClock = null
        staleRunnable?.let { refreshHandler.removeCallbacks(it) }
        midnightCheckRunnable?.let { refreshHandler.removeCallbacks(it) }
        refreshHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val PREF_LAST_HOURLY_TIME = "weather_last_selected_hour"
        const val EXTRA_DATE = "weather_selected_date"
        const val EXTRA_FROM_WIDGET = "weather_opened_from_widget"
        const val EXTRA_FROM_DESKTOP_SHORTCUT = "weather_from_desktop_shortcut"
    }
}

/**
 * B39: all 24 hourly weather icons, including 00:00, on a constant-pitch
 * Archimedean spiral. Twelve rays are spaced evenly at 30-degree intervals.
 * Hour 00 starts partway out on the 12 o'clock ray; each later hour advances
 * clockwise to the next ray while the spiral radius grows at a constant rate.
 */
private class SpiralWeatherClockView(
    context: android.content.Context,
    hours: List<WeatherHour>,
    selected: Int,
    private val baseDate: String,
    private val nextDayMidnight: WeatherHour?,
    private val darkTheme: Boolean,
    private val onHourSelected: (Int) -> Unit
) : View(context) {
    private val entries = hours.mapIndexedNotNull { index, hour ->
        val hourNumber = hour.time.substringAfter('T').take(2).toIntOrNull()
        when {
            hour.time.startsWith("${baseDate}T") && hourNumber != null && hourNumber in 0..23 -> index to hour
            nextDayMidnight != null && hour.time == nextDayMidnight.time -> index to hour
            else -> null
        }
    }
    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density
    private var selectedIndex = entries.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(132, 108, 202)
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.GRAY
        alpha = 105
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(3f), dp(5f)), 0f)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(22f)
    }
    private val selectedGlowOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(167, 139, 250)
        alpha = 18
    }
    private val selectedGlowInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(167, 139, 250)
        alpha = 34
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(167, 139, 250)
        alpha = 42
    }
    private val selectedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = Color.rgb(167, 139, 250)
        alpha = 170
    }
    private val currentTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.8f)
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(229, 57, 53)
    }
    private val currentTimeTipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(229, 57, 53)
    }
    private val points = mutableListOf<android.graphics.PointF>()
    private var nextMidnightPoint: android.graphics.PointF? = null

    init {
        isClickable = true
        contentDescription = "螺旋天气钟，点击天气图标查看对应时刻"
    }

    fun setSelectedIndex(index: Int) {
        val displayIndex = entries.indexOfFirst { it.first == index }
        if (displayIndex >= 0 && selectedIndex != displayIndex) {
            selectedIndex = displayIndex
            invalidate()
        }
    }

    private fun hourOf(hour: WeatherHour): Int =
        if (nextDayMidnight != null && hour.time == nextDayMidnight.time) 24
        else (hour.time.substringAfter('T').take(2).toIntOrNull() ?: 0).coerceIn(0, 23)

    private fun spiralRadius(hourProgress: Float, outer: Float): Float {
        // B39: uniformly enlarge the complete Archimedean spiral by 10%.
        // Both icon nodes and the sampled curve use this exact same function,
        // preserving the constant pitch and the 30-degree hourly progression.
        val spiralScale = 1.10f
        val startRadius = outer * 0.34f
        val pitchPerTurn = outer * 0.29454545f
        return (startRadius + pitchPerTurn * (hourProgress / 12f)) * spiralScale
    }

    private fun buildPoints(cx: Float, cy: Float, outer: Float) {
        points.clear()
        entries.forEach { (_, hour) ->
            val h = hourOf(hour)
            // Hour 00 is on the vertical 12 o'clock ray; every next hour
            // advances 30° clockwise along the same Archimedean spiral.
            val angle = Math.toRadians((-90.0 + h * 30.0))
            val radius = spiralRadius(h.toFloat(), outer)
            points.add(android.graphics.PointF(
                cx + (kotlin.math.cos(angle) * radius).toFloat(),
                cy + (kotlin.math.sin(angle) * radius).toFloat()
            ))
        }
        nextMidnightPoint = if (nextDayMidnight != null &&
            entries.any { hourOf(it.second) == 23 }
        ) {
            val angle = Math.toRadians(-90.0 + 24.0 * 30.0)
            val radius = spiralRadius(24f, outer)
            android.graphics.PointF(
                cx + (kotlin.math.cos(angle) * radius).toFloat(),
                cy + (kotlin.math.sin(angle) * radius).toFloat()
            )
        } else null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        if (side <= 0f || entries.isEmpty()) return
        val cx = width / 2f
        val cy = height / 2f
        val outer = side / 2f - dp(25f)
        if (outer <= dp(35f)) return
        buildPoints(cx, cy, outer)

        // Twelve equally spaced rays form the clock's angular scaffold.
        // They are deliberately subtle so the weather icons remain dominant.
        val spokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(0.7f)
            color = Color.GRAY
            alpha = 42
        }
        for (i in 0 until 12) {
            val angle = Math.toRadians(-90.0 + i * 30.0)
            canvas.drawLine(
                cx, cy,
                cx + (kotlin.math.cos(angle) * outer).toFloat(),
                cy + (kotlin.math.sin(angle) * outer).toFloat(),
                spokePaint
            )
        }

        // Draw the actual Archimedean curve, sampled densely; icon nodes are
        // placed at its intersections with the twelve 30-degree rays.
        if (points.size >= 2) {
            val firstHour = hourOf(entries.first().second)
            val lastHour = if (nextMidnightPoint != null) 24 else hourOf(entries.last().second)
            val totalDegrees = ((lastHour - firstHour) * 30).coerceAtLeast(0)
            val samples = (totalDegrees / 5).coerceAtLeast(1)
            val path = Path()
            for (step in 0..samples) {
                val progress = step.toFloat() / samples
                val angleDegrees = -90.0 + totalDegrees * progress
                val turns = (angleDegrees + 90.0) / 360.0
                val radius = spiralRadius(turns.toFloat() * 12f, outer)
                val angle = Math.toRadians(angleDegrees)
                val x = cx + (kotlin.math.cos(angle) * radius).toFloat()
                val y = cy + (kotlin.math.sin(angle) * radius).toFloat()
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
        }

        // Current-time hand follows the device's local system clock, moving
        // between hourly icons at minute precision without changing selection.
        // ACTION_TIME_TICK redraws only this view while the activity is visible.
        val clock = java.util.Calendar.getInstance()
        val hourProgress = clock.get(java.util.Calendar.HOUR_OF_DAY) +
            clock.get(java.util.Calendar.MINUTE) / 60f
        val angle = Math.toRadians(-90.0 + hourProgress * 30.0)
        val handRadius = spiralRadius(hourProgress, outer)
        val handX = cx + (kotlin.math.cos(angle) * handRadius)
        val handY = cy + (kotlin.math.sin(angle) * handRadius)
        canvas.drawLine(cx, cy, handX.toFloat(), handY.toFloat(), currentTimePaint)
        canvas.drawCircle(handX.toFloat(), handY.toFloat(), dp(3.4f), currentTimeTipPaint)

        val fm = iconPaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) / 2f
        entries.forEachIndexed { index, entry ->
            val hour = entry.second
            val point = points[index]
            val selected = index == selectedIndex
            if (selected) {
                // Soft lavender halo and a subtle ring identify the user's selected hour.
                // The red time ray remains an independent marker of the real current time.
                canvas.drawCircle(point.x, point.y, dp(25f), selectedGlowOuterPaint)
                canvas.drawCircle(point.x, point.y, dp(22f), selectedGlowInnerPaint)
                canvas.drawCircle(point.x, point.y, dp(19f), selectedPaint)
                canvas.drawCircle(point.x, point.y, dp(20f), selectedRingPaint)
            }
            val iconSize = dp(if (selected) 28f else 23f)
            val iconBitmap = WeatherIconRenderer.bitmap(context, hour.code, iconSize.toInt(), darkTheme)
            val iconRect = RectF(
                point.x - iconSize / 2f,
                point.y - iconSize / 2f,
                point.x + iconSize / 2f,
                point.y + iconSize / 2f
            )
            canvas.drawBitmap(iconBitmap, null, iconRect, null)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            if (points.size != entries.size) {
                val side = minOf(width, height).toFloat()
                buildPoints(width / 2f, height / 2f, side / 2f - dp(25f))
            }
            var nearest = -1
            var nearestDistance = Float.MAX_VALUE
            points.forEachIndexed { index, point ->
                val distance = Math.hypot(
                    (event.x - point.x).toDouble(),
                    (event.y - point.y).toDouble()
                ).toFloat()
                if (distance < nearestDistance) {
                    nearestDistance = distance
                    nearest = index
                }
            }
            if (nearest >= 0 && nearestDistance <= dp(27f)) {
                selectedIndex = nearest
                invalidate()
                onHourSelected(entries[nearest].first)
                performClick()
                return true
            }
        }
        return event.actionMasked == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** Integrated speech-bubble outline for the selected-hour information panel. */
private class HourBubbleDrawable(
    private val fillColor: Int,
    private val outlineColor: Int,
    private val radius: Float,
    private val pointerHeight: Float,
    private val pointerHalfWidth: Float
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor; style = Paint.Style.FILL }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = outlineColor; style = Paint.Style.STROKE; strokeWidth = 1f
    }
    override fun draw(canvas: Canvas) {
        val b = RectF(bounds)
        val c = b.centerX()
        val t = b.top + pointerHeight
        val r = radius.coerceAtMost(b.width() / 2f)
        val p = Path().apply {
            moveTo(b.left + r, t)
            lineTo(c - pointerHalfWidth, t)
            lineTo(c, b.top)
            lineTo(c + pointerHalfWidth, t)
            lineTo(b.right - r, t)
            quadTo(b.right, t, b.right, t + r)
            lineTo(b.right, b.bottom - r)
            quadTo(b.right, b.bottom, b.right - r, b.bottom)
            lineTo(b.left + r, b.bottom)
            quadTo(b.left, b.bottom, b.left, b.bottom - r)
            lineTo(b.left, t + r)
            quadTo(b.left, t, b.left + r, t)
            close()
        }
        canvas.drawPath(p, fill)
        canvas.drawPath(p, outline)
    }
    override fun setAlpha(alpha: Int) { fill.alpha = alpha; outline.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: android.graphics.ColorFilter?) {
        fill.colorFilter = filter; outline.colorFilter = filter; invalidateSelf()
    }
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


/**
 * A lightweight wrapping container for the weather page's city chips.
 * It avoids horizontal scrolling and lets long city names wrap within the
 * available screen width without adding a third-party layout dependency.
 */
private class CityFlowLayout(context: android.content.Context) : ViewGroup(context) {
    var horizontalSpacing: Int = 0
    var verticalSpacing: Int = 0
    var automaticPacking: Boolean = true

    private fun lines(available: Int): List<List<View>> {
        val pending = (0 until childCount).map { getChildAt(it) }
            .filter { it.visibility != View.GONE }.toMutableList()
        val result = mutableListOf<List<View>>()
        while (pending.isNotEmpty()) {
            val line = mutableListOf<View>()
            val first = pending.removeAt(0)
            line.add(first)
            val firstLp = first.layoutParams as ViewGroup.MarginLayoutParams
            var used = first.measuredWidth + firstLp.leftMargin + firstLp.rightMargin
            while (pending.isNotEmpty()) {
                val candidateIndex = if (automaticPacking) {
                    pending.indexOfFirst { child ->
                        val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                        used + horizontalSpacing + child.measuredWidth + lp.leftMargin + lp.rightMargin <= available
                    }
                } else {
                    val child = pending.first()
                    val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                    if (used + horizontalSpacing + child.measuredWidth + lp.leftMargin + lp.rightMargin <= available) 0 else -1
                }
                if (candidateIndex < 0) break
                val child = pending.removeAt(candidateIndex)
                val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                used += horizontalSpacing + child.measuredWidth + lp.leftMargin + lp.rightMargin
                line.add(child)
            }
            result.add(line)
        }
        return result
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val available = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val lp = child.layoutParams as ViewGroup.MarginLayoutParams
            val childWidthSpec = MeasureSpec.makeMeasureSpec(
                (available - lp.leftMargin - lp.rightMargin).coerceAtLeast(0), MeasureSpec.AT_MOST
            )
            val childHeightSpec = getChildMeasureSpec(
                heightMeasureSpec, paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin, lp.height
            )
            child.measure(childWidthSpec, childHeightSpec)
        }
        val rows = lines(available)
        var totalHeight = paddingTop + paddingBottom
        rows.forEachIndexed { index, line ->
            totalHeight += line.maxOfOrNull { child ->
                val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                child.measuredHeight + lp.topMargin + lp.bottomMargin
            } ?: 0
            if (index < rows.lastIndex) totalHeight += verticalSpacing
        }
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(totalHeight, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val available = (right - left - paddingLeft - paddingRight).coerceAtLeast(0)
        var y = paddingTop
        lines(available).forEach { line ->
            val lineHeight = line.maxOfOrNull { child ->
                val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                child.measuredHeight + lp.topMargin + lp.bottomMargin
            } ?: 0
            var x = paddingLeft
            line.forEach { child ->
                val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                x += lp.leftMargin
                child.layout(x, y + lp.topMargin, x + child.measuredWidth, y + lp.topMargin + child.measuredHeight)
                x += child.measuredWidth + lp.rightMargin + horizontalSpacing
            }
            y += lineHeight + verticalSpacing
        }
    }

    override fun generateDefaultLayoutParams(): ViewGroup.LayoutParams =
        ViewGroup.MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    override fun generateLayoutParams(attrs: android.util.AttributeSet?): ViewGroup.LayoutParams =
        ViewGroup.MarginLayoutParams(context, attrs)
    override fun generateLayoutParams(p: ViewGroup.LayoutParams): ViewGroup.LayoutParams =
        ViewGroup.MarginLayoutParams(p)
    override fun checkLayoutParams(p: ViewGroup.LayoutParams): Boolean = p is ViewGroup.MarginLayoutParams
}