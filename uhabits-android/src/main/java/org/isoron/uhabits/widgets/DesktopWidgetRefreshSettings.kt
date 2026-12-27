package org.isoron.uhabits.widgets

import android.content.Context

/** Shared settings for the four desktop-widget refresh scenarios. */
object DesktopWidgetRefreshSettings {
    const val PREFS_NAME = "desktop_widget_refresh_settings"
    const val MODE_SIMPLE = "simple"
    const val MODE_FULL = "full"
    const val MODE_RESET = "reset" // Legacy value retained for existing saved preferences.
    const val MODE_SIMULATED_RESTART = "simulated_restart"
    const val MODE_FAULT = "fault"

    const val KEY_DAILY_MODE = "daily_mode"
    const val KEY_INSTALL_MODE = "install_mode"
    const val KEY_BOOT_MODE = "boot_mode"
    const val KEY_MANUAL_MODE = "manual_mode"
    const val KEY_INSTALL_DELAY_SECONDS = "install_delay_seconds"
    const val KEY_BOOT_DELAY_SECONDS = "boot_delay_seconds"

    fun mode(context: Context, key: String, defaultFull: Boolean): String {
        val fallback = if (defaultFull) MODE_FULL else MODE_SIMPLE
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, fallback) ?: fallback
        return when (saved) {
            MODE_RESET, MODE_SIMULATED_RESTART -> MODE_SIMULATED_RESTART
            MODE_SIMPLE, MODE_FULL, MODE_FAULT -> saved
            else -> fallback
        }
    }

    fun isResetRefresh(context: Context, key: String): Boolean =
        mode(context, key, defaultFull = true) == MODE_RESET

    fun isFullRefresh(context: Context, key: String, defaultFull: Boolean): Boolean =
        mode(context, key, defaultFull) != MODE_SIMPLE

    fun delayMillis(context: Context, key: String, defaultSeconds: Int): Long {
        val seconds = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(key, defaultSeconds).coerceIn(5, 300)
        return seconds * 1000L
    }
}
