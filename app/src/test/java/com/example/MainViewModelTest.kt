package com.example

import com.example.core.ai.OnlineAiProvider
import com.example.core.device.DeviceActionExecutor
import com.example.core.device.DeviceTelemetryProvider
import com.example.core.device.LocalExecutionResult
import com.example.core.device.NetworkMonitor
import com.example.core.device.NetworkStatus
import com.example.core.engine.SaraCommandEngine
import com.example.core.model.AgentId
import com.example.core.model.AssistantState
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.SaraPhaseRegistry
import com.example.core.model.SystemTelemetry
import com.example.core.model.VoiceGender
import com.example.core.voice.VoiceController
import com.example.core.voice.VoiceStatus
import com.example.ui.state.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeTelemetryProvider : DeviceTelemetryProvider {
        override fun readBatteryTelemetry(): SystemTelemetry = SystemTelemetry(78, true, "Charging • 78%")
    }

    private class FakeNetworkMonitor(initialOnline: Boolean = false) : NetworkMonitor {
        val statusFlow = MutableStateFlow(
            NetworkStatus(initialOnline, if (initialOnline) "Wi-Fi" else "Offline"),
        )
        override val networkStatus: StateFlow<NetworkStatus> = statusFlow
        override fun refreshNow() = Unit
        override fun unregister() = Unit
    }

    private class FakeVoiceController : VoiceController {
        override val voiceStatus = MutableStateFlow(VoiceStatus())
        var spokenText: String? = null
        var stoppedSpeaking = false

        override fun startListening(
            languageMode: LanguageMode,
            onFinalResult: (String) -> Unit,
            onError: (String) -> Unit,
        ) {
            onFinalResult("Battery kitni hai?")
        }

        override fun stopListening() = Unit

        override fun speak(
            text: String,
            languageMode: LanguageMode,
            voiceGender: VoiceGender,
            speed: Float,
            pitch: Float,
        ) {
            spokenText = text
        }

        override fun stopSpeaking() {
            stoppedSpeaking = true
        }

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
            return flowOf("Online AI executed: $userCommand")
        }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `auto mode switches between offline and online automatically with network`() = runTest {
        val netMonitor = FakeNetworkMonitor(initialOnline = false)
        val viewModel = MainViewModel(
            telemetryProvider = FakeTelemetryProvider(),
            networkMonitor = netMonitor,
            voiceController = FakeVoiceController(),
            commandEngine = SaraCommandEngine(FakeDeviceExecutor(), FakeOnlineAiProvider()),
        )
        advanceUntilIdle()

        assertEquals(OperatingMode.AUTO, viewModel.uiState.value.operatingMode)
        assertEquals(EffectiveRunMode.OFFLINE, viewModel.uiState.value.effectiveRunMode)

        netMonitor.statusFlow.value = NetworkStatus(isOnline = true, transportLabel = "Wi-Fi")
        advanceUntilIdle()
        assertEquals(EffectiveRunMode.ONLINE, viewModel.uiState.value.effectiveRunMode)

        netMonitor.statusFlow.value = NetworkStatus(isOnline = false, transportLabel = "Offline")
        advanceUntilIdle()
        assertEquals(EffectiveRunMode.OFFLINE, viewModel.uiState.value.effectiveRunMode)
    }

    @Test
    fun `one click sara start executes recognized command immediately`() = runTest {
        val voice = FakeVoiceController()
        val viewModel = MainViewModel(
            telemetryProvider = FakeTelemetryProvider(),
            networkMonitor = FakeNetworkMonitor(initialOnline = true),
            voiceController = voice,
            commandEngine = SaraCommandEngine(FakeDeviceExecutor(), FakeOnlineAiProvider()),
        )

        viewModel.onSaraStartVoiceAction(hasMicPermission = true, requestMicPermission = {})
        advanceUntilIdle()

        assertEquals("Battery kitni hai?", viewModel.uiState.value.activeCommand)
        assertTrue(viewModel.uiState.value.liveResponseText.contains("78%"))
        assertEquals("Device battery status: Charging • 78%.", voice.spokenText)
    }

    @Test
    fun `online ai executes open command when connected`() = runTest {
        val viewModel = MainViewModel(
            telemetryProvider = FakeTelemetryProvider(),
            networkMonitor = FakeNetworkMonitor(initialOnline = true),
            voiceController = FakeVoiceController(),
            commandEngine = SaraCommandEngine(FakeDeviceExecutor(), FakeOnlineAiProvider()),
        )
        advanceUntilIdle()

        viewModel.executeCommand("Shop ki daily sale kaise badhaye?")
        advanceUntilIdle()

        assertEquals("Online AI executed: Shop ki daily sale kaise badhaye?", viewModel.uiState.value.liveResponseText)
        assertEquals(EffectiveRunMode.ONLINE, viewModel.uiState.value.effectiveRunMode)
    }

    @Test
    fun `emergency stop halts speech and state`() = runTest {
        val voice = FakeVoiceController()
        val viewModel = MainViewModel(
            telemetryProvider = FakeTelemetryProvider(),
            networkMonitor = FakeNetworkMonitor(),
            voiceController = voice,
            commandEngine = SaraCommandEngine(FakeDeviceExecutor(), FakeOnlineAiProvider()),
        )

        viewModel.triggerEmergencyStop()
        assertTrue(viewModel.uiState.value.isEmergencyStopped)
        assertEquals(AssistantState.STOPPED, viewModel.uiState.value.assistantState)
        assertTrue(voice.stoppedSpeaking)

        viewModel.resumeFromEmergencyStop()
        assertFalse(viewModel.uiState.value.isEmergencyStopped)
        assertEquals(AssistantState.STANDBY, viewModel.uiState.value.assistantState)
    }

    @Test
    fun `registry contains all 9 specialized agents`() {
        assertEquals(9, SaraPhaseRegistry.agents.size)
        assertEquals(AgentId.entries.toSet(), SaraPhaseRegistry.agents.map { it.id }.toSet())
    }
}
