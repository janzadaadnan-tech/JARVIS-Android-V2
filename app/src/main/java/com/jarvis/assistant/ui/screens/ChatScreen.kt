package com.jarvis.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ConversationSession
import com.jarvis.assistant.data.model.JarvisTab
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.model.VoicePlaybackSource
import com.jarvis.assistant.ui.CommandCenterSection
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.HudTelemetryStrip
import com.jarvis.assistant.ui.components.JarvisOrb
import com.jarvis.assistant.ui.components.VoiceStyleBadge
import com.jarvis.assistant.ui.components.VoiceWaveform
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: JarvisUiState,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onPlayVoiceClip: () -> Unit,
    onReplayAudio: () -> Unit,
    onToggleHandsFree: (Boolean) -> Unit,
    onSendMessage: (String) -> Unit,
    onRetryLast: () -> Unit,
    onSpeakMessage: (ChatMessage) -> Unit,
    onShareMessage: (String) -> Unit,
    onSaveMemory: (String) -> Unit,
    onLanguageSelected: (VoiceLanguage) -> Unit,
    onOpenHistory: () -> Unit,
    onCloseHistory: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onCopied: (String) -> Unit,
    onOpenTab: (JarvisTab) -> Unit = {},
    onOpenCommandCenter: (CommandCenterSection) -> Unit = {},
    onOpenFuturisticSuite: () -> Unit = {},
    onOpenV3Studio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val inputInteractionSource = remember { MutableInteractionSource() }

    LaunchedEffect(inputInteractionSource) {
        inputInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                keyboardController?.show()
            }
        }
    }

    LaunchedEffect(state.messages.size, isImeVisible) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    val statusColor = when (state.status) {
        AssistantStatus.ONLINE, AssistantStatus.STANDBY -> JarvisEmerald
        AssistantStatus.LISTENING -> JarvisCyan
        AssistantStatus.PROCESSING -> JarvisAmber
        AssistantStatus.SPEAKING -> JarvisCyan
        AssistantStatus.OFFLINE, AssistantStatus.ERROR -> JarvisRose
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        Color(0xFF071326),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        // Futuristic Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "J.A.R.V.I.S",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = state.status.label + if (state.continuousServiceRunning) " • AUTO" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JarvisCyan.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .clickable(onClick = onOpenFuturisticSuite)
                        .testTag("open_futuristic_suite_button")
                ) {
                    Text(
                        text = "SUITE",
                        style = MaterialTheme.typography.labelSmall,
                        color = JarvisCyan,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JarvisEmerald.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, JarvisEmerald.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .clickable(onClick = onOpenV3Studio)
                        .testTag("open_v3_studio_button")
                ) {
                    Text(
                        text = "V3",
                        style = MaterialTheme.typography.labelSmall,
                        color = JarvisEmerald,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
                VoiceStyleBadge(
                    styleLabel = state.activeVoiceStyle.label,
                    autoEnabled = state.autoToneEnabled,
                    onClick = { onOpenCommandCenter(CommandCenterSection.MISSION) }
                )
                if (state.isSpeaking) {
                    IconButton(
                        onClick = onStopSpeaking,
                        modifier = Modifier.testTag("stop_speaking_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.StopCircle,
                            contentDescription = "Stop speaking",
                            tint = JarvisRose
                        )
                    }
                }
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.testTag("history_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "Conversation history",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier.testTag("new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddComment,
                        contentDescription = "New conversation",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Animated AI Core + Waveform + Language Pills (collapses while typing so keyboard & chat fit comfortably)
        AnimatedVisibility(visible = !isImeVisible) {
        Column {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, JarvisSurfaceBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                JarvisOrb(
                    status = state.status,
                    audioLevel = state.audioLevel,
                    size = 96.dp,
                    onClick = onMicClick,
                    modifier = Modifier.testTag("jarvis_orb_mic")
                )

                Column(modifier = Modifier.weight(1f)) {
                    VoiceWaveform(
                        isActive = state.isListening || state.isSpeaking || state.isProcessing,
                        audioLevel = if (state.isSpeaking) 0.72f else if (state.isProcessing) 0.45f else state.audioLevel,
                        color = statusColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val caption = when {
                        state.partialTranscript.isNotBlank() -> state.partialTranscript
                        state.isListening -> "Listening… speak naturally"
                        state.isProcessing -> "Thinking via JARVIS AI…"
                        state.isSynthesizingVoice -> "Generating ElevenLabs voice…"
                        state.isSpeaking && state.activeVoiceSource != VoicePlaybackSource.NONE ->
                            "Speaking • ${state.activeVoiceSource.label}"
                        state.isSpeaking -> "Speaking response…"
                        else -> "Tap the core to speak"
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        VoiceLanguage.entries.forEach { lang ->
                            val selected = state.settings.voiceLanguage == lang
                            FilterChip(
                                selected = selected,
                                onClick = { onLanguageSelected(lang) },
                                label = {
                                    Text(lang.shortLabel, style = MaterialTheme.typography.labelSmall)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("lang_chip_${lang.shortLabel.lowercase()}")
                            )
                        }
                    }
                }
            }
            // Dedicated Voice Playback Bar: Play, Stop, Replay
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.continuousServiceRunning,
                    onClick = { onToggleHandsFree(!state.continuousServiceRunning) },
                    label = {
                        Text(
                            text = when {
                                state.wakeWordAwake -> "AWAKE"
                                state.continuousServiceRunning -> "HANDS-FREE ON"
                                else -> "HANDS-FREE"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("hands_free_chip")
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onPlayVoiceClip,
                    modifier = Modifier.testTag("voice_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play JARVIS voice",
                        tint = JarvisCyan
                    )
                }
                IconButton(
                    onClick = onStopSpeaking,
                    enabled = state.isSpeaking,
                    modifier = Modifier.testTag("voice_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Stop voice playback",
                        tint = if (state.isSpeaking) JarvisRose else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                }
                IconButton(
                    onClick = onReplayAudio,
                    enabled = state.hasReplayableAudio,
                    modifier = Modifier.testTag("voice_replay_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = "Replay last voice response",
                        tint = if (state.hasReplayableAudio) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HudTelemetryStrip(
            state = state,
            onOpenCommandCenter = onOpenCommandCenter
        )

        // Quick command chips
        val quickPrompts = remember {
            listOf(
                "Morning briefing",
                "Battery status",
                "Flashlight on",
                "Open Wi-Fi settings",
                "Remind me in 15 min to drink water",
                "Device info"
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(quickPrompts) { prompt ->
                AssistChip(
                    onClick = { onSendMessage(prompt) },
                    label = { Text(prompt, style = MaterialTheme.typography.bodySmall) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, JarvisSurfaceBorder)
                )
            }
        }
        }
        }

        // Conversation list
        val lastAssistantMessageId = remember(state.messages) {
            state.messages.lastOrNull { it.role == ChatRole.ASSISTANT }?.id
        }
        val showRetryChip = state.status == AssistantStatus.OFFLINE || state.status == AssistantStatus.ERROR
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(state.messages, key = { it.id }) { message ->
                ChatMessageBubble(
                    message = message,
                    isCurrentlyPlaying = state.isSpeaking && state.activeAudioMessageId == message.id,
                    isCurrentlySynthesizing = state.isSynthesizingVoice && state.activeAudioMessageId == message.id,
                    activeVoiceSource = if (state.activeAudioMessageId == message.id) state.activeVoiceSource else VoicePlaybackSource.NONE,
                    isLatestAssistant = message.role == ChatRole.ASSISTANT && message.id == lastAssistantMessageId,
                    showRetryChip = showRetryChip,
                    onPlay = { onSpeakMessage(message) },
                    onStop = onStopSpeaking,
                    onReplay = { onSpeakMessage(message) },
                    onCopy = {
                        clipboard.setText(AnnotatedString(message.content))
                        onCopied("Copied to clipboard")
                    },
                    onShare = { onShareMessage(message.content) },
                    onSaveMemory = { onSaveMemory(message.content) },
                    onRetry = onRetryLast,
                    onFollowUpPrompt = onSendMessage,
                    onOpenTab = onOpenTab
                )
            }
        }

        AnimatedVisibility(visible = state.ttsNote != null) {
            state.ttsNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisAmber,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }
        }

        // Text input bar + Mic + Send
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask JARVIS or give a command…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = JarvisSurfaceBorder,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = true,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendMessage(trimmed)
                            inputText = ""
                        }
                    }
                ),
                interactionSource = inputInteractionSource,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .testTag("chat_input_field")
            )

            Surface(
                shape = CircleShape,
                color = if (state.isListening) JarvisRose else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        keyboardController?.hide()
                        onMicClick()
                    }
                    .testTag("chat_mic_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Filled.StopCircle else Icons.Filled.Mic,
                        contentDescription = if (state.isListening) "Stop listening" else "Speak",
                        tint = if (state.isListening) Color.White else MaterialTheme.colorScheme.primary
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (inputText.isNotBlank()) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendMessage(trimmed)
                            inputText = ""
                        } else {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    }
                    .testTag("chat_send_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }

    if (state.showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = onCloseHistory,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            ConversationHistorySheet(
                sessions = state.sessions,
                activeSessionId = state.activeSessionId,
                onSelect = onSelectSession,
                onDelete = onDeleteSession,
                onNewChat = onNewChat
            )
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    isCurrentlyPlaying: Boolean,
    isCurrentlySynthesizing: Boolean,
    activeVoiceSource: VoicePlaybackSource,
    isLatestAssistant: Boolean,
    showRetryChip: Boolean,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onReplay: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSaveMemory: () -> Unit,
    onRetry: () -> Unit,
    onFollowUpPrompt: (String) -> Unit,
    onOpenTab: (JarvisTab) -> Unit
) {
    val isUser = message.role == ChatRole.USER
    val timeLabel = remember(message.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.timestamp))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = when {
                message.isError -> JarvisRose.copy(alpha = 0.16f)
                isUser -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else -> MaterialTheme.colorScheme.surface
            },
            border = BorderStroke(
                1.dp,
                when {
                    message.isError -> JarvisRose.copy(alpha = 0.6f)
                    isUser -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else -> JarvisSurfaceBorder
                }
            ),
            modifier = Modifier.fillMaxWidth(0.9f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val badge = when {
                        isUser -> "YOU"
                        isCurrentlySynthesizing -> "JARVIS • ELEVENLABS…"
                        activeVoiceSource == VoicePlaybackSource.ELEVENLABS_TTS -> "JARVIS • ELEVENLABS"
                        activeVoiceSource == VoicePlaybackSource.CUSTOM_MP3 -> "JARVIS • INTRO MP3"
                        activeVoiceSource == VoicePlaybackSource.SYSTEM_TTS -> "JARVIS • ANDROID TTS"
                        message.audioClipKey != null -> "JARVIS • INTRO MP3"
                        else -> "JARVIS"
                    }
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.primary else JarvisCyan
                    )
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!isUser) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (message.isError) {
                            TextButton(onClick = onRetry) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry")
                            }
                        } else {
                            IconButton(
                                onClick = if (isCurrentlyPlaying || isCurrentlySynthesizing) onStop else onPlay,
                                modifier = Modifier.testTag("message_play_stop_button")
                            ) {
                                if (isCurrentlySynthesizing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = JarvisCyan
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isCurrentlyPlaying) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = if (isCurrentlyPlaying) "Stop playback" else "Play response with selected voice",
                                        tint = if (isCurrentlyPlaying) JarvisRose else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onReplay,
                                modifier = Modifier.testTag("message_replay_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Replay,
                                    contentDescription = "Replay response",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onSaveMemory) {
                                Icon(
                                    Icons.Filled.BookmarkAdd,
                                    contentDescription = "Save to memory",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onCopy) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "Copy response",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onShare) {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = "Share response",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        if (isLatestAssistant && !message.isError) {
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showRetryChip) {
                    item {
                        AssistChip(
                            onClick = onRetry,
                            label = { Text("Retry AI", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Retry AI request",
                                    modifier = Modifier.size(14.dp),
                                    tint = JarvisAmber
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                labelColor = JarvisAmber
                            ),
                            border = BorderStroke(1.dp, JarvisAmber.copy(alpha = 0.5f)),
                            modifier = Modifier.testTag("followup_chip_retry")
                        )
                    }
                }
                item {
                    AssistChip(
                        onClick = { onFollowUpPrompt("Morning briefing") },
                        label = { Text("Morning briefing", style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, JarvisSurfaceBorder),
                        modifier = Modifier.testTag("followup_chip_briefing")
                    )
                }
                item {
                    AssistChip(
                        onClick = { onOpenTab(JarvisTab.CONTROLS) },
                        label = { Text("Controls", style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, JarvisSurfaceBorder),
                        modifier = Modifier.testTag("followup_chip_controls")
                    )
                }
                item {
                    AssistChip(
                        onClick = { onOpenTab(JarvisTab.TASKS) },
                        label = { Text("Tasks", style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, JarvisSurfaceBorder),
                        modifier = Modifier.testTag("followup_chip_tasks")
                    )
                }
                item {
                    AssistChip(
                        onClick = { onFollowUpPrompt("Battery status") },
                        label = { Text("Battery", style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, JarvisSurfaceBorder),
                        modifier = Modifier.testTag("followup_chip_battery")
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationHistorySheet(
    sessions: List<ConversationSession>,
    activeSessionId: String,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNewChat: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Conversation History", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onNewChat) {
                Text("New Chat")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.height(340.dp)
        ) {
            items(sessions, key = { it.id }) { session ->
                val isActive = session.id == activeSessionId
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, if (isActive) MaterialTheme.colorScheme.primary else JarvisSurfaceBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(session.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${session.messages.size} messages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDelete(session.id) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete conversation",
                                tint = JarvisRose
                            )
                        }
                    }
                }
            }
        }
    }
}
