package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.automation.SaraOverlayController
import com.example.core.device.AndroidDeviceTelemetryProvider
import com.example.core.device.NetworkMonitor
import com.example.core.device.NetworkStatus
import com.example.core.engine.ActionPermissionChecker
import com.example.core.engine.CommandClassifier
import com.example.core.engine.CommandIntentType
import com.example.core.engine.ExecutionHistory
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.voice.AudioPipelineState
import com.example.core.voice.MicSessionOwner
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.VoiceRecognitionEngine
import com.example.data.local.SaraDatabase
import com.example.data.local.SaraPreferencesStore
import com.example.data.repository.ConversationRepository
import com.example.diagnostics.CheckStatus
import com.example.diagnostics.DiagnosticItem
import com.example.diagnostics.HealthCheckReport
import com.example.diagnostics.SaraDiagnostics
import com.example.diagnostics.SaraErrorLogger
import com.example.diagnostics.SaraPerformanceMonitor
import com.example.diagnostics.SaraSelfHealingEngine
import com.example.diagnostics.SelfHealActionItem
import com.example.diagnostics.SelfHealingReport
import com.example.services.SaraServiceHealthMonitor
import com.example.services.ServiceHealthSnapshot
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.LiveControlScreen
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraUltimateTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SelfHealingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeNetworkMonitor(online: Boolean = true) : NetworkMonitor {
        override val networkStatus: StateFlow<NetworkStatus> =
            MutableStateFlow(NetworkStatus(online, if (online) "Wi-Fi" else "Offline"))
        override fun refreshNow() = Unit
        override fun unregister() = Unit
    }

    @Test
    fun `classifier routes hinglish and english self heal commands to SELF_HEAL`() {
        val classifier = CommandClassifier(screenCaptureManager = null)

        val prompts = listOf(
            "SARA apne error sudharo",
            "Run self heal repair",
            "apna error fix karo",
            "khud ko repair karo",
        )
        prompts.forEach { prompt ->
            val classified = classifier.classify(prompt)
            assertEquals("Expected SELF_HEAL for '$prompt'", CommandIntentType.SELF_HEAL, classified.intentType)
            assertEquals(AgentId.SECURITY, classified.suggestedAgent)
        }
    }

    @Test
    fun `audio session manager recovers stale mic lock and transitions stuck listening to idle`() {
        val asm = SaraAudioSessionManager()
        assertTrue(asm.tryAcquireMicOwnerSync(MicSessionOwner.WAKE_WORD))
        asm.transitionTo(AudioPipelineState.LISTENING)

        // Fresh lock cannot be stolen immediately
        assertFalse(asm.tryAcquireMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER, forceReclaimStaleMs = 60_000L))

        // Reclaim stale lock when threshold has elapsed
        assertTrue(asm.tryAcquireMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER, forceReclaimStaleMs = -1L))
        assertEquals(MicSessionOwner.SPEECH_RECOGNIZER, asm.activeMicOwner.value)

        // Release resets LISTENING back to IDLE automatically
        asm.releaseMicOwnerSync(MicSessionOwner.SPEECH_RECOGNIZER)
        assertEquals(MicSessionOwner.NONE, asm.activeMicOwner.value)
        assertEquals(AudioPipelineState.IDLE, asm.pipelineState.value)
    }

    @Test
    fun `self healing engine auto repairs stuck audio pipeline and orphaned overlay`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SaraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val asm = SaraAudioSessionManager()
        val prefs = SaraPreferencesStore(context)
        val rec = VoiceRecognitionEngine(context, asm)
        val overlay = SaraOverlayController()
        val netMonitor = FakeNetworkMonitor(online = false)
        val execHistory = ExecutionHistory(db.executionHistoryDao())
        val convRepo = ConversationRepository(db.conversationDao())

        // Inject stuck runtime state + orphaned overlay banner + error log
        assertTrue(asm.acquireMicOwner(MicSessionOwner.SPEECH_RECOGNIZER))
        asm.transitionTo(AudioPipelineState.ERROR, "Simulated hung mic")
        overlay.showGuidance("Orphaned task banner", isTaskActive = true)
        SaraErrorLogger.error("TestFault", "Simulated backend fault")

        val diag = SaraDiagnostics(
            context = context,
            serviceHealthMonitor = SaraServiceHealthMonitor(),
            audioSessionManager = asm,
            recognitionEngine = rec,
            permissionChecker = ActionPermissionChecker(context, prefs, rec),
            performanceMonitor = SaraPerformanceMonitor(),
            networkMonitor = netMonitor,
            telemetryProvider = AndroidDeviceTelemetryProvider(context),
            executionHistory = execHistory,
            database = db,
        )
        val healer = SaraSelfHealingEngine(
            context = context,
            diagnostics = diag,
            audioSessionManager = asm,
            recognitionEngine = rec,
            overlayController = overlay,
            networkMonitor = netMonitor,
            conversationRepository = convRepo,
            executionHistory = execHistory,
            onlineAiProvider = null,
        )

        val report = healer.runAutoHealAndDiagnose(
            effectiveRunMode = EffectiveRunMode.OFFLINE,
            languageMode = LanguageMode.HINGLISH,
        )

        assertEquals(MicSessionOwner.NONE, asm.activeMicOwner.value)
        assertEquals(AudioPipelineState.IDLE, asm.pipelineState.value)
        assertFalse(overlay.state.value.isTaskActive)
        assertTrue(report.autoFixedCount >= 2)
        assertTrue(report.actions.any { it.component == "Voice & Mic Pipeline" && it.resolved })
        assertTrue(report.actions.any { it.component == "SARA Overlay HUD" && it.resolved })
        assertTrue(report.formattedSummary().contains("SARA Self-Healing Engine"))

        SaraErrorLogger.clear()
        db.close()
    }

    @Test
    fun `diagnostics screen exposes self heal button and report card`() {
        var diagHealClicked = false
        val sampleReport = SelfHealingReport(
            timestampMs = System.currentTimeMillis(),
            actions = listOf(
                SelfHealActionItem(
                    component = "Voice & Mic Pipeline",
                    issueFound = "Stuck audio state",
                    fixApplied = "Reset to IDLE",
                    resolved = true,
                ),
            ),
            healthReport = HealthCheckReport(
                generatedAtMs = System.currentTimeMillis(),
                items = listOf(DiagnosticItem("Core", CheckStatus.PASS, "Nominal")),
                passCount = 1,
                failCount = 0,
                notAvailableCount = 0,
            ),
            aiRootCauseDiagnosis = "All subsystems repaired and healthy.",
            recentErrorCount = 0,
            autoFixedCount = 1,
        )

        composeTestRule.setContent {
            SaraUltimateTheme {
                DiagnosticsScreen(
                    report = sampleReport.healthReport,
                    serviceHealth = ServiceHealthSnapshot(),
                    logs = emptyList(),
                    onRunHealthCheck = {},
                    onOpenBatteryOptimization = {},
                    onOpenScreenshotTools = {},
                    onClearLogs = {},
                    onBack = {},
                    selfHealingReport = sampleReport,
                    isSelfHealing = false,
                    onRunSelfHeal = { diagHealClicked = true },
                )
            }
        }
        composeTestRule.onNodeWithTag("self_heal_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("self_healing_report_card").assertIsDisplayed()
        assertTrue(diagHealClicked)
    }

    @Test
    fun `live control screen exposes auto heal quick button`() {
        var liveHealClicked = false
        composeTestRule.setContent {
            SaraUltimateTheme {
                LiveControlScreen(
                    uiState = MainUiState(neuralStatusLabel = "Self-Healed (2 OK)"),
                    onCommandInputChange = {},
                    onSubmitCommand = {},
                    onPauseTask = {},
                    onResumeTask = {},
                    onStopTask = {},
                    onOpenPermissions = {},
                    onOpenScreenshotSetup = {},
                    onOpenTaskHistory = {},
                    onOpenVoiceOverlay = {},
                    onRunSelfHeal = { liveHealClicked = true },
                )
            }
        }
        composeTestRule.onNodeWithTag("live_self_heal_btn").assertIsDisplayed().performClick()
        assertTrue(liveHealClicked)
    }
}
