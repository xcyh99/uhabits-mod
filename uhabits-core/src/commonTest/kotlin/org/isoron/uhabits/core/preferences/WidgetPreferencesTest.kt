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
        val storage = MemoryStorage()
        storage.putLong("widget-000042-habit", 27L)
        val preferences = WidgetPreferences(storage)

        assertContentEquals(longArrayOf(27L), preferences.getHabitIdsFromWidgetId(42))
        // The legacy scalar must be rewritten as the current LongArray format.
        assertContentEquals(
            longArrayOf(27L),
            storage.getLongArray("widget-000042-habit", longArrayOf())
        )
    }
}
