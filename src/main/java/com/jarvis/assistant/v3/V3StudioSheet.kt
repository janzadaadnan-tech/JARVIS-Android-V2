package com.jarvis.assistant.v3

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisPureBlack
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

/**
 * Unified full-screen V3 Master AI Evolution Studio hosting all 16 new modules
 * cleanly alongside existing Chat, Controls, Memory, Tasks, Command Center, and Iron Man Suite.
 */
@Composable
fun V3StudioSheet(
    activeModule: V3Module,
    workerBaseUrl: String,
    v3ApiClient: V3ApiClient,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    voicePackNote: String?,
    screenIntelEnabled: Boolean,
    isAnalyzingScreen: Boolean,
    lastVisionSummary: String?,
    takeOverSession: TakeOverSession?,
    councilResult: CouncilResult?,
    isRunningCouncil: Boolean,
    routerProviders: List<RouterProviderStatus>,
    scienceReport: ScienceReport?,
    whatIfReport: WhatIfReport?,
    digitalTwinParams: DigitalTwinParams,
    robotDevices: List<RobotDevice>,
    activeMesh: Mesh3D?,
    generatedImage: GeneratedImageResult?,
    videoProject: VideoProjectResult?,
    websiteProject: GeneratedWebsiteProject?,
    codeProject: CodeLabProject?,
    femaleVoiceEnabled: Boolean,
    isBusy: Boolean,
    v3Error: String?,
    selectedProjectResult: String?,
    selectedProjectBusy: Boolean,
    onRunSelectedProject: (String, String) -> Unit,
    onSelectModule: (V3Module) -> Unit,
    onClose: () -> Unit,
    onStartTakeOver: (String) -> Unit,
    onApproveTakeOverStep: (String) -> Unit,
    onSkipTakeOverStep: (String) -> Unit,
    onPauseTakeOver: () -> Unit,
    onResumeTakeOver: () -> Unit,
    onCancelTakeOver: () -> Unit,
    onToggleScreenIntel: (Boolean) -> Unit,
    onAnalyzeCurrentScreen: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRunCouncil: (String, List<CouncilRole>) -> Unit,
    onRefreshRouter: () -> Unit,
    onRunScience: (String) -> Unit,
    onRunWhatIf: (String) -> Unit,
    onUpdateTwinParams: (DigitalTwinParams) -> Unit,
    onAddRobot: (RobotDevice) -> Unit,
    onUpdateRobot: (RobotDevice) -> Unit,
    onRemoveRobot: (String) -> Unit,
    onUpdateMesh: (Mesh3D) -> Unit,
    onGenerateImage: (prompt: String, style: String, ratio: String, sourceBase64: String?) -> Unit,
    onGenerateVideo: (String) -> Unit,
    onGenerateWebsite: (prompt: String, existingHtml: String?) -> Unit,
    onGenerateCode: (language: String, prompt: String) -> Unit,
    onUpdateCodeProject: (CodeLabProject) -> Unit,
    onToggleFemaleVoice: (Boolean) -> Unit,
    onPreviewFemaleVoice: () -> Unit
) {
    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisPureBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .navigationBarsPadding()
            .imePadding()
            .testTag("v3_studio_sheet")
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisDeepNavy)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "JARVIS V3 MASTER STUDIO",
                    color = JarvisCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    "Module ${activeModule.number}: ${activeModule.label}",
                    color = JarvisTextSecondary,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("v3_studio_close_button")) {
                Icon(Icons.Rounded.Close, contentDescription = "Close V3 Studio", tint = JarvisCyan)
            }
        }

        // Scrollable module selector strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisDeepNavy.copy(alpha = 0.85f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            V3Module.entries.forEach { module ->
                val active = module == activeModule
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated)
                        .border(1.dp, if (active) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { onSelectModule(module) }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("v3_tab_${module.name.lowercase()}")
                ) {
                    Text(
                        module.shortTitle,
                        color = if (active) JarvisCyan else JarvisTextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Active module content
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeModule) {
                V3Module.TAKE_OVER -> TakeOverTaskScreen(
                    session = takeOverSession,
                    onStartTask = onStartTakeOver,
                    onApproveStep = onApproveTakeOverStep,
                    onSkipStep = onSkipTakeOverStep,
                    onPause = onPauseTakeOver,
                    onResume = onResumeTakeOver,
                    onCancel = onCancelTakeOver
                )
                V3Module.SCREEN_INTEL -> ScreenIntelligenceScreen(
                    screenIntelEnabled = screenIntelEnabled,
                    isAnalyzing = isAnalyzingScreen,
                    lastSummary = lastVisionSummary,
                    onToggleEnabled = onToggleScreenIntel,
                    onAnalyzeCurrentScreen = onAnalyzeCurrentScreen,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings
                )
                V3Module.COUNCIL -> CouncilScreen(
                    isRunning = isRunningCouncil,
                    result = councilResult,
                    onRunCouncil = onRunCouncil
                )
                V3Module.MODEL_ROUTER -> ModelRouterScreen(
                    providers = routerProviders,
                    isRefreshing = isBusy,
                    onRefresh = onRefreshRouter
                )
                V3Module.DIGITAL_TWIN -> DigitalTwinScreen(
                    params = digitalTwinParams,
                    onParamsChange = onUpdateTwinParams
                )
                V3Module.ROBOTICS -> RoboticsControlScreen(
                    devices = robotDevices,
                    apiClient = v3ApiClient,
                    onAddDevice = onAddRobot,
                    onUpdateDevice = onUpdateRobot,
                    onRemoveDevice = onRemoveRobot
                )
                V3Module.WORKSHOP -> CadWorkshopScreen(
                    activeMesh = activeMesh,
                    onMeshUpdated = onUpdateMesh
                )
                V3Module.PHOTO_TO_3D -> PhotoTo3DScreen(
                    workerBaseUrl = workerBaseUrl,
                    apiClient = v3ApiClient
                )
                V3Module.IMAGE_STUDIO -> ImageStudioScreen(
                    generatedImage = generatedImage,
                    isBusy = isBusy,
                    onGenerateImage = onGenerateImage
                )
                V3Module.VIDEO_STUDIO -> VideoStudioScreen(
                    project = videoProject,
                    isBusy = isBusy,
                    error = v3Error,
                    onCreateVideoProject = onGenerateVideo
                )
                V3Module.WEBSITE_CREATOR -> WebsiteCreatorScreen(
                    project = websiteProject,
                    isBusy = isBusy,
                    error = v3Error,
                    onGenerate = onGenerateWebsite
                )
                V3Module.CODE_LAB -> CodeLabScreen(
                    project = codeProject,
                    isBusy = isBusy,
                    error = v3Error,
                    onGenerateCode = onGenerateCode,
                    onUpdateProject = onUpdateCodeProject
                )
                V3Module.SCIENCE -> ScienceEngineScreen(
                    isLoading = isBusy,
                    report = scienceReport,
                    onAnalyze = onRunScience
                )
                V3Module.WHAT_IF -> WhatIfEngineScreen(
                    isLoading = isBusy,
                    report = whatIfReport,
                    onAnalyze = onRunWhatIf
                )
                V3Module.AUDIO_INTEL -> EnvironmentalAudioScreen()
                V3Module.SELECTED_PROJECTS -> SelectedProjectsScreen(result = selectedProjectResult, isBusy = selectedProjectBusy, onRunProject = onRunSelectedProject)
                V3Module.FEMALE_AVATAR -> FemaleAvatarScreen(
                    femaleVoiceEnabled = femaleVoiceEnabled,
                    isListening = isListening,
                    isThinking = isThinking,
                    isSpeaking = isSpeaking,
                    audioLevel = audioLevel,
                    voicePackNote = voicePackNote,
                    onToggleFemaleVoice = onToggleFemaleVoice,
                    onPreviewVoice = onPreviewFemaleVoice
                )
            }
        }
    }
}
