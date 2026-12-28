package org.isoron.uhabits.widgets

import android.content.Context
import androidx.preference.PreferenceManager

/**
 * User-adjustable vertical offsets for the two stack-mode marker rows.
 * Values are stored as dp and converted to pixels only when RemoteViews are built.
 */
object StackMarkerPositionSettings {
    const val KEY_HISTORY = "stack_marker_history_vertical_dp"
    const val KEY_CHECKMARK = "stack_marker_checkmark_vertical_dp"
    const val DEFAULT_HISTORY_DP = 6f
    const val DEFAULT_CHECKMARK_DP = 5f
    const val MIN_DP = 0f
    const val MAX_DP = 30f

    fun get(context: Context, key: String, defaultValue: Float): Float {
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getFloat(key, defaultValue)
            .coerceIn(MIN_DP, MAX_DP)
    }
}
