package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.OnlineAiProvider
import com.example.core.device.DeviceActionExecutor
import com.example.core.device.DeviceTelemetryProvider
import com.example.core.device.LocalExecutionResult
import com.example.core.device.NetworkMonitor
import com.example.core.device.NetworkStatus
import com.example.core.engine.SaraCommandEngine
import com.example.core.model.LanguageMode
import com.example.core.model.SystemTelemetry
import com.example.core.model.VoiceGender
import com.example.core.voice.VoiceController
import com.example.core.voice.VoiceStatus
import com.example.ui.SaraApp
import com.example.ui.state.MainViewModel
import com.example.ui.theme.SaraUltimateTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeTelemetryProvider : DeviceTelemetryProvider {
        override fun readBatteryTelemetry(): SystemTelemetry = SystemTelemetry(
            batteryPercent = 87,
            isCharging = false,
            batteryHealthLabel = "Nominal • 87%",
        )
    }

    private class FakeNetworkMonitor(initialOnline: Boolean = true) : NetworkMonitor {
        override val networkStatus: StateFlow<NetworkStatus> = MutableStateFlow(
            NetworkStatus(initialOnline, if (initialOnline) "Wi-Fi" else "Offline"),
        )
        override fun refreshNow() = Unit
        override fun unregister() = Unit
    }

    private class FakeVoiceController : VoiceController {
        override val voiceStatus = MutableStateFlow(VoiceStatus())
        override fun startListening(
            languageMode: LanguageMode,
            onFinalResult: (String) -> Unit,
            onError: (String) -> Unit,
        ) = Unit
        override fun stopListening() = Unit
        override fun speak(
            text: String,
            languageMode: LanguageMode,
            voiceGender: VoiceGender,
            speed: Float,
            pitch: Float,
        ) = Unit
        override fun stopSpeaking() = Unit
        override fun release() = Unit
    }

    private class FakeDeviceExecutor : DeviceActionExecutor {
        override fun executeLocalIntent(
            rawCommand: String,
            telemetry: SystemTelemetry,
            networkStatus: NetworkStatus,
        ): LocalExecutionResult {
            return if (rawCommand.contains("battery", ignoreCase = true)) {
                LocalExecutionResult(true, "Device battery status: ${telemetry.batteryHealthLabel}.")
            } else {
                LocalExecutionResult(false, "")
            }
        }
    }

    private class FakeOnlineAiProvider : OnlineAiProvider {
        override fun streamResponse(userCommand: String, languageMode: LanguageMode): Flow<String> {
            return flowOf("AI ready reply for: $userCommand")
        }
    }

    private fun createViewModel(isOnline: Boolean = true): MainViewModel {
        return MainViewModel(
            telemetryProvider = FakeTelemetryProvider(),
            networkMonitor = FakeNetworkMonitor(isOnline),
            voiceController = FakeVoiceController(),
            commandEngine = SaraCommandEngine(FakeDeviceExecutor(), FakeOnlineAiProvider()),
        )
    }

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SARA Ultimate", appName)
    }

    @Test
    fun `simple home screen shows auto mode sara start and runs typed command`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AUTO • ONLINE AI").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sara_start_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_cmd_cmd_note_memory").assertDoesNotExist()

        composeTestRule.onNodeWithTag("command_input_field").performScrollTo().performTextInput("Battery kitni hai?")
        composeTestRule.onNodeWithTag("command_send_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("live_response_text").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_response_text")
            .assertTextEquals("Device battery status: Nominal • 87%.")
    }

    @Test
    fun `navigate across core agents and settings tabs`() {
        val viewModel = createViewModel(isOnline = false)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AUTO • OFFLINE LOCAL").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_agents").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("9 Specialized Agents").assertIsDisplayed()

        composeTestRule.onNodeWithTag("agent_card_phone_control").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Phone Control Agent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_detail_back").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SARA Settings").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_memory").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Personal Memory Vault").assertIsDisplayed()
    }

    @Test
    fun `settings navigates to battery optimization and screenshot setup screens`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_battery_guide_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Nothing Phone & Android 15 Battery Guide").assertIsDisplayed()
        composeTestRule.onNodeWithTag("battery_opt_back").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_screenshot_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Screen Capture & MediaProjection").assertIsDisplayed()
    }

    @Test
    fun `gemini live overlay opens toggles continuous loop and closes`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("gemini_live_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("SARA Live • ONLINE AI").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_continuous_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, viewModel.uiState.value.continuousHandsFreeMode)

        composeTestRule.onNodeWithTag("live_close_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, viewModel.uiState.value.isGeminiLiveOpen)
    }

    @Test
    fun `settings voice passphrase card enrolls and persists passphrase state`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("voice_passphrase_input")
            .performScrollTo()
            .performTextInput("Hey SARA unlock vault")
        composeTestRule.onNodeWithTag("save_voice_passphrase_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(true, viewModel.uiState.value.voiceProfileEnrolled)
        assertEquals("Hey SARA unlock vault", viewModel.uiState.value.enrolledVoicePhrase)
    }

    @Test
    fun `skydive splash screen navigates to home and live control runs task panel`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                    startWithSplash = true,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SARA ULTIMATE").assertIsDisplayed()
        composeTestRule.onNodeWithTag("splash_continue_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("nav_live").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Live Computer Control").assertIsDisplayed()

        composeTestRule.onNodeWithTag("live_control_command_input")
            .performScrollTo()
            .performTextInput("Battery kitni hai?")
        composeTestRule.onNodeWithTag("live_control_execute_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(false, viewModel.uiState.value.liveTaskState.isRunning)
        assertEquals("Action completed", viewModel.uiState.value.liveTaskState.verificationResult)

        composeTestRule.onNodeWithTag("live_overlay_markers_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, viewModel.uiState.value.overlayState.showNumberedMarkers)

        composeTestRule.onNodeWithTag("live_open_history_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Task History & Audit Log").assertIsDisplayed()
        composeTestRule.onNodeWithTag("task_history_back").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `skydive settings navigate to ai provider permissions and privacy security screens`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_ai_provider_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AI Provider & Voice Engine").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ai_provider_back").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_permissions_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Permissions Dashboard").assertIsDisplayed()
        composeTestRule.onNodeWithTag("permissions_dashboard_back").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_privacy_security_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Privacy & Security Controls").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sec_confirm_messages").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, viewModel.uiState.value.confirmBeforeMessages)
    }

    @Test
    fun `rapid text focus ime send and consecutive input relayout completes without crash`() {
        val viewModel = createViewModel(isOnline = true)

        composeTestRule.setContent {
            SaraUltimateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = viewModel,
                )
            }
        }

        composeTestRule.waitForIdle()
        // Focus & type first command while empty hero is visible, then trigger IME Send
        composeTestRule.onNodeWithTag("command_input_field")
            .performScrollTo()
            .performClick()
            .performTextInput("Battery kitni hai?")
        composeTestRule.onNodeWithTag("command_input_field")
            .performImeAction()
        composeTestRule.waitForIdle()

        assertEquals("", viewModel.uiState.value.commandInput)

        // Immediately focus & type a second command after chat relayout
        composeTestRule.onNodeWithTag("command_input_field")
            .performScrollTo()
            .performClick()
            .performTextInput("Hello SARA")
        composeTestRule.onNodeWithTag("command_send_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals("", viewModel.uiState.value.commandInput)
    }
}
