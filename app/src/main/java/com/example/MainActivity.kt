package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.ai.configureAppCheck
import com.example.services.SaraAccessibilityService
import com.example.ui.SaraApp
import com.example.ui.state.MainViewModel
import com.example.ui.theme.SaraUltimateTheme

class MainActivity : ComponentActivity() {

    private var overlayVoiceTriggerCount by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)
        consumeOverlayVoiceExtra(intent)

        enableEdgeToEdge()
        setContent {
            SaraUltimateTheme {
                val mainViewModel: MainViewModel = viewModel(
                    factory = MainViewModel.provideFactory(applicationContext),
                )
                val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
                SaraApp(
                    uiState = uiState,
                    viewModel = mainViewModel,
                    startWithSplash = true,
                    overlayVoiceTriggerCount = overlayVoiceTriggerCount,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeOverlayVoiceExtra(intent)
    }

    private fun consumeOverlayVoiceExtra(intent: Intent?) {
        if (intent?.getBooleanExtra(SaraAccessibilityService.EXTRA_START_VOICE_FROM_OVERLAY, false) == true) {
            intent.removeExtra(SaraAccessibilityService.EXTRA_START_VOICE_FROM_OVERLAY)
            overlayVoiceTriggerCount++
        }
    }
}
