package org.isoron.uhabits.widgets

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Temporary diagnostics for investigating multi-habit launcher refreshes.
 * The trace stays in the app's private files directory and is shared only
 * when the user explicitly taps the export item.
 */
object ComboWidgetTrace {
    private const val TAG = "ComboWidgetTrace"
    private const val FILE_NAME = "combo_widget_trace.log"
    private const val MAX_BYTES = 128 * 1024
    private const val KEEP_BYTES = 64 * 1024
    private const val PREFS_NAME = "diagnostic_trace_settings"
    private const val KEY_ENABLED = "recording_enabled"
    private val lock = Any()

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun log(context: Context, message: String) {
        if (!isEnabled(context)) return
        Log.i(TAG, message)
        try {
            synchronized(lock) {
                val file = File(context.applicationContext.filesDir, FILE_NAME)
                if (file.exists() && file.length() > MAX_BYTES) {
                    val tail = file.readBytes().takeLast(KEEP_BYTES).toByteArray()
                    file.writeBytes(tail)
                }
                file.appendText("${System.currentTimeMillis()} ${Thread.currentThread().name} $message\n")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to persist diagnostic trace", e)
        }
    }

    fun read(context: Context): String {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        return if (file.exists()) file.readText() else ""
    }

    /** Clears all previous diagnostic entries so the next reproduction starts clean. */
    fun clear(context: Context) {
        try {
            synchronized(lock) {
                val file = File(context.applicationContext.filesDir, FILE_NAME)
                if (file.exists()) file.writeText("")
            }
            Log.i(TAG, "Diagnostic trace cleared")
        } catch (e: Exception) {
            Log.w(TAG, "Unable to clear diagnostic trace", e)
            throw e
        }
    }
}
