package org.isoron.uhabits.weather

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class WeatherDay(
    val date: String,
    val code: Int,
    val high: Int,
    val low: Int,
    val rain: Int,
    val wind: Int,
    val sunrise: String,
    val sunset: String,
    val apparentHigh: Double? = null,
    val apparentLow: Double? = null,
    val precipitationSum: Double? = null,
    val windGustsMax: Double? = null,
    val windDirectionDominant: Double? = null,
    val uvIndexMax: Double? = null,
    val sunshineDuration: Double? = null
)

data class WeatherHour(
    val time: String,
    val temperature: Int,
    val code: Int,
    val humidity: Int,
    val rain: Int,
    val wind: Int,
    val apparentTemperature: Double? = null,
    val precipitation: Double? = null,
    val windDirection: Double? = null,
    val windGusts: Double? = null,
    val uvIndex: Double? = null,
    val cloudCover: Double? = null,
    val visibility: Double? = null,
    val dewPoint: Double? = null,
    val surfacePressure: Double? = null
)

data class WeatherSnapshot(
    val city: String,
    val fetchedAt: Long,
    val currentTemperature: Int,
    val currentCode: Int,
    val humidity: Int,
    val wind: Int,
    val days: List<WeatherDay>,
    val hours: List<WeatherHour>
)

object WeatherRepository {
    private fun forecastDays(context: Context): Int =
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getInt(WeatherPageSettingsActivity.PREF_FORECAST_DAYS, 7).coerceIn(7, 16)

    private fun forecastDays(context: Context, city: WeatherCity): Int =
        WeatherCityStore.effectiveForecastDays(context, city, forecastDays(context))

    private const val PREFS = "weather_data_v1"
    private const val CACHE_KEY = "forecast_json"
    private const val FETCHED_KEY = "fetched_at"
    private const val HISTORY_CACHE_KEY = "history_cache_enabled"
    private const val CITY_CACHE_PREFS = "weather_homepage_cache_v1"
    private const val CACHE_TTL = 30 * 60 * 1000L

    private fun cityCacheKey(city: WeatherCity): String =
        String.format(Locale.US, "%.3f_%.3f", city.latitude, city.longitude)

    private fun distinctCities(cities: List<WeatherCity>): List<WeatherCity> {
        val unique = mutableListOf<WeatherCity>()
        cities.forEach { candidate ->
            val alreadyPresent = unique.any { existing ->
                existing.name.equals(candidate.name, ignoreCase = true) ||
                    (kotlin.math.abs(existing.latitude - candidate.latitude) < 0.01 &&
                        kotlin.math.abs(existing.longitude - candidate.longitude) < 0.01)
            }
            if (!alreadyPresent) unique.add(candidate)
        }
        return unique
    }

    private fun saveCityCache(
        context: Context,
        city: WeatherCity,
        json: JSONObject,
        fetchedAt: Long,
        includeHistory: Boolean,
        forecastDays: Int
    ) {
        val key = cityCacheKey(city)
        context.getSharedPreferences(CITY_CACHE_PREFS, Context.MODE_PRIVATE).edit()
            .putString(key, json.toString())
            .putLong(key + "_time", fetchedAt)
            .putBoolean(key + "_history", includeHistory)
            .putInt(key + "_forecast_days", forecastDays.coerceIn(7, 16))
            .apply()
    }

    /** Keep the widget's single-city cache synchronized when a detail refresh targets that city. */
    private fun syncWidgetCacheIfActive(
        context: Context, city: WeatherCity, json: JSONObject, fetchedAt: Long, includeHistory: Boolean
    ) {
        val widgetPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val mode = widgetPrefs.getString(
            WeatherWidgetSettingsActivity.PREF_LOCATION_MODE,
            WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
        ) ?: WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
        val active = if (mode == WeatherWidgetSettingsActivity.LOCATION_MODE_AUTO) {
            val location = runCatching {
                val manager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                listOf(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.GPS_PROVIDER
                ).mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }.maxByOrNull { it.time }
            }.getOrNull()
            val old = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lat = location?.latitude ?: old.getString("request_latitude", null)?.toDoubleOrNull()
            val lon = location?.longitude ?: old.getString("request_longitude", null)?.toDoubleOrNull()
            lat != null && lon != null &&
                kotlin.math.abs(lat - city.latitude) < 0.01 &&
                kotlin.math.abs(lon - city.longitude) < 0.01
        } else {
            val manual = WeatherCityStore.manualDefault(context)
            kotlin.math.abs(manual.latitude - city.latitude) < 0.01 &&
                kotlin.math.abs(manual.longitude - city.longitude) < 0.01
        }
        if (!active) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(CACHE_KEY, json.toString())
            .putLong(FETCHED_KEY, fetchedAt)
            .putString("city", city.name)
            .putString("request_latitude", city.latitude.toString())
            .putString("request_longitude", city.longitude.toString())
            .putBoolean(HISTORY_CACHE_KEY, includeHistory)
            .apply()
        context.sendBroadcast(
            android.content.Intent(context, WeatherWidgetProvider::class.java)
                .setAction(WeatherWidgetProvider.ACTION_SHARED_CACHE_UPDATED)
        )
    }

    // Initial city can be changed later from the weather page.
    private const val DEFAULT_CITY = "合肥"
    private const val DEFAULT_LAT = 31.8206
    private const val DEFAULT_LON = 117.2272

    /** The widget and detail page both read the same coordinate-keyed city cache. */
    fun load(context: Context, expectedHistoryMode: Boolean? = null): WeatherSnapshot? {
        val widgetPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val legacyPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val autoLocation = widgetPrefs.getString(
            WeatherWidgetSettingsActivity.PREF_LOCATION_MODE,
            WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
        ) == WeatherWidgetSettingsActivity.LOCATION_MODE_AUTO
        val city = if (autoLocation) {
            val lat = legacyPrefs.getString("request_latitude", null)?.toDoubleOrNull() ?: DEFAULT_LAT
            val lon = legacyPrefs.getString("request_longitude", null)?.toDoubleOrNull() ?: DEFAULT_LON
            WeatherCity(legacyPrefs.getString("city", DEFAULT_CITY) ?: DEFAULT_CITY, lat, lon)
        } else {
            WeatherCityStore.manualDefault(context)
        }
        val cachePrefs = context.getSharedPreferences(CITY_CACHE_PREFS, Context.MODE_PRIVATE)
        val key = cityCacheKey(city)
        val raw = cachePrefs.getString(key, null)
        if (raw != null) {
            val storedHistoryMode = if (cachePrefs.contains(key + "_history")) {
                cachePrefs.getBoolean(key + "_history", false)
            } else {
                legacyPrefs.getBoolean(HISTORY_CACHE_KEY, false)
            }
            if (expectedHistoryMode != null && storedHistoryMode != expectedHistoryMode) return null
            return runCatching {
                parse(JSONObject(raw), city.name, cachePrefs.getLong(key + "_time", 0L))
            }.getOrNull()
        }

        // Compatibility fallback for existing installs until their first shared-cache write.
        if (expectedHistoryMode != null &&
            legacyPrefs.getBoolean(HISTORY_CACHE_KEY, false) != expectedHistoryMode
        ) return null
        val legacyRaw = legacyPrefs.getString(CACHE_KEY, null) ?: return null
        val legacyLat = legacyPrefs.getString("request_latitude", null)?.toDoubleOrNull()
            ?: legacyPrefs.getString("latitude", null)?.toDoubleOrNull() ?: DEFAULT_LAT
        val legacyLon = legacyPrefs.getString("request_longitude", null)?.toDoubleOrNull()
            ?: legacyPrefs.getString("longitude", null)?.toDoubleOrNull() ?: DEFAULT_LON
        if (kotlin.math.abs(legacyLat - city.latitude) >= 0.01 ||
            kotlin.math.abs(legacyLon - city.longitude) >= 0.01
        ) return null
        return runCatching {
            parse(JSONObject(legacyRaw), legacyPrefs.getString("city", DEFAULT_CITY) ?: DEFAULT_CITY,
                legacyPrefs.getLong(FETCHED_KEY, 0L))
        }.getOrNull()
    }

    /** Reads the page's per-city cache synchronously so the detail screen can render immediately. */
    fun loadForCity(context: Context, city: WeatherCity): WeatherSnapshot? {
        val cachePrefs = context.getSharedPreferences(CITY_CACHE_PREFS, Context.MODE_PRIVATE)
        val cacheKey = cityCacheKey(city)
        val raw = cachePrefs.getString(cacheKey, null)
        if (raw != null) {
            return runCatching {
                parse(JSONObject(raw), city.name, cachePrefs.getLong(cacheKey + "_time", 0L))
            }.getOrNull()
        }
        // Compatibility fallback for installs that only have the widget's legacy active-city cache.
        val widgetPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val widgetRaw = widgetPrefs.getString(CACHE_KEY, null) ?: return null
        val lat = widgetPrefs.getString("request_latitude", null)?.toDoubleOrNull() ?: return null
        val lon = widgetPrefs.getString("request_longitude", null)?.toDoubleOrNull() ?: return null
        if (kotlin.math.abs(lat - city.latitude) >= 0.01 ||
            kotlin.math.abs(lon - city.longitude) >= 0.01
        ) return null
        return runCatching {
            parse(JSONObject(widgetRaw), city.name, widgetPrefs.getLong(FETCHED_KEY, 0L))
        }.getOrNull()
    }

    fun setManualCity(context: Context, city: WeatherCity) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("city", city.name)
            .putString("latitude", city.latitude.toString())
            .putString("longitude", city.longitude.toString())
            .apply()
    }

    fun fetch(context: Context, force: Boolean = false, callback: (WeatherSnapshot?) -> Unit = {}) {
        val appContext = context.applicationContext
        Thread {
            val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val widgetPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(appContext)
            val includeHistory = widgetPrefs.getBoolean(
                WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false
            )
            val cached = load(appContext)
            val cacheMatchesMode = prefs.getBoolean(HISTORY_CACHE_KEY, false) == includeHistory
            val autoLocation = widgetPrefs.getString(
                WeatherWidgetSettingsActivity.PREF_LOCATION_MODE,
                WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
            ) == WeatherWidgetSettingsActivity.LOCATION_MODE_AUTO
            val deviceLocation = if (autoLocation) runCatching {
                val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                listOf(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.GPS_PROVIDER
                ).mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }.maxByOrNull { it.time }
            }.getOrNull() else null
            val lat = deviceLocation?.latitude
                ?: prefs.getString("latitude", null)?.toDoubleOrNull() ?: DEFAULT_LAT
            val lon = deviceLocation?.longitude
                ?: prefs.getString("longitude", null)?.toDoubleOrNull() ?: DEFAULT_LON
            val city = if (deviceLocation != null) {
                runCatching {
                    @Suppress("DEPRECATION")
                    android.location.Geocoder(appContext, Locale.CHINA)
                        .getFromLocation(deviceLocation.latitude, deviceLocation.longitude, 1)
                        ?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "当前位置"
            } else prefs.getString("city", DEFAULT_CITY) ?: DEFAULT_CITY
            val cacheMatchesLocation =
                kotlin.math.abs((prefs.getString("request_latitude", null)?.toDoubleOrNull() ?: DEFAULT_LAT) - lat) < 0.01 &&
                kotlin.math.abs((prefs.getString("request_longitude", null)?.toDoubleOrNull() ?: DEFAULT_LON) - lon) < 0.01
            val requestCity = WeatherCity(city, lat, lon)
            val requestedDays = forecastDays(appContext, requestCity)
            val cityCachePrefs = appContext.getSharedPreferences(CITY_CACHE_PREFS, Context.MODE_PRIVATE)
            val cachedDays = cityCachePrefs.getInt(cityCacheKey(requestCity) + "_forecast_days", cached?.days?.size ?: 0)
            if (!force && cached != null && cacheMatchesMode && cacheMatchesLocation && cachedDays >= requestedDays &&
                System.currentTimeMillis() - cached.fetchedAt < CACHE_TTL
            ) {
                prefs.getString(CACHE_KEY, null)?.let { raw ->
                    runCatching {
                        saveCityCache(appContext, requestCity, JSONObject(raw), cached.fetchedAt, includeHistory, cachedDays.coerceIn(7, 16))
                    }
                }
                callback(cached)
                return@Thread
            }
            val query = "latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m" +
                "&hourly=temperature_2m,relative_humidity_2m,precipitation_probability,precipitation,apparent_temperature,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,cloud_cover,visibility,dew_point_2m,surface_pressure" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,precipitation_probability_max,precipitation_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant,uv_index_max,sunshine_duration,sunrise,sunset" +
                "&forecast_days=${requestedDays}" + (if (includeHistory) "&past_days=7" else "") +
                "&timezone=Asia%2FShanghai"
            val connection = (URL("https://api.open-meteo.com/v1/forecast?$query").openConnection() as HttpURLConnection)
            try {
                connection.connectTimeout = 12000
                connection.readTimeout = 12000
                connection.requestMethod = "GET"
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val now = System.currentTimeMillis()
                prefs.edit().putString(CACHE_KEY, json.toString())
                    .putLong(FETCHED_KEY, now)
                    .putString("city", city)
                    .putString("request_latitude", lat.toString())
                    .putString("request_longitude", lon.toString())
                    .putBoolean(HISTORY_CACHE_KEY, includeHistory)
                    .apply()
                saveCityCache(appContext, requestCity, json, now, includeHistory, requestedDays)
                callback(parse(json, city, now))
            } catch (_: Exception) {
                callback(if (cacheMatchesMode && cacheMatchesLocation) cached else null)
            } finally {
                connection.disconnect()
            }
        }.start()
    }

    /** Fetches a selected homepage city without changing the desktop widget's active location. */
    fun fetchForCity(context: Context, city: WeatherCity, callback: (WeatherSnapshot?) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            val cachePrefs = appContext.getSharedPreferences(CITY_CACHE_PREFS, Context.MODE_PRIVATE)
            val cacheKey = cityCacheKey(city)
            val cachedRaw = cachePrefs.getString(cacheKey, null)
            val cached = runCatching {
                if (cachedRaw == null) null else parse(JSONObject(cachedRaw), city.name,
                    cachePrefs.getLong(cacheKey + "_time", 0L))
            }.getOrNull()
            try {
                val includeHistory = androidx.preference.PreferenceManager.getDefaultSharedPreferences(appContext)
                    .getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
                val requestedDays = forecastDays(appContext, city)
                val query = "latitude=${city.latitude}&longitude=${city.longitude}" +
                    "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&hourly=temperature_2m,relative_humidity_2m,precipitation_probability,precipitation,apparent_temperature,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,cloud_cover,visibility,dew_point_2m,surface_pressure" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,precipitation_probability_max,precipitation_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant,uv_index_max,sunshine_duration,sunrise,sunset" +
                    "&forecast_days=${requestedDays}" + (if (includeHistory) "&past_days=7" else "") +
                    "&timezone=Asia%2FShanghai"
                val connection = URL("https://api.open-meteo.com/v1/forecast?$query")
                    .openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 12000
                    connection.readTimeout = 12000
                    connection.requestMethod = "GET"
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val now = System.currentTimeMillis()
                    saveCityCache(appContext, city, json, now, includeHistory, requestedDays)
                    syncWidgetCacheIfActive(appContext, city, json, now, includeHistory)
                    callback(parse(json, city.name, now))
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                callback(cached)
            }
        }.start()
    }

    /** Forces a network refresh for one saved city and reports actual request success. */
    fun refreshForCity(context: Context, city: WeatherCity, callback: (WeatherSnapshot?) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            try {
                val includeHistory = androidx.preference.PreferenceManager.getDefaultSharedPreferences(appContext)
                    .getBoolean(WeatherWidgetSettingsActivity.PREF_READ_HISTORY, false)
                val requestedDays = forecastDays(appContext, city)
                val query = "latitude=${city.latitude}&longitude=${city.longitude}" +
                    "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&hourly=temperature_2m,relative_humidity_2m,precipitation_probability,precipitation,apparent_temperature,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,cloud_cover,visibility,dew_point_2m,surface_pressure" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,precipitation_probability_max,precipitation_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant,uv_index_max,sunshine_duration,sunrise,sunset" +
                    "&forecast_days=${requestedDays}" + (if (includeHistory) "&past_days=7" else "") +
                    "&timezone=Asia%2FShanghai"
                val connection = URL("https://api.open-meteo.com/v1/forecast?$query")
                    .openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 12000
                    connection.readTimeout = 12000
                    connection.requestMethod = "GET"
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val now = System.currentTimeMillis()
                    saveCityCache(appContext, city, json, now, includeHistory, requestedDays)
                    syncWidgetCacheIfActive(appContext, city, json, now, includeHistory)
                    callback(parse(json, city.name, now))
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                callback(null)
            }
        }.start()
    }

    /**
     * Cities considered active for the shared "currently used cities" update scope:
     * the desktop widget's selected location plus the detail page's selected city.
     */
    fun currentUsingCities(context: Context): List<WeatherCity> {
        val result = mutableListOf<WeatherCity>()
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val locationMode = prefs.getString(
            WeatherWidgetSettingsActivity.PREF_LOCATION_MODE,
            WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL
        ) ?: WeatherWidgetSettingsActivity.LOCATION_MODE_MANUAL

        if (locationMode == WeatherWidgetSettingsActivity.LOCATION_MODE_AUTO) {
            val current = runCatching {
                val manager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                val location = listOf(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.GPS_PROVIDER
                ).mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }.maxByOrNull { it.time } ?: return@runCatching null
                val name = runCatching {
                    @Suppress("DEPRECATION")
                    android.location.Geocoder(context, Locale.CHINA)
                        .getFromLocation(location.latitude, location.longitude, 1)
                        ?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "当前位置"
                WeatherCity(name, location.latitude, location.longitude)
            }.getOrNull()
            val legacy = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            result.add(current ?: WeatherCity(
                legacy.getString("city", DEFAULT_CITY) ?: DEFAULT_CITY,
                legacy.getString("latitude", null)?.toDoubleOrNull() ?: DEFAULT_LAT,
                legacy.getString("longitude", null)?.toDoubleOrNull() ?: DEFAULT_LON
            ))
        } else {
            result.add(WeatherCityStore.manualDefault(context))
        }

        val selectedName = WeatherCityStore.selectedName(context)
        if (selectedName.isNotBlank()) {
            WeatherCityStore.cities(context).firstOrNull { it.name == selectedName }?.let(result::add)
        }

        return distinctCities(result)
    }

    /** Refreshes a list sequentially so a bulk update never launches parallel duplicate requests. */
    fun refreshCities(
        context: Context,
        cities: List<WeatherCity>,
        callback: (List<WeatherSnapshot?>) -> Unit
    ) {
        val unique = distinctCities(cities)
        val results = mutableListOf<WeatherSnapshot?>()
        fun refreshNext(index: Int) {
            if (index >= unique.size) {
                callback(results)
                return
            }
            refreshForCity(context, unique[index]) { snapshot ->
                results.add(snapshot)
                refreshNext(index + 1)
            }
        }
        refreshNext(0)
    }

    /** Resolves the last known device location so the detail page can inspect its cache first. */
    fun resolveCurrentLocation(context: Context, callback: (WeatherCity?) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            val city = runCatching {
                val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                val location = listOf(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.GPS_PROVIDER
                ).mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }.maxByOrNull { it.time } ?: return@runCatching null
                val name = runCatching {
                    @Suppress("DEPRECATION")
                    android.location.Geocoder(appContext, Locale.CHINA)
                        .getFromLocation(location.latitude, location.longitude, 1)
                        ?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "当前位置"
                WeatherCity(name, location.latitude, location.longitude)
            }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(city) }
        }.start()
    }

    /** Resolves the last known device location; the caller must obtain runtime location permission first. */
    fun fetchCurrentLocation(context: Context, callback: (WeatherSnapshot?) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            val location = runCatching {
                val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                val candidates = listOf(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.GPS_PROVIDER
                ).mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }
                candidates.maxByOrNull { it.time }
            }.getOrNull()
            if (location == null) {
                callback(null)
                return@Thread
            }
            val cityName = runCatching {
                @Suppress("DEPRECATION")
                android.location.Geocoder(appContext, Locale.CHINA)
                    .getFromLocation(location.latitude, location.longitude, 1)
                    ?.firstOrNull()?.let { address ->
                        address.locality ?: address.subAdminArea ?: address.adminArea
                    }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "当前位置"
            fetchForCity(appContext, WeatherCity(cityName, location.latitude, location.longitude), callback)
        }.start()
    }

    internal fun parse(json: JSONObject, city: String, fetchedAt: Long): WeatherSnapshot {
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val hourly = json.getJSONObject("hourly")
        val dates = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val rains = daily.getJSONArray("precipitation_probability_max")
        val winds = daily.getJSONArray("wind_speed_10m_max")
        val sunrises = daily.getJSONArray("sunrise")
        val sunsets = daily.getJSONArray("sunset")
        fun dailyValue(name: String, index: Int): Double? {
            val values = daily.optJSONArray(name) ?: return null
            if (index !in 0 until values.length() || values.isNull(index)) return null
            return values.optDouble(index).takeIf { it.isFinite() }
        }
        val days = (0 until dates.length()).map { i ->
            WeatherDay(
                dates.getString(i), codes.optInt(i), highs.optDouble(i).toInt(),
                lows.optDouble(i).toInt(), rains.optDouble(i).toInt(),
                winds.optDouble(i).toInt(), sunrises.optString(i), sunsets.optString(i),
                dailyValue("apparent_temperature_max", i),
                dailyValue("apparent_temperature_min", i),
                dailyValue("precipitation_sum", i),
                dailyValue("wind_gusts_10m_max", i),
                dailyValue("wind_direction_10m_dominant", i),
                dailyValue("uv_index_max", i),
                dailyValue("sunshine_duration", i)
            )
        }
        val times = hourly.getJSONArray("time")
        val temperatures = hourly.getJSONArray("temperature_2m")
        val hourCodes = hourly.getJSONArray("weather_code")
        val humidity = hourly.getJSONArray("relative_humidity_2m")
        val rain = hourly.getJSONArray("precipitation_probability")
        val wind = hourly.getJSONArray("wind_speed_10m")
        fun optionalValue(name: String, index: Int): Double? {
            val values = hourly.optJSONArray(name) ?: return null
            if (index !in 0 until values.length() || values.isNull(index)) return null
            return values.optDouble(index).takeIf { it.isFinite() }
        }
        val hours = (0 until times.length()).map { i ->
            WeatherHour(
                times.getString(i), temperatures.optDouble(i).toInt(), hourCodes.optInt(i),
                humidity.optDouble(i).toInt(), rain.optDouble(i).toInt(), wind.optDouble(i).toInt(),
                optionalValue("apparent_temperature", i),
                optionalValue("precipitation", i),
                optionalValue("wind_direction_10m", i),
                optionalValue("wind_gusts_10m", i),
                optionalValue("uv_index", i),
                optionalValue("cloud_cover", i),
                optionalValue("visibility", i),
                optionalValue("dew_point_2m", i),
                optionalValue("surface_pressure", i)
            )
        }
        return WeatherSnapshot(
            city, fetchedAt, current.optDouble("temperature_2m").toInt(),
            current.optInt("weather_code"), current.optInt("relative_humidity_2m"),
            current.optDouble("wind_speed_10m").toInt(), days, hours
        )
    }

    fun todayDate(): String = dateOffset(0)

    private fun dateOffset(offset: Int): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
    }.format(
        Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai"))
            .apply { add(Calendar.DAY_OF_YEAR, offset) }.time
    )

    /** Returns the same seven-day window used by both the widget forecast row and its chart. */
    fun displayDays(
        snapshot: WeatherSnapshot,
        readHistory: Boolean,
        startDaysAgo: Int,
        limit: Int = 7
    ): List<WeatherDay> {
        val dayLimit = limit.coerceIn(1, 16)
        val todayIndex = snapshot.days.indexOfFirst { it.date == todayDate() }
        if (todayIndex < 0) return snapshot.days.take(dayLimit)
        val offset = if (readHistory) startDaysAgo.coerceIn(1, 7) else 0
        return snapshot.days.drop((todayIndex - offset).coerceAtLeast(0)).take(dayLimit)
    }

    fun weatherText(code: Int): String = when (code) {
        0 -> "晴"
        1 -> "少云"
        2 -> "多云"
        3 -> "阴"
        45 -> "雾"
        48 -> "雾凇"
        51 -> "弱毛毛雨"
        53 -> "中毛毛雨"
        55 -> "强毛毛雨"
        56 -> "弱冻毛毛雨"
        57 -> "强冻毛毛雨"
        61 -> "小雨"
        63 -> "中雨"
        65 -> "大雨"
        66 -> "弱冻雨"
        67 -> "强冻雨"
        71 -> "小雪"
        73 -> "中雪"
        75 -> "大雪"
        77 -> "米雪"
        80 -> "弱阵雨"
        81 -> "中阵雨"
        82 -> "强阵雨"
        85 -> "弱阵雪"
        86 -> "强阵雪"
        95 -> "雷暴"
        96 -> "雷暴伴小冰雹"
        99 -> "雷暴伴大冰雹"
        else -> "天气"
    }

    /**
     * Icon family is a display preference only; forecast codes and descriptions stay unchanged.
     * Snow levels use distinct glyphs rather than collapsing into one snow symbol.
     */
    fun weatherIcon(code: Int, context: Context? = null): String {
        val family = context?.let {
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(it)
                .getString(WeatherPageSettingsActivity.PREF_ICON_LIBRARY, "qweather")
        } ?: "qweather"
        return if (family == "meteocons") {
            when (code) {
                0 -> "☼"
                1 -> "◉"
                2 -> "☼☁"
                3 -> "☁"
                45, 48 -> "≋"
                51, 53, 55, 56, 57 -> "☂"
                61, 66 -> "☔"
                63 -> "☔☔"
                65, 67 -> "☔☔☔"
                71, 77 -> "✳"
                73 -> "✳✳"
                75 -> "✳✳✳"
                85 -> "✳☁"
                86 -> "✳✳☁"
                80 -> "☂"
                81 -> "☂☂"
                82 -> "☂☂☂"
                in 95..99 -> "ϟ☁"
                else -> "◇"
            }
        } else {
            when (code) {
                0 -> "☀️"
                1 -> "🌤"
                2 -> "⛅"
                3 -> "☁️"
                45, 48 -> "🌫"
                51, 53 -> "🌦"
                55, 56, 57 -> "🌧"
                61, 66 -> "🌦"
                63 -> "🌧"
                65, 67 -> "🌧🌧"
                71, 77 -> "❄️"
                73 -> "🌨"
                75 -> "❄️❄️"
                85 -> "🌨☁️"
                86 -> "🌨🌨"
                80 -> "🌦"
                81 -> "🌧"
                82 -> "🌧🌧"
                in 95..99 -> "⛈"
                else -> "🌡"
            }
        }
    }

    fun dayLabel(
        date: String,
        compact: Boolean = true,
        useWeekdayLabels: Boolean = false
    ): String {
        val today = todayDate()
        if (date == today) return if (compact) "今" else "今天"
        if (date == dateOffset(1)) return if (compact) "明" else "明天"
        if (date == dateOffset(-1)) return if (compact) "昨" else "昨天"
        if (useWeekdayLabels) {
            return runCatching {
                val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).parse(date)
                    ?: return@runCatching date
                val weekday = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai"))
                    .apply { time = parsed }.get(Calendar.DAY_OF_WEEK)
                arrayOf("日", "一", "二", "三", "四", "五", "六")[weekday - Calendar.SUNDAY]
            }.getOrDefault(date)
        }
        return runCatching {
            val parts = date.split("-")
            val month = parts[1].toInt()
            val day = parts[2].toInt()
            if (compact) day.toString() else "$month/$day"
        }.getOrDefault(date)
    }

    fun dayHours(snapshot: WeatherSnapshot, date: String): List<WeatherHour> =
        snapshot.hours.filter { it.time.startsWith(date) }
}
