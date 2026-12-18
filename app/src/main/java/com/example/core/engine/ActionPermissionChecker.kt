package com.example.core.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.core.voice.VoiceRecognitionEngine
import com.example.data.local.SaraPreferencesStore

data class PermissionStatusReport(
    val hasMicPermission: Boolean,
    val hasNotificationPermission: Boolean,
    val isSpeechRecognizerAvailable: Boolean,
    val isBatteryOptimizationExempt: Boolean,
    val isMicPrivacyEnabled: Boolean,
    val hasCameraPermission: Boolean = false,
)

class ActionPermissionChecker(
    context: Context,
    private val preferencesStore: SaraPreferencesStore,
    private val recognitionEngine: VoiceRecognitionEngine,
) {
    private val appContext = context.applicationContext

    fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isBatteryOptimizationExempt(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    suspend fun inspectAll(): PermissionStatusReport {
        val prefs = preferencesStore.getSnapshot()
        return PermissionStatusReport(
            hasMicPermission = hasMicrophonePermission(),
            hasNotificationPermission = hasNotificationPermission(),
            isSpeechRecognizerAvailable = recognitionEngine.isServiceAvailable(),
            isBatteryOptimizationExempt = isBatteryOptimizationExempt(),
            isMicPrivacyEnabled = prefs.micPrivacyEnabled,
            hasCameraPermission = hasCameraPermission(),
        )
    }
}
