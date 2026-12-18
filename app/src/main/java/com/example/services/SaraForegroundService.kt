package com.example.services

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.example.core.automation.SecurityApprovalPreferences
import com.example.core.di.SaraRuntimeContainer
import com.example.core.engine.RoutedResponseEvent
import com.example.core.model.EffectiveRunMode
import com.example.data.local.MessageRole
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "SaraForegroundService"

class SaraForegroundService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        SaraErrorLogger.error(TAG, "Unhandled background service coroutine error", throwable)
        runCatching {
            container.serviceHealthMonitor.markError("Service error: ${throwable.localizedMessage ?: "recovered"}")
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)
    private var heartbeatJob: Job? = null
    private var prefsCollectorJob: Job? = null
    private var loopStarterJob: Job? = null

    private val container by lazy { SaraRuntimeContainer.getInstance(applicationContext) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_LISTENING
        SaraErrorLogger.info(TAG, "onStartCommand action=$action")

        when (action) {
            ACTION_STOP_SERVICE -> {
                stopGracefully()
                return START_NOT_STICKY
            }

            ACTION_PAUSE_LISTENING -> {
                ensureForegroundStarted(isPaused = true, detail = "Microphone paused by user.")
                container.continuousVoiceSession.pause()
                container.serviceHealthMonitor.markRunning(paused = true)
            }

            ACTION_RESUME_LISTENING -> {
                if (!container.permissionChecker.hasMicrophonePermission()) {
                    container.serviceHealthMonitor.markError("Microphone permission required to resume listening.")
                    stopGracefully()
                    return START_NOT_STICKY
                }
                ensureForegroundStarted(isPaused = false, detail = "Say \"Hey SARA\" or open app to speak.")
                container.continuousVoiceSession.resume()
                container.serviceHealthMonitor.markRunning(paused = false)
                container.overlayController.setShowPersistentVoicePill(true)
                ensureBackendServerStarted()
                startListeningLoopIfNeeded()
            }

            ACTION_START_LISTENING -> {
                if (!container.permissionChecker.hasMicrophonePermission()) {
                    val msg = "Cannot start microphone foreground service without RECORD_AUDIO permission."
                    SaraErrorLogger.warn(TAG, msg)
                    container.serviceHealthMonitor.markError(msg)
                    stopGracefully()
                    return START_NOT_STICKY
                }
                ensureForegroundStarted(isPaused = false, detail = "Voice + Backend Server active on 127.0.0.1")
                container.serviceHealthMonitor.markRunning(paused = false)
                container.overlayController.setShowPersistentVoicePill(true)
                ensureBackendServerStarted()
                startListeningLoopIfNeeded()
                startHeartbeat()
            }
        }

        // START_NOT_STICKY prevents Android 14/15 SecurityException on background FGS auto-restarts
        return START_NOT_STICKY
    }

    private fun ensureBackendServerStarted() {
        serviceScope.launch {
            val prefs = runCatching { container.preferencesStore.getSnapshot() }.getOrNull() ?: return@launch
            if (prefs.backgroundServerEnabled) {
                val started = container.backgroundHttpServer.start(preferredPort = prefs.backgroundServerPort)
                if (started) {
                    val s = container.backgroundHttpServer.state.value
                    updateNotification(
                        isPaused = container.continuousVoiceSession.isPaused.value,
                        detail = "Voice + Backend Server: ${s.baseUrl}",
                    )
                }
            }
        }
    }

    private fun ensureForegroundStarted(isPaused: Boolean, detail: String) {
        val notification = SaraNotificationManager.buildVoiceServiceNotification(
            context = this,
            isPaused = isPaused,
            statusDetail = detail,
        )
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                SaraNotificationManager.NOTIF_ID_VOICE_SERVICE,
                notification,
                serviceType,
            )
        }.onFailure { e ->
            SaraErrorLogger.error(TAG, "startForeground failed", e)
            container.serviceHealthMonitor.markError("Foreground start failed: ${e.localizedMessage}")
            stopSelf()
        }
    }

    private fun updateNotification(isPaused: Boolean, detail: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = SaraNotificationManager.buildVoiceServiceNotification(
            context = this,
            isPaused = isPaused,
            statusDetail = detail,
        )
        runCatching {
            nm.notify(SaraNotificationManager.NOTIF_ID_VOICE_SERVICE, notification)
        }
    }

    @Volatile
    private var latestPrefs = com.example.data.local.SaraUserPreferences()

    private fun startListeningLoopIfNeeded() {
        if (prefsCollectorJob?.isActive != true) {
            prefsCollectorJob = serviceScope.launch {
                latestPrefs = container.preferencesStore.getSnapshot()
                container.preferencesStore.preferencesFlow.collect { latestPrefs = it }
            }
        }
        if (container.continuousVoiceSession.isBackgroundModeActive.value || loopStarterJob?.isActive == true) {
            return
        }
        loopStarterJob = serviceScope.launch {
            latestPrefs = container.preferencesStore.getSnapshot()
            container.continuousVoiceSession.startBackgroundLoop(
                scope = serviceScope,
                languageProvider = { latestPrefs.languageMode },
                isMicPrivacyEnabled = { latestPrefs.micPrivacyEnabled },
                hasMicPermission = { container.permissionChecker.hasMicrophonePermission() },
                allowDirectSpeechWithoutWakeWord = { latestPrefs.continuousHandsFreeMode },
                onCommandRecognized = { command ->
                    handleBackgroundCommand(command)
                },
            )
        }
    }

    private suspend fun handleBackgroundCommand(command: String) {
        SaraErrorLogger.info(TAG, "Background voice command recognized: $command")
        if (container.skydiveAutomationEngine.pendingApprovalPrompt.value != null) {
            val lower = command.trim().lowercase()
            when {
                isPositiveVoiceApproval(lower) -> {
                    container.skydiveAutomationEngine.approvePendingStep()
                    updateNotification(isPaused = false, detail = "Approved: continuing task")
                    return
                }
                isNegativeVoiceRejection(lower) -> {
                    container.skydiveAutomationEngine.rejectPendingStep()
                    updateNotification(isPaused = false, detail = "Cancelled pending action")
                    return
                }
            }
        }
        updateNotification(isPaused = false, detail = "Running: ${command.take(36)}")
        var finalReply = ""
        try {
            val outcome = container.executeBackendCommand(command = command, speakAloud = true)
            finalReply = outcome.reply
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            SaraErrorLogger.error(TAG, "Background command execution failed safely", t)
            finalReply = "Background command error: ${t.localizedMessage ?: "please retry"}"
            container.serviceHealthMonitor.markError(finalReply)
        }
        updateNotification(
            isPaused = container.continuousVoiceSession.isPaused.value,
            detail = finalReply.ifBlank { "Ready for \"Hey SARA\"" }.take(60),
        )
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (true) {
                container.serviceHealthMonitor.recordHeartbeat()
                delay(15_000L)
            }
        }
    }

    private fun stopGracefully() {
        heartbeatJob?.cancel()
        prefsCollectorJob?.cancel()
        loopStarterJob?.cancel()
        container.continuousVoiceSession.stop()
        container.backgroundHttpServer.stop()
        container.overlayController.setShowPersistentVoicePill(false)
        container.serviceHealthMonitor.markStopped()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        heartbeatJob?.cancel()
        prefsCollectorJob?.cancel()
        loopStarterJob?.cancel()
        container.continuousVoiceSession.stop()
        container.backgroundHttpServer.stop()
        container.overlayController.setShowPersistentVoicePill(false)
        container.serviceHealthMonitor.markStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun isPositiveVoiceApproval(lower: String): Boolean {
        return lower == "haan" || lower == "han" || lower == "ha" ||
            lower == "yes" || lower == "yeah" || lower == "yep" ||
            lower == "kar do" || lower == "kardo" || lower == "confirm" ||
            lower == "approve" || lower == "theek hai" || lower == "thik hai" ||
            lower == "ok" || lower == "okay" || lower == "chalo"
    }

    private fun isNegativeVoiceRejection(lower: String): Boolean {
        return lower == "nahi" || lower == "nhi" || lower == "na" ||
            lower == "no" || lower == "nope" || lower == "cancel" ||
            lower == "ruk jao" || lower == "ruko" || lower == "stop" ||
            lower == "mat karo" || lower == "band karo"
    }

    companion object {
        const val ACTION_START_LISTENING = "com.example.services.ACTION_START_LISTENING"
        const val ACTION_PAUSE_LISTENING = "com.example.services.ACTION_PAUSE_LISTENING"
        const val ACTION_RESUME_LISTENING = "com.example.services.ACTION_RESUME_LISTENING"
        const val ACTION_STOP_SERVICE = "com.example.services.ACTION_STOP_SERVICE"
    }
}
