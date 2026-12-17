package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.device.AndroidDeviceTelemetryProvider
import com.example.core.device.NetworkMonitor
import com.example.core.device.NetworkStatus
import com.example.core.engine.ActionPermissionChecker
import com.example.core.engine.ExecutionHistory
import com.example.core.voice.AudioPipelineState
import com.example.core.voice.MicSessionOwner
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.VoiceRecognitionEngine
import com.example.data.local.SaraDatabase
import com.example.data.local.SaraPreferencesStore
import com.example.diagnostics.CheckStatus
import com.example.diagnostics.SaraDiagnostics
import com.example.diagnostics.SaraPerformanceMonitor
import com.example.services.SaraBootReceiver
import com.example.services.SaraForegroundService
import com.example.services.SaraNotificationManager
import com.example.services.SaraServiceHealthMonitor
import com.example.services.SaraServiceManager
import com.example.services.ServiceActionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SaraServiceAndDiagnosticsTest {

    private class FakeNetMonitor : NetworkMonitor {
        override val networkStatus: StateFlow<NetworkStatus> =
            MutableStateFlow(NetworkStatus(true, "Wi-Fi"))
        override fun refreshNow() = Unit
        override fun unregister() = Unit
    }

    @Test
    fun `audio session manager enforces single microphone owner at a time`() = runTest {
        val manager = SaraAudioSessionManager()
        assertTrue(manager.acquireMicOwner(MicSessionOwner.WAKE_WORD))
        assertFalse(manager.acquireMicOwner(MicSessionOwner.SPEECH_RECOGNIZER))

        manager.releaseMicOwner(MicSessionOwner.WAKE_WORD)
        assertTrue(manager.acquireMicOwner(MicSessionOwner.SPEECH_RECOGNIZER))

        manager.forceReset()
        assertEquals(MicSessionOwner.NONE, manager.activeMicOwner.value)
        assertEquals(AudioPipelineState.IDLE, manager.pipelineState.value)
    }

    @Test
    fun `service manager blocks start when mic permission missing and boot receiver posts safe notification`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val asm = SaraAudioSessionManager()
        val prefs = SaraPreferencesStore(context)
        val rec = VoiceRecognitionEngine(context, asm)
        val permChecker = ActionPermissionChecker(context, prefs, rec)
        val health = SaraServiceHealthMonitor()
        val serviceMgr = SaraServiceManager(context, permChecker, health)

        // Robolectric default has RECORD_AUDIO denied
        val result = serviceMgr.startVoiceServiceFromForeground()
        assertTrue(result is ServiceActionResult.Blocked)
        assertTrue((result as ServiceActionResult.Blocked).needsMicPermission)

        // Notification actions match SaraForegroundService constants
        val notif = SaraNotificationManager.buildVoiceServiceNotification(
            context = context,
            isPaused = false,
            statusDetail = "Active",
        )
        assertEquals("SARA Listening Active (Microphone On)", notif.extras.getString("android.title"))
        assertEquals(2, notif.actions.size)
        assertEquals("com.example.services.ACTION_STOP_SERVICE", SaraForegroundService.ACTION_STOP_SERVICE)

        // Boot receiver shows safe prompt notification instead of illegal background mic capture
        SaraBootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        Thread.sleep(250)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = shadowOf(nm).allNotifications
        assertTrue(posted.any { it.extras.getString("android.title") == "SARA Ready After Reboot" })
    }

    @Test
    fun `diagnostics generates structured PASS FAIL NOT_AVAILABLE health check report`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SaraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val asm = SaraAudioSessionManager()
        val prefs = SaraPreferencesStore(context)
        val rec = VoiceRecognitionEngine(context, asm)
        val diag = SaraDiagnostics(
            context = context,
            serviceHealthMonitor = SaraServiceHealthMonitor(),
            audioSessionManager = asm,
            recognitionEngine = rec,
            permissionChecker = ActionPermissionChecker(context, prefs, rec),
            performanceMonitor = SaraPerformanceMonitor(),
            networkMonitor = FakeNetMonitor(),
            telemetryProvider = AndroidDeviceTelemetryProvider(context),
            executionHistory = ExecutionHistory(db.executionHistoryDao()),
            database = db,
        )

        val report = diag.runHealthCheck()
        assertTrue(report.items.size >= 8)
        assertTrue(report.items.any { it.status == CheckStatus.PASS })
        assertTrue(report.formattedSummary().contains("SARA Health Check"))
        db.close()
    }

    @Test
    fun `device action executor handles app minimize command via android home launcher intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = com.example.core.device.AndroidDeviceActionExecutor(context)
        val result = executor.executeLocalIntent(
            rawCommand = "Camera minimum kro",
            telemetry = com.example.core.model.SystemTelemetry(90, false, "Nominal • 90%"),
            networkStatus = NetworkStatus(true, "Wi-Fi"),
        )
        assertTrue(result.handled)
        assertFalse(result.isError)
        assertTrue(result.message.contains("minimize", ignoreCase = true))
    }
}
