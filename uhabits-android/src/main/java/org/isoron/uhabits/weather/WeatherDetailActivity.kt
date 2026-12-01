package org.isoron.uhabits.weather

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.R
import org.isoron.uhabits.utils.StyledResources

class WeatherDetailActivity : AppCompatActivity() {
    private var snapshot: WeatherSnapshot? = null
    private var selectedDate: String? = null
    private var selectedCity: WeatherCity? = null
    private lateinit var content: LinearLayout
    private var darkTheme = false
    private var isRefreshing = false
    private var refreshStartedAt = 0L
    private var embeddedRefreshing = false
    private var embeddedReceiverRegistered = false
    private var updateTimeRunnable: Runnable? = null
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val embeddedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            embeddedRefreshing = intent?.getBooleanExtra(
                WeatherWidgetProvider.EXTRA_EMBEDDED_REFRESHING, false
            ) ?: false
            render()
        }
    }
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
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(pageBackground)
        }
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
        openInitialCity()
    }

    override fun onResume() {
        super.onResume()
        if (!embeddedReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                embeddedReceiver,
                IntentFilter(WeatherWidgetProvider.ACTION_EMBEDDED_INVALIDATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            embeddedReceiverRegistered = true
        }
        // Settings are shared with the launcher widget; re-read them on return.
        if (::content.isInitialized) render()
    }

    override fun onPause() {
        updateTimeRunnable?.let { refreshHandler.removeCallbacks(it) }
        updateTimeRunnable = null
        if (embeddedReceiverRegistered) {
            unregisterReceiver(embeddedReceiver)
            embeddedReceiverRegistered = false
        }
        super.onPause()
    }

    override fun onDestroy() {
        updateTimeRunnable?.let { refreshHandler.removeCallbacks(it) }
        refreshHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        selectedDate = null
        openInitialCity()
    }

    private fun openInitialCity() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val auto = prefs.getString(
            WeatherWidgetSettingsActivity.PREF_LOCATION_MODE,
            WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
        ) == WeatherWidgetSettingsActivity.LOCATION_MODE_AUTO
        if (auto) {
            selectedCity = null
            snapshot = null
            render()
            fetchCurrentLocation()
        } else {
            val city = WeatherCityStore.cities(this).firstOrNull {
                it.name == WeatherCityStore.selectedName(this)
            } ?: WeatherCityStore.manualDefault(this)
            chooseCity(city)
        }
    }

    private fun label(text: String, size: Float = 14f, bold: Boolean = false, color: Int = primaryText): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = false
        }

    private fun section(title: String) {
        content.addView(label(title, 17f, true).apply {
            setPadding(0, dp(18), 0, dp(9))
        })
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

    private fun chooseCity(city: WeatherCity) {
        isRefreshing = false
        selectedCity = city
        WeatherCityStore.select(this, city)
        selectedDate = null
        // Show this city's saved forecast immediately. Opening the page does not
        // automatically request the network unless the page option is enabled.
        snapshot = WeatherRepository.loadForCity(this, city)
        render()
        val autoUpdateOnOpen = PreferenceManager.getDefaultSharedPreferences(this)
            .getBoolean(WeatherPageSettingsActivity.PREF_AUTO_UPDATE_ON_OPEN, false)
        if (autoUpdateOnOpen || snapshot == null) refreshCity(city)
    }

    private fun refreshCity(city: WeatherCity, manual: Boolean = false) {
        val previousFetchedAt = snapshot?.fetchedAt ?: 0L
        if (manual) {
            isRefreshing = true
            refreshStartedAt = System.currentTimeMillis()
            render()
        }
        WeatherRepository.fetchForCity(this, city) { fresh ->
            runOnUiThread {
                if (selectedCity == city) {
                    val succeeded = fresh != null && fresh.fetchedAt > previousFetchedAt
                    if (succeeded) snapshot = fresh
                    if (manual) finishManualRefresh(succeeded)
                    else if (fresh != null) {
                        snapshot = fresh
                        render()
                    }
                }
            }
        }
    }

    private fun manualRefresh() {
        val city = selectedCity
        if (city != null) {
            refreshCity(city, manual = true)
            return
        }
        val hasLocationPermission =
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasLocationPermission) {
            Toast.makeText(this, "请先在天气设置中开启自动定位并授予定位权限", Toast.LENGTH_LONG).show()
            return
        }
        val previousFetchedAt = snapshot?.fetchedAt ?: 0L
        isRefreshing = true
        refreshStartedAt = System.currentTimeMillis()
        render()
        WeatherRepository.fetchCurrentLocation(this) { fresh ->
            runOnUiThread {
                if (selectedCity == null) {
                    val succeeded = fresh != null && fresh.fetchedAt > previousFetchedAt
                    if (succeeded) snapshot = fresh
                    finishManualRefresh(succeeded)
                }
            }
        }
    }

    private fun finishManualRefresh(succeeded: Boolean) {
        val remaining = (1_000L - (System.currentTimeMillis() - refreshStartedAt))
            .coerceAtLeast(0L)
        refreshHandler.postDelayed({
            isRefreshing = false
            render()
            if (!succeeded) {
                Toast.makeText(this, "刷新失败，仍显示上次缓存天气", Toast.LENGTH_SHORT).show()
            }
        }, remaining)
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
        isRefreshing = false
        selectedCity = null
        WeatherCityStore.select(this, WeatherCity("", 0.0, 0.0))
        selectedDate = null
        snapshot = null
        render()
        WeatherRepository.fetchCurrentLocation(this) { fresh ->
            runOnUiThread {
                if (selectedCity == null) {
                    if (fresh != null) snapshot = fresh
                    else Toast.makeText(this, "暂时无法获取当前位置，请检查定位服务", Toast.LENGTH_SHORT).show()
                    render()
                }
            }
        }
    }

    private fun addCityDialog() {
        val inputBackground = GradientDrawable().apply {
            setColor(if (darkTheme) Color.rgb(48, 53, 63) else Color.rgb(248, 249, 251))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), if (darkTheme) Color.rgb(91, 101, 118) else Color.rgb(210, 216, 224))
        }
        val input = EditText(this).apply {
            hint = "输入城市名称，例如：南京"
            setSingleLine(true)
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            background = inputBackground
            setPadding(dp(12), dp(10), dp(12), dp(10))
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (darkTheme) Color.rgb(91, 101, 118) else Color.rgb(180, 188, 198)
                )
            }
        }
        val dialog = AlertDialog.Builder(
            this,
            if (darkTheme) R.style.DarkDialogWithTitle else R.style.DialogWithTitle
        )
            .setTitle("添加常用城市")
            .setMessage("输入城市名称，系统将自动查找对应位置")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("搜索并添加") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isBlank()) {
                    Toast.makeText(this, "请输入城市名称", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "正在查找城市…", Toast.LENGTH_SHORT).show()
                    WeatherCityStore.geocode(this, query) { city ->
                        if (city == null) {
                            Toast.makeText(this, "没有找到该城市，请换个名称试试", Toast.LENGTH_SHORT).show()
                        } else {
                            chooseCity(WeatherCityStore.add(this, city))
                        }
                    }
                }
            }
            .create()
        dialog.setOnShowListener {
            if (darkTheme) {
                dialog.window?.setBackgroundDrawable(
                    GradientDrawable().apply {
                        setColor(Color.rgb(34, 38, 46))
                        cornerRadius = dp(12).toFloat()
                        setStroke(dp(1), Color.rgb(75, 82, 95))
                    }
                )
            }
            val titleId = resources.getIdentifier("alertTitle", "id", "android")
            if (titleId != 0) {
                dialog.findViewById<TextView>(titleId)?.setTextColor(primaryText)
            }
            dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(secondaryText)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(
                if (darkTheme) Color.rgb(190, 198, 210) else Color.rgb(70, 91, 112)
            )
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(
                if (darkTheme) Color.rgb(135, 198, 160) else Color.rgb(45, 120, 82)
            )
        }
        dialog.show()
    }

    private fun removeCityDialog(city: WeatherCity) {
        AlertDialog.Builder(this)
            .setTitle("移除常用城市")
            .setMessage("要从快捷城市栏移除「${city.name}」吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("移除") { _, _ ->
                WeatherCityStore.remove(this, city)
                if (selectedCity == city) chooseCity(WeatherCityStore.cities(this).first())
                else render()
            }
            .show()
    }

    private fun renderCityBar() {
        val row = CityFlowLayout(this).apply {
            horizontalSpacing = dp(7)
            verticalSpacing = dp(7)
        }
        fun chip(text: String, selected: Boolean, onClick: () -> Unit): TextView =
            TextView(this).apply {
                this.text = text
                textSize = 13f
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) Color.WHITE else primaryText)
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(8), dp(13), dp(8))
                maxWidth = (resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(dp(160))
                setSingleLine(false)
                background = GradientDrawable().apply {
                    setColor(if (selected) Color.rgb(55, 125, 91) else cardColor)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), if (selected) Color.rgb(55, 125, 91) else cardStroke)
                }
                setOnClickListener { onClick() }
                layoutParams = ViewGroup.MarginLayoutParams(-2, -2).apply {
                    marginEnd = dp(7)
                    bottomMargin = dp(7)
                }
            }

        row.addView(chip("当前位置", selectedCity == null) { fetchCurrentLocation() })
        WeatherCityStore.cities(this).forEach { city ->
            val view = chip(city.name, selectedCity == city) { chooseCity(city) }
            view.setOnLongClickListener {
                removeCityDialog(city)
                true
            }
            row.addView(view)
        }
        row.addView(chip("＋", false) { addCityDialog() })
        content.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun refreshIconButton(): View {
        val refreshing = isRefreshing || embeddedRefreshing
        val accent = if (refreshing) Color.rgb(48, 176, 105)
            else if (darkTheme) Color.rgb(226, 236, 247) else Color.rgb(48, 91, 128)
        return android.widget.FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (refreshing) Color.rgb(48, 176, 105)
                    else if (darkTheme) Color.rgb(53, 62, 76) else Color.rgb(238, 244, 249))
                setStroke(dp(1), if (refreshing) Color.rgb(48, 176, 105)
                    else if (darkTheme) Color.rgb(83, 105, 132) else Color.rgb(199, 216, 231))
            }
            contentDescription = "刷新天气"
            isClickable = true
            isEnabled = !refreshing
            setOnClickListener { manualRefresh() }
            addView(ImageView(this@WeatherDetailActivity).apply {
                setImageDrawable(RefreshArrowDrawable(if (refreshing) Color.WHITE else accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, android.widget.FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginStart = dp(9)
            }
        }
    }

    private fun scheduleUpdateTimeRefresh(data: WeatherSnapshot?) {
        updateTimeRunnable?.let { refreshHandler.removeCallbacks(it) }
        updateTimeRunnable = null
        val fetchedAt = data?.fetchedAt ?: return
        if (fetchedAt <= 0L) return
        val now = System.currentTimeMillis()
        val age = (now - fetchedAt).coerceAtLeast(0L)
        val hour = 60L * 60L * 1000L
        val day = 24L * hour
        val nextLabelBoundary = if (age < day) {
            fetchedAt + (age / hour + 1L) * hour
        } else {
            fetchedAt + (age / day + 1L) * day
        }
        val staleHours = PreferenceManager.getDefaultSharedPreferences(this).getInt(
            WeatherWidgetSettingsActivity.PREF_STALE_HOURS,
            WeatherWidgetSettingsActivity.DEFAULT_STALE_HOURS
        ).coerceIn(1, 24)
        val staleAt = fetchedAt + staleHours * hour
        val nextUpdateAt = if (staleAt > now) minOf(nextLabelBoundary, staleAt) else nextLabelBoundary
        val task = Runnable { render() }
        updateTimeRunnable = task
        refreshHandler.postDelayed(task, (nextUpdateAt - now).coerceAtLeast(1_000L))
    }

    private fun addUpdateTime(row: LinearLayout, data: WeatherSnapshot?) {
        val timestamp = data?.fetchedAt ?: 0L
        val now = System.currentTimeMillis()
        val age = (now - timestamp).coerceAtLeast(0L)
        val staleHours = PreferenceManager.getDefaultSharedPreferences(this).getInt(
            WeatherWidgetSettingsActivity.PREF_STALE_HOURS,
            WeatherWidgetSettingsActivity.DEFAULT_STALE_HOURS
        ).coerceIn(1, 24)
        val stale = timestamp <= 0L || age >= staleHours * 60L * 60L * 1000L
        val color = when {
            isRefreshing || embeddedRefreshing -> Color.rgb(48, 176, 105)
            stale -> Color.rgb(225, 75, 75)
            else -> secondaryText
        }
        val clock = if (timestamp > 0L)
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(timestamp)) + " 更新"
        else "暂无更新时间"
        val hours = (age / 3_600_000L).toInt()
        val relative = when {
            timestamp <= 0L -> "等待天气数据"
            hours < 1 -> "刚刚更新"
            hours < 24 -> "$hours 小时前更新"
            else -> "${hours / 24} 天前更新"
        }
        val timeColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(label(clock, 10f, color = color))
            addView(label(relative, 10f, color = color).apply {
                setPadding(0, dp(3), 0, 0)
            })
        }
        row.addView(timeColumn, LinearLayout.LayoutParams(-2, -2))
    }

    private fun addEmbeddedWidgetSection() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val expanded = prefs.getBoolean(PREF_SHOW_EMBEDDED_WIDGET, true)
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("桌面天气组件", 16f, true), LinearLayout.LayoutParams(0, -2, 1f))
        val toggle = Switch(this).apply {
            isChecked = expanded
            contentDescription = "显示桌面天气组件"
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(PREF_SHOW_EMBEDDED_WIDGET, checked).apply()
                render()
            }
        }
        header.addView(toggle)
        section.addView(header)
        if (expanded) {
            val host = android.widget.FrameLayout(this).apply {
                clipToPadding = false
                clipChildren = false
            }
            val embedded = WeatherWidgetProvider().createEmbeddedWeatherView(
                this, host, embeddedRefreshing
            )
            val embeddedHeight = embedded.layoutParams?.height?.takeIf { it > 0 } ?: dp(161)
            host.addView(embedded, android.widget.FrameLayout.LayoutParams(-1, embeddedHeight))
            section.addView(host, LinearLayout.LayoutParams(-1, embeddedHeight))
        }
        content.addView(section, LinearLayout.LayoutParams(-1, -2))
    }

    private fun render() {
        content.removeAllViews()
        val data = snapshot
        scheduleUpdateTimeRefresh(data)
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cityName = data?.city ?: selectedCity?.name ?: "当前位置"
        top.addView(label("$cityName 天气", 21f, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(Button(this).apply {
            text = "组件设置"
            setOnClickListener {
                startActivity(Intent(this@WeatherDetailActivity, WeatherWidgetSettingsActivity::class.java))
            }
        })
        top.addView(Button(this).apply {
            text = "页面设置"
            setOnClickListener {
                startActivity(Intent(this@WeatherDetailActivity, WeatherPageSettingsActivity::class.java))
            }
        })
        content.addView(top)
        renderCityBar()

        if (data == null) {
            val loadingRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            loadingRow.addView(label("天气数据加载中…", 20f, true), LinearLayout.LayoutParams(0, -2, 1f))
            addUpdateTime(loadingRow, null)
            loadingRow.addView(refreshIconButton())
            content.addView(loadingRow, LinearLayout.LayoutParams(-1, dp(54)))
            content.addView(label("页面优先读取本地缓存；可点击右侧按钮手动刷新。", 12f, color = secondaryText))
            addEmbeddedWidgetSection()
            return
        }

        val currentWeatherRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        currentWeatherRow.addView(label(
            "${data.currentTemperature}°  ${WeatherRepository.weatherText(data.currentCode)}",
            30f, true
        ).apply { setPadding(0, dp(8), 0, dp(2)) }, LinearLayout.LayoutParams(0, -2, 1f))
        addUpdateTime(currentWeatherRow, data)
        currentWeatherRow.addView(refreshIconButton())
        content.addView(currentWeatherRow, LinearLayout.LayoutParams(-1, -2))
        content.addView(label("湿度 ${data.humidity}%    风速 ${data.wind} km/h", 13f, color = secondaryText))
        addEmbeddedWidgetSection()

        val weatherPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        val readHistory = weatherPrefs.getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
        val historyStartDays = weatherPrefs.getInt(WeatherWidgetSettingsActivity.PREF_HISTORY_START_DAYS, 1)
        val visibleDays = WeatherRepository.displayDays(data, readHistory, historyStartDays).take(7)
        if (visibleDays.size == 7) {
            val selected = visibleDays.firstOrNull { it.date == selectedDate }
                ?: visibleDays.firstOrNull { it.date == WeatherRepository.todayDate() }
                ?: visibleDays.first()
            selectedDate = selected.date

            section("未来七天天气")
            val dayStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            visibleDays.forEach { forecast ->
                val isSelected = forecast.date == selectedDate
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    addView(label(
                        WeatherRepository.dayLabel(
                            forecast.date,
                            useWeekdayLabels = weatherPrefs.getBoolean(
                                WeatherWidgetSettingsActivity.PREF_USE_WEEKDAY_LABELS,
                                false
                            )
                        ),
                        11f, true,
                        if (isSelected) Color.rgb(75, 160, 110) else primaryText
                    ))
                    addView(label(WeatherRepository.weatherIcon(forecast.code), 23f).apply {
                        setPadding(0, dp(4), 0, dp(4))
                    })
                    addView(label("${forecast.high}°", 13f, true, highTemperatureColor))
                    addView(label("${forecast.low}°", 12f, false, lowTemperatureColor))
                    setOnClickListener { selectedDate = forecast.date; render() }
                }
                dayStrip.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
            }
            content.addView(dayStrip)

            val chart = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                contentDescription = "未来七天高温和低温趋势，点击节点可选择日期"
            }
            val selectedIndex = visibleDays.indexOfFirst { it.date == selectedDate }.coerceIn(0, 6)
            val curveGain = weatherPrefs.getFloat(
                WeatherWidgetSettingsActivity.PREF_CURVE_GAIN,
                WeatherWidgetSettingsActivity.DEFAULT_CURVE_GAIN
            )
            val chartHeight = dp(142)
            chart.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    val index = ((event.x / chart.width.coerceAtLeast(1)) * 7f)
                        .toInt().coerceIn(0, 6)
                    selectedDate = visibleDays[index].date
                    render()
                    true
                } else true
            }
            content.addView(chart, LinearLayout.LayoutParams(-1, chartHeight))
            // Render only after layout and read each forecast column's real center.
            // The curve nodes use these exact positions instead of independently
            // estimating seven equal-width centers.
            chart.post {
                if (chart.parent != null && chart.width > 0) {
                    val columnCenters = (0 until 7).map { index ->
                        val column = dayStrip.getChildAt(index)
                        dayStrip.left + column.left + column.width / 2f - chart.left
                    }
                    val bitmap: Bitmap = WeatherLineBitmapRenderer.render(
                        highs = visibleDays.map { it.high },
                        lows = visibleDays.map { it.low },
                        widthPx = chart.width,
                        heightPx = chart.height.coerceAtLeast(1),
                        density = density,
                        curveGain = curveGain,
                        selectedIndex = selectedIndex,
                        columnCentersPx = columnCenters
                    )
                    chart.setImageBitmap(bitmap)
                }
            }

            val day = selected
            section("${day.date} · ${WeatherRepository.weatherText(day.code)}")
            val details = card()
            details.addView(label("最高 ${day.high}°     最低 ${day.low}°", 18f, true))
            details.addView(label(
                "降水概率 ${day.rain}%    最大风速 ${day.wind} km/h",
                13f
            ).apply { setPadding(0, dp(7), 0, dp(4)) })
            details.addView(label(
                "日出 ${day.sunrise.substringAfter('T').take(5)}    日落 ${day.sunset.substringAfter('T').take(5)}",
                13f
            ))
            content.addView(details)

            section("24小时天气")
            val hours = WeatherRepository.dayHours(data, day.date)
            if (hours.isEmpty()) {
                content.addView(label("暂无逐小时数据", 13f))
            } else {
                val hourStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                hours.forEach { hour ->
                    val item = card().apply {
                        gravity = Gravity.CENTER
                        addView(label(hour.time.substringAfter('T').take(5), 11f))
                        addView(label(WeatherRepository.weatherIcon(hour.code), 20f).apply {
                            setPadding(0, dp(3), 0, dp(3))
                        })
                        addView(label("${hour.temperature}°", 14f, true))
                        addView(label("湿度 ${hour.humidity}%", 10f))
                        addView(label("降水 ${hour.rain}%", 10f))
                        addView(label("风 ${hour.wind}", 10f))
                    }
                    hourStrip.addView(item, LinearLayout.LayoutParams(dp(88), -2).apply {
                        marginEnd = dp(7)
                    })
                }
                content.addView(HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(hourStrip)
                })
            }
        } else {
            content.addView(label("未来七天天气数据暂不完整", 13f, color = secondaryText))
        }

        content.addView(label(
            "天气数据来源：Open-Meteo（CC BY 4.0）",
            10f, color = secondaryText
        ).apply { setPadding(0, dp(22), 0, 0) })
    }

    companion object {
        private const val PREF_SHOW_EMBEDDED_WIDGET = "weather_detail_show_embedded_widget"
        const val EXTRA_DATE = "weather_selected_date"
        const val EXTRA_FROM_WIDGET = "weather_opened_from_widget"
    }
}


/**
 * A lightweight wrapping container for the weather page's city chips.
 * It avoids horizontal scrolling and lets long city names wrap within the
 * available screen width without adding a third-party layout dependency.
 */



/** A compact, balanced circular refresh arrow drawn without a font glyph. */
private class RefreshArrowDrawable(private val tint: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = minOf(b.width(), b.height()).toFloat()
        val inset = size * 0.20f
        val rect = RectF(
            b.left + inset, b.top + inset,
            b.right - inset, b.bottom - inset
        )
        canvas.drawArc(rect, -55f, 275f, false, paint)
        val cx = rect.centerX()
        val cy = rect.centerY()
        val radius = rect.width() / 2f
        val angle = Math.toRadians(220.0)
        val tipX = cx + radius * kotlin.math.cos(angle).toFloat()
        val tipY = cy + radius * kotlin.math.sin(angle).toFloat()
        val arrow = Path().apply {
            moveTo(tipX, tipY)
            lineTo(tipX + size * 0.18f, tipY - size * 0.015f)
            moveTo(tipX, tipY)
            lineTo(tipX + size * 0.015f, tipY + size * 0.18f)
        }
        canvas.drawPath(arrow, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class CityFlowLayout(context: android.content.Context) : ViewGroup(context) {
    var horizontalSpacing: Int = 0
    var verticalSpacing: Int = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val available = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        var lineWidth = 0
        var lineHeight = 0
        var totalHeight = paddingTop + paddingBottom
        var maxLineWidth = 0

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val lp = child.layoutParams as ViewGroup.MarginLayoutParams
            val childAvailable = (available - lp.leftMargin - lp.rightMargin).coerceAtLeast(0)
            val childWidthSpec = MeasureSpec.makeMeasureSpec(childAvailable, MeasureSpec.AT_MOST)
            val childHeightSpec = getChildMeasureSpec(
                heightMeasureSpec,
                paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin,
                lp.height
            )
            child.measure(childWidthSpec, childHeightSpec)
            val childWidth = child.measuredWidth + lp.leftMargin + lp.rightMargin
            val childHeight = child.measuredHeight + lp.topMargin + lp.bottomMargin
            val proposed = if (lineWidth == 0) childWidth else lineWidth + horizontalSpacing + childWidth
            if (lineWidth > 0 && proposed > available) {
                totalHeight += lineHeight + verticalSpacing
                maxLineWidth = maxOf(maxLineWidth, lineWidth)
                lineWidth = childWidth
                lineHeight = childHeight
            } else {
                lineWidth = proposed
                lineHeight = maxOf(lineHeight, childHeight)
            }
        }
        if (lineWidth > 0) {
            totalHeight += lineHeight
            maxLineWidth = maxOf(maxLineWidth, lineWidth)
        }
        val desiredWidth = maxLineWidth + paddingLeft + paddingRight
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(totalHeight, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val available = (right - left - paddingLeft - paddingRight).coerceAtLeast(0)
        var x = paddingLeft
        var y = paddingTop
        var lineHeight = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val lp = child.layoutParams as ViewGroup.MarginLayoutParams
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            val occupiedWidth = childWidth + lp.leftMargin + lp.rightMargin
            if (x > paddingLeft && x - paddingLeft + occupiedWidth > available) {
                x = paddingLeft
                y += lineHeight + verticalSpacing
                lineHeight = 0
            }
            x += lp.leftMargin
            child.layout(x, y + lp.topMargin, x + childWidth, y + lp.topMargin + childHeight)
            x += childWidth + lp.rightMargin + horizontalSpacing
            lineHeight = maxOf(lineHeight, childHeight + lp.topMargin + lp.bottomMargin)
        }
    }

    override fun generateDefaultLayoutParams(): ViewGroup.LayoutParams =
        ViewGroup.MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(attrs: android.util.AttributeSet?): ViewGroup.LayoutParams =
        ViewGroup.MarginLayoutParams(context, attrs)

    override fun generateLayoutParams(p: ViewGroup.LayoutParams): ViewGroup.LayoutParams =
        ViewGroup.MarginLayoutParams(p)

    override fun checkLayoutParams(p: ViewGroup.LayoutParams): Boolean =
        p is ViewGroup.MarginLayoutParams
}
