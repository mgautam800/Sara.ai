package com.example.diagnostics

import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import com.example.core.ai.LocalAiServerProvider
import com.example.core.device.DeviceTelemetryProvider
import com.example.core.device.NetworkMonitor
import com.example.core.engine.ActionPermissionChecker
import com.example.core.engine.ExecutionHistory
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.VoiceRecognitionEngine
import com.example.data.local.SaraDatabase
import com.example.data.local.SaraPreferencesStore
import com.example.services.BackgroundHttpServerState
import com.example.services.BackgroundServiceState
import com.example.services.SaraAccessibilityService
import com.example.services.SaraServiceHealthMonitor
import com.google.firebase.FirebaseApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CheckStatus(val label: String) {
    PASS("PASS"),
    FAIL("FAIL"),
    NOT_AVAILABLE("NOT AVAILABLE"),
}

data class DiagnosticItem(
    val name: String,
    val status: CheckStatus,
    val detail: String,
)

data class HealthCheckReport(
    val generatedAtMs: Long,
    val items: List<DiagnosticItem>,
    val passCount: Int,
    val failCount: Int,
    val notAvailableCount: Int,
) {
    fun formattedSummary(): String {
        val stamp = SimpleDateFormat("dd MMM, HH:mm:ss", Locale.US).format(Date(generatedAtMs))
        return buildString {
            appendLine("SARA Health Check ($stamp)")
            appendLine("PASS: $passCount • FAIL: $failCount • NOT AVAILABLE: $notAvailableCount")
            appendLine()
            items.forEach { item ->
                appendLine("[${item.status.label}] ${item.name}: ${item.detail}")
            }
        }.trim()
    }
}

class SaraDiagnostics(
    context: Context,
    private val serviceHealthMonitor: SaraServiceHealthMonitor,
    private val audioSessionManager: SaraAudioSessionManager,
    private val recognitionEngine: VoiceRecognitionEngine,
    private val permissionChecker: ActionPermissionChecker,
    private val performanceMonitor: SaraPerformanceMonitor,
    private val networkMonitor: NetworkMonitor,
    private val telemetryProvider: DeviceTelemetryProvider,
    private val executionHistory: ExecutionHistory,
    private val database: SaraDatabase,
    private val localAiServerProvider: LocalAiServerProvider? = null,
    private val preferencesStore: SaraPreferencesStore? = null,
    private val backgroundServerStateProvider: () -> BackgroundHttpServerState = { BackgroundHttpServerState() },
    private val visionFrameBuffer: com.example.vision.VisionFrameBuffer? = null,
    private val cloudSyncRepository: com.example.cloud.SaraCloudSyncRepository? = null,
) {
    private val appContext = context.applicationContext

    suspend fun runHealthCheck(): HealthCheckReport {
        val perms = permissionChecker.inspectAll()
        val serviceSnap = serviceHealthMonitor.snapshot.value
        val audioOwner = audioSessionManager.activeMicOwner.value
        val pipelineState = audioSessionManager.pipelineState.value
        val network = networkMonitor.networkStatus.value
        val battery = telemetryProvider.readBatteryTelemetry()
        val memory = performanceMonitor.readMemorySnapshot()
        val latestExecution = executionHistory.getLatest()
        val accessibilityConnected = SaraAccessibilityService.isConnected.value
        val recentErrorCount = SaraErrorLogger.logs.value.count { it.level == "ERROR" }

        val items = mutableListOf<DiagnosticItem>()

        // 1. Background Service State
        val serviceStatus = when (serviceSnap.serviceState) {
            BackgroundServiceState.RUNNING_LISTENING,
            BackgroundServiceState.PAUSED,
            -> CheckStatus.PASS
            BackgroundServiceState.ERROR -> CheckStatus.FAIL
            BackgroundServiceState.STOPPED,
            BackgroundServiceState.STARTING,
            -> CheckStatus.NOT_AVAILABLE
        }
        items.add(
            DiagnosticItem(
                name = "Background Service State",
                status = serviceStatus,
                detail = "${serviceSnap.serviceState.label} (restarts: ${serviceSnap.restartCount}" +
                    (serviceSnap.lastError?.let { ", error: $it" } ?: "") + ")",
            ),
        )

        // 2. Microphone & SpeechRecognizer Service
        val micCheckStatus = when {
            !perms.hasMicPermission -> CheckStatus.FAIL
            !perms.isSpeechRecognizerAvailable -> CheckStatus.NOT_AVAILABLE
            else -> CheckStatus.PASS
        }
        items.add(
            DiagnosticItem(
                name = "Microphone & Speech Recognition",
                status = micCheckStatus,
                detail = "RECORD_AUDIO=${perms.hasMicPermission}, SpeechRecognizer=${perms.isSpeechRecognizerAvailable}, Owner=${audioOwner.name}, Pipeline=${pipelineState.label}",
            ),
        )

        // 3. Mic Privacy Switch & Notifications
        val notifAndPrivacy = when {
            !perms.isMicPrivacyEnabled -> CheckStatus.NOT_AVAILABLE
            !perms.hasNotificationPermission -> CheckStatus.FAIL
            else -> CheckStatus.PASS
        }
        items.add(
            DiagnosticItem(
                name = "Mic Privacy & Notifications",
                status = notifAndPrivacy,
                detail = "MicPrivacyAllowed=${perms.isMicPrivacyEnabled}, POST_NOTIFICATIONS=${perms.hasNotificationPermission}",
            ),
        )

        // 4. Battery Level & Optimization Exemption
        val batteryStatus = when {
            battery.batteryPercent < 0 -> CheckStatus.NOT_AVAILABLE
            !perms.isBatteryOptimizationExempt -> CheckStatus.FAIL
            else -> CheckStatus.PASS
        }
        items.add(
            DiagnosticItem(
                name = "Battery & Optimization Status",
                status = batteryStatus,
                detail = "${battery.batteryHealthLabel}, UnrestrictedExemption=${perms.isBatteryOptimizationExempt}",
            ),
        )

        // 5. AI Provider (Firebase AI Logic + Local llama.cpp Server + Network)
        val firebaseReady = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
        val prefs = runCatching { preferencesStore?.getSnapshot() }.getOrNull()
        val provider = localAiServerProvider
        val localHealth = if (prefs != null && prefs.localAiEnabled && provider != null) {
            runCatching { provider.checkHealth(prefs.localAiEndpoint, forceRefresh = true) }.getOrNull()
        } else {
            null
        }
        val aiStatus = when {
            firebaseReady && network.isOnline -> CheckStatus.PASS
            localHealth?.reachable == true -> CheckStatus.PASS
            !firebaseReady -> CheckStatus.FAIL
            else -> CheckStatus.NOT_AVAILABLE
        }
        items.add(
            DiagnosticItem(
                name = "AI Provider & Local LLM Server",
                status = aiStatus,
                detail = "Firebase=$firebaseReady, Online=${network.isOnline} (${network.transportLabel}), LocalServer=${localHealth?.reachable ?: false} (${prefs?.localAiEndpoint ?: "http://127.0.0.1:8080"})",
            ),
        )

        // 5a. Firebase Auth & Cloud Firestore Sync
        val firebaseUser = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }.getOrNull()
        val firestoreLive = if (firebaseUser != null && network.isOnline && cloudSyncRepository != null) {
            cloudSyncRepository.checkFirestoreConnectivity(firebaseUser.uid)
        } else {
            false
        }
        val firebaseSyncStatus = when {
            firebaseUser != null && (firestoreLive || !network.isOnline) -> CheckStatus.PASS
            firebaseUser != null -> CheckStatus.NOT_AVAILABLE
            else -> CheckStatus.NOT_AVAILABLE
        }
        items.add(
            DiagnosticItem(
                name = "Firebase Auth & Cloud Firestore Sync",
                status = firebaseSyncStatus,
                detail = when {
                    firebaseUser != null && firestoreLive -> "Signed in (${firebaseUser.email ?: firebaseUser.uid}) • Cloud Firestore Live & Cached"
                    firebaseUser != null -> "Signed in (${firebaseUser.email ?: firebaseUser.uid}) • Offline Cache Active"
                    else -> "Local Offline Mode (Tap 'Sign in with Google' in Settings/Home to sync across devices)"
                },
            ),
        )

        // 5b. Embedded Background HTTP Server (:8765)
        val httpServerState = backgroundServerStateProvider()
        items.add(
            DiagnosticItem(
                name = "SARA Background HTTP Backend",
                status = if (httpServerState.isRunning) CheckStatus.PASS else CheckStatus.NOT_AVAILABLE,
                detail = if (httpServerState.isRunning) {
                    "Listening at ${httpServerState.baseUrl} (${httpServerState.requestCount} requests)"
                } else {
                    "Stopped (Enable Background Backend Server or Start Voice Service)"
                },
            ),
        )

        // 6. MediaProjection Screen Capture Support
        val projectionService = appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        items.add(
            DiagnosticItem(
                name = "MediaProjection Screenshot Support",
                status = if (projectionService != null) CheckStatus.PASS else CheckStatus.NOT_AVAILABLE,
                detail = if (projectionService != null) {
                    "Ready (Android ${Build.VERSION.SDK_INT} per-session consent)"
                } else {
                    "MediaProjectionManager unavailable"
                },
            ),
        )

        // 6b. CameraX AI Vision Pipeline (Front / Back / Background)
        val hasCamHardware = appContext.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)
        val camActive = visionFrameBuffer?.isCameraActive?.value == true
        val bgCamActive = visionFrameBuffer?.isBackgroundCameraActive?.value == true
        val camStatus = when {
            !hasCamHardware -> CheckStatus.NOT_AVAILABLE
            !perms.hasCameraPermission -> CheckStatus.FAIL
            else -> CheckStatus.PASS
        }
        items.add(
            DiagnosticItem(
                name = "AI Camera Vision (Front & Back)",
                status = camStatus,
                detail = "Hardware=$hasCamHardware, CAMERA=${perms.hasCameraPermission}, LiveActive=$camActive, BackgroundService=$bgCamActive",
            ),
        )

        // 7. Skydive Accessibility & Visual Overlay Engine
        items.add(
            DiagnosticItem(
                name = "Skydive Accessibility & Overlay",
                status = if (accessibilityConnected) CheckStatus.PASS else CheckStatus.NOT_AVAILABLE,
                detail = if (accessibilityConnected) {
                    "Connected — cross-app tap, scroll & [1][2][3] visual markers active"
                } else {
                    "Disabled — enable in Permissions Dashboard for cross-app control"
                },
            ),
        )

        // 8. Room Personal Memory & Database Integrity
        val dbOk = runCatching {
            database.memoryDao().getAllOnce().size
        }
        items.add(
            DiagnosticItem(
                name = "Room Memory & History Database",
                status = if (dbOk.isSuccess) CheckStatus.PASS else CheckStatus.FAIL,
                detail = if (dbOk.isSuccess) {
                    "${dbOk.getOrNull()} saved personal memories, DB open"
                } else {
                    "Database error: ${dbOk.exceptionOrNull()?.localizedMessage}"
                },
            ),
        )

        // 9. JVM Memory Usage
        items.add(
            DiagnosticItem(
                name = "Memory Usage",
                status = if (memory.usagePercent < 88) CheckStatus.PASS else CheckStatus.FAIL,
                detail = "${memory.usedMb} MB / ${memory.maxMb} MB (${memory.usagePercent}%)",
            ),
        )

        // 10. Runtime Error & Self-Heal Audit
        items.add(
            DiagnosticItem(
                name = "Runtime Error Audit",
                status = if (recentErrorCount == 0) CheckStatus.PASS else CheckStatus.FAIL,
                detail = if (recentErrorCount == 0) {
                    "0 runtime errors recorded in current session"
                } else {
                    "$recentErrorCount runtime errors logged — tap AI Self-Heal to inspect & repair"
                },
            ),
        )

        // 11. Last Command Execution Status
        items.add(
            DiagnosticItem(
                name = "Last Execution Audit",
                status = when {
                    latestExecution == null -> CheckStatus.NOT_AVAILABLE
                    latestExecution.status == "SUCCESS" -> CheckStatus.PASS
                    else -> CheckStatus.FAIL
                },
                detail = latestExecution?.let {
                    "${it.status}: \"${it.command}\" -> ${it.resultMessage.take(70)}"
                } ?: "No command executions recorded yet.",
            ),
        )

        return HealthCheckReport(
            generatedAtMs = System.currentTimeMillis(),
            items = items,
            passCount = items.count { it.status == CheckStatus.PASS },
            failCount = items.count { it.status == CheckStatus.FAIL },
            notAvailableCount = items.count { it.status == CheckStatus.NOT_AVAILABLE },
        )
    }
}
