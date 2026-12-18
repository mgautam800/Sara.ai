package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.core.di.SaraRuntimeContainer
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraCyan
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private class SaraWebNativeBridge(
    private val container: SaraRuntimeContainer,
    private val scope: CoroutineScope,
    private val webViewProvider: () -> WebView?,
) {
    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
    private val stringAdapter = moshi.adapter(String::class.java)

    @JavascriptInterface
    fun isNativeBridgeAvailable(): Boolean = true

    @JavascriptInterface
    fun executeCommandAsync(requestId: String, command: String) {
        scope.launch {
            val outcome = runCatching {
                container.executeBackendCommand(command = command, speakAloud = true)
            }.getOrElse { err ->
                com.example.services.HttpCommandOutcome(
                    reply = "Native bridge error: ${err.localizedMessage ?: "Unknown"}",
                    agent = "SARA",
                    runMode = "HYBRID",
                    isError = true,
                )
            }
            val payloadJson = mapAdapter.toJson(
                mapOf(
                    "reply" to outcome.reply,
                    "agent" to outcome.agent,
                    "runMode" to outcome.runMode,
                    "isError" to outcome.isError,
                ),
            )
            val jsReqId = stringAdapter.toJson(requestId)
            val jsPayload = stringAdapter.toJson(payloadJson)
            webViewProvider()?.post {
                webViewProvider()?.evaluateJavascript(
                    "window.__onSaraNativeResult && window.__onSaraNativeResult($jsReqId, $jsPayload);",
                    null,
                )
            }
        }
    }

    @JavascriptInterface
    fun speak(text: String) {
        scope.launch {
            val prefs = container.preferencesStore.getSnapshot()
            container.speechEngine.speak(
                text = text,
                languageMode = prefs.languageMode,
                voiceGender = prefs.voiceGender,
                speed = prefs.speechSpeed,
                pitch = prefs.speechPitch,
            )
        }
    }

    @JavascriptInterface
    fun startNativeVoice(requestId: String) {
        val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
            container.appContext,
            android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            val payloadJson = mapAdapter.toJson(mapOf("error" to "Microphone permission allow karein, phir mic icon dubaye."))
            val jsReqId = stringAdapter.toJson(requestId)
            val jsPayload = stringAdapter.toJson(payloadJson)
            webViewProvider()?.post {
                webViewProvider()?.evaluateJavascript(
                    "window.__onSaraNativeResult && window.__onSaraNativeResult($jsReqId, $jsPayload);",
                    null,
                )
            }
            return
        }
        scope.launch {
            val prefs = container.preferencesStore.getSnapshot()
            container.recognitionEngine.startListening(
                languageMode = prefs.languageMode,
                onResult = { spoken ->
                    val payloadJson = mapAdapter.toJson(mapOf("transcript" to spoken))
                    val jsReqId = stringAdapter.toJson(requestId)
                    val jsPayload = stringAdapter.toJson(payloadJson)
                    webViewProvider()?.post {
                        webViewProvider()?.evaluateJavascript(
                            "window.__onSaraNativeResult && window.__onSaraNativeResult($jsReqId, $jsPayload);",
                            null,
                        )
                    }
                },
                onError = { err ->
                    val payloadJson = mapAdapter.toJson(mapOf("error" to err))
                    val jsReqId = stringAdapter.toJson(requestId)
                    val jsPayload = stringAdapter.toJson(payloadJson)
                    webViewProvider()?.post {
                        webViewProvider()?.evaluateJavascript(
                            "window.__onSaraNativeResult && window.__onSaraNativeResult($jsReqId, $jsPayload);",
                            null,
                        )
                    }
                },
            )
        }
    }

    @JavascriptInterface
    fun stopAll() {
        container.skydiveAutomationEngine.cancel()
        container.recognitionEngine.cancelAndRelease()
        container.speechEngine.stop()
    }

    @JavascriptInterface
    fun getHealthJson(): String {
        return runBlocking {
            val prefs = container.preferencesStore.getSnapshot()
            val telemetry = container.telemetryProvider.readBatteryTelemetry()
            val net = container.networkMonitor.networkStatus.value
            val serverState = container.backgroundHttpServer.state.value
            mapAdapter.toJson(
                mapOf(
                    "status" to "ok",
                    "port" to serverState.port,
                    "batteryPercent" to telemetry.batteryPercent,
                    "batteryCharging" to telemetry.isCharging,
                    "isOnline" to net.isOnline,
                    "transport" to net.transportLabel,
                    "accessibilityConnected" to com.example.services.SaraAccessibilityService.isConnected.value,
                    "localAiEndpoint" to prefs.localAiEndpoint,
                ),
            )
        }
    }

    @JavascriptInterface
    fun getHistoryJson(): String {
        return runBlocking {
            val convId = container.conversationRepository.getOrCreateActiveConversation()
            val recent = container.conversationRepository.getRecentContextMessages(convId, limit = 20)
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
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebConsoleScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = remember(context) { SaraRuntimeContainer.getInstance(context) }

    val targetUrl = remember(uiState.backgroundServerState.isRunning, uiState.backgroundServerState.baseUrl) {
        if (uiState.backgroundServerState.isRunning) {
            uiState.backgroundServerState.baseUrl
        } else {
            "file:///android_asset/index.html"
        }
    }

    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    val bridge = remember(container) {
        SaraWebNativeBridge(
            container = container,
            scope = scope,
            webViewProvider = { webViewHolder[0] },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewHolder[0]?.let { view ->
                runCatching {
                    view.removeJavascriptInterface("SaraAndroidBridge")
                    view.destroy()
                }
            }
            webViewHolder[0] = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("web_console_back_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                    )
                }
                Column {
                    Text(
                        text = "SARA Hybrid Web Console",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (uiState.backgroundServerState.isRunning) {
                            "APK Native Bridge + ${uiState.backgroundServerState.baseUrl}"
                        } else {
                            "APK Native Bridge + Offline Asset Mode"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = SaraCyan,
                    )
                }
            }

            IconButton(
                onClick = { webViewHolder[0]?.reload() },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("web_console_reload_btn"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Reload SARA Web Console",
                    tint = SaraCyan,
                )
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("web_console_webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    webViewHolder[0] = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    settings.allowFileAccessFromFileURLs = false
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(bridge, "SaraAndroidBridge")
                    loadUrl(targetUrl)
                }
            },
        )
    }
}
