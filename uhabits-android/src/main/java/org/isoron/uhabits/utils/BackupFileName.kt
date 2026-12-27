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

    fun uniqueName(baseName: String, exists: (String) -> Boolean): String {
        if (!exists(baseName)) return baseName
        val extensionIndex = baseName.lastIndexOf(".")
        val stem = if (extensionIndex > 0) baseName.substring(0, extensionIndex) else baseName
        val extension = if (extensionIndex > 0) baseName.substring(extensionIndex) else ""
        var index = 1
        while (true) {
            val candidate = "${stem}_${index.toString().padStart(2, '0')}${extension}"
            if (!exists(candidate)) return candidate
            index++
        }
    }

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
        val current = Regex("_(\\d{6}_\\d{6})(?:_\\d{2,})?\\.(?:db|uhabitsbackup|json)$")
            .find(name)?.groupValues?.getOrNull(1)
        val legacy = Regex("_(\\d{8}_\\d{6}_\\d{3})\\.(?:db|uhabitsbackup|json)$")
            .find(name)?.groupValues?.getOrNull(1)
        return (current ?: legacy)?.replace("_", "")?.toLongOrNull() ?: Long.MIN_VALUE
}
}
