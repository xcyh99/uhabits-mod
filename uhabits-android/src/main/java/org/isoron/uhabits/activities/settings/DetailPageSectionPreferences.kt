package org.isoron.uhabits.activities.settings

import android.content.SharedPreferences

/** Shared ordering/visibility plus global defaults and optional per-project overrides. */
internal object DetailPageSectionPreferences {
    data class Section(val key: String, val title: String)

    enum class DisplayMode(val label: String) {
        FORWARD("正向"),
        REVERSE("反向"),
        BOTH("正向和反向"),
        HIDDEN("隐藏")
    }

    enum class Scope(val label: String) {
        GLOBAL("总体"),
        PROJECT("单独项目")
    }

    val reversibleSectionKeys = setOf(
        "history", "overview", "score", "bar",
        "streak", "unmarked_streak", "frequency"
    )

    private const val KEY_SCOPE = "detail_section_mode_edit_scope"
    private const val KEY_MIGRATED = "detail_section_mode_legacy_migrated"
    private const val GLOBAL_PREFIX = "detail_section_mode_global_"
    private const val PROJECT_PREFIX = "detail_section_mode_"

    /** One-time migration: the earlier experimental build mistakenly saved the
     * user's choices as project-only. Preserve the current project's choices as
     * global defaults, then discard those unintended per-project overrides. */
    fun migrateLegacyProjectModes(prefs: SharedPreferences, currentHabitId: Long) {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val editor = prefs.edit()
        reversibleSectionKeys.forEach { key ->
            val projectKey = PROJECT_PREFIX + currentHabitId + "_" + key
            val globalKey = GLOBAL_PREFIX + key
            if (prefs.contains(projectKey) && !prefs.contains(globalKey)) {
                editor.putString(globalKey, prefs.getString(projectKey, DisplayMode.FORWARD.name))
            }
        }
        prefs.all.keys.filter {
            it.startsWith(PROJECT_PREFIX) && !it.startsWith(GLOBAL_PREFIX) && it != KEY_SCOPE && it != KEY_MIGRATED
        }.forEach { editor.remove(it) }
        editor.putBoolean(KEY_MIGRATED, true)
        check(editor.commit()) { "Unable to migrate detail section display preferences" }
    }

    fun selectedScope(prefs: SharedPreferences): Scope {
        val saved = prefs.getString(KEY_SCOPE, Scope.GLOBAL.name)
        return runCatching { Scope.valueOf(saved ?: "") }.getOrDefault(Scope.GLOBAL)
    }

    fun saveSelectedScope(prefs: SharedPreferences, scope: Scope) {
        check(prefs.edit().putString(KEY_SCOPE, scope.name).commit()) {
            "Unable to save detail section scope"
        }
    }

    fun globalDisplayMode(prefs: SharedPreferences, key: String): DisplayMode {
        val saved = prefs.getString(GLOBAL_PREFIX + key, DisplayMode.FORWARD.name)
        return runCatching { DisplayMode.valueOf(saved ?: "") }.getOrDefault(DisplayMode.FORWARD)
    }

    /** Project override wins; otherwise the project inherits the global setting. */
    fun displayMode(prefs: SharedPreferences, habitId: Long, key: String): DisplayMode {
        val projectKey = PROJECT_PREFIX + habitId + "_" + key
        if (habitId > 0L && prefs.contains(projectKey)) {
            val saved = prefs.getString(projectKey, DisplayMode.FORWARD.name)
            return runCatching { DisplayMode.valueOf(saved ?: "") }
                .getOrDefault(DisplayMode.FORWARD)
        }
        return globalDisplayMode(prefs, key)
    }

    fun displayModeForScope(
        prefs: SharedPreferences,
        scope: Scope,
        habitId: Long,
        key: String
    ): DisplayMode = if (scope == Scope.GLOBAL) {
        globalDisplayMode(prefs, key)
    } else {
        displayMode(prefs, habitId, key)
    }

    fun saveDisplayMode(
        prefs: SharedPreferences,
        scope: Scope,
        habitId: Long,
        key: String,
        mode: DisplayMode
    ) {
        if (key !in reversibleSectionKeys) return
        val targetKey = if (scope == Scope.GLOBAL) {
            GLOBAL_PREFIX + key
        } else {
            PROJECT_PREFIX + habitId + "_" + key
        }
        check(prefs.edit().putString(targetKey, mode.name).commit()) {
            "Unable to save detail section display mode"
        }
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
        check(editor.commit()) { "Unable to save detail section preferences" }
    }
}
