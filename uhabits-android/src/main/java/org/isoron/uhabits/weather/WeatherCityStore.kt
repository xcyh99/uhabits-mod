package org.isoron.uhabits.weather

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WeatherCity(
    val name: String,
    val latitude: Double,
    val longitude: Double
)

/** Stores saved weather cities and per-city forecast preferences. */
object WeatherCityStore {
    private const val PREFS = "weather_homepage_cities_v1"
    private const val CITIES_KEY = "cities"
    private const val SELECTED_KEY = "selected_city"
    private const val MANUAL_DEFAULT_KEY = "manual_default_city"
    private const val FORECAST_OVERRIDES_KEY = "forecast_days_by_city"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun cityKey(city: WeatherCity): String =
        String.format(java.util.Locale.US, "%.4f,%.4f", city.latitude, city.longitude)

    fun cities(context: Context): List<WeatherCity> {
        val raw = prefs(context).getString(CITIES_KEY, null)
        if (raw.isNullOrBlank()) return listOf(WeatherCity("合肥", 31.8206, 117.2272))
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name").trim()
                val lat = item.optDouble("lat", Double.NaN)
                val lon = item.optDouble("lon", Double.NaN)
                if (name.isBlank() || !lat.isFinite() || !lon.isFinite()) null
                else WeatherCity(name, lat, lon)
            }
        }.getOrDefault(listOf(WeatherCity("合肥", 31.8206, 117.2272)))
            .ifEmpty { listOf(WeatherCity("合肥", 31.8206, 117.2272)) }
    }

    fun saveCities(context: Context, cities: List<WeatherCity>) {
        val array = JSONArray()
        cities.forEach { city ->
            array.put(JSONObject().put("name", city.name)
                .put("lat", city.latitude).put("lon", city.longitude))
        }
        prefs(context).edit().putString(CITIES_KEY, array.toString()).apply()
    }

    fun selectedName(context: Context): String =
        prefs(context).getString(SELECTED_KEY, "") ?: ""

    fun select(context: Context, city: WeatherCity) {
        prefs(context).edit().putString(SELECTED_KEY, city.name).apply()
    }

    fun manualDefault(context: Context): WeatherCity {
        val name = prefs(context).getString(MANUAL_DEFAULT_KEY, "") ?: ""
        return cities(context).firstOrNull { it.name == name } ?: cities(context).first()
    }

    fun setManualDefault(context: Context, city: WeatherCity) {
        prefs(context).edit().putString(MANUAL_DEFAULT_KEY, city.name).apply()
    }

    fun forecastDaysOverride(context: Context, city: WeatherCity): Int? {
        val raw = prefs(context).getString(FORECAST_OVERRIDES_KEY, null) ?: return null
        return runCatching { JSONObject(raw).optInt(cityKey(city), -1).takeIf { it in 7..16 } }
            .getOrNull()
    }

    fun setForecastDaysOverride(context: Context, city: WeatherCity, days: Int?) {
        val values = runCatching {
            JSONObject(prefs(context).getString(FORECAST_OVERRIDES_KEY, "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        if (days == null) values.remove(cityKey(city))
        else values.put(cityKey(city), days.coerceIn(7, 16))
        prefs(context).edit().putString(FORECAST_OVERRIDES_KEY, values.toString()).apply()
    }

    fun effectiveForecastDays(context: Context, city: WeatherCity?, globalDays: Int): Int =
        city?.let { forecastDaysOverride(context, it) } ?: globalDays.coerceIn(7, 16)

    fun remove(context: Context, city: WeatherCity) {
        val remaining = cities(context).filterNot {
            it.name == city.name && it.latitude == city.latitude && it.longitude == city.longitude
        }
        saveCities(context, remaining)
        val values = runCatching {
            JSONObject(prefs(context).getString(FORECAST_OVERRIDES_KEY, "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        values.remove(cityKey(city))
        val editor = prefs(context).edit().putString(FORECAST_OVERRIDES_KEY, values.toString())
        if (selectedName(context) == city.name) {
            editor.putString(SELECTED_KEY, remaining.firstOrNull()?.name ?: "")
        }
        if ((prefs(context).getString(MANUAL_DEFAULT_KEY, "") ?: "") == city.name) {
            editor.putString(MANUAL_DEFAULT_KEY, remaining.firstOrNull()?.name ?: "")
        }
        editor.apply()
    }

    /** Returns multiple matching locations so the user can choose the exact district/city. */
    fun geocode(context: Context, query: String, callback: (List<WeatherCity>) -> Unit) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(emptyList()) }
            return
        }
        Thread {
            val result = runCatching {
                val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
                val connection = URL(
                    "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=20&language=zh&format=json"
                ).openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 10000
                    connection.readTimeout = 10000
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val results = json.optJSONArray("results") ?: JSONArray()
                    (0 until results.length()).mapNotNull { index ->
                        val item = results.optJSONObject(index) ?: return@mapNotNull null
                        val name = item.optString("name").trim()
                        val admin1 = item.optString("admin1").trim()
                        val country = item.optString("country").trim()
                        val lat = item.optDouble("latitude", Double.NaN)
                        val lon = item.optDouble("longitude", Double.NaN)
                        if (!lat.isFinite() || !lon.isFinite() || name.isBlank()) null
                        else {
                            val displayName = listOf(name, admin1, country)
                                .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                            WeatherCity(displayName, lat, lon)
                        }
                    }.distinctBy { cityKey(it) }
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(emptyList())
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(result) }
        }.start()
    }

    fun add(context: Context, city: WeatherCity): WeatherCity {
        val existing = cities(context)
        val same = existing.firstOrNull {
            it.name == city.name ||
                (kotlin.math.abs(it.latitude - city.latitude) < 0.01 &&
                    kotlin.math.abs(it.longitude - city.longitude) < 0.01)
        }
        if (same != null) return same
        saveCities(context, existing + city)
        return city
    }
}
