package com.jarvis.assistant.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.AppSettings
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
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.MemorySelector
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.OfflineAssistantEngine
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.PlannedStep
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.quickaccess.JarvisAppWidgetProvider
import com.jarvis.assistant.reminder.ReminderScheduler
import com.jarvis.assistant.update.AppUpdateManager
import com.jarvis.assistant.update.AppUpdateState
import com.jarvis.assistant.update.ReleaseInfo
import com.jarvis.assistant.voice.ContinuousListeningService
import com.jarvis.assistant.voice.CustomVoiceCatalog
import com.jarvis.assistant.voice.PendingVoiceCommand
import com.jarvis.assistant.voice.VoiceAssistantManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class JarvisUiState(
    val selectedTab: JarvisTab = JarvisTab.CHAT,
    val status: AssistantStatus = AssistantStatus.ONLINE,
    val backendReachable: Boolean = true,
    val workerTtsConfigured: Boolean? = null,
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
    val ttsNote: String? = null,
    val continuousServiceRunning: Boolean = false,
    val wakeWordAwake: Boolean = false,
    val batteryOptimizationIgnored: Boolean = true,
    val pendingConfirmation: PendingConfirmation? = null,
    val bannerMessage: String? = null,
    val showHistorySheet: Boolean = false,
    val isHardwareEncrypted: Boolean = false,
    val installedVersionName: String = "2.1",
    val installedVersionCode: Int = 3,
    val installedCertSha256Short: String = "Unavailable",
    val canInstallUnknownApps: Boolean = false,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = JarvisRepository(application)
    private val apiClient = JarvisApiClient()
    val phoneControl = PhoneControlEngine(application)
    private val updateManager = AppUpdateManager(application)

    private val voiceManager = VoiceAssistantManager(
        context = application,
        onRecognizedText = { transcript -> submitUserMessage(transcript) },
        onVoiceError = { errorText -> showBanner(errorText) },
        dynamicTtsProvider = { text, languageCode ->
            apiClient.synthesizeSpeech(
                workerBaseUrl = _uiState.value.settings.workerUrl,
                text = text,
                languageCode = languageCode
            )
        },
        isDynamicTtsAvailable = {
            // Try Worker POST /tts when online unless /health explicitly confirmed /tts is absent or unconfigured.
            phoneControl.getNetworkStatus().second && _uiState.value.workerTtsConfigured != false
        }
    )

    private val _uiState = MutableStateFlow(JarvisUiState())
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private var lastFailedPrompt: String? = null
    private var pendingCommandAfterPermission: ParsedCommand? = null

    init {
        ReminderScheduler.ensureNotificationChannel(application)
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
                canInstallUnknownApps = canInstall
            )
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
                _uiState.update { it.copy(isListening = listening, status = computeStatus(it.copy(isListening = listening))) }
            }
        }
        viewModelScope.launch {
            voiceManager.isSpeaking.collect { speaking ->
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
            voiceManager.ttsAvailabilityNote.collect { note ->
                _uiState.update { it.copy(ttsNote = note) }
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
                _uiState.update { it.copy(wakeWordAwake = awake) }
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

    fun selectTab(tab: JarvisTab) {
        _uiState.update { it.copy(selectedTab = tab) }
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
            ContinuousListeningService.start(context, _uiState.value.settings.voiceLanguage.code)
            updateSettings { it.copy(continuousListeningEnabled = true) }
            showBanner("Continuous listening started with a visible notification.")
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
            showBanner("Continuous listening stopped.")
        }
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

        if (!skipUserEcho) {
            appendMessage(ChatMessage(role = ChatRole.USER, content = text))
        }

        // Several actions in one sentence: run them as an ordered plan with one honest report.
        val plan = CommandPlanner.plan(text)
        if (plan != null) {
            executePlan(plan)
            return
        }

        // First try deterministic local command parser for instant, accurate phone controls
        val command = NaturalCommandParser.parse(text)
        if (command !is ParsedCommand.None) {
            handleParsedCommand(command)
            return
        }

        // Otherwise forward to Cloudflare Worker AI backend (Groq primary / Gemini fallback) with approved memory
        sendToAiBackend(text)
    }

    /** While a plan step runs, its reply is collected here instead of being posted separately. */
    private var replyCollector: MutableList<Pair<String, Boolean>>? = null

    /**
     * Runs on-screen actions first, then app launches, then the one action that needs a confirmation
     * dialog. Android only lets a background app open another app with "Display over other apps",
     * so without it only the first launch runs and the rest are reported as not done.
     */
    private fun executePlan(plan: List<PlannedStep>) {
        viewModelScope.launch {
            val canLaunchFromBackground = android.provider.Settings.canDrawOverlays(getApplication<Application>())
            val report = mutableListOf<String>()
            var launches = 0
            var confirmationUsed = false

            plan.sortedBy { stepOrder(it.command) }.forEach { step ->
                val order = stepOrder(step.command)
                when {
                    step.command is ParsedCommand.None ->
                        report += "❌ \"${step.text}\": ye kaam main abhi nahi kar sakta."
                    order == ORDER_CONFIRM && confirmationUsed ->
                        report += "❌ \"${step.text}\": ek waqt mein ek hi confirmation, isay alag se bolein."
                    order != ORDER_QUIET && launches > 0 && !canLaunchFromBackground ->
                        report += "❌ \"${step.text}\": pehle 'Display over other apps' ON karein, ya isay alag se bolein."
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
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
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
                            } else {
                                handleParsedCommand(command)
                            }
                        } finally {
                            replyCollector = null
                        }
                        replies.forEach { (message, isError) ->
                            report += (if (isError) "❌ " else "• ") + message
                        }
                    }
                }
            }
            appendAssistantReply(report.joinToString("\n"))
        }
    }

    private fun stepOrder(command: ParsedCommand): Int = when (command) {
        is ParsedCommand.StopSpeaking,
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
        when (command) {
            is ParsedCommand.StopSpeaking -> {
                stopSpeaking()
                appendAssistantReply("Stopped speaking.", speak = false)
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
            is ParsedCommand.PlayOnYouTube -> {
                val resolvedVideoId = command.videoId ?: if (
                    command.mode == com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO &&
                    command.query.isBlank()
                ) {
                    _uiState.value.messages
                        .asReversed()
                        .take(6)
                        .firstNotNullOfOrNull { NaturalCommandParser.extractYouTubeVideoId(it.content) }
                } else {
                    null
                }
                val needsLookup = resolvedVideoId == null &&
                    command.mode == com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO &&
                    command.query.isNotBlank()
                if (needsLookup) {
                    // Resolve the exact video off the main thread, then open it (search is the fallback).
                    viewModelScope.launch {
                        val foundId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            phoneControl.resolveFirstYouTubeVideoId(command.query)
                        }
                        handleActionResult(phoneControl.openYouTube(command.query, command.mode, foundId))
                    }
                } else {
                    handleActionResult(phoneControl.openYouTube(command.query, command.mode, resolvedVideoId))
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
            is ParsedCommand.MediaControl -> handleActionResult(phoneControl.dispatchMediaAction(command.action))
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

        _uiState.update {
            it.copy(
                isProcessing = true,
                status = AssistantStatus.PROCESSING
            )
        }

        val historySnapshot = currentState.messages
        val memoryContext = MemorySelector.select(currentState.memories, userPrompt)
            .joinToString("\n") { "- [${it.category.label}] ${it.content}" }
            .takeIf { it.isNotBlank() }

        viewModelScope.launch {
            when (val result = apiClient.sendChat(currentState.settings.workerUrl, historySnapshot, memoryContext)) {
                is ApiResult.Success -> {
                    lastFailedPrompt = null
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            backendReachable = true,
                            status = AssistantStatus.ONLINE
                        )
                    }
                    appendAssistantReply(result.reply)
                }
                is ApiResult.Error -> {
                    lastFailedPrompt = userPrompt
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            backendReachable = !result.isOffline,
                            status = if (result.isOffline) AssistantStatus.OFFLINE else AssistantStatus.ERROR
                        )
                    }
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
            voiceManager.speak(
                text = msg.content,
                language = _uiState.value.settings.voiceLanguage,
                messageId = msg.id,
                clipKey = msg.audioClipKey,
                notifyFallback = true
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
            val resultMessage = if (health.reachable) {
                val base = "Connected (${health.httpCode}): status=${health.statusLabel ?: "ok"}, " +
                    "provider=${health.provider}, chat=${if (health.chatConfigured) "OK" else "OFF"}, " +
                    "TTS=${if (health.ttsConfigured) "ON" else "OFF"}"
                if (health.isLegacyHealthFormat) "$base (legacy /health — deploy worker/index.js for /tts)" else base
            } else {
                health.errorMessage ?: "Could not reach backend /health endpoint."
            }
            _uiState.update {
                val next = it.copy(
                    backendReachable = health.reachable,
                    workerTtsConfigured = if (health.reachable) health.ttsConfigured else null,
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
        }
        voiceManager.configureVoice(
            language = next.voiceLanguage,
            rate = next.speechSpeed,
            pitch = next.speechPitch,
            useCustomVoice = next.customVoiceEnabled
        )
        _uiState.update { it.copy(settings = next) }
        if (!previous.customVoiceEnabled && next.customVoiceEnabled) {
            pingBackendHealth()
        }
    }

    fun setVoiceLanguage(language: VoiceLanguage) {
        updateSettings { it.copy(voiceLanguage = language) }
    }

    fun testCustomVoice() {
        voiceManager.playCustomClip(
            rawResId = CustomVoiceCatalog.welcomeClip.rawResId,
            labelText = CustomVoiceCatalog.WELCOME_TRANSCRIPT
        )
    }

    fun testVoice() {
        val lang = _uiState.value.settings.voiceLanguage
        val sample = when (lang) {
            VoiceLanguage.EN_US -> "JARVIS voice system is online and ready."
            VoiceLanguage.UR_PK -> "Assalam-o-Alaikum. JARVIS tayyar hai."
            VoiceLanguage.HI_IN -> "Namaste. JARVIS aapki madad ke liye tayyar hai."
        }
        voiceManager.speak(sample, lang, notifyFallback = true)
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

    override fun onCleared() {
        voiceManager.destroy()
        super.onCleared()
    }

    private companion object {
        const val ORDER_QUIET = 0
        const val ORDER_LAUNCH = 1
        const val ORDER_CONFIRM = 2
    }
}
