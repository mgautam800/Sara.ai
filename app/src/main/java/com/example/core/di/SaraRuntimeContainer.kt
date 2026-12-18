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
import com.example.core.engine.OfflineHybridBrain
import com.example.core.engine.OfflineMemoryItem
import com.example.core.engine.OfflineSyncQueue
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
    val cloudSyncRepository: com.example.cloud.SaraCloudSyncRepository by lazy {
        com.example.cloud.SaraCloudSyncRepository(appContext)
    }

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

    val offlineVisionAnalyzer: com.example.vision.OfflineVisionAnalyzer by lazy {
        com.example.vision.OfflineVisionAnalyzer()
    }
    val visionFrameBuffer: com.example.vision.VisionFrameBuffer by lazy {
        com.example.vision.VisionFrameBuffer()
    }
    val cameraVisionManager: com.example.vision.CameraVisionManager by lazy {
        com.example.vision.CameraVisionManager(
            context = appContext,
            frameBuffer = visionFrameBuffer,
            offlineAnalyzer = offlineVisionAnalyzer,
        )
    }
    val visionAiEngine: com.example.vision.VisionAiEngine by lazy {
        com.example.vision.VisionAiEngine(
            frameBuffer = visionFrameBuffer,
            offlineAnalyzer = offlineVisionAnalyzer,
        )
    }

    val deviceActionExecutor: AndroidDeviceActionExecutor by lazy { AndroidDeviceActionExecutor(appContext) }
    val commandClassifier: CommandClassifier by lazy { CommandClassifier(screenCaptureManager) }
    val permissionChecker: ActionPermissionChecker by lazy {
        ActionPermissionChecker(appContext, preferencesStore, recognitionEngine)
    }
    val actionRegistry: ActionRegistry by lazy { ActionRegistry(deviceActionExecutor, memoryRepository) }
    val taskExecutor: TaskExecutor by lazy { TaskExecutor(actionRegistry, executionHistory) }

    val localAiServerProvider: com.example.core.ai.LocalAiServerProvider by lazy {
        com.example.core.ai.LocalAiServerProvider()
    }

    val contextManager: ContextManager by lazy {
        ContextManager(conversationRepository, memoryRepository, preferencesStore)
    }
    val aiResponseStreamer: AIResponseStreamer by lazy {
        AIResponseStreamer(
            context = appContext,
            contextManager = contextManager,
            localAiProvider = localAiServerProvider,
            preferencesStore = preferencesStore,
        )
    }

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
            localAiServerProvider = localAiServerProvider,
            preferencesStore = preferencesStore,
            backgroundServerStateProvider = { backgroundHttpServer.state.value },
            visionFrameBuffer = visionFrameBuffer,
            cloudSyncRepository = cloudSyncRepository,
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

    val offlineBrain: OfflineHybridBrain by lazy { OfflineHybridBrain() }
    val offlineSyncQueue: OfflineSyncQueue by lazy { OfflineSyncQueue() }

    val intentRouter: IntentRouter by lazy {
        IntentRouter(
            classifier = commandClassifier,
            taskExecutor = taskExecutor,
            screenCaptureManager = screenCaptureManager,
            aiStreamer = aiResponseStreamer,
            executionHistory = executionHistory,
            diagnostics = diagnostics,
            selfHealingEngine = selfHealingEngine,
            offlineBrain = offlineBrain,
            memoryLookupProvider = {
                memoryRepository.getAllOnce().map {
                    OfflineMemoryItem(
                        title = it.title,
                        content = it.content,
                        category = it.category,
                    )
                }
            },
            offlineSyncQueue = offlineSyncQueue,
            visionFrameBuffer = visionFrameBuffer,
            cameraVisionManager = cameraVisionManager,
            visionAiEngine = visionAiEngine,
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

    val backgroundHttpServer: com.example.services.SaraBackgroundHttpServer by lazy {
        val moshi = com.squareup.moshi.Moshi.Builder().build()
        val mapAdapter = moshi.adapter<Map<String, Any?>>(
            com.squareup.moshi.Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
        )
        com.example.services.SaraBackgroundHttpServer(
            indexHtmlProvider = {
                appContext.assets.open("index.html").bufferedReader().use { it.readText() }
            },
            healthJsonProvider = { serverState ->
                val prefs = preferencesStore.getSnapshot()
                val telemetry = telemetryProvider.readBatteryTelemetry()
                val net = networkMonitor.networkStatus.value
                val svc = serviceHealthMonitor.snapshot.value
                mapAdapter.toJson(
                    mapOf(
                        "status" to "ok",
                        "app" to "SARA AI",
                        "serverRunning" to serverState.isRunning,
                        "host" to serverState.host,
                        "port" to serverState.port,
                        "requestsHandled" to serverState.requestCount,
                        "serviceState" to svc.serviceState.name,
                        "accessibilityConnected" to com.example.services.SaraAccessibilityService.isConnected.value,
                        "batteryPercent" to telemetry.batteryPercent,
                        "batteryCharging" to telemetry.isCharging,
                        "isOnline" to net.isOnline,
                        "transport" to net.transportLabel,
                        "localAiEndpoint" to prefs.localAiEndpoint,
                        "localAiModel" to prefs.localAiModel,
                        "localAiEnabled" to prefs.localAiEnabled,
                        "firebaseReady" to runCatching { com.google.firebase.FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false),
                        "firebaseUser" to runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email }.getOrNull(),
                        "pendingOfflineSync" to offlineSyncQueue.size(),
                    ),
                )
            },
            historyJsonProvider = {
                val convId = conversationRepository.getOrCreateActiveConversation()
                val recent = conversationRepository.getRecentContextMessages(convId, limit = 20)
                val items = recent.map { msg ->
                    mapOf(
                        "role" to if (msg.role == "USER") "user" else "sara",
                        "text" to msg.text,
                        "agent" to msg.agentId,
                        "runMode" to msg.runMode,
                        "isError" to msg.isError,
                        "ts" to msg.timestamp,
                    )
                }
                mapAdapter.toJson(mapOf("items" to items))
            },
            onExecuteCommand = { cmd -> executeBackendCommand(cmd, speakAloud = false) },
            onEmergencyStop = {
                skydiveAutomationEngine.cancel()
                speechEngine.stop()
            },
            syncJsonProvider = { serverState ->
                val user = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }.getOrNull()
                mapAdapter.toJson(
                    mapOf(
                        "status" to if (serverState.isRunning) "active" else "standby",
                        "online" to networkMonitor.networkStatus.value.isOnline,
                        "pendingOfflineSync" to offlineSyncQueue.size(),
                        "firebaseSignedIn" to (user != null),
                        "firebaseEmail" to user?.email.orEmpty(),
                    ),
                )
            },
            onTriggerSync = {
                val user = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }.getOrNull()
                var synced = 0
                if (user != null) {
                    val memories = runCatching { memoryRepository.getAllOnce() }.getOrDefault(emptyList())
                    memories.take(25).forEach { mem ->
                        if (cloudSyncRepository.upsertMemory(user.uid, mem).isSuccess) synced++
                    }
                }
                mapAdapter.toJson(
                    mapOf(
                        "ok" to true,
                        "syncedMemories" to synced,
                        "pendingOfflineSync" to offlineSyncQueue.size(),
                    ),
                )
            },
        )
    }

    suspend fun ensureBackgroundServerRunning(): Boolean {
        val prefs = preferencesStore.getSnapshot()
        if (!prefs.backgroundServerEnabled) return false
        return backgroundHttpServer.start(preferredPort = prefs.backgroundServerPort)
    }

    suspend fun executeBackendCommand(
        command: String,
        speakAloud: Boolean = false,
    ): com.example.services.HttpCommandOutcome {
        val prefs = preferencesStore.getSnapshot()
        val telemetry = telemetryProvider.readBatteryTelemetry()
        networkMonitor.refreshNow()
        val network = networkMonitor.networkStatus.value
        val convId = conversationRepository.getOrCreateActiveConversation()

        val runMode = if (prefs.operatingMode.name == "OFFLINE") {
            com.example.core.model.EffectiveRunMode.OFFLINE
        } else if (network.isOnline) {
            com.example.core.model.EffectiveRunMode.ONLINE
        } else {
            com.example.core.model.EffectiveRunMode.OFFLINE
        }

        val userMsgId = conversationRepository.appendMessage(
            conversationId = convId,
            role = com.example.data.local.MessageRole.USER,
            text = command,
            agentId = com.example.core.model.AgentId.PERSONAL_ASSISTANT,
            runMode = runMode,
            updateTitleFromPrompt = command,
        )

        val securityPrefs = com.example.core.automation.SecurityApprovalPreferences(
            confirmBeforeMessages = prefs.confirmBeforeMessages,
            confirmBeforeSocialActions = prefs.confirmBeforeSocialActions,
            confirmBeforePurchases = prefs.confirmBeforePurchases,
            allowCloudScreenUpload = prefs.allowCloudScreenUpload,
        )
        val skydivePlan = skydiveAutomationEngine.tryPlan(command, securityPrefs)

        if (skydivePlan != null) {
            val outcome = skydiveAutomationEngine.executePlan(
                plan = skydivePlan,
                effectiveRunMode = runMode,
                languageMode = prefs.languageMode,
                allowCloudScreenUpload = prefs.allowCloudScreenUpload,
            )
            conversationRepository.appendMessage(
                conversationId = convId,
                role = com.example.data.local.MessageRole.SARA,
                text = outcome.message,
                agentId = outcome.agentId,
                runMode = runMode,
                isError = outcome.isError,
            )
            if (speakAloud && prefs.speakResponsesAloud) {
                speechEngine.speak(
                    text = outcome.message,
                    languageMode = prefs.languageMode,
                    voiceGender = prefs.voiceGender,
                    speed = prefs.speechSpeed,
                    pitch = prefs.speechPitch,
                )
            }
            return com.example.services.HttpCommandOutcome(
                reply = outcome.message,
                agent = agentTitle(outcome.agentId),
                runMode = runMode.badge,
                isError = outcome.isError,
            )
        }

        var outcome = com.example.services.HttpCommandOutcome(
            reply = "No response produced.",
            agent = agentTitle(com.example.core.model.AgentId.PERSONAL_ASSISTANT),
            runMode = runMode.badge,
            isError = true,
        )
        intentRouter.routeAndExecute(
            rawCommand = command,
            conversationId = convId,
            effectiveRunMode = runMode,
            languageMode = prefs.languageMode,
            telemetry = telemetry,
            networkStatus = network,
            excludeMessageId = userMsgId,
        ).collect { event ->
            if (event is com.example.core.engine.RoutedResponseEvent.Completed) {
                val replyText = if (event.requiresScreenshotConsent) {
                    com.example.services.SaraNotificationManager.showScreenshotConsentPromptNotification(appContext)
                    "Background se screenshot capture ke liye screen par SARA notification tap karke MediaProjection consent allow karein."
                } else {
                    event.finalText
                }
                conversationRepository.appendMessage(
                    conversationId = convId,
                    role = com.example.data.local.MessageRole.SARA,
                    text = replyText,
                    agentId = event.agentId,
                    runMode = event.runMode,
                    isError = event.isError,
                )
                if (speakAloud && prefs.speakResponsesAloud) {
                    speechEngine.speak(
                        text = replyText,
                        languageMode = prefs.languageMode,
                        voiceGender = prefs.voiceGender,
                        speed = prefs.speechSpeed,
                        pitch = prefs.speechPitch,
                    )
                }
                outcome = com.example.services.HttpCommandOutcome(
                    reply = replyText,
                    agent = agentTitle(event.agentId),
                    runMode = event.runMode.badge,
                    isError = event.isError,
                )
            }
        }
        return outcome
    }

    private fun agentTitle(agentId: com.example.core.model.AgentId): String {
        return com.example.core.model.SaraPhaseRegistry.agents
            .firstOrNull { it.id == agentId }?.title
            ?: agentId.name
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
