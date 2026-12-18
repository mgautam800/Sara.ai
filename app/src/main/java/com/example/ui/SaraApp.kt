package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.capture.ScreenshotWorkflowState
import com.example.core.model.AgentId
import com.example.services.BackgroundServiceState
import com.example.ui.components.GeminiLiveOverlay
import com.example.ui.navigation.SaraRoutes
import com.example.ui.screens.AgentDashboardScreen
import com.example.ui.screens.AgentDetailScreen
import com.example.ui.screens.AiProviderSettingsScreen
import com.example.ui.screens.AppSettingsScreen
import com.example.ui.screens.BatteryOptimizationScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.LiveControlScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.PermissionsDashboardScreen
import com.example.ui.screens.PrivacySecuritySettingsScreen
import com.example.ui.screens.ScreenshotPermissionScreen
import com.example.ui.screens.ScreenshotViewer
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.TaskHistoryScreen
import com.example.ui.screens.VisionCameraScreen
import com.example.ui.screens.WebConsoleScreen
import com.example.ui.state.MainUiState
import com.example.ui.state.MainViewModel
import com.example.ui.theme.SaraBlack

@Composable
fun SaraApp(
    uiState: MainUiState,
    viewModel: MainViewModel,
    navController: NavHostController = rememberNavController(),
    startWithSplash: Boolean = false,
    overlayVoiceTriggerCount: Int = 0,
) {
    val context = LocalContext.current

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onMicPermissionResult(granted)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCameraPermissionResult(granted)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.startBackgroundVoiceService(
            hasMicPermission = hasMic,
            requestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        )
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.handleMediaProjectionResult(result.resultCode, result.data)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        viewModel.onAttachmentPicked(uri?.toString())
    }

    // Launch system MediaProjection consent automatically whenever workflow enters AwaitingConsent
    LaunchedEffect(uiState.screenshotWorkflowState) {
        if (uiState.screenshotWorkflowState is ScreenshotWorkflowState.AwaitingConsent) {
            val consentIntent = viewModel.createScreenCaptureConsentIntent()
            if (consentIntent != null) {
                mediaProjectionLauncher.launch(consentIntent)
            } else {
                viewModel.resetScreenshotWorkflowState()
            }
        }
    }

    fun startBackgroundServiceSafe() {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.startBackgroundVoiceService(
            hasMicPermission = true,
            requestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        )
    }

    fun hasMicPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    fun hasCameraPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA,
    ) == PackageManager.PERMISSION_GRANTED

    LaunchedEffect(uiState.needsCameraPermissionRequest) {
        if (uiState.needsCameraPermissionRequest) {
            viewModel.consumeCameraPermissionTrigger()
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(uiState.isVisionCameraOpen) {
        if (uiState.isVisionCameraOpen) {
            if (hasCameraPermission()) {
                navController.navigate(SaraRoutes.VISION_CAMERA) {
                    launchSingleTop = true
                }
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    LaunchedEffect(overlayVoiceTriggerCount) {
        if (overlayVoiceTriggerCount > 0) {
            viewModel.openGeminiLive(
                hasMicPermission = hasMicPermission(),
                requestMicPermission = {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.attemptAutoCloudSignIn(context)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = SaraBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = if (startWithSplash) SaraRoutes.SPLASH else SaraRoutes.HOME,
                ) {
                        composable(SaraRoutes.SPLASH) {
                            SplashScreen(
                                onFinished = {
                                    navController.navigate(SaraRoutes.HOME) {
                                        popUpTo(SaraRoutes.SPLASH) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }

                        composable(SaraRoutes.HOME) {
                            HomeDashboardScreen(
                                uiState = uiState,
                                onSaraStartClick = {
                                    val hasMicPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    viewModel.onSaraStartVoiceAction(
                                        hasMicPermission = hasMicPermission,
                                        requestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                    )
                                },
                                onCommandInputChange = viewModel::onCommandInputChange,
                                onSubmitCommand = viewModel::submitTypedCommand,
                                onEmergencyStop = viewModel::triggerEmergencyStop,
                                onResumeCore = viewModel::resumeFromEmergencyStop,
                                onNewChat = viewModel::startNewConversation,
                                onPickPhotoAttachment = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                onClearAttachment = viewModel::clearAttachment,
                                onOpenSettings = {
                                    navController.navigate(SaraRoutes.SETTINGS) { launchSingleTop = true }
                                },
                                onOpenMemory = {
                                    navController.navigate(SaraRoutes.MEMORY) { launchSingleTop = true }
                                },
                                onOpenLiveControl = {
                                    navController.navigate(SaraRoutes.LIVE_CONTROL) { launchSingleTop = true }
                                },
                                onOpenTaskHistory = {
                                    navController.navigate(SaraRoutes.TASK_HISTORY) { launchSingleTop = true }
                                },
                                onOpenAgents = {
                                    navController.navigate(SaraRoutes.AGENTS) { launchSingleTop = true }
                                },
                                onOpenAiProviderSettings = {
                                    navController.navigate(SaraRoutes.AI_PROVIDER_SETTINGS) { launchSingleTop = true }
                                },
                                onOpenPermissions = {
                                    navController.navigate(SaraRoutes.PERMISSIONS_DASHBOARD) { launchSingleTop = true }
                                },
                                onOpenPrivacySecurity = {
                                    navController.navigate(SaraRoutes.PRIVACY_SECURITY_SETTINGS) { launchSingleTop = true }
                                },
                                onOpenDiagnostics = {
                                    navController.navigate(SaraRoutes.DIAGNOSTICS) { launchSingleTop = true }
                                },
                                onOpenBatteryOptimization = {
                                    navController.navigate(SaraRoutes.BATTERY_OPTIMIZATION) { launchSingleTop = true }
                                },
                                onOpenScreenshotViewer = {
                                    navController.navigate(SaraRoutes.SCREENSHOT_VIEWER) { launchSingleTop = true }
                                },
                                onOpenGeminiLive = {
                                    viewModel.openGeminiLive(
                                        hasMicPermission = hasMicPermission(),
                                        requestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                    )
                                },
                                onPauseLiveTask = viewModel::pauseLiveTask,
                                onResumeLiveTask = viewModel::resumeLiveTask,
                                onApproveTaskStep = viewModel::approvePendingTaskStep,
                                onRejectTaskStep = viewModel::rejectPendingTaskStep,
                                onOpenWebConsole = {
                                    navController.navigate(SaraRoutes.WEB_CONSOLE) { launchSingleTop = true }
                                },
                                onSpeakLatestResponse = viewModel::speakLatestResponse,
                                onOpenCameraVision = {
                                    viewModel.openVisionCamera(
                                        hasCameraPermission = hasCameraPermission(),
                                        requestCameraPermission = {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        },
                                    )
                                },
                                onSyncNow = viewModel::syncNowToCloud,
                                onSignInGoogle = { viewModel.signInWithGoogle(context) },
                            )
                        }

                        composable(SaraRoutes.LIVE_CONTROL) {
                            LiveControlScreen(
                                uiState = uiState,
                                onCommandInputChange = viewModel::onCommandInputChange,
                                onSubmitCommand = viewModel::submitTypedCommand,
                                onPauseTask = viewModel::pauseLiveTask,
                                onResumeTask = viewModel::resumeLiveTask,
                                onStopTask = viewModel::triggerEmergencyStop,
                                onOpenPermissions = { navController.navigate(SaraRoutes.PERMISSIONS_DASHBOARD) },
                                onOpenScreenshotSetup = { navController.navigate(SaraRoutes.SCREENSHOT_PERMISSION) },
                                onOpenTaskHistory = { navController.navigate(SaraRoutes.TASK_HISTORY) },
                                onOpenVoiceOverlay = {
                                    viewModel.openGeminiLive(
                                        hasMicPermission = hasMicPermission(),
                                        requestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                    )
                                },
                                onApproveTaskStep = viewModel::approvePendingTaskStep,
                                onRejectTaskStep = viewModel::rejectPendingTaskStep,
                                onToggleOverlayEnabled = viewModel::setOverlayEnabled,
                                onToggleShowMarkers = viewModel::setShowNumberedMarkers,
                                onTogglePersistentVoicePill = viewModel::setPersistentVoicePill,
                                onToggleBackgroundService = {
                                    val isRunning = uiState.serviceHealth.serviceState == BackgroundServiceState.RUNNING_LISTENING
                                    if (isRunning) {
                                        viewModel.stopBackgroundVoiceService()
                                    } else {
                                        startBackgroundServiceSafe()
                                    }
                                },
                                onExecuteQuickCommand = viewModel::executeCommand,
                                onRunSelfHeal = {
                                    viewModel.runSelfHealingAndRepair()
                                    navController.navigate(SaraRoutes.DIAGNOSTICS) {
                                        launchSingleTop = true
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.TASK_HISTORY) {
                            TaskHistoryScreen(
                                persistedHistory = uiState.persistedTaskHistory,
                                onReplayCommand = { cmd ->
                                    viewModel.executeCommand(cmd)
                                    navController.navigate(SaraRoutes.LIVE_CONTROL) {
                                        launchSingleTop = true
                                    }
                                },
                                onClearHistory = viewModel::clearTaskHistory,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.MEMORY) {
                            MemoryScreen(
                                memories = uiState.memories,
                                searchQuery = uiState.memorySearchQuery,
                                onSearchQueryChange = viewModel::onMemorySearchChange,
                                onSaveNewMemory = viewModel::saveApprovedMemory,
                                onUpdateMemory = viewModel::updateMemory,
                                onDeleteMemory = viewModel::deleteMemory,
                                onClearAllMemories = viewModel::clearAllMemories,
                                onExportMemories = { viewModel.exportMemoriesAndShare(context) },
                                voiceProfileEnrolled = uiState.voiceProfileEnrolled,
                                isVaultUnlocked = uiState.isVaultUnlocked,
                                onVerifyVaultPassphrase = viewModel::verifyAndUnlockVault,
                                onLockVault = viewModel::lockVault,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.AGENTS) {
                            AgentDashboardScreen(
                                uiState = uiState,
                                onSelectAgent = { agentId ->
                                    navController.navigate(SaraRoutes.agentDetail(agentId.name))
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = SaraRoutes.AGENT_DETAIL,
                            arguments = listOf(navArgument("agentId") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val rawId = backStackEntry.arguments?.getString("agentId")
                            val agentId = runCatching {
                                AgentId.valueOf(rawId ?: AgentId.PHONE_CONTROL.name)
                            }.getOrDefault(AgentId.PHONE_CONTROL)
                            val agent = viewModel.getAgentById(agentId) ?: uiState.agents.first()

                            AgentDetailScreen(
                                agent = agent,
                                isActiveFocus = uiState.activeAgent.id == agent.id,
                                onSetActiveFocus = { viewModel.selectActiveAgent(agent.id) },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.SETTINGS) {
                            AppSettingsScreen(
                                uiState = uiState,
                                onSelectLanguage = viewModel::setLanguageMode,
                                onSelectMode = viewModel::setOperatingMode,
                                onSelectVoiceGender = viewModel::setVoiceGender,
                                onChangeSpeechSpeed = viewModel::setSpeechSpeed,
                                onChangeSpeechPitch = viewModel::setSpeechPitch,
                                onToggleSpeakAloud = viewModel::setSpeakResponsesAloud,
                                onToggleMicPrivacy = viewModel::setMicPrivacyEnabled,
                                onToggleWakeWord = viewModel::setWakeWordEnabled,
                                onToggleContinuousHandsFree = viewModel::setContinuousHandsFree,
                                onToggleNotifyOnBoot = viewModel::setNotifyOnBoot,
                                onToggleMemoryContext = viewModel::setUseMemoryInContext,
                                onSaveVoiceProfile = viewModel::saveVoiceProfile,
                                onStartService = { startBackgroundServiceSafe() },
                                onPauseService = viewModel::pauseBackgroundVoiceService,
                                onResumeService = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    viewModel.resumeBackgroundVoiceService(
                                        hasMicPermission = hasMic,
                                        requestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                    )
                                },
                                onStopService = viewModel::stopBackgroundVoiceService,
                                onOpenBatteryOptimization = {
                                    navController.navigate(SaraRoutes.BATTERY_OPTIMIZATION)
                                },
                                onOpenScreenshotTools = {
                                    navController.navigate(SaraRoutes.SCREENSHOT_PERMISSION)
                                },
                                onOpenDiagnostics = {
                                    navController.navigate(SaraRoutes.DIAGNOSTICS)
                                },
                                onOpenAiProviderSettings = {
                                    navController.navigate(SaraRoutes.AI_PROVIDER_SETTINGS)
                                },
                                onOpenPermissionsDashboard = {
                                    navController.navigate(SaraRoutes.PERMISSIONS_DASHBOARD)
                                },
                                onOpenPrivacySecurity = {
                                    navController.navigate(SaraRoutes.PRIVACY_SECURITY_SETTINGS)
                                },
                                onOpenTaskHistory = {
                                    navController.navigate(SaraRoutes.TASK_HISTORY)
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.AI_PROVIDER_SETTINGS) {
                            AiProviderSettingsScreen(
                                uiState = uiState,
                                onSelectMode = viewModel::setOperatingMode,
                                onSelectLanguage = viewModel::setLanguageMode,
                                onSelectVoiceGender = viewModel::setVoiceGender,
                                onChangeSpeechSpeed = viewModel::setSpeechSpeed,
                                onChangeSpeechPitch = viewModel::setSpeechPitch,
                                onToggleSpeakAloud = viewModel::setSpeakResponsesAloud,
                                onBack = { navController.popBackStack() },
                                onSaveLocalAiConfig = viewModel::saveLocalAiConfig,
                                onTestLocalAiServer = viewModel::testLocalAiServer,
                                onToggleBackgroundServer = { enabled ->
                                    viewModel.setBackgroundServerConfig(enabled = enabled)
                                },
                                onOpenWebConsole = {
                                    navController.navigate(SaraRoutes.WEB_CONSOLE) { launchSingleTop = true }
                                },
                                onSignInGoogle = { viewModel.signInWithGoogle(context) },
                                onSignOutGoogle = { viewModel.signOutFromCloud(context) },
                                onSyncNowToCloud = viewModel::syncNowToCloud,
                                onRestartBackgroundServer = viewModel::restartBackgroundServer,
                            )
                        }

                        composable(SaraRoutes.WEB_CONSOLE) {
                            WebConsoleScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.VISION_CAMERA) {
                            VisionCameraScreen(
                                uiState = uiState,
                                onBindPreview = viewModel::bindLiveCameraPreview,
                                onSwitchCamera = viewModel::switchVisionCamera,
                                onToggleTorch = viewModel::toggleVisionTorch,
                                onToggleBackgroundCamera = { enabled ->
                                    viewModel.setBackgroundCameraActive(
                                        enabled = enabled,
                                        hasCameraPermission = hasCameraPermission(),
                                        requestCameraPermission = {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        },
                                    )
                                },
                                onAskQuestion = { question ->
                                    viewModel.askCameraQuestion(
                                        question = question,
                                        hasCameraPermission = hasCameraPermission(),
                                        requestCameraPermission = {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        },
                                    )
                                },
                                onVoiceAsk = {
                                    viewModel.onSaraStartVoiceAction(
                                        hasMicPermission = hasMicPermission(),
                                        requestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                    )
                                },
                                onSpeakAnswer = viewModel::speakLatestResponse,
                                onStopAndClose = {
                                    viewModel.closeVisionCamera(stopBackgroundToo = true)
                                    navController.popBackStack()
                                },
                                onBack = {
                                    viewModel.closeVisionCamera(stopBackgroundToo = false)
                                    navController.popBackStack()
                                },
                                onPreviewDisposed = {
                                    viewModel.closeVisionCamera(stopBackgroundToo = false)
                                },
                            )
                        }

                        composable(SaraRoutes.PERMISSIONS_DASHBOARD) {
                            PermissionsDashboardScreen(
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onOpenScreenshotSetup = {
                                    navController.navigate(SaraRoutes.SCREENSHOT_PERMISSION)
                                },
                                onOpenBatteryGuide = {
                                    navController.navigate(SaraRoutes.BATTERY_OPTIMIZATION)
                                },
                                onBack = { navController.popBackStack() },
                                onRequestCameraPermission = {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                            )
                        }

                        composable(SaraRoutes.PRIVACY_SECURITY_SETTINGS) {
                            PrivacySecuritySettingsScreen(
                                uiState = uiState,
                                onToggleMicPrivacy = viewModel::setMicPrivacyEnabled,
                                onToggleConfirmMessages = viewModel::setConfirmBeforeMessages,
                                onToggleConfirmSocial = viewModel::setConfirmBeforeSocialActions,
                                onToggleConfirmPurchases = viewModel::setConfirmBeforePurchases,
                                onToggleCloudScreenUpload = viewModel::setAllowCloudScreenUpload,
                                onSaveVoiceProfile = viewModel::saveVoiceProfile,
                                onEmergencyStop = viewModel::triggerEmergencyStop,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.DIAGNOSTICS) {
                            DiagnosticsScreen(
                                report = uiState.diagnosticsReport,
                                serviceHealth = uiState.serviceHealth,
                                logs = uiState.errorLogs,
                                onRunHealthCheck = viewModel::runSaraHealthCheck,
                                onOpenBatteryOptimization = {
                                    navController.navigate(SaraRoutes.BATTERY_OPTIMIZATION)
                                },
                                onOpenScreenshotTools = {
                                    navController.navigate(SaraRoutes.SCREENSHOT_PERMISSION)
                                },
                                onClearLogs = viewModel::clearErrorLogs,
                                onBack = { navController.popBackStack() },
                                selfHealingReport = uiState.selfHealingReport,
                                isSelfHealing = uiState.isSelfHealing,
                                onRunSelfHeal = viewModel::runSelfHealingAndRepair,
                            )
                        }

                        composable(SaraRoutes.BATTERY_OPTIMIZATION) {
                            BatteryOptimizationScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.SCREENSHOT_PERMISSION) {
                            ScreenshotPermissionScreen(
                                workflowState = uiState.screenshotWorkflowState,
                                savedCount = uiState.screenshots.size,
                                onRequestCapture = viewModel::triggerManualScreenshotCapture,
                                onOpenViewer = { navController.navigate(SaraRoutes.SCREENSHOT_VIEWER) },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(SaraRoutes.SCREENSHOT_VIEWER) {
                            ScreenshotViewer(
                                screenshots = uiState.screenshots,
                                onCaptureNew = viewModel::triggerManualScreenshotCapture,
                                onDelete = viewModel::deleteScreenshot,
                                onAnalyzeWithSara = { shot ->
                                    viewModel.analyzeScreenshotWithAi(shot.uri.toString())
                                    navController.popBackStack(SaraRoutes.HOME, inclusive = false)
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }

        AnimatedVisibility(
            visible = uiState.isGeminiLiveOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            GeminiLiveOverlay(
                uiState = uiState,
                onToggleListen = {
                    viewModel.onSaraStartVoiceAction(
                        hasMicPermission = hasMicPermission(),
                        requestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                    )
                },
                onToggleContinuousLoop = viewModel::setContinuousHandsFree,
                onToggleBackgroundService = {
                    val isRunning = uiState.serviceHealth.serviceState == BackgroundServiceState.RUNNING_LISTENING
                    if (isRunning) {
                        viewModel.stopBackgroundVoiceService()
                    } else {
                        startBackgroundServiceSafe()
                    }
                },
                onClose = viewModel::closeGeminiLive,
            )
        }
    }
}
