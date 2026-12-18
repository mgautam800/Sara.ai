package com.example.ui.state

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.capture.CaptureOutcome
import com.example.capture.CapturedScreenshot
import com.example.capture.ScreenCaptureManager
import com.example.capture.ScreenshotRepository
import com.example.capture.ScreenshotWorkflowState
import com.example.core.ai.FirebaseOnlineAiProvider
import com.example.core.ai.LocalAiServerProvider
import com.example.core.ai.LocalServerHealth
import com.example.core.automation.AutomationTaskState
import com.example.core.automation.SaraOverlayController
import com.example.core.automation.SaraOverlayState
import com.example.core.automation.SecurityApprovalPreferences
import com.example.core.automation.SkydiveAutomationEngine
import com.example.core.automation.StepStatus
import com.example.core.automation.TaskStep
import com.example.core.device.AndroidDeviceActionExecutor
import com.example.core.device.AndroidDeviceCapabilityDetector
import com.example.core.device.DeviceTelemetryProvider
import com.example.core.device.DeviceVoiceCapabilities
import com.example.core.device.NetworkMonitor
import com.example.core.device.NetworkStatus
import com.example.core.di.SaraRuntimeContainer
import com.example.core.engine.CommandProgress
import com.example.core.engine.ExecutionHistory
import com.example.core.engine.IntentRouter
import com.example.core.engine.RoutedResponseEvent
import com.example.core.engine.SaraCommandEngine
import com.example.core.model.AgentId
import com.example.core.model.AgentSpec
import com.example.core.model.AssistantState
import com.example.core.model.CommandHistoryItem
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.QuickCommand
import com.example.core.model.SaraPhaseRegistry
import com.example.core.model.SystemTelemetry
import com.example.core.model.VoiceGender
import com.example.core.voice.AudioPipelineState
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.SpeechResponseEngine
import com.example.core.voice.VoiceController
import com.example.core.voice.VoiceProfileManager
import com.example.core.voice.VoiceRecognitionEngine
import com.example.core.voice.VoiceStatus
import com.example.core.voice.WakeWordEngine
import com.example.data.local.ConversationEntity
import com.example.data.local.ExecutionHistoryEntity
import com.example.data.local.MemoryCategory
import com.example.data.local.MemoryEntity
import com.example.data.local.MessageRole
import com.example.data.local.SaraPreferencesStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MemoryRepository
import com.example.diagnostics.HealthCheckReport
import com.example.diagnostics.SaraDiagnostics
import com.example.diagnostics.SaraErrorLogger
import com.example.diagnostics.SaraLogEntry
import com.example.diagnostics.SaraSelfHealingEngine
import com.example.diagnostics.SelfHealingReport
import com.example.services.BackgroundHttpServerState
import com.example.services.SaraBackgroundHttpServer
import com.example.services.SaraServiceHealthMonitor
import com.example.services.SaraServiceManager
import com.example.services.ServiceActionResult
import com.example.services.ServiceHealthSnapshot
import com.example.ui.components.UiChatMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class MainUiState(
    val languageMode: LanguageMode = LanguageMode.HINGLISH,
    val operatingMode: OperatingMode = OperatingMode.AUTO,
    val networkStatus: NetworkStatus = NetworkStatus(),
    val effectiveRunMode: EffectiveRunMode = EffectiveRunMode.OFFLINE,
    val assistantState: AssistantState = AssistantState.STANDBY,
    val voiceStatus: VoiceStatus = VoiceStatus(),
    val voiceGender: VoiceGender = VoiceGender.FEMALE,
    val speechSpeed: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speakResponsesAloud: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val micPrivacyEnabled: Boolean = true,
    val notifyOnBoot: Boolean = true,
    val useMemoryInContext: Boolean = true,
    val continuousHandsFreeMode: Boolean = false,
    val voiceProfileEnrolled: Boolean = false,
    val enrolledVoicePhrase: String = "",
    val isVaultUnlocked: Boolean = false,
    val confirmBeforeMessages: Boolean = true,
    val confirmBeforeSocialActions: Boolean = true,
    val confirmBeforePurchases: Boolean = true,
    val allowCloudScreenUpload: Boolean = false,
    val isGeminiLiveOpen: Boolean = false,
    val liveTaskState: AutomationTaskState = AutomationTaskState(),
    val pendingTaskApprovalPrompt: String? = null,
    val overlayState: SaraOverlayState = SaraOverlayState(),
    val deviceCapabilities: DeviceVoiceCapabilities = DeviceVoiceCapabilities(),
    val persistedTaskHistory: List<ExecutionHistoryEntity> = emptyList(),
    val audioPipelineState: AudioPipelineState = AudioPipelineState.IDLE,
    val audioLevel: Float = 0f,
    val serviceHealth: ServiceHealthSnapshot = ServiceHealthSnapshot(),
    val activeAgent: AgentSpec = SaraPhaseRegistry.agents.first(),
    val telemetry: SystemTelemetry = SystemTelemetry(),
    val commandInput: String = "",
    val activeCommand: String = "",
    val liveResponseText: String = "",
    val streamingMessageText: String = "",
    val lastCommandError: Boolean = false,
    val isEmergencyStopped: Boolean = false,
    val commandHistory: List<CommandHistoryItem> = emptyList(),
    val conversations: List<ConversationEntity> = emptyList(),
    val activeConversationId: Long? = null,
    val messages: List<UiChatMessage> = emptyList(),
    val pendingMemoryApprovalDraft: String? = null,
    val selectedAttachmentUri: String? = null,
    val memories: List<MemoryEntity> = emptyList(),
    val memorySearchQuery: String = "",
    val screenshots: List<CapturedScreenshot> = emptyList(),
    val screenshotWorkflowState: ScreenshotWorkflowState = ScreenshotWorkflowState.Idle,
    val diagnosticsReport: HealthCheckReport? = null,
    val selfHealingReport: SelfHealingReport? = null,
    val isSelfHealing: Boolean = false,
    val neuralStatusLabel: String = "Nominal",
    val errorLogs: List<SaraLogEntry> = emptyList(),
    val speakingMessageId: Long? = null,
    val agents: List<AgentSpec> = SaraPhaseRegistry.agents,
    val quickCommands: List<QuickCommand> = SaraPhaseRegistry.quickCommands,
    val localAiEndpoint: String = "http://127.0.0.1:8080",
    val localAiModel: String = "llama-3.2-3b-instruct",
    val localAiEnabled: Boolean = true,
    val localAiHealth: LocalServerHealth? = null,
    val isTestingLocalAi: Boolean = false,
    val backgroundServerEnabled: Boolean = true,
    val backgroundServerPort: Int = 8765,
    val backgroundServerState: BackgroundHttpServerState = BackgroundHttpServerState(),
)

class MainViewModel(
    private val telemetryProvider: DeviceTelemetryProvider,
    private val networkMonitor: NetworkMonitor,
    private val voiceController: VoiceController? = null,
    private val commandEngine: SaraCommandEngine? = null,
    private val intentRouter: IntentRouter? = null,
    private val recognitionEngine: VoiceRecognitionEngine? = null,
    private val speechEngine: SpeechResponseEngine? = null,
    private val audioSessionManager: SaraAudioSessionManager? = null,
    private val wakeWordEngine: WakeWordEngine? = null,
    private val conversationRepository: ConversationRepository? = null,
    private val memoryRepository: MemoryRepository? = null,
    private val preferencesStore: SaraPreferencesStore? = null,
    private val screenCaptureManager: ScreenCaptureManager? = null,
    private val screenshotRepository: ScreenshotRepository? = null,
    private val serviceManager: SaraServiceManager? = null,
    private val serviceHealthMonitor: SaraServiceHealthMonitor? = null,
    private val diagnostics: SaraDiagnostics? = null,
    private val deviceActionExecutor: AndroidDeviceActionExecutor? = null,
    private val executionHistory: ExecutionHistory? = null,
    private val appContext: Context? = null,
    private val skydiveAutomationEngine: SkydiveAutomationEngine? = null,
    private val overlayController: SaraOverlayController? = null,
    private val selfHealingEngine: SaraSelfHealingEngine? = null,
    private val localAiServerProvider: LocalAiServerProvider? = null,
    private val backgroundHttpServer: SaraBackgroundHttpServer? = null,
) : ViewModel() {

    private var activeCommandJob: Job? = null
    private val activeConvIdFlow = MutableStateFlow<Long?>(null)
    private val memoryQueryFlow = MutableStateFlow("")
    private val messageSearchQueries = MutableStateFlow<Map<Long, String>>(emptyMap())

    private val _uiState = MutableStateFlow(
        run {
            val initialNetwork = networkMonitor.networkStatus.value
            MainUiState(
                telemetry = telemetryProvider.readBatteryTelemetry(),
                networkStatus = initialNetwork,
                effectiveRunMode = resolveEffectiveMode(OperatingMode.AUTO, initialNetwork),
                voiceStatus = voiceController?.voiceStatus?.value ?: VoiceStatus(),
                deviceCapabilities = appContext?.let {
                    runCatching { AndroidDeviceCapabilityDetector.detect(it) }.getOrNull()
                } ?: DeviceVoiceCapabilities(),
            )
        },
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        observeCoreFlows()
        initializePersistenceIfAvailable()
    }

    @Suppress("OPT_IN_USAGE")
    private fun observeCoreFlows() {
        viewModelScope.launch {
            networkMonitor.networkStatus.collect { net ->
                _uiState.update { state ->
                    state.copy(
                        networkStatus = net,
                        effectiveRunMode = resolveEffectiveMode(state.operatingMode, net),
                    )
                }
            }
        }

        voiceController?.let { legacyVoice ->
            viewModelScope.launch {
                legacyVoice.voiceStatus.collect { voice ->
                    _uiState.update { state ->
                        val nextAssistant = when {
                            state.isEmergencyStopped -> AssistantState.STOPPED
                            voice.isListening -> AssistantState.LISTENING
                            activeCommandJob?.isActive == true -> AssistantState.THINKING
                            voice.isSpeaking -> AssistantState.SPEAKING
                            else -> AssistantState.STANDBY
                        }
                        state.copy(
                            voiceStatus = voice,
                            assistantState = nextAssistant,
                        )
                    }
                }
            }
        }

        recognitionEngine?.let { rec ->
            viewModelScope.launch {
                rec.state.collect { recState ->
                    val speaking = speechEngine?.isSpeaking?.value == true
                    _uiState.update { state ->
                        val voiceStatus = VoiceStatus(
                            isListening = recState.isListening,
                            isSpeaking = speaking,
                            partialTranscript = recState.partialText,
                            lastError = recState.lastError,
                            isRecognitionAvailable = recState.isAvailable,
                        )
                        val nextAssistant = when {
                            state.isEmergencyStopped -> AssistantState.STOPPED
                            recState.isListening -> AssistantState.LISTENING
                            activeCommandJob?.isActive == true -> AssistantState.THINKING
                            speaking -> AssistantState.SPEAKING
                            else -> AssistantState.STANDBY
                        }
                        state.copy(
                            voiceStatus = voiceStatus,
                            audioLevel = recState.rmsNormalized,
                            assistantState = nextAssistant,
                        )
                    }
                }
            }
        }

        speechEngine?.let { tts ->
            viewModelScope.launch {
                var wasSpeaking = false
                tts.isSpeaking.collect { speaking ->
                    _uiState.update { state ->
                        val updatedVoice = state.voiceStatus.copy(isSpeaking = speaking)
                        val nextAssistant = when {
                            state.isEmergencyStopped -> AssistantState.STOPPED
                            updatedVoice.isListening -> AssistantState.LISTENING
                            activeCommandJob?.isActive == true -> AssistantState.THINKING
                            speaking -> AssistantState.SPEAKING
                            else -> AssistantState.STANDBY
                        }
                        state.copy(
                            voiceStatus = updatedVoice,
                            assistantState = nextAssistant,
                            speakingMessageId = if (speaking) tts.activeMessageId.value else null,
                        )
                    }
                    if (wasSpeaking && !speaking) {
                        val snapshot = _uiState.value
                        val hasMic = appContext?.let {
                            ContextCompat.checkSelfPermission(it, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED
                        } ?: false
                        if (hasMic &&
                            snapshot.isGeminiLiveOpen &&
                            snapshot.continuousHandsFreeMode &&
                            !snapshot.isEmergencyStopped &&
                            snapshot.micPrivacyEnabled &&
                            activeCommandJob?.isActive != true &&
                            !snapshot.voiceStatus.isListening
                        ) {
                            delay(250)
                            if (_uiState.value.isGeminiLiveOpen &&
                                _uiState.value.continuousHandsFreeMode &&
                                !_uiState.value.isEmergencyStopped &&
                                !tts.isSpeaking.value
                            ) {
                                startVoiceRecognitionInternal()
                            }
                        }
                    }
                    wasSpeaking = speaking
                }
            }
        }

        audioSessionManager?.let { asm ->
            viewModelScope.launch {
                asm.pipelineState.collect { pState ->
                    _uiState.update { it.copy(audioPipelineState = pState) }
                }
            }
        }

        wakeWordEngine?.let { wwe ->
            viewModelScope.launch {
                wwe.audioLevel.collect { level ->
                    if (level > 0f) {
                        _uiState.update { it.copy(audioLevel = level) }
                    }
                }
            }
        }

        serviceHealthMonitor?.let { shm ->
            viewModelScope.launch {
                shm.snapshot.collect { snap ->
                    _uiState.update { it.copy(serviceHealth = snap) }
                }
            }
        }

        screenCaptureManager?.let { scm ->
            viewModelScope.launch {
                scm.workflowState.collect { wf ->
                    _uiState.update { it.copy(screenshotWorkflowState = wf) }
                }
            }
        }

        screenshotRepository?.let { repo ->
            viewModelScope.launch {
                repo.screenshots.collect { list ->
                    _uiState.update { it.copy(screenshots = list) }
                }
            }
        }

        viewModelScope.launch {
            SaraErrorLogger.logs.collect { entries ->
                _uiState.update { it.copy(errorLogs = entries) }
            }
        }

        preferencesStore?.let { store ->
            viewModelScope.launch {
                store.preferencesFlow.collect { prefs ->
                    _uiState.update { state ->
                        state.copy(
                            languageMode = prefs.languageMode,
                            operatingMode = prefs.operatingMode,
                            voiceGender = prefs.voiceGender,
                            speechSpeed = prefs.speechSpeed,
                            speechPitch = prefs.speechPitch,
                            speakResponsesAloud = prefs.speakResponsesAloud,
                            wakeWordEnabled = prefs.wakeWordEnabled,
                            micPrivacyEnabled = prefs.micPrivacyEnabled,
                            notifyOnBoot = prefs.notifyOnBoot,
                            useMemoryInContext = prefs.useMemoryInContext,
                            continuousHandsFreeMode = prefs.continuousHandsFreeMode,
                            voiceProfileEnrolled = prefs.voiceProfileEnrolled,
                            enrolledVoicePhrase = prefs.enrolledVoicePhrase,
                            confirmBeforeMessages = prefs.confirmBeforeMessages,
                            confirmBeforeSocialActions = prefs.confirmBeforeSocialActions,
                            confirmBeforePurchases = prefs.confirmBeforePurchases,
                            allowCloudScreenUpload = prefs.allowCloudScreenUpload,
                            localAiEndpoint = prefs.localAiEndpoint,
                            localAiModel = prefs.localAiModel,
                            localAiEnabled = prefs.localAiEnabled,
                            backgroundServerEnabled = prefs.backgroundServerEnabled,
                            backgroundServerPort = prefs.backgroundServerPort,
                            effectiveRunMode = resolveEffectiveMode(prefs.operatingMode, state.networkStatus),
                        )
                    }
                }
            }
        }

        backgroundHttpServer?.let { server ->
            viewModelScope.launch {
                server.state.collect { serverState ->
                    _uiState.update { it.copy(backgroundServerState = serverState) }
                }
            }
        }

        executionHistory?.let { history ->
            viewModelScope.launch {
                history.recentExecutions.collect { entries ->
                    _uiState.update { it.copy(persistedTaskHistory = entries) }
                }
            }
        }

        skydiveAutomationEngine?.let { engine ->
            viewModelScope.launch {
                engine.taskState.drop(1).collect { task ->
                    _uiState.update { it.copy(liveTaskState = task) }
                }
            }
            viewModelScope.launch {
                engine.pendingApprovalPrompt.collect { prompt ->
                    _uiState.update { it.copy(pendingTaskApprovalPrompt = prompt) }
                }
            }
        }

        overlayController?.let { overlay ->
            viewModelScope.launch {
                overlay.state.collect { oState ->
                    _uiState.update { it.copy(overlayState = oState) }
                }
            }
        }

        selfHealingEngine?.let { healer ->
            viewModelScope.launch {
                healer.latestReport.collect { report ->
                    _uiState.update { it.copy(selfHealingReport = report) }
                }
            }
            viewModelScope.launch {
                healer.isHealing.collect { healing ->
                    _uiState.update { it.copy(isSelfHealing = healing) }
                }
            }
            viewModelScope.launch {
                healer.neuralStatusLabel.collect { status ->
                    _uiState.update { it.copy(neuralStatusLabel = status) }
                }
            }
        }

        memoryRepository?.let { repo ->
            viewModelScope.launch {
                memoryQueryFlow.flatMapLatest { q -> repo.searchMemories(q) }.collect { list ->
                    _uiState.update { it.copy(memories = list) }
                }
            }
        }

        conversationRepository?.let { repo ->
            viewModelScope.launch {
                repo.conversations.collect { convList ->
                    _uiState.update { it.copy(conversations = convList) }
                }
            }
            viewModelScope.launch {
                combine(
                    activeConvIdFlow.flatMapLatest { convId ->
                        if (convId == null) flowOf(emptyList()) else repo.observeMessages(convId)
                    },
                    messageSearchQueries,
                ) { dbMessages, searchQueries ->
                    dbMessages.map { entity ->
                        UiChatMessage(
                            id = entity.id,
                            role = runCatching { MessageRole.valueOf(entity.role) }.getOrDefault(MessageRole.SARA),
                            text = entity.text,
                            agentId = runCatching { AgentId.valueOf(entity.agentId) }.getOrDefault(AgentId.PERSONAL_ASSISTANT),
                            runMode = runCatching { EffectiveRunMode.valueOf(entity.runMode) }.getOrDefault(EffectiveRunMode.OFFLINE),
                            attachmentUri = entity.attachmentUri,
                            screenshotUri = entity.screenshotUri,
                            suggestedWebSearchQuery = searchQueries[entity.id],
                            isError = entity.isError,
                            timestamp = entity.timestamp,
                        )
                    }
                }.collect { uiMsgs ->
                    _uiState.update { it.copy(messages = uiMsgs) }
                }
            }
        }
    }

    private fun initializePersistenceIfAvailable() {
        viewModelScope.launch {
            conversationRepository?.let { repo ->
                val convId = repo.getOrCreateActiveConversation()
                activeConvIdFlow.value = convId
                _uiState.update { it.copy(activeConversationId = convId) }
            }
            screenshotRepository?.refreshFromMediaStore()
            val prefs = preferencesStore?.getSnapshot()
            if (prefs?.backgroundServerEnabled != false) {
                backgroundHttpServer?.start(preferredPort = prefs?.backgroundServerPort ?: 8765)
            }
        }
    }

    fun onCommandInputChange(value: String) {
        _uiState.update { it.copy(commandInput = value) }
    }

    fun onAttachmentPicked(uri: String?) {
        _uiState.update { it.copy(selectedAttachmentUri = uri) }
    }

    fun clearAttachment() {
        _uiState.update { it.copy(selectedAttachmentUri = null) }
    }

    fun onSaraStartVoiceAction(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        val state = _uiState.value
        if (state.isEmergencyStopped) {
            resumeFromEmergencyStop()
        }

        if (!state.micPrivacyEnabled) {
            _uiState.update {
                it.copy(
                    liveResponseText = "Mic privacy switch OFF hai. Settings mein Microphone Access enable karein ya command type karein.",
                    lastCommandError = true,
                )
            }
            return
        }

        if (state.voiceStatus.isListening) {
            recognitionEngine?.stopListening()
            voiceController?.stopListening()
            return
        }

        if (activeCommandJob?.isActive == true || state.voiceStatus.isSpeaking) {
            activeCommandJob?.cancel()
            speechEngine?.stop()
            voiceController?.stopSpeaking()
            _uiState.update { it.copy(assistantState = AssistantState.STANDBY, streamingMessageText = "") }
            return
        }

        if (!hasMicPermission) {
            requestMicPermission()
            return
        }

        startVoiceRecognitionInternal()
    }

    fun onMicPermissionResult(granted: Boolean) {
        if (granted) {
            startVoiceRecognitionInternal()
        } else {
            _uiState.update {
                it.copy(
                    liveResponseText = "Mic permission nahi mili. Aap neeche box mein command type karke turant chala sakte hain.",
                    lastCommandError = true,
                )
            }
        }
    }

    private fun startVoiceRecognitionInternal() {
        val lang = _uiState.value.languageMode
        if (recognitionEngine != null) {
            recognitionEngine.startListening(
                languageMode = lang,
                onResult = { recognizedText ->
                    _uiState.update { it.copy(commandInput = recognizedText) }
                    executeCommand(recognizedText)
                },
                onError = { errorMsg ->
                    _uiState.update {
                        it.copy(
                            liveResponseText = errorMsg,
                            lastCommandError = true,
                            assistantState = if (it.isEmergencyStopped) AssistantState.STOPPED else AssistantState.STANDBY,
                        )
                    }
                },
            )
        } else {
            voiceController?.startListening(
                languageMode = lang,
                onFinalResult = { recognizedText ->
                    _uiState.update { it.copy(commandInput = recognizedText) }
                    executeCommand(recognizedText)
                },
                onError = { errorMsg ->
                    _uiState.update {
                        it.copy(
                            liveResponseText = errorMsg,
                            lastCommandError = true,
                            assistantState = if (it.isEmergencyStopped) AssistantState.STOPPED else AssistantState.STANDBY,
                        )
                    }
                },
            )
        }
    }

    fun submitTypedCommand() {
        val state = _uiState.value
        val raw = state.commandInput.trim()
        if (raw.isNotEmpty() || !state.selectedAttachmentUri.isNullOrBlank()) {
            executeCommand(raw.ifBlank { "Is attached photo ko analyze karein." })
        }
    }

    fun executeCommand(rawCommand: String) {
        val attachmentUri = _uiState.value.selectedAttachmentUri
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty() && attachmentUri == null) return

        // Voice-first approval: if a Skydive step is waiting for confirmation, handle Haan/Nahi without cancelling the running task
        if (attachmentUri == null && _uiState.value.pendingTaskApprovalPrompt != null) {
            val lower = trimmed.lowercase(java.util.Locale.ROOT)
            when {
                isPositiveVoiceApproval(lower) -> {
                    _uiState.update { it.copy(commandInput = "", liveResponseText = "Approved! Action aage badh raha hai...") }
                    approvePendingTaskStep()
                    return
                }
                isNegativeVoiceRejection(lower) -> {
                    _uiState.update { it.copy(commandInput = "", liveResponseText = "Action cancel kar diya gaya.") }
                    rejectPendingTaskStep()
                    return
                }
                else -> {
                    // User issued a new command instead of confirming — reject pending confirmation cleanly
                    rejectPendingTaskStep()
                }
            }
        }

        if (_uiState.value.isEmergencyStopped) {
            resumeFromEmergencyStop()
        }

        activeCommandJob?.cancel()
        if (recognitionEngine?.state?.value?.isListening == true) {
            recognitionEngine.stopListening()
        }
        if (speechEngine?.isSpeaking?.value == true) {
            speechEngine.stop()
        }
        voiceController?.stopListening()
        voiceController?.stopSpeaking()
        networkMonitor.refreshNow()

        val snapshotTelemetry = telemetryProvider.readBatteryTelemetry()
        val currentState = _uiState.value
        val currentNet = networkMonitor.networkStatus.value
        val runMode = resolveEffectiveMode(currentState.operatingMode, currentNet)
        val effectiveCommand = trimmed.ifBlank { "Is attached image ka analysis karein." }

        if (attachmentUri == null && handleVoiceVaultCommandIfMatched(effectiveCommand, currentState, runMode)) {
            return
        }

        val taskId = "TASK-${(System.currentTimeMillis() % 10000).toString().padStart(4, '0')}"
        _uiState.update {
            it.copy(
                telemetry = snapshotTelemetry,
                networkStatus = currentNet,
                effectiveRunMode = runMode,
                activeCommand = effectiveCommand,
                commandInput = "",
                selectedAttachmentUri = null,
                pendingMemoryApprovalDraft = null,
                liveResponseText = "Kaam shuru ho raha hai...",
                streamingMessageText = "SARA soch rahi hai...",
                lastCommandError = false,
                assistantState = AssistantState.THINKING,
                liveTaskState = AutomationTaskState(
                    taskId = taskId,
                    instruction = effectiveCommand,
                    currentApp = "SARA Core",
                    currentAction = "Understanding & routing command",
                    steps = listOf(
                        TaskStep(1, "Understand Hindi/Hinglish/English intent", "SARA Core", StepStatus.COMPLETED),
                        TaskStep(2, "Execute & verify action", currentState.activeAgent.title, StepStatus.RUNNING),
                    ),
                    isRunning = true,
                ),
            )
        }

        val securityPrefs = SecurityApprovalPreferences(
            confirmBeforeMessages = currentState.confirmBeforeMessages,
            confirmBeforeSocialActions = currentState.confirmBeforeSocialActions,
            confirmBeforePurchases = currentState.confirmBeforePurchases,
            allowCloudScreenUpload = currentState.allowCloudScreenUpload,
        )
        val skydivePlan = if (attachmentUri == null) {
            skydiveAutomationEngine?.tryPlan(effectiveCommand, securityPrefs)
        } else {
            null
        }

        activeCommandJob = viewModelScope.launch {
            val convRepo = conversationRepository
            var convId = activeConvIdFlow.value
            var userMsgId: Long? = null

            val userPersistJob = if (convRepo != null) {
                if (skydivePlan != null) {
                    // Launch user message persistence concurrently so Skydive launches instantly
                    launch {
                        val ensuredConvId = convId ?: convRepo.getOrCreateActiveConversation().also {
                            activeConvIdFlow.value = it
                            _uiState.update { s -> s.copy(activeConversationId = it) }
                        }
                        convRepo.appendMessage(
                            conversationId = ensuredConvId,
                            role = MessageRole.USER,
                            text = effectiveCommand,
                            agentId = currentState.activeAgent.id,
                            runMode = runMode,
                            attachmentUri = attachmentUri,
                            updateTitleFromPrompt = if (currentState.messages.isEmpty()) effectiveCommand else null,
                        )
                    }
                } else {
                    if (convId == null) {
                        convId = convRepo.getOrCreateActiveConversation()
                        activeConvIdFlow.value = convId
                        _uiState.update { it.copy(activeConversationId = convId) }
                    }
                    userMsgId = convRepo.appendMessage(
                        conversationId = convId,
                        role = MessageRole.USER,
                        text = effectiveCommand,
                        agentId = currentState.activeAgent.id,
                        runMode = runMode,
                        attachmentUri = attachmentUri,
                        updateTitleFromPrompt = if (currentState.messages.isEmpty()) effectiveCommand else null,
                    )
                    null
                }
            } else {
                appendLocalBubble(
                    role = MessageRole.USER,
                    text = effectiveCommand,
                    agentId = currentState.activeAgent.id,
                    runMode = runMode,
                    attachmentUri = attachmentUri,
                )
                null
            }

            if (skydivePlan != null && skydiveAutomationEngine != null) {
                val outcome = skydiveAutomationEngine.executePlan(
                    plan = skydivePlan,
                    effectiveRunMode = runMode,
                    languageMode = currentState.languageMode,
                    allowCloudScreenUpload = currentState.allowCloudScreenUpload,
                )
                userPersistJob?.join()
                onCommandCompleted(
                    commandText = effectiveCommand,
                    agentId = outcome.agentId,
                    runMode = runMode,
                    finalText = outcome.message,
                    isError = outcome.isError,
                    convId = activeConvIdFlow.value ?: convId,
                    memoryApprovalDraft = null,
                    preserveSkydiveTaskState = true,
                )
            } else if (intentRouter != null) {
                intentRouter.routeAndExecute(
                    rawCommand = effectiveCommand,
                    conversationId = convId,
                    effectiveRunMode = runMode,
                    languageMode = currentState.languageMode,
                    telemetry = snapshotTelemetry,
                    networkStatus = currentNet,
                    attachmentUri = attachmentUri,
                    excludeMessageId = userMsgId,
                ).collect { event ->
                    when (event) {
                        is RoutedResponseEvent.Streaming -> {
                            val agent = getAgentById(event.agentId) ?: _uiState.value.activeAgent
                            _uiState.update {
                                it.copy(
                                    activeAgent = agent,
                                    effectiveRunMode = event.runMode,
                                    liveResponseText = event.partialText,
                                    streamingMessageText = event.partialText,
                                    assistantState = AssistantState.THINKING,
                                )
                            }
                        }

                        is RoutedResponseEvent.Completed -> {
                            onCommandCompleted(
                                commandText = effectiveCommand,
                                agentId = event.agentId,
                                runMode = event.runMode,
                                finalText = event.finalText,
                                isError = event.isError,
                                convId = convId,
                                memoryApprovalDraft = event.memoryApprovalDraft,
                                suggestedWebSearchQuery = event.suggestedWebSearchQuery,
                            )
                        }
                    }
                }
            } else if (commandEngine != null) {
                commandEngine.executeCommand(
                    rawCommand = effectiveCommand,
                    effectiveRunMode = runMode,
                    languageMode = currentState.languageMode,
                    telemetry = snapshotTelemetry,
                    networkStatus = currentNet,
                ).collect { progress ->
                    when (progress) {
                        is CommandProgress.Running -> {
                            val agent = getAgentById(progress.agentId) ?: _uiState.value.activeAgent
                            _uiState.update {
                                it.copy(
                                    activeAgent = agent,
                                    effectiveRunMode = progress.runMode,
                                    liveResponseText = progress.partialText,
                                    streamingMessageText = progress.partialText,
                                    assistantState = AssistantState.THINKING,
                                )
                            }
                        }

                        is CommandProgress.Completed -> {
                            onCommandCompleted(
                                commandText = effectiveCommand,
                                agentId = progress.agentId,
                                runMode = progress.runMode,
                                finalText = progress.finalText,
                                isError = progress.isError,
                                convId = convId,
                                memoryApprovalDraft = null,
                                suggestedWebSearchQuery = null,
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun onCommandCompleted(
        commandText: String,
        agentId: AgentId,
        runMode: EffectiveRunMode,
        finalText: String,
        isError: Boolean,
        convId: Long?,
        memoryApprovalDraft: String?,
        suggestedWebSearchQuery: String? = null,
        preserveSkydiveTaskState: Boolean = false,
    ) {
        val agent = getAgentById(agentId) ?: _uiState.value.activeAgent
        val historyItem = CommandHistoryItem(
            id = System.currentTimeMillis(),
            command = commandText,
            response = finalText,
            agentId = agentId,
            runMode = runMode,
            isError = isError,
        )

        val convRepo = conversationRepository
        var savedMsgId: Long? = null
        if (convRepo != null && convId != null) {
            savedMsgId = convRepo.appendMessage(
                conversationId = convId,
                role = MessageRole.SARA,
                text = finalText,
                agentId = agentId,
                runMode = runMode,
                isError = isError,
            )
            if (!suggestedWebSearchQuery.isNullOrBlank()) {
                val id = savedMsgId
                messageSearchQueries.update { it + (id to suggestedWebSearchQuery) }
            }
        } else {
            savedMsgId = appendLocalBubble(
                role = MessageRole.SARA,
                text = finalText,
                agentId = agentId,
                runMode = runMode,
                suggestedWebSearchQuery = suggestedWebSearchQuery,
                isError = isError,
            )
        }

        _uiState.update { state ->
            val updatedLiveTask = if (preserveSkydiveTaskState) {
                state.liveTaskState
            } else {
                val finishedSteps = state.liveTaskState.steps.map { step ->
                    step.copy(
                        status = if (isError && step.index == 2) StepStatus.FAILED else StepStatus.COMPLETED,
                    )
                }
                state.liveTaskState.copy(
                    currentApp = agent.title,
                    currentAction = if (isError) "Action reported error" else "Completed",
                    steps = finishedSteps,
                    verificationResult = if (isError) "Verification failed" else "Action completed",
                    errorDetails = if (isError) finalText else null,
                    isRunning = false,
                    isPaused = false,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            state.copy(
                activeAgent = agent,
                effectiveRunMode = runMode,
                liveResponseText = finalText,
                streamingMessageText = "",
                lastCommandError = isError,
                pendingMemoryApprovalDraft = memoryApprovalDraft,
                assistantState = AssistantState.STANDBY,
                commandHistory = (listOf(historyItem) + state.commandHistory).take(20),
                liveTaskState = updatedLiveTask,
            )
        }

        if (!isError && _uiState.value.speakResponsesAloud && !_uiState.value.isEmergencyStopped) {
            speakText(finalText, savedMsgId)
        }
    }

    private fun appendLocalBubble(
        role: MessageRole,
        text: String,
        agentId: AgentId,
        runMode: EffectiveRunMode,
        attachmentUri: String? = null,
        screenshotUri: String? = null,
        suggestedWebSearchQuery: String? = null,
        isError: Boolean = false,
    ): Long {
        val id = System.nanoTime()
        val msg = UiChatMessage(
            id = id,
            role = role,
            text = text,
            agentId = agentId,
            runMode = runMode,
            attachmentUri = attachmentUri,
            screenshotUri = screenshotUri,
            suggestedWebSearchQuery = suggestedWebSearchQuery,
            isError = isError,
        )
        _uiState.update { it.copy(messages = it.messages + msg) }
        return id
    }

    private fun speakText(text: String, messageId: Long? = null) {
        val latest = _uiState.value
        if (speechEngine != null) {
            speechEngine.speak(
                text = text,
                languageMode = latest.languageMode,
                voiceGender = latest.voiceGender,
                speed = latest.speechSpeed,
                pitch = latest.speechPitch,
                messageId = messageId,
            )
        } else {
            voiceController?.speak(
                text = text,
                languageMode = latest.languageMode,
                voiceGender = latest.voiceGender,
                speed = latest.speechSpeed,
                pitch = latest.speechPitch,
            )
        }
    }

    fun toggleSpeakMessage(message: UiChatMessage) {
        val currentlySpeakingThis = _uiState.value.speakingMessageId == message.id && _uiState.value.voiceStatus.isSpeaking
        if (currentlySpeakingThis) {
            speechEngine?.stop()
            voiceController?.stopSpeaking()
        } else {
            speakText(message.text, message.id)
        }
    }

    // Screenshot / MediaProjection Integration (Module 5)
    fun createScreenCaptureConsentIntent(): Intent? = screenCaptureManager?.createScreenCaptureConsentIntent()

    fun triggerManualScreenshotCapture() {
        screenCaptureManager?.requestUserConsentForScreenshot("Manual Screenshot Capture")
    }

    fun handleMediaProjectionResult(resultCode: Int, data: Intent?) {
        val scm = screenCaptureManager ?: return
        viewModelScope.launch {
            val outcome = scm.handleConsentResultAndCapture(resultCode, data)
            val convId = activeConvIdFlow.value
            val convRepo = conversationRepository
            when (outcome) {
                is CaptureOutcome.Success -> {
                    val msgText = "Screenshot saved in Pictures/SARA/${outcome.screenshot.displayName} (${outcome.screenshot.width}x${outcome.screenshot.height})."
                    if (convRepo != null && convId != null) {
                        convRepo.appendMessage(
                            conversationId = convId,
                            role = MessageRole.SARA,
                            text = msgText,
                            agentId = AgentId.VISION,
                            runMode = EffectiveRunMode.OFFLINE,
                            screenshotUri = outcome.screenshot.uri.toString(),
                        )
                    } else {
                        appendLocalBubble(
                            role = MessageRole.SARA,
                            text = msgText,
                            agentId = AgentId.VISION,
                            runMode = EffectiveRunMode.OFFLINE,
                            screenshotUri = outcome.screenshot.uri.toString(),
                        )
                    }
                    _uiState.update { it.copy(liveResponseText = msgText, lastCommandError = false) }
                    if (_uiState.value.speakResponsesAloud) {
                        speakText("Screenshot save ho gaya hai.")
                    }
                }

                is CaptureOutcome.Failure -> {
                    val failMsg = "Screenshot capture nahi ho paya: ${outcome.reason}"
                    if (convRepo != null && convId != null) {
                        convRepo.appendMessage(
                            conversationId = convId,
                            role = MessageRole.SARA,
                            text = failMsg,
                            agentId = AgentId.VISION,
                            runMode = EffectiveRunMode.OFFLINE,
                            isError = true,
                        )
                    }
                    _uiState.update { it.copy(liveResponseText = failMsg, lastCommandError = true) }
                }
            }
        }
    }

    fun resetScreenshotWorkflowState() {
        screenCaptureManager?.resetWorkflowState()
    }

    fun analyzeScreenshotWithAi(
        uriString: String,
        prompt: String = "Is screenshot ko detail mein padhkar main details aur next actions batao.",
    ) {
        if (uriString.isBlank()) return
        _uiState.update { it.copy(selectedAttachmentUri = uriString) }
        executeCommand(prompt)
    }

    fun deleteScreenshot(item: CapturedScreenshot) {
        viewModelScope.launch {
            screenshotRepository?.deleteScreenshot(item)
        }
    }

    // Personal Memory Vault (Module 7)
    fun onMemorySearchChange(query: String) {
        memoryQueryFlow.value = query
        _uiState.update { it.copy(memorySearchQuery = query) }
    }

    fun saveApprovedMemory(category: MemoryCategory, title: String, content: String) {
        viewModelScope.launch {
            memoryRepository?.saveApprovedMemory(
                category = category,
                title = title,
                content = content,
                userApproved = true,
            )
            _uiState.update {
                it.copy(
                    pendingMemoryApprovalDraft = null,
                    liveResponseText = "Memory saved: ${title.ifBlank { category.label }}.",
                    lastCommandError = false,
                )
            }
        }
    }

    fun dismissPendingMemoryApproval() {
        _uiState.update { it.copy(pendingMemoryApprovalDraft = null) }
    }

    fun updateMemory(memory: MemoryEntity, title: String, content: String, category: MemoryCategory) {
        viewModelScope.launch {
            memoryRepository?.updateMemory(memory, title, content, category)
        }
    }

    fun deleteMemory(memory: MemoryEntity) {
        viewModelScope.launch {
            memoryRepository?.deleteMemory(memory)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            memoryRepository?.clearAllMemories()
        }
    }

    fun exportMemoriesAndShare(context: Context) {
        val repo = memoryRepository ?: return
        viewModelScope.launch {
            runCatching {
                val json = repo.exportMemoriesAsJson()
                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val file = File(exportDir, "sara_memories_export.json")
                file.writeText(json)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Export SARA Memories").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                SaraErrorLogger.error("MemoryExport", "Failed to export memories", it)
            }
        }
    }

    // Conversations (Module 4/6)
    fun startNewConversation() {
        viewModelScope.launch {
            val repo = conversationRepository
            if (repo != null) {
                val id = repo.createNewConversation("New Conversation")
                activeConvIdFlow.value = id
                _uiState.update {
                    it.copy(
                        activeConversationId = id,
                        liveResponseText = "",
                        streamingMessageText = "",
                        activeCommand = "",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(messages = emptyList(), liveResponseText = "", activeCommand = "")
                }
            }
        }
    }

    fun selectConversation(conversationId: Long) {
        activeConvIdFlow.value = conversationId
        _uiState.update { it.copy(activeConversationId = conversationId, liveResponseText = "") }
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            val repo = conversationRepository ?: return@launch
            repo.deleteConversation(conversationId)
            if (activeConvIdFlow.value == conversationId) {
                val nextId = repo.getOrCreateActiveConversation()
                activeConvIdFlow.value = nextId
                _uiState.update { it.copy(activeConversationId = nextId) }
            }
        }
    }

    // Background Voice Service Controls (Module 1)
    fun startBackgroundVoiceService(
        hasMicPermission: Boolean,
        requestMicPermission: () -> Unit,
    ) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        val mgr = serviceManager ?: return
        when (val result = mgr.startVoiceServiceFromForeground()) {
            is ServiceActionResult.Success -> {
                _uiState.update {
                    it.copy(
                        liveResponseText = "Background Voice Service active. Persistent notification dikh rahi hai.",
                        lastCommandError = false,
                    )
                }
            }
            is ServiceActionResult.Blocked -> {
                _uiState.update {
                    it.copy(liveResponseText = result.reason, lastCommandError = true)
                }
            }
        }
    }

    fun pauseBackgroundVoiceService() {
        serviceManager?.pauseListening()
    }

    fun resumeBackgroundVoiceService(
        hasMicPermission: Boolean,
        requestMicPermission: () -> Unit,
    ) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        serviceManager?.resumeListening()
    }

    fun stopBackgroundVoiceService() {
        serviceManager?.stopVoiceService()
    }

    // Diagnostics & Self-Healing (Module 9)
    fun runSaraHealthCheck() {
        val diag = diagnostics ?: return
        viewModelScope.launch {
            val report = diag.runHealthCheck()
            _uiState.update { it.copy(diagnosticsReport = report) }
        }
    }

    fun runSelfHealingAndRepair() {
        val healer = selfHealingEngine
        if (healer == null) {
            runSaraHealthCheck()
            return
        }
        viewModelScope.launch {
            val state = _uiState.value
            val report = healer.runAutoHealAndDiagnose(
                effectiveRunMode = state.effectiveRunMode,
                languageMode = state.languageMode,
            )
            _uiState.update {
                it.copy(
                    diagnosticsReport = report.healthReport,
                    selfHealingReport = report,
                    liveResponseText = report.formattedSummary(),
                    lastCommandError = report.healthReport.failCount > 0,
                )
            }
        }
    }

    fun clearErrorLogs() {
        SaraErrorLogger.clear()
    }

    // Settings & Preferences
    fun cycleOperatingMode() {
        val next = when (_uiState.value.operatingMode) {
            OperatingMode.AUTO -> OperatingMode.OFFLINE
            OperatingMode.OFFLINE -> OperatingMode.ONLINE
            OperatingMode.ONLINE -> OperatingMode.AUTO
        }
        setOperatingMode(next)
    }

    fun setOperatingMode(mode: OperatingMode) {
        networkMonitor.refreshNow()
        val net = networkMonitor.networkStatus.value
        _uiState.update {
            it.copy(
                operatingMode = mode,
                networkStatus = net,
                effectiveRunMode = resolveEffectiveMode(mode, net),
            )
        }
        viewModelScope.launch { preferencesStore?.updateOperatingMode(mode) }
    }

    fun setLanguageMode(mode: LanguageMode) {
        _uiState.update { it.copy(languageMode = mode) }
        viewModelScope.launch { preferencesStore?.updateLanguage(mode) }
    }

    fun setVoiceGender(gender: VoiceGender) {
        _uiState.update { it.copy(voiceGender = gender) }
        viewModelScope.launch { preferencesStore?.updateVoiceGender(gender) }
    }

    fun setSpeechSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.6f, 1.6f)
        _uiState.update { it.copy(speechSpeed = clamped) }
        viewModelScope.launch { preferencesStore?.updateSpeechSpeed(clamped) }
    }

    fun setSpeechPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.7f, 1.4f)
        _uiState.update { it.copy(speechPitch = clamped) }
        viewModelScope.launch { preferencesStore?.updateSpeechPitch(clamped) }
    }

    fun setSpeakResponsesAloud(enabled: Boolean) {
        if (!enabled) {
            speechEngine?.stop()
            voiceController?.stopSpeaking()
        }
        _uiState.update { it.copy(speakResponsesAloud = enabled) }
        viewModelScope.launch { preferencesStore?.updateSpeakAloud(enabled) }
    }

    fun setMicPrivacyEnabled(enabled: Boolean) {
        if (!enabled) {
            recognitionEngine?.cancelAndRelease()
        }
        _uiState.update { it.copy(micPrivacyEnabled = enabled) }
        viewModelScope.launch { preferencesStore?.updateMicPrivacyEnabled(enabled) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        _uiState.update { it.copy(wakeWordEnabled = enabled) }
        viewModelScope.launch { preferencesStore?.updateWakeWordEnabled(enabled) }
    }

    fun setNotifyOnBoot(enabled: Boolean) {
        _uiState.update { it.copy(notifyOnBoot = enabled) }
        viewModelScope.launch { preferencesStore?.updateNotifyOnBoot(enabled) }
    }

    fun setUseMemoryInContext(enabled: Boolean) {
        _uiState.update { it.copy(useMemoryInContext = enabled) }
        viewModelScope.launch { preferencesStore?.updateUseMemoryInContext(enabled) }
    }

    fun saveLocalAiConfig(endpoint: String, model: String, enabled: Boolean) {
        val cleanEndpoint = endpoint.trim().ifBlank { "http://127.0.0.1:8080" }
        val cleanModel = model.trim().ifBlank { "llama-3.2-3b-instruct" }
        _uiState.update {
            it.copy(
                localAiEndpoint = cleanEndpoint,
                localAiModel = cleanModel,
                localAiEnabled = enabled,
            )
        }
        viewModelScope.launch {
            preferencesStore?.updateLocalAiConfig(cleanEndpoint, cleanModel, enabled)
        }
    }

    fun testLocalAiServer() {
        val provider = localAiServerProvider ?: return
        val endpoint = _uiState.value.localAiEndpoint
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingLocalAi = true) }
            val health = provider.checkHealth(endpoint)
            _uiState.update {
                it.copy(
                    isTestingLocalAi = false,
                    localAiHealth = health,
                    liveResponseText = health.detail,
                    lastCommandError = !health.reachable,
                )
            }
        }
    }

    fun setBackgroundServerConfig(enabled: Boolean, port: Int = _uiState.value.backgroundServerPort) {
        val safePort = port.coerceIn(1024, 65535)
        _uiState.update {
            it.copy(
                backgroundServerEnabled = enabled,
                backgroundServerPort = safePort,
            )
        }
        viewModelScope.launch {
            preferencesStore?.updateBackgroundServerConfig(enabled, safePort)
            if (enabled) {
                backgroundHttpServer?.start(preferredPort = safePort)
            } else {
                backgroundHttpServer?.stop()
            }
        }
    }

    fun toggleBackgroundHttpServerNow() {
        val running = backgroundHttpServer?.state?.value?.isRunning == true
        setBackgroundServerConfig(enabled = !running, port = _uiState.value.backgroundServerPort)
    }

    // Gemini Live Overlay, Continuous Hands-Free, Voice Profile & Google Search
    fun openGeminiLive(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        if (_uiState.value.isEmergencyStopped) {
            resumeFromEmergencyStop()
        }
        _uiState.update { it.copy(isGeminiLiveOpen = true) }
        val state = _uiState.value
        if (state.micPrivacyEnabled && !state.voiceStatus.isListening && !state.voiceStatus.isSpeaking && activeCommandJob?.isActive != true) {
            if (hasMicPermission) {
                startVoiceRecognitionInternal()
            } else {
                requestMicPermission()
            }
        }
    }

    fun closeGeminiLive() {
        recognitionEngine?.stopListening()
        voiceController?.stopListening()
        _uiState.update { it.copy(isGeminiLiveOpen = false) }
    }

    fun setContinuousHandsFree(enabled: Boolean) {
        _uiState.update { it.copy(continuousHandsFreeMode = enabled) }
        viewModelScope.launch { preferencesStore?.updateContinuousHandsFree(enabled) }
    }

    fun saveVoiceProfile(phrase: String) {
        val trimmed = phrase.trim()
        if (trimmed.isBlank()) return
        _uiState.update {
            it.copy(
                voiceProfileEnrolled = true,
                enrolledVoicePhrase = trimmed,
                isVaultUnlocked = true,
                liveResponseText = "Voice Passphrase saved for in-app SARA verification.",
                lastCommandError = false,
            )
        }
        viewModelScope.launch {
            preferencesStore?.saveVoiceProfile(enrolled = true, phrase = trimmed)
        }
    }

    fun verifyVoicePassphrase(spokenText: String): Boolean {
        val enrolled = _uiState.value.enrolledVoicePhrase
        return VoiceProfileManager.matchesEnrolledPassphrase(spokenText, enrolled)
    }

    fun verifyAndUnlockVault(phraseInput: String): Boolean {
        val state = _uiState.value
        if (!state.voiceProfileEnrolled || state.enrolledVoicePhrase.isBlank()) {
            _uiState.update { it.copy(isVaultUnlocked = true) }
            return true
        }
        val matched = VoiceProfileManager.matchesEnrolledPassphrase(phraseInput, state.enrolledVoicePhrase)
        if (matched) {
            _uiState.update {
                it.copy(
                    isVaultUnlocked = true,
                    liveResponseText = "Voice Passphrase verified! Protected SARA Memory Vault unlocked.",
                    lastCommandError = false,
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    liveResponseText = "Voice Passphrase match nahi hua. Sahi passphrase bolein ya type karein.",
                    lastCommandError = true,
                )
            }
        }
        return matched
    }

    fun lockVault() {
        _uiState.update { it.copy(isVaultUnlocked = false) }
    }

    private fun handleVoiceVaultCommandIfMatched(
        command: String,
        currentState: MainUiState,
        runMode: EffectiveRunMode,
    ): Boolean {
        val lower = command.trim().lowercase(java.util.Locale.ROOT)
        val isExplicitLock = lower == "vault lock" || lower == "lock vault" || lower == "sara lock"
        val isExplicitUnlock = (lower.contains("vault") && lower.contains("unlock")) ||
            lower.contains("voice verify") || lower == "unlock sara" || lower == "sara unlock"
        val matchesPhrase = currentState.voiceProfileEnrolled &&
            currentState.enrolledVoicePhrase.isNotBlank() &&
            VoiceProfileManager.matchesEnrolledPassphrase(command, currentState.enrolledVoicePhrase)

        if (!isExplicitLock && !isExplicitUnlock && !matchesPhrase) {
            return false
        }

        val replyText: String
        val isError: Boolean
        if (isExplicitLock) {
            lockVault()
            replyText = "SARA Protected Memory Vault lock kar diya gaya hai."
            isError = false
        } else if (!currentState.voiceProfileEnrolled || currentState.enrolledVoicePhrase.isBlank()) {
            replyText = "Koi Voice Passphrase enrolled nahi hai. Settings -> Privacy & Security mein passphrase set karein."
            isError = true
        } else if (matchesPhrase) {
            verifyAndUnlockVault(command)
            replyText = "Voice Passphrase verified! Protected SARA Memory Vault unlock ho gaya. (Android 15 OS lock screen ke liye phone PIN/biometric hi use hota hai.)"
            isError = false
        } else {
            val cleanedAttempt = command
                .replace(Regex("(?i)\\b(vault|unlock|voice|verify|sara|karo|kro|please|se)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleanedAttempt.isNotBlank() && verifyAndUnlockVault(cleanedAttempt)) {
                replyText = "Voice Passphrase verified! Protected SARA Memory Vault unlock ho gaya."
                isError = false
            } else {
                replyText = "In-app Vault unlock karne ke liye apna enrolled Voice Passphrase bolein ya type karein."
                isError = true
            }
        }

        activeCommandJob = viewModelScope.launch {
            val convRepo = conversationRepository
            val convId = activeConvIdFlow.value ?: convRepo?.getOrCreateActiveConversation()?.also {
                activeConvIdFlow.value = it
                _uiState.update { s -> s.copy(activeConversationId = it) }
            }
            if (convRepo != null && convId != null) {
                convRepo.appendMessage(
                    conversationId = convId,
                    role = MessageRole.USER,
                    text = command,
                    agentId = AgentId.SECURITY,
                    runMode = runMode,
                )
            } else {
                appendLocalBubble(
                    role = MessageRole.USER,
                    text = command,
                    agentId = AgentId.SECURITY,
                    runMode = runMode,
                )
            }
            onCommandCompleted(
                commandText = command,
                agentId = AgentId.SECURITY,
                runMode = runMode,
                finalText = replyText,
                isError = isError,
                convId = convId,
                memoryApprovalDraft = null,
            )
        }
        return true
    }

    fun openGoogleSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val executor = deviceActionExecutor ?: appContext?.let { AndroidDeviceActionExecutor(it) } ?: return
        val result = executor.openWebSearch(trimmed)
        _uiState.update {
            it.copy(
                liveResponseText = result.message,
                lastCommandError = result.isError,
            )
        }
    }

    fun pauseLiveTask() {
        skydiveAutomationEngine?.pause()
        _uiState.update { state ->
            if (!state.liveTaskState.isRunning) return@update state
            val pausedSteps = state.liveTaskState.steps.map { step ->
                if (step.status == StepStatus.RUNNING) step.copy(status = StepStatus.PAUSED) else step
            }
            state.copy(
                liveTaskState = state.liveTaskState.copy(
                    isPaused = true,
                    currentAction = "Paused by user",
                    steps = pausedSteps,
                ),
            )
        }
    }

    fun resumeLiveTask() {
        skydiveAutomationEngine?.resume()
        _uiState.update { state ->
            if (!state.liveTaskState.isPaused) return@update state
            val resumedSteps = state.liveTaskState.steps.map { step ->
                if (step.status == StepStatus.PAUSED) step.copy(status = StepStatus.RUNNING) else step
            }
            state.copy(
                liveTaskState = state.liveTaskState.copy(
                    isPaused = false,
                    currentAction = "Resumed",
                    steps = resumedSteps,
                ),
            )
        }
    }

    fun approvePendingTaskStep() {
        skydiveAutomationEngine?.approvePendingStep()
    }

    fun rejectPendingTaskStep() {
        skydiveAutomationEngine?.rejectPendingStep()
    }

    fun setOverlayEnabled(enabled: Boolean) {
        overlayController?.setOverlayEnabled(enabled)
        if (overlayController == null) {
            _uiState.update { it.copy(overlayState = it.overlayState.copy(isOverlayEnabled = enabled)) }
        }
    }

    fun setShowNumberedMarkers(show: Boolean) {
        overlayController?.setShowNumberedMarkers(show)
        if (overlayController == null) {
            _uiState.update { it.copy(overlayState = it.overlayState.copy(showNumberedMarkers = show)) }
        }
        if (show) {
            com.example.services.SaraAccessibilityService.instance?.refreshActiveWindowSnapshot()
        }
    }

    fun setPersistentVoicePill(enabled: Boolean) {
        overlayController?.setShowPersistentVoicePill(enabled)
        if (overlayController == null) {
            _uiState.update { it.copy(overlayState = it.overlayState.copy(showPersistentVoicePill = enabled)) }
        }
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

    fun clearTaskHistory() {
        viewModelScope.launch {
            executionHistory?.clear()
        }
        _uiState.update { it.copy(commandHistory = emptyList()) }
    }

    fun setConfirmBeforeMessages(enabled: Boolean) {
        _uiState.update { it.copy(confirmBeforeMessages = enabled) }
        viewModelScope.launch { preferencesStore?.updateConfirmBeforeMessages(enabled) }
    }

    fun setConfirmBeforeSocialActions(enabled: Boolean) {
        _uiState.update { it.copy(confirmBeforeSocialActions = enabled) }
        viewModelScope.launch { preferencesStore?.updateConfirmBeforeSocialActions(enabled) }
    }

    fun setConfirmBeforePurchases(enabled: Boolean) {
        _uiState.update { it.copy(confirmBeforePurchases = enabled) }
        viewModelScope.launch { preferencesStore?.updateConfirmBeforePurchases(enabled) }
    }

    fun setAllowCloudScreenUpload(enabled: Boolean) {
        _uiState.update { it.copy(allowCloudScreenUpload = enabled) }
        viewModelScope.launch { preferencesStore?.updateAllowCloudScreenUpload(enabled) }
    }

    fun selectActiveAgent(agentId: AgentId) {
        val agent = _uiState.value.agents.find { it.id == agentId } ?: return
        _uiState.update { it.copy(activeAgent = agent) }
    }

    fun triggerEmergencyStop() {
        skydiveAutomationEngine?.cancel()
        activeCommandJob?.cancel()
        recognitionEngine?.cancelAndRelease()
        speechEngine?.stop()
        voiceController?.stopListening()
        voiceController?.stopSpeaking()
        serviceManager?.stopVoiceService()
        _uiState.update {
            val cancelledSteps = it.liveTaskState.steps.map { step ->
                if (step.status == StepStatus.RUNNING || step.status == StepStatus.PENDING || step.status == StepStatus.PAUSED) {
                    step.copy(status = StepStatus.CANCELLED)
                } else {
                    step
                }
            }
            it.copy(
                isEmergencyStopped = true,
                assistantState = AssistantState.STOPPED,
                streamingMessageText = "",
                liveResponseText = "Emergency Stop active — Voice, speech, background service aur active tasks rok diye gaye hain.",
                liveTaskState = it.liveTaskState.copy(
                    isRunning = false,
                    isPaused = false,
                    isCancelled = true,
                    currentAction = "Stopped by Emergency Stop",
                    steps = cancelledSteps,
                    errorDetails = "Cancelled by user",
                ),
            )
        }
    }

    fun resumeFromEmergencyStop() {
        _uiState.update {
            it.copy(
                isEmergencyStopped = false,
                assistantState = AssistantState.STANDBY,
            )
        }
    }

    fun refreshTelemetry() {
        networkMonitor.refreshNow()
        val net = networkMonitor.networkStatus.value
        _uiState.update {
            it.copy(
                telemetry = telemetryProvider.readBatteryTelemetry(),
                networkStatus = net,
                effectiveRunMode = resolveEffectiveMode(it.operatingMode, net),
                deviceCapabilities = appContext?.let { ctx ->
                    runCatching { AndroidDeviceCapabilityDetector.detect(ctx) }.getOrNull()
                } ?: it.deviceCapabilities,
            )
        }
    }

    fun getAgentById(agentId: AgentId): AgentSpec? {
        return _uiState.value.agents.find { it.id == agentId }
    }

    override fun onCleared() {
        super.onCleared()
        activeCommandJob?.cancel()
        // Only unregister/release if running without shared app-level container
        if (appContext == null) {
            networkMonitor.unregister()
            voiceController?.release()
        }
    }

    companion object {
        fun resolveEffectiveMode(mode: OperatingMode, network: NetworkStatus): EffectiveRunMode {
            return when (mode) {
                OperatingMode.AUTO -> if (network.isOnline) EffectiveRunMode.ONLINE else EffectiveRunMode.OFFLINE
                OperatingMode.ONLINE -> if (network.isOnline) EffectiveRunMode.ONLINE else EffectiveRunMode.OFFLINE
                OperatingMode.OFFLINE -> EffectiveRunMode.OFFLINE
            }
        }

        fun provideFactory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = SaraRuntimeContainer.getInstance(context)
                    return MainViewModel(
                        telemetryProvider = container.telemetryProvider,
                        networkMonitor = container.networkMonitor,
                        commandEngine = SaraCommandEngine(
                            deviceExecutor = container.deviceActionExecutor,
                            onlineAiProvider = FirebaseOnlineAiProvider(),
                            localAiProvider = container.localAiServerProvider,
                            localEndpointProvider = {
                                container.preferencesStore.getSnapshot().localAiEndpoint
                            },
                            localModelProvider = {
                                container.preferencesStore.getSnapshot().localAiModel
                            },
                        ),
                        intentRouter = container.intentRouter,
                        recognitionEngine = container.recognitionEngine,
                        speechEngine = container.speechEngine,
                        audioSessionManager = container.audioSessionManager,
                        wakeWordEngine = container.wakeWordEngine,
                        conversationRepository = container.conversationRepository,
                        memoryRepository = container.memoryRepository,
                        preferencesStore = container.preferencesStore,
                        screenCaptureManager = container.screenCaptureManager,
                        screenshotRepository = container.screenshotRepository,
                        serviceManager = container.serviceManager,
                        serviceHealthMonitor = container.serviceHealthMonitor,
                        diagnostics = container.diagnostics,
                        deviceActionExecutor = container.deviceActionExecutor,
                        executionHistory = container.executionHistory,
                        appContext = container.appContext,
                        skydiveAutomationEngine = container.skydiveAutomationEngine,
                        overlayController = container.overlayController,
                        selfHealingEngine = container.selfHealingEngine,
                        localAiServerProvider = container.localAiServerProvider,
                        backgroundHttpServer = container.backgroundHttpServer,
                    ) as T
                }
            }
    }
}
