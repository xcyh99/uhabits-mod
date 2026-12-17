package org.isoron.uhabits.notifications

import android.content.Context
import android.os.SystemClock
import org.isoron.uhabits.activities.settings.BigClockActivity

/**
 * Big Clock stores anchors in the wall-clock domain so running timers survive
 * process death and device reboot. A one-time migration translates legacy
 * elapsedRealtime anchors without changing the user's accumulated duration.
 */
object BigClockTimebase {
    private const val MIGRATION_KEY = "big_clock_wall_timebase_v1"

    @Synchronized
    fun migrateLegacyAnchors(context: Context) {
        val prefs = context.getSharedPreferences(BigClockActivity.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATION_KEY, false)) return

        val wallNow = System.currentTimeMillis()
        val elapsedNow = SystemClock.elapsedRealtime()
        val edit = prefs.edit()

        for (group in 1..3) {
            val upAnchorKey = "up_anchor_$group"
            val upAnchor = prefs.getLong(upAnchorKey, 0L)
            if (prefs.getBoolean("up_running_$group", false) && upAnchor > 0L) {
                val startAt = prefs.getLong("up_start_at_$group", 0L)
                val newAnchor = if (startAt > wallNow) {
                    wallNow + (startAt - wallNow)
                } else {
                    val elapsedDelta = if (upAnchor <= elapsedNow) elapsedNow - upAnchor else 0L
                    wallNow - elapsedDelta
                }
                edit.putLong(upAnchorKey, newAnchor)
            } else if (upAnchor > 0L) {
                edit.putLong(upAnchorKey, wallNow)
            }

            val downAnchorKey = "down_anchor_$group"
            val downAnchor = prefs.getLong(downAnchorKey, 0L)
            if (prefs.getBoolean("down_running_$group", false) && downAnchor > 0L) {
                val targetAt = prefs.getLong("down_target_at_$group", 0L)
                if (targetAt > 0L) {
                    val remaining = (targetAt - wallNow).coerceIn(-999L * 60L * 60L * 1000L, 999L * 60L * 60L * 1000L)
                    edit.putLong("down_base_$group", remaining)
                    edit.putLong(downAnchorKey, wallNow)
                } else {
                    val elapsedDelta = if (downAnchor <= elapsedNow) elapsedNow - downAnchor else 0L
                    edit.putLong(downAnchorKey, wallNow - elapsedDelta)
                }
            } else if (downAnchor > 0L) {
                edit.putLong(downAnchorKey, wallNow)
            }
        }

        edit.putBoolean(MIGRATION_KEY, true).commit()
    }
}
