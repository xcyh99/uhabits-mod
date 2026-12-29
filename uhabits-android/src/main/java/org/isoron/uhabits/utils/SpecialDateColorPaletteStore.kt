package org.isoron.uhabits.utils

import android.content.Context
import org.json.JSONArray

/**
 * User-editable 20-slot palette used only by the special-date color menu.
 * The built-in defaults are a fixed, vivid set of easily distinguishable colors.
 */
object SpecialDateColorPaletteStore {
    private const val PREFS = "special_date_color_palette"
    private const val KEY_COLORS = "colors"
    private const val SLOT_COUNT = 20

    private val DEFAULT_COLORS = intArrayOf(
        0xFFF00000.toInt(), // 正红色
        0xFFFF4500.toInt(), // 朱红色
        0xFFFF8C00.toInt(), // 橙色
        0xFFFFC000.toInt(), // 橘黄色
        0xFFFFFF00.toInt(), // 明黄色
        0xFFE6B800.toInt(), // 金黄色
        0xFF7CFC00.toInt(), // 草绿色
        0xFF00C853.toInt(), // 翠绿色
        0xFF006400.toInt(), // 深绿色
        0xFF00A88F.toInt(), // 青绿色
        0xFF00CED1.toInt(), // 青色
        0xFF00BFFF.toInt(), // 天蓝色
        0xFF0055FF.toInt(), // 纯蓝色
        0xFF00008B.toInt(), // 深蓝色
        0xFF8000FF.toInt(), // 紫色
        0xFF9400D3.toInt(), // 紫罗兰
        0xFFFF1493.toInt(), // 玫红色
        0xFFFF69B4.toInt(), // 粉红色
        0xFF8B4513.toInt(), // 棕色
        0xFF202020.toInt()  // 黑色
    )

    fun getColors(context: Context): IntArray =
        getStoredColors(context) ?: DEFAULT_COLORS.copyOf()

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

    fun replaceColors(context: Context, colors: IntArray) {
        require(colors.size == SLOT_COUNT) { "常用颜色必须正好包含20项" }
        val values = JSONArray()
        colors.forEach { values.put(it) }
        check(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_COLORS, values.toString()).commit()
        ) { "常用颜色保存失败" }
    }

    /** Remove user overrides so the fixed 20-color defaults become active again. */
    fun reset(context: Context) {
        check(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_COLORS).commit()
        ) { "常用颜色恢复默认失败" }
    }
}
