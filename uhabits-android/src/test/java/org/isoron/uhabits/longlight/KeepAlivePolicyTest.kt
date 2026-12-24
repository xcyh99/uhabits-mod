package org.isoron.uhabits.longlight

import org.junit.Assert.*
import org.junit.Test

class KeepAlivePolicyTest {
    @Test fun timerNeverShortensTheExistingScreenTimeout() {
        assertEquals(60_000, KeepAlivePolicy.timerTimeoutMillis(60_000, 10_000))
    }

    @Test fun timerExtendsTimeoutToCoverRemainingDuration() {
        assertEquals(600_000, KeepAlivePolicy.timerTimeoutMillis(30_000, 600_000))
    }

    @Test fun longTimerIsSafelyClampedToSystemIntegerRange() {
        assertEquals(Int.MAX_VALUE, KeepAlivePolicy.timerTimeoutMillis(30_000, Long.MAX_VALUE))
    }

    @Test fun expiryUsesWallClockDeadline() {
        assertFalse(KeepAlivePolicy.isExpired(10_000, 9_999))
        assertTrue(KeepAlivePolicy.isExpired(10_000, 10_000))
    }

    @Test fun screenOffStopsAnActiveSessionWhenPolicyIsEnabled() {
        assertTrue(KeepAlivePolicy.shouldStopForScreenOff(true, true))
    }

    @Test fun screenOffDoesNotStopWhenPolicyIsDisabled() {
        assertFalse(KeepAlivePolicy.shouldStopForScreenOff(false, true))
    }

    @Test fun screenOffDoesNotStopAnAlreadyInactiveSession() {
        assertFalse(KeepAlivePolicy.shouldStopForScreenOff(true, false))
    }
}
