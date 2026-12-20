package org.isoron.uhabits.widgets

import android.content.Context

/**
 * Shared display-column preference for standalone and combined history widgets.
 */
object HistoryWidgetColumns {
    private const val PREFS = "history_widget_columns"
    private const val KEY = "week_columns"
    const val DEFAULT_COLUMNS = 6

    fun get(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY, DEFAULT_COLUMNS)
            .coerceIn(6, 7)

    fun set(context: Context, columns: Int) {
        require(columns == 6 || columns == 7)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY, columns)
            .apply()
    }
}
