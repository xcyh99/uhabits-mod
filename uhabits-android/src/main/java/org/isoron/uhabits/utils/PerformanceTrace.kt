package org.isoron.uhabits.utils

import android.os.Trace

/**
 * Adds a low-overhead section to Android system traces.
 *
 * This is diagnostic only: it does not change scheduling or application state.
 */
internal inline fun <T> tracePerformanceSection(name: String, block: () -> T): T {
    Trace.beginSection(name.take(127))
    return try {
        block()
    } finally {
        Trace.endSection()
    }
}
