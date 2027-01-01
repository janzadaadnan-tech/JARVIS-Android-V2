package com.jarvis.assistant.automation

import android.content.Context
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.network.BrainClient
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.mood.MoodEngine
import com.jarvis.assistant.persona.PersonaEngine
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ConversationSession
import com.jarvis.assistant.control.SequentialActionExecutor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import java.util.UUID
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.YouTubeActionMode
import com.jarvis.assistant.voice.ContinuousListeningService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs "Jarvis <command>" while the JARVIS UI is hidden, with a short spoken confirmation. */
object HandsFreeRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    /** True when the command was taken over here; false sends it down the existing app path. */
    fun handle(context: Context, command: String, status: (String) -> Unit): Boolean {
        val app = context.applicationContext
        if (NaturalCommandParser.parse(command) is ParsedCommand.StopSpeaking) {
            job?.cancel()
            tts?.stop()
            ContinuousListeningService.notifyTtsSpeaking(false)
            status("Stopped")
            // Consume every stop utterance, even when the coroutine already returned but TTS is still playing.
            return true
        }
        job?.cancel()
        job = scope.launch {
            try {
            val repository = JarvisRepository(app)
            val sessions = repository.loadSessions()
            val previousTurns = sessions.firstOrNull()?.messages.orEmpty().takeLast(10)
            val mood = MoodEngine().analyze(command)
            val persona = PersonaEngine().apply { matchVoiceCommand(command) }
            val experience = "Mood=${mood.mood.name}; tone=${mood.suggestedReplyStyle}; ${persona.systemPromptAddition()}. Speak like a warm, attentive friend."
            val plan = BrainClient.plan(
                workerBaseUrl = BrainClient.baseUrl(repository.loadSettings().workerUrl),
                transcript = command,
                foregroundPackage = JarvisControlService.currentPackage,
                recentTurns = previousTurns,
                rawTranscript = command,
                experienceContext = experience
            )
            if (plan != null) {
                val spokenReply = plan.replyText.trim()
                when {
                    plan.needsClarification -> {
                        val question = spokenReply.ifBlank { "Boss, zara wazeh kar dein?" }
                        saveVoiceTurn(repository, sessions, command, question)
                        status("Ready")
                        say(app, question)
                        return@launch
                    }
                    plan.steps.isNotEmpty() -> {
                        if (spokenReply.isNotBlank() && plan.speakReply) say(app, spokenReply)
                        val executor = SequentialActionExecutor(PhoneControlEngine(app), app)
                        val completed = CompletableDeferred<Boolean>()
                        executor.run(plan.steps, this) { _, ok -> completed.complete(ok) }
                        val succeeded = completed.await()
                        saveVoiceTurn(repository, sessions, command, spokenReply)
                        status(if (succeeded) "Done" else "Action needs attention")
                        return@launch
                    }
                    spokenReply.isNotBlank() -> {
                        saveVoiceTurn(repository, sessions, command, spokenReply)
                        status("Ready")
                        say(app, spokenReply)
                        return@launch
                    }
                }
            }
            job = null
            if (!handleLocally(app, command, status)) {
                // A background conversation must never require opening the UI. If the planner
                // cannot produce an action plan, use the same Worker /chat brain as the chat screen.
                val chatHistory = (previousTurns + ChatMessage(role = ChatRole.USER, content = command)).takeLast(8)
                val chatResult = JarvisApiClient().sendChat(
                    workerBaseUrl = BrainClient.baseUrl(repository.loadSettings().workerUrl),
                    history = chatHistory,
                    memoryContext = experience,
                    fastVoice = true,
                    readTimeoutMs = 12_000
                )
                val reply = (chatResult as? ApiResult.Success)?.reply?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: if (looksLikePhoneAction(command)) {
                        "Boss, command samajh aa gayi, lekin abhi action planner connect nahi ho raha. Ek baar phir bol do."
                    } else {
                        "Haan boss, main yahin hoon. Bolo, kya hua?"
                    }
                saveVoiceTurn(repository, sessions, command, reply)
                status("Ready")
                say(app, reply)
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                status("Ready")
                say(app, "Boss, ek chhota sa masla aaya. Main yahin hoon, dobara bolo.")
            }
        }
        return true
    }

    private fun saveVoiceTurn(
        repository: JarvisRepository,
        sessions: List<ConversationSession>,
        userText: String,
        assistantText: String
    ) {
        val now = System.currentTimeMillis()
        val active = sessions.firstOrNull()
        val messages = (active?.messages.orEmpty() +
            ChatMessage(role = ChatRole.USER, content = userText) +
            listOfNotNull(assistantText.takeIf { it.isNotBlank() }?.let {
                ChatMessage(role = ChatRole.ASSISTANT, content = it)
            })).takeLast(80)
        val updated = if (active != null) {
            active.copy(messages = messages, updatedAt = now)
        } else {
            ConversationSession(
                id = UUID.randomUUID().toString(),
                title = userText.take(80),
                messages = messages,
                updatedAt = now
            )
        }
        repository.saveSessions(listOf(updated) + sessions.drop(1))
    }

    /** Worker /chat reply for a spoken line that is conversation; saves the turn. Null when the brain is unreachable. */
    private suspend fun chatFallbackReply(app: Context, command: String): String? {
        val repository = JarvisRepository(app)
        val sessions = repository.loadSessions()
        val previousTurns = sessions.firstOrNull()?.messages.orEmpty().takeLast(10)
        val mood = MoodEngine().analyze(command)
        val persona = PersonaEngine().apply { matchVoiceCommand(command) }
        val experience = "Mood=${mood.mood.name}; tone=${mood.suggestedReplyStyle}; ${persona.systemPromptAddition()}. Speak like a warm, attentive friend."
        val chatHistory = (previousTurns + ChatMessage(role = ChatRole.USER, content = command)).takeLast(8)
        val chatResult = JarvisApiClient().sendChat(
            workerBaseUrl = BrainClient.baseUrl(repository.loadSettings().workerUrl),
            history = chatHistory,
            memoryContext = experience,
            fastVoice = true,
            readTimeoutMs = 12_000
        )
        val reply = (chatResult as? ApiResult.Success)?.reply?.trim()?.takeIf { it.isNotBlank() } ?: return null
        saveVoiceTurn(repository, sessions, command, reply)
        return reply
    }

    private fun handleLocally(context: Context, command: String, status: (String) -> Unit): Boolean {
        val app = context.applicationContext
        val canLaunch = JarvisControlService.isEnabled || Settings.canDrawOverlays(app)

        val confirmed = PendingAutomation.take(command)
        val plan = confirmed ?: AndroidAutomationDevice(app).let { MultiStepPlanner.plan(command, it::isInstalledApp) }
        if (plan != null) {
            job?.cancel()
            job = scope.launch {
                val device = AndroidAutomationDevice(app)
                val needsScreen = plan.steps.any { it.action != StepAction.TIMER }
                if (needsScreen && !device.canControlScreen) {
                    PermissionGuide.open(app, PermissionGuide.ACCESSIBILITY)
                }
                val report = AutomationExecutor(device, confirmedFirst = confirmed != null).run(plan)
                report.pending?.let { PendingAutomation.hold(it) }
                if (report.stuck && JarvisControlService.isEnabled) {
                    // Let the screen agent finish from where the fixed steps stopped.
                    val result = ScreenAgentLoop(AndroidAgentPhone(app)).run(command, report.lines)
                    if (!result.chat) {
                        status(result.message)
                        say(app, result.message)
                        return@launch
                    }
                }
                status(report.lines.lastOrNull().orEmpty())
                say(app, report.spoken)
            }
            return true
        }

        val commands = CommandPlanner.plan(command)?.map { it.command }
            ?: listOf(NaturalCommandParser.parse(command))
        // Unknown phone actions go to the screen agent without opening the chat.
        if (commands.singleOrNull() is ParsedCommand.None && JarvisControlService.isEnabled &&
            looksLikePhoneAction(command)
        ) {
            job?.cancel()
            job = scope.launch {
                val result = ScreenAgentLoop(AndroidAgentPhone(app)).run(command)
                // The agent says "chat" when the words were conversation, not a phone action.
                // Answer that in the background with the same brain as chat, never "open JARVIS".
                val reply = if (result.chat) {
                    chatFallbackReply(app, command) ?: "Haan boss, main yahin hoon. Bolo, kya hua?"
                } else {
                    result.message
                }
                status(reply)
                say(app, reply)
            }
            return true
        }
        if (commands.any { !runsHeadless(it) }) return false
        if (!canLaunch && commands.any { it is ParsedCommand.OpenApp || it is ParsedCommand.PlayOnYouTube }) return false

        job?.cancel()
        job = scope.launch {
            val engine = PhoneControlEngine(app)
            val replies = mutableListOf<String>()
            commands.forEachIndexed { index, parsed ->
                if (index > 0) delay(1_500)
                val result = run(app, engine, parsed)
                if (result is PhoneActionResult.NeedsPermission) PermissionGuide.open(app, result.permission)
                replies += when (result) {
                    is PhoneActionResult.Success -> result.message
                    is PhoneActionResult.Failed -> result.message
                    is PhoneActionResult.NeedsPermission -> result.message
                    is PhoneActionResult.RequiresConfirmation -> "Please open JARVIS to confirm."
                }
            }
            val reply = replies.joinToString(" ")
            status(reply)
            say(app, reply)
        }
        return true
    }

    /** Questions and conversation are left to the chat; only clear action words start the agent. */
    internal fun looksLikePhoneAction(text: String): Boolean =
        !Regex("""\b(?:kya|kyun|kaise|kaisay|kab|kahan|kon|kaun|what|why|how|who|when|where|batao|tell)\b|کیا|کیوں|क्या|क्यों|कैसे|कब|कहाँ|कौन""", RegexOption.IGNORE_CASE)
            .containsMatchIn(text) &&
            Regex("""\b(?:kholo|khol|open|tap|click|dabao|press|type|likho|scroll|swipe|search|dhoondo|play|chalao|lagao|select|choose|enable|disable|bhejo|send|like|subscribe|follow|share|comment|reply|download)\b|کھولو|چلاؤ|دباؤ|खोलो|खोल|चलाओ|बजाओ|दबाओ|टैप|क्लिक|लिखो|स्क्रॉल|स्वाइप|खोजो|ढूंढो|भेजो|डाउनलोड""", RegexOption.IGNORE_CASE)
                .containsMatchIn(text)

    internal fun runsHeadless(command: ParsedCommand): Boolean = when (command) {
        is ParsedCommand.OpenApp,
        is ParsedCommand.OpenSetting,
        is ParsedCommand.PlayOnYouTube,
        is ParsedCommand.ToggleFlashlight,
        is ParsedCommand.AdjustVolume,
        is ParsedCommand.SetBrightness,
        is ParsedCommand.SetAlarm,
        is ParsedCommand.SetRingerMode,
        is ParsedCommand.OpenMaps,
        is ParsedCommand.WebSearch,
        is ParsedCommand.ChromeSearch,
        is ParsedCommand.MediaControl,
        is ParsedCommand.SeekMedia,
        is ParsedCommand.Navigate,
        ParsedCommand.OpenCamera,
        ParsedCommand.OpenGallery,
        ParsedCommand.OpenDialer,
        ParsedCommand.OpenContacts,
        ParsedCommand.OpenCalculator,
        ParsedCommand.VibratePhone -> true
        is ParsedCommand.CreateReminder -> false
        else -> false
    }

    private suspend fun run(context: Context, engine: PhoneControlEngine, command: ParsedCommand): PhoneActionResult =
        when (command) {
            is ParsedCommand.OpenApp -> engine.launchAppByQuery(command.appQuery)
            is ParsedCommand.OpenSetting -> engine.openSetting(command.type)
            is ParsedCommand.PlayOnYouTube -> {
                val videoId = command.videoId ?: command.query
                    .takeIf { command.mode == YouTubeActionMode.PLAY_VIDEO && it.isNotBlank() }
                    ?.let { withContext(Dispatchers.IO) { engine.resolveFirstYouTubeVideoId(it) } }
                engine.openYouTube(command.query, command.mode, videoId)
            }
            is ParsedCommand.ToggleFlashlight -> engine.setFlashlight(command.enabled, command.brightnessPercent)
            is ParsedCommand.AdjustVolume -> when {
                command.mute -> engine.setMediaVolumePercent(0)
                command.absolutePercent != null -> engine.setMediaVolumePercent(command.absolutePercent)
                else -> engine.adjustMediaVolumeBy(command.delta ?: 1)
            }
            is ParsedCommand.SetBrightness -> engine.setScreenBrightness(command.percent)
            is ParsedCommand.SetAlarm -> engine.setSystemAlarm(command.hour, command.minute, command.label)
            is ParsedCommand.SetRingerMode -> engine.setRingerMode(command.mode)
            is ParsedCommand.OpenMaps -> engine.openMaps(command.query)
            is ParsedCommand.WebSearch -> engine.webSearch(command.query)
            is ParsedCommand.ChromeSearch -> engine.openChromeSearch(command.query)
            is ParsedCommand.MediaControl -> engine.dispatchMediaAction(command.action)
            is ParsedCommand.SeekMedia -> engine.seekMedia(command.seconds, command.forward)
            is ParsedCommand.Navigate ->
                if (JarvisControlService.perform(command.action)) PhoneActionResult.Success("Done.")
                else {
                    PermissionGuide.open(context, PermissionGuide.ACCESSIBILITY)
                    PhoneActionResult.Failed("Turn on JARVIS in Accessibility settings first.")
                }
            ParsedCommand.OpenCamera -> engine.openCamera()
            ParsedCommand.OpenGallery -> engine.openGallery()
            ParsedCommand.OpenDialer -> engine.openDialer()
            ParsedCommand.OpenContacts -> engine.openContacts()
            ParsedCommand.OpenCalculator -> engine.openCalculator()
            ParsedCommand.VibratePhone -> engine.vibratePhone()
            else -> PhoneActionResult.Failed("Please open JARVIS for this command.")
        }

    private fun say(context: Context, text: String) {
        val current = tts
        if (current == null || !ttsReady) {
            current?.shutdown()
            tts = TextToSpeech(context) { code ->
                ttsReady = code == TextToSpeech.SUCCESS
                if (ttsReady) speakNow(text)
            }
        } else {
            speakNow(text)
        }
    }

    private fun speakNow(text: String) {
        val engine = tts ?: return
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = ContinuousListeningService.notifyTtsSpeaking(true)
            override fun onDone(utteranceId: String?) = ContinuousListeningService.notifyTtsSpeaking(false)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = ContinuousListeningService.notifyTtsSpeaking(false)
        })
        engine.speak(text.take(220), TextToSpeech.QUEUE_FLUSH, null, "jarvis-handsfree")
    }
}
