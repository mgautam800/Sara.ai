package com.example.core.di

import android.content.Context
import com.example.capture.ScreenCaptureManager
import com.example.capture.SaraMediaProjectionManager
import com.example.capture.ScreenshotRepository
import com.example.core.ai.AIResponseStreamer
import com.example.core.ai.ContextManager
import com.example.core.ai.FirebaseOnlineAiProvider
import com.example.core.automation.SaraOverlayController
import com.example.core.automation.SkydiveActionPlanner
import com.example.core.automation.SkydiveAutomationEngine
import com.example.core.device.AndroidDeviceActionExecutor
import com.example.core.device.AndroidDeviceTelemetryProvider
import com.example.core.device.AndroidNetworkMonitor
import com.example.core.engine.ActionPermissionChecker
import com.example.core.engine.ActionRegistry
import com.example.core.engine.CommandClassifier
import com.example.core.engine.ExecutionHistory
import com.example.core.engine.IntentRouter
import com.example.core.engine.TaskExecutor
import com.example.core.voice.ContinuousVoiceSession
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.SpeechResponseEngine
import com.example.core.voice.VoiceRecognitionEngine
import com.example.core.voice.WakeWordEngine
import com.example.data.local.SaraDatabase
import com.example.data.local.SaraPreferencesStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MemoryRepository
import com.example.diagnostics.SaraDiagnostics
import com.example.diagnostics.SaraPerformanceMonitor
import com.example.diagnostics.SaraSelfHealingEngine
import com.example.services.SaraServiceHealthMonitor
import com.example.services.SaraServiceManager

class SaraRuntimeContainer private constructor(context: Context) {

    val appContext: Context = context.applicationContext

    val database: SaraDatabase by lazy { SaraDatabase.getInstance(appContext) }
    val preferencesStore: SaraPreferencesStore by lazy { SaraPreferencesStore(appContext) }
    val memoryRepository: MemoryRepository by lazy { MemoryRepository(database.memoryDao()) }
    val conversationRepository: ConversationRepository by lazy { ConversationRepository(database.conversationDao()) }
    val executionHistory: ExecutionHistory by lazy { ExecutionHistory(database.executionHistoryDao()) }

    val telemetryProvider: AndroidDeviceTelemetryProvider by lazy { AndroidDeviceTelemetryProvider(appContext) }
    val networkMonitor: AndroidNetworkMonitor by lazy { AndroidNetworkMonitor(appContext) }
    val performanceMonitor: SaraPerformanceMonitor by lazy { SaraPerformanceMonitor() }
    val serviceHealthMonitor: SaraServiceHealthMonitor by lazy { SaraServiceHealthMonitor() }

    val audioSessionManager: SaraAudioSessionManager by lazy { SaraAudioSessionManager() }
    val wakeWordEngine: WakeWordEngine by lazy { WakeWordEngine(audioSessionManager) }
    val recognitionEngine: VoiceRecognitionEngine by lazy { VoiceRecognitionEngine(appContext, audioSessionManager) }
    val speechEngine: SpeechResponseEngine by lazy { SpeechResponseEngine(appContext) }
    val continuousVoiceSession: ContinuousVoiceSession by lazy {
        ContinuousVoiceSession(audioSessionManager, wakeWordEngine, recognitionEngine, speechEngine)
    }

    val screenshotRepository: ScreenshotRepository by lazy { ScreenshotRepository(appContext) }
    val mediaProjectionManager: SaraMediaProjectionManager by lazy {
        SaraMediaProjectionManager(appContext, screenshotRepository)
    }
    val screenCaptureManager: ScreenCaptureManager by lazy {
        ScreenCaptureManager(mediaProjectionManager, screenshotRepository)
    }

    val deviceActionExecutor: AndroidDeviceActionExecutor by lazy { AndroidDeviceActionExecutor(appContext) }
    val commandClassifier: CommandClassifier by lazy { CommandClassifier(screenCaptureManager) }
    val permissionChecker: ActionPermissionChecker by lazy {
        ActionPermissionChecker(appContext, preferencesStore, recognitionEngine)
    }
    val actionRegistry: ActionRegistry by lazy { ActionRegistry(deviceActionExecutor, memoryRepository) }
    val taskExecutor: TaskExecutor by lazy { TaskExecutor(actionRegistry, executionHistory) }

    val contextManager: ContextManager by lazy {
        ContextManager(conversationRepository, memoryRepository, preferencesStore)
    }
    val aiResponseStreamer: AIResponseStreamer by lazy { AIResponseStreamer(appContext, contextManager) }

    val diagnostics: SaraDiagnostics by lazy {
        SaraDiagnostics(
            context = appContext,
            serviceHealthMonitor = serviceHealthMonitor,
            audioSessionManager = audioSessionManager,
            recognitionEngine = recognitionEngine,
            permissionChecker = permissionChecker,
            performanceMonitor = performanceMonitor,
            networkMonitor = networkMonitor,
            telemetryProvider = telemetryProvider,
            executionHistory = executionHistory,
            database = database,
        )
    }

    val overlayController: SaraOverlayController by lazy { SaraOverlayController() }

    val selfHealingEngine: SaraSelfHealingEngine by lazy {
        SaraSelfHealingEngine(
            context = appContext,
            diagnostics = diagnostics,
            audioSessionManager = audioSessionManager,
            recognitionEngine = recognitionEngine,
            overlayController = overlayController,
            networkMonitor = networkMonitor,
            conversationRepository = conversationRepository,
            executionHistory = executionHistory,
            onlineAiProvider = FirebaseOnlineAiProvider(),
        )
    }

    val intentRouter: IntentRouter by lazy {
        IntentRouter(
            classifier = commandClassifier,
            taskExecutor = taskExecutor,
            screenCaptureManager = screenCaptureManager,
            aiStreamer = aiResponseStreamer,
            executionHistory = executionHistory,
            diagnostics = diagnostics,
            selfHealingEngine = selfHealingEngine,
        )
    }

    val skydivePlanner: SkydiveActionPlanner by lazy { SkydiveActionPlanner() }
    val skydiveAutomationEngine: SkydiveAutomationEngine by lazy {
        SkydiveAutomationEngine(
            appContext = appContext,
            planner = skydivePlanner,
            executionHistory = executionHistory,
            onlineAiProvider = FirebaseOnlineAiProvider(),
            overlayController = overlayController,
        )
    }

    val serviceManager: SaraServiceManager by lazy {
        SaraServiceManager(
            context = appContext,
            permissionChecker = permissionChecker,
            healthMonitor = serviceHealthMonitor,
        )
    }

    companion object {
        @Volatile
        private var instance: SaraRuntimeContainer? = null

        fun getInstance(context: Context): SaraRuntimeContainer {
            return instance ?: synchronized(this) {
                instance ?: SaraRuntimeContainer(context).also { instance = it }
            }
        }
    }
}
