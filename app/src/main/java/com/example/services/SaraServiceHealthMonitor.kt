package com.example.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BackgroundServiceState(val label: String) {
    STOPPED("Stopped"),
    STARTING("Starting..."),
    RUNNING_LISTENING("Running (Listening)"),
    PAUSED("Running (Paused)"),
    ERROR("Error"),
}

data class ServiceHealthSnapshot(
    val serviceState: BackgroundServiceState = BackgroundServiceState.STOPPED,
    val startedAtMs: Long = 0L,
    val lastHeartbeatMs: Long = 0L,
    val lastError: String? = null,
    val restartCount: Int = 0,
    val bootRecoveredRecently: Boolean = false,
)

class SaraServiceHealthMonitor {

    private val _snapshot = MutableStateFlow(ServiceHealthSnapshot())
    val snapshot: StateFlow<ServiceHealthSnapshot> = _snapshot.asStateFlow()

    fun markStarting() {
        _snapshot.update {
            it.copy(
                serviceState = BackgroundServiceState.STARTING,
                lastError = null,
            )
        }
    }

    fun markRunning(paused: Boolean) {
        val now = System.currentTimeMillis()
        _snapshot.update {
            it.copy(
                serviceState = if (paused) BackgroundServiceState.PAUSED else BackgroundServiceState.RUNNING_LISTENING,
                startedAtMs = if (it.startedAtMs == 0L) now else it.startedAtMs,
                lastHeartbeatMs = now,
                lastError = null,
            )
        }
    }

    fun recordHeartbeat() {
        _snapshot.update { it.copy(lastHeartbeatMs = System.currentTimeMillis()) }
    }

    fun markStopped() {
        _snapshot.update {
            it.copy(
                serviceState = BackgroundServiceState.STOPPED,
                startedAtMs = 0L,
            )
        }
    }

    fun markError(reason: String) {
        _snapshot.update {
            it.copy(
                serviceState = BackgroundServiceState.ERROR,
                lastError = reason,
            )
        }
    }

    fun incrementRestartCount() {
        _snapshot.update { it.copy(restartCount = it.restartCount + 1) }
    }

    fun markBootRecovery() {
        _snapshot.update { it.copy(bootRecoveredRecently = true) }
    }
}
