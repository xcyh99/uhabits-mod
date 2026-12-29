package org.isoron.uhabits.utils

import android.content.Context
import org.json.JSONArray

/**
 * User-editable 20-slot palette used only by the special-date color menu.
 * An absent value means "use this theme's built-in defaults", so older
 * installations and older backup archives remain fully compatible.
 */
object SpecialDateColorPaletteStore {
    private const val PREFS = "special_date_color_palette"
    private const val KEY_COLORS = "colors"
    private const val SLOT_COUNT = 20

    fun getColors(context: Context): IntArray {
        val defaults = StyledResources(context).getPalette()
        return getStoredColors(context)?.takeIf { defaults.size == SLOT_COUNT } ?: defaults
    }

    /** Returns only an explicitly customized palette; safe to call without a themed UI context. */
    fun getStoredColors(context: Context): IntArray? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_COLORS, null) ?: return null
        return try {
            val values = JSONArray(raw)
            if (values.length() != SLOT_COUNT) return null
            IntArray(SLOT_COUNT) { index -> values.getInt(index) }
        } catch (_: Exception) {
            null
        }
    }

    fun setColor(context: Context, index: Int, color: Int) {
        require(index in 0 until SLOT_COUNT)
        val values = getColors(context)
        values[index] = color
        replaceColors(context, values)
    }

    fun reset(context: Context) {
        check(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_COLORS).commit()
        ) { "常用颜色恢复默认失败" }
    }

    fun replaceColors(context: Context, colors: IntArray) {
        require(colors.size == SLOT_COUNT) { "常用颜色必须正好包含20项" }
        val values = JSONArray()
        colors.forEach { values.put(it) }
        check(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_COLORS, values.toString()).commit()
        ) { "常用颜色保存失败" }
    }
}
