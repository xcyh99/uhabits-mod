package org.isoron.uhabits.weather

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences

/**
 * Routes the weather page's default preferences and city-store preferences into
 * one isolated store. The launcher widget continues using the normal app store.
 * The default preference filename follows AndroidX PreferenceManager's public naming convention.
 */
class WeatherPagePreferencesContext(base: Context) : ContextWrapper(base) {
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        val defaultName = "${packageName}_preferences"
        return if (name == defaultName || name == CITY_PREFS_NAME || name == WEATHER_DATA_PREFS_NAME || name == WEATHER_CITY_CACHE_PREFS_NAME) {
            super.getSharedPreferences(PAGE_PREFS_NAME, mode)
        } else {
            super.getSharedPreferences(name, mode)
        }
    }

    companion object {
        const val PAGE_PREFS_NAME = "weather_page_widget_settings_v1"
        const val CITY_PREFS_NAME = "weather_homepage_cities_v1"
        const val WEATHER_DATA_PREFS_NAME = "weather_data_v1"
        const val WEATHER_CITY_CACHE_PREFS_NAME = "weather_homepage_cache_v1"
        const val PREFS_INITIALIZED = "weather_page_settings_initialized"
        private const val UNDO_PREFS_NAME = "weather_page_widget_settings_undo_v1"
        private const val UNDO_VALID = "__weather_page_copy_undo_valid"

        fun context(context: Context): Context =
            if (context is WeatherPagePreferencesContext) context
            else WeatherPagePreferencesContext(context)

        fun pagePreferences(context: Context): SharedPreferences =
            context.getSharedPreferences(PAGE_PREFS_NAME, Context.MODE_PRIVATE)

        fun ensureInitialized(context: Context) {
            val target = pagePreferences(context)
            if (target.getBoolean(PREFS_INITIALIZED, false)) return
            copyDesktopSettings(context, saveUndo = false)
            target.edit().putBoolean(PREFS_INITIALIZED, true).apply()
        }

        fun copyDesktopSettings(context: Context, saveUndo: Boolean = true) {
            val target = pagePreferences(context)
            val undo = context.getSharedPreferences(UNDO_PREFS_NAME, Context.MODE_PRIVATE)
            if (saveUndo) {
                val snapshot = target.all
                undo.edit().clear().apply()
                val editor = undo.edit()
                snapshot.forEach { (key, value) -> putValue(editor, key, value) }
                editor.putBoolean(UNDO_VALID, true).apply()
            }

            // Read the desktop stores from the application context so this wrapper
            // cannot redirect those reads into the page-only preference store.
            val desktopContext = context.applicationContext
            val desktopDefaultName = "${desktopContext.packageName}_preferences"
            val desktop = desktopContext.getSharedPreferences(desktopDefaultName, Context.MODE_PRIVATE)
            val desktopCities = desktopContext.getSharedPreferences(CITY_PREFS_NAME, Context.MODE_PRIVATE)
            val desktopData = desktopContext.getSharedPreferences(WEATHER_DATA_PREFS_NAME, Context.MODE_PRIVATE)
            val desktopCityCache = desktopContext.getSharedPreferences(WEATHER_CITY_CACHE_PREFS_NAME, Context.MODE_PRIVATE)
            val editor = target.edit().clear()
            desktop.all.forEach { (key, value) ->
                if (key.startsWith("weather_")) putValue(editor, key, value)
            }
            desktopCities.all.forEach { (key, value) -> putValue(editor, key, value) }
            desktopData.all.forEach { (key, value) -> putValue(editor, key, value) }
            desktopCityCache.all.forEach { (key, value) -> putValue(editor, key, value) }
            editor.putBoolean(PREFS_INITIALIZED, true).apply()
        }

        fun restoreBeforeCopy(context: Context): Boolean {
            val undo = context.getSharedPreferences(UNDO_PREFS_NAME, Context.MODE_PRIVATE)
            if (!undo.getBoolean(UNDO_VALID, false)) return false
            val target = pagePreferences(context)
            val editor = target.edit().clear()
            undo.all.forEach { (key, value) ->
                if (key != UNDO_VALID) putValue(editor, key, value)
            }
            editor.apply()
            undo.edit().clear().apply()
            return true
        }

        fun canRestoreBeforeCopy(context: Context): Boolean =
            context.getSharedPreferences(UNDO_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(UNDO_VALID, false)

        private fun putValue(editor: SharedPreferences.Editor, key: String, value: Any?) {
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    editor.putStringSet(key, value as Set<String>)
                }
            }
        }
    }
}
