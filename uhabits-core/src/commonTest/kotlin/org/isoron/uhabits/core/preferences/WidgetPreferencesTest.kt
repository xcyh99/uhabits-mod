package org.isoron.uhabits.core.preferences

import kotlin.test.Test
import kotlin.test.assertContentEquals

class WidgetPreferencesTest {
    @Test
    fun getHabitIdsPreservesOrderAndRemovesInvalidOrDuplicateIds() {
        val preferences = WidgetPreferences(MemoryStorage())
        preferences.addWidget(42, longArrayOf(18L, 18L, -1L, 23L, 0L))

        assertContentEquals(longArrayOf(18L, 23L), preferences.getHabitIdsFromWidgetId(42))
    }

    @Test
    fun getHabitIdsReadsLegacySingleLongValue() {
        val backing = MemoryStorage()
        var migrated = false
        val storage = object : Preferences.Storage by backing {
            override fun getLongArray(key: String, defValue: LongArray): LongArray {
                if (!migrated) throw ClassCastException("legacy scalar preference")
                return backing.getLongArray(key, defValue)
            }

            override fun putLongArray(key: String, values: LongArray) {
                migrated = true
                backing.putLongArray(key, values)
            }
        }
        storage.putLong("widget-000042-habit", 27L)
        val preferences = WidgetPreferences(storage)

        assertContentEquals(longArrayOf(27L), preferences.getHabitIdsFromWidgetId(42))
        assert(migrated)
        assertContentEquals(
            longArrayOf(27L),
            storage.getLongArray("widget-000042-habit", longArrayOf())
        )
    }
}
