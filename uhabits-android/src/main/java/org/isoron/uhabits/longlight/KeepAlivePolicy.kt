package org.isoron.uhabits.longlight

internal object KeepAlivePolicy {
    const val MODE_OFF = "off"
    const val MODE_ALWAYS = "always"
    const val MODE_TIMER = "timer"
    const val ALWAYS_REFRESH_MS = 12L * 60L * 60L * 1000L

    fun timerTimeoutMillis(originalTimeout: Int, remainingMillis: Long): Int {
        val requested = remainingMillis.coerceAtLeast(1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return maxOf(originalTimeout.coerceAtLeast(1), requested)
    }

    fun isExpired(endAtMillis: Long, nowMillis: Long): Boolean =
        endAtMillis > 0L && nowMillis >= endAtMillis

    fun nextAlwaysRefreshAt(nowMillis: Long): Long = nowMillis + ALWAYS_REFRESH_MS

    fun shouldStopForScreenOff(autoStopEnabled: Boolean, active: Boolean): Boolean =
        autoStopEnabled && active
}
