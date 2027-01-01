package org.isoron.uhabits.database

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import org.isoron.uhabits.widgets.WidgetRestoreStore
import org.isoron.uhabits.notifications.BigClockAlarmReceiver
import java.io.File
import java.io.IOException

/**
 * A portable data module participating in the full-app backup container.
 *
 * New features with their own persistent storage register one module here.
 * The database remains a separately managed core payload and legacy database
 * export/synchronization code does not use this registry.
 */
internal interface FullBackupModule {
    val id: String
    val entries: Set<String>
    // New modules are optional by default so archives created before a feature
    // existed remain restorable. Promote entries to required only with a
    // deliberate format migration.
    val requiredEntries: Set<String>
        get() = emptySet()

    fun export(context: Context, stagingRoot: File)
    fun validate(payloads: Map<String, ByteArray>)
    fun snapshot(context: Context, safetyRoot: File)
    fun restore(context: Context, restoreRoot: File)
    fun rollback(context: Context, safetyRoot: File)
}

internal object FullBackupModuleRegistry {
    const val FLOATING_TIMER_ENTRY = "modules/floating_timer_state.json"
    private const val FLOATING_TIMER_PREFS = "floating_timer_state"

    fun create(): List<FullBackupModule> = listOf(
        TimeRecordsModule,
        TimeRecordWidgetLinksModule,
        PictureWidgetConfigurationsModule,
        HabitWidgetConfigurationsModule,
        SimpleWidgetInstancesModule,
        WeatherHomepageCitiesModule,
        WeatherManualLocationModule,
        BigClockStateModule,
        BigClockFullscreenProfilesModule,
        FloatingTimerMultiModule,
        DesktopWidgetRefreshSettingsModule,
        AppPreferencesModule,
        FloatingTimerModule,
        SpecialDateMarkersModule,
        SpecialDateColorPaletteModule,
        DetailPageSectionsModule,
        FeatureSettingsModule
    )

    val requiredEntries: Set<String>
        get() = create().flatMap { it.requiredEntries }.toSet()

    val allEntries: Set<String>
        get() = create().flatMap { it.entries }.toSet()

    private object SpecialDateColorPaletteModule : FullBackupModule {
        private const val ENTRY = "settings/special_date_color_palette.json"
        override val id = "special_date_color_palette"
        override val entries = setOf(ENTRY)
        // Optional so archives created before editable palette support remain restorable.
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            // Store only user overrides. This avoids resolving theme attributes
            // from the application context during a background backup.
            val colors = org.isoron.uhabits.utils.SpecialDateColorPaletteStore.getStoredColors(context)
            val values = JSONArray()
            colors?.forEach { values.put(it) }
            writePayload(
                stagingRoot,
                ENTRY,
                JSONObject()
                    .put("format", "SHIZI_SPECIAL_DATE_COLOR_PALETTE")
                    .put("version", 1)
                    .put("customized", colors != null)
                    .put("colors", values)
                    .toString()
            )
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val colors = root.optJSONArray("colors")
            val customized = root.optBoolean("customized", false)
            if (root.optString("format") != "SHIZI_SPECIAL_DATE_COLOR_PALETTE" ||
                root.optInt("version", -1) != 1 ||
                colors == null ||
                (customized && colors.length() != 20) ||
                (!customized && colors.length() != 0)
            ) throw IOException("特殊日期常用颜色备份格式不受支持")
            for (index in 0 until colors.length()) {
                if (colors.opt(index) !is Number) {
                    throw IOException("特殊日期常用颜色数据无效：第${index + 1}项")
                }
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val root = JSONObject(readPayload(restoreRoot, ENTRY))
            if (root.optBoolean("customized", false)) {
                val colors = root.getJSONArray("colors")
                val restored = IntArray(20) { index -> colors.getInt(index) }
                org.isoron.uhabits.utils.SpecialDateColorPaletteStore.replaceColors(context, restored)
            } else {
                org.isoron.uhabits.utils.SpecialDateColorPaletteStore.reset(context)
            }
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    /**
     * Portable visibility and ordering settings for the project detail-page sections.
     * These preferences live in their own SharedPreferences file, not AndroidX defaults.
     */
    private object DetailPageSectionsModule : FullBackupModule {
        private const val ENTRY = "settings/detail_page_sections.json"
        private const val PREFS = "detail_habit_navigation"
        override val id = "detail_page_sections"
        override val entries = setOf(ENTRY)
        // Optional for archives created before this module was introduced.
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            writePayload(
                stagingRoot,
                ENTRY,
                encodePreferences(preferences, excludeDeviceLocal = false).toString()
            )
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            validatePreferencesDocument(jsonPayload(payloads, ENTRY), "详情页板块设置")
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            restorePreferencesDocument(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                JSONObject(readPayload(restoreRoot, ENTRY)),
                clearExisting = true,
                skipDeviceLocal = false
            )
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    /**
     * User-owned settings stored outside AndroidX defaults. Runtime-only long-light
     * state (active mode, end time and original system timeout) is deliberately excluded.
     */
    private object FeatureSettingsModule : FullBackupModule {
        private const val ENTRY = "settings/feature_preferences.json"
        private const val COUNTER_PREFS = "click_counter_v1"
        private const val WIDGET_APPEARANCE_PREFS = "widget_appearance"
        private const val PUZZLE_PREFS = "puzzle_games"
        private const val LONGLIGHT_PREFS = "changliang_state"
        private val longLightPortableKeys = setOf("last_mode", "last_duration", "auto_stop_screen_off")

        override val id = "feature_settings"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        private fun prefs(context: Context, name: String) =
            context.getSharedPreferences(name, Context.MODE_PRIVATE)

        override fun export(context: Context, stagingRoot: File) {
            val values = JSONObject()
                .put("counter", encodePreferences(prefs(context, COUNTER_PREFS), excludeDeviceLocal = false))
                .put("longlight_widget_appearance", encodePreferences(prefs(context, WIDGET_APPEARANCE_PREFS), excludeDeviceLocal = false))
                .put("puzzle_games", encodePreferences(prefs(context, PUZZLE_PREFS), excludeDeviceLocal = false))
                .put("longlight_preferences", encodePreferences(
                    prefs(context, LONGLIGHT_PREFS),
                    excludeDeviceLocal = false,
                    includeKeys = longLightPortableKeys
                ))
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_FEATURE_SETTINGS")
                .put("version", 1)
                .put("preferences", values)
                .toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val values = root.optJSONObject("preferences")
            val expected = setOf("counter", "longlight_widget_appearance", "puzzle_games", "longlight_preferences")
            if (root.optString("format") != "SHIZI_FEATURE_SETTINGS" ||
                root.optInt("version", -1) != 1 || values == null ||
                values.keys().asSequence().toSet() != expected
            ) throw IOException("功能设置备份格式不受支持")
            expected.forEach { key ->
                val document = values.optJSONObject(key)
                    ?: throw IOException("功能设置备份缺少数据：$key")
                validatePreferencesDocument(document, "功能设置/$key")
            }
            val longLight = values.getJSONObject("longlight_preferences").getJSONObject("values")
            longLight.keys().forEach { key ->
                if (key !in longLightPortableKeys) throw IOException("长亮偏好包含不允许恢复的运行状态：$key")
            }
            if (longLight.has("last_mode") &&
                longLight.getJSONObject("last_mode").optString("value") !in setOf("always", "timer", "off")
            ) throw IOException("长亮上次模式无效")
            if (longLight.has("last_duration")) {
                val duration = longLight.getJSONObject("last_duration").opt("value") as? Number
                    ?: throw IOException("长亮上次定时时长无效")
                if (duration.toLong() !in 0L..86_400_000L) throw IOException("长亮上次定时时长超出范围")
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val values = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONObject("preferences")
            restorePreferencesDocument(
                prefs(context, COUNTER_PREFS), values.getJSONObject("counter"),
                clearExisting = true, skipDeviceLocal = false
            )
            restorePreferencesDocument(
                prefs(context, WIDGET_APPEARANCE_PREFS), values.getJSONObject("longlight_widget_appearance"),
                clearExisting = true, skipDeviceLocal = false
            )
            restorePreferencesDocument(
                prefs(context, PUZZLE_PREFS), values.getJSONObject("puzzle_games"),
                clearExisting = true, skipDeviceLocal = false
            )
            restorePreferencesDocument(
                prefs(context, LONGLIGHT_PREFS), values.getJSONObject("longlight_preferences"),
                clearExisting = false, skipDeviceLocal = false, onlyKeys = longLightPortableKeys
            )
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    private object SpecialDateMarkersModule : FullBackupModule {
        private const val ENTRY = "modules/special_date_markers.json"
        override val id = "special_date_markers"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val values = JSONObject()
            org.isoron.uhabits.utils.SpecialDateMarkerStore.allValues(context)
                .forEach { (key, value) -> values.put(key, value) }
            writePayload(
                stagingRoot,
                ENTRY,
                JSONObject()
                    .put("format", "SHIZI_SPECIAL_DATE_MARKERS")
                    .put("version", 1)
                    .put("values", values)
                    .toString()
            )
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            if (root.optString("format") != "SHIZI_SPECIAL_DATE_MARKERS" ||
                root.optInt("version", -1) != 1 ||
                root.optJSONObject("values") == null
            ) throw IOException("特殊日期标记备份格式不受支持")
            val values = root.getJSONObject("values")
            values.keys().forEach { key ->
                if (values.get(key) !is String) throw IOException("特殊日期标记数据无效：$key")
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val values = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONObject("values")
            val restored = linkedMapOf<String, String>()
            values.keys().forEach { key -> restored[key] = values.getString(key) }
            org.isoron.uhabits.utils.SpecialDateMarkerStore.replaceAll(context, restored)
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    private object TimeRecordsModule : FullBackupModule {
        private const val ENTRY = "modules/time_records.json"
        override val id = "time_records"
        override val entries = setOf(ENTRY)
        override val requiredEntries = entries

        override fun export(context: Context, stagingRoot: File) {
            val raw = context.getSharedPreferences("time_records_data", Context.MODE_PRIVATE)
                .getString("records", "[]") ?: "[]"
            val document = JSONObject()
                .put("format", "SHIZI_TIME_RECORDS")
                .put("version", 1)
                .put("records", JSONArray(raw))
            writePayload(stagingRoot, ENTRY, document.toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            if (root.optString("format") != "SHIZI_TIME_RECORDS" ||
                root.optInt("version", -1) != 1 ||
                root.optJSONArray("records") == null
            ) throw IOException("时间记录备份格式不受支持")
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val records = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONArray("records")
            if (!context.getSharedPreferences("time_records_data", Context.MODE_PRIVATE)
                    .edit().putString("records", records.toString()).commit()
            ) throw IOException("时间记录恢复失败")
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    private object TimeRecordWidgetLinksModule : FullBackupModule {
        private const val ENTRY = "widgets/time_record_widget_links.json"
        override val id = "time_record_widget_links"
        override val entries = setOf(ENTRY)
        override val requiredEntries = entries

        override fun export(context: Context, stagingRoot: File) {
            val preferences = context.getSharedPreferences("time_record_widget_links", Context.MODE_PRIVATE)
            val values = JSONObject()
            preferences.all.toSortedMap().forEach { (key, value) ->
                if (value is String) values.put(key, value)
            }
            org.isoron.uhabits.widgets.WidgetRestoreStore.pending(context)
                .filter { it.type == "time_record" && it.providerClass == org.isoron.uhabits.widgets.TimeRecordWidgetProvider::class.java.name }
                .forEach { item -> item.recordId?.let { values.put(item.sourceWidgetId.toString(), it) } }
            val document = JSONObject()
                .put("format", "SHIZI_WIDGET_LINKS")
                .put("version", 1)
                .put("values", values)
            writePayload(stagingRoot, ENTRY, document.toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            if (root.optString("format") != "SHIZI_WIDGET_LINKS" ||
                root.optInt("version", -1) != 1 ||
                root.optJSONObject("values") == null
            ) throw IOException("小组件配置备份格式不受支持")
            val values = root.getJSONObject("values")
            values.keys().forEach { key ->
                if (values.get(key) !is String) throw IOException("小组件配置值无效：$key")
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val values = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONObject("values")
            val providerClass = org.isoron.uhabits.widgets.TimeRecordWidgetProvider::class.java.name
            val restored = values.keys().asSequence().mapNotNull { key ->
                val sourceId = key.toIntOrNull() ?: return@mapNotNull null
                val recordId = values.optString(key).takeIf { it.isNotBlank() } ?: return@mapNotNull null
                org.isoron.uhabits.widgets.WidgetRestoreStore.Config(
                    sourceWidgetId = sourceId,
                    providerClass = providerClass,
                    habitIds = emptyList(),
                    type = "time_record",
                    recordId = recordId
                )
            }.toList()
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "time_record", restored)
        }

        override fun rollback(context: Context, safetyRoot: File) {
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "time_record", emptyList())
            restore(context, safetyRoot)
        }
    }


    /**
     * Portable picture-widget settings only. Photos and thumbnails are excluded
     * so a full backup remains a compact data archive.
     */
    private object PictureWidgetConfigurationsModule : FullBackupModule {
        private const val ENTRY = "widgets/picture_widget_configurations.json"
        override val id = "picture_widget_configurations"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val prefs = context.getSharedPreferences(
                org.isoron.uhabits.widgets.PictureShortcutWidgetProvider.PREFS, Context.MODE_PRIVATE
            )
            val configs = linkedMapOf<Int, JSONObject>()
            val ids = prefs.all.keys.mapNotNull { key ->
                Regex("^(\\d+)_(left|right|split|splitY|imageMode|topLeft|topRight|bottomLeft|bottomRight)$")
                    .matchEntire(key)?.groupValues?.get(1)?.toIntOrNull()
            }.toSet()
            ids.forEach { id ->
                val left = prefs.getString("${id}_left", null)
                val right = prefs.getString("${id}_right", null)
                if (left != null || right != null || prefs.contains("${id}_split") ||
                    prefs.contains("${id}_splitY") || prefs.contains("${id}_imageMode")
                ) {
                    val mode = prefs.getString("${id}_imageMode", "fit") ?: "fit"
                    val topLeft = prefs.getString("${id}_topLeft", left ?: "feature:__feature_center")
                    val topRight = prefs.getString("${id}_topRight", right ?: "feature:__settings")
                    val bottomLeft = prefs.getString("${id}_bottomLeft", left ?: "feature:__feature_center")
                    val bottomRight = prefs.getString("${id}_bottomRight", right ?: "feature:__settings")
                    configs[id] = JSONObject()
                        .put("sourceWidgetId", id)
                        .put("sourceUri", prefs.getString("${id}_sourceUri", null))
                        .put("left", left ?: topLeft)
                        .put("right", right ?: topRight)
                        .put("split", prefs.getInt("${id}_split", 5).coerceIn(1, 9))
                        .put("splitY", prefs.getInt("${id}_splitY", 5).coerceIn(1, 9))
                        .put("topLeft", topLeft)
                        .put("topRight", topRight)
                        .put("bottomLeft", bottomLeft)
                        .put("bottomRight", bottomRight)
                        .put("imageMode", if (mode in setOf("fit", "stretch", "crop")) mode else "fit")
                }
            }
            org.isoron.uhabits.widgets.PictureWidgetRestoreStore.pending(context).forEach { item ->
                configs[item.sourceWidgetId] = JSONObject()
                    .put("sourceWidgetId", item.sourceWidgetId)
                    .put("left", item.left).put("right", item.right)
                    .put("split", item.split).put("splitY", 5)
                    .put("topLeft", item.left).put("topRight", item.right)
                    .put("bottomLeft", item.left).put("bottomRight", item.right)
                    .put("imageMode", item.imageMode)
            }
            org.isoron.uhabits.widgets.WidgetRestoreStore.pending(context)
                .filter { it.type == "picture" }
                .forEach { item ->
                    val left = item.pictureLeft ?: "feature:__feature_center"
                    val right = item.pictureRight ?: "feature:__settings"
                    configs[item.sourceWidgetId] = JSONObject()
                        .put("sourceWidgetId", item.sourceWidgetId)
                        .put("left", left).put("right", right)
                        .put("split", item.pictureSplit)
                        .put("splitY", item.pictureSplitY)
                        .put("topLeft", item.pictureTopLeft ?: left)
                        .put("topRight", item.pictureTopRight ?: right)
                        .put("bottomLeft", item.pictureBottomLeft ?: left)
                        .put("bottomRight", item.pictureBottomRight ?: right)
                        .put("imageMode", item.pictureImageMode)
                        .put("sourceUri", item.pictureSourceUri)
                }
            val array = JSONArray()
            configs.values.forEach { array.put(it) }
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_PICTURE_WIDGET_CONFIGS")
                .put("version", 1).put("configs", array).toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val configs = root.optJSONArray("configs")
            if (root.optString("format") != "SHIZI_PICTURE_WIDGET_CONFIGS" ||
                root.optInt("version", -1) != 1 || configs == null
            ) throw IOException("图片组件配置备份格式不受支持")
            for (index in 0 until configs.length()) {
                val item = configs.optJSONObject(index) ?: throw IOException("图片组件配置项无效")
                val split = item.optInt("split", -1)
                val splitY = item.optInt("splitY", 5)
                if (item.optInt("sourceWidgetId", -1) < 0 ||
                    item.opt("left") !is String || item.opt("right") !is String ||
                    split !in 1..9 || splitY !in 1..9 ||
                    item.optString("imageMode") !in setOf("fit", "stretch", "crop") ||
                    (item.has("sourceUri") && item.opt("sourceUri") !is String && item.opt("sourceUri") != JSONObject.NULL) ||
                    listOf("topLeft", "topRight", "bottomLeft", "bottomRight").any { key ->
                        item.has(key) && item.opt(key) !is String
                    }
                ) throw IOException("图片组件配置字段无效")
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val array = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONArray("configs")
            val providerClass = org.isoron.uhabits.widgets.PictureShortcutWidgetProvider::class.java.name
            val restored = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                val left = item.getString("left")
                val right = item.getString("right")
                org.isoron.uhabits.widgets.WidgetRestoreStore.Config(
                    sourceWidgetId = item.getInt("sourceWidgetId"),
                    providerClass = providerClass,
                    habitIds = emptyList(),
                    type = "picture",
                    pictureLeft = left,
                    pictureRight = right,
                    pictureSplit = item.getInt("split"),
                    pictureImageMode = item.getString("imageMode"),
                    pictureSplitY = item.optInt("splitY", 5).coerceIn(1, 9),
                    pictureTopLeft = if (item.has("topLeft")) item.optString("topLeft") else left,
                    pictureTopRight = if (item.has("topRight")) item.optString("topRight") else right,
                    pictureBottomLeft = if (item.has("bottomLeft")) item.optString("bottomLeft") else left,
                    pictureBottomRight = if (item.has("bottomRight")) item.optString("bottomRight") else right,
                    pictureSourceUri = item.optString("sourceUri").takeIf { it.isNotBlank() }
                )
            }
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "picture", restored)
        }

        override fun rollback(context: Context, safetyRoot: File) {
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "picture", emptyList())
            restore(context, safetyRoot)
        }
    }


    /**
     * Stores the habit selections for each habit-based widget instance.
     * Widget IDs are device-local, so restore records are queued and rebound
     * only after the launcher allocates a new ID.
     */
    private object HabitWidgetConfigurationsModule : FullBackupModule {
        private const val ENTRY = "widgets/habit_widget_configurations.json"
        override val id = "habit_widget_configurations"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val manager = android.appwidget.AppWidgetManager.getInstance(context)
            val widgetPreferences = org.isoron.uhabits.core.preferences.WidgetPreferences(
                org.isoron.uhabits.preferences.SharedPreferencesStorage(context)
            )
            val configs = JSONArray()
            val seenKeys = mutableSetOf<String>()
            manager.installedProviders
                .mapNotNull { it.provider }
                .filter { it.packageName == context.packageName }
                .distinct()
                .forEach { provider ->
                    val providerClass = runCatching {
                        Class.forName(provider.className)
                    }.getOrNull() ?: return@forEach
                    if (!org.isoron.uhabits.widgets.BaseWidgetProvider::class.java.isAssignableFrom(providerClass)) {
                        return@forEach
                    }
                    manager.getAppWidgetIds(provider).forEach { widgetId ->
                        val habitIds = widgetPreferences.getHabitIdsFromWidgetId(widgetId)
                        if (habitIds.isNotEmpty()) {
                            seenKeys.add("${provider.className}#${widgetId}")
                            val ids = JSONArray()
                            habitIds.forEach { ids.put(it) }
                            configs.put(JSONObject()
                                .put("sourceWidgetId", widgetId)
                                .put("providerClass", provider.className)
                                .put("habitIds", ids)
                                .put("displayMode", widgetPreferences.getWidgetDisplayMode(widgetId))
                                .put("unmarkedBgColor", widgetPreferences.getUnmarkedCardBackgroundColor(widgetId) ?: JSONObject.NULL)
                                .put("unmarkedBgAlpha", widgetPreferences.getUnmarkedCardBackgroundAlpha(widgetId))
                                .put("historyBgColor", widgetPreferences.getHistoryCardBackgroundColor(widgetId) ?: JSONObject.NULL)
                                .put("historyBgAlpha", widgetPreferences.getHistoryCardBackgroundAlpha(widgetId)))
                        }
                    }
                }
            org.isoron.uhabits.widgets.WidgetRestoreStore.pending(context)
                .filter { it.type == "habit" && seenKeys.add("${it.providerClass}#${it.sourceWidgetId}") }
                .forEach { item ->
                    val ids = JSONArray()
                    item.habitIds.forEach { ids.put(it) }
                    configs.put(JSONObject()
                        .put("sourceWidgetId", item.sourceWidgetId)
                        .put("providerClass", item.providerClass)
                        .put("habitIds", ids)
                        .put("displayMode", item.displayMode)
                        .put("unmarkedBgColor", item.unmarkedBgColor ?: JSONObject.NULL)
                        .put("unmarkedBgAlpha", item.unmarkedBgAlpha)
                        .put("historyBgColor", item.historyBgColor ?: JSONObject.NULL)
                        .put("historyBgAlpha", item.historyBgAlpha))
                }
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_HABIT_WIDGET_CONFIGS")
                .put("version", 1)
                .put("configs", configs)
                .toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val configs = root.optJSONArray("configs")
            if (root.optString("format") != "SHIZI_HABIT_WIDGET_CONFIGS" ||
                root.optInt("version", -1) != 1 || configs == null
            ) throw IOException("习惯组件配置备份格式不受支持")
            val seen = mutableSetOf<String>()
            for (index in 0 until configs.length()) {
                val item = configs.optJSONObject(index) ?: throw IOException("习惯组件配置项无效")
                val sourceId = item.optInt("sourceWidgetId", -1)
                val provider = item.optString("providerClass")
                val ids = item.optJSONArray("habitIds")
                if (sourceId < 0 || provider.isBlank() || ids == null || ids.length() == 0 ||
                    !seen.add("$provider#$sourceId")
                ) throw IOException("习惯组件配置字段无效")
                for (i in 0 until ids.length()) {
                    if (ids.opt(i) !is Number || ids.optLong(i) <= 0L) {
                        throw IOException("习惯组件包含无效的习惯编号")
                    }
                }
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val array = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONArray("configs")
            val manager = android.appwidget.AppWidgetManager.getInstance(context)
            val widgetPreferences = org.isoron.uhabits.core.preferences.WidgetPreferences(
                org.isoron.uhabits.preferences.SharedPreferencesStorage(context)
            )
            val restored = (0 until array.length()).map { index -> array.getJSONObject(index) }
            val pending = mutableListOf<WidgetRestoreStore.Config>()

            // AppWidget IDs are launcher-local. Never pair source and target instances
            // by sorting those IDs: first match the complete saved configuration against
            // the target widget's current configuration. If only one source and one target
            // remain, the mapping is unambiguous. Ambiguous leftovers stay pending so they
            // cannot silently overwrite the wrong widget.
            restored.groupBy { it.getString("providerClass") }.forEach { (providerClass, sourceConfigs) ->
                val targetIds = manager.getAppWidgetIds(
                    android.content.ComponentName(context, providerClass)
                ).toList()

                fun sourceSignature(item: JSONObject): String {
                    val ids = item.getJSONArray("habitIds")
                    val habitKey = (0 until ids.length()).joinToString(",") { ids.getLong(it).toString() }
                    val unmarkedColor = if (item.isNull("unmarkedBgColor")) "null" else item.optInt("unmarkedBgColor").toString()
                    val historyColor = if (item.isNull("historyBgColor")) "null" else item.optInt("historyBgColor").toString()
                    return listOf(
                        habitKey,
                        item.optInt("displayMode", 0).toString(),
                        unmarkedColor,
                        item.optInt("unmarkedBgAlpha", 255).toString(),
                        historyColor,
                        item.optInt("historyBgAlpha", 255).toString()
                    ).joinToString("|")
                }

                fun targetSignature(widgetId: Int): String {
                    return listOf(
                        widgetPreferences.getHabitIdsFromWidgetId(widgetId).joinToString(","),
                        widgetPreferences.getWidgetDisplayMode(widgetId).toString(),
                        widgetPreferences.getUnmarkedCardBackgroundColor(widgetId)?.toString() ?: "null",
                        widgetPreferences.getUnmarkedCardBackgroundAlpha(widgetId).toString(),
                        widgetPreferences.getHistoryCardBackgroundColor(widgetId)?.toString() ?: "null",
                        widgetPreferences.getHistoryCardBackgroundAlpha(widgetId).toString()
                    ).joinToString("|")
                }

                fun applyConfig(item: JSONObject, targetId: Int) {
                    widgetPreferences.removeWidget(targetId)
                    val habitIds = item.getJSONArray("habitIds")
                    widgetPreferences.addWidget(
                        targetId,
                        LongArray(habitIds.length()) { habitIds.getLong(it) }
                    )
                    widgetPreferences.setWidgetDisplayMode(targetId, item.optInt("displayMode", 0))
                    widgetPreferences.setUnmarkedCardBackgroundColor(
                        targetId,
                        if (item.isNull("unmarkedBgColor")) null else item.optInt("unmarkedBgColor")
                    )
                    widgetPreferences.setUnmarkedCardBackgroundAlpha(
                        targetId, item.optInt("unmarkedBgAlpha", 255)
                    )
                    widgetPreferences.setHistoryCardBackgroundColor(
                        targetId,
                        if (item.isNull("historyBgColor")) null else item.optInt("historyBgColor")
                    )
                    widgetPreferences.setHistoryCardBackgroundAlpha(
                        targetId, item.optInt("historyBgAlpha", 255)
                    )
                }

                val remainingSources = sourceConfigs.toMutableList()
                val remainingTargets = targetIds.toMutableList()
                val sourceGroups = sourceConfigs.groupBy(::sourceSignature)
                val targetGroups = targetIds.groupBy(::targetSignature)

                sourceGroups.forEach { (signature, configs) ->
                    val matchingTargets = targetGroups[signature].orEmpty()
                    val matchCount = minOf(configs.size, matchingTargets.size)
                    repeat(matchCount) { index ->
                        applyConfig(configs[index], matchingTargets[index])
                        remainingSources.remove(configs[index])
                        remainingTargets.remove(matchingTargets[index])
                    }
                }

                if (remainingSources.size == 1 && remainingTargets.size == 1) {
                    applyConfig(remainingSources.single(), remainingTargets.single())
                    remainingSources.clear()
                    remainingTargets.clear()
                }

                remainingSources.forEach { item ->
                    val ids = item.getJSONArray("habitIds")
                    pending.add(WidgetRestoreStore.Config(
                        sourceWidgetId = item.getInt("sourceWidgetId"),
                        providerClass = providerClass,
                        habitIds = (0 until ids.length()).map { ids.getLong(it) },
                        displayMode = item.optInt("displayMode", 0),
                        unmarkedBgColor = if (item.isNull("unmarkedBgColor")) null else item.optInt("unmarkedBgColor"),
                        unmarkedBgAlpha = item.optInt("unmarkedBgAlpha", 255),
                        historyBgColor = if (item.isNull("historyBgColor")) null else item.optInt("historyBgColor"),
                        historyBgAlpha = item.optInt("historyBgAlpha", 255)
                    ))
                }
            }
            WidgetRestoreStore.replaceType(context, "habit", pending)
        }

        override fun rollback(context: Context, safetyRoot: File) {
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "habit", emptyList())
            restore(context, safetyRoot)
        }
    }


    /**
     * Clock and batch-add widgets have no per-instance settings. Their global
     * display preferences are backed up separately; this module preserves the
     * number and provider type of their desktop instances.
     */
    private object SimpleWidgetInstancesModule : FullBackupModule {
        private const val ENTRY = "widgets/simple_widget_instances.json"
        override val id = "simple_widget_instances"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        private val providerClasses = setOf(
            org.isoron.uhabits.widgets.DigitalClockWidgetProvider::class.java.name,
            org.isoron.uhabits.widgets.BatchAddWidgetProvider::class.java.name
        )

        override fun export(context: Context, stagingRoot: File) {
            val manager = android.appwidget.AppWidgetManager.getInstance(context)
            val configs = JSONArray()
            manager.installedProviders
                .mapNotNull { it.provider }
                .filter { it.packageName == context.packageName && it.className in providerClasses }
                .distinct()
                .forEach { provider ->
                    manager.getAppWidgetIds(provider).forEach { widgetId ->
                        configs.put(JSONObject()
                            .put("sourceWidgetId", widgetId)
                            .put("providerClass", provider.className)
                            .put("type", "simple"))
                    }
                }
            org.isoron.uhabits.widgets.WidgetRestoreStore.pending(context)
                .filter { it.type == "simple" && it.providerClass in providerClasses }
                .forEach { item ->
                    if ((0 until configs.length()).none { index ->
                        val existing = configs.getJSONObject(index)
                        existing.optInt("sourceWidgetId") == item.sourceWidgetId &&
                            existing.optString("providerClass") == item.providerClass
                    }) {
                        configs.put(JSONObject()
                            .put("sourceWidgetId", item.sourceWidgetId)
                            .put("providerClass", item.providerClass)
                            .put("type", "simple"))
                    }
                }
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_SIMPLE_WIDGET_INSTANCES")
                .put("version", 1)
                .put("configs", configs)
                .toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val configs = root.optJSONArray("configs")
            if (root.optString("format") != "SHIZI_SIMPLE_WIDGET_INSTANCES" ||
                root.optInt("version", -1) != 1 || configs == null
            ) throw IOException("其他组件实例备份格式不受支持")
            val seen = mutableSetOf<String>()
            for (index in 0 until configs.length()) {
                val item = configs.optJSONObject(index) ?: throw IOException("组件实例配置项无效")
                val sourceId = item.optInt("sourceWidgetId", -1)
                val provider = item.optString("providerClass")
                if (sourceId < 0 || provider !in providerClasses ||
                    item.optString("type") != "simple" ||
                    !seen.add("$provider#$sourceId")
                ) throw IOException("组件实例配置字段无效")
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val array = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONArray("configs")
            val restored = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                org.isoron.uhabits.widgets.WidgetRestoreStore.Config(
                    sourceWidgetId = item.getInt("sourceWidgetId"),
                    providerClass = item.getString("providerClass"),
                    habitIds = emptyList(),
                    type = "simple"
                )
            }
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "simple", restored)
        }

        override fun rollback(context: Context, safetyRoot: File) {
            org.isoron.uhabits.widgets.WidgetRestoreStore.replaceType(context, "simple", emptyList())
            restore(context, safetyRoot)
        }
    }

    /** Portable city shortcuts and selection state for the weather homepage. */
    private object WeatherHomepageCitiesModule : FullBackupModule {
        private const val ENTRY = "settings/weather_homepage_cities.json"
        private const val PREFS = "weather_homepage_cities_v1"
        private val allowedKeys = setOf(
            "cities", "selected_city", "manual_default_city", "forecast_days_by_city"
        )

        override val id = "weather_homepage_cities"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val values = JSONObject()
            preferences.all.toSortedMap().forEach { (key, value) ->
                if (key in allowedKeys && value is String) values.put(key, value)
            }
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_WEATHER_HOMEPAGE_CITIES")
                .put("version", 1)
                .put("values", values)
                .toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val values = root.optJSONObject("values")
            if (root.optString("format") != "SHIZI_WEATHER_HOMEPAGE_CITIES" ||
                root.optInt("version", -1) != 1 || values == null
            ) throw IOException("天气城市列表备份格式不受支持")
            values.keys().forEach { key ->
                if (key !in allowedKeys || values.opt(key) !is String) {
                    throw IOException("天气城市列表备份字段无效：$key")
                }
            }
            if (values.has("forecast_days_by_city")) {
                val overrides = try { JSONObject(values.getString("forecast_days_by_city")) }
                catch (error: Exception) { throw IOException("天气城市预报天数数据损坏", error) }
                overrides.keys().forEach { cityKey ->
                    val parts = cityKey.split(",")
                    val latitude = parts.getOrNull(0)?.toDoubleOrNull()
                    val longitude = parts.getOrNull(1)?.toDoubleOrNull()
                    val days = (overrides.opt(cityKey) as? Number)?.toInt()
                    if (parts.size != 2 || latitude == null || longitude == null ||
                        !latitude.isFinite() || !longitude.isFinite() ||
                        latitude !in -90.0..90.0 || longitude !in -180.0..180.0 ||
                        days == null || days !in 7..16
                    ) throw IOException("天气城市预报天数设置无效：$cityKey")
                }
            }
            if (values.has("cities")) {
                val cities = try { JSONArray(values.getString("cities")) }
                catch (error: Exception) { throw IOException("天气城市列表数据损坏", error) }
                for (index in 0 until cities.length()) {
                    val city = cities.optJSONObject(index)
                        ?: throw IOException("天气城市列表包含无效项目")
                    val name = city.optString("name").trim()
                    val latitude = city.optDouble("lat", Double.NaN)
                    val longitude = city.optDouble("lon", Double.NaN)
                    if (name.isBlank() || !latitude.isFinite() || !longitude.isFinite() ||
                        latitude !in -90.0..90.0 || longitude !in -180.0..180.0
                    ) throw IOException("天气城市列表包含无效坐标或名称")
                }
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val values = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONObject("values")
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val editor = preferences.edit().clear()
            values.keys().forEach { key -> editor.putString(key, values.getString(key)) }
            if (!editor.commit()) throw IOException("天气城市列表恢复失败")
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    /** Portable manual weather location; forecast payloads and timestamps remain local cache. */
    private object WeatherManualLocationModule : FullBackupModule {
        private const val ENTRY = "settings/weather_manual_location.json"
        private const val PREFS = "weather_data_v1"
        private val keys = setOf("city", "latitude", "longitude")

        override val id = "weather_manual_location"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val values = JSONObject()
            keys.forEach { key -> prefs.getString(key, null)?.let { values.put(key, it) } }
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_WEATHER_MANUAL_LOCATION")
                .put("version", 1)
                .put("values", values)
                .toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val values = root.optJSONObject("values")
            if (root.optString("format") != "SHIZI_WEATHER_MANUAL_LOCATION" ||
                root.optInt("version", -1) != 1 || values == null
            ) throw IOException("天气手动位置备份格式不受支持")
            values.keys().forEach { key ->
                if (key !in keys || values.opt(key) !is String) {
                    throw IOException("天气手动位置备份字段无效：$key")
                }
            }
            if (values.has("city") && values.getString("city").isBlank()) {
                throw IOException("天气手动位置名称无效")
            }
            listOf("latitude" to -90.0..90.0, "longitude" to -180.0..180.0).forEach { (key, range) ->
                if (values.has(key)) {
                    val number = values.getString(key).toDoubleOrNull()
                        ?: throw IOException("天气手动位置坐标无效：$key")
                    if (!number.isFinite() || number !in range) {
                        throw IOException("天气手动位置坐标超出范围：$key")
                    }
                }
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            val values = JSONObject(readPayload(restoreRoot, ENTRY)).getJSONObject("values")
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val editor = prefs.edit().remove("city").remove("latitude").remove("longitude")
            values.keys().forEach { key -> editor.putString(key, values.getString(key)) }
            if (!editor.commit()) throw IOException("天气手动位置恢复失败")
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    /** Portable big-clock stopwatch/countdown state; active timers restore paused. */
    /**
     * Full big-clock settings and state. Version 1 archives contained only the
     * legacy single-timer fields; version 2 stores every supported preference
     * so new display, layout, color, watermark, history and widget settings
     * are included automatically.
     */
    private object BigClockStateModule : FullBackupModule {
        private const val ENTRY = "settings/big_clock_state.json"
        private const val PREFS = "big_clock_state"

        override val id = "big_clock_state"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            writePreferences(context, stagingRoot, portable = true)
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, ENTRY)
            val version = root.optInt("version", -1)
            val values = root.optJSONObject("values")
            if (root.optString("format") != "SHIZI_BIG_CLOCK_STATE" ||
                version !in setOf(1, 2) || values == null
            ) throw IOException("大字钟状态备份格式不受支持")

            if (version == 1) {
                if (values.optString("mode") !in setOf("clock", "up", "down") ||
                    !values.has("up_base") || values.opt("up_base") !is Number ||
                    !values.has("down_duration") || values.opt("down_duration") !is Number ||
                    !values.has("down_base") || values.opt("down_base") !is Number ||
                    values.optLong("up_base", -1L) < 0L ||
                    values.optLong("down_duration", -1L) < 0L ||
                    values.optLong("down_base", -1L) < 0L
                ) throw IOException("大字钟状态备份字段无效")
                val laps = values.optJSONArray("laps")
                    ?: throw IOException("大字钟圈数记录缺失")
                for (index in 0 until laps.length()) {
                    if (laps.opt(index) !is Number || laps.optLong(index, -1L) < 0L) {
                        throw IOException("大字钟圈数记录无效")
                    }
                }
            } else {
                validatePreferencesDocument(
                    JSONObject().put("format", "SHIZI_PREFERENCES")
                        .put("version", 1).put("values", values),
                    "大字钟设置"
                )
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) {
            // Rollback snapshots retain live running flags and elapsed-realtime
            // anchors exactly; only portable exports freeze timers.
            writePreferences(context, safetyRoot, portable = false)
        }

        override fun restore(context: Context, restoreRoot: File) {
            val root = JSONObject(readPayload(restoreRoot, ENTRY))
            val version = root.getInt("version")
            val values = root.getJSONObject("values")
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (version == 1) {
                // Backward compatibility with older full backups.
                val editor = prefs.edit()
                    .putString("mode", values.getString("mode"))
                    .putLong("up_base", values.getLong("up_base"))
                    .putLong("up_anchor", 0L)
                    .putBoolean("up_running", false)
                    .putLong("down_duration", values.getLong("down_duration"))
                    .putLong("down_base", values.getLong("down_base"))
                    .putLong("down_anchor", 0L)
                    .putBoolean("down_running", false)
                    .putString("laps", values.getJSONArray("laps").toString())
                if (!editor.commit()) throw IOException("大字钟状态恢复失败")
            } else {
                restorePreferencesDocument(
                    prefs,
                    JSONObject().put("format", "SHIZI_PREFERENCES")
                        .put("version", 1).put("values", values),
                    clearExisting = true,
                    skipDeviceLocal = false
                )
            }
            BigClockAlarmReceiver.cancel(context)
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)

        private fun writePreferences(context: Context, root: File, portable: Boolean) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val values = mutableMapOf<String, Any?>().apply { putAll(prefs.all) }
            if (portable) {
                val now = SystemClock.elapsedRealtime()
                freezeTimer(values, "up_base", "up_running", "up_anchor", now, countdown = false)
                freezeTimer(values, "down_base", "down_running", "down_anchor", now,
                    countdown = true, durationKey = "down_duration")
                for (group in 1..3) {
                    freezeTimer(values, "up_base_$group", "up_running_$group", "up_anchor_$group",
                        now, countdown = false)
                    freezeTimer(values, "down_base_$group", "down_running_$group", "down_anchor_$group",
                        now, countdown = true, durationKey = "down_duration_$group")
                }
            }
            val encoded = JSONObject()
            values.toSortedMap().forEach { (key, value) ->
                encodeValue(value)?.let { encoded.put(key, it) }
            }
            writePayload(root, ENTRY, JSONObject()
                .put("format", "SHIZI_BIG_CLOCK_STATE")
                .put("version", 2)
                .put("values", encoded)
                .toString())
        }

        private fun freezeTimer(
            values: MutableMap<String, Any?>,
            baseKey: String,
            runningKey: String,
            anchorKey: String,
            now: Long,
            countdown: Boolean,
            durationKey: String? = null
        ) {
            if (!values.containsKey(baseKey) && !values.containsKey(runningKey) &&
                !values.containsKey(anchorKey)
            ) return
            val running = values[runningKey] as? Boolean ?: false
            val fallback = durationKey?.let { (values[it] as? Number)?.toLong() } ?: 0L
            val base = (values[baseKey] as? Number)?.toLong() ?: fallback
            val anchor = (values[anchorKey] as? Number)?.toLong() ?: now
            val elapsed = if (running) (now - anchor).coerceAtLeast(0L) else 0L
            values[baseKey] = if (countdown) {
                (base - elapsed).coerceAtLeast(0L)
            } else {
                (base + elapsed).coerceAtLeast(0L)
            }
            values[runningKey] = false
            values[anchorKey] = 0L
        }
    }

    /** User-created fullscreen appearance profiles are stored outside big_clock_state. */
    private object BigClockFullscreenProfilesModule : FullBackupModule {
        private const val ENTRY = "settings/big_clock_fullscreen_profiles.json"
        private const val PREFS = "big_clock_fullscreen_profiles"
        override val id = "big_clock_fullscreen_profiles"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            writePayload(stagingRoot, ENTRY, encodePreferences(prefs, excludeDeviceLocal = false).toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            validatePreferencesDocument(jsonPayload(payloads, ENTRY), "大字钟全屏方案")
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            restorePreferencesDocument(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                JSONObject(readPayload(restoreRoot, ENTRY)),
                clearExisting = true,
                skipDeviceLocal = false
            )
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    /**
     * Complete multi-floating-clock configuration, including per-clock window
     * coordinates and visibility. The user's saved overlay state is preserved
     * exactly as part of the full backup.
     */
    private object FloatingTimerMultiModule : FullBackupModule {
        private const val ENTRY = "modules/floating_timer_multi.json"
        private const val PREFS = "floating_timer_multi"
        override val id = "floating_timer_multi"
        override val entries = setOf(ENTRY)
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // Keep every persisted value: positions, visibility, appearance,
            // typography, sizing, interaction and group/mode assignments.
            val values = mutableMapOf<String, Any?>().apply { putAll(prefs.all) }
            val encoded = JSONObject()
            values.toSortedMap().forEach { (key, value) ->
                encodeValue(value)?.let { encoded.put(key, it) }
            }
            writePayload(stagingRoot, ENTRY, JSONObject()
                .put("format", "SHIZI_PREFERENCES")
                .put("version", 1)
                .put("values", encoded)
                .toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            validatePreferencesDocument(jsonPayload(payloads, ENTRY), "多悬浮时钟设置")
        }

        override fun snapshot(context: Context, safetyRoot: File) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            writePayload(safetyRoot, ENTRY, encodePreferences(prefs, excludeDeviceLocal = false).toString())
        }

        override fun restore(context: Context, restoreRoot: File) {
            restorePreferencesDocument(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                JSONObject(readPayload(restoreRoot, ENTRY)),
                clearExisting = true,
                skipDeviceLocal = false
            )
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    /**
     * Refresh-mode choices and timing for desktop-widget maintenance.
     * This is a separate SharedPreferences file, so it must be explicitly
     * registered rather than relying on the default app-preferences module.
     */
    private object DesktopWidgetRefreshSettingsModule : FullBackupModule {
        private const val PREFS = "desktop_widget_refresh_settings"
        private const val ENTRY = "settings/desktop_widget_refresh_settings.json"
        override val id = "desktop_widget_refresh_settings"
        override val entries = setOf(ENTRY)
        // Optional so archives created before this settings group existed remain restorable.
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            writePayload(stagingRoot, ENTRY, encodePreferences(preferences, excludeDeviceLocal = false).toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            validatePreferencesDocument(jsonPayload(payloads, ENTRY), "桌面组件刷新设置")
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            restorePreferencesDocument(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                JSONObject(readPayload(restoreRoot, ENTRY)),
                clearExisting = true,
                skipDeviceLocal = false
            )
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    private object AppPreferencesModule : FullBackupModule {
        private const val ENTRY = "settings/preferences.json"
        override val id = "app_preferences"
        override val entries = setOf(ENTRY)
        override val requiredEntries = entries

        override fun export(context: Context, stagingRoot: File) {
            val preferences = PreferenceManager.getDefaultSharedPreferences(context)
            writePayload(stagingRoot, ENTRY, encodePreferences(preferences, excludeDeviceLocal = true).toString())
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            validatePreferencesDocument(jsonPayload(payloads, ENTRY), "软件设置")
        }

        override fun snapshot(context: Context, safetyRoot: File) = export(context, safetyRoot)

        override fun restore(context: Context, restoreRoot: File) {
            restorePreferencesDocument(
                PreferenceManager.getDefaultSharedPreferences(context),
                JSONObject(readPayload(restoreRoot, ENTRY)),
                clearExisting = false,
                skipDeviceLocal = true
            )
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)
    }

    private object FloatingTimerModule : FullBackupModule {
        override val id = "floating_timer"
        override val entries = setOf(FLOATING_TIMER_ENTRY)
        // Optional so backups created before this module existed remain valid.
        override val requiredEntries = emptySet<String>()

        override fun export(context: Context, stagingRoot: File) {
            writePreferences(context, stagingRoot, portable = true)
        }

        override fun validate(payloads: Map<String, ByteArray>) {
            val root = jsonPayload(payloads, FLOATING_TIMER_ENTRY)
            val version = root.optInt("version", -1)
            val values = root.optJSONObject("values")
            if (root.optString("format") != "SHIZI_FLOATING_TIMER" ||
                version !in setOf(1, 2) || values == null
            ) throw IOException("悬浮计时器备份格式不受支持")

            if (version == 1) {
                val expected = mapOf(
                    "mode" to "string",
                    "duration" to "long",
                    "base" to "long",
                    "running" to "boolean"
                )
                if (values.length() != expected.size) throw IOException("悬浮计时器备份字段不完整")
                expected.forEach { (key, type) ->
                    val item = values.optJSONObject(key)
                        ?: throw IOException("悬浮计时器备份缺少字段：$key")
                    val value = item.opt("value")
                    val validValue = when (type) {
                        "string" -> value is String
                        "long" -> value is Number
                        "boolean" -> value is Boolean
                        else -> false
                    }
                    if (item.optString("type") != type || !item.has("value") || !validValue) {
                        throw IOException("悬浮计时器备份字段类型错误：$key")
                    }
                }
                if (values.getJSONObject("mode").optString("value") !in setOf("up", "down")) {
                    throw IOException("悬浮计时器模式无效")
                }
                values.getJSONObject("duration").getLong("value")
                values.getJSONObject("base").getLong("value")
                values.getJSONObject("running").getBoolean("value")
            } else {
                validatePreferencesDocument(
                    JSONObject().put("format", "SHIZI_PREFERENCES")
                        .put("version", 1).put("values", values),
                    "悬浮计时器设置"
                )
                val mode = values.optJSONObject("mode")
                if (mode != null && mode.optString("value") !in setOf("up", "down")) {
                    throw IOException("悬浮计时器模式无效")
                }
            }
        }

        override fun snapshot(context: Context, safetyRoot: File) {
            writePreferences(context, safetyRoot, portable = false)
        }

        override fun restore(context: Context, restoreRoot: File) {
            val root = JSONObject(readPayload(restoreRoot, FLOATING_TIMER_ENTRY))
            val version = root.getInt("version")
            val values = root.getJSONObject("values")
            val preferences = context.getSharedPreferences(FLOATING_TIMER_PREFS, Context.MODE_PRIVATE)
            if (version == 1) {
                val editor = preferences.edit()
                    .putString("mode", values.getJSONObject("mode").getString("value"))
                    .putLong("duration", values.getJSONObject("duration").getLong("value"))
                    .putLong("base", values.getJSONObject("base").getLong("value"))
                    .putBoolean("running", false)
                    .putLong("anchor", 0L)
                if (!editor.commit()) throw IOException("悬浮计时器状态恢复失败")
            } else {
                restorePreferencesDocument(
                    preferences,
                    JSONObject().put("format", "SHIZI_PREFERENCES")
                        .put("version", 1).put("values", values),
                    clearExisting = true,
                    skipDeviceLocal = false
                )
            }
        }

        override fun rollback(context: Context, safetyRoot: File) = restore(context, safetyRoot)

        private fun writePreferences(context: Context, root: File, portable: Boolean) {
            val preferences = context.getSharedPreferences(FLOATING_TIMER_PREFS, Context.MODE_PRIVATE)
            val values = mutableMapOf<String, Any?>().apply { putAll(preferences.all) }
            if (portable) {
                val mode = values["mode"] as? String ?: "down"
                val duration = (values["duration"] as? Number)?.toLong() ?: 0L
                val base = (values["base"] as? Number)?.toLong() ?: duration
                val running = values["running"] as? Boolean ?: false
                val anchor = (values["anchor"] as? Number)?.toLong() ?: SystemClock.elapsedRealtime()
                val elapsed = if (running) {
                    (SystemClock.elapsedRealtime() - anchor).coerceAtLeast(0L)
                } else 0L
                values["base"] = if (mode == "up") {
                    (base + elapsed).coerceAtLeast(0L)
                } else {
                    (base - elapsed).coerceAtLeast(0L)
                }
                values["running"] = false
                values["anchor"] = 0L
            }
            val encoded = JSONObject()
            values.toSortedMap().forEach { (key, value) ->
                encodeValue(value)?.let { encoded.put(key, it) }
            }
            writePayload(root, FLOATING_TIMER_ENTRY, JSONObject()
                .put("format", "SHIZI_FLOATING_TIMER")
                .put("version", 2)
                .put("values", encoded)
                .toString())
        }
    }

    private fun validatePreferencesDocument(root: JSONObject, label: String) {
        if (root.optString("format") != "SHIZI_PREFERENCES" ||
            root.optInt("version", -1) != 1 || root.optJSONObject("values") == null
        ) throw IOException("${label}备份格式不受支持")
        val values = root.getJSONObject("values")
        values.keys().forEach { key ->
            val item = values.optJSONObject(key) ?: throw IOException("${label}备份字段无效：$key")
            val type = item.optString("type")
            if (!item.has("value")) throw IOException("${label}备份字段缺少值：$key")
            val value = item.get("value")
            val valid = when (type) {
                "boolean" -> value is Boolean
                "int", "long", "float" -> value is Number
                "string" -> value is String
                "string_set" -> value is JSONArray && (0 until value.length()).all {
                    value.opt(it) is String
                }
                else -> false
            }
            if (!valid) throw IOException("备份包含不支持的${label}类型或值：$key")
        }
    }

    private fun encodePreferences(
        preferences: SharedPreferences,
        excludeDeviceLocal: Boolean,
        includeKeys: Set<String>? = null
    ): JSONObject {
        val values = JSONObject()
        preferences.all.toSortedMap().forEach { (key, value) ->
            if (includeKeys != null && key !in includeKeys) return@forEach
            if (excludeDeviceLocal && isDeviceLocalPreference(key)) return@forEach
            val portableValue = if (key == "desktop_shortcut_entries_v1" && value is String) {
                stripDesktopShortcutPhotoPaths(value)
            } else value
            encodeValue(portableValue)?.let { values.put(key, it) }
        }
        return JSONObject()
            .put("format", "SHIZI_PREFERENCES")
            .put("version", 1)
            .put("values", values)
    }

    private fun restorePreferencesDocument(
        preferences: SharedPreferences,
        document: JSONObject,
        clearExisting: Boolean,
        skipDeviceLocal: Boolean,
        onlyKeys: Set<String>? = null
    ) {
        validatePreferencesDocument(document, "软件设置")
        val values = document.getJSONObject("values")
        val editor = preferences.edit()
        if (onlyKeys != null) {
            onlyKeys.forEach { editor.remove(it) }
        } else if (clearExisting) {
            editor.clear()
        } else if (skipDeviceLocal) {
            preferences.all.keys.forEach { key ->
                if (!isDeviceLocalPreference(key)) editor.remove(key)
            }
        }
        values.keys().forEach { key ->
            if (onlyKeys != null && key !in onlyKeys) return@forEach
            if (skipDeviceLocal && isDeviceLocalPreference(key)) return@forEach
            val item = values.getJSONObject(key)
            val rawValue = item.get("value")
            val value = if (key == "desktop_shortcut_entries_v1" && rawValue is String) {
                stripDesktopShortcutPhotoPaths(rawValue)
            } else rawValue
            when (item.getString("type")) {
                "boolean" -> editor.putBoolean(key, value as Boolean)
                "int" -> editor.putInt(key, (value as Number).toInt())
                "long" -> editor.putLong(key, (value as Number).toLong())
                "float" -> editor.putFloat(key, (value as Number).toFloat())
                "string" -> editor.putString(key, value as String)
                "string_set" -> {
                    val array = value as JSONArray
                    editor.putStringSet(key, buildSet {
                        for (index in 0 until array.length()) add(array.getString(index))
                    })
                }
                else -> throw IOException("不支持的软件设置类型：${item.optString("type")}")
            }
        }
        if (!editor.commit()) throw IOException("软件设置恢复失败")
    }

    private fun encodeValue(value: Any?): JSONObject? {
        val result = JSONObject()
        when (value) {
            is Boolean -> result.put("type", "boolean").put("value", value)
            is Int -> result.put("type", "int").put("value", value)
            is Long -> result.put("type", "long").put("value", value)
            is Float -> result.put("type", "float").put("value", value.toDouble())
            is String -> result.put("type", "string").put("value", value)
            is Set<*> -> result.put("type", "string_set")
                .put("value", JSONArray(value.filterIsInstance<String>().sorted()))
            else -> return null
        }
        return result
    }

    /** Remove only the device-local cached image path; retain URI, display name, location and scale mode. */
    private fun stripDesktopShortcutPhotoPaths(raw: String): String = try {
        val array = JSONArray(raw)
        for (index in 0 until array.length()) {
            array.optJSONObject(index)?.put("photo", "")
        }
        array.toString()
    } catch (_: Exception) {
        raw
    }

    private fun isDeviceLocalPreference(key: String): Boolean =
        key.startsWith("webdav_") ||
            key == "publicBackupFolder" ||
            key == "reminderSound" ||
            // Widget IDs are launcher-local. Their per-instance preferences are
            // exported/restored by HabitWidgetConfigurationsModule, never as global
            // app preferences shared across devices.
            Regex("^widget-\\d+-.+$")
                .matches(key)

    private fun jsonPayload(payloads: Map<String, ByteArray>, entry: String): JSONObject {
        val bytes = payloads[entry] ?: throw IOException("备份缺少文件：$entry")
        return try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (error: Exception) {
            throw IOException("备份文件格式错误：$entry", error)
        }
    }

    private fun writePayload(root: File, entry: String, content: String) {
        val target = File(root, entry)
        target.parentFile?.mkdirs()
        target.writeText(content, Charsets.UTF_8)
    }

    private fun readPayload(root: File, entry: String): String {
        val file = File(root, entry)
        if (!file.isFile) throw IOException("备份缺少文件：$entry")
        return file.readText(Charsets.UTF_8)
    }
}

// Build validation marker for the 990B3 lightweight component restore wizard.
