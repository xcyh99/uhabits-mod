package org.isoron.uhabits.notifications

import android.content.SharedPreferences
import android.os.SystemClock

/**
 * Wall-clock based elapsed-time accounting for Big Clock countdowns.
 *
 * elapsedRealtime() is monotonic only within one boot. Persisting its anchor
 * across a reboot can make a countdown jump or stop. A wall-clock anchor keeps
 * the countdown continuous across process death and device restart.
 */
object BigClockCountdownTime {
    internal fun migratedWallAnchor(
        oldElapsedAnchor: Long,
        nowElapsedRealtime: Long,
        nowWallTime: Long
    ): Long {
        val elapsedBeforeMigration = if (oldElapsedAnchor in 1L..nowElapsedRealtime) {
            nowElapsedRealtime - oldElapsedAnchor
        } else {
            0L
        }
        return nowWallTime - elapsedBeforeMigration
    }

    internal fun remainingFromWallAnchor(
        baseMillis: Long,
        wallAnchor: Long,
        nowWallTime: Long
    ): Long = baseMillis - (nowWallTime - wallAnchor).coerceAtLeast(0L)

    fun markStarted(
        preferences: SharedPreferences,
        group: Int,
        nowWallTime: Long = System.currentTimeMillis()
    ) {
        val suffix = group.coerceIn(0, 2) + 1
        preferences.edit()
            .putLong("down_wall_anchor_${suffix}", nowWallTime)
            .apply()
    }

    fun remainingMillis(
        preferences: SharedPreferences,
        group: Int,
        nowWallTime: Long = System.currentTimeMillis(),
        nowElapsedRealtime: Long = SystemClock.elapsedRealtime()
    ): Long {
        val suffix = group.coerceIn(0, 2) + 1
        val base = preferences.getLong(
            "down_base_${suffix}",
            preferences.getLong("down_duration_${suffix}", 0L)
        )
        if (!preferences.getBoolean("down_running_${suffix}", false)) return base

        var wallAnchor = preferences.getLong("down_wall_anchor_${suffix}", 0L)
        if (wallAnchor <= 0L) {
            // One-time migration for countdowns already running before this
            // wall-clock anchor existed. Preserve elapsed time when the old
            // monotonic anchor belongs to this boot; after a reboot, resume
            // from the last persisted remaining value rather than expiring it
            // immediately based on an invalid monotonic timestamp.
            val oldAnchor = preferences.getLong("down_anchor_${suffix}", 0L)
            wallAnchor = migratedWallAnchor(oldAnchor, nowElapsedRealtime, nowWallTime)
            preferences.edit()
                .putLong("down_wall_anchor_${suffix}", wallAnchor)
                .apply()
        }

        return remainingFromWallAnchor(base, wallAnchor, nowWallTime)
    }
}
