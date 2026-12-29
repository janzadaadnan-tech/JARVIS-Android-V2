package com.jarvis.assistant.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.agent.AgentMission
import com.jarvis.assistant.agent.MissionControlEngine
import com.jarvis.assistant.agent.MissionStepStatus
import com.jarvis.assistant.friday.MissionCommandParser
import com.jarvis.assistant.friday.MissionFollowUp
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.control.AgentAction
import com.jarvis.assistant.control.ScreenAgentPlanner
import com.jarvis.assistant.control.MediaTransport
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.domain.IntentRouter
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ContactMatch
import com.jarvis.assistant.data.model.ConversationSession
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.data.model.JarvisTab
import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.RepeatInterval
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.model.VoicePlaybackSource
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.diagnostics.DiagnosticReport
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import com.jarvis.assistant.diagnostics.ExtendedHardwareMonitor
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot
import com.jarvis.assistant.diagnostics.SystemDiagnosticsEngine
import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.MemorySelector
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.domain.OfflineAssistantEngine
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.PlannedStep
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.emergency.EmergencyLocation
import com.jarvis.assistant.emergency.EmergencyManager
import com.jarvis.assistant.emergency.TrustedContact
import com.jarvis.assistant.futuristic.AlertPreferences
import com.jarvis.assistant.futuristic.AvatarDetail
import com.jarvis.assistant.futuristic.AvatarPalette
import com.jarvis.assistant.futuristic.FuturisticModule
import com.jarvis.assistant.futuristic.GestureActionType
import com.jarvis.assistant.futuristic.GestureConfig
import com.jarvis.assistant.futuristic.GestureControlEngine
import com.jarvis.assistant.notifications.JarvisNotificationListener
import com.jarvis.assistant.voice.AppForegroundTracker
import com.jarvis.assistant.voice.LaunchGreetingGate
import com.jarvis.assistant.voice.VoicePreferences
import com.jarvis.assistant.futuristic.InventionProject
import com.jarvis.assistant.futuristic.InventionRepository
import com.jarvis.assistant.futuristic.NeuralStage
import com.jarvis.assistant.futuristic.ObjectScanResult
import com.jarvis.assistant.futuristic.ScannerShape
import com.jarvis.assistant.futuristic.TacticalAlert
import com.jarvis.assistant.futuristic.TacticalAlertCategory
import com.jarvis.assistant.futuristic.TacticalAlertManager
import com.jarvis.assistant.futuristic.TacticalAlertSeverity
import com.jarvis.assistant.v3.CodeLabProject
import com.jarvis.assistant.v3.CouncilResult
import com.jarvis.assistant.v3.CouncilRole
import com.jarvis.assistant.v3.DigitalTwinParams
import com.jarvis.assistant.v3.GeneratedImageResult
import com.jarvis.assistant.v3.GeneratedWebsiteProject
import com.jarvis.assistant.v3.IntelligenceCouncilEngine
import com.jarvis.assistant.v3.Mesh3D
import com.jarvis.assistant.v3.RobotDevice
import com.jarvis.assistant.v3.RouterProviderStatus
import com.jarvis.assistant.v3.ScienceReport
import com.jarvis.assistant.v3.TakeOverPhase
import com.jarvis.assistant.v3.TakeOverSession
import com.jarvis.assistant.v3.TakeOverTaskEngine
import com.jarvis.assistant.v3.TaskStepStatus
import com.jarvis.assistant.v3.V3ApiClient
import com.jarvis.assistant.v3.V3Module
import com.jarvis.assistant.v3.VideoProjectResult
import com.jarvis.assistant.v3.WebAndCodeChecks
import com.jarvis.assistant.v3.WhatIfReport
import com.jarvis.assistant.intelligence.DailyIntelligenceEngine
import com.jarvis.assistant.intelligence.DailyIntelligenceReport
import com.jarvis.assistant.intelligence.LiveIntelDetector
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.TtsResult
import com.jarvis.assistant.visual.*
import com.jarvis.assistant.network.HealthStatus
import com.jarvis.assistant.network.IntelResult
import com.jarvis.assistant.network.IntelSource
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.network.VisionResult
import com.jarvis.assistant.network.WeatherReport
import com.jarvis.assistant.quickaccess.JarvisAppWidgetProvider
import com.jarvis.assistant.reminder.ReminderScheduler
import com.jarvis.assistant.security.BiometricCapability
import com.jarvis.assistant.security.OwnerSecurityConfig
import com.jarvis.assistant.security.OwnerSecurityManager
import com.jarvis.assistant.security.SecurityScanReport
import com.jarvis.assistant.security.SmartSecurityScanner
import com.jarvis.assistant.smarthome.HomeAssistantClient
import com.jarvis.assistant.smarthome.SmartHomeConfig
import com.jarvis.assistant.smarthome.SmartHomeDevice
import com.jarvis.assistant.smarthome.SmartHomeResult
import com.jarvis.assistant.update.AppUpdateManager
import com.jarvis.assistant.update.AppUpdateState
import com.jarvis.assistant.update.ReleaseInfo
import com.jarvis.assistant.vision.VisionCaptureHelper
import com.jarvis.assistant.voice.ContinuousListeningService
import com.jarvis.assistant.voice.CustomVoiceCatalog
import com.jarvis.assistant.voice.LanguageDetector
import com.jarvis.assistant.voice.ListeningState
import com.jarvis.assistant.voice.PendingVoiceCommand
import com.jarvis.assistant.voice.VoiceAssistantManager
import com.jarvis.assistant.voice.VoiceStyle
import com.jarvis.assistant.youtube.YouTubeBridgeStatus
import com.jarvis.assistant.youtube.YouTubeChannelBridge
import com.jarvis.assistant.creator.McpCallResult
import com.jarvis.assistant.creator.McpToolCategory
import com.jarvis.assistant.creator.McpToolInfo
import com.jarvis.assistant.creator.PendingCreatorMutation
import com.jarvis.assistant.creator.VidIqAuthMode
import com.jarvis.assistant.creator.VidIqConnectionState
import com.jarvis.assistant.creator.VidIqMcpClient
import com.jarvis.assistant.creator.VidIqOAuthManager
import com.jarvis.assistant.creator.VidIqSessionStatus
import com.jarvis.assistant.creator.VidIqTokenStore
import com.jarvis.assistant.creator.YouTubeCreatorSnapshot
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CommandCenterSection(val label: String) {
    MISSION("Mission"),
    VISION("Vision"),
    SECURITY("Security"),
    SMART("Smart"),
    DIAG("Diag")
}

data class PendingEmergencyDraft(
    val messageBody: String,
    val contacts: List<TrustedContact>,
    val location: EmergencyLocation?
)

data class JarvisUiState(
    val selectedTab: JarvisTab = JarvisTab.CHAT,
    /** True while the cinematic AI face home is shown instead of the tabs. Leaving it for any tab sets this false. */
    val faceHomeVisible: Boolean = true,
    val status: AssistantStatus = AssistantStatus.ONLINE,
    val backendReachable: Boolean = true,
    val workerTtsConfigured: Boolean? = null,
    val workerVisionConfigured: Boolean? = null,
    val workerWeatherConfigured: Boolean? = null,
    val workerSearchConfigured: Boolean? = null,
    val workerVersion: String? = null,
    val workerLatencyMs: Long = 0L,
    val workerProvider: String = "none",
    val workerIsLegacyHealth: Boolean = false,
    val isTestingBackend: Boolean = false,
    val backendTestMessage: String? = null,
    val backendTestSucceeded: Boolean? = null,
    val pendingPermissionRequest: String? = null,
    val settings: AppSettings = AppSettings(),
    val sessions: List<ConversationSession> = emptyList(),
    val activeSessionId: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val reminders: List<ReminderItem> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val deviceInfo: DeviceInfo? = null,
    val flashlightOn: Boolean = false,
    val torchBrightnessSupported: Boolean = false,
    val mediaVolumePercent: Int = 50,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isSynthesizingVoice: Boolean = false,
    val activeVoiceSource: VoicePlaybackSource = VoicePlaybackSource.NONE,
    val activeAudioMessageId: String? = null,
    val hasReplayableAudio: Boolean = true,
    val isProcessing: Boolean = false,
    val partialTranscript: String = "",
    val audioLevel: Float = 0f,
    val speechLipFrame: com.jarvis.assistant.voice.SpeechLipFrame = com.jarvis.assistant.voice.SpeechLipFrame.SILENT,
    val wakePulseAtMillis: Long = 0L,
    val ttsNote: String? = null,
    val lastVoiceTestResult: String? = null,
    val continuousServiceRunning: Boolean = false,
    val wakeWordAwake: Boolean = false,
    val listeningState: ListeningState = ListeningState.IDLE,
    val listeningEngineMode: String = "Inactive",
    val batteryOptimizationIgnored: Boolean = true,
    val pendingConfirmation: PendingConfirmation? = null,
    val bannerMessage: String? = null,
    val showHistorySheet: Boolean = false,
    val isHardwareEncrypted: Boolean = false,
    val installedVersionName: String = "2.1",
    val installedVersionCode: Int = 3,
    val installedCertSha256Short: String = "Unavailable",
    val canInstallUnknownApps: Boolean = false,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
    // Iron Man Advanced Evolution state
    val showCommandCenterSheet: Boolean = false,
    val commandCenterSection: CommandCenterSection = CommandCenterSection.MISSION,
    val activeVoiceStyle: VoiceStyle = VoiceStyle.PROFESSIONAL,
    val autoToneEnabled: Boolean = true,
    val activeMission: AgentMission? = null,
    val missionHistory: List<AgentMission> = emptyList(),
    val missionAwaitingApproval: Boolean = false,
    val diagnosticReport: DiagnosticReport? = null,
    val isRunningDiagnostics: Boolean = false,
    val securityReport: SecurityScanReport? = null,
    val isScanningSecurity: Boolean = false,
    val ownerSecurityConfig: OwnerSecurityConfig = OwnerSecurityConfig(),
    val biometricCapability: BiometricCapability = BiometricCapability.UNAVAILABLE,
    val trustedContacts: List<TrustedContact> = emptyList(),
    val pendingEmergencyDraft: PendingEmergencyDraft? = null,
    val smartHomeConfig: SmartHomeConfig = SmartHomeConfig(),
    val smartHomeDevices: List<SmartHomeDevice> = emptyList(),
    val isLoadingSmartHome: Boolean = false,
    val smartHomeError: String? = null,
    val weatherCity: String = "",
    val lastWeather: WeatherReport? = null,
    val lastIntelSummary: String? = null,
    val lastIntelSources: List<IntelSource> = emptyList(),
    val isLoadingIntel: Boolean = false,
    val isAnalyzingVision: Boolean = false,
    val lastVisionSummary: String? = null,
    val youTubeBridgeStatus: YouTubeBridgeStatus? = null,
    // Ultimate Iron Man Futuristic Suite state (all 12 modules)
    val showFuturisticHub: Boolean = false,
    val activeFuturisticModule: FuturisticModule = FuturisticModule.MISSION_ROOM,
    val neuralStage: NeuralStage = NeuralStage.IDLE,
    val neuralRouteLabel: String = "Standby",
    val neuralLastError: String? = null,
    val lastIntelQuery: String = "",
    val lastIntelFetchedAtMillis: Long? = null,
    val hardwareSnapshot: ExtendedHardwareSnapshot? = null,
    val tacticalAlerts: List<TacticalAlert> = emptyList(),
    val alertPrefs: AlertPreferences = AlertPreferences(),
    val avatarPalette: AvatarPalette = AvatarPalette.ARC_CYAN,
    val avatarDetail: AvatarDetail = AvatarDetail.HIGH_GLOW,
    val gestureConfig: GestureConfig = GestureConfig(),
    val isScanningObject: Boolean = false,
    val lastScanResult: ObjectScanResult? = null,
    val objectScanError: String? = null,
    val inventionProjects: List<InventionProject> = emptyList(),
    val isGeneratingInvention: Boolean = false,
    val inventionError: String? = null,
    // V3 Master AI Evolution Studio state (16 new modules)
    val showV3Studio: Boolean = false,
    val activeV3Module: V3Module = V3Module.TAKE_OVER,
    val screenIntelEnabled: Boolean = false,
    val takeOverSession: TakeOverSession? = null,
    val councilResult: CouncilResult? = null,
    val isRunningCouncil: Boolean = false,
    val routerProviders: List<RouterProviderStatus> = emptyList(),
    val scienceReport: ScienceReport? = null,
    val whatIfReport: WhatIfReport? = null,
    val digitalTwinParams: DigitalTwinParams = DigitalTwinParams(),
    val robotDevices: List<RobotDevice> = emptyList(),
    val activeMesh: Mesh3D? = null,
    val generatedImage: GeneratedImageResult? = null,
    val visualStory: VisualStory? = null,
    val videoProject: VideoProjectResult? = null,
    val websiteProject: GeneratedWebsiteProject? = null,
    val codeProject: CodeLabProject? = null,
    val femaleVoiceEnabled: Boolean = false,
    val isV3Busy: Boolean = false,
    val v3Error: String? = null,
    val selectedProjectResult: String? = null,
    val selectedProjectBusy: Boolean = false,
    // YouTube Creator Command Center & official vidIQ MCP state
    val showCreatorCenter: Boolean = false,
    val vidIqSession: VidIqSessionStatus = VidIqSessionStatus(),
    val creatorSnapshot: YouTubeCreatorSnapshot = YouTubeCreatorSnapshot(),
    val pendingCreatorMutation: PendingCreatorMutation? = null,
    val isCreatorBusy: Boolean = false
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = JarvisRepository(application)
    private val apiClient = JarvisApiClient()
    val v3ApiClient = V3ApiClient()
    val phoneControl = PhoneControlEngine(application)
    private val updateManager = AppUpdateManager(application)
    private val diagnosticsEngine = SystemDiagnosticsEngine(application)
    private val securityScanner = SmartSecurityScanner(application)
    private val ownerSecurityManager = OwnerSecurityManager(application)
    private val emergencyManager = EmergencyManager(application)
    private val smartHomeClient = HomeAssistantClient()
    private val vidIqStore = VidIqTokenStore(application)
    private val vidIqMcp = VidIqMcpClient()

    private var lastInputWasVoice = false
    private var followUpListening = false

    private val voiceManager = VoiceAssistantManager(
        context = application,
        onRecognizedText = { transcript ->
            followUpListening = false
            lastInputWasVoice = true
            submitUserMessage(transcript)
        },
        onVoiceError = { errorText ->
            // Silence after an automatic follow-up is normal, not an error.
            if (followUpListening) followUpListening = false else showBanner(errorText)
        },
        dynamicTtsProvider = { text, languageCode ->
            apiClient.synthesizeSpeech(
                workerBaseUrl = _uiState.value.settings.workerUrl,
                text = text,
                languageCode = languageCode,
                voiceStyle = _uiState.value.activeVoiceStyle.apiValue
            )
        },
        isDynamicTtsAvailable = {
            // Try Worker POST /tts when online unless /health explicitly confirmed /tts is absent or unconfigured.
            phoneControl.getNetworkStatus().second && _uiState.value.workerTtsConfigured != false
        },
        dynamicTtsStyledProvider = { text, languageCode, style ->
            apiClient.synthesizeSpeech(
                workerBaseUrl = _uiState.value.settings.workerUrl,
                text = text,
                languageCode = languageCode,
                voiceStyle = style
            )
        }
    )

    private val _uiState = MutableStateFlow(JarvisUiState())
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private var lastFailedPrompt: String? = null
    private var pendingCommandAfterPermission: ParsedCommand? = null
    private var lastHealthStatus: HealthStatus = HealthStatus(reachable = false)
    private var lastDetectedConversationLanguage: VoiceLanguage? = null

    init {
        ReminderScheduler.ensureNotificationChannel(application)
        playLaunchGreetingOnce()
        voiceManager.setDynamicUnavailableReasonProvider {
            val s = _uiState.value
            when {
                !phoneControl.getNetworkStatus().second ->
                    "You are offline — using Android TTS fallback instead of ElevenLabs."
                s.workerIsLegacyHealth ->
                    "Your live Cloudflare Worker is running an older script without /tts — deploy worker/index.js for ElevenLabs voice. Using Android TTS fallback."
                s.workerTtsConfigured == false ->
                    "ElevenLabs TTS secrets (ELEVENLABS_API_KEY / ELEVENLABS_VOICE_ID) aren't configured on your Cloudflare Worker yet — using Android TTS fallback."
                else ->
                    "ElevenLabs dynamic TTS is currently unavailable — using Android TTS fallback."
            }
        }
        loadInitialState()
        observeVoiceFlows()
        observeContinuousService()
        refreshDeviceInfo()
        loadInstalledApps()
        pingBackendHealth()
        startProactiveAlerts()
    }

    private fun loadInitialState() {
        val settings = runCatching { repo.loadSettings() }.getOrElse { AppSettings() }
        runCatching {
            voiceManager.configureVoice(
                language = settings.voiceLanguage,
                rate = settings.speechSpeed,
                pitch = settings.speechPitch,
                useCustomVoice = settings.customVoiceEnabled
            )
        }

        val savedSessions = runCatching { repo.loadSessions() }.getOrElse { emptyList() }
        val initialSession = savedSessions.firstOrNull() ?: createWelcomeSession()
        val allSessions = if (savedSessions.isEmpty()) listOf(initialSession) else savedSessions

        val memories = runCatching { repo.loadMemories() }.getOrElse { emptyList() }
        val reminders = runCatching { repo.loadReminders() }.getOrElse { emptyList() }

        val (vName, vCode) = runCatching { updateManager.getInstalledVersionInfo() }.getOrElse { "2.1" to 3 }
        val certShort = runCatching {
            AppUpdateManager.formatCertFingerprintShort(updateManager.getInstalledCertSha256())
        }.getOrElse { "Unavailable" }
        val torchBrightness = runCatching { phoneControl.supportsTorchBrightness() }.getOrElse { false }
        val mediaVolume = runCatching { phoneControl.getMediaVolumePercent() }.getOrElse { 50 }
        val batteryIgnored = runCatching { phoneControl.isIgnoringBatteryOptimizations() }.getOrElse { true }
        val hardwareEncrypted = runCatching { repo.isEncryptionHardwareBacked }.getOrElse { false }
        val canInstall = runCatching { updateManager.canRequestPackageInstalls() }.getOrElse { false }

        val savedStyleName = runCatching { repo.loadVoiceStyleName() }.getOrElse { VoiceStyle.PROFESSIONAL.name }
        val savedStyle = VoiceStyle.entries.firstOrNull { it.name == savedStyleName } ?: VoiceStyle.PROFESSIONAL
        val autoTone = runCatching { repo.loadAutoToneEnabled() }.getOrElse { true }
        runCatching { voiceManager.setVoiceStyle(savedStyle, autoTone) }

        val ownerConfig = runCatching { ownerSecurityManager.loadConfig() }.getOrElse { OwnerSecurityConfig() }
        val bioCap = runCatching { ownerSecurityManager.checkBiometricCapability() }.getOrElse { BiometricCapability.UNAVAILABLE }
        val contacts = runCatching { emergencyManager.loadTrustedContacts() }.getOrElse { emptyList() }
        val shUrl = runCatching { repo.loadSmartHomeUrl() }.getOrElse { "" }
        val shToken = runCatching { repo.loadSmartHomeToken() }.getOrElse { "" }
        val city = runCatching { repo.loadWeatherCity() }.getOrElse { "" }
        val ytStatus = runCatching { YouTubeChannelBridge.checkStatus(getApplication()) }.getOrNull()
        val app = getApplication<Application>()
        val hudPrefs = app.getSharedPreferences("jarvis_futuristic_prefs", android.content.Context.MODE_PRIVATE)
        val palette = AvatarPalette.entries.firstOrNull { it.name == hudPrefs.getString("palette", null) } ?: AvatarPalette.ARC_CYAN
        val detail = AvatarDetail.entries.firstOrNull { it.name == hudPrefs.getString("detail", null) } ?: AvatarDetail.HIGH_GLOW
        val gConfig = runCatching { GestureControlEngine.loadConfig(app) }.getOrElse { GestureConfig() }
        val aPrefs = runCatching { TacticalAlertManager.loadPrefs(app) }.getOrElse { AlertPreferences() }
        val savedInventions = runCatching { InventionRepository.loadAll(app) }.getOrElse { emptyList() }

        _uiState.update {
            it.copy(
                settings = settings,
                sessions = allSessions,
                activeSessionId = initialSession.id,
                messages = initialSession.messages,
                memories = memories,
                reminders = reminders,
                torchBrightnessSupported = torchBrightness,
                mediaVolumePercent = mediaVolume,
                batteryOptimizationIgnored = batteryIgnored,
                isHardwareEncrypted = hardwareEncrypted,
                installedVersionName = vName,
                installedVersionCode = vCode,
                installedCertSha256Short = certShort,
                canInstallUnknownApps = canInstall,
                activeVoiceStyle = savedStyle,
                autoToneEnabled = autoTone,
                ownerSecurityConfig = ownerConfig,
                biometricCapability = bioCap,
                trustedContacts = contacts,
                smartHomeConfig = SmartHomeConfig(serverUrl = shUrl, hasToken = shToken.isNotBlank()),
                weatherCity = city,
                avatarPalette = palette,
                avatarDetail = detail,
                gestureConfig = gConfig,
                alertPrefs = aPrefs,
                inventionProjects = savedInventions,
                youTubeBridgeStatus = ytStatus,
                vidIqSession = VidIqSessionStatus(
                    authMode = vidIqStore.loadAuthMode(),
                    sessionId = vidIqStore.loadSessionId(),
                    connectionState = VidIqConnectionState.DISCONNECTED
                )
            )
        }
        // Only mark vidIQ connected after a live MCP handshake succeeds
        if (vidIqStore.loadActiveBearerToken() != null) {
            syncVidIqMcpTools(silent = true)
        }
    }

    private fun createWelcomeSession(): ConversationSession {
        return ConversationSession(
            title = "JARVIS Core Session",
            messages = listOf(
                ChatMessage(
                    role = ChatRole.ASSISTANT,
                    content = CustomVoiceCatalog.WELCOME_TRANSCRIPT,
                    audioClipKey = CustomVoiceCatalog.WELCOME_CLIP_KEY
                )
            )
        )
    }

    private fun observeVoiceFlows() {
        viewModelScope.launch {
            voiceManager.isListening.collect { listening ->
                ContinuousListeningService.notifyManualMicActive(listening)
                _uiState.update { it.copy(isListening = listening, status = computeStatus(it.copy(isListening = listening))) }
            }
        }
        viewModelScope.launch {
            voiceManager.isSpeaking.collect { speaking ->
                ContinuousListeningService.notifyTtsSpeaking(speaking)
                if (!speaking && lastInputWasVoice) scheduleFollowUpListening()
                _uiState.update { it.copy(isSpeaking = speaking, status = computeStatus(it.copy(isSpeaking = speaking))) }
            }
        }
        viewModelScope.launch {
            voiceManager.partialTranscript.collect { partial ->
                _uiState.update { it.copy(partialTranscript = partial) }
            }
        }
        viewModelScope.launch {
            voiceManager.audioLevel.collect { level ->
                _uiState.update { it.copy(audioLevel = level) }
            }
        }
        viewModelScope.launch {
            voiceManager.speechLipFrame.collect { lipFrame ->
                _uiState.update { it.copy(speechLipFrame = lipFrame) }
            }
        }
        viewModelScope.launch {
            voiceManager.ttsAvailabilityNote.collect { note ->
                _uiState.update { it.copy(ttsNote = note) }
            }
        }
        viewModelScope.launch {
            voiceManager.lastVoiceTestResult.collect { result ->
                _uiState.update { it.copy(lastVoiceTestResult = result) }
            }
        }
        viewModelScope.launch {
            voiceManager.activeSource.collect { source ->
                _uiState.update { it.copy(activeVoiceSource = source) }
            }
        }
        viewModelScope.launch {
            voiceManager.activeMessageId.collect { msgId ->
                _uiState.update { it.copy(activeAudioMessageId = msgId) }
            }
        }
        viewModelScope.launch {
            voiceManager.hasReplayableAudio.collect { canReplay ->
                _uiState.update { it.copy(hasReplayableAudio = canReplay) }
            }
        }
        viewModelScope.launch {
            voiceManager.isSynthesizing.collect { synthesizing ->
                _uiState.update { it.copy(isSynthesizingVoice = synthesizing) }
            }
        }
    }

    private fun observeContinuousService() {
        viewModelScope.launch {
            ContinuousListeningService.isRunning.collect { running ->
                _uiState.update { it.copy(continuousServiceRunning = running) }
            }
        }
        viewModelScope.launch {
            ContinuousListeningService.isAwakeForCommand.collect { awake ->
                _uiState.update {
                    it.copy(
                        wakeWordAwake = awake,
                        wakePulseAtMillis = if (awake && !it.wakeWordAwake) System.currentTimeMillis() else it.wakePulseAtMillis
                    )
                }
            }
        }
        viewModelScope.launch {
            ContinuousListeningService.listeningState.collect { lState ->
                _uiState.update { it.copy(listeningState = lState) }
            }
        }
        viewModelScope.launch {
            ContinuousListeningService.engineMode.collect { mode ->
                _uiState.update { it.copy(listeningEngineMode = mode) }
            }
        }
        viewModelScope.launch {
            ContinuousListeningService.lastError.collect { errorMsg ->
                if (!errorMsg.isNullOrBlank()) {
                    showBanner(errorMsg)
                    ContinuousListeningService.clearLastError()
                }
            }
        }
        viewModelScope.launch {
            ContinuousListeningService.wakeTriggered.collect {
                stopSpeaking()
                _uiState.update { it.copy(wakePulseAtMillis = System.currentTimeMillis()) }
                showBanner("Wake word \"Jarvis\" detected — listening for your command…")
            }
        }
        viewModelScope.launch {
            ContinuousListeningService.recognizedCommands.collect { command ->
                submitUserMessage(command)
            }
        }
        viewModelScope.launch {
            // Command that was waiting in a tap-to-run notification; runs now that the UI is visible.
            PendingVoiceCommand.command.collect { command ->
                if (!command.isNullOrBlank()) {
                    PendingVoiceCommand.consume()
                    submitUserMessage(command)
                }
            }
        }
    }

    // region Conversation, alerts and notifications

    /** Without hands-free: reopen the mic once after JARVIS finishes answering a spoken question. */
    private fun scheduleFollowUpListening() {
        lastInputWasVoice = false
        if (!VoicePreferences.continuousConversation(getApplication())) return
        viewModelScope.launch {
            delay(700)
            val s = _uiState.value
            if (!s.continuousServiceRunning && !s.isSpeaking && !s.isListening && !s.isProcessing &&
                s.pendingConfirmation == null && AppForegroundTracker.isForeground.value
            ) {
                followUpListening = true
                startVoiceListening()
            }
        }
    }

    private fun startProactiveAlerts() {
        viewModelScope.launch {
            val announced = mutableSetOf<String>()
            delay(20_000)
            while (true) {
                val s = _uiState.value
                if (s.alertPrefs.redAlertModeEnabled) {
                    val app = getApplication<Application>()
                    val snapshot = withContext(Dispatchers.IO) { runCatching { ExtendedHardwareMonitor.capture(app) }.getOrNull() }
                    if (snapshot != null) {
                        val alerts = TacticalAlertManager.evaluateSystemAlerts(snapshot, s.backendReachable, 0, 0, s.alertPrefs)
                        // A cleared condition may warn again the next time it happens.
                        announced.retainAll(alerts.map { it.id }.toSet())
                        val fresh = alerts.firstOrNull { it.severity != TacticalAlertSeverity.INFO && it.id !in announced }
                        val busy = s.isListening || s.isSpeaking || s.isProcessing ||
                            ContinuousListeningService.isAwakeForCommand.value
                        if (fresh != null && !busy) {
                            announced += fresh.id
                            TacticalAlertManager.postSystemNotificationIfAllowed(app, fresh)
                            showBanner("${fresh.title}: ${fresh.message}")
                            if (s.settings.voiceOutputEnabled) {
                                voiceManager.speak(
                                    text = "Sir, alert. ${fresh.title}.",
                                    language = s.settings.voiceLanguage,
                                    allowLocalClipMatch = false
                                )
                            }
                        }
                    }
                }
                delay(60_000)
            }
        }
    }

    /** Message text is spoken only; it is not stored in chat history or sent to the AI. */
    private suspend fun navigatePhone(action: NavigationAction) {
        when (val outcome = JarvisControlService.verifiedNavigate(action)) {
            is ActionOutcome.Verified -> appendAssistantReply(outcome.message)
            is ActionOutcome.Unverified -> appendAssistantReply(outcome.message)
            is ActionOutcome.Failed -> if (JarvisControlService.isEnabled) {
                appendAssistantReply(outcome.message, isError = true)
            } else {
                appendAssistantReply("Pehle Accessibility mein JARVIS ko on karein, phir dobara kahein.")
                JarvisControlService.openSettings(getApplication())
            }
        }
    }

    private fun appendActionOutcome(outcome: ActionOutcome) {
        when (outcome) {
            is ActionOutcome.Verified -> appendAssistantReply(outcome.message)
            is ActionOutcome.Unverified -> appendAssistantReply(outcome.message)
            is ActionOutcome.Failed -> appendAssistantReply(outcome.message, isError = true)
        }
    }

    /** Commands that wait on the screen or the media player, so they must finish before the next step. */
    private fun isAsyncCommand(command: ParsedCommand): Boolean = when (command) {
        is ParsedCommand.MediaControl,
        is ParsedCommand.SeekMedia,
        is ParsedCommand.ReplayMedia,
        is ParsedCommand.Navigate,
        is ParsedCommand.TapOnScreen,
        is ParsedCommand.LongPressOnScreen,
        is ParsedCommand.DragOnScreen,
        is ParsedCommand.TypeOnScreen,
        is ParsedCommand.SearchInCurrentApp -> true
        else -> false
    }

    /** Runs a verified screen or media action. Each result is checked, and the reply says what was confirmed. */
    private suspend fun handleAsyncCommand(command: ParsedCommand) {
        when (command) {
            is ParsedCommand.MediaControl -> {
                val outcome = mediaTransport.control(command.action)
                if (outcome.fallbackToKeys) {
                    handleActionResult(phoneControl.dispatchMediaAction(command.action))
                } else {
                    appendAssistantReply(outcome.message, isError = !outcome.succeeded)
                }
            }
            is ParsedCommand.SeekMedia -> {
                val outcome = mediaTransport.seekRelative(command.seconds, command.forward)
                if (outcome.fallbackToKeys) {
                    handleActionResult(phoneControl.seekMedia(command.seconds, command.forward))
                } else {
                    appendAssistantReply(outcome.message, isError = !outcome.succeeded)
                }
            }
            is ParsedCommand.ReplayMedia -> {
                val outcome = mediaTransport.replay()
                if (outcome.fallbackToKeys) {
                    appendAssistantReply(
                        "Replay needs JARVIS notification access so I can reach the music player. Enable it in settings and try again.",
                        isError = true
                    )
                } else {
                    appendAssistantReply(outcome.message, isError = !outcome.succeeded)
                }
            }
            is ParsedCommand.Navigate -> navigatePhone(command.action)
            is ParsedCommand.TapOnScreen -> appendActionOutcome(JarvisControlService.verifiedClick(command.label))
            is ParsedCommand.LongPressOnScreen -> appendActionOutcome(JarvisControlService.verifiedLongPress(command.label))
            is ParsedCommand.DragOnScreen -> appendActionOutcome(JarvisControlService.verifiedDrag(command.fromX, command.fromY, command.toX, command.toY))
            is ParsedCommand.TypeOnScreen -> appendActionOutcome(JarvisControlService.verifiedType(command.text))
            is ParsedCommand.SearchInCurrentApp -> appendActionOutcome(JarvisControlService.verifiedType(command.query))
            else -> handleParsedCommand(command)
        }
    }

    private fun readNotificationsAloud(appName: String?) {
        val app = getApplication<Application>()
        if (!JarvisNotificationListener.hasAccess(app)) {
            appendAssistantReply("Pehle JARVIS ko Notification access dein, phir dobara kahein.")
            JarvisNotificationListener.openAccessSettings(app)
            return
        }
        val items = JarvisNotificationListener.readRecent(app, appName = appName)
        when {
            items == null -> appendAssistantReply("Notification access abhi connect nahi hua. Ek baar access off karke dobara on karein.")
            items.isEmpty() -> appendAssistantReply(
                if (appName == null) "Koi nayi notification nahi hai." else "$appName ki koi nayi notification nahi hai."
            )
            else -> {
                appendAssistantReply("${items.size} notifications sunata hoon.", speak = false)
                if (_uiState.value.settings.voiceOutputEnabled) {
                    val text = items.joinToString(". ")
                    voiceManager.speak(
                        text = text,
                        language = LanguageDetector.detect(text) ?: _uiState.value.settings.voiceLanguage,
                        allowLocalClipMatch = false
                    )
                } else {
                    showBanner(items.first())
                }
            }
        }
    }
    // endregion

    private fun computeStatus(state: JarvisUiState): AssistantStatus = when {
        state.isListening -> AssistantStatus.LISTENING
        state.isProcessing -> AssistantStatus.PROCESSING
        state.isSpeaking -> AssistantStatus.SPEAKING
        !state.backendReachable && state.deviceInfo?.isOnline == false -> AssistantStatus.OFFLINE
        !state.backendReachable -> AssistantStatus.ERROR
        // Hands-free idle: steady standby label instead of flipping to "ONLINE" between recognizer restarts.
        state.continuousServiceRunning -> AssistantStatus.STANDBY
        else -> AssistantStatus.ONLINE
    }

    /** Shows the cinematic AI face home (used when returning from Chat or another tab). */
    fun showFaceHome() {
        _uiState.update { it.copy(faceHomeVisible = true, selectedTab = JarvisTab.CHAT) }
    }

    /**
     * Speaks "Welcome back, Boss." once per cold app start through the existing voice system.
     * The gate lives in the process, so returning to the home screen never repeats it.
     */
    private fun playLaunchGreetingOnce() {
        if (!LaunchGreetingGate.tryClaim()) return
        viewModelScope.launch {
            // Let the first frame and the voice service settle before speaking.
            kotlinx.coroutines.delay(900)
            val settings = _uiState.value.settings
            if (!settings.voiceOutputEnabled) return@launch
            val text = LaunchGreetingGate.GREETING_TEXT
            val cached = LaunchGreetingGate.cacheFile(getApplication<Application>())

            // 1. Saved copy from an earlier launch: play it, no cloud call.
            if (cached.exists() && cached.length() > 0L) {
                voiceManager.playCachedAudioFile(cached, text)
                return@launch
            }

            // 2. Cloud skipped (offline, not configured, or a recent failure is cooling down):
            //    on-device Android TTS speaks it, with no cloud call.
            val online = phoneControl.getNetworkStatus().second
            if (!online ||
                _uiState.value.workerTtsConfigured == false ||
                !LaunchGreetingGate.cloudRetryAllowed(getApplication<Application>())
            ) {
                voiceManager.speakWithSystemTtsOnly(text)
                return@launch
            }

            // 3. First launch: synthesize once through the Worker, save it, then play it.
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                apiClient.synthesizeSpeech(
                    workerBaseUrl = settings.workerUrl,
                    text = text,
                    languageCode = com.jarvis.assistant.data.model.VoiceLanguage.EN_US.code
                )
            }
            when (result) {
                is TtsResult.Success -> {
                    if (result.voiceSource == "elevenlabs-dynamic") {
                        // Saved for later launches, so ElevenLabs is called once per install, not per launch.
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            cached.parentFile?.mkdirs()
                            val tmp = java.io.File(cached.parentFile, cached.name + ".tmp")
                            tmp.writeBytes(result.audioBytes)
                            tmp.renameTo(cached)
                        }
                        voiceManager.playCachedAudioFile(cached, text)
                    } else {
                        // The Worker answered with its fallback voice (ElevenLabs failed, usually quota).
                        // Play it once, do not save it, and start the cooldown so launches do not keep
                        // calling the cloud for the fallback voice.
                        LaunchGreetingGate.markCloudFailed(getApplication<Application>(), quotaExceeded = true)
                        val temp = java.io.File(getApplication<Application>().cacheDir, "jarvis_tts_greeting_fallback.mp3")
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            temp.writeBytes(result.audioBytes)
                        }
                        voiceManager.playCachedAudioFile(temp, text)
                    }
                }
                is TtsResult.Error -> {
                    // Remember the failure so the next launches do not call the paid API again straight away
                    // (a quota error waits a day). Speak now with on-device Android TTS, one call only.
                    LaunchGreetingGate.markCloudFailed(
                        getApplication<Application>(),
                        quotaExceeded = LaunchGreetingGate.isQuotaError(result.message)
                    )
                    voiceManager.speakWithSystemTtsOnly(text)
                }
            }
        }
    }

    fun selectTab(tab: JarvisTab) {
        _uiState.update { it.copy(selectedTab = tab, faceHomeVisible = false) }
        if (tab == JarvisTab.CONTROLS) {
            refreshDeviceInfo()
            loadInstalledApps()
            _uiState.update { it.copy(mediaVolumePercent = phoneControl.getMediaVolumePercent()) }
        }
    }

    fun setHistorySheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showHistorySheet = visible) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun showBanner(message: String) {
        _uiState.update { it.copy(bannerMessage = message) }
    }

    // region Voice Controls
    fun startVoiceListening() {
        voiceManager.startListening(_uiState.value.settings.voiceLanguage)
    }

    fun stopVoiceListening() {
        voiceManager.stopListening()
    }

    fun stopSpeaking() {
        lastInputWasVoice = false
        voiceManager.stopSpeaking()
    }

    fun speakMessage(message: ChatMessage) {
        voiceManager.speak(
            text = message.content,
            language = _uiState.value.settings.voiceLanguage,
            messageId = message.id,
            clipKey = message.audioClipKey,
            notifyFallback = true
        )
    }

    fun playPrimaryVoiceClip() {
        val welcome = _uiState.value.messages.firstOrNull {
            it.audioClipKey == CustomVoiceCatalog.WELCOME_CLIP_KEY
        }
        if (welcome != null) {
            speakMessage(welcome)
        } else {
            voiceManager.playCustomClip(
                rawResId = CustomVoiceCatalog.welcomeClip.rawResId,
                labelText = CustomVoiceCatalog.WELCOME_TRANSCRIPT
            )
        }
    }

    fun replayLastAudio() {
        voiceManager.replayLast()
    }

    fun toggleContinuousListening(enable: Boolean) {
        val context = getApplication<Application>()
        if (enable) {
            val s = _uiState.value.settings
            val sttTag = LanguageDetector.speechRecognizerTag(s.voiceLanguage, lastDetectedConversationLanguage)
            ContinuousListeningService.start(
                context = context,
                languageCode = sttTag,
                wakeWordEnabled = s.wakeWordEnabled,
                soundFeedbackEnabled = s.wakeSoundFeedbackEnabled
            )
            updateSettings { it.copy(continuousListeningEnabled = true) }
            showBanner("Hands-Free Mode started with a visible microphone notification.")
            if (!android.provider.Settings.canDrawOverlays(context)) {
                // Needed so voice commands open YouTube/apps directly while JARVIS is in the background.
                val overlayIntent = android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:${context.packageName}")
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(overlayIntent) }
                showBanner("Ek baar 'Display over other apps' ON karein, phir commands seedha chalenge.")
            }
        } else {
            ContinuousListeningService.stop(context)
            updateSettings { it.copy(continuousListeningEnabled = false) }
            showBanner("Hands-Free Mode stopped.")
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        updateSettings { it.copy(wakeWordEnabled = enabled) }
        showBanner(
            if (enabled) "Wake word \"Jarvis\" detection enabled."
            else "Wake word detection paused."
        )
    }

    fun setWakeSoundFeedbackEnabled(enabled: Boolean) {
        updateSettings { it.copy(wakeSoundFeedbackEnabled = enabled) }
        showBanner(
            if (enabled) "Single wake confirmation chime enabled."
            else "Silent wake activation enabled."
        )
    }

    fun restartListeningService() {
        val context = getApplication<Application>()
        val s = _uiState.value.settings
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            showBanner("Grant Microphone permission first to restart Hands-Free Mode.")
            return
        }
        val sttTag = LanguageDetector.speechRecognizerTag(s.voiceLanguage, lastDetectedConversationLanguage)
        ContinuousListeningService.restart(
            context = context,
            languageCode = sttTag,
            wakeWordEnabled = s.wakeWordEnabled,
            soundFeedbackEnabled = s.wakeSoundFeedbackEnabled
        )
        updateSettings { it.copy(continuousListeningEnabled = true) }
        showBanner("Restarting Hands-Free listening service…")
    }
    // endregion

    // region Chat & Sessions
    fun startNewSession() {
        val session = createWelcomeSession()
        val updated = listOf(session) + _uiState.value.sessions
        repo.saveSessions(updated)
        _uiState.update {
            it.copy(
                sessions = updated,
                activeSessionId = session.id,
                messages = session.messages,
                showHistorySheet = false,
                selectedTab = JarvisTab.CHAT
            )
        }
    }

    fun selectSession(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        _uiState.update {
            it.copy(
                activeSessionId = target.id,
                messages = target.messages,
                showHistorySheet = false,
                selectedTab = JarvisTab.CHAT
            )
        }
    }

    fun deleteSession(sessionId: String) {
        val remaining = _uiState.value.sessions.filterNot { it.id == sessionId }
        val nextSessions = remaining.ifEmpty { listOf(createWelcomeSession()) }
        val active = if (_uiState.value.activeSessionId == sessionId) nextSessions.first()
        else nextSessions.firstOrNull { it.id == _uiState.value.activeSessionId } ?: nextSessions.first()
        repo.saveSessions(nextSessions)
        _uiState.update {
            it.copy(sessions = nextSessions, activeSessionId = active.id, messages = active.messages)
        }
    }

    fun retryLastMessage() {
        val prompt = lastFailedPrompt ?: return
        submitUserMessage(prompt, skipUserEcho = true)
    }

    fun submitUserMessage(rawText: String, skipUserEcho: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        // Visual Intelligence: "visual story <topic>" builds scene cards instead of a normal reply.
        SceneScriptParser.topicFrom(text)?.let { topic ->
            startVisualStory(topic)
            return
        }

        val selectedLang = _uiState.value.settings.voiceLanguage
        val resolvedLang = LanguageDetector.resolveConversationLanguage(
            selected = selectedLang,
            inputText = text,
            previousDetected = lastDetectedConversationLanguage
        )
        lastDetectedConversationLanguage = resolvedLang
        voiceManager.setLastDetectedLanguage(resolvedLang)

        if (!skipUserEcho) {
            appendMessage(ChatMessage(role = ChatRole.USER, content = text))
        }

        _uiState.update {
            it.copy(neuralStage = NeuralStage.PARSING, neuralRouteLabel = "Local parser & intent router", neuralLastError = null)
        }

        // Voice stop cancels queued mission steps before a new command can be planned.
        val isMissionStop = text.contains("mission", true) &&
            MissionCommandParser.parse(text) == MissionFollowUp.CANCEL
        if (text.equals("jarvis stop", true) || text.equals("stop automation", true) || isMissionStop) {
            val wasRunning = isMissionRunning()
            if (wasRunning) cancelActiveMission()
            routerJob?.cancel()
            routerJob = null
            screenAgentJob?.cancel()
            screenAgentJob = null
            stopSpeaking()
            if (isMissionStop && !wasRunning) {
                appendAssistantReply("No mission is running right now.", speak = false)
                return
            }
            appendAssistantReply("Stop command received. Active automation is being cancelled; an action already handed to another app may finish.", speak = false)
            return
        }

        // Follow-ups for an active mission ("Continue", "Skip this step", "Cancel mission") are mission
        // control, not new commands, so they are routed before the planner sees them.
        if (isMissionRunning()) {
            when (MissionCommandParser.parse(text)) {
                MissionFollowUp.CONTINUE -> { continueMission(); return }
                MissionFollowUp.SKIP_STEP -> { skipCurrentMissionStep(); return }
                MissionFollowUp.CANCEL -> { cancelActiveMission(); return }
                null -> Unit
            }
        }

        // Several actions in one sentence: run them as an ordered plan with one honest report.
        val plan = CommandPlanner.plan(text)
        if (plan != null) {
            _uiState.update { it.copy(neuralStage = NeuralStage.RESPONDING, neuralRouteLabel = "Multi-task planner") }
            executePlan(text, plan)
            return
        }

        // First try deterministic local command parser for instant, accurate phone controls
        val command = NaturalCommandParser.parse(text)
        if (command !is ParsedCommand.None) {
            _uiState.update { it.copy(neuralStage = NeuralStage.RESPONDING, neuralRouteLabel = "Local phone control") }
            handleParsedCommand(command)
            return
        }

        // Phone-like requests go to the AI intent router first, so mixed Urdu / Roman Urdu / English wording is understood.
        if (IntentRouter.isCandidate(text)) {
            routeWithIntentAi(text)
            return
        }
        routeAfterLocalCommands(text)
    }

    /** Everything after local phone commands: live intel, screen agent, then chat. */
    private fun routeAfterLocalCommands(text: String) {
        if (handleLiveIntent(text)) return

        // Nothing local matched and Accessibility is on: let the screen agent try to operate the phone.
        // If the AI says it is only a conversation, the normal chat path below answers it.
        if (JarvisControlService.isEnabled && looksLikePhoneAction(text)) {
            _uiState.update { it.copy(neuralStage = NeuralStage.REASONING, neuralRouteLabel = "Screen agent") }
            screenAgentJob = viewModelScope.launch {
                val handled = runScreenAgent(text)
                if (!handled) sendToAiBackend(text)
            }
            return
        }

        // Otherwise forward to Cloudflare Worker AI backend (Groq primary / Gemini fallback) with approved memory
        sendToAiBackend(text)
    }

    /** Live news, prices, sports and weather go to the real Worker /intel. Returns true when it handled the text. */
    private fun handleLiveIntent(text: String): Boolean {
        if (!LiveIntelDetector.isLiveIntelQuery(text)) return false
        if (LiveIntelDetector.isWeatherQuery(text)) {
            val city = LiveIntelDetector.extractWeatherCity(text) ?: _uiState.value.weatherCity.trim()
            if (city.isNotEmpty()) {
                fetchLiveWeather(city)
                return true
            }
        }
        runLiveWebSearch(text)
        return true
    }

    /**
     * Asks the AI backend once what the user means, then runs the matching existing action.
     * A new router request cancels the previous router request, so two messages never run two routes.
     * If the router fails or gives no usable intent, the request goes to the safe chat fallback.
     * It never starts the screen agent on its own, so a backend error cannot make the phone act.
     */
    private fun routeWithIntentAi(text: String) {
        routerJob?.cancel()
        _uiState.update { it.copy(neuralStage = NeuralStage.REASONING, neuralRouteLabel = "Intent router") }
        val workerUrl = _uiState.value.settings.workerUrl
        val screen = if (JarvisControlService.isEnabled) JarvisControlService.readVisibleScreen() else emptyList()
        routerJob = viewModelScope.launch {
            val reply = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                apiClient.sendChat(
                    workerUrl,
                    listOf(ChatMessage(role = ChatRole.USER, content = IntentRouter.prompt(text, screen, lastYouTubeQuery)))
                )
            }
            val intent = (reply as? ApiResult.Success)?.let { IntentRouter.parse(it.reply) }
            if (intent == null) {
                android.util.Log.d(IntentRouter.LOG_TAG, "action=none route=fallback")
                if (!handleLiveIntent(text)) sendToAiBackend(text)
                return@launch
            }
            val routed = IntentRouter.route(intent)
            android.util.Log.d(IntentRouter.LOG_TAG, IntentRouter.logLine(intent, routed))
            when (routed) {
                is IntentRouter.Routed.Command -> {
                    _uiState.update { it.copy(neuralStage = NeuralStage.RESPONDING, neuralRouteLabel = "Intent router") }
                    handleParsedCommand(routed.command)
                }
                IntentRouter.Routed.ScreenAgent -> {
                    if (JarvisControlService.isEnabled) {
                        screenAgentJob?.cancel()
                        screenAgentJob = viewModelScope.launch {
                            if (!runScreenAgent(text)) sendToAiBackend(text)
                        }
                    } else {
                        sendToAiBackend(text)
                    }
                }
                IntentRouter.Routed.Chat -> sendToAiBackend(text)
            }
        }
    }

    /** True for "ye gaana play karo" with no song named and no video on screen or in the last search. */
    private fun isBlankDeicticWithoutContext(command: ParsedCommand.PlayOnYouTube): Boolean {
        if (command.mode != com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO) return false
        if (command.query.isNotBlank() || command.videoId != null) return false
        if (!lastYouTubeQuery.isNullOrBlank()) return false
        return _uiState.value.messages.asReversed().take(6)
            .none { NaturalCommandParser.extractYouTubeVideoId(it.content) != null }
    }

    /** Cheap gate so that plain conversation does not trigger a screen-agent AI call. */
    private fun looksLikePhoneAction(text: String): Boolean =
        Regex(
            "\\b(kholo|khol|open|tap|click|dabao|press|type|likho|scroll|search|dhoondo|play|chalao|" +
                "band|close|back|wapas|select|choose|turn|on|off|set|enable|disable|go)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(text)

    private fun PhoneActionResult.toOutcome(): ActionOutcome = when (this) {
        is PhoneActionResult.Success -> ActionOutcome.Verified(message)
        is PhoneActionResult.Failed -> ActionOutcome.Failed(message)
        is PhoneActionResult.NeedsPermission -> ActionOutcome.Failed(message)
        is PhoneActionResult.RequiresConfirmation -> ActionOutcome.Failed("This needs your confirmation first.")
    }

    /**
     * Reads the screen, asks the AI for one step, runs it, checks the result, and repeats.
     * Returns false when the AI says the message is only conversation. Stops at a sensitive step,
     * after repeated failures, at [ScreenAgentPlanner.MAX_STEPS], or when the user says "jarvis stop".
     */
    private suspend fun runScreenAgent(goal: String): Boolean {
        val workerUrl = _uiState.value.settings.workerUrl
        var lastResult: String? = null
        var failures = 0
        for (step in 1..ScreenAgentPlanner.MAX_STEPS) {
            val screen = JarvisControlService.readVisibleScreen()
            val prompt = ScreenAgentPlanner.prompt(goal, screen, lastResult, step)
            val reply = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                apiClient.sendChat(workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)))
            }
            val text = when (reply) {
                is ApiResult.Success -> reply.reply
                is ApiResult.Error -> {
                    appendAssistantReply(reply.message, isError = true)
                    return true
                }
            }
            val action = ScreenAgentPlanner.parse(text)
            if (action is AgentAction.Chat) {
                // Only a first-step "chat" means conversation; later it means the task is finished.
                if (step == 1) return false
                appendAssistantReply("Done.")
                return true
            }
            ScreenAgentPlanner.sensitiveReason(action)?.let { reason ->
                appendAssistantReply(
                    "I stopped before this step because $reason. Please do that step yourself.",
                    isError = true
                )
                return true
            }
            val outcome: ActionOutcome = when (action) {
                is AgentAction.Tap -> JarvisControlService.verifiedClick(action.label)
                is AgentAction.Type -> JarvisControlService.verifiedType(action.text)
                is AgentAction.Navigate -> JarvisControlService.verifiedNavigate(action.action)
                is AgentAction.OpenApp -> phoneControl.launchAppByQuery(action.name).toOutcome()
                is AgentAction.Done -> {
                    appendAssistantReply(action.message)
                    return true
                }
                is AgentAction.Chat -> return false
                is AgentAction.Unknown -> {
                    appendAssistantReply("I couldn't read the next step from the AI. Stopping here.", isError = true)
                    return true
                }
            }
            when (outcome) {
                is ActionOutcome.Verified -> { lastResult = "OK: ${outcome.message}"; failures = 0 }
                is ActionOutcome.Unverified -> { lastResult = "UNCLEAR: ${outcome.message}"; failures++ }
                is ActionOutcome.Failed -> { lastResult = "FAILED: ${outcome.message}"; failures++ }
            }
            if (failures >= ScreenAgentPlanner.MAX_CONSECUTIVE_FAILURES) {
                appendAssistantReply("I couldn't finish this. Last result: ${lastResult.orEmpty()}", isError = true)
                return true
            }
        }
        appendAssistantReply("I stopped after ${ScreenAgentPlanner.MAX_STEPS} steps without finishing.", isError = true)
        return true
    }

    /** While a plan step runs, its reply is collected here instead of being posted separately. */
    private var replyCollector: MutableList<Pair<String, Boolean>>? = null

    // ---- Mission control (FRIDAY): follow-ups, approval pauses and cancellation ----
    // These reuse the existing executePlan steps. No second executor is created.
    private val missionSkipRequests = mutableSetOf<Int>()
    private var missionCurrentIndex = -1
    private var missionDecision: CompletableDeferred<MissionFollowUp>? = null
    private var missionJob: Job? = null

    // ---- Ghost Operator v2: last search for "repeat", and exact media transport ----
    private var lastSearchQuery: String? = null
    private var lastYouTubeQuery: String? = null
    private var screenAgentJob: Job? = null
    private var routerJob: Job? = null
    private val mediaTransport by lazy { MediaTransport(getApplication<Application>()) }

    fun isMissionRunning(): Boolean = missionJob?.isActive == true

    /** Approves a sensitive step that is waiting for approval. Otherwise reports the real state. */
    fun continueMission() {
        val waiting = missionDecision
        when {
            waiting != null && waiting.isActive -> {
                waiting.complete(MissionFollowUp.CONTINUE)
                appendAssistantReply("Continuing the mission.")
            }
            isMissionRunning() -> appendAssistantReply("Nothing is waiting for approval. The mission is already running.")
            else -> appendAssistantReply("There is no active mission to continue.")
        }
    }

    /**
     * Skips the step that is waiting for approval. If a step is already running it cannot be
     * interrupted safely, so the next pending step is skipped instead, and the reply says so.
     */
    fun skipCurrentMissionStep() {
        val waiting = missionDecision
        if (waiting != null && waiting.isActive) {
            waiting.complete(MissionFollowUp.SKIP_STEP)
            appendAssistantReply("Skipping this step.")
            return
        }
        if (!isMissionRunning()) {
            appendAssistantReply("There is no active mission.")
            return
        }
        val nextIndex = missionCurrentIndex + 1
        val next = _uiState.value.activeMission?.steps?.getOrNull(nextIndex)
        if (next == null) {
            appendAssistantReply("The current step is already running and cannot be interrupted safely. It will finish.")
            return
        }
        missionSkipRequests += nextIndex
        appendAssistantReply("The current step will finish. The next step, \"${next.title}\", will be skipped.")
    }

    /** Cancels the active mission. Steps that have not started will not run. */
    fun cancelActiveMission() {
        if (!isMissionRunning()) {
            appendAssistantReply("There is no active mission to cancel.")
            return
        }
        missionJob?.cancel()
        appendAssistantReply("Cancelling the mission. A step that is already in progress may still finish.")
    }

    private fun finishCancelledMission() {
        missionDecision = null
        val current = _uiState.value.activeMission ?: return
        var mission = current
        current.steps.forEachIndexed { idx, step ->
            if (step.status == MissionStepStatus.PENDING ||
                step.status == MissionStepStatus.RUNNING ||
                step.status == MissionStepStatus.AWAITING_CONFIRMATION
            ) {
                mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.SKIPPED, "cancelled by you")
            }
        }
        val done = mission.steps.count { it.status == MissionStepStatus.COMPLETED }
        val failed = mission.steps.count { it.status == MissionStepStatus.FAILED }
        _uiState.update {
            it.copy(
                activeMission = mission,
                missionAwaitingApproval = false,
                missionHistory = (listOf(mission) + it.missionHistory).take(10)
            )
        }
        appendAssistantReply("Mission cancelled: $done done, $failed failed, ${mission.steps.size - done - failed} not run.")
    }

    /**
     * Runs on-screen actions first, then app launches, then the one action that needs a confirmation
     * dialog. Android only lets a background app open another app with "Display over other apps",
     * so without it only the first launch runs and the rest are reported as not done.
     */
    private fun executePlan(rawCommand: String, plan: List<PlannedStep>) {
        missionSkipRequests.clear()
        missionCurrentIndex = -1
        missionJob = viewModelScope.launch {
            try {
                runMissionSteps(rawCommand, plan)
            } catch (cancelled: CancellationException) {
                finishCancelledMission()
                throw cancelled
            }
        }
    }

    private suspend fun runMissionSteps(rawCommand: String, plan: List<PlannedStep>) {
            val canLaunchFromBackground = android.provider.Settings.canDrawOverlays(getApplication<Application>())
            // Preserve the order spoken by the user; do not reorder app launches and UI operations.
            val orderedPlan = plan
            var mission = MissionControlEngine.createMission(rawCommand, orderedPlan)
            _uiState.update { it.copy(activeMission = mission) }

            val report = mutableListOf<String>()
            var launches = 0
            var confirmationUsed = false

            orderedPlan.forEachIndexed { idx, step ->
                if (idx in missionSkipRequests) {
                    mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.SKIPPED, "skipped by you")
                    _uiState.update { it.copy(activeMission = mission) }
                    return@forEachIndexed
                }
                missionCurrentIndex = idx
                // Sensitive steps (message, call, calendar, memory) pause for Continue / Skip / Cancel first.
                // Their own confirmation dialog still runs before anything is sent or called.
                val needsApproval = step.command !is ParsedCommand.None &&
                    stepOrder(step.command) == ORDER_CONFIRM && !confirmationUsed
                if (needsApproval) {
                    mission = MissionControlEngine.updateStep(
                        mission, idx, MissionStepStatus.AWAITING_CONFIRMATION, "waiting for Continue, Skip or Cancel"
                    )
                    _uiState.update { it.copy(activeMission = mission, missionAwaitingApproval = true) }
                    val decision = CompletableDeferred<MissionFollowUp>().also { missionDecision = it }.await()
                    missionDecision = null
                    _uiState.update { it.copy(missionAwaitingApproval = false) }
                    if (decision == MissionFollowUp.SKIP_STEP) {
                        mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.SKIPPED, "skipped by you")
                        _uiState.update { it.copy(activeMission = mission) }
                        return@forEachIndexed
                    }
                }
                mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.RUNNING)
                _uiState.update { it.copy(activeMission = mission) }
                val order = stepOrder(step.command)
                when {
                    step.command is ParsedCommand.None -> {
                        val msg = "ye kaam main abhi nahi kar sakta."
                        report += "❌ \"${step.text}\": $msg"
                        mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.FAILED, msg)
                    }
                    order == ORDER_CONFIRM && confirmationUsed -> {
                        val msg = "ek waqt mein ek hi confirmation, isay alag se bolein."
                        report += "❌ \"${step.text}\": $msg"
                        mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.SKIPPED, msg)
                    }
                    order != ORDER_QUIET && launches > 0 && !canLaunchFromBackground -> {
                        val msg = "pehle 'Display over other apps' ON karein, ya isay alag se bolein."
                        report += "❌ \"${step.text}\": $msg"
                        mission = MissionControlEngine.updateStep(mission, idx, MissionStepStatus.FAILED, msg)
                    }
                    else -> {
                        if (order == ORDER_CONFIRM) confirmationUsed = true
                        if (order == ORDER_LAUNCH) {
                            if (launches > 0) kotlinx.coroutines.delay(1_500L)
                            launches++
                        }
                        val command = step.command
                        val foundVideoId = if (command is ParsedCommand.PlayOnYouTube &&
                            command.videoId == null &&
                            command.mode == com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO &&
                            command.query.isNotBlank()
                        ) {
                            withContext(Dispatchers.IO) {
                                phoneControl.resolveFirstYouTubeVideoId(command.query)
                            }
                        } else {
                            null
                        }

                        val replies = mutableListOf<Pair<String, Boolean>>()
                        replyCollector = replies
                        try {
                            if (command is ParsedCommand.PlayOnYouTube) {
                                handleActionResult(
                                    phoneControl.openYouTube(command.query, command.mode, command.videoId ?: foundVideoId)
                                )
                            } else if (isAsyncCommand(command)) {
                                // Awaited here so the next step only starts after this one is verified.
                                handleAsyncCommand(command)
                            } else {
                                handleParsedCommand(command)
                            }
                        } finally {
                            replyCollector = null
                        }
                        val anyError = replies.any { it.second }
                        val summaryDetail = replies.joinToString("; ") { it.first }
                        replies.forEach { (message, isError) ->
                            report += (if (isError) "❌ " else "• ") + message
                        }
                        val stepStatus = when {
                            anyError -> MissionStepStatus.FAILED
                            order == ORDER_CONFIRM -> MissionStepStatus.AWAITING_CONFIRMATION
                            else -> MissionStepStatus.COMPLETED
                        }
                        mission = MissionControlEngine.updateStep(mission, idx, stepStatus, summaryDetail)
                    }
                }
                _uiState.update { it.copy(activeMission = mission) }
            }
            val finishedMission = mission
            _uiState.update {
                it.copy(
                    activeMission = finishedMission,
                    missionHistory = (listOf(finishedMission) + it.missionHistory).take(10)
                )
            }
            val done = finishedMission.steps.count { it.status == MissionStepStatus.COMPLETED }
            val failed = finishedMission.steps.count { it.status == MissionStepStatus.FAILED }
            val skipped = finishedMission.steps.count { it.status == MissionStepStatus.SKIPPED }
            report += "Mission summary: $done done, $failed failed, $skipped skipped."
            appendAssistantReply(report.joinToString("\n"))
    }

    private fun stepOrder(command: ParsedCommand): Int = when (command) {
        is ParsedCommand.StopSpeaking,
        is ParsedCommand.ReadNotifications,
        is ParsedCommand.ReplyToNotification,
        is ParsedCommand.Navigate,
        is ParsedCommand.StartGestureMode,
        is ParsedCommand.ToggleFlashlight,
        is ParsedCommand.AdjustVolume,
        is ParsedCommand.SetBrightness,
        is ParsedCommand.CreateReminder,
        is ParsedCommand.CheckBattery,
        is ParsedCommand.ShowDeviceInfo,
        is ParsedCommand.GetTimeAndDate,
        is ParsedCommand.VibratePhone,
        is ParsedCommand.ReadClipboard,
        is ParsedCommand.SetRingerMode,
        is ParsedCommand.MediaControl,
        is ParsedCommand.SeekMedia,
        is ParsedCommand.ReplayMedia,
        is ParsedCommand.TapOnScreen,
        is ParsedCommand.TypeOnScreen,
        is ParsedCommand.SearchInCurrentApp,
        is ParsedCommand.ReadCurrentScreen,
        is ParsedCommand.MorningBriefing,
        is ParsedCommand.None -> ORDER_QUIET
        is ParsedCommand.CallContact,
        is ParsedCommand.SendWhatsApp,
        is ParsedCommand.SendSms,
        is ParsedCommand.CreateCalendarEvent,
        is ParsedCommand.SaveMemory -> ORDER_CONFIRM
        else -> ORDER_LAUNCH
    }

    fun clearPendingPermissionRequest() {
        _uiState.update { it.copy(pendingPermissionRequest = null) }
    }

    fun onRuntimePermissionResult(permission: String, granted: Boolean) {
        _uiState.update { it.copy(pendingPermissionRequest = null) }
        val queued = pendingCommandAfterPermission
        pendingCommandAfterPermission = null
        if (granted && queued != null) {
            handleParsedCommand(queued)
        } else if (!granted) {
            val label = when (permission) {
                android.Manifest.permission.READ_CONTACTS -> "Contacts permission was denied. Grant it in Settings or say the phone number directly."
                android.Manifest.permission.CALL_PHONE -> "Phone call permission was denied. JARVIS will open the dialer instead."
                else -> "Required permission was denied."
            }
            appendAssistantReply(label, isError = true)
            showBanner(label)
        }
    }

    private fun handleParsedCommand(command: ParsedCommand) {
        if (isAsyncCommand(command)) {
            viewModelScope.launch { handleAsyncCommand(command) }
            return
        }
        when (command) {
            is ParsedCommand.StopSpeaking -> {
                stopSpeaking()
                appendAssistantReply("Stopped speaking.", speak = false)
            }
            is ParsedCommand.ReadNotifications -> readNotificationsAloud(command.app)
            is ParsedCommand.ReplyToNotification -> {
                val result = JarvisNotificationListener.replyToLatest(
                    getApplication<Application>(), command.text
                )
                appendAssistantReply(result, isError = result.startsWith("No active") ||
                    result.startsWith("Could not") || result.startsWith("Notification access") ||
                    result.startsWith("JARVIS does not") || result.startsWith("Android did not"))
            }
            is ParsedCommand.StartGestureMode -> {
                updateGestureConfig(
                    _uiState.value.gestureConfig.copy(enabled = true, requireConfirmForSensitive = false)
                )
                openFuturisticSuite(FuturisticModule.GESTURE)
                appendAssistantReply("Gesture mode on. Camera ke saamne haath hilayein.")
            }
            is ParsedCommand.ToggleFlashlight -> {
                handleActionResult(phoneControl.setFlashlight(command.enabled, command.brightnessPercent))
                _uiState.update { it.copy(flashlightOn = phoneControl.isFlashlightOn) }
            }
            is ParsedCommand.AdjustVolume -> {
                val res = when {
                    command.mute -> phoneControl.setMediaVolumePercent(0)
                    command.absolutePercent != null -> phoneControl.setMediaVolumePercent(command.absolutePercent)
                    command.delta != null -> phoneControl.adjustMediaVolumeBy(command.delta)
                    else -> PhoneActionResult.Failed("Specify volume up, down, mute, or a percentage.")
                }
                _uiState.update { it.copy(mediaVolumePercent = phoneControl.getMediaVolumePercent()) }
                handleActionResult(res)
            }
            is ParsedCommand.SetBrightness -> {
                handleActionResult(phoneControl.setScreenBrightness(command.percent))
            }
            is ParsedCommand.OpenSetting -> {
                handleActionResult(phoneControl.openSetting(command.type))
            }
            is ParsedCommand.OpenApp -> {
                handleActionResult(phoneControl.launchAppByQuery(command.appQuery))
            }
            is ParsedCommand.PlayOnYouTube -> if (isBlankDeicticWithoutContext(command)) {
                if (JarvisControlService.isEnabled) {
                    screenAgentJob = viewModelScope.launch {
                        val handled = runScreenAgent(
                            "Play the song or video the user means on the visible YouTube screen. " +
                                "If several are visible, play the first video result."
                        )
                        if (!handled) appendAssistantReply("Konsa gaana chalaun? Naam batayein, jaise \"Tum Hi Ho play karo\".")
                    }
                } else {
                    appendAssistantReply("Konsa gaana chalaun? Naam batayein, jaise \"Tum Hi Ho play karo\".")
                }
            } else {
                val isDeicticPlay = command.mode == com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO &&
                    command.query.isBlank() && command.videoId == null
                val chatVideoId = command.videoId ?: if (isDeicticPlay) {
                    _uiState.value.messages
                        .asReversed()
                        .take(6)
                        .firstNotNullOfOrNull { NaturalCommandParser.extractYouTubeVideoId(it.content) }
                } else {
                    null
                }
                // "is song ko play karo" after "YouTube pe X search karo": play X, using the last search.
                val request = if (isDeicticPlay && chatVideoId == null && !lastYouTubeQuery.isNullOrBlank()) {
                    command.copy(query = lastYouTubeQuery.orEmpty())
                } else {
                    command
                }
                if (request.query.isNotBlank()) lastYouTubeQuery = request.query
                val resolvedVideoId = chatVideoId
                val needsLookup = resolvedVideoId == null &&
                    request.mode == com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO &&
                    request.query.isNotBlank()
                if (needsLookup) {
                    // Resolve the exact video off the main thread, then open it (search is the fallback).
                    viewModelScope.launch {
                        val foundId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            phoneControl.resolveFirstYouTubeVideoId(request.query)
                        }
                        handleActionResult(phoneControl.openYouTube(request.query, request.mode, foundId))
                    }
                } else {
                    handleActionResult(phoneControl.openYouTube(request.query, request.mode, resolvedVideoId))
                }
            }
            is ParsedCommand.OpenCamera -> handleActionResult(phoneControl.openCamera())
            is ParsedCommand.OpenGallery -> handleActionResult(phoneControl.openGallery())
            is ParsedCommand.FindFile -> handleActionResult(phoneControl.findAndOpenFile(command.query))
            is ParsedCommand.OpenDialer -> handleActionResult(phoneControl.openDialer())
            is ParsedCommand.OpenContacts -> handleActionResult(phoneControl.openContacts())
            is ParsedCommand.CallContact -> {
                handleActionResult(phoneControl.prepareConfirmedCall(command.target), retryCommand = command)
            }
            is ParsedCommand.SendWhatsApp -> {
                handleActionResult(phoneControl.prepareWhatsAppConfirmation(command.recipient, command.message), retryCommand = command)
            }
            is ParsedCommand.SendSms -> {
                handleActionResult(phoneControl.prepareSmsConfirmation(command.recipient, command.message))
            }
            is ParsedCommand.SetAlarm -> {
                handleActionResult(phoneControl.setSystemAlarm(command.hour, command.minute, command.label))
            }
            is ParsedCommand.CreateReminder -> {
                val item = ReminderItem(
                    title = command.title,
                    triggerAtMillis = command.triggerAtMillis,
                    repeatInterval = command.repeatInterval,
                    isAlarm = command.isAlarm
                )
                addReminder(item)
                val formatted = SimpleDateFormat("EEE, MMM d 'at' h:mm a", Locale.getDefault())
                    .format(Date(item.triggerAtMillis))
                appendAssistantReply("Reminder scheduled: \"${item.title}\" for $formatted (${item.repeatInterval.label}).")
            }
            is ParsedCommand.CreateCalendarEvent -> {
                _uiState.update {
                    it.copy(
                        pendingConfirmation = PendingConfirmation.CreateCalendarEvent(
                            eventTitle = command.title,
                            startMillis = command.startMillis,
                            endMillis = command.startMillis + 60 * 60 * 1000L,
                            descriptionText = "Created with JARVIS"
                        )
                    )
                }
                appendAssistantReply("Please confirm before I open Calendar to add \"${command.title}\".")
            }
            is ParsedCommand.CheckBattery -> {
                refreshDeviceInfo()
                val info = _uiState.value.deviceInfo
                val msg = if (info != null && info.batteryPercent >= 0) {
                    "Battery is at ${info.batteryPercent}% (${info.chargingSource})."
                } else {
                    "Battery information is unavailable on this device."
                }
                appendAssistantReply(msg)
            }
            is ParsedCommand.ShowDeviceInfo -> {
                refreshDeviceInfo()
                val info = _uiState.value.deviceInfo
                if (info != null) {
                    val free = String.format(Locale.US, "%.1f", info.freeStorageGb)
                    val total = String.format(Locale.US, "%.1f", info.totalStorageGb)
                    appendAssistantReply(
                        "${info.manufacturer} ${info.model} • Android ${info.androidVersion} (API ${info.sdkInt})\n" +
                            "Battery: ${info.batteryPercent}% (${info.chargingSource})\n" +
                            "Storage: $free GB free of $total GB\n" +
                            "Network: ${info.networkStatus}"
                    )
                }
            }
            // Handled by handleAsyncCommand (routed above); listed so this when stays exhaustive.
            is ParsedCommand.Navigate,
            is ParsedCommand.MediaControl,
            is ParsedCommand.SeekMedia,
            is ParsedCommand.ReplayMedia,
            is ParsedCommand.TapOnScreen,
            is ParsedCommand.LongPressOnScreen,
            is ParsedCommand.DragOnScreen,
            is ParsedCommand.TypeOnScreen,
            is ParsedCommand.SearchInCurrentApp -> Unit
            is ParsedCommand.ChromeSearch -> {
                lastSearchQuery = command.query
                handleActionResult(phoneControl.openChromeSearch(command.query))
            }
            is ParsedCommand.RepeatLastSearch -> {
                val previous = lastSearchQuery
                if (previous.isNullOrBlank()) {
                    appendAssistantReply("There is no earlier search to repeat yet.", isError = true)
                } else {
                    handleActionResult(phoneControl.webSearch(previous))
                }
            }
            is ParsedCommand.ReadCurrentScreen -> {
                val visible = JarvisControlService.readVisibleScreen()
                if (visible.isEmpty()) appendAssistantReply("Screen content isn't available. Enable JARVIS Accessibility and keep the app unlocked.", isError = true)
                else appendAssistantReply("Visible screen text:\\n" + visible.take(40).joinToString("\\n"))
            }
            is ParsedCommand.ShareText -> handleActionResult(phoneControl.shareText(command.text))
            is ParsedCommand.SaveMemory -> {
                _uiState.update {
                    it.copy(
                        pendingConfirmation = PendingConfirmation.SaveMemory(
                            memoryTitle = command.content.take(36),
                            memoryContent = command.content,
                            category = command.category
                        )
                    )
                }
                appendAssistantReply("I'll only save that to local encrypted memory with your permission. Please confirm in the dialog.")
            }
            is ParsedCommand.RecallMemory -> {
                val matches = searchMemories(command.query)
                if (matches.isEmpty()) {
                    appendAssistantReply("No saved memories matched your request.")
                } else {
                    val formatted = matches.take(5).joinToString("\n") { "• ${it.content}" }
                    appendAssistantReply("Here is what I remember (approved by you):\n$formatted")
                }
            }
            is ParsedCommand.GetTimeAndDate -> {
                appendAssistantReply(phoneControl.getTimeAndDateMessage())
            }
            is ParsedCommand.VibratePhone -> {
                handleActionResult(phoneControl.vibratePhone())
            }
            is ParsedCommand.ReadClipboard -> {
                handleActionResult(phoneControl.readClipboard())
            }
            is ParsedCommand.CopyToClipboard -> {
                handleActionResult(phoneControl.copyToClipboard(command.text))
            }
            is ParsedCommand.SetRingerMode -> {
                handleActionResult(phoneControl.setRingerMode(command.mode))
            }
            is ParsedCommand.OpenMaps -> {
                handleActionResult(phoneControl.openMaps(command.query))
            }
            is ParsedCommand.WebSearch -> {
                lastSearchQuery = command.query
                handleActionResult(phoneControl.webSearch(command.query))
            }
            is ParsedCommand.OpenCalculator -> {
                handleActionResult(phoneControl.openCalculator())
            }
            is ParsedCommand.MorningBriefing -> {
                runMorningBriefing()
            }
            is ParsedCommand.Calculate -> {
                val evaluated = OfflineAssistantEngine.evaluateSimpleMath(command.expression)
                if (evaluated != null) {
                    appendAssistantReply("Result: ${command.expression.trim()} = $evaluated")
                } else {
                    appendAssistantReply(
                        "I couldn't evaluate \"${command.expression}\". Please check the numbers or operators.",
                        isError = true
                    )
                }
            }
            is ParsedCommand.TakeOverTask -> {
                openV3Studio(V3Module.TAKE_OVER)
                startTakeOverTask(command.goal)
                appendAssistantReply("Opening Take Over Task mode for: ${command.goal}. Approve any sensitive steps before execution.")
            }
            is ParsedCommand.AnalyzeScreen -> {
                openV3Studio(V3Module.SCREEN_INTEL)
                appendAssistantReply("Screen Intelligence opened. Toggle capture permission and tap Capture & Analyze to inspect your screen safely.")
            }
            is ParsedCommand.GenerateImage -> {
                openV3Studio(V3Module.IMAGE_STUDIO)
                generateV3Image(command.prompt, "Photorealistic", "1:1", null)
            }
            is ParsedCommand.PhotoTo3D -> {
                openV3Studio(V3Module.PHOTO_TO_3D)
                appendAssistantReply("Photo to 3D opened. Select 1–6 multi-angle photos to send to your Worker /v3/model3d endpoint.")
            }
            is ParsedCommand.CreateWebsite -> {
                openV3Studio(V3Module.WEBSITE_CREATOR)
                generateWebsiteProject(command.prompt, null)
            }
            is ParsedCommand.GenerateVideo -> {
                openV3Studio(V3Module.VIDEO_STUDIO)
                generateVideoProject(command.prompt)
            }
            is ParsedCommand.ResearchCouncil -> {
                openV3Studio(V3Module.COUNCIL)
                runIntelligenceCouncil(command.query, listOf(CouncilRole.RESEARCH, CouncilRole.REASONING, CouncilRole.ENGINEERING, CouncilRole.VERIFICATION))
            }
            is ParsedCommand.WhatIfAnalysis -> {
                openV3Studio(V3Module.WHAT_IF)
                runWhatIfAnalysis(command.scenario)
            }
            is ParsedCommand.OpenV3Module -> {
                val target = runCatching { V3Module.valueOf(command.moduleKey) }.getOrDefault(V3Module.TAKE_OVER)
                openV3Studio(target)
                if (target == V3Module.FEMALE_AVATAR) {
                    setFemaleVoiceEnabled(true)
                }
                appendAssistantReply("Opened ${target.label}.")
            }
            is ParsedCommand.CreatorAction -> {
                handleCreatorVoiceAction(command.actionKey, command.query)
            }
            is ParsedCommand.None -> Unit
        }
    }

    fun runMorningBriefing() {
        refreshDeviceInfo()
        val s = _uiState.value
        val briefing = OfflineAssistantEngine.buildMorningBriefing(
            deviceInfo = s.deviceInfo,
            reminders = s.reminders,
            memories = s.memories
        )
        appendAssistantReply(briefing)
    }

    private fun handleActionResult(result: PhoneActionResult, retryCommand: ParsedCommand? = null) {
        when (result) {
            is PhoneActionResult.Success -> appendAssistantReply(result.message)
            is PhoneActionResult.NeedsPermission -> {
                appendAssistantReply(result.message)
                showBanner(result.message)
                if (result.permission == android.Manifest.permission.READ_CONTACTS ||
                    result.permission == android.Manifest.permission.CALL_PHONE
                ) {
                    pendingCommandAfterPermission = retryCommand
                    _uiState.update { it.copy(pendingPermissionRequest = result.permission) }
                }
            }
            is PhoneActionResult.Failed -> appendAssistantReply(result.message, isError = true)
            is PhoneActionResult.RequiresConfirmation -> {
                _uiState.update { it.copy(pendingConfirmation = result.confirmation) }
                val promptMsg = when (val c = result.confirmation) {
                    is PendingConfirmation.SelectWhatsAppContact ->
                        "I found ${c.matches.size} contacts matching \"${c.query}\". Please select one in the dialog."
                    else -> "Please confirm: ${c.title}"
                }
                appendAssistantReply(promptMsg)
            }
        }
    }

    private fun sendToAiBackend(userPrompt: String) {
        val currentState = _uiState.value
        val selectedLang = currentState.settings.voiceLanguage
        val resolvedLang = LanguageDetector.resolveConversationLanguage(
            selected = selectedLang,
            inputText = userPrompt,
            previousDetected = lastDetectedConversationLanguage
        )
        lastDetectedConversationLanguage = resolvedLang
        voiceManager.setLastDetectedLanguage(resolvedLang)
        val apiLanguageHint = LanguageDetector.apiLanguageHint(selectedLang, resolvedLang)

        _uiState.update {
            it.copy(
                isProcessing = true,
                status = AssistantStatus.PROCESSING,
                neuralStage = NeuralStage.REASONING,
                neuralRouteLabel = "Worker /chat (SSE streaming)",
                neuralLastError = null
            )
        }

        val historySnapshot = currentState.messages
        val memoryContext = MemorySelector.select(currentState.memories, userPrompt)
            .joinToString("\n") { "- [${it.category.label}] ${it.content}" }
            .takeIf { it.isNotBlank() }

        val shouldSpeak = currentState.settings.voiceOutputEnabled
        val canStreamTts = shouldSpeak && !currentState.settings.customVoiceEnabled && voiceManager.canStreamWithInstantTts()

        viewModelScope.launch {
            var streamingMsgId: String? = null
            val accumulated = StringBuilder()
            val pendingSpeech = StringBuilder()
            var anySpeechEnqueued = false
            val sentenceBreakRegex = Regex("""[.!?؟۔।]\s+|\n+""")

            fun flushCompleteSentences(forceAll: Boolean = false) {
                if (!canStreamTts || streamingMsgId == null) return
                while (true) {
                    val current = pendingSpeech.toString()
                    val match = sentenceBreakRegex.find(current)
                    if (match != null) {
                        val endIdx = match.range.last + 1
                        val sentence = current.substring(0, endIdx).trim()
                        pendingSpeech.delete(0, endIdx)
                        if (sentence.isNotEmpty()) {
                            voiceManager.enqueueStreamSentence(sentence, resolvedLang, streamingMsgId)
                            anySpeechEnqueued = true
                        }
                    } else if (forceAll) {
                        val tail = current.trim()
                        pendingSpeech.setLength(0)
                        if (tail.isNotEmpty()) {
                            voiceManager.enqueueStreamSentence(tail, resolvedLang, streamingMsgId)
                            anySpeechEnqueued = true
                        }
                        break
                    } else {
                        break
                    }
                }
            }

            val result = apiClient.sendChatStream(
                workerBaseUrl = currentState.settings.workerUrl,
                history = historySnapshot,
                memoryContext = memoryContext,
                language = apiLanguageHint,
                fastVoice = true,
                onDelta = { delta ->
                    accumulated.append(delta)
                    pendingSpeech.append(delta)
                    val snapshot = accumulated.toString()
                    viewModelScope.launch {
                        if (streamingMsgId == null) {
                            val newMsg = ChatMessage(
                                role = ChatRole.ASSISTANT,
                                content = snapshot,
                                isError = false
                            )
                            streamingMsgId = newMsg.id
                            appendMessageTransient(newMsg)
                            _uiState.update {
                                it.copy(
                                    isProcessing = false,
                                    backendReachable = true,
                                    status = AssistantStatus.ONLINE
                                )
                            }
                            if (canStreamTts) {
                                voiceManager.beginStreamingSpeech(newMsg.id, resolvedLang)
                            }
                        } else {
                            updateStreamingMessage(streamingMsgId!!, snapshot, persist = false)
                        }
                        flushCompleteSentences(forceAll = false)
                    }
                }
            )

            when (result) {
                is ApiResult.Success -> {
                    lastFailedPrompt = null
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            backendReachable = true,
                            status = AssistantStatus.ONLINE,
                            neuralStage = NeuralStage.RESPONDING,
                            neuralRouteLabel = "Response ready",
                            neuralLastError = null
                        )
                    }
                    val activeMsgId = streamingMsgId
                    if (activeMsgId != null) {
                        updateStreamingMessage(activeMsgId, result.reply, persist = true)
                        if (canStreamTts) {
                            flushCompleteSentences(forceAll = true)
                            if (!anySpeechEnqueued) {
                                voiceManager.enqueueStreamSentence(result.reply, resolvedLang, activeMsgId)
                            }
                        } else if (shouldSpeak) {
                            val replyLang = LanguageDetector.detect(result.reply) ?: resolvedLang
                            voiceManager.speak(
                                text = result.reply,
                                language = replyLang,
                                messageId = activeMsgId,
                                notifyFallback = true,
                                allowLocalClipMatch = false
                            )
                        }
                    } else {
                        appendAssistantReply(result.reply, isError = false, speak = shouldSpeak)
                    }
                }
                is ApiResult.Error -> {
                    lastFailedPrompt = userPrompt
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            backendReachable = !result.isOffline,
                            status = if (result.isOffline) AssistantStatus.OFFLINE else AssistantStatus.ERROR,
                            neuralStage = NeuralStage.ERROR,
                            neuralRouteLabel = if (result.isOffline) "Offline (no network)" else "Worker /chat failed",
                            neuralLastError = result.message
                        )
                    }
                    if (result.isOffline) {
                        val latestState = _uiState.value
                        val offlineReply = OfflineAssistantEngine.tryOfflineReply(
                            rawPrompt = userPrompt,
                            deviceInfo = latestState.deviceInfo,
                            reminders = latestState.reminders,
                            memories = latestState.memories
                        )
                        if (offlineReply != null) {
                            appendAssistantReply(offlineReply, isError = false, speak = false)
                        } else {
                            appendAssistantReply(result.message, isError = true, speak = false)
                        }
                    } else {
                        appendAssistantReply(result.message, isError = true, speak = false)
                    }
                }
            }
        }
    }

    private fun appendAssistantReply(text: String, isError: Boolean = false, speak: Boolean = true) {
        replyCollector?.let {
            it += text to isError
            return
        }
        val matchedClip = if (!isError && _uiState.value.settings.customVoiceEnabled) {
            CustomVoiceCatalog.findClipForText(text)
        } else null
        val msg = ChatMessage(
            role = ChatRole.ASSISTANT,
            content = text,
            isError = isError,
            audioClipKey = matchedClip?.key
        )
        appendMessage(msg)
        if (speak && !isError && _uiState.value.settings.voiceOutputEnabled) {
            val replyLang = LanguageDetector.detect(msg.content) ?: _uiState.value.settings.voiceLanguage
            voiceManager.speak(
                text = msg.content,
                language = replyLang,
                messageId = msg.id,
                clipKey = null,
                notifyFallback = true,
                allowLocalClipMatch = false
            )
        }
    }

    private fun appendMessage(message: ChatMessage) {
        _uiState.update { state ->
            val newMessages = state.messages + message
            val updatedSessions = state.sessions.map { session ->
                if (session.id == state.activeSessionId) {
                    val title = if (session.title == "JARVIS Core Session" && message.role == ChatRole.USER) {
                        message.content.take(32)
                    } else {
                        session.title
                    }
                    session.copy(title = title, messages = newMessages, updatedAt = System.currentTimeMillis())
                } else {
                    session
                }
            }.sortedByDescending { it.updatedAt }
            repo.saveSessions(updatedSessions)
            state.copy(messages = newMessages, sessions = updatedSessions)
        }
    }

    private fun appendMessageTransient(message: ChatMessage) {
        _uiState.update { state ->
            val newMessages = state.messages + message
            val updatedSessions = state.sessions.map { session ->
                if (session.id == state.activeSessionId) {
                    session.copy(messages = newMessages, updatedAt = System.currentTimeMillis())
                } else {
                    session
                }
            }
            state.copy(messages = newMessages, sessions = updatedSessions)
        }
    }

    private fun updateStreamingMessage(messageId: String, newText: String, persist: Boolean) {
        _uiState.update { state ->
            val newMessages = state.messages.map { msg ->
                if (msg.id == messageId) msg.copy(content = newText) else msg
            }
            val updatedSessions = state.sessions.map { session ->
                if (session.id == state.activeSessionId) {
                    session.copy(messages = newMessages, updatedAt = System.currentTimeMillis())
                } else {
                    session
                }
            }.sortedByDescending { it.updatedAt }
            if (persist) {
                repo.saveSessions(updatedSessions)
            }
            state.copy(messages = newMessages, sessions = updatedSessions)
        }
    }
    // endregion

    // region Confirmations
    fun dismissConfirmation() {
        _uiState.update { it.copy(pendingConfirmation = null) }
    }

    fun selectWhatsAppContact(contact: ContactMatch) {
        val pending = _uiState.value.pendingConfirmation as? PendingConfirmation.SelectWhatsAppContact ?: return
        if (!PhoneControlEngine.isValidWhatsAppNumber(contact.normalizedPhone)) {
            _uiState.update { it.copy(pendingConfirmation = null) }
            appendAssistantReply("The saved number for ${contact.displayName} looks invalid for WhatsApp.", isError = true)
            return
        }
        _uiState.update {
            it.copy(
                pendingConfirmation = PendingConfirmation.SendWhatsApp(
                    recipientLabel = contact.displayName,
                    phoneNumber = contact.normalizedPhone,
                    messageBody = pending.messageBody
                )
            )
        }
    }

    fun confirmPendingAction(editedMessage: String? = null) {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }

        when (pending) {
            is PendingConfirmation.SelectWhatsAppContact -> {
                // Handled via selectWhatsAppContact()
            }
            is PendingConfirmation.PhoneCall -> {
                handleActionResult(phoneControl.executeConfirmedCall(pending.phoneNumber))
            }
            is PendingConfirmation.SendWhatsApp -> {
                val finalMessage = editedMessage ?: pending.messageBody
                handleActionResult(
                    phoneControl.executeOpenWhatsAppChat(
                        recipientLabel = pending.recipientLabel,
                        rawPhoneNumber = pending.phoneNumber,
                        messageBody = finalMessage
                    )
                )
            }
            is PendingConfirmation.PrepareSms -> {
                handleActionResult(phoneControl.executePreparedSms(pending.phoneNumber, pending.messageBody))
            }
            is PendingConfirmation.CreateCalendarEvent -> {
                handleActionResult(
                    phoneControl.executeCalendarEvent(
                        pending.eventTitle,
                        pending.startMillis,
                        pending.endMillis,
                        pending.descriptionText
                    )
                )
            }
            is PendingConfirmation.SaveMemory -> {
                addMemory(pending.memoryTitle, pending.memoryContent, pending.category)
                appendAssistantReply("Saved to your encrypted local memory.")
            }
            is PendingConfirmation.ClearHistory -> {
                repo.clearSessions()
                val fresh = createWelcomeSession()
                repo.saveSessions(listOf(fresh))
                _uiState.update {
                    it.copy(sessions = listOf(fresh), activeSessionId = fresh.id, messages = fresh.messages)
                }
                showBanner("Conversation history cleared.")
            }
            is PendingConfirmation.ClearMemory -> {
                repo.clearMemories()
                _uiState.update { it.copy(memories = emptyList()) }
                showBanner("All saved local memories cleared.")
            }
        }
    }

    fun requestClearHistory() {
        _uiState.update { it.copy(pendingConfirmation = PendingConfirmation.ClearHistory) }
    }

    fun requestClearMemory() {
        _uiState.update { it.copy(pendingConfirmation = PendingConfirmation.ClearMemory) }
    }

    fun requestSaveMemoryFromMessage(content: String) {
        _uiState.update {
            it.copy(
                pendingConfirmation = PendingConfirmation.SaveMemory(
                    memoryTitle = content.take(36),
                    memoryContent = content,
                    category = MemoryCategory.NOTE
                )
            )
        }
    }
    // endregion

    // region Memory CRUD
    fun addMemory(title: String, content: String, category: MemoryCategory) {
        if (content.isBlank()) return
        val item = MemoryItem(
            title = title.ifBlank { content.take(36) },
            content = content.trim(),
            category = category
        )
        val updated = listOf(item) + _uiState.value.memories
        repo.saveMemories(updated)
        _uiState.update { it.copy(memories = updated) }
    }

    fun updateMemory(id: String, title: String, content: String, category: MemoryCategory) {
        if (content.isBlank()) return
        val updated = _uiState.value.memories.map {
            if (it.id != id) it else it.copy(
                title = title.ifBlank { content.trim().take(36) },
                content = content.trim(),
                category = category
            )
        }
        repo.saveMemories(updated)
        _uiState.update { it.copy(memories = updated) }
    }

    fun deleteMemory(id: String) {
        val updated = _uiState.value.memories.filterNot { it.id == id }
        repo.saveMemories(updated)
        _uiState.update { it.copy(memories = updated) }
    }

    fun searchMemories(query: String): List<MemoryItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return _uiState.value.memories
        return _uiState.value.memories.filter {
            it.title.lowercase().contains(q) ||
                it.content.lowercase().contains(q) ||
                it.category.label.lowercase().contains(q)
        }
    }
    // endregion

    // region Reminders CRUD
    fun addReminder(item: ReminderItem) {
        val updated = (_uiState.value.reminders + item).sortedBy { it.triggerAtMillis }
        repo.saveReminders(updated)
        if (_uiState.value.settings.notificationsEnabled) {
            ReminderScheduler.schedule(getApplication(), item)
        }
        _uiState.update { it.copy(reminders = updated) }
        JarvisAppWidgetProvider.refreshAll(getApplication())
    }

    fun updateReminder(updatedItem: ReminderItem) {
        val previous = _uiState.value.reminders.firstOrNull { it.id == updatedItem.id }
        previous?.let { ReminderScheduler.cancel(getApplication(), it) }
        val updated = _uiState.value.reminders
            .map { if (it.id == updatedItem.id) updatedItem else it }
            .sortedBy { it.triggerAtMillis }
        repo.saveReminders(updated)
        if (!updatedItem.isCompleted && _uiState.value.settings.notificationsEnabled) {
            ReminderScheduler.schedule(getApplication(), updatedItem)
        }
        _uiState.update { it.copy(reminders = updated) }
        JarvisAppWidgetProvider.refreshAll(getApplication())
    }

    fun toggleReminderCompleted(id: String) {
        val target = _uiState.value.reminders.firstOrNull { it.id == id } ?: return
        val toggled = target.copy(isCompleted = !target.isCompleted)
        updateReminder(toggled)
    }

    fun deleteReminder(id: String) {
        val target = _uiState.value.reminders.firstOrNull { it.id == id } ?: return
        ReminderScheduler.cancel(getApplication(), target)
        val updated = _uiState.value.reminders.filterNot { it.id == id }
        repo.saveReminders(updated)
        _uiState.update { it.copy(reminders = updated) }
        JarvisAppWidgetProvider.refreshAll(getApplication())
    }
    // endregion

    // region Phone Control Direct UI Actions
    fun toggleFlashlight(enabled: Boolean, brightnessPercent: Int? = null) {
        val res = phoneControl.setFlashlight(enabled, brightnessPercent)
        _uiState.update { it.copy(flashlightOn = phoneControl.isFlashlightOn) }
        notifyActionResult(res)
    }

    fun setMediaVolume(percent: Int) {
        val res = phoneControl.setMediaVolumePercent(percent)
        _uiState.update { it.copy(mediaVolumePercent = phoneControl.getMediaVolumePercent()) }
        if (res is PhoneActionResult.Failed) showBanner(res.message)
    }

    fun setScreenBrightness(percent: Int) {
        notifyActionResult(phoneControl.setScreenBrightness(percent))
    }

    fun openSetting(type: SystemSettingType) = notifyActionResult(phoneControl.openSetting(type))
    fun openCamera() = notifyActionResult(phoneControl.openCamera())
    fun openGallery() = notifyActionResult(phoneControl.openGallery())
    fun openDialer() = notifyActionResult(phoneControl.openDialer())
    fun openContacts() = notifyActionResult(phoneControl.openContacts())
    fun openAppSettings() = notifyActionResult(phoneControl.openAppSettings())
    fun mediaAction(action: MediaAction) = notifyActionResult(phoneControl.dispatchMediaAction(action))
    fun shareText(text: String) = notifyActionResult(phoneControl.shareText(text))
    fun launchApp(app: InstalledAppInfo) = notifyActionResult(phoneControl.launchApp(app.packageName, app.label))

    private fun notifyActionResult(result: PhoneActionResult) {
        when (result) {
            is PhoneActionResult.Success -> showBanner(result.message)
            is PhoneActionResult.NeedsPermission -> showBanner(result.message)
            is PhoneActionResult.Failed -> showBanner(result.message)
            is PhoneActionResult.RequiresConfirmation -> _uiState.update { it.copy(pendingConfirmation = result.confirmation) }
        }
    }

    fun openBatteryOptimizationSettings() {
        notifyActionResult(phoneControl.openBatteryOptimizationSettings())
        refreshBatteryOptimizationStatus()
    }

    fun refreshBatteryOptimizationStatus() {
        _uiState.update {
            it.copy(batteryOptimizationIgnored = phoneControl.isIgnoringBatteryOptimizations())
        }
    }

    fun refreshDeviceInfo() {
        val info = phoneControl.getDeviceInfo()
        _uiState.update {
            val next = it.copy(
                deviceInfo = info,
                batteryOptimizationIgnored = phoneControl.isIgnoringBatteryOptimizations()
            )
            next.copy(status = computeStatus(next))
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = phoneControl.getInstalledApps()
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    fun pingBackendHealth(showFeedback: Boolean = false) {
        if (showFeedback) {
            _uiState.update {
                it.copy(
                    isTestingBackend = true,
                    backendTestMessage = "Testing /health endpoint…",
                    backendTestSucceeded = null
                )
            }
        }
        viewModelScope.launch {
            val health = apiClient.checkHealthDetailed(_uiState.value.settings.workerUrl)
            lastHealthStatus = health
            if (showFeedback && health.reachable && health.ttsConfigured) {
                voiceManager.resetDynamicTtsCooldown()
            }
            val resultMessage = if (health.reachable) {
                val base = "Connected (${health.httpCode}, ${health.latencyMs}ms): " +
                    "provider=${health.provider}, chat=${if (health.chatConfigured) "OK" else "OFF"}, " +
                    "TTS=${if (health.ttsConfigured) "ON" else "OFF"}, " +
                    "Vision=${if (health.visionConfigured) "ON" else "OFF"}, " +
                    "Intel=${if (health.weatherConfigured || health.searchConfigured) "ON" else "OFF"}"
                if (health.isLegacyHealthFormat) "$base (legacy /health — deploy worker/index.js for /tts, /vision, /intel)" else base
            } else {
                health.errorMessage ?: "Could not reach backend /health endpoint."
            }
            _uiState.update {
                val next = it.copy(
                    backendReachable = health.reachable,
                    workerTtsConfigured = if (health.reachable) health.ttsConfigured else null,
                    workerVisionConfigured = if (health.reachable) health.visionConfigured else null,
                    workerWeatherConfigured = if (health.reachable) health.weatherConfigured else null,
                    workerSearchConfigured = if (health.reachable) health.searchConfigured else null,
                    workerVersion = if (health.reachable) health.workerVersion else null,
                    workerLatencyMs = health.latencyMs,
                    workerProvider = if (health.reachable) health.provider else "none",
                    workerIsLegacyHealth = health.reachable && health.isLegacyHealthFormat,
                    isTestingBackend = false,
                    backendTestMessage = if (showFeedback || !health.reachable) resultMessage else it.backendTestMessage,
                    backendTestSucceeded = if (showFeedback || !health.reachable) {
                        health.reachable && !health.isLegacyHealthFormat
                    } else {
                        it.backendTestSucceeded
                    }
                )
                next.copy(status = computeStatus(next))
            }
            if (showFeedback) {
                showBanner(resultMessage)
            }
        }
    }
    // endregion

    // region Settings
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val previous = _uiState.value.settings
        val next = transform(previous)
        repo.saveSettings(next)
        if (previous.customVoiceEnabled && !next.customVoiceEnabled) {
            val active = _uiState.value.activeVoiceSource
            if (active == VoicePlaybackSource.CUSTOM_MP3 || active == VoicePlaybackSource.ELEVENLABS_TTS) {
                voiceManager.stopSpeaking()
            }
        } else if (!previous.customVoiceEnabled && next.customVoiceEnabled) {
            if (_uiState.value.activeVoiceSource == VoicePlaybackSource.SYSTEM_TTS) {
                voiceManager.stopSpeaking()
            }
            if (_uiState.value.femaleVoiceEnabled) {
                voiceManager.setVoiceGender(false)
            }
        }
        voiceManager.configureVoice(
            language = next.voiceLanguage,
            rate = next.speechSpeed,
            pitch = next.speechPitch,
            useCustomVoice = next.customVoiceEnabled
        )
        _uiState.update {
            it.copy(
                settings = next,
                femaleVoiceEnabled = if (!previous.customVoiceEnabled && next.customVoiceEnabled) false else it.femaleVoiceEnabled
            )
        }
        if (previous.voiceLanguage != next.voiceLanguage ||
            previous.wakeWordEnabled != next.wakeWordEnabled ||
            previous.wakeSoundFeedbackEnabled != next.wakeSoundFeedbackEnabled
        ) {
            val sttTag = LanguageDetector.speechRecognizerTag(next.voiceLanguage, lastDetectedConversationLanguage)
            ContinuousListeningService.updatePreferences(
                context = getApplication(),
                languageCode = sttTag,
                wakeWordEnabled = next.wakeWordEnabled,
                soundFeedbackEnabled = next.wakeSoundFeedbackEnabled
            )
        }
        if (previous.workerUrl != next.workerUrl || (!previous.customVoiceEnabled && next.customVoiceEnabled)) {
            voiceManager.resetDynamicTtsCooldown()
        }
        if (!previous.customVoiceEnabled && next.customVoiceEnabled) {
            pingBackendHealth()
        }
    }

    fun setVoiceLanguage(language: VoiceLanguage) {
        if (language != VoiceLanguage.AUTO) {
            lastDetectedConversationLanguage = language
            voiceManager.setLastDetectedLanguage(language)
        }
        updateSettings { it.copy(voiceLanguage = language) }
    }

    fun testCustomVoice() {
        voiceManager.playCustomClip(
            rawResId = CustomVoiceCatalog.welcomeClip.rawResId,
            labelText = CustomVoiceCatalog.WELCOME_TRANSCRIPT
        )
    }

    fun testVoice() {
        // Always bypass any prior cooldown when the user taps Test Voice so live ElevenLabs is retried.
        voiceManager.resetDynamicTtsCooldown()
        refreshDeviceInfo()
        val lang = _uiState.value.settings.voiceLanguage
        val sample = when (lang) {
            VoiceLanguage.AUTO -> "JARVIS voice system is online and ready in Auto mode."
            VoiceLanguage.EN_US -> "JARVIS voice system is online and ready."
            VoiceLanguage.UR_PK -> "السلام علیکم۔ جاروس آپ کی مدد کے لیے تیار ہے۔"
            VoiceLanguage.ROMAN_URDU -> "Assalam-o-Alaikum. JARVIS aap ki madad ke liye tayyar hai."
            VoiceLanguage.HI_IN -> "नमस्ते। जार्विस आपकी मदद के लिए तैयार है।"
        }
        voiceManager.speak(sample, lang, notifyFallback = true, allowLocalClipMatch = false)
    }

    fun updateWorkerUrl(rawUrl: String): Boolean {
        val normalized = JarvisConfig.normalizeHttpsUrl(rawUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
        if (normalized == null) {
            showBanner("Please enter a valid HTTPS backend URL.")
            return false
        }
        updateSettings { it.copy(workerUrl = normalized) }
        pingBackendHealth(showFeedback = true)
        showBanner("Backend URL updated.")
        return true
    }

    fun toastShort(message: String) {
        Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
    }
    // endregion

    // region In-App Updates (GitHub Releases)
    fun checkForAppUpdates() {
        if (_uiState.value.appUpdateState is AppUpdateState.Checking ||
            _uiState.value.appUpdateState is AppUpdateState.Downloading
        ) return
        val (vName, vCode) = updateManager.getInstalledVersionInfo()
        _uiState.update {
            it.copy(
                installedVersionName = vName,
                installedVersionCode = vCode,
                appUpdateState = AppUpdateState.Checking
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val result = updateManager.checkForUpdates(vName, vCode)
            _uiState.update { it.copy(appUpdateState = result) }
            when (result) {
                is AppUpdateState.UpdateAvailable ->
                    showBanner("Update available: v${result.latest.versionName}")
                is AppUpdateState.UpToDate ->
                    showBanner("JARVIS is up to date (v$vName).")
                is AppUpdateState.NoReleasesYet ->
                    showBanner(result.message)
                is AppUpdateState.Error ->
                    showBanner(result.message)
                else -> Unit
            }
        }
    }

    fun downloadAndPrepareUpdate(release: ReleaseInfo) {
        if (_uiState.value.appUpdateState is AppUpdateState.Downloading) return
        val (_, vCode) = updateManager.getInstalledVersionInfo()
        _uiState.update {
            it.copy(appUpdateState = AppUpdateState.Downloading(release, 0L, release.apkSizeBytes))
        }
        viewModelScope.launch(Dispatchers.IO) {
            var lastReported = 0L
            val result = updateManager.downloadAndVerifyApk(release, vCode) { downloaded, total ->
                if (downloaded - lastReported >= 64 * 1024L || (total > 0 && downloaded >= total)) {
                    lastReported = downloaded
                    _uiState.update {
                        it.copy(appUpdateState = AppUpdateState.Downloading(release, downloaded, total))
                    }
                }
            }
            result.fold(
                onSuccess = { (apkFile, verification) ->
                    val canInstall = updateManager.canRequestPackageInstalls()
                    _uiState.update {
                        it.copy(
                            canInstallUnknownApps = canInstall,
                            appUpdateState = AppUpdateState.ReadyToInstall(
                                latest = release,
                                apkFilePath = apkFile.absolutePath,
                                needsInstallPermission = !canInstall,
                                verifiedCertMatch = verification.certMatched
                            )
                        )
                    }
                    showBanner(
                        if (canInstall) "Update v${release.versionName} is ready. Tap Install Update to confirm."
                        else "Update downloaded. Allow \"Install unknown apps\" for JARVIS, then tap Install Update."
                    )
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Failed to download or verify the update APK."
                    _uiState.update { it.copy(appUpdateState = AppUpdateState.Error(msg)) }
                    showBanner(msg)
                }
            )
        }
    }

    fun installPreparedUpdate() {
        val ready = _uiState.value.appUpdateState as? AppUpdateState.ReadyToInstall ?: return
        val result = updateManager.launchApkInstaller(ready.apkFilePath)
        val canInstall = updateManager.canRequestPackageInstalls()
        _uiState.update {
            it.copy(
                canInstallUnknownApps = canInstall,
                appUpdateState = ready.copy(needsInstallPermission = !canInstall)
            )
        }
        notifyActionResult(result)
    }

    fun grantUpdateInstallPermission() {
        notifyActionResult(updateManager.openInstallPermissionSettings())
    }

    fun refreshUpdateInstallPermission() {
        val canInstall = updateManager.canRequestPackageInstalls()
        _uiState.update { state ->
            val updatedAppState = when (val current = state.appUpdateState) {
                is AppUpdateState.ReadyToInstall -> current.copy(needsInstallPermission = !canInstall)
                else -> current
            }
            state.copy(canInstallUnknownApps = canInstall, appUpdateState = updatedAppState)
        }
    }

    fun openReleasesPage() {
        val current = _uiState.value.appUpdateState
        val url = when (current) {
            is AppUpdateState.UpdateAvailable -> current.latest.htmlUrl
            is AppUpdateState.UpToDate -> current.latest.htmlUrl
            else -> JarvisConfig.GITHUB_RELEASES_PAGE_URL
        }
        notifyActionResult(updateManager.openReleasesPage(url))
    }
    // endregion

    // region Iron Man Advanced Evolution
    fun openCommandCenter(section: CommandCenterSection = _uiState.value.commandCenterSection) {
        _uiState.update {
            it.copy(
                showCommandCenterSheet = true,
                commandCenterSection = section,
                biometricCapability = runCatching { ownerSecurityManager.checkBiometricCapability() }
                    .getOrElse { BiometricCapability.UNAVAILABLE },
                youTubeBridgeStatus = runCatching { YouTubeChannelBridge.checkStatus(getApplication()) }.getOrNull()
            )
        }
    }

    fun closeCommandCenter() {
        _uiState.update { it.copy(showCommandCenterSheet = false) }
    }

    fun selectCommandCenterSection(section: CommandCenterSection) {
        _uiState.update { it.copy(commandCenterSection = section) }
    }

    fun setVoiceStyle(style: VoiceStyle, autoDetect: Boolean = _uiState.value.autoToneEnabled) {
        repo.saveVoiceStyleName(style.name)
        repo.saveAutoToneEnabled(autoDetect)
        voiceManager.setVoiceStyle(style, autoDetect)
        _uiState.update { it.copy(activeVoiceStyle = style, autoToneEnabled = autoDetect) }
        showBanner("Voice style: ${style.label}${if (autoDetect) " (auto-tone ON)" else ""}")
    }

    fun runSelfDiagnostics() {
        if (_uiState.value.isRunningDiagnostics) return
        _uiState.update { it.copy(isRunningDiagnostics = true) }
        viewModelScope.launch {
            val health = apiClient.checkHealthDetailed(_uiState.value.settings.workerUrl)
            lastHealthStatus = health
            val report = withContext(Dispatchers.Default) {
                diagnosticsEngine.runChecks(
                    health = health,
                    healthLatencyMs = health.latencyMs,
                    phoneControl = phoneControl,
                    isHardwareEncrypted = _uiState.value.isHardwareEncrypted,
                    workerUrl = _uiState.value.settings.workerUrl
                )
            }
            _uiState.update {
                it.copy(
                    diagnosticReport = report,
                    isRunningDiagnostics = false,
                    backendReachable = health.reachable,
                    workerLatencyMs = health.latencyMs,
                    workerTtsConfigured = if (health.reachable) health.ttsConfigured else null,
                    workerVisionConfigured = if (health.reachable) health.visionConfigured else null,
                    workerWeatherConfigured = if (health.reachable) health.weatherConfigured else null,
                    workerSearchConfigured = if (health.reachable) health.searchConfigured else null,
                    workerIsLegacyHealth = health.reachable && health.isLegacyHealthFormat
                )
            }
        }
    }

    fun runSecurityScan() {
        if (_uiState.value.isScanningSecurity) return
        _uiState.update { it.copy(isScanningSecurity = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val report = securityScanner.runScan(_uiState.value.isHardwareEncrypted)
            _uiState.update { it.copy(securityReport = report, isScanningSecurity = false) }
            showBanner("Security audit complete: ${report.scannedAppCount} apps scanned, ${report.highRiskCount} high risk.")
        }
    }

    fun openAppInfo(packageName: String) {
        try {
            val intent = android.content.Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:$packageName")
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        } catch (e: Exception) {
            showBanner("Could not open app settings: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun openAccessibilitySettings() {
        try {
            val intent = android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        } catch (e: Exception) {
            showBanner("Could not open Accessibility settings.")
        }
    }

    fun updateOwnerBiometricGate(enabled: Boolean) {
        ownerSecurityManager.setBiometricGateEnabled(enabled)
        _uiState.update {
            it.copy(
                ownerSecurityConfig = ownerSecurityManager.loadConfig(),
                biometricCapability = ownerSecurityManager.checkBiometricCapability()
            )
        }
    }

    fun updateOwnerVoiceConsent(enrolled: Boolean) {
        ownerSecurityManager.setVoiceConsentEnrolled(enrolled)
        _uiState.update { it.copy(ownerSecurityConfig = ownerSecurityManager.loadConfig()) }
    }

    fun enrollOwnerPassphrase(passphrase: String): Boolean {
        val ok = ownerSecurityManager.enrollPassphrase(passphrase)
        if (ok) {
            _uiState.update { it.copy(ownerSecurityConfig = ownerSecurityManager.loadConfig()) }
            showBanner("Owner fallback passphrase saved securely (salted SHA-256).")
        } else {
            showBanner("Passphrase must be at least 4 characters.")
        }
        return ok
    }

    fun verifyOwnerPassphrase(passphrase: String): Boolean =
        ownerSecurityManager.verifyPassphrase(passphrase)

    fun clearOwnerPassphrase() {
        ownerSecurityManager.clearPassphrase()
        _uiState.update { it.copy(ownerSecurityConfig = ownerSecurityManager.loadConfig()) }
        showBanner("Owner fallback passphrase cleared.")
    }

    fun addTrustedContact(name: String, phone: String) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isEmpty() || cleanPhone.length < 3) {
            showBanner("Enter a valid contact name and phone number.")
            return
        }
        val updated = (_uiState.value.trustedContacts + TrustedContact(name = cleanName, phoneNumber = cleanPhone)).take(5)
        emergencyManager.saveTrustedContacts(updated)
        _uiState.update { it.copy(trustedContacts = updated) }
        showBanner("Trusted contact $cleanName added.")
    }

    fun removeTrustedContact(id: String) {
        val updated = _uiState.value.trustedContacts.filterNot { it.id == id }
        emergencyManager.saveTrustedContacts(updated)
        _uiState.update { it.copy(trustedContacts = updated) }
    }

    fun prepareEmergencySos(customNote: String = "", includeLocation: Boolean = true) {
        val contacts = _uiState.value.trustedContacts
        if (contacts.isEmpty()) {
            showBanner("Add at least one trusted contact first.")
            return
        }
        val loc = if (includeLocation) emergencyManager.getLastKnownLocationIfPermitted() else null
        val msg = emergencyManager.buildSosMessage(customNote, includeLocation, loc)
        _uiState.update {
            it.copy(pendingEmergencyDraft = PendingEmergencyDraft(msg, contacts, loc))
        }
    }

    fun dismissEmergencyDraft() {
        _uiState.update { it.copy(pendingEmergencyDraft = null) }
    }

    fun confirmEmergencySms() {
        val draft = _uiState.value.pendingEmergencyDraft ?: return
        _uiState.update { it.copy(pendingEmergencyDraft = null) }
        notifyActionResult(emergencyManager.openPreparedEmergencySms(draft.contacts, draft.messageBody))
    }

    fun confirmEmergencyCall() {
        val draft = _uiState.value.pendingEmergencyDraft ?: return
        val primary = draft.contacts.firstOrNull() ?: return
        _uiState.update { it.copy(pendingEmergencyDraft = null) }
        notifyActionResult(emergencyManager.dialPrimaryContact(primary))
    }

    fun saveWeatherCity(city: String) {
        val clean = city.trim().take(80)
        repo.saveWeatherCity(clean)
        _uiState.update { it.copy(weatherCity = clean) }
    }

    fun fetchLiveWeather(cityOverride: String? = null) {
        val city = (cityOverride ?: _uiState.value.weatherCity).trim()
        if (city.isEmpty()) {
            showBanner("Enter a city name for live Open-Meteo weather.")
            return
        }
        saveWeatherCity(city)
        _uiState.update {
            it.copy(
                isLoadingIntel = true,
                neuralStage = NeuralStage.RESEARCHING,
                neuralRouteLabel = "Worker /intel weather ($city)"
            )
        }
        viewModelScope.launch {
            when (val res = apiClient.fetchWeather(_uiState.value.settings.workerUrl, city)) {
                is IntelResult.Weather -> {
                    _uiState.update {
                        it.copy(
                            isLoadingIntel = false,
                            lastWeather = res.weather,
                            lastIntelSummary = res.summary,
                            lastIntelSources = res.sources,
                            lastIntelQuery = "Weather: $city",
                            lastIntelFetchedAtMillis = System.currentTimeMillis(),
                            neuralStage = NeuralStage.RESPONDING
                        )
                    }
                    appendAssistantReply(res.summary)
                }
                is IntelResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingIntel = false,
                            lastIntelSummary = res.message,
                            neuralStage = NeuralStage.ERROR,
                            neuralLastError = res.message
                        )
                    }
                    showBanner(res.message)
                }
                else -> _uiState.update { it.copy(isLoadingIntel = false) }
            }
        }
    }

    fun runLiveWebSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        _uiState.update {
            it.copy(
                isLoadingIntel = true,
                neuralStage = NeuralStage.RESEARCHING,
                neuralRouteLabel = "Worker /intel search"
            )
        }
        viewModelScope.launch {
            when (val res = apiClient.runLiveSearch(_uiState.value.settings.workerUrl, clean)) {
                is IntelResult.Search -> {
                    _uiState.update {
                        it.copy(
                            isLoadingIntel = false,
                            lastIntelSummary = res.answer,
                            lastIntelSources = res.sources,
                            lastIntelQuery = clean,
                            lastIntelFetchedAtMillis = System.currentTimeMillis(),
                            neuralStage = NeuralStage.RESPONDING
                        )
                    }
                    val sourceFooter = if (res.sources.isNotEmpty()) {
                        "\n\nSources:\n" + res.sources.take(4).joinToString("\n") {
                            val dateSuffix = it.publishedAt?.takeIf { d -> d.isNotBlank() }?.let { d -> " ($d)" } ?: ""
                            "• ${it.title}$dateSuffix: ${it.url}"
                        }
                    } else ""
                    appendAssistantReply(res.answer + sourceFooter)
                }
                is IntelResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingIntel = false,
                            lastIntelSummary = res.message,
                            neuralStage = NeuralStage.ERROR,
                            neuralLastError = res.message
                        )
                    }
                    appendAssistantReply(res.message, isError = true)
                    showBanner(res.message)
                }
                else -> _uiState.update { it.copy(isLoadingIntel = false) }
            }
        }
    }

    fun runDailyIntelligenceReport() {
        refreshDeviceInfo()
        _uiState.update { it.copy(isLoadingIntel = true) }
        val app = getApplication<Application>()
        val stateSnap = _uiState.value
        val city = stateSnap.weatherCity.trim().takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            val hasCal = DailyIntelligenceEngine.hasCalendarPermission(app)
            val events = if (hasCal) {
                withContext(Dispatchers.IO) { DailyIntelligenceEngine.readUpcomingEvents(app) }
            } else emptyList()
            val briefingRes = apiClient.fetchDailyBriefing(stateSnap.settings.workerUrl, city)
            val briefing = briefingRes as? IntelResult.Briefing
            val weather = briefing?.weather ?: stateSnap.lastWeather
            val headlines = briefing?.headlines
            val sources = briefing?.sources.orEmpty()
            val weatherNote = when {
                weather != null -> null
                briefing?.weatherError != null -> briefing.weatherError
                briefingRes is IntelResult.Error -> briefingRes.message
                else -> null
            }
            val newsNote = when {
                !headlines.isNullOrBlank() -> null
                briefing?.newsError != null -> briefing.newsError
                briefingRes is IntelResult.Error -> briefingRes.message
                else -> null
            }
            val info = _uiState.value.deviceInfo ?: phoneControl.getDeviceInfo()
            val report = DailyIntelligenceReport(
                generatedAtMillis = System.currentTimeMillis(),
                weather = weather,
                headlines = headlines,
                sources = sources,
                activeReminders = _uiState.value.reminders,
                upcomingCalendarEvents = events,
                calendarPermissionGranted = hasCal,
                memoryCount = _uiState.value.memories.size,
                deviceInfo = info,
                weatherNote = weatherNote,
                newsNote = newsNote
            )
            val text = DailyIntelligenceEngine.formatReport(report)
            _uiState.update {
                it.copy(
                    isLoadingIntel = false,
                    lastWeather = weather,
                    lastIntelSummary = text,
                    lastIntelSources = sources
                )
            }
            appendAssistantReply(text)
        }
    }

    fun analyzeVisionBitmap(bitmap: android.graphics.Bitmap, prompt: String, source: String) {
        if (_uiState.value.isAnalyzingVision) return
        _uiState.update { it.copy(isAnalyzingVision = true, lastVisionSummary = "Analyzing image…") }
        val safePrompt = prompt.trim().ifEmpty {
            if (source == "screen") "Summarize what is on this screen and highlight key actions or text."
            else "Describe what you see clearly and concisely."
        }
        viewModelScope.launch {
            val base64 = withContext(Dispatchers.Default) {
                VisionCaptureHelper.encodeBitmapToJpegBase64(bitmap)
            }
            if (base64 == null) {
                DiagnosticsLog.record("Vision", "Failed to encode captured frame")
                _uiState.update {
                    it.copy(isAnalyzingVision = false, lastVisionSummary = "Could not compress captured image.")
                }
                showBanner("Could not encode captured image.")
                return@launch
            }
            when (val res = apiClient.analyzeVision(
                workerBaseUrl = _uiState.value.settings.workerUrl,
                imageBase64 = base64,
                mimeType = "image/jpeg",
                prompt = safePrompt,
                source = source
            )) {
                is VisionResult.Success -> {
                    _uiState.update { it.copy(isAnalyzingVision = false, lastVisionSummary = res.analysis) }
                    val label = if (source == "screen") "Screen Vision" else "Camera Vision"
                    appendAssistantReply("[$label] ${res.analysis}")
                }
                is VisionResult.Error -> {
                    _uiState.update { it.copy(isAnalyzingVision = false, lastVisionSummary = res.message) }
                    showBanner(res.message)
                }
            }
        }
    }

    fun saveSmartHomeConfig(serverUrl: String, token: String) {
        val normalized = JarvisConfig.normalizeHttpsUrl(serverUrl)
        if (normalized == null) {
            showBanner("Home Assistant URL must start with https://")
            return
        }
        val existingToken = repo.loadSmartHomeToken()
        val effectiveToken = token.trim().ifEmpty { existingToken }
        if (effectiveToken.isEmpty()) {
            showBanner("Enter a Home Assistant Long-Lived Access Token.")
            return
        }
        repo.saveSmartHomeConfig(normalized, effectiveToken)
        _uiState.update {
            it.copy(smartHomeConfig = SmartHomeConfig(serverUrl = normalized, hasToken = true), smartHomeError = null)
        }
        refreshSmartHomeDevices()
    }

    fun clearSmartHomeConfig() {
        repo.clearSmartHomeConfig()
        _uiState.update {
            it.copy(smartHomeConfig = SmartHomeConfig(), smartHomeDevices = emptyList(), smartHomeError = null)
        }
    }

    fun refreshSmartHomeDevices() {
        val url = repo.loadSmartHomeUrl()
        val token = repo.loadSmartHomeToken()
        if (url.isBlank() || token.isBlank()) {
            _uiState.update { it.copy(smartHomeError = "Configure your Home Assistant HTTPS URL and token first.") }
            return
        }
        _uiState.update { it.copy(isLoadingSmartHome = true, smartHomeError = null) }
        viewModelScope.launch {
            when (val res = smartHomeClient.fetchDevices(url, token)) {
                is SmartHomeResult.Success -> {
                    _uiState.update {
                        it.copy(isLoadingSmartHome = false, smartHomeDevices = res.data, smartHomeError = null)
                    }
                }
                is SmartHomeResult.Error -> {
                    _uiState.update {
                        it.copy(isLoadingSmartHome = false, smartHomeError = res.message)
                    }
                }
            }
        }
    }

    fun toggleSmartHomeDevice(device: SmartHomeDevice, turnOn: Boolean) {
        val url = repo.loadSmartHomeUrl()
        val token = repo.loadSmartHomeToken()
        viewModelScope.launch {
            when (val res = smartHomeClient.setDeviceState(url, token, device, turnOn)) {
                is SmartHomeResult.Success -> {
                    showBanner(res.data)
                    refreshSmartHomeDevices()
                }
                is SmartHomeResult.Error -> showBanner(res.message)
            }
        }
    }

    fun openYouTubeStudio() {
        YouTubeChannelBridge.openYouTubeStudio(getApplication())
            .onSuccess { showBanner(it) }
            .onFailure { showBanner("Could not open YouTube Studio.") }
    }
    // endregion

    // region Iron Man Futuristic Suite (12 Modules)
    fun openFuturisticSuite(module: FuturisticModule = _uiState.value.activeFuturisticModule) {
        refreshFuturisticTelemetry()
        _uiState.update { it.copy(showFuturisticHub = true, activeFuturisticModule = module) }
    }

    fun closeFuturisticSuite() {
        _uiState.update { it.copy(showFuturisticHub = false) }
    }

    fun selectFuturisticModule(module: FuturisticModule) {
        _uiState.update { it.copy(activeFuturisticModule = module) }
    }

    fun setAvatarPalette(palette: AvatarPalette) {
        getApplication<Application>().getSharedPreferences("jarvis_futuristic_prefs", android.content.Context.MODE_PRIVATE)
            .edit().putString("palette", palette.name).apply()
        _uiState.update { it.copy(avatarPalette = palette) }
    }

    fun setAvatarDetail(detail: AvatarDetail) {
        getApplication<Application>().getSharedPreferences("jarvis_futuristic_prefs", android.content.Context.MODE_PRIVATE)
            .edit().putString("detail", detail.name).apply()
        _uiState.update { it.copy(avatarDetail = detail) }
    }

    fun updateGestureConfig(config: GestureConfig) {
        GestureControlEngine.saveConfig(getApplication(), config)
        _uiState.update { it.copy(gestureConfig = config) }
    }

    fun executeGestureAction(action: GestureActionType) {
        val entries = FuturisticModule.entries
        val idx = entries.indexOf(_uiState.value.activeFuturisticModule)
        when (action) {
            GestureActionType.NEXT_MODULE -> selectFuturisticModule(entries[(idx + 1) % entries.size])
            GestureActionType.PREV_MODULE -> selectFuturisticModule(entries[(idx - 1 + entries.size) % entries.size])
            GestureActionType.VOLUME_UP -> {
                val next = (_uiState.value.mediaVolumePercent + 10).coerceAtMost(100)
                setMediaVolume(next)
            }
            GestureActionType.VOLUME_DOWN -> {
                val next = (_uiState.value.mediaVolumePercent - 10).coerceAtLeast(0)
                setMediaVolume(next)
            }
            GestureActionType.MEDIA_PLAY_PAUSE -> mediaAction(MediaAction.PLAY_PAUSE)
            GestureActionType.NONE -> Unit
        }
    }

    fun refreshFuturisticTelemetry() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val snap = ExtendedHardwareMonitor.capture(app)
            val s = _uiState.value
            val activeReminders = s.reminders.count { !it.isCompleted }
            val secWarnings = (s.securityReport?.highRiskCount ?: 0) + (s.securityReport?.mediumRiskCount ?: 0)
            val evaluated = TacticalAlertManager.evaluateSystemAlerts(
                snapshot = snap,
                backendReachable = s.backendReachable,
                activeReminderCount = activeReminders,
                securityWarningCount = secWarnings,
                prefs = s.alertPrefs
            )
            // Preserve previously acknowledged status by alert ID
            val ackedIds = s.tacticalAlerts.filter { it.acknowledged }.map { it.id }.toSet()
            val merged = evaluated.map { if (it.id in ackedIds) it.copy(acknowledged = true) else it }
            _uiState.update { it.copy(hardwareSnapshot = snap, tacticalAlerts = merged) }
        }
    }

    fun updateAlertPreferences(prefs: AlertPreferences) {
        TacticalAlertManager.savePrefs(getApplication(), prefs)
        _uiState.update { it.copy(alertPrefs = prefs) }
        refreshFuturisticTelemetry()
    }

    fun acknowledgeTacticalAlert(id: String) {
        _uiState.update { state ->
            state.copy(tacticalAlerts = state.tacticalAlerts.map { if (it.id == id) it.copy(acknowledged = true) else it })
        }
    }

    fun clearAcknowledgedAlerts() {
        _uiState.update { state ->
            state.copy(tacticalAlerts = state.tacticalAlerts.filterNot { it.acknowledged })
        }
    }

    fun triggerTestTacticalAlert() {
        val app = getApplication<Application>()
        val testAlert = TacticalAlert(
            id = "test_${System.currentTimeMillis()}",
            category = TacticalAlertCategory.SYSTEM,
            severity = TacticalAlertSeverity.WARNING,
            title = "Tactical Alert Test",
            message = "Diagnostic test alert verified. Sound & notification preferences applied."
        )
        TacticalAlertManager.playAlertTone(testAlert.severity, _uiState.value.alertPrefs.soundEffectsEnabled)
        val notified = TacticalAlertManager.postSystemNotificationIfAllowed(app, testAlert)
        _uiState.update { it.copy(tacticalAlerts = listOf(testAlert) + it.tacticalAlerts) }
        showBanner(if (notified) "Test alert notification sent." else "Test alert added inside HUD (notification permission not granted).")
    }

    fun scanObjectBitmap(bitmap: android.graphics.Bitmap) {
        if (_uiState.value.isScanningObject) return
        _uiState.update {
            it.copy(
                isScanningObject = true,
                objectScanError = null,
                neuralStage = NeuralStage.VISION,
                neuralRouteLabel = "Worker /vision 3D object scan"
            )
        }
        viewModelScope.launch {
            val base64 = withContext(Dispatchers.Default) {
                VisionCaptureHelper.encodeBitmapToJpegBase64(bitmap)
            }
            if (base64 == null) {
                _uiState.update {
                    it.copy(
                        isScanningObject = false,
                        objectScanError = "Could not compress camera frame.",
                        neuralStage = NeuralStage.ERROR
                    )
                }
                return@launch
            }
            val prompt = "Identify the primary physical object in view. Reply strictly in JSON with keys: " +
                "name (short object name), category (e.g. Electronics, Tool, Container), " +
                "confidence (e.g. High / Medium / Low), explanation (1-2 concise sentences)."
            when (val res = apiClient.analyzeVision(
                workerBaseUrl = _uiState.value.settings.workerUrl,
                imageBase64 = base64,
                mimeType = "image/jpeg",
                prompt = prompt,
                source = "camera"
            )) {
                is VisionResult.Success -> {
                    val parsed = parseObjectScanResult(res.analysis)
                    _uiState.update {
                        it.copy(
                            isScanningObject = false,
                            lastScanResult = parsed,
                            objectScanError = null,
                            neuralStage = NeuralStage.RESPONDING
                        )
                    }
                }
                is VisionResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isScanningObject = false,
                            objectScanError = res.message,
                            neuralStage = NeuralStage.ERROR,
                            neuralLastError = res.message
                        )
                    }
                }
            }
        }
    }

    private fun parseObjectScanResult(raw: String): ObjectScanResult {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val obj = runCatching { org.json.JSONObject(raw.substring(start, end + 1)) }.getOrNull()
            if (obj != null) {
                val name = obj.optString("name").ifBlank { "Detected Object" }
                val cat = obj.optString("category").ifBlank { "Physical Object" }
                val conf = obj.optString("confidence").ifBlank { "Estimated" }
                val exp = obj.optString("explanation").ifBlank { raw.take(180) }
                return ObjectScanResult(
                    objectName = name,
                    category = cat,
                    confidenceLabel = conf,
                    summary = exp,
                    shape = ScannerShape.fromObjectName("$name $cat")
                )
            }
        }
        val firstPhrase = raw.lines().firstOrNull { it.isNotBlank() }?.take(48) ?: "Scanned Object"
        return ObjectScanResult(
            objectName = firstPhrase,
            category = "Visual Match",
            confidenceLabel = "Estimated",
            summary = raw.trim().take(240),
            shape = ScannerShape.fromObjectName(raw)
        )
    }

    fun generateInventionProject(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.isGeneratingInvention) return
        _uiState.update {
            it.copy(
                isGeneratingInvention = true,
                inventionError = null,
                neuralStage = NeuralStage.REASONING,
                neuralRouteLabel = "Worker /chat invention blueprint"
            )
        }
        val sysMsg = ChatMessage(
            role = ChatRole.USER,
            content = "Design an engineering concept blueprint for: \"$clean\". " +
                "Return strictly valid JSON with keys: title, summary, technical_description, build_plan, safety_notes, " +
                "components (array of strings), blueprint_nodes (array of 4 objects with id, label, x 0.15-0.85, y 0.2-0.8, kind), " +
                "blueprint_edges (array of objects with from, to, label)."
        )
        viewModelScope.launch {
            when (val res = apiClient.sendChat(
                workerBaseUrl = _uiState.value.settings.workerUrl,
                history = listOf(sysMsg),
                memoryContext = null,
                language = "en"
            )) {
                is ApiResult.Success -> {
                    val project = InventionRepository.parseFromAiResponse(clean, res.reply)
                    val next = listOf(project) + _uiState.value.inventionProjects
                    InventionRepository.saveAll(getApplication(), next)
                    _uiState.update {
                        it.copy(
                            isGeneratingInvention = false,
                            inventionProjects = next,
                            inventionError = null,
                            neuralStage = NeuralStage.RESPONDING
                        )
                    }
                }
                is ApiResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isGeneratingInvention = false,
                            inventionError = res.message,
                            neuralStage = NeuralStage.ERROR,
                            neuralLastError = res.message
                        )
                    }
                }
            }
        }
    }

    fun updateInventionProject(updated: InventionProject) {
        val next = _uiState.value.inventionProjects.map { if (it.id == updated.id) updated else it }
            .sortedByDescending { it.updatedAtMillis }
        InventionRepository.saveAll(getApplication(), next)
        _uiState.update { it.copy(inventionProjects = next) }
    }

    fun deleteInventionProject(id: String) {
        val next = _uiState.value.inventionProjects.filterNot { it.id == id }
        InventionRepository.saveAll(getApplication(), next)
        _uiState.update { it.copy(inventionProjects = next) }
    }
    // endregion

    // region V3 Master AI Evolution Studio (16 Modules)
    fun openV3Studio(module: V3Module = _uiState.value.activeV3Module) {
        _uiState.update { it.copy(showV3Studio = true, activeV3Module = module, v3Error = null) }
        if (module == V3Module.MODEL_ROUTER && _uiState.value.routerProviders.isEmpty()) {
            refreshModelRouterStatus()
        }
    }

    fun closeV3Studio() {
        _uiState.update { it.copy(showV3Studio = false) }
    }

    fun selectV3Module(module: V3Module) {
        _uiState.update { it.copy(activeV3Module = module, v3Error = null) }
        if (module == V3Module.MODEL_ROUTER && _uiState.value.routerProviders.isEmpty()) {
            refreshModelRouterStatus()
        }
    }

    fun setScreenIntelEnabled(enabled: Boolean) {
        _uiState.update { it.copy(screenIntelEnabled = enabled) }
    }

    fun startTakeOverTask(goal: String) {
        val plan = TakeOverTaskEngine.buildExecutionPlan(goal)
        _uiState.update { it.copy(takeOverSession = plan.copy(phase = TakeOverPhase.EXECUTION)) }
        advanceTakeOverSession()
    }

    private fun advanceTakeOverSession() {
        val session = _uiState.value.takeOverSession ?: return
        if (session.phase == TakeOverPhase.PAUSED || session.phase == TakeOverPhase.CANCELLED) return
        val nextIndex = session.steps.indexOfFirst { it.status == TaskStepStatus.PENDING || it.status == TaskStepStatus.WAITING_APPROVAL }
        if (nextIndex == -1) {
            val finishedPhase = TakeOverTaskEngine.completionPhase(session)
            val doneSession = session.copy(phase = finishedPhase, updatedAtMillis = System.currentTimeMillis())
            _uiState.update { it.copy(takeOverSession = doneSession.copy(report = TakeOverTaskEngine.buildCompletionReport(doneSession))) }
            return
        }
        val step = session.steps[nextIndex]
        if (step.requiresApproval && step.status != TaskStepStatus.WAITING_APPROVAL) {
            val updatedSteps = session.steps.toMutableList()
            updatedSteps[nextIndex] = step.copy(status = TaskStepStatus.WAITING_APPROVAL)
            val awaiting = session.copy(phase = TakeOverPhase.APPROVAL, steps = updatedSteps, updatedAtMillis = System.currentTimeMillis())
            _uiState.update { it.copy(takeOverSession = awaiting.copy(report = TakeOverTaskEngine.buildCompletionReport(awaiting))) }
            return
        }
        if (step.status == TaskStepStatus.WAITING_APPROVAL) return

        executeTakeOverStep(nextIndex)
    }

    private fun executeTakeOverStep(index: Int) {
        val session = _uiState.value.takeOverSession ?: return
        val step = session.steps.getOrNull(index) ?: return
        val runningSteps = session.steps.toMutableList()
        runningSteps[index] = step.copy(status = TaskStepStatus.RUNNING)
        _uiState.update { it.copy(takeOverSession = session.copy(phase = TakeOverPhase.EXECUTION, steps = runningSteps)) }

        viewModelScope.launch {
            // success means the operation actually ran; verified means its outcome was independently confirmed.
            val outcome: Triple<Boolean, String, Boolean> = when (step.toolName) {
                "universal-voice-parser" -> {
                    val parsed = NaturalCommandParser.parse(session.goal)
                    if (parsed !is ParsedCommand.None) {
                        Triple(true, "Recognized ${parsed::class.simpleName}", true)
                    } else {
                        Triple(false, "Could not match a direct Android intent", false)
                    }
                }
                "phone-control" -> {
                    val parsed = NaturalCommandParser.parse(session.goal)
                    if (parsed !is ParsedCommand.None) {
                        handleParsedCommand(parsed)
                        Triple(true, "Dispatched ${parsed::class.simpleName}; Android result is not independently verified here.", false)
                    } else {
                        Triple(false, "No matching phone control action", false)
                    }
                }
                "intel-search" -> {
                    when (val res = apiClient.runLiveSearch(_uiState.value.settings.workerUrl, session.goal)) {
                        is IntelResult.Search -> {
                            val sources = res.sources.take(5).joinToString("\n") { "- ${it.title}: ${it.url}" }
                            Triple(true, (res.answer.take(900) + if (sources.isNotBlank()) "\nSources:\n$sources" else ""), false)
                        }
                        is IntelResult.Error -> Triple(false, "Live intelligence search failed: ${res.message}", false)
                        else -> Triple(false, "Live intelligence returned no searchable result.", false)
                    }
                }
                "ai-council" -> {
                    val council = IntelligenceCouncilEngine.runCouncil(
                        apiClient = apiClient,
                        workerBaseUrl = _uiState.value.settings.workerUrl,
                        query = session.goal,
                        selectedRoles = listOf(CouncilRole.RESEARCH, CouncilRole.REASONING, CouncilRole.ENGINEERING, CouncilRole.VERIFICATION)
                    )
                    _uiState.update { it.copy(councilResult = council) }
                    if (council.opinions.any { it.ok }) {
                        Triple(true, council.finalAnswer.take(1100), false)
                    } else {
                        Triple(false, "AI Council could not complete: ${council.finalAnswer.take(250)}", false)
                    }
                }
                "science-engine" -> {
                    val prompt = "Analyze this scientific/technical question: \"${session.goal}\". Separate established evidence from hypotheses, give a testable experiment plan, and never invent sources."
                    when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)), "auto")) {
                        is ApiResult.Success -> {
                            val report = IntelligenceCouncilEngine.parseScienceReport(session.goal, res.reply)
                            _uiState.update { it.copy(scienceReport = report) }
                            Triple(true, report.evidenceSummary.take(700) + "\nExperiment: " + report.experimentPlan.take(350), false)
                        }
                        is ApiResult.Error -> Triple(false, "Science analysis failed: ${res.message}", false)
                    }
                }
                "what-if-engine" -> {
                    val prompt = "Compare realistic what-if options for: \"${session.goal}\". Return JSON options with benefits, risks and estimated_cost; explicitly state assumptions and uncertainty."
                    when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)), "auto")) {
                        is ApiResult.Success -> {
                            val report = IntelligenceCouncilEngine.parseWhatIfReport(session.goal, res.reply)
                            _uiState.update { it.copy(whatIfReport = report) }
                            Triple(true, report.options.joinToString("\n") { "${it.name}: ${it.outcome}; risks: ${it.risks}; estimated cost: ${it.estimatedCost}" }.take(1000), false)
                        }
                        is ApiResult.Error -> Triple(false, "What-if analysis failed: ${res.message}", false)
                    }
                }
                "reasoning-planner", "model-router" -> {
                    val res = apiClient.sendChat(
                        workerBaseUrl = _uiState.value.settings.workerUrl,
                        history = listOf(ChatMessage(role = ChatRole.USER, content = "Briefly break down step \"${step.title}\" for goal \"${session.goal}\" in 1 sentence.")),
                        language = "auto"
                    )
                    when (res) {
                        is ApiResult.Success -> Triple(true, "Plan generated; this does not mean the requested task was executed: ${res.reply.take(150)}", false)
                        is ApiResult.Error -> Triple(false, "Planning unavailable: ${res.message}", false)
                    }
                }
                else -> Triple(false, "No executable integration is connected for '${step.toolName}'. This step was not run.", false)
            }

            val latest = _uiState.value.takeOverSession ?: return@launch
            if (latest.phase == TakeOverPhase.CANCELLED) return@launch
            val finalSteps = latest.steps.toMutableList()
            if (index in finalSteps.indices) {
                finalSteps[index] = finalSteps[index].copy(
                    status = if (outcome.first) TaskStepStatus.DONE else TaskStepStatus.FAILED,
                    output = outcome.second,
                    verified = outcome.third
                )
            }
            val updated = latest.copy(steps = finalSteps, updatedAtMillis = System.currentTimeMillis())
            _uiState.update { it.copy(takeOverSession = updated.copy(report = TakeOverTaskEngine.buildCompletionReport(updated))) }
            advanceTakeOverSession()
        }
    }

    fun approveTakeOverStep(stepId: String) {
        val session = _uiState.value.takeOverSession ?: return
        val idx = session.steps.indexOfFirst { it.id == stepId }
        if (idx >= 0) executeTakeOverStep(idx)
    }

    fun skipTakeOverStep(stepId: String) {
        val session = _uiState.value.takeOverSession ?: return
        val updatedSteps = session.steps.map {
            if (it.id == stepId) it.copy(status = TaskStepStatus.SKIPPED, output = "Skipped by user") else it
        }
        val next = session.copy(phase = TakeOverPhase.EXECUTION, steps = updatedSteps, updatedAtMillis = System.currentTimeMillis())
        _uiState.update { it.copy(takeOverSession = next.copy(report = TakeOverTaskEngine.buildCompletionReport(next))) }
        advanceTakeOverSession()
    }

    fun pauseTakeOverTask() {
        _uiState.update { s ->
            s.copy(takeOverSession = s.takeOverSession?.copy(phase = TakeOverPhase.PAUSED, updatedAtMillis = System.currentTimeMillis()))
        }
    }

    fun resumeTakeOverTask() {
        _uiState.update { s ->
            s.copy(takeOverSession = s.takeOverSession?.copy(phase = TakeOverPhase.EXECUTION, updatedAtMillis = System.currentTimeMillis()))
        }
        advanceTakeOverSession()
    }

    fun cancelTakeOverTask() {
        _uiState.update { s ->
            val cancelled = s.takeOverSession?.copy(phase = TakeOverPhase.CANCELLED, updatedAtMillis = System.currentTimeMillis())
            s.copy(takeOverSession = cancelled?.copy(report = TakeOverTaskEngine.buildCompletionReport(cancelled)))
        }
    }

    fun runIntelligenceCouncil(query: String, roles: List<CouncilRole>) {
        _uiState.update { it.copy(isRunningCouncil = true, v3Error = null) }
        viewModelScope.launch {
            val res = IntelligenceCouncilEngine.runCouncil(
                apiClient = apiClient,
                workerBaseUrl = _uiState.value.settings.workerUrl,
                query = query,
                selectedRoles = roles
            )
            _uiState.update { it.copy(isRunningCouncil = false, councilResult = res) }
        }
    }

    fun refreshModelRouterStatus() {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val list = v3ApiClient.fetchRouterCapabilities(_uiState.value.settings.workerUrl)
            _uiState.update { it.copy(isV3Busy = false, routerProviders = list) }
        }
    }


    fun runSelectedProject(projectKey: String, query: String) {
        val q = query.trim()
        if (q.isBlank()) { _uiState.update { it.copy(v3Error = "Enter a goal or question first.") }; return }
        _uiState.update { it.copy(selectedProjectBusy = true, selectedProjectResult = null, v3Error = null) }
        viewModelScope.launch {
            val worker = _uiState.value.settings.workerUrl
            val output = try {
                when (projectKey) {
                    "INFINITY_MIND" -> {
                        val c = IntelligenceCouncilEngine.runCouncil(apiClient, worker, q, listOf(CouncilRole.RESEARCH, CouncilRole.REASONING, CouncilRole.ENGINEERING, CouncilRole.VERIFICATION))
                        "INFINITY MIND\n\n${c.finalAnswer}\n\nUncertainties:\n${c.disagreements.joinToString("\n")}"
                    }
                    "PHOENIX_PROTOCOL" -> {
                        runSelfDiagnostics()
                        val p = "Phoenix Protocol defensive maintenance review for: " + q + ". Diagnostic context: " + (_uiState.value.diagnosticReport?.toString() ?: "Diagnostics requested; report may still be collecting.") + ". Return risks, causes, repair proposal, isolated test plan and rollback. Never claim a patch was applied or tested; require human approval."
                        when (val r = apiClient.sendChat(worker, listOf(ChatMessage(role = ChatRole.USER, content = p)), "auto")) {
                            is ApiResult.Success -> "PHOENIX PROTOCOL — PROPOSAL ONLY\n\n${r.reply}\n\nNo files changed; no repair applied."
                            is ApiResult.Error -> "Phoenix failed: " + r.message
                        }
                    }
                    "MULTIVERSE" -> {
                        val p = "Compare at least three realistic scenarios for: " + q + ". Return JSON options(name,outcome,benefits,risks,estimated_cost), assumptions and uncertainty. Label estimates."
                        when (val r = apiClient.sendChat(worker, listOf(ChatMessage(role = ChatRole.USER, content = p)), "auto")) {
                            is ApiResult.Success -> {
                                val w = IntelligenceCouncilEngine.parseWhatIfReport(q, r.reply)
                                w.options.joinToString("\n\n") { it.name + "\nOutcome: " + it.outcome + "\nBenefits: " + it.benefits + "\nRisks: " + it.risks + "\nCost: " + it.estimatedCost } + "\nAssumptions: " + w.assumptions + "\nUncertainty: " + w.uncertaintyNote
                            }
                            is ApiResult.Error -> "Multiverse failed: " + r.message
                        }
                    }
                    "INTENT_ZERO" -> {
                        val parsed = NaturalCommandParser.parse(q)
                        val p = "Intent Zero: interpret this ambiguous/incomplete request: " + q + ". Return likely intent, confidence, missing information, one clarification question, and side-effect risk. Do not execute."
                        when (val r = apiClient.sendChat(worker, listOf(ChatMessage(role = ChatRole.USER, content = p)), "auto")) {
                            is ApiResult.Success -> "INTENT ZERO\nLocal parser: " + (if (parsed is ParsedCommand.None) "no direct command" else parsed::class.simpleName) + "\n\n" + r.reply + "\nNo action executed."
                            is ApiResult.Error -> "Intent Zero failed: " + r.message
                        }
                    }
                    "ATOMFORGE" -> askSelectedProject(worker, "AtomForge engineering concept for " + q + ": purpose, architecture, components/materials, cost range with currency assumptions, feasibility, risks, prototype steps and tests. Label estimates; never invent supplier quotes.")
                    "WORLD_DECODER" -> when (val r = apiClient.runLiveSearch(worker, q)) {
                        is IntelResult.Search -> "WORLD DECODER\n\n" + r.answer + "\n\nSources:\n" + r.sources.joinToString("\n") { "- " + it.title + ": " + it.url }
                        is IntelResult.Error -> "World Decoder failed: " + r.message
                        else -> "No usable live-search result."
                    }
                    "QUANTUM_LENS" -> askSelectedProject(worker, "Quantum Lens classical optimization (do not claim quantum hardware) for " + q + ": variables, constraints, objective, assumptions, candidates, tradeoffs, sensitivity and recommendation. Label estimates.")
                    "GODFORGE" -> "GODFORGE — BUILD PROPOSAL\n\n" + askSelectedProject(worker, "GodForge software architecture and code proposal for " + q + ". Include modules, code, tests, security review and integration steps. Do not claim compiled, sandboxed or integrated. Human approval required before integration.") + "\n\nNot written into app or executed."
                    "UNIVERSAL_PHONE_COMMAND" -> "UNIVERSAL PHONE COMMAND — ACTION PLAN\n\n" + askSelectedProject(worker, "Create prioritized Android phone workflow for " + q + " including tasks, reminder suggestions, required permissions and confirmation gates. Do not claim anything scheduled or execute calls/messages/deletions/settings changes.") + "\n\nPlan only; no phone action executed."
                    "MIRROR_MIND" -> askSelectedProject(worker, "PROJECT MIRROR MIND. Build a decision digital-twin simulation for: " + q + ". Compare at least 3 plausible futures, causal factors, best/base/worst outcomes, leading indicators, reversible vs irreversible choices, and a low-risk experiment. State assumptions and uncertainty; do not present forecasts as facts.")
                    "NEURAL_UNIVERSE" -> askSelectedProject(worker, "PROJECT NEURAL UNIVERSE. Build a structured knowledge map for: " + q + ". Identify core concepts, related concepts, causal links, dependencies, contradictions, and unexplored connections. Return a readable node-and-edge map plus questions that could expand it.")
                    "REALITY_SCANNER" -> askSelectedProject(worker, "PROJECT REALITY SCANNER. Analyze the real-world scene or object described by the user: " + q + ". Identify visible/claimed components, likely purpose, observable clues versus assumptions, possible hazards, and safe next checks. If no image or visual description is supplied, ask for one; never pretend to see the camera.")
                    "TIMEWEAVER" -> askSelectedProject(worker, "PROJECT TIMEWEAVER. Create a timeline simulation for goal: " + q + ". Give milestones, dependencies, optimistic/realistic/conservative timelines, delay consequences, decision checkpoints, and measurable early warning indicators. Label estimates and assumptions.")
                    "SHADOW_SENTINEL" -> askSelectedProject(worker, "PROJECT SHADOW SENTINEL. Act as an independent adversarial safety reviewer for: " + q + ". Find abuse cases, hidden assumptions, privacy/security risks, failure modes, and unsafe instructions. Give severity, likelihood, mitigations, and a safe test checklist. Do not execute anything.")
                    "LIVING_INTERFACE" -> askSelectedProject(worker, "PROJECT LIVING INTERFACE. Design an adaptive JARVIS interface for the current task: " + q + ". Select the best screen mode, widgets, visual hierarchy, live status indicators, interaction flow, accessibility behavior, and transitions. Return a concrete Compose UI specification and state model.")
                    "DISCOVERY_ENGINE" -> askSelectedProject(worker, "PROJECT DISCOVERY ENGINE. Investigate the topic or dataset described: " + q + ". Find non-obvious patterns, competing explanations, testable hypotheses, experiments, and what evidence would disprove each hypothesis. Separate discovery from speculation.")
                    "TRUTH_ENGINE" -> askSelectedProject(worker, "PROJECT TRUTH ENGINE. Audit this claim or answer: " + q + ". Separate verified facts, unsupported claims, inferences, and unknowns; provide confidence with reasons, evidence needed, and source links only when actually available. Never fabricate citations.")
                    "MEMORY_PALACE" -> askSelectedProject(worker, "PROJECT MEMORY PALACE. Organize the information supplied in this request: " + q + ". Produce a structured memory map with entities, projects, decisions, reasons, dates if supplied, links, and unresolved questions. Do not claim it was permanently saved.")
                    "COUNCIL_OF_MINDS" -> {
                        val c = IntelligenceCouncilEngine.runCouncil(apiClient, worker, q, listOf(CouncilRole.RESEARCH, CouncilRole.REASONING, CouncilRole.ENGINEERING, CouncilRole.PLANNING, CouncilRole.VERIFICATION))
                        "COUNCIL OF MINDS\\n\\n${c.finalAnswer}\\n\\nDisagreements / uncertainties:\\n${c.disagreements.joinToString("\\n")}"
                    }
                    else -> "Unknown project key: " + projectKey
                }
            } catch (e: Exception) { "Project failed safely: " + (e.localizedMessage ?: "Unknown error") }
            _uiState.update { it.copy(selectedProjectBusy = false, selectedProjectResult = output) }
        }
    }

    private suspend fun askSelectedProject(worker: String, prompt: String): String =
        when (val r = apiClient.sendChat(worker, listOf(ChatMessage(role = ChatRole.USER, content = prompt)), "auto")) {
            is ApiResult.Success -> r.reply
            is ApiResult.Error -> "AI request failed: " + r.message
        }

    fun runScienceAnalysis(query: String) {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val prompt = "Act as a Scientific Discovery Engine. For \"$query\", return STRICTLY JSON with keys: " +
                "evidence (established facts), hypotheses (array of testable unproven hypotheses), " +
                "experiment_plan (practical validation steps), sources (array of named peer-reviewed fields/standards/papers—never invent URLs)."
            when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)), "auto")) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(isV3Busy = false, scienceReport = IntelligenceCouncilEngine.parseScienceReport(query, res.reply))
                }
                is ApiResult.Error -> _uiState.update { it.copy(isV3Busy = false, v3Error = res.message) }
            }
        }
    }

    fun runWhatIfAnalysis(scenario: String) {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val prompt = "Perform a What-If scenario comparison for \"$scenario\". Return STRICTLY JSON with keys: " +
                "options (array of objects with name, outcome, benefits, risks, estimated_cost), " +
                "assumptions (string), uncertainty (string)."
            when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)), "auto")) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(isV3Busy = false, whatIfReport = IntelligenceCouncilEngine.parseWhatIfReport(scenario, res.reply))
                }
                is ApiResult.Error -> _uiState.update { it.copy(isV3Busy = false, v3Error = res.message) }
            }
        }
    }

    fun updateDigitalTwinParams(params: DigitalTwinParams) {
        _uiState.update { it.copy(digitalTwinParams = params) }
    }

    fun addRobotDevice(device: RobotDevice) {
        _uiState.update { it.copy(robotDevices = it.robotDevices + device) }
    }

    fun updateRobotDevice(updated: RobotDevice) {
        _uiState.update { s -> s.copy(robotDevices = s.robotDevices.map { if (it.id == updated.id) updated else it }) }
    }

    fun removeRobotDevice(id: String) {
        _uiState.update { s -> s.copy(robotDevices = s.robotDevices.filterNot { it.id == id }) }
    }

    fun updateActiveMesh(mesh: Mesh3D) {
        _uiState.update { it.copy(activeMesh = mesh) }
    }

    fun generateV3Image(prompt: String, style: String, aspectRatio: String, sourceBase64: String?) {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val img = v3ApiClient.generateImage(_uiState.value.settings.workerUrl, prompt, style, aspectRatio, sourceBase64)
            _uiState.update { it.copy(isV3Busy = false, generatedImage = img, v3Error = img.error) }
        }
    }

    fun generateVideoProject(prompt: String) {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val genPrompt = "Create a short video production package for: \"$prompt\". Return STRICTLY JSON with keys: " +
                "script (string), storyboard (array of scene descriptions), subtitles (SRT formatted string), " +
                "voiceover_notes (string), editing_instructions (string)."
            when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = genPrompt)), "auto")) {
                is ApiResult.Success -> {
                    val raw = res.reply
                    val s = raw.indexOf('{'); val e = raw.lastIndexOf('}')
                    val json = if (s >= 0 && e > s) runCatching { org.json.JSONObject(raw.substring(s, e + 1)) }.getOrNull() else null
                    val script = json?.optString("script")?.ifBlank { raw } ?: raw
                    val storyboard = buildList {
                        val arr = json?.optJSONArray("storyboard")
                        if (arr != null) for (i in 0 until arr.length()) arr.optString(i).takeIf(String::isNotBlank)?.let(::add)
                    }.ifEmpty { listOf("Scene 1: Opening hook", "Scene 2: Main visual demonstration", "Scene 3: Summary & call to action") }
                    val renderAttempt = v3ApiClient.requestVideoRender(_uiState.value.settings.workerUrl, prompt, script)
                    val project = VideoProjectResult(
                        prompt = prompt,
                        script = script,
                        storyboard = storyboard,
                        subtitles = json?.optString("subtitles").orEmpty(),
                        voiceoverNotes = json?.optString("voiceover_notes").orEmpty(),
                        editingInstructions = json?.optString("editing_instructions").orEmpty(),
                        videoUrl = renderAttempt.getOrNull(),
                        videoRenderNote = renderAttempt.exceptionOrNull()?.message.orEmpty()
                    )
                    _uiState.update { it.copy(isV3Busy = false, videoProject = project) }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isV3Busy = false, v3Error = res.message) }
            }
        }
    }

    fun generateWebsiteProject(prompt: String, existingHtml: String?) {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val webPrompt = if (existingHtml.isNullOrBlank()) {
                "Generate a single self-contained responsive HTML5 document (inline <style> and optional small vanilla <script>, no external CDNs) for: \"$prompt\". Output ONLY the HTML code starting with <!DOCTYPE html>."
            } else {
                "Update this HTML5 document based on the request: \"$prompt\". Output ONLY the updated HTML code starting with <!DOCTYPE html>.\n\n$existingHtml"
            }
            when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = webPrompt)), "auto")) {
                is ApiResult.Success -> {
                    val html = res.reply
                        .replace(Regex("^```html\\s*", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("^```\\s*"), "")
                        .replace(Regex("```\\s*$"), "")
                        .trim()
                    val draft = GeneratedWebsiteProject(
                        title = prompt.take(36),
                        prompt = prompt,
                        html = html,
                        css = "",
                        js = ""
                    )
                    val checked = draft.copy(checkNotes = WebAndCodeChecks.checkHtmlProject(draft))
                    _uiState.update { it.copy(isV3Busy = false, websiteProject = checked) }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isV3Busy = false, v3Error = res.message) }
            }
        }
    }

    fun generateCodeLabProject(language: String, prompt: String) {
        _uiState.update { it.copy(isV3Busy = true, v3Error = null) }
        viewModelScope.launch {
            val p = "Write clean, production-quality $language code for: \"$prompt\". Return only the code without markdown prose."
            when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = p)), "auto")) {
                is ApiResult.Success -> {
                    val code = res.reply
                        .replace(Regex("^```[a-zA-Z]*\\s*"), "")
                        .replace(Regex("```\\s*$"), "")
                        .trim()
                    val project = CodeLabProject(
                        title = prompt.take(36),
                        language = language,
                        code = code,
                        staticIssues = WebAndCodeChecks.checkCodeStatic(language, code)
                    )
                    _uiState.update { it.copy(isV3Busy = false, codeProject = project) }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isV3Busy = false, v3Error = res.message) }
            }
        }
    }

    fun updateCodeLabProject(project: CodeLabProject) {
        _uiState.update { it.copy(codeProject = project) }
    }

    fun setFemaleVoiceEnabled(enabled: Boolean) {
        val s = _uiState.value.settings
        voiceManager.setVoiceGender(enabled)
        if (!enabled) {
            voiceManager.configureVoice(
                language = s.voiceLanguage,
                rate = s.speechSpeed,
                pitch = s.speechPitch,
                useCustomVoice = s.customVoiceEnabled
            )
        }
        _uiState.update { it.copy(femaleVoiceEnabled = enabled) }
    }

    fun previewFemaleVoice() {
        val sample = when (_uiState.value.settings.voiceLanguage) {
            VoiceLanguage.UR_PK -> "سلام، میں جاروس اسسٹنٹ ہوں۔ تمام سسٹم تیار ہیں۔"
            VoiceLanguage.HI_IN -> "नमस्ते, मैं जार्विस असिस्टेंट हूँ। सभी सिस्टम तैयार हैं।"
            else -> "Hello! Holographic assistant mode is active and ready for your command."
        }
        voiceManager.speak(sample, _uiState.value.settings.voiceLanguage)
    }
    // endregion

    // region YouTube Creator Command Center & Official vidIQ MCP
    fun openCreatorCenter() {
        _uiState.update { it.copy(showCreatorCenter = true) }
    }

    fun closeCreatorCenter() {
        _uiState.update { it.copy(showCreatorCenter = false) }
    }

    fun setVidIqUseWorkerAdapter(enabled: Boolean) {
        _uiState.update {
            it.copy(
                vidIqSession = it.vidIqSession.copy(
                    useWorkerAdapter = enabled,
                    lastError = null
                )
            )
        }
    }

    private fun activeVidIqEndpoint(): String {
        val state = _uiState.value
        return if (state.vidIqSession.useWorkerAdapter) {
            state.settings.workerUrl.trimEnd('/') + "/creator/mcp"
        } else {
            VidIqSessionStatus.OFFICIAL_VIDIQ_MCP_URL
        }
    }

    private fun handleCreatorVoiceAction(actionKey: String, query: String) {
        openCreatorCenter()
        when (actionKey) {
            "CONNECT_VIDIQ" -> {
                startVidIqOAuth(getApplication())
                appendAssistantReply(
                    "Opening YouTube Creator Command Center to connect official vidIQ via browser OAuth 2.0 (PKCE). You can also use Read-Only API Key Mode inside Creator Hub."
                )
            }
            "GROWTH_REPORT" -> {
                runCreatorCategoryAction(McpToolCategory.ANALYTICS, query)
                appendAssistantReply(
                    if (_uiState.value.vidIqSession.isConnected)
                        "Checking your live vidIQ channel analytics & growth report…"
                    else
                        "Opened Creator Hub. Connect vidIQ for real private channel growth metrics — generating a growth strategy guide now."
                )
            }
            "SEO_CHECK" -> {
                runCreatorCategoryAction(McpToolCategory.SEO, query)
                appendAssistantReply(
                    if (_uiState.value.vidIqSession.isConnected)
                        "Running your discovered vidIQ SEO tool for: $query"
                    else
                        "Opened Creator Hub for SEO review. Connect vidIQ for live scoring — generating an AI SEO checklist now."
                )
            }
            "COMPETITOR_TRENDING" -> {
                runCreatorCategoryAction(McpToolCategory.COMPETITORS, query)
                appendAssistantReply(
                    if (_uiState.value.vidIqSession.isConnected)
                        "Scanning vidIQ competitor & trending video tools…"
                    else
                        "Opened Creator Hub Competitors tab. Connect vidIQ for real trending outlier data — preparing research prompts now."
                )
            }
            "KEYWORD_RESEARCH" -> {
                runCreatorCategoryAction(McpToolCategory.KEYWORDS, query)
                appendAssistantReply(
                    if (_uiState.value.vidIqSession.isConnected)
                        "Running vidIQ keyword research tool…"
                    else
                        "Opened Creator Hub SEO & Keywords tab. Connect vidIQ for live search volume & competition scores — drafting keyword ideas now."
                )
            }
            "PREPARE_UPLOAD" -> {
                appendAssistantReply(
                    "Opened Creator Hub Upload / Edit tab. Draft your title, description, tags, and thumbnail safely — every change requires your confirmation before running."
                )
            }
            else -> {
                appendAssistantReply("Opened YouTube Creator Command Center.")
            }
        }
    }

    fun startVidIqOAuth(context: android.content.Context) {
        if (_uiState.value.isCreatorBusy) return
        _uiState.update {
            it.copy(
                isCreatorBusy = true,
                vidIqSession = it.vidIqSession.copy(
                    connectionState = VidIqConnectionState.AUTHORIZING,
                    lastError = null
                )
            )
        }
        viewModelScope.launch {
            val metaResult = VidIqOAuthManager.discoverOAuthMetadata(VidIqSessionStatus.OFFICIAL_VIDIQ_MCP_URL)
            val metadata = metaResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.ERROR,
                            lastError = "vidIQ OAuth discovery failed: ${err.localizedMessage ?: "endpoint unreachable"}. You can retry or use API Key Read-Only Mode."
                        )
                    )
                }
                return@launch
            }
            val regEndpoint = metadata.registrationEndpoint
            if (regEndpoint.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.ERROR,
                            lastError = "vidIQ did not expose automatic dynamic client registration on this server. Configure VIDIQ_OAUTH_CLIENT_ID on the Worker adapter or use API Key Read-Only Mode."
                        )
                    )
                }
                return@launch
            }
            val clientId = VidIqOAuthManager.registerPublicClient(
                registrationEndpoint = regEndpoint,
                redirectUri = VidIqSessionStatus.OAUTH_REDIRECT_URI
            ).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.ERROR,
                            lastError = "vidIQ OAuth client registration was not accepted: ${err.localizedMessage ?: "unknown error"}. Use API Key Read-Only Mode or configure Worker OAuth credentials."
                        )
                    )
                }
                return@launch
            }
            val verifier = VidIqOAuthManager.generateCodeVerifier()
            val challenge = VidIqOAuthManager.generateCodeChallenge(verifier)
            val oauthState = VidIqOAuthManager.generateState()
            vidIqStore.savePendingOAuthState(
                state = oauthState,
                codeVerifier = verifier,
                clientId = clientId,
                tokenEndpoint = metadata.tokenEndpoint
            )
            val authUrl = VidIqOAuthManager.buildAuthorizationUrl(
                metadata = metadata,
                clientId = clientId,
                redirectUri = VidIqSessionStatus.OAUTH_REDIRECT_URI,
                codeChallenge = challenge,
                state = oauthState
            )
            if (!VidIqOAuthManager.isAllowedHttpsEndpoint(authUrl)) {
                vidIqStore.clearPendingOAuth()
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.ERROR,
                            lastError = "Blocked untrusted OAuth authorization URL."
                        )
                    )
                }
                return@launch
            }
            runCatching {
                val browserIntent = android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(authUrl)
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(browserIntent)
            }.onSuccess {
                _uiState.update { it.copy(isCreatorBusy = false) }
                showBanner("Complete vidIQ sign-in in your browser to finish connecting.")
            }.onFailure { err ->
                vidIqStore.clearPendingOAuth()
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.ERROR,
                            lastError = "No browser app available to open vidIQ OAuth: ${err.localizedMessage ?: "failed"}"
                        )
                    )
                }
            }
        }
    }

    fun handleVidIqOAuthCallback(uri: android.net.Uri) {
        if (uri.scheme != "jarvis" || uri.host != "vidiq-callback") return
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            vidIqStore.clearPendingOAuth()
            val desc = uri.getQueryParameter("error_description") ?: error
            _uiState.update {
                it.copy(
                    showCreatorCenter = true,
                    isCreatorBusy = false,
                    vidIqSession = it.vidIqSession.copy(
                        connectionState = VidIqConnectionState.ERROR,
                        lastError = "vidIQ authorization cancelled/failed: $desc"
                    )
                )
            }
            return
        }
        val code = uri.getQueryParameter("code").orEmpty()
        val returnedState = uri.getQueryParameter("state").orEmpty()
        val pending = vidIqStore.loadPendingOAuth()
        if (pending == null || code.isBlank() || returnedState.isBlank() ||
            !VidIqOAuthManager.constantTimeEquals(pending.state, returnedState)
        ) {
            vidIqStore.clearPendingOAuth()
            _uiState.update {
                it.copy(
                    showCreatorCenter = true,
                    isCreatorBusy = false,
                    vidIqSession = it.vidIqSession.copy(
                        connectionState = VidIqConnectionState.ERROR,
                        lastError = "OAuth state check failed or expired. Please tap CONNECT vidIQ again."
                    )
                )
            }
            return
        }
        vidIqStore.clearPendingOAuth()
        _uiState.update {
            it.copy(
                showCreatorCenter = true,
                isCreatorBusy = true,
                vidIqSession = it.vidIqSession.copy(
                    connectionState = VidIqConnectionState.AUTHORIZING,
                    lastError = null
                )
            )
        }
        viewModelScope.launch {
            val useWorker = _uiState.value.vidIqSession.useWorkerAdapter
            val tokenResult = if (useWorker) {
                exchangeVidIqCodeViaWorker(
                    tokenEndpoint = pending.tokenEndpoint,
                    code = code,
                    codeVerifier = pending.codeVerifier,
                    clientId = pending.clientId,
                    redirectUri = VidIqSessionStatus.OAUTH_REDIRECT_URI
                )
            } else {
                VidIqOAuthManager.exchangeCodeForTokens(
                    tokenEndpoint = pending.tokenEndpoint,
                    code = code,
                    codeVerifier = pending.codeVerifier,
                    clientId = pending.clientId,
                    redirectUri = VidIqSessionStatus.OAUTH_REDIRECT_URI
                )
            }
            tokenResult.onSuccess { bundle ->
                vidIqStore.saveOAuthTokens(bundle)
                syncVidIqMcpTools(silent = false)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.ERROR,
                            lastError = "OAuth token exchange failed: ${err.localizedMessage ?: "unknown error"}"
                        )
                    )
                }
            }
        }
    }

    private suspend fun exchangeVidIqCodeViaWorker(
        tokenEndpoint: String,
        code: String,
        codeVerifier: String,
        clientId: String,
        redirectUri: String
    ): Result<com.jarvis.assistant.creator.OAuthTokenBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val workerUrl = _uiState.value.settings.workerUrl.trimEnd('/') + "/creator/oauth/exchange"
            val payload = JSONObject().apply {
                put("tokenEndpoint", tokenEndpoint)
                put("code", code)
                put("codeVerifier", codeVerifier)
                put("clientId", clientId)
                put("redirectUri", redirectUri)
            }
            val bytes = payload.toString().toByteArray(Charsets.UTF_8)
            val conn = (java.net.URL(workerUrl).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
            try {
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
                val codeHttp = conn.responseCode
                val stream = if (codeHttp in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (codeHttp !in 200..299) {
                    throw IllegalStateException("Worker OAuth exchange HTTP $codeHttp: ${body.take(200)}")
                }
                VidIqOAuthManager.parseTokenResponse(body, clientId)
            } finally {
                conn.disconnect()
            }
        }
    }

    fun connectVidIqReadOnlyApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.length < 8) {
            _uiState.update {
                it.copy(
                    vidIqSession = it.vidIqSession.copy(
                        lastError = "Enter a valid vidIQ API key (never paste your Google or vidIQ password)."
                    )
                )
            }
            return
        }
        vidIqStore.saveReadOnlyApiKey(trimmed)
        _uiState.update {
            it.copy(
                vidIqSession = it.vidIqSession.copy(
                    authMode = VidIqAuthMode.API_KEY_READ_ONLY,
                    connectionState = VidIqConnectionState.AUTHORIZING,
                    lastError = null
                )
            )
        }
        syncVidIqMcpTools(silent = false)
    }

    fun syncVidIqMcpTools(silent: Boolean = false) {
        val bearer = vidIqStore.loadActiveBearerToken()
        val authMode = vidIqStore.loadAuthMode()
        if (bearer.isNullOrBlank() && !_uiState.value.vidIqSession.useWorkerAdapter) {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        isCreatorBusy = false,
                        vidIqSession = it.vidIqSession.copy(
                            connectionState = VidIqConnectionState.DISCONNECTED,
                            lastError = "Not connected yet. Tap CONNECT vidIQ (OAuth Browser) or enter a read-only API key."
                        )
                    )
                }
            }
            return
        }
        _uiState.update { it.copy(isCreatorBusy = !silent) }
        viewModelScope.launch {
            val endpoint = activeVidIqEndpoint()
            when (val initRes = vidIqMcp.initialize(endpoint, bearer)) {
                is McpCallResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCreatorBusy = false,
                            vidIqSession = it.vidIqSession.copy(
                                connectionState = if (silent && initRes.isUnauthorized) VidIqConnectionState.DISCONNECTED else VidIqConnectionState.ERROR,
                                lastError = initRes.message
                            )
                        )
                    }
                    if (!silent) showBanner(initRes.message)
                }
                is McpCallResult.Success -> {
                    vidIqStore.saveSessionId(initRes.sessionId)
                    val (tools, toolsErr) = vidIqMcp.listTools(endpoint, bearer, initRes.sessionId)
                    val nextConnState = when {
                        authMode == VidIqAuthMode.OAUTH -> VidIqConnectionState.CONNECTED
                        authMode == VidIqAuthMode.API_KEY_READ_ONLY -> VidIqConnectionState.READ_ONLY_CONNECTED
                        _uiState.value.vidIqSession.useWorkerAdapter -> VidIqConnectionState.READ_ONLY_CONNECTED
                        else -> VidIqConnectionState.READ_ONLY_CONNECTED
                    }
                    val balanceTool = VidIqMcpClient.findBestTool(tools, McpToolCategory.BALANCE)
                    var balanceText: String? = null
                    if (balanceTool != null && !balanceTool.isWriteOperation) {
                        val bRes = vidIqMcp.callTool(
                            endpointUrl = endpoint,
                            bearerToken = bearer,
                            sessionId = initRes.sessionId,
                            tool = balanceTool,
                            arguments = JSONObject(),
                            allowWriteOperations = false
                        )
                        if (bRes is McpCallResult.Success) {
                            balanceText = bRes.textSummary.take(120)
                        }
                    }
                    _uiState.update {
                        it.copy(
                            isCreatorBusy = false,
                            vidIqSession = it.vidIqSession.copy(
                                connectionState = nextConnState,
                                authMode = if (authMode == VidIqAuthMode.NONE) VidIqAuthMode.API_KEY_READ_ONLY else authMode,
                                serverUrl = endpoint,
                                sessionId = initRes.sessionId,
                                discoveredTools = tools,
                                creditBalanceText = balanceText ?: it.vidIqSession.creditBalanceText,
                                lastError = toolsErr,
                                connectedAtMillis = System.currentTimeMillis()
                            ),
                            creatorSnapshot = it.creatorSnapshot.copy(
                                isDemoPreview = false,
                                dataSourceLabel = if (nextConnState == VidIqConnectionState.CONNECTED)
                                    "LIVE vidIQ MCP (OAuth Authorized)"
                                else
                                    "LIVE vidIQ MCP (Read-Only API Key Mode)"
                            )
                        )
                    }
                    if (!silent) showBanner("vidIQ MCP connected — discovered ${tools.size} live tool(s).")
                }
            }
        }
    }

    fun disconnectVidIq() {
        vidIqStore.disconnectAndClearAll()
        _uiState.update {
            it.copy(
                pendingCreatorMutation = null,
                vidIqSession = VidIqSessionStatus(),
                creatorSnapshot = YouTubeCreatorSnapshot()
            )
        }
        showBanner("vidIQ disconnected and all stored tokens cleared.")
    }

    fun runCreatorCategoryAction(category: McpToolCategory, query: String) {
        val session = _uiState.value.vidIqSession
        if (!session.isConnected) {
            val prompt = when (category) {
                McpToolCategory.ANALYTICS -> "Provide a clear YouTube channel growth audit checklist and top 5 metrics to track (growth rate, CTR, AVD, returning viewers, Shorts conversion)."
                McpToolCategory.SEO -> "Provide a YouTube SEO audit checklist, 3 high-CTR title formulas, description template, and tag strategy for: ${query.ifBlank { "latest YouTube video" }}"
                McpToolCategory.COMPETITORS -> "Suggest a practical YouTube competitor and trending outlier video research workflow for: ${query.ifBlank { "my niche" }}"
                McpToolCategory.KEYWORDS -> "Generate 10 long-tail YouTube keyword ideas grouped by search intent for: ${query.ifBlank { "tech & AI tutorials" }}"
                else -> "Help optimize my YouTube channel for: ${query.ifBlank { category.label }}"
            }
            runCreatorSeoAiFallback(prompt)
            return
        }
        val tool = VidIqMcpClient.findBestTool(session.discoveredTools, category)
        if (tool == null) {
            _uiState.update {
                it.copy(
                    creatorSnapshot = it.creatorSnapshot.copy(
                        liveReportText = "Your connected vidIQ MCP session did not advertise a \"${category.label}\" tool among its ${session.discoveredTools.size} discovered tools. Check the Discovered MCP Tools list below or tap Sync Tools."
                    )
                )
            }
            return
        }
        runCreatorDiscoveredTool(tool, query)
    }

    fun runCreatorDiscoveredTool(tool: McpToolInfo, query: String) {
        val session = _uiState.value.vidIqSession
        val args = JSONObject().apply {
            if (query.isNotBlank()) {
                val schemaLower = tool.inputSchemaJson.lowercase()
                when {
                    schemaLower.contains("\"query\"") -> put("query", query)
                    schemaLower.contains("\"keyword\"") -> put("keyword", query)
                    schemaLower.contains("\"topic\"") -> put("topic", query)
                    schemaLower.contains("\"video_id\"") -> put("video_id", query)
                    schemaLower.contains("\"videoid\"") -> put("videoId", query)
                }
            }
        }
        if (tool.isWriteOperation) {
            if (!session.canMutateVideos) {
                _uiState.update {
                    it.copy(
                        vidIqSession = it.vidIqSession.copy(
                            lastError = "Read-only mode active: \"${tool.name}\" requires vidIQ OAuth browser authorization."
                        )
                    )
                }
                return
            }
            requestCreatorMutation(
                PendingCreatorMutation(
                    toolName = tool.name,
                    humanTitle = "Confirm vidIQ Action: ${tool.name}",
                    summary = "JARVIS will execute \"${tool.name}\" with arguments:\n${args.toString(2)}",
                    argumentsJson = args.toString()
                )
            )
            return
        }
        executeVidIqToolInternal(tool, args)
    }

    private fun executeVidIqToolInternal(tool: McpToolInfo, args: JSONObject) {
        val session = _uiState.value.vidIqSession
        val bearer = vidIqStore.loadActiveBearerToken()
        _uiState.update { it.copy(isCreatorBusy = true) }
        viewModelScope.launch {
            val res = vidIqMcp.callTool(
                endpointUrl = activeVidIqEndpoint(),
                bearerToken = bearer,
                sessionId = session.sessionId,
                tool = tool,
                arguments = args,
                allowWriteOperations = session.canMutateVideos
            )
            when (res) {
                is McpCallResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isCreatorBusy = false,
                            vidIqSession = it.vidIqSession.copy(
                                lastToolName = tool.name,
                                lastToolOutput = res.textSummary,
                                creditBalanceText = if (tool.category == McpToolCategory.BALANCE) res.textSummary.take(120) else it.vidIqSession.creditBalanceText,
                                lastError = null
                            ),
                            creatorSnapshot = it.creatorSnapshot.copy(
                                liveReportText = "[${tool.name}]\n\n${res.textSummary}",
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
                is McpCallResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCreatorBusy = false,
                            vidIqSession = it.vidIqSession.copy(lastError = res.message)
                        )
                    }
                }
            }
        }
    }

    fun requestCreatorMutation(mutation: PendingCreatorMutation) {
        _uiState.update { it.copy(pendingCreatorMutation = mutation) }
    }

    fun dismissCreatorMutation() {
        _uiState.update { it.copy(pendingCreatorMutation = null) }
    }

    fun confirmCreatorMutation() {
        val mutation = _uiState.value.pendingCreatorMutation ?: return
        val session = _uiState.value.vidIqSession
        _uiState.update { it.copy(pendingCreatorMutation = null) }
        if (!session.canMutateVideos) {
            showBanner("Cannot modify channel: connect vidIQ via OAuth (API-key mode is read-only).")
            return
        }
        val tool = session.discoveredTools.firstOrNull { it.name == mutation.toolName }
        if (tool == null) {
            showBanner("No discovered vidIQ mutation tool named \"${mutation.toolName}\". Re-sync tools or complete draft in YouTube Studio.")
            return
        }
        val args = runCatching { JSONObject(mutation.argumentsJson) }.getOrDefault(JSONObject())
        executeVidIqToolInternal(tool, args)
    }

    fun runCreatorSeoAiFallback(prompt: String) {
        _uiState.update { it.copy(isCreatorBusy = true) }
        viewModelScope.launch {
            val fullPrompt = "$prompt\n\nImportant: Do NOT invent private analytics numbers. Clearly label recommendations as AI strategy guidance until vidIQ / YouTube OAuth is connected."
            when (val res = apiClient.sendChat(_uiState.value.settings.workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = fullPrompt)), "auto")) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isCreatorBusy = false,
                            creatorSnapshot = it.creatorSnapshot.copy(
                                liveReportText = "AI Strategy Guidance (Demo / Public Mode — connect vidIQ for real private analytics):\n\n${res.reply}",
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
                is ApiResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCreatorBusy = false,
                            vidIqSession = it.vidIqSession.copy(lastError = res.message)
                        )
                    }
                }
            }
        }
    }
    // endregion

    // ---- Visual Intelligence (Phase 1): scene engine, real image generation, ElevenLabs narration ----
    private var visualJob: Job? = null
    private var narrationJob: Job? = null
    private var narrationWatch: Job? = null
    private var sceneSpeaker: SceneSpeaker? = null

    private fun speaker(): SceneSpeaker =
        sceneSpeaker ?: SceneSpeaker(getApplication()).also { sceneSpeaker = it }

    private fun updateCurrentStory(transform: (VisualStory) -> VisualStory) {
        _uiState.update { state ->
            state.visualStory?.let { state.copy(visualStory = transform(it)) } ?: state
        }
    }

    private fun updateStory(storyId: String, transform: (VisualStory) -> VisualStory) {
        _uiState.update { state ->
            val story = state.visualStory
            if (story == null || story.id != storyId) state else state.copy(visualStory = transform(story))
        }
    }

    private fun updateScene(storyId: String, sceneId: String, transform: (StoryScene) -> StoryScene) {
        updateStory(storyId) { story ->
            story.copy(scenes = story.scenes.map { if (it.id == sceneId) transform(it) else it })
        }
    }

    /** Writes a scene script with the AI, then creates one real image per scene, in order. */
    fun startVisualStory(topic: String) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isBlank()) return
        if (visualJob?.isActive == true) {
            appendAssistantReply("A visual story is already being created. Say stop story to cancel it.", isError = true)
            return
        }
        val storyId = java.util.UUID.randomUUID().toString()
        val workerUrl = _uiState.value.settings.workerUrl
        _uiState.update {
            it.copy(visualStory = VisualStory(id = storyId, topic = cleanTopic, visualStyle = SceneScriptParser.DEFAULT_STYLE))
        }
        appendAssistantReply("Creating a visual story about \"$cleanTopic\". Scenes will appear below as each image is ready.", speak = false)

        visualJob = viewModelScope.launch {
            val reply = withContext(Dispatchers.IO) {
                apiClient.sendChat(
                    workerUrl,
                    listOf(ChatMessage(role = ChatRole.USER, content = SceneScriptParser.buildPrompt(cleanTopic)))
                )
            }
            val text = when (reply) {
                is ApiResult.Success -> reply.reply
                is ApiResult.Error -> {
                    failStory(storyId, reply.message)
                    return@launch
                }
            }
            val script = SceneScriptParser.parse(text)
            if (script.scenes.isEmpty()) {
                failStory(storyId, "The AI did not return a usable scene script. Try again.")
                return@launch
            }
            val scenes = script.scenes.mapIndexed { index, draft ->
                StoryScene(
                    id = java.util.UUID.randomUUID().toString(),
                    number = index + 1,
                    title = draft.title,
                    kind = draft.kind,
                    explanation = draft.explanation,
                    narrative = draft.narrative,
                    imagePrompt = draft.image
                )
            }
            updateStory(storyId) { it.copy(visualStyle = script.style, scenes = scenes, phase = StoryPhase.IMAGES) }
            for (scene in scenes) generateSceneImage(storyId, scene.id)
            updateStory(storyId) { it.copy(phase = StoryPhase.READY) }
        }
    }

    private fun failStory(storyId: String, message: String) {
        updateStory(storyId) { it.copy(phase = StoryPhase.FAILED, error = message) }
        appendAssistantReply("Visual story failed: $message", isError = true)
    }

    /** One real request to the existing /v3/image route. Stores the bytes, or the honest error. */
    private suspend fun generateSceneImage(storyId: String, sceneId: String) {
        val workerUrl = _uiState.value.settings.workerUrl
        val story = _uiState.value.visualStory?.takeIf { it.id == storyId } ?: return
        val scene = story.scenes.firstOrNull { it.id == sceneId } ?: return
        if (scene.imageStatus == AssetStatus.LOADING) return
        updateScene(storyId, sceneId) { it.copy(imageStatus = AssetStatus.LOADING, imageError = null) }
        val result = withContext(Dispatchers.IO) {
            v3ApiClient.generateImage(
                workerUrl,
                SceneScriptParser.imagePromptFor(scene, story.visualStyle),
                "Cinematic",
                "16:9"
            )
        }
        val bytes = result.imageBytes
        if (result.error == null && bytes != null && bytes.isNotEmpty()) {
            updateScene(storyId, sceneId) { it.copy(imageStatus = AssetStatus.READY, imageBytes = bytes, imageError = null) }
        } else {
            updateScene(storyId, sceneId) {
                it.copy(
                    imageStatus = AssetStatus.FAILED,
                    imageBytes = null,
                    imageError = result.error ?: "The image backend returned no image."
                )
            }
        }
    }

    private fun retrySceneImage(sceneId: String) {
        val storyId = _uiState.value.visualStory?.id ?: return
        viewModelScope.launch { generateSceneImage(storyId, sceneId) }
    }

    private fun ensureNarrationWatch() {
        if (narrationWatch?.isActive == true) return
        narrationWatch = viewModelScope.launch {
            launch {
                speaker().state.collect { playback ->
                    updateCurrentStory {
                        it.copy(
                            narration = playback,
                            narrationError = if (playback == NarrationState.FAILED) speaker().lastError else null
                        )
                    }
                }
            }
            launch {
                speaker().voice.collect { info ->
                    val note = info?.let { listOfNotNull(it.label, it.warning).joinToString("\n") }
                    updateCurrentStory { it.copy(voiceNote = note) }
                }
            }
            launch {
                // Leaving the app pauses narration; it does not resume on its own.
                com.jarvis.assistant.voice.AppForegroundTracker.isForeground.collect { foreground ->
                    if (!foreground) sceneSpeaker?.pause()
                }
            }
        }
    }

    /**
     * Speaks the scene's narration with the phone's free on-device voice. No network and no paid API.
     * Resume continues a paused scene; anything else starts the current scene from the beginning.
     */
    private fun playCurrentScene(restart: Boolean) {
        val story = _uiState.value.visualStory ?: return
        val scene = story.currentScene ?: return
        ensureNarrationWatch()
        if (!restart && story.narratingSceneId == scene.id && story.narration == NarrationState.PAUSED) {
            speaker().resume()
            return
        }
        narrationJob?.cancel()
        speaker().stop()
        updateCurrentStory {
            it.copy(
                narratingSceneId = scene.id,
                narration = NarrationState.LOADING,
                narrationError = null
            )
        }
        speaker().speak(scene.narrative) {}
    }

    private fun stopNarration() {
        narrationJob?.cancel()
        narrationJob = null
        speaker().stop()
        updateCurrentStory { it.copy(narration = NarrationState.IDLE, narratingSceneId = null, narrationError = null) }
    }

    private fun moveScene(delta: Int) {
        val story = _uiState.value.visualStory ?: return
        val last = (story.scenes.size - 1).coerceAtLeast(0)
        val next = (story.currentIndex + delta).coerceIn(0, last)
        if (next == story.currentIndex) return
        stopNarration()
        updateCurrentStory { it.copy(currentIndex = next) }
    }

    private fun stopStory() {
        visualJob?.cancel()
        visualJob = null
        stopNarration()
        // Images still loading when the story is stopped are marked failed, so their retry button shows.
        updateCurrentStory { story ->
            story.copy(
                phase = StoryPhase.FAILED,
                error = "Stopped by you.",
                scenes = story.scenes.map {
                    if (it.imageStatus == AssetStatus.LOADING) {
                        it.copy(imageStatus = AssetStatus.FAILED, imageError = "Stopped before this image was ready.")
                    } else {
                        it
                    }
                }
            )
        }
        appendAssistantReply("Visual story stopped.", speak = false)
    }

    /** Entry point for the scene cards. Every action does its real operation. */
    fun onVisualAction(action: VisualAction) {
        when (action) {
            VisualAction.NextScene -> moveScene(+1)
            VisualAction.PreviousScene -> moveScene(-1)
            VisualAction.PlayScene -> playCurrentScene(restart = false)
            VisualAction.ReplayScene -> playCurrentScene(restart = true)
            VisualAction.PauseNarration -> speaker().pause()
            VisualAction.ResumeNarration -> speaker().resume()
            VisualAction.StopNarration -> stopNarration()
            VisualAction.RestartStory -> {
                stopNarration()
                updateCurrentStory { it.copy(currentIndex = 0) }
            }
            VisualAction.StopStory -> stopStory()
            is VisualAction.RetryImage -> retrySceneImage(action.sceneId)
        }
    }

    override fun onCleared() {
        visualJob?.cancel()
        narrationJob?.cancel()
        narrationWatch?.cancel()
        sceneSpeaker?.close()
        voiceManager.destroy()
        super.onCleared()
    }

    private companion object {
        const val ORDER_QUIET = 0
        const val ORDER_LAUNCH = 1
        const val ORDER_CONFIRM = 2
    }
}
