package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jarvis.assistant.data.model.JarvisTab
import com.jarvis.assistant.futuristic.FuturisticHubSheet
import com.jarvis.assistant.v3.V3StudioSheet
import com.jarvis.assistant.ui.components.FemaleAvatarVisualizer
import com.jarvis.assistant.ui.components.VoiceWaveformVisualizer
import com.jarvis.assistant.ui.screens.MissionControlScreen
import com.jarvis.assistant.security.CyberOpsCenterScreen
import com.jarvis.assistant.ui.JarvisViewModel
import com.jarvis.assistant.creator.YouTubeCreatorScreen
import com.jarvis.assistant.quickaccess.JarvisQuickAccess
import com.jarvis.assistant.audio.JarvisSoundEngine
import com.jarvis.assistant.ui.components.ConfirmationDialog
import com.jarvis.assistant.ui.components.JarvisBootSequence
import com.jarvis.assistant.ui.screens.ChatScreen
import com.jarvis.assistant.ui.screens.CinematicHomeScreen
import com.jarvis.assistant.ui.screens.CommandCenterSheet
import com.jarvis.assistant.ui.screens.ControlsScreen
import com.jarvis.assistant.ui.screens.EmergencyConfirmDialog
import com.jarvis.assistant.ui.screens.MemoryScreen
import com.jarvis.assistant.ui.screens.SettingsScreen
import com.jarvis.assistant.ui.screens.TasksScreen
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import com.jarvis.assistant.vision.ScreenCaptureBus
import com.jarvis.assistant.vision.ScreenCaptureService
import com.jarvis.assistant.voice.AppForegroundTracker
import com.jarvis.assistant.voice.ContinuousListeningService
import com.jarvis.assistant.voice.PendingVoiceCommand

class MainActivity : ComponentActivity() {
    private val pendingLaunchAction = mutableStateOf<String?>(null)
    private val pendingOAuthCallbackUri = mutableStateOf<android.net.Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        consumeLaunchAction(intent)
        setContent {
            val vm: JarvisViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            JarvisTheme(
                oledBlack = state.settings.oledBlackTheme,
                hudTheme = state.settings.hudColorTheme,
                ringStyle = state.settings.hudRingStyle,
                animatedEffects = state.settings.animatedEffectsEnabled,
                lowPowerMode = state.settings.lowPowerMode
            ) {
                JarvisRootApp(
                    vm = vm,
                    state = state,
                    launchAction = pendingLaunchAction.value,
                    onLaunchActionConsumed = { pendingLaunchAction.value = null },
                    oauthCallbackUri = pendingOAuthCallbackUri.value,
                    onOAuthCallbackConsumed = { pendingOAuthCallbackUri.value = null }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppForegroundTracker.setForeground(true)
    }

    override fun onStop() {
        AppForegroundTracker.setForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeLaunchAction(intent)
    }

    private fun consumeLaunchAction(intent: Intent?) {
        if (intent == null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) {
            return
        }
        val runCommand = intent.getStringExtra(ContinuousListeningService.EXTRA_RUN_COMMAND)
        if (!runCommand.isNullOrBlank()) {
            PendingVoiceCommand.set(runCommand)
            intent.removeExtra(ContinuousListeningService.EXTRA_RUN_COMMAND)
        }
        val action = intent.getStringExtra(JarvisQuickAccess.EXTRA_LAUNCH_ACTION)
        if (!action.isNullOrBlank()) {
            pendingLaunchAction.value = action
            intent.removeExtra(JarvisQuickAccess.EXTRA_LAUNCH_ACTION)
        }
        val data = intent.data
        if (data != null && data.scheme == "jarvis" && data.host == "vidiq-callback") {
            pendingOAuthCallbackUri.value = data
            intent.data = null
        }
    }
}

@Composable
private fun JarvisRootApp(
    vm: JarvisViewModel,
    state: com.jarvis.assistant.ui.JarvisUiState,
    launchAction: String? = null,
    onLaunchActionConsumed: () -> Unit = {},
    oauthCallbackUri: android.net.Uri? = null,
    onOAuthCallbackConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val hud = LocalJarvisHudStyle.current
    var showBootSequence by remember {
        mutableStateOf(state.settings.bootSequenceEnabled && !state.settings.lowPowerMode && launchAction == null)
    }

    LaunchedEffect(state.settings.soundEffectsEnabled, state.settings.soundEffectsVolume) {
        JarvisSoundEngine.configure(state.settings.soundEffectsEnabled, state.settings.soundEffectsVolume)
    }
    LaunchedEffect(state.isSpeaking, state.isSynthesizingVoice) {
        JarvisSoundEngine.isSpeechActive = state.isSpeaking || state.isSynthesizingVoice
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.startVoiceListening()
        } else {
            vm.showBanner("Microphone permission is required for voice commands.")
        }
    }

    val multiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val grantedCount = results.values.count { it }
        vm.showBanner("$grantedCount permission(s) updated.")
    }

    val continuousPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            vm.toggleContinuousListening(true)
        } else {
            vm.showBanner("Microphone permission is required for continuous listening.")
        }
    }

    val latestPendingPermission by rememberUpdatedState(state.pendingPermissionRequest)
    val actionPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val requested = latestPendingPermission ?: Manifest.permission.READ_CONTACTS
        vm.onRuntimePermissionResult(requested, granted)
    }

    val pendingCameraPrompt = remember { mutableStateOf("") }
    val pendingScreenPrompt = remember { mutableStateOf("") }

    val cameraVisionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            vm.analyzeVisionBitmap(bitmap, pendingCameraPrompt.value, "camera")
        } else {
            vm.showBanner("Camera capture cancelled.")
        }
    }

    val cameraPermissionForVisionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraVisionLauncher.launch(null)
        } else {
            vm.showBanner("Camera permission is needed to snap a photo for analysis.")
        }
    }

    val screenProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val promptSnapshot = pendingScreenPrompt.value
            ScreenCaptureBus.onFrameCaptured = { bitmap ->
                vm.analyzeVisionBitmap(bitmap, promptSnapshot, "screen")
            }
            ScreenCaptureBus.onCaptureError = { err ->
                vm.showBanner(err)
            }
            val serviceIntent = ScreenCaptureService.createIntent(context, result.resultCode, data)
            ContextCompat.startForegroundService(context, serviceIntent)
        } else {
            vm.showBanner("Screen capture permission cancelled.")
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        vm.showBanner(
            if (granted) "Optional SOS location permission granted."
            else "Location permission denied; SOS drafts will omit GPS link."
        )
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.showBanner(
            if (granted) "Optional calendar access granted for Daily Intelligence Reports."
            else "Calendar permission denied; briefings will continue without calendar events."
        )
    }

    LaunchedEffect(state.pendingPermissionRequest) {
        state.pendingPermissionRequest?.let { permission ->
            actionPermissionLauncher.launch(permission)
        }
    }

    LaunchedEffect(state.bannerMessage) {
        state.bannerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.dismissBanner()
        }
    }

    LaunchedEffect(oauthCallbackUri) {
        val uri = oauthCallbackUri ?: return@LaunchedEffect
        onOAuthCallbackConsumed()
        vm.handleVidIqOAuthCallback(uri)
    }

    LaunchedEffect(launchAction) {
        val action = launchAction ?: return@LaunchedEffect
        onLaunchActionConsumed()
        when (action) {
            JarvisQuickAccess.ACTION_VOICE_LISTEN -> {
                vm.selectTab(JarvisTab.CHAT)
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    vm.startVoiceListening()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            JarvisQuickAccess.ACTION_MORNING_BRIEFING -> {
                vm.selectTab(JarvisTab.CHAT)
                vm.runMorningBriefing()
            }
            JarvisQuickAccess.ACTION_OPEN_CONTROLS -> {
                vm.selectTab(JarvisTab.CONTROLS)
            }
        }
    }

    var showChatOverlay by remember { mutableStateOf(false) }

    BackHandler(enabled = showChatOverlay) { showChatOverlay = false }

    BackHandler(enabled = state.selectedTab != JarvisTab.CHAT) {
        vm.selectTab(JarvisTab.CHAT)
    }

    val handleMicClick: () -> Unit = {
        when {
            state.isListening -> {
                JarvisSoundEngine.playTap()
                vm.stopVoiceListening()
            }
            state.isSpeaking -> {
                JarvisSoundEngine.playTap()
                vm.stopSpeaking()
            }
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> {
                JarvisSoundEngine.playActivate()
                vm.startVoiceListening()
            }
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleContinuousToggle: (Boolean) -> Unit = { enable ->
        if (!enable) {
            vm.toggleContinuousListening(false)
        } else {
            val needed = buildList {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.RECORD_AUDIO)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (needed.isEmpty()) vm.toggleContinuousListening(true)
            else continuousPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    val requestAllOptionalPermissions: () -> Unit = {
        val list = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        multiPermissionLauncher.launch(list.toTypedArray())
    }

    var showMissionControl by remember { mutableStateOf(false) }
    var showCyberOps by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!isImeVisible && state.selectedTab != JarvisTab.CHAT) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        hud.primary.copy(alpha = 0.72f),
                                        hud.goldAccent.copy(alpha = 0.45f),
                                        hud.primary.copy(alpha = 0.72f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    NavigationBar(
                        containerColor = hud.glassSurface.copy(alpha = 0.96f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        windowInsets = NavigationBarDefaults.windowInsets
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = state.selectedTab == tab
                            val icon = when (tab) {
                                JarvisTab.CHAT -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
                                JarvisTab.CONTROLS -> if (selected) Icons.Filled.Dashboard else Icons.Outlined.Dashboard
                                JarvisTab.MEMORY -> if (selected) Icons.Filled.Psychology else Icons.Outlined.Psychology
                                JarvisTab.TASKS -> if (selected) Icons.Filled.Schedule else Icons.Outlined.Schedule
                                JarvisTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (state.selectedTab != tab) JarvisSoundEngine.playTap()
                                    vm.selectTab(tab)
                                },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = hud.primary,
                                    selectedTextColor = hud.primary,
                                    indicatorColor = hud.primary.copy(alpha = 0.16f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            when (state.selectedTab) {
                JarvisTab.CHAT -> {
                    CinematicHomeScreen(
                        state = state,
                        onNavigate = vm::selectTab,
                        onOpenChat = { showChatOverlay = true },
                        onMicClick = handleMicClick,
                        onOpenPhone = vm::openDialer,
                        onOpenWhatsApp = { vm.submitUserMessage("WhatsApp kholo") },
                        onOpenApps = { vm.selectTab(JarvisTab.CONTROLS) },
                        onOpenNotifications = {
                            try {
                                context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            } catch (_: Exception) {
                                vm.showBanner("Notification settings are unavailable on this device.")
                            }
                        }
                    )
                    if (showChatOverlay) {
                        Dialog(
                            onDismissRequest = { showChatOverlay = false },
                            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                        ) {
                            ChatScreen(
                                state = state,
                                onMicClick = handleMicClick,
                                onStopSpeaking = vm::stopSpeaking,
                                onPlayVoiceClip = vm::playPrimaryVoiceClip,
                                onReplayAudio = vm::replayLastAudio,
                                onToggleHandsFree = handleContinuousToggle,
                                onSendMessage = vm::submitUserMessage,
                                onRetryLast = vm::retryLastMessage,
                                onSpeakMessage = vm::speakMessage,
                                onShareMessage = vm::shareText,
                                onSaveMemory = vm::requestSaveMemoryFromMessage,
                                onLanguageSelected = vm::setVoiceLanguage,
                                onOpenHistory = { vm.setHistorySheetVisible(true) },
                                onCloseHistory = { vm.setHistorySheetVisible(false) },
                                onNewChat = vm::startNewSession,
                                onSelectSession = vm::selectSession,
                                onDeleteSession = vm::deleteSession,
                                onCopied = vm::toastShort,
                                onOpenTab = vm::selectTab,
                                onOpenCommandCenter = vm::openCommandCenter,
                                onOpenFuturisticSuite = { vm.openFuturisticSuite() },
                                onOpenV3Studio = { vm.openV3Studio() },
                                onOpenCreatorCenter = vm::openCreatorCenter,
                                onOpenMissionControl = {
                                    vm.refreshFuturisticTelemetry()
                                    JarvisSoundEngine.playScan()
                                    showMissionControl = true
                                },
                                onOpenCyberOps = {
                                    JarvisSoundEngine.playScan()
                                    showCyberOps = true
                                },
                                onToggleCoreVisual = { preferReactor ->
                                    JarvisSoundEngine.playTap()
                                    vm.updateSettings { it.copy(preferReactorOnDashboard = preferReactor) }
                                }
                            )
                        }
                    }
                }
                JarvisTab.CONTROLS -> ControlsScreen(
                    state = state,
                    onToggleFlashlight = vm::toggleFlashlight,
                    onVolumeChange = vm::setMediaVolume,
                    onBrightnessChange = vm::setScreenBrightness,
                    onOpenSetting = vm::openSetting,
                    onOpenCamera = vm::openCamera,
                    onOpenGallery = vm::openGallery,
                    onOpenDialer = vm::openDialer,
                    onOpenContacts = vm::openContacts,
                    onMediaAction = vm::mediaAction,
                    onShareText = vm::shareText,
                    onLaunchApp = vm::launchApp,
                    onRefreshDevice = vm::refreshDeviceInfo,
                    onOpenFuturisticSuite = { vm.openFuturisticSuite() },
                    onOpenV3Studio = { vm.openV3Studio() },
                    onOpenCreatorCenter = vm::openCreatorCenter
                )
                JarvisTab.MEMORY -> MemoryScreen(
                    memories = state.memories,
                    isHardwareEncrypted = state.isHardwareEncrypted,
                    onAddMemory = vm::addMemory,
                    onUpdateMemory = vm::updateMemory,
                    onDeleteMemory = vm::deleteMemory,
                    onRequestClearAll = vm::requestClearMemory
                )
                JarvisTab.TASKS -> TasksScreen(
                    reminders = state.reminders,
                    onAddReminder = vm::addReminder,
                    onUpdateReminder = vm::updateReminder,
                    onToggleCompleted = vm::toggleReminderCompleted,
                    onDeleteReminder = vm::deleteReminder
                )
                JarvisTab.SETTINGS -> SettingsScreen(
                    state = state,
                    onUpdateSettings = vm::updateSettings,
                    onToggleContinuousListening = handleContinuousToggle,
                    onSetWakeWordEnabled = vm::setWakeWordEnabled,
                    onSetWakeSoundFeedbackEnabled = vm::setWakeSoundFeedbackEnabled,
                    onRestartListeningService = vm::restartListeningService,
                    onOpenBatteryOptimization = vm::openBatteryOptimizationSettings,
                    onPlayCustomVoice = vm::testCustomVoice,
                    onTestVoice = vm::testVoice,
                    onUpdateWorkerUrl = vm::updateWorkerUrl,
                    onCheckBackend = { vm.pingBackendHealth(showFeedback = true) },
                    onRequestPermissions = requestAllOptionalPermissions,
                    onOpenAppSettings = vm::openAppSettings,
                    onCheckForUpdates = vm::checkForAppUpdates,
                    onDownloadUpdate = vm::downloadAndPrepareUpdate,
                    onInstallUpdate = vm::installPreparedUpdate,
                    onGrantInstallPermission = vm::grantUpdateInstallPermission,
                    onOpenReleasesPage = vm::openReleasesPage,
                    onRefreshUpdatePermission = vm::refreshUpdateInstallPermission,
                    onOpenCreatorCenter = vm::openCreatorCenter,
                    onConnectVidIqOAuth = { vm.startVidIqOAuth(context) },
                    onDisconnectVidIq = vm::disconnectVidIq,
                    onReplayBoot = { showBootSequence = true },
                    onClearHistory = {
                        if (state.ownerSecurityConfig.biometricGateEnabled &&
                            state.biometricCapability == com.jarvis.assistant.security.BiometricCapability.READY
                        ) {
                            launchPlatformBiometricPrompt(
                                context = context,
                                onSuccess = vm::requestClearHistory,
                                onError = { err -> vm.showBanner(err) }
                            )
                        } else {
                            vm.requestClearHistory()
                        }
                    },
                    onClearMemory = {
                        if (state.ownerSecurityConfig.biometricGateEnabled &&
                            state.biometricCapability == com.jarvis.assistant.security.BiometricCapability.READY
                        ) {
                            launchPlatformBiometricPrompt(
                                context = context,
                                onSuccess = vm::requestClearMemory,
                                onError = { err -> vm.showBanner(err) }
                            )
                        } else {
                            vm.requestClearMemory()
                        }
                    }
                )
            }
        }
    }

    state.pendingConfirmation?.let { confirmation ->
        ConfirmationDialog(
            confirmation = confirmation,
            onConfirm = { editedMessage -> vm.confirmPendingAction(editedMessage) },
            onSelectContact = { contact -> vm.selectWhatsAppContact(contact) },
            onDismiss = vm::dismissConfirmation
        )
    }

    state.pendingEmergencyDraft?.let { draft ->
        EmergencyConfirmDialog(
            messageBody = draft.messageBody,
            contactNames = draft.contacts.joinToString { it.name },
            onConfirmSms = vm::confirmEmergencySms,
            onConfirmCall = vm::confirmEmergencyCall,
            onDismiss = vm::dismissEmergencyDraft
        )
    }

    if (state.showCommandCenterSheet) {
        CommandCenterSheet(
            state = state,
            onDismiss = vm::closeCommandCenter,
            onSelectSection = vm::selectCommandCenterSection,
            onFetchWeather = vm::fetchLiveWeather,
            onRunLiveSearch = vm::runLiveWebSearch,
            onRunDailyBriefing = vm::runDailyIntelligenceReport,
            onCaptureCameraVision = { prompt ->
                pendingCameraPrompt.value = prompt
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    cameraVisionLauncher.launch(null)
                } else {
                    cameraPermissionForVisionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onCaptureScreenVision = { prompt ->
                pendingScreenPrompt.value = prompt
                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                if (mpm != null) {
                    screenProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                } else {
                    vm.showBanner("Screen capture is unavailable on this device.")
                }
            },
            onSetVoiceStyle = vm::setVoiceStyle,
            onRunSecurityScan = vm::runSecurityScan,
            onOpenAppInfo = vm::openAppInfo,
            onOpenAccessibilitySettings = vm::openAccessibilitySettings,
            onUpdateBiometricGate = vm::updateOwnerBiometricGate,
            onTestBiometricPrompt = {
                launchPlatformBiometricPrompt(
                    context = context,
                    onSuccess = { vm.showBanner("Owner identity verified.") },
                    onError = { err -> vm.showBanner(err) }
                )
            },
            onUpdateVoiceConsent = vm::updateOwnerVoiceConsent,
            onEnrollPassphrase = vm::enrollOwnerPassphrase,
            onVerifyPassphrase = vm::verifyOwnerPassphrase,
            onClearPassphrase = vm::clearOwnerPassphrase,
            onAddTrustedContact = vm::addTrustedContact,
            onRemoveTrustedContact = vm::removeTrustedContact,
            onPrepareSos = { note, includeLoc ->
                if (state.ownerSecurityConfig.biometricGateEnabled &&
                    state.biometricCapability == com.jarvis.assistant.security.BiometricCapability.READY
                ) {
                    launchPlatformBiometricPrompt(
                        context = context,
                        onSuccess = { vm.prepareEmergencySos(note, includeLoc) },
                        onError = { err -> vm.showBanner(err) }
                    )
                } else {
                    vm.prepareEmergencySos(note, includeLoc)
                }
            },
            onRequestLocationPermission = {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            onRequestCalendarPermission = {
                calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
            },
            onSaveSmartHome = vm::saveSmartHomeConfig,
            onClearSmartHome = vm::clearSmartHomeConfig,
            onRefreshSmartHome = vm::refreshSmartHomeDevices,
            onToggleSmartHomeDevice = vm::toggleSmartHomeDevice,
            onOpenYouTubeStudio = vm::openYouTubeStudio,
            onRunDiagnostics = vm::runSelfDiagnostics
        )
    }

    if (state.showFuturisticHub) {
        FuturisticHubSheet(
            activeModule = state.activeFuturisticModule,
            status = state.status,
            audioLevel = state.audioLevel,
            neuralStage = state.neuralStage,
            neuralRouteLabel = state.neuralRouteLabel,
            neuralLastError = state.neuralLastError,
            activeProviderLabel = state.workerProvider,
            lastLatencyMs = state.workerLatencyMs.takeIf { it > 0L },
            activeVoiceSource = state.activeVoiceSource.label,
            activeLanguageLabel = state.settings.voiceLanguage.label,
            isContinuousListening = state.continuousServiceRunning,
            backendReachable = state.backendReachable,
            activeReminderCount = state.reminders.count { !it.isCompleted },
            hardwareSnapshot = state.hardwareSnapshot,
            tacticalAlerts = state.tacticalAlerts,
            alertPrefs = state.alertPrefs,
            avatarPalette = state.avatarPalette,
            avatarDetail = state.avatarDetail,
            gestureConfig = state.gestureConfig,
            isLoadingIntel = state.isLoadingIntel,
            lastIntelSummary = state.lastIntelSummary,
            lastIntelSources = state.lastIntelSources,
            lastIntelQuery = state.lastIntelQuery,
            lastIntelFetchedAtMillis = state.lastIntelFetchedAtMillis,
            isScanningObject = state.isScanningObject,
            lastScanResult = state.lastScanResult,
            objectScanError = state.objectScanError,
            inventionProjects = state.inventionProjects,
            isGeneratingInvention = state.isGeneratingInvention,
            inventionError = state.inventionError,
            onSelectModule = vm::selectFuturisticModule,
            activeMission = state.activeMission,
            missionHistory = state.missionHistory,
            onSubmitFridayCommand = { command -> vm.submitUserMessage(command) },
            missionAwaitingApproval = state.missionAwaitingApproval,
            onContinueMission = { vm.continueMission() },
            onSkipMissionStep = { vm.skipCurrentMissionStep() },
            onCancelMission = { vm.cancelActiveMission() },
            onClose = vm::closeFuturisticSuite,
            onTapVoiceCore = handleMicClick,
            onStopSpeaking = vm::stopSpeaking,
            onSelectPalette = vm::setAvatarPalette,
            onSelectDetail = vm::setAvatarDetail,
            onUpdateGestureConfig = vm::updateGestureConfig,
            onExecuteGestureAction = vm::executeGestureAction,
            onFetchWeather = { city -> vm.fetchLiveWeather(city) },
            onFetchIntel = vm::runLiveWebSearch,
            onScanObjectBitmap = vm::scanObjectBitmap,
            onGenerateInvention = vm::generateInventionProject,
            onUpdateInvention = vm::updateInventionProject,
            onDeleteInvention = vm::deleteInventionProject,
            onRefreshTelemetry = vm::refreshFuturisticTelemetry,
            onOpenFullDiagnostics = {
                vm.closeFuturisticSuite()
                vm.openCommandCenter(com.jarvis.assistant.ui.CommandCenterSection.DIAG)
                vm.runSelfDiagnostics()
            },
            onUpdateAlertPrefs = vm::updateAlertPreferences,
            onAcknowledgeAlert = vm::acknowledgeTacticalAlert,
            onClearAcknowledgedAlerts = vm::clearAcknowledgedAlerts,
            onTriggerTestAlert = vm::triggerTestTacticalAlert,
            workerBaseUrl = state.settings.workerUrl
        )
    }

    if (state.showV3Studio) {
        V3StudioSheet(
            activeModule = state.activeV3Module,
            workerBaseUrl = state.settings.workerUrl,
            v3ApiClient = vm.v3ApiClient,
            isListening = state.status == com.jarvis.assistant.data.model.AssistantStatus.LISTENING,
            isThinking = state.status == com.jarvis.assistant.data.model.AssistantStatus.PROCESSING,
            isSpeaking = state.isSpeaking,
            audioLevel = state.audioLevel,
            voicePackNote = state.ttsNote,
            screenIntelEnabled = state.screenIntelEnabled,
            isAnalyzingScreen = state.isAnalyzingVision,
            lastVisionSummary = state.lastVisionSummary,
            takeOverSession = state.takeOverSession,
            councilResult = state.councilResult,
            isRunningCouncil = state.isRunningCouncil,
            routerProviders = state.routerProviders,
            scienceReport = state.scienceReport,
            whatIfReport = state.whatIfReport,
            digitalTwinParams = state.digitalTwinParams,
            robotDevices = state.robotDevices,
            activeMesh = state.activeMesh,
            generatedImage = state.generatedImage,
            videoProject = state.videoProject,
            websiteProject = state.websiteProject,
            codeProject = state.codeProject,
            femaleVoiceEnabled = state.femaleVoiceEnabled,
            isBusy = state.isV3Busy,
            v3Error = state.v3Error,
            selectedProjectResult = state.selectedProjectResult,
            selectedProjectBusy = state.selectedProjectBusy,
            onRunSelectedProject = vm::runSelectedProject,
            onSelectModule = vm::selectV3Module,
            onClose = vm::closeV3Studio,
            onStartTakeOver = vm::startTakeOverTask,
            onApproveTakeOverStep = vm::approveTakeOverStep,
            onSkipTakeOverStep = vm::skipTakeOverStep,
            onPauseTakeOver = vm::pauseTakeOverTask,
            onResumeTakeOver = vm::resumeTakeOverTask,
            onCancelTakeOver = vm::cancelTakeOverTask,
            onToggleScreenIntel = vm::setScreenIntelEnabled,
            onAnalyzeCurrentScreen = { prompt ->
                pendingScreenPrompt.value = prompt
                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                if (mpm != null) {
                    screenProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                } else {
                    vm.showBanner("Screen capture is unavailable on this device.")
                }
            },
            onOpenAccessibilitySettings = vm::openAccessibilitySettings,
            onRunCouncil = vm::runIntelligenceCouncil,
            onRefreshRouter = vm::refreshModelRouterStatus,
            onRunScience = vm::runScienceAnalysis,
            onRunWhatIf = vm::runWhatIfAnalysis,
            onUpdateTwinParams = vm::updateDigitalTwinParams,
            onAddRobot = vm::addRobotDevice,
            onUpdateRobot = vm::updateRobotDevice,
            onRemoveRobot = vm::removeRobotDevice,
            onUpdateMesh = vm::updateActiveMesh,
            onGenerateImage = vm::generateV3Image,
            onGenerateVideo = vm::generateVideoProject,
            onGenerateWebsite = vm::generateWebsiteProject,
            onGenerateCode = vm::generateCodeLabProject,
            onUpdateCodeProject = vm::updateCodeLabProject,
            onToggleFemaleVoice = vm::setFemaleVoiceEnabled,
            onPreviewFemaleVoice = vm::previewFemaleVoice
        )
    }

    if (state.showCreatorCenter) {
        YouTubeCreatorScreen(
            session = state.vidIqSession,
            snapshot = state.creatorSnapshot,
            pendingMutation = state.pendingCreatorMutation,
            isBusy = state.isCreatorBusy,
            isListening = state.isListening,
            audioLevel = state.audioLevel,
            onClose = vm::closeCreatorCenter,
            onMicClick = handleMicClick,
            onStartVidIqOAuth = { vm.startVidIqOAuth(context) },
            onConnectReadOnlyApiKey = vm::connectVidIqReadOnlyApiKey,
            onToggleWorkerAdapter = vm::setVidIqUseWorkerAdapter,
            onRefreshMcpTools = { vm.syncVidIqMcpTools(silent = false) },
            onDisconnectVidIq = vm::disconnectVidIq,
            onRunCategoryAction = vm::runCreatorCategoryAction,
            onRunDiscoveredTool = vm::runCreatorDiscoveredTool,
            onRequestMutation = vm::requestCreatorMutation,
            onConfirmMutation = vm::confirmCreatorMutation,
            onDismissMutation = vm::dismissCreatorMutation,
            onRunSeoAiFallback = vm::runCreatorSeoAiFallback
        )
    }

    if (showMissionControl) {
        MissionControlScreen(
            state = state,
            onClose = { showMissionControl = false },
            onRefreshTelemetry = vm::refreshDeviceInfo,
            onOpenCyberOps = {
                showMissionControl = false
                showCyberOps = true
            },
            onOpenCreatorCenter = vm::openCreatorCenter,
            onOpenFuturisticSuite = vm::openFuturisticSuite,
            onOpenV3Studio = vm::openV3Studio,
            onRunDiagnostics = {
                vm.openCommandCenter(com.jarvis.assistant.ui.CommandCenterSection.DIAG)
                vm.runSelfDiagnostics()
            },
            onToggleHandsFree = { vm.toggleContinuousListening(it) },
            onTestTacticalAlert = vm::triggerTestTacticalAlert
        )
    }

    if (showCyberOps) {
        CyberOpsCenterScreen(
            state = state,
            onClose = { showCyberOps = false }
        )
    }

    if (showBootSequence) {
        JarvisBootSequence(
            state = state,
            onFinished = { showBootSequence = false }
        )
    }
}

private fun launchPlatformBiometricPrompt(
    context: Context,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        onError("BiometricPrompt requires Android 9 or newer.")
        return
    }
    try {
        val builder = BiometricPrompt.Builder(context)
            .setTitle("Verify JARVIS Owner")
            .setSubtitle("Authenticate using Face Unlock, Fingerprint, or Device Lock")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            builder.setNegativeButton("Cancel", context.mainExecutor) { _, _ ->
                onError("Verification cancelled.")
            }
        }
        val prompt = builder.build()
        prompt.authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onError(errString?.toString() ?: "Authentication error ($errorCode).")
                }

                override fun onAuthenticationFailed() {
                    onError("Owner verification did not match. Try again.")
                }
            }
        )
    } catch (e: Exception) {
        onError("Biometric check unavailable: ${e.localizedMessage ?: "Unsupported device"}")
    }
}
