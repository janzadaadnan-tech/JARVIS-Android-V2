package com.jarvis.assistant.futuristic

import com.jarvis.assistant.vision.hand.VisionTabScreen
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.network.IntelSource
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot
import com.jarvis.assistant.agent.AgentMission
import com.jarvis.assistant.ui.components.HolographicCoreModuleScreen
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisPureBlack
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

/**
 * Full-screen Iron Man Futuristic Suite Hub connecting all 12 real modules cleanly
 * without removing or crowding the existing 5-tab JARVIS layout.
 */
@Composable
fun FuturisticHubSheet(
    activeModule: FuturisticModule,
    status: AssistantStatus,
    audioLevel: Float,
    neuralStage: NeuralStage,
    neuralRouteLabel: String,
    neuralLastError: String?,
    activeProviderLabel: String,
    lastLatencyMs: Long?,
    activeVoiceSource: String,
    activeLanguageLabel: String,
    isContinuousListening: Boolean,
    backendReachable: Boolean,
    activeReminderCount: Int,
    hardwareSnapshot: ExtendedHardwareSnapshot?,
    tacticalAlerts: List<TacticalAlert>,
    alertPrefs: AlertPreferences,
    avatarPalette: AvatarPalette,
    avatarDetail: AvatarDetail,
    gestureConfig: GestureConfig,
    isLoadingIntel: Boolean,
    lastIntelSummary: String?,
    lastIntelSources: List<IntelSource>,
    lastIntelQuery: String,
    lastIntelFetchedAtMillis: Long?,
    isScanningObject: Boolean,
    lastScanResult: ObjectScanResult?,
    objectScanError: String?,
    inventionProjects: List<InventionProject>,
    isGeneratingInvention: Boolean,
    inventionError: String?,
    onSelectModule: (FuturisticModule) -> Unit,
    onClose: () -> Unit,
    onTapVoiceCore: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSelectPalette: (AvatarPalette) -> Unit,
    onSelectDetail: (AvatarDetail) -> Unit,
    onUpdateGestureConfig: (GestureConfig) -> Unit,
    onExecuteGestureAction: (GestureActionType) -> Unit,
    onFetchWeather: (String) -> Unit,
    onFetchIntel: (String) -> Unit,
    onScanObjectBitmap: (Bitmap) -> Unit,
    onGenerateInvention: (String) -> Unit,
    onUpdateInvention: (InventionProject) -> Unit,
    onDeleteInvention: (String) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onOpenFullDiagnostics: () -> Unit,
    onUpdateAlertPrefs: (AlertPreferences) -> Unit,
    onAcknowledgeAlert: (String) -> Unit,
    onClearAcknowledgedAlerts: () -> Unit,
    onTriggerTestAlert: () -> Unit,
    activeMission: AgentMission? = null,
    missionHistory: List<AgentMission> = emptyList(),
    onSubmitFridayCommand: (String) -> Unit = {},
    missionAwaitingApproval: Boolean = false,
    onContinueMission: () -> Unit = {},
    onSkipMissionStep: () -> Unit = {},
    onCancelMission: () -> Unit = {},
    workerBaseUrl: String = com.jarvis.assistant.config.JarvisConfig.DEFAULT_WORKER_URL
) {
    val context = LocalContext.current
    BackHandler { onClose() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotifPermission = granted
    }
    val fallbackCameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) onScanObjectBitmap(bmp)
    }

    LaunchedEffect(activeModule) {
        if (activeModule == FuturisticModule.MISSION_ROOM || activeModule == FuturisticModule.DIAGNOSTICS || activeModule == FuturisticModule.ALERTS) {
            onRefreshTelemetry()
        }
    }

    val redAlertActive = alertPrefs.redAlertModeEnabled &&
        tacticalAlerts.any { !it.acknowledged && it.severity == TacticalAlertSeverity.CRITICAL }

    Surface(
        color = JarvisPureBlack,
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .then(
                if (redAlertActive) Modifier.border(2.dp, JarvisRose.copy(alpha = 0.72f)) else Modifier
            )
            .testTag("futuristic_hub_sheet")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JarvisSurfaceElevated)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Column {
                    Text(
                        text = "JARVIS IRON MAN SUITE",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (redAlertActive) JarvisRose else JarvisCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (redAlertActive) "RED ALERT • ${activeModule.label}"
                        else "Module ${activeModule.featureNumber}/${FuturisticModule.entries.size} • ${activeModule.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = JarvisTextSecondary
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("futuristic_hub_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close suite", tint = JarvisTextPrimary)
                }
            }

            // Scrollable 12-module chip switcher
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                items(FuturisticModule.entries, key = { it.name }) { mod ->
                    val selected = mod == activeModule
                    Surface(
                        color = if (selected) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .border(1.dp, if (selected) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                            .clickable { onSelectModule(mod) }
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .testTag("suite_tab_${mod.name.lowercase()}")
                    ) {
                        Text(
                            text = "${mod.featureNumber}. ${mod.shortTitle}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) JarvisCyan else JarvisTextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            // Active module content
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeModule) {
                    FuturisticModule.CORE -> HolographicCoreModuleScreen(
                        status = status,
                        neuralStage = neuralStage,
                        neuralRouteLabel = neuralRouteLabel,
                        audioLevel = audioLevel,
                        palette = avatarPalette,
                        detail = avatarDetail,
                        redAlertActive = redAlertActive,
                        onTapCore = onTapVoiceCore,
                        onSelectPalette = onSelectPalette,
                        onSelectDetail = onSelectDetail
                    )

                    FuturisticModule.RADAR, FuturisticModule.NAV, FuturisticModule.CCTV -> GlobalRadarScreen(
                        mode = when (activeModule) {
                            FuturisticModule.NAV -> RadarScreenMode.NAV
                            FuturisticModule.CCTV -> RadarScreenMode.CCTV
                            else -> RadarScreenMode.RADAR
                        },
                        onOpenModule = onSelectModule,
                        isLoadingIntel = isLoadingIntel,
                        lastIntelSummary = lastIntelSummary,
                        lastIntelSources = lastIntelSources,
                        lastIntelQuery = lastIntelQuery,
                        lastIntelFetchedAtMillis = lastIntelFetchedAtMillis,
                        onFetchWeather = onFetchWeather,
                        onFetchIntel = onFetchIntel,
                        workerBaseUrl = workerBaseUrl
                    )

                    FuturisticModule.GESTURE -> GestureControlScreen(
                        hasCameraPermission = hasCameraPermission,
                        config = gestureConfig,
                        onRequestCameraPermission = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                        onUpdateConfig = onUpdateGestureConfig,
                        onExecuteAction = onExecuteGestureAction
                    )

                    FuturisticModule.AVATAR -> JarvisAvatarScreen(
                        status = status,
                        neuralStage = neuralStage,
                        audioLevel = audioLevel,
                        palette = avatarPalette,
                        detail = avatarDetail,
                        redAlertActive = redAlertActive,
                        onSelectPalette = onSelectPalette,
                        onSelectDetail = onSelectDetail,
                        onSpeakOrStop = onTapVoiceCore
                    )

                    FuturisticModule.MISSION_ROOM -> MissionControlRoomScreen(
                        snapshot = hardwareSnapshot,
                        backendReachable = backendReachable,
                        activeProviderLabel = activeProviderLabel,
                        lastLatencyMs = lastLatencyMs,
                        voiceSourceLabel = activeVoiceSource,
                        wakeWordActive = isContinuousListening,
                        activeReminderCount = activeReminderCount,
                        alerts = tacticalAlerts,
                        onSelectModule = onSelectModule,
                        onRefreshAll = onRefreshTelemetry
                    )

                    FuturisticModule.VISUALIZER -> ReactiveVoiceVisualizerScreen(
                        status = status,
                        audioLevel = audioLevel,
                        activeVoiceSource = activeVoiceSource,
                        activeLanguageLabel = activeLanguageLabel,
                        isContinuousListening = isContinuousListening,
                        onToggleMic = onTapVoiceCore,
                        onStopSpeaking = onStopSpeaking
                    )

                    FuturisticModule.SCANNER -> ObjectScannerScreen(
                        hasCameraPermission = hasCameraPermission,
                        isScanning = isScanningObject,
                        lastScan = lastScanResult,
                        scanError = objectScanError,
                        onRequestCameraPermission = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                        onScanBitmap = onScanObjectBitmap,
                        onOpenFallbackCameraPicker = {
                            if (hasCameraPermission) fallbackCameraPicker.launch(null)
                            else cameraLauncher.launch(Manifest.permission.CAMERA)
                        }
                    )

                    FuturisticModule.DIAGNOSTICS -> DiagnosticsCenterScreen(
                        snapshot = hardwareSnapshot,
                        onRefresh = onRefreshTelemetry,
                        onRunFullDiagnostics = onOpenFullDiagnostics
                    )

                    FuturisticModule.NEURAL -> NeuralBrainScreen(
                        neuralStage = neuralStage,
                        neuralRouteLabel = neuralRouteLabel,
                        neuralLastError = neuralLastError,
                        activeProviderLabel = activeProviderLabel,
                        lastLatencyMs = lastLatencyMs
                    )

                    FuturisticModule.INVENTION -> InventionStudioScreen(
                        projects = inventionProjects,
                        isGenerating = isGeneratingInvention,
                        errorText = inventionError,
                        onGenerate = onGenerateInvention,
                        onUpdateProject = onUpdateInvention,
                        onDeleteProject = onDeleteInvention
                    )

                    FuturisticModule.AR_VISION -> VisionTabScreen(
                        objectScan = {
                            ArVisionScreen(
                                hasCameraPermission = hasCameraPermission,
                                isScanning = isScanningObject,
                                lastScan = lastScanResult,
                                onRequestCameraPermission = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                                onAnalyzeFrame = onScanObjectBitmap
                            )
                        }
                    )

                    FuturisticModule.FRIDAY -> FridayModuleScreen(
                        activeMission = activeMission,
                        missionHistory = missionHistory,
                        missionAwaitingApproval = missionAwaitingApproval,
                        onSubmitCommand = onSubmitFridayCommand,
                        onContinueMission = onContinueMission,
                        onSkipMissionStep = onSkipMissionStep,
                        onCancelMission = onCancelMission
                    )

                    FuturisticModule.SURVEILLANCE -> SurveillanceModuleScreen()

                    FuturisticModule.PLACES -> PlacesModuleScreen()

                    FuturisticModule.ALERTS -> TacticalAlertsScreen(
                        alerts = tacticalAlerts,
                        prefs = alertPrefs,
                        hasNotificationPermission = hasNotifPermission,
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onUpdatePrefs = onUpdateAlertPrefs,
                        onAcknowledge = onAcknowledgeAlert,
                        onClearAcknowledged = onClearAcknowledgedAlerts,
                        onTriggerTestAlert = onTriggerTestAlert,
                        onReevaluate = onRefreshTelemetry
                    )
                }
            }
        }
    }
}
