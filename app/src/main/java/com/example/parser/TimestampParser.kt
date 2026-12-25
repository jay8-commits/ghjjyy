package com.example.parser

import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

object TimestampParser {

    /**
     * Parses numeric seconds (`485.2`), `"MM:SS.s"` (`"08:05.2"`), or `"HH:MM:SS.s"` (`"01:12:04.5"`)
     * into milliseconds.
     */
    fun parseTimeToMs(value: Any?): Long? {
        if (value == null || value == JSONObject.NULL) return null
        return when (value) {
            is Number -> (value.toDouble() * 1000.0).roundToLong().coerceAtLeast(0L)
            is String -> parseTimeStringToMs(value)
            else -> null
        }
    }

    fun parseTimeStringToMs(raw: String): Long? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        clean.toDoubleOrNull()?.let { sec ->
            return (sec * 1000.0).roundToLong().coerceAtLeast(0L)
        }
        val parts = clean.split(":")
        return when (parts.size) {
            2 -> {
                val mins = parts[0].toLongOrNull() ?: return null
                val secs = parts[1].toDoubleOrNull() ?: return null
                if (mins < 0L || secs < 0.0) return null
                ((mins * 60.0 + secs) * 1000.0).roundToLong().coerceAtLeast(0L)
            }
            3 -> {
                val hrs = parts[0].toLongOrNull() ?: return null
                val mins = parts[1].toLongOrNull() ?: return null
                val secs = parts[2].toDoubleOrNull() ?: return null
                if (hrs < 0L || mins < 0L || secs < 0.0) return null
                ((hrs * 3600.0 + mins * 60.0 + secs) * 1000.0).roundToLong().coerceAtLeast(0L)
            }
            else -> null
        }
    }

    fun formatMsToTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalTenths = clamped / 100L
        val tenths = totalTenths % 10L
        val totalSeconds = totalTenths / 10L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }
}
