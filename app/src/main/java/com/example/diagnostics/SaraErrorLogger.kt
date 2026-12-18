package com.example.diagnostics

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SaraLogEntry(
    val timestamp: Long,
    val tag: String,
    val level: String,
    val message: String,
) {
    fun formattedTime(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timestamp))
    }
}

object SaraErrorLogger {
    private val _logs = MutableStateFlow<List<SaraLogEntry>>(emptyList())
    val logs: StateFlow<List<SaraLogEntry>> = _logs.asStateFlow()

    fun info(tag: String, message: String) {
        runCatching { Log.i(tag, message) }
        append(tag, "INFO", message)
    }

    fun warn(tag: String, message: String) {
        runCatching { Log.w(tag, message) }
        append(tag, "WARN", message)
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        runCatching { Log.e(tag, message, throwable) }
        val detail = if (throwable != null) "$message (${throwable.javaClass.simpleName}: ${throwable.localizedMessage})" else message
        append(tag, "ERROR", detail)
    }

    fun clear() {
        _logs.value = emptyList()
    }

    private fun append(tag: String, level: String, message: String) {
        val entry = SaraLogEntry(
            timestamp = System.currentTimeMillis(),
            tag = tag,
            level = level,
            message = message,
        )
        _logs.update { current -> (listOf(entry) + current).take(60) }
    }
}
