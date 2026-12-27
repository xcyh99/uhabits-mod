package org.isoron.uhabits.utils

import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared naming rules for exported and WebDAV database backups.
 */
object BackupFileName {
    private val brandCodes = mapOf(
        "HUAWEI" to "HW",
        "HONOR" to "HON",
        "XIAOMI" to "MI",
        "REDMI" to "MI",
        "OPPO" to "OP",
        "VIVO" to "VV",
        "SAMSUNG" to "SS",
        "APPLE" to "AP",
        "ONEPLUS" to "OPL",
        "REALME" to "RM",
        "GOOGLE" to "GG",
        "MEIZU" to "MZ",
        "MOTOROLA" to "MT"
    )

    fun deviceId(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim().uppercase(Locale.US)
        val brand = brandCodes[manufacturer]
            ?: manufacturer.replace(Regex("[^A-Z0-9]"), "").take(3).ifBlank { "AND" }
        val model = Build.MODEL.orEmpty().trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "-")
            .trim('-', '_', '.')
            .ifBlank { "DEVICE" }
        return "${brand}_${model}"
    }

    fun timestamp(date: Date = Date()): String =
        SimpleDateFormat("yyMMdd_HHmmss", Locale.US).format(date)

    fun date(date: Date = Date()): String =
        SimpleDateFormat("yyMMdd", Locale.US).format(date)

    /**
     * Sort key for remote backup lists. Parse the server's RFC 1123
     * Last-Modified value; fall back to the timestamp embedded in our filenames.
     */
    fun remoteSortTimestamp(name: String, modified: String?): Long {
        val fromServer = modified?.let {
            runCatching {
                SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).parse(it)?.time
            }.getOrNull()
        }
        if (fromServer != null) return fromServer

        // Older WebDAV servers may omit Last-Modified. Our generated names
        // still carry a sortable local timestamp as a fallback.
        return Regex("_(\\d{6}_\\d{6})(?:_\\d{2,})?\\.(?:db|uhabitsbackup|json)$")
            .find(name)
            ?.groupValues
            ?.getOrNull(1)
            ?.replace("_", "")
            ?.toLongOrNull()
            ?: Long.MIN_VALUE
}
}
