package com.example.services

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.core.engine.ActionPermissionChecker
import com.example.diagnostics.SaraErrorLogger

private const val TAG = "SaraServiceManager"

sealed interface ServiceActionResult {
    data object Success : ServiceActionResult
    data class Blocked(val reason: String, val needsMicPermission: Boolean = false) : ServiceActionResult
}

class SaraServiceManager(
    context: Context,
    private val permissionChecker: ActionPermissionChecker,
    private val healthMonitor: SaraServiceHealthMonitor,
) {
    private val appContext = context.applicationContext

    fun startVoiceServiceFromForeground(): ServiceActionResult {
        if (!permissionChecker.hasMicrophonePermission()) {
            val msg = "Microphone permission (RECORD_AUDIO) is required before starting background voice mode."
            healthMonitor.markError(msg)
            return ServiceActionResult.Blocked(msg, needsMicPermission = true)
        }

        healthMonitor.markStarting()
        return runCatching {
            val intent = Intent(appContext, SaraForegroundService::class.java).apply {
                action = SaraForegroundService.ACTION_START_LISTENING
            }
            ContextCompat.startForegroundService(appContext, intent)
            ServiceActionResult.Success
        }.getOrElse { e ->
            val msg = "Android prevented starting foreground service: ${e.localizedMessage ?: e.javaClass.simpleName}"
            SaraErrorLogger.error(TAG, msg, e)
            healthMonitor.markError(msg)
            ServiceActionResult.Blocked(msg)
        }
    }

    fun pauseListening(): ServiceActionResult {
        return sendServiceAction(SaraForegroundService.ACTION_PAUSE_LISTENING)
    }

    fun resumeListening(): ServiceActionResult {
        if (!permissionChecker.hasMicrophonePermission()) {
            return ServiceActionResult.Blocked("Microphone permission required.", needsMicPermission = true)
        }
        return sendServiceAction(SaraForegroundService.ACTION_RESUME_LISTENING)
    }

    fun stopVoiceService() {
        runCatching {
            val intent = Intent(appContext, SaraForegroundService::class.java).apply {
                action = SaraForegroundService.ACTION_STOP_SERVICE
            }
            appContext.startService(intent)
        }.onFailure {
            runCatching { appContext.stopService(Intent(appContext, SaraForegroundService::class.java)) }
        }
        healthMonitor.markStopped()
    }

    private fun sendServiceAction(action: String): ServiceActionResult {
        return runCatching {
            val intent = Intent(appContext, SaraForegroundService::class.java).apply {
                this.action = action
            }
            ContextCompat.startForegroundService(appContext, intent)
            ServiceActionResult.Success
        }.getOrElse { e ->
            val msg = "Service action failed ($action): ${e.localizedMessage}"
            SaraErrorLogger.error(TAG, msg, e)
            healthMonitor.markError(msg)
            ServiceActionResult.Blocked(msg)
        }
    }
}
