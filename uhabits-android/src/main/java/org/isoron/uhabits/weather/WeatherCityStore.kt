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

/** Short label for UI; the full geocoding name remains stored for identity and lookup. */
val WeatherCity.displayName: String
    get() = name.substringBefore(" · ").trim().ifBlank { name }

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

    /** Returns matching locations. Single-Hanzi input expands to common city-name prefixes,
     * because the remote geocoder may require at least two characters for Chinese queries. */
    fun geocode(context: Context, query: String, callback: (List<WeatherCity>) -> Unit) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(emptyList()) }
            return
        }
        // Show already-saved matches immediately while remote geocoders continue searching.
        val localMatches = cities(context).filter { city ->
            city.name.contains(cleanQuery, ignoreCase = true) ||
                city.displayName.contains(cleanQuery, ignoreCase = true)
        }
        if (localMatches.isNotEmpty()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(localMatches) }
        }
        val singleCharacterQueries = mapOf(
            "合" to listOf("合肥"),
            "北" to listOf("北京", "北海"),
            "上" to listOf("上海"),
            "广" to listOf("广州", "广元"),
            "杭" to listOf("杭州"),
            "成" to listOf("成都"),
            "重" to listOf("重庆"),
            "武" to listOf("武汉"),
            "西" to listOf("西安", "西宁"),
            "南" to listOf("南京", "南昌", "南宁"),
            "长" to listOf("长沙", "长春"),
            "哈" to listOf("哈尔滨"),
            "苏" to listOf("苏州"),
            "天" to listOf("天津"),
            "郑" to listOf("郑州"),
            "济" to listOf("济南"),
            "青" to listOf("青岛"),
            "厦" to listOf("厦门"),
            "福" to listOf("福州"),
            "昆" to listOf("昆明"),
            "贵" to listOf("贵阳"),
            "兰" to listOf("兰州"),
            "银" to listOf("银川"),
            "乌" to listOf("乌鲁木齐"),
            "拉" to listOf("拉萨"),
            "海" to listOf("海口"),
            "三" to listOf("三亚"),
            "石" to listOf("石家庄"),
            "唐" to listOf("唐山"),
            "无" to listOf("无锡"),
            "常" to listOf("常州"),
            "东" to listOf("东莞"),
            "佛" to listOf("佛山"),
            "珠" to listOf("珠海"),
            "中" to listOf("中山"),
            "惠" to listOf("惠州"),
            "烟" to listOf("烟台"),
            "潍" to listOf("潍坊"),
            "临" to listOf("临沂"),
            "徐" to listOf("徐州"),
            "扬" to listOf("扬州"),
            "镇" to listOf("镇江"),
            "嘉" to listOf("嘉兴"),
            "绍" to listOf("绍兴"),
            "温" to listOf("温州"),
            "金" to listOf("金华"),
            "台" to listOf("台州"),
            "芜" to listOf("芜湖"),
            "蚌" to listOf("蚌埠"),
            "淮" to listOf("淮南", "淮北"),
            "安" to listOf("安庆"),
            "阜" to listOf("阜阳"),
            "马" to listOf("马鞍山"),
            "滁" to listOf("滁州"),
            "宿" to listOf("宿州"),
            "六" to listOf("六安"),
            "宣" to listOf("宣城"),
            "池" to listOf("池州")
        )
        val searchTerms = if (cleanQuery.codePointCount(0, cleanQuery.length) == 1) {
            singleCharacterQueries[cleanQuery] ?: listOf(cleanQuery)
        } else listOf(cleanQuery)

        Thread {
            val result = runCatching {
                fun openMeteoSearch(term: String, language: String): List<WeatherCity> {
                    val encoded = URLEncoder.encode(term, "UTF-8")
                    val connection = URL(
                        "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=20&language=$language&format=json"
                    ).openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 2200
                        connection.readTimeout = 2200
                        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        val results = json.optJSONArray("results") ?: JSONArray()
                        return (0 until results.length()).mapNotNull { index ->
                            val item = results.optJSONObject(index) ?: return@mapNotNull null
                            val name = item.optString("name").trim()
                            val admin1 = item.optString("admin1").trim()
                            val country = item.optString("country").trim()
                            val lat = item.optDouble("latitude", Double.NaN)
                            val lon = item.optDouble("longitude", Double.NaN)
                            if (!lat.isFinite() || !lon.isFinite() || name.isBlank()) null
                            else {
                                val fullName = listOf(name, admin1, country)
                                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                WeatherCity(fullName, lat, lon)
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }

                // Photon is a multilingual geocoder; use it alongside Open-Meteo
                // so Chinese aliases such as “纽约” can find places indexed as “New York”.
                fun photonSearch(term: String): List<WeatherCity> {
                    val encoded = URLEncoder.encode(term, "UTF-8")
                    val connection = URL(
                        "https://photon.komoot.io/api/?q=$encoded&limit=20&lang=zh"
                    ).openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 2200
                        connection.readTimeout = 2200
                        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        val features = json.optJSONArray("features") ?: JSONArray()
                        return (0 until features.length()).mapNotNull { index ->
                            val feature = features.optJSONObject(index) ?: return@mapNotNull null
                            val properties = feature.optJSONObject("properties") ?: return@mapNotNull null
                            val geometry = feature.optJSONObject("geometry") ?: return@mapNotNull null
                            val coordinates = geometry.optJSONArray("coordinates") ?: return@mapNotNull null
                            if (coordinates.length() < 2) return@mapNotNull null
                            val lon = coordinates.optDouble(0, Double.NaN)
                            val lat = coordinates.optDouble(1, Double.NaN)
                            val name = properties.optString("name").trim()
                                .ifBlank { properties.optString("city").trim() }
                            val admin1 = properties.optString("state").trim()
                            val country = properties.optString("country").trim()
                            if (!lat.isFinite() || !lon.isFinite() || name.isBlank()) null
                            else {
                                val fullName = listOf(name, admin1, country)
                                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                WeatherCity(fullName, lat, lon)
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }

                val executor = java.util.concurrent.Executors.newFixedThreadPool(6)
                try {
                    val containsCjk = cleanQuery.any { Character.UnicodeScript.of(it.code) in setOf(
                        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA,
                        Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL
                    ) }
                    val language = if (containsCjk) "zh" else "en"
                    val tasks = searchTerms.flatMap { term ->
                        listOf(
                            executor.submit<List<WeatherCity>> { openMeteoSearch(term, language) },
                            executor.submit<List<WeatherCity>> { photonSearch(term) }
                        )
                    }
                    tasks.flatMap { future ->
                        // One provider failing must not discard results from the others.
                        runCatching { future.get() }.getOrDefault(emptyList())
                    }.distinctBy { cityKey(it) }
                } finally {
                    executor.shutdownNow()
                }
            }.getOrDefault(emptyList())
            val combined = (localMatches + result).distinctBy { cityKey(it) }
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(combined) }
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
