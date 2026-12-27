package com.example.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TraceTag(val label: String) {
    JSON_PARSE("[JSON_PARSE]"),
    DURATION_CLAMP("[DURATION_CLAMP]"),
    VAULT_RESOLVE("[VAULT_RESOLVE]"),
    PREVIEW_TIMELINE("[PREVIEW_TIMELINE]"),
    AUDIO_EXPORT("[AUDIO_EXPORT]")
}

data class TraceLogEntry(
    val timestamp: String,
    val tag: TraceTag,
    val message: String
) {
    fun format(): String = "$timestamp ${tag.label} $message"
}

object ActionTraceLogger {

    private const val MAX_ENTRIES = 250
    private val _entries = MutableStateFlow<List<TraceLogEntry>>(emptyList())
    val entries: StateFlow<List<TraceLogEntry>> = _entries.asStateFlow()

    fun log(tag: TraceTag, message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        val stamp = synchronized(this) {
            SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        }
        val entry = TraceLogEntry(timestamp = stamp, tag = tag, message = clean)
        _entries.update { current ->
            (current + entry).takeLast(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    fun exportText(): String = _entries.value.joinToString("\n") { it.format() }
}
