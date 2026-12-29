package org.isoron.uhabits.utils

import android.content.Context
import androidx.preference.PreferenceManager
import org.isoron.platform.gui.Color
import org.isoron.uhabits.core.ui.views.SpecialDateMarker
import org.json.JSONObject

/**
 * Stores date-corner markers independently from repetition values and notes.
 * Keys are scoped by habit ID and ISO date, so one date on one habit cannot
 * overwrite another habit's marker.
 */
object SpecialDateMarkerStore {
    private const val PREFS = "special_date_markers"

    private fun key(habitId: Long, date: String) = "${habitId}|${date}"

    fun getMarkers(context: Context, habitId: Long): Map<String, SpecialDateMarker> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prefix = "${habitId}|"
        val unified = getUnifiedSettings(context, habitId)
        val position = PreferenceManager.getDefaultSharedPreferences(context)
            .getString("pref_special_date_marker_position", "top_left") ?: "top_left"
        return prefs.all.mapNotNull { (key, raw) ->
            if (!key.startsWith(prefix) || key.removePrefix(prefix).startsWith("__unified_") || raw !is String) return@mapNotNull null
            try {
                val json = JSONObject(raw)
                if (!json.optBoolean("enabled", false)) return@mapNotNull null
                val date = key.removePrefix(prefix)
                val follows = if (unified.enabled) unified.followJournalColor else json.optBoolean("followJournal", true)
                val color = Color(if (unified.enabled) unified.color else json.optInt("color", 0xFFFFC107.toInt()))
                date to SpecialDateMarker(follows, color, position)
            } catch (_: Exception) {
                null
            }
        }.toMap()
    }


    data class UnifiedSettings(
        val enabled: Boolean,
        val followJournalColor: Boolean,
        val color: Int
    )

    private fun unifiedKey(habitId: Long) = "${habitId}|__unified_settings"

    fun getUnifiedSettings(context: Context, habitId: Long): UnifiedSettings {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(unifiedKey(habitId), null) ?: return UnifiedSettings(false, true, 0xFFFFC107.toInt())
        return try {
            val json = JSONObject(raw)
            UnifiedSettings(
                enabled = json.optBoolean("enabled", false),
                followJournalColor = json.optBoolean("followJournal", true),
                color = json.optInt("color", 0xFFFFC107.toInt())
            )
        } catch (_: Exception) {
            UnifiedSettings(false, true, 0xFFFFC107.toInt())
        }
    }

    fun setUnifiedEnabled(context: Context, habitId: Long, enabled: Boolean) {
        val current = getUnifiedSettings(context, habitId)
        setUnifiedColor(context, habitId, current.followJournalColor, current.color, enabled)
    }

    fun setUnifiedColor(
        context: Context,
        habitId: Long,
        followJournalColor: Boolean,
        color: Int,
        enabled: Boolean = getUnifiedSettings(context, habitId).enabled
    ) {
        val value = JSONObject()
            .put("enabled", enabled)
            .put("followJournal", followJournalColor)
            .put("color", color)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(unifiedKey(habitId), value.toString())
            .apply()
    }

    fun isEnabled(context: Context, habitId: Long, date: String): Boolean {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(habitId, date), null) ?: return false
        return try { JSONObject(raw).optBoolean("enabled", false) } catch (_: Exception) { false }
    }

    fun get(context: Context, habitId: Long, date: String): SpecialDateMarker? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(habitId, date), null) ?: return null
        return try {
            val json = JSONObject(raw)
            SpecialDateMarker(
                json.optBoolean("followJournal", true),
                Color(json.optInt("color", 0xFFFFC107.toInt()))
            )
        } catch (_: Exception) {
            null
        }
    }

    fun set(
        context: Context,
        habitId: Long,
        date: String,
        enabled: Boolean,
        followJournal: Boolean,
        color: Int
    ) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = key(habitId, date)
        val value = JSONObject()
            .put("enabled", enabled)
            .put("followJournal", followJournal)
            .put("color", color)
        prefs.edit().putString(key, value.toString()).apply()
    }

    fun getFavorites(context: Context): List<Pair<String, Int>> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("favorites", "[]") ?: "[]"
        return try {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val label = item.optString("label").trim()
                if (label.isBlank()) null else label to item.optInt("color", 0xFFFFC107.toInt())
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveFavorite(context: Context, label: String, color: Int) {
        val name = label.trim().take(24)
        if (name.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val values = getFavorites(context).filterNot { it.first.equals(name, ignoreCase = true) }
        val array = org.json.JSONArray()
        (values + (name to color)).forEach { (title, value) ->
            array.put(JSONObject().put("label", title).put("color", value))
        }
        prefs.edit().putString("favorites", array.toString()).apply()
    }

    fun allValues(context: Context): Map<String, String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .mapNotNull { (key, value) -> (value as? String)?.let { key to it } }
            .toMap()

    fun replaceAll(context: Context, values: Map<String, String>) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        values.forEach { (key, value) -> editor.putString(key, value) }
        check(editor.commit()) { "特殊日期标记恢复失败" }
    }
}
