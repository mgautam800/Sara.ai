package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.capture.SaraMediaProjectionManager
import com.example.capture.ScreenshotRepository
import com.example.capture.ScreenshotWorkflowState
import com.example.core.ai.ContextManager
import com.example.core.ai.ConversationalAiStreamer
import com.example.core.ai.OnlineAiProvider
import com.example.core.automation.SaraOverlayController
import com.example.core.automation.SecurityApprovalPreferences
import com.example.core.automation.SkydiveActionPlanner
import com.example.core.automation.SkydiveAutomationEngine
import com.example.core.automation.StepStatus
import com.example.core.device.AndroidDeviceActionExecutor
import com.example.core.device.AndroidDeviceTelemetryProvider
import com.example.core.device.NetworkMonitor
import com.example.core.device.NetworkStatus
import com.example.core.engine.ActionPermissionChecker
import com.example.core.engine.ActionRegistry
import com.example.core.engine.CommandClassifier
import com.example.core.engine.ExecutionHistory
import com.example.core.engine.IntentRouter
import com.example.core.engine.RoutedResponseEvent
import com.example.core.engine.TaskExecutor
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.SystemTelemetry
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.VoiceRecognitionEngine
import com.example.data.local.SaraDatabase
import com.example.data.local.SaraPreferencesStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MemoryRepository
import com.example.diagnostics.SaraDiagnostics
import com.example.diagnostics.SaraPerformanceMonitor
import com.example.diagnostics.SaraSelfHealingEngine
import com.example.services.SaraServiceHealthMonitor
import android.app.Application
import android.net.Uri
import com.example.capture.CapturedScreenshot
import com.example.core.model.AgentSpec
import com.example.core.model.SaraPhaseRegistry
import com.example.data.local.MemoryCategory
import com.example.data.local.MemoryEntity
import com.example.data.local.MessageRole
import com.example.ui.SaraApp
import com.example.ui.components.ChatMessageBubble
import com.example.ui.components.UiChatMessage
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ScreenshotViewer
import com.example.ui.state.MainViewModel
import com.example.ui.theme.SaraUltimateTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeatureVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: SaraDatabase
    private lateinit var memoryRepo: MemoryRepository
    private lateinit var convRepo: ConversationRepository
    private lateinit var prefsStore: SaraPreferencesStore
    private lateinit var executionHistory: ExecutionHistory
    private lateinit var deviceExecutor: AndroidDeviceActionExecutor
    private lateinit var screenCaptureManager: com.example.capture.ScreenCaptureManager

    private class FakeNetworkMonitor(initialOnline: Boolean = true) : NetworkMonitor {
        val status = MutableStateFlow(NetworkStatus(initialOnline, if (initialOnline) "Wi-Fi" else "Offline"))
        override val networkStatus: StateFlow<NetworkStatus> = status
        override fun refreshNow() = Unit
        override fun unregister() = Unit
    }

    private class FakeAiStreamer : ConversationalAiStreamer {
        override fun streamConversationTurn(
            userPrompt: String,
            conversationId: Long?,
            languageMode: LanguageMode,
            attachmentUri: String?,
            excludeMessageId: Long?,
        ): Flow<String> = flowOf("Gemini AI response for: $userPrompt")
    }

    private class FakeOnlineProvider : OnlineAiProvider {
        override fun streamResponse(userCommand: String, languageMode: LanguageMode): Flow<String> =
            flowOf("AI diagnostic summary ready")
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SaraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        memoryRepo = MemoryRepository(db.memoryDao())
        convRepo = ConversationRepository(db.conversationDao())
        prefsStore = SaraPreferencesStore(context)
        executionHistory = ExecutionHistory(db.executionHistoryDao())
        deviceExecutor = AndroidDeviceActionExecutor(context)
        val shotRepo = ScreenshotRepository(context)
        screenCaptureManager = com.example.capture.ScreenCaptureManager(
            SaraMediaProjectionManager(context, shotRepo),
            shotRepo,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun buildRouter(netMonitor: FakeNetworkMonitor): IntentRouter {
        val asm = SaraAudioSessionManager()
        val rec = VoiceRecognitionEngine(context, asm)
        val permChecker = ActionPermissionChecker(context, prefsStore, rec)
        val diag = SaraDiagnostics(
            context = context,
            serviceHealthMonitor = SaraServiceHealthMonitor(),
            audioSessionManager = asm,
            recognitionEngine = rec,
            permissionChecker = permChecker,
            performanceMonitor = SaraPerformanceMonitor(),
            networkMonitor = netMonitor,
            telemetryProvider = AndroidDeviceTelemetryProvider(context),
            executionHistory = executionHistory,
            database = db,
        )
        val selfHeal = SaraSelfHealingEngine(
            context = context,
            diagnostics = diag,
            audioSessionManager = asm,
            recognitionEngine = rec,
            overlayController = SaraOverlayController(),
            networkMonitor = netMonitor,
            conversationRepository = convRepo,
            executionHistory = executionHistory,
            onlineAiProvider = FakeOnlineProvider(),
        )
        return IntentRouter(
            classifier = CommandClassifier(screenCaptureManager),
            taskExecutor = TaskExecutor(ActionRegistry(deviceExecutor, memoryRepo), executionHistory),
            screenCaptureManager = screenCaptureManager,
            aiStreamer = FakeAiStreamer(),
            executionHistory = executionHistory,
            diagnostics = diag,
            selfHealingEngine = selfHeal,
        )
    }

    @Test
    fun `verify router executes screenshot note memory coding research self heal and offline fallback`() = runTest {
        val netMonitor = FakeNetworkMonitor(initialOnline = true)
        val router = buildRouter(netMonitor)
        val telemetry = SystemTelemetry(85, false, "Nominal • 85%")
        val convId = convRepo.createNewConversation("Test")

        // 1. Screenshot workflow transitions to AwaitingConsent
        val shotEvents = router.routeAndExecute(
            "SARA screenshot lo",
            convId,
            EffectiveRunMode.ONLINE,
            LanguageMode.HINGLISH,
            telemetry,
            netMonitor.status.value,
        ).toList()
        val shotDone = shotEvents.last() as RoutedResponseEvent.Completed
        assertTrue(shotDone.requiresScreenshotConsent)
        assertTrue(screenCaptureManager.workflowState.value is ScreenshotWorkflowState.AwaitingConsent)

        // 2. Memory Save asks approval, then Memory Query retrieves saved record
        val memSave = router.routeAndExecute(
            "Note likho kal 10 baje meeting hai",
            convId,
            EffectiveRunMode.OFFLINE,
            LanguageMode.HINGLISH,
            telemetry,
            NetworkStatus(false, "Offline"),
        ).toList().last() as RoutedResponseEvent.Completed
        assertNotNull(memSave.memoryApprovalDraft)

        memoryRepo.saveApprovedMemory(
            category = com.example.data.local.MemoryCategory.NOTE,
            title = "Meeting",
            content = "kal 10 baje meeting hai",
            userApproved = true,
        )
        val memQuery = router.routeAndExecute(
            "Mere notes dikhao",
            convId,
            EffectiveRunMode.OFFLINE,
            LanguageMode.HINGLISH,
            telemetry,
            NetworkStatus(false, "Offline"),
        ).toList().last() as RoutedResponseEvent.Completed
        assertTrue(memQuery.finalText.contains("kal 10 baje meeting hai"))

        // 3. Coding, Google Research, Form Fill route to Online Gemini AI
        val codingDone = router.routeAndExecute(
            "Kotlin me factorial function likho",
            convId,
            EffectiveRunMode.ONLINE,
            LanguageMode.HINGLISH,
            telemetry,
            netMonitor.status.value,
        ).toList().last() as RoutedResponseEvent.Completed
        assertEquals(AgentId.DEVELOPER, codingDone.agentId)
        assertTrue(codingDone.finalText.contains("Gemini AI response"))

        val researchDone = router.routeAndExecute(
            "Google par Sundar Pichai ke baare me batao",
            convId,
            EffectiveRunMode.ONLINE,
            LanguageMode.HINGLISH,
            telemetry,
            netMonitor.status.value,
        ).toList().last() as RoutedResponseEvent.Completed
        assertEquals(AgentId.WEB_RESEARCH, researchDone.agentId)
        assertNotNull(researchDone.suggestedWebSearchQuery)

        // 4. Offline honest fallback for AI tasks
        val offlineAi = router.routeAndExecute(
            "Form fill resume draft banao",
            convId,
            EffectiveRunMode.OFFLINE,
            LanguageMode.HINGLISH,
            telemetry,
            NetworkStatus(false, "Offline"),
        ).toList().last() as RoutedResponseEvent.Completed
        assertTrue(offlineAi.finalText.contains("Offline mode active"))

        // 5. Self-Heal command executes end-to-end
        val healDone = router.routeAndExecute(
            "SARA apne error sudharo",
            convId,
            EffectiveRunMode.ONLINE,
            LanguageMode.HINGLISH,
            telemetry,
            netMonitor.status.value,
        ).toList().last() as RoutedResponseEvent.Completed
        assertTrue(healDone.finalText.contains("SARA Self-Healing Engine"))
    }

    @Test
    fun `verify device control intents settings play store dialer alarm volume and unlock explanation`() {
        val telemetry = SystemTelemetry(72, true, "Charging • 72%")
        val net = NetworkStatus(true, "Wi-Fi")

        val battery = deviceExecutor.executeLocalIntent("Battery kitni hai?", telemetry, net)
        assertTrue(battery.handled && battery.message.contains("72%"))

        val wifiSettings = deviceExecutor.executeLocalIntent("Wi-Fi settings kholo", telemetry, net)
        assertTrue(wifiSettings.handled && wifiSettings.message.contains("Wi-Fi Settings"))

        val playDownload = deviceExecutor.executeLocalIntent("WhatsApp apk download karo", telemetry, net)
        assertTrue(playDownload.handled && playDownload.message.contains("Play Store"))

        val dialer = deviceExecutor.executeLocalIntent("call 9876543210", telemetry, net)
        assertTrue(dialer.handled && dialer.message.contains("Dialer"))

        val alarm = deviceExecutor.executeLocalIntent("alarm set karo 7 30", telemetry, net)
        assertTrue(alarm.handled && alarm.message.contains("07:30"))

        val volume = deviceExecutor.executeLocalIntent("volume kam karo", telemetry, net)
        assertTrue(volume.handled && volume.message.contains("volume"))

        val unlock = deviceExecutor.executeLocalIntent("mera mobile unlock karo", telemetry, net)
        assertTrue(unlock.handled && unlock.message.contains("Android 15"))

        val launchedHome = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity
        assertNotNull(launchedHome)
    }

    @Test
    fun `verify skydive engine executes app minimize and enforces sensitive approval checkpoint`() = runTest {
        val engine = SkydiveAutomationEngine(
            appContext = context,
            planner = SkydiveActionPlanner(),
            executionHistory = executionHistory,
            onlineAiProvider = FakeOnlineProvider(),
            overlayController = SaraOverlayController(),
        )

        // 1. Minimize any app executes end-to-end via Home fallback without Accessibility
        val minPlan = engine.tryPlan("YouTube minimize karo", SecurityApprovalPreferences())!!
        val minOutcome = engine.executePlan(minPlan, EffectiveRunMode.ONLINE, LanguageMode.HINGLISH, false)
        assertFalse(minOutcome.isError)
        assertTrue(minOutcome.message.contains("minimize", ignoreCase = true))

        // 2. Sensitive gate pauses at WAITING_APPROVAL and respects rejection
        val msgPlan = engine.tryPlan(
            "WhatsApp message bhejo hello",
            SecurityApprovalPreferences(confirmBeforeMessages = true),
        )!!
        val deferred = async {
            engine.executePlan(msgPlan, EffectiveRunMode.ONLINE, LanguageMode.HINGLISH, false)
        }
        var waited = 0
        while (engine.pendingApprovalPrompt.value == null && waited < 2000) {
            delay(40)
            waited += 40
        }
        assertNotNull(engine.pendingApprovalPrompt.value)
        assertTrue(engine.taskState.value.steps.any { it.status == StepStatus.WAITING_APPROVAL })

        engine.rejectPendingStep()
        val rejectedOutcome = deferred.await()
        assertTrue(rejectedOutcome.isError)
        assertTrue(rejectedOutcome.message.contains("cancel", ignoreCase = true))
    }

    @Test
    fun `verify memory screen add search and diagnostics self heal ui work cleanly`() {
        val asm = SaraAudioSessionManager()
        val rec = VoiceRecognitionEngine(context, asm)
        val netMonitor = FakeNetworkMonitor(initialOnline = true)
        val permChecker = ActionPermissionChecker(context, prefsStore, rec)
        val diag = SaraDiagnostics(
            context = context,
            serviceHealthMonitor = SaraServiceHealthMonitor(),
            audioSessionManager = asm,
            recognitionEngine = rec,
            permissionChecker = permChecker,
            performanceMonitor = SaraPerformanceMonitor(),
            networkMonitor = netMonitor,
            telemetryProvider = AndroidDeviceTelemetryProvider(context),
            executionHistory = executionHistory,
            database = db,
        )
        val overlay = SaraOverlayController()
        val selfHeal = SaraSelfHealingEngine(
            context = context,
            diagnostics = diag,
            audioSessionManager = asm,
            recognitionEngine = rec,
            overlayController = overlay,
            networkMonitor = netMonitor,
            conversationRepository = convRepo,
            executionHistory = executionHistory,
            onlineAiProvider = FakeOnlineProvider(),
        )

        val viewModel = MainViewModel(
            telemetryProvider = AndroidDeviceTelemetryProvider(context),
            networkMonitor = netMonitor,
            memoryRepository = memoryRepo,
            conversationRepository = convRepo,
            preferencesStore = prefsStore,
            diagnostics = diag,
            selfHealingEngine = selfHeal,
            overlayController = overlay,
            executionHistory = executionHistory,
            appContext = context,
        )

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(uiState = uiState, viewModel = viewModel)
            }
        }

        // Open App Settings via 3-dot menu and cycle AUTO -> OFFLINE -> ONLINE -> AUTO
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("App Settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_mode_offline").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(OperatingMode.OFFLINE, viewModel.uiState.value.operatingMode)
        composeTestRule.onNodeWithTag("settings_mode_online").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(OperatingMode.ONLINE, viewModel.uiState.value.operatingMode)
        composeTestRule.onNodeWithTag("settings_mode_auto").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(OperatingMode.AUTO, viewModel.uiState.value.operatingMode)

        // Navigate to Diagnostics -> Self-Heal UI from Settings
        composeTestRule.onNodeWithTag("settings_diagnostics_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("self_heal_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 8_000L) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            viewModel.uiState.value.selfHealingReport != null
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("self_healing_report_card").performScrollTo().assertIsDisplayed()

        // Return Home and open Memory Vault via 3-dot menu: Add & Search with SaraOutlinedTextField
        composeTestRule.onNodeWithTag("diagnostics_back").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Personal Memory Vault").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("add_memory_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("memory_dialog_title").performTextInput("Repair Shop")
        composeTestRule.onNodeWithTag("memory_dialog_content").performTextInput("Nothing Phone 1 OLED stock ready")
        composeTestRule.onNodeWithTag("memory_dialog_save").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            viewModel.uiState.value.memories.any { it.title == "Repair Shop" }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Nothing Phone 1 OLED stock ready").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("memory_search_field").performScrollTo().performTextInput("OLED")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Repair Shop").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `verify skydive youtube search fallback launches deep link when accessibility is disabled`() = runTest {
        val engine = SkydiveAutomationEngine(
            appContext = context,
            planner = SkydiveActionPlanner(),
            executionHistory = executionHistory,
            onlineAiProvider = FakeOnlineProvider(),
            overlayController = SaraOverlayController(),
        )
        val plan = engine.tryPlan(
            "Sara YouTube kholo aur Kyunki Tum Hi Ho song play karo",
            SecurityApprovalPreferences(),
        )!!
        val outcome = engine.executePlan(plan, EffectiveRunMode.ONLINE, LanguageMode.HINGLISH, false)

        // When Accessibility Service is off, step 1 still succeeds via direct ACTION_VIEW search link
        assertFalse(outcome.isError)
        assertTrue(outcome.message.contains("Accessibility", ignoreCase = true))
        val launched = shadowOf(context as Application).nextStartedActivity
        assertNotNull(launched)
        assertEquals(Intent.ACTION_VIEW, launched.action)
        assertTrue(launched.dataString.orEmpty().contains("youtube.com/results"))
    }

    @Test
    fun `verify screenshot ask sara button and voice passphrase commands work cleanly`() {
        var analyzedShot: CapturedScreenshot? = null

        val sampleShot = CapturedScreenshot(
            uri = Uri.parse("content://media/external/images/media/42"),
            displayName = "SARA_Shot_42.png",
            timestampMs = 1_700_000_000_000L,
            width = 1080,
            height = 2400,
        )

        composeTestRule.setContent {
            SaraUltimateTheme {
                androidx.compose.foundation.layout.Column {
                    ScreenshotViewer(
                        screenshots = listOf(sampleShot),
                        onCaptureNew = {},
                        onDelete = {},
                        onBack = {},
                        onAnalyzeWithSara = { analyzedShot = it },
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("analyze_screenshot_btn").performClick()
        assertEquals(sampleShot, analyzedShot)

        runTest {
            // Verify Voice Passphrase command handling in MainViewModel
            val viewModel = MainViewModel(
                telemetryProvider = AndroidDeviceTelemetryProvider(context),
                networkMonitor = FakeNetworkMonitor(true),
                memoryRepository = memoryRepo,
                conversationRepository = convRepo,
                preferencesStore = prefsStore,
                executionHistory = executionHistory,
                appContext = context,
            )
            viewModel.saveVoiceProfile("khul ja sim sim")
            viewModel.lockVault()
            assertFalse(viewModel.uiState.value.isVaultUnlocked)

            // Speaking enrolled voice passphrase unlocks in-app vault cleanly
            viewModel.executeCommand("khul ja sim sim")
            composeTestRule.waitUntil(timeoutMillis = 5_000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                viewModel.uiState.value.isVaultUnlocked
            }
            assertTrue(viewModel.uiState.value.isVaultUnlocked)

            // Speaking "vault lock" re-locks vault
            viewModel.executeCommand("vault lock")
            composeTestRule.waitUntil(timeoutMillis = 5_000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                !viewModel.uiState.value.isVaultUnlocked
            }
            assertFalse(viewModel.uiState.value.isVaultUnlocked)
        }
    }

    @Test
    fun `verify memory vault voice passphrase guard and bubble chips interact cleanly`() {
        var unlocked = false
        var exportTriggered = false
        var accessibilityTapped = false
        var analyzedBubbleUri: String? = null

        val sampleMemory = MemoryEntity(
            id = 1L,
            category = MemoryCategory.PERSONAL_FACT.name,
            title = "Secret Key",
            content = "Server port 8080",
            isUserApproved = true,
        )
        val visionAgent = SaraPhaseRegistry.agents.first { it.id == AgentId.VISION }

        composeTestRule.setContent {
            SaraUltimateTheme {
                androidx.compose.foundation.layout.Column {
                    ChatMessageBubble(
                        message = UiChatMessage(
                            id = 7L,
                            role = MessageRole.SARA,
                            text = "Accessibility Service disabled hai — enable karein.",
                            agentId = AgentId.VISION,
                            runMode = EffectiveRunMode.ONLINE,
                            screenshotUri = "content://media/external/images/media/7",
                        ),
                        agentSpec = visionAgent,
                        isLatestSaraResponse = true,
                        isSpeakingThisMessage = false,
                        onToggleSpeakMessage = {},
                        onOpenScreenshotViewer = {},
                        onSaveSnippetToMemory = {},
                        onAnalyzeScreenshot = { analyzedBubbleUri = it },
                        onOpenAccessibilitySettings = { accessibilityTapped = true },
                    )
                    MemoryScreen(
                        memories = listOf(sampleMemory),
                        searchQuery = "",
                        onSearchQueryChange = {},
                        onSaveNewMemory = { _, _, _ -> },
                        onUpdateMemory = { _, _, _, _ -> },
                        onDeleteMemory = {},
                        onClearAllMemories = {},
                        onExportMemories = { exportTriggered = true },
                        voiceProfileEnrolled = true,
                        isVaultUnlocked = unlocked,
                        onVerifyVaultPassphrase = { phrase ->
                            val ok = phrase == "sara open vault"
                            if (ok) unlocked = true
                            ok
                        },
                        onLockVault = { unlocked = false },
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("bubble_analyze_screenshot_chip").performClick()
        assertEquals("content://media/external/images/media/7", analyzedBubbleUri)
        composeTestRule.onNodeWithTag("enable_accessibility_chip").performClick()
        assertTrue(accessibilityTapped)

        // Trying to export while locked opens Voice Passphrase prompt instead of exporting immediately
        composeTestRule.onNodeWithTag("export_memory_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertFalse(exportTriggered)
        composeTestRule.onNodeWithTag("vault_passphrase_verify_input").performTextInput("sara open vault")
        composeTestRule.onNodeWithTag("vault_passphrase_verify_btn").performClick()
        composeTestRule.waitForIdle()
        assertTrue(unlocked)
        assertTrue(exportTriggered)
    }
}
