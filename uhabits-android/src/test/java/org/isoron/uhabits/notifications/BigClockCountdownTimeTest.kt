package org.isoron.uhabits.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class BigClockCountdownTimeTest {
    @Test
    fun countdownContinuesUsingWallTimeAfterDeviceReboot() {
        val base = 60_000L
        val wallAnchor = 1_000_000L
        // Simulate a reboot: elapsedRealtime has reset, but wall time continues.
        val remaining = BigClockCountdownTime.remainingFromWallAnchor(
            baseMillis = base,
            wallAnchor = wallAnchor,
            nowWallTime = wallAnchor + 25_000L
        )
        assertEquals(35_000L, remaining)
    }

    @Test
    fun migrationPreservesElapsedTimeWhenOldAnchorBelongsToCurrentBoot() {
        val migrated = BigClockCountdownTime.migratedWallAnchor(
            oldElapsedAnchor = 5_000L,
            nowElapsedRealtime = 8_000L,
            nowWallTime = 100_000L
        )
        assertEquals(97_000L, migrated)
    }

    @Test
    fun migrationDoesNotApplyInvalidElapsedAnchorAfterReboot() {
        val migrated = BigClockCountdownTime.migratedWallAnchor(
            oldElapsedAnchor = 5_000L,
            nowElapsedRealtime = 1_000L,
            nowWallTime = 100_000L
        )
        assertEquals(100_000L, migrated)
    }

    @Test
    fun countdownDoesNotGainTimeWhenWallClockMovesBackwards() {
        val remaining = BigClockCountdownTime.remainingFromWallAnchor(
            baseMillis = 60_000L,
            wallAnchor = 100_000L,
            nowWallTime = 90_000L
        )
        assertEquals(60_000L, remaining)
    }
}
