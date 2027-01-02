package org.isoron.uhabits.activities.settings

import android.content.SharedPreferences

/** Shared, global visibility and ordering preferences for project detail sections. */
internal object DetailPageSectionPreferences {
    data class Section(val key: String, val title: String)

    enum class DisplayMode(val label: String) {
        FORWARD("正向"),
        REVERSE("反向"),
        BOTH("正向和反向"),
        HIDDEN("隐藏")
    }

    val reversibleSectionKeys = setOf(
        "history", "overview", "score", "bar",
        "streak", "unmarked_streak", "frequency"
    )

    fun displayMode(prefs: SharedPreferences, habitId: Long, key: String): DisplayMode {
        val saved = prefs.getString("detail_section_mode_" + habitId + "_" + key, null)
        return runCatching { DisplayMode.valueOf(saved ?: "") }.getOrDefault(DisplayMode.FORWARD)
    }

    fun saveDisplayMode(
        prefs: SharedPreferences,
        habitId: Long,
        key: String,
        mode: DisplayMode
    ) {
        if (sections.none { it.key == key }) return
        val allowed = if (key in reversibleSectionKeys) {
            DisplayMode.values().toList()
        } else {
            listOf(DisplayMode.FORWARD, DisplayMode.HIDDEN)
        }
        val safeMode = if (mode in allowed) mode else DisplayMode.FORWARD
        check(
            prefs.edit()
                .putString("detail_section_mode_" + habitId + "_" + key, safeMode.name)
                .commit()
        ) { "Unable to save project detail section mode" }
    }

    val sections = listOf(
        Section("history", "历史日历"),
        Section("notes", "备注与历史备注"),
        Section("overview", "完成概况"),
        Section("target", "目标进度"),
        Section("score", "得分趋势"),
        Section("bar", "历史统计"),
        Section("anniversary", "纪念日历史"),
        Section("streak", "连续打卡"),
        Section("unmarked_streak", "连续未打卡"),
        Section("frequency", "打卡频率")
    )

    private const val KEY_ORDER = "detail_section_order"
    private const val KEY_VISIBLE_PREFIX = "detail_section_visible_"

    fun orderedSections(prefs: SharedPreferences): List<Section> {
        val byKey = sections.associateBy { it.key }
        val savedKeys = prefs.getString(KEY_ORDER, null)
            ?.split(",")
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val ordered = savedKeys.distinct().mapNotNull { byKey[it] }
        return ordered + sections.filterNot { it.key in ordered.map(Section::key) }
    }

    fun isVisible(prefs: SharedPreferences, key: String): Boolean =
        prefs.getBoolean(KEY_VISIBLE_PREFIX + key, true)

    fun save(
        prefs: SharedPreferences,
        orderedKeys: List<String>,
        visibility: Map<String, Boolean>
    ) {
        val validKeys = sections.map { it.key }.toSet()
        val normalizedOrder = orderedKeys.filter { it in validKeys }.distinct() +
            sections.map { it.key }.filterNot { it in orderedKeys }
        val editor = prefs.edit().putString(KEY_ORDER, normalizedOrder.joinToString(","))
        sections.forEach { section ->
            editor.putBoolean(
                KEY_VISIBLE_PREFIX + section.key,
                visibility[section.key] ?: true
            )
        }
        // commit() makes the save durable before the dialog closes.
        check(editor.commit()) { "Unable to save detail section preferences" }
    }
}
