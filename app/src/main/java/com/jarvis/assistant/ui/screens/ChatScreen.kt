package com.jarvis.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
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
import androidx.compose.runtime.collectAsState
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
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ConversationSession
import com.jarvis.assistant.data.model.JarvisTab
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.model.VoicePlaybackSource
import com.jarvis.assistant.control.ShizukuBridge
import com.jarvis.assistant.ui.CommandCenterSection
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.NeutralAiAvatar3D
import com.jarvis.assistant.ui.components.HoloBackdrop
import com.jarvis.assistant.ui.components.HoloCard
import com.jarvis.assistant.ui.components.HudTelemetryStrip
import com.jarvis.assistant.ui.components.VoiceStyleBadge
import com.jarvis.assistant.ui.components.VoiceWaveformVisualizer
import com.jarvis.assistant.ui.components.rememberLiveClockText
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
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
    onOpenLiveNav: () -> Unit = {},
    onOpenLiveCctv: () -> Unit = {},
    onOpenV3Studio: () -> Unit = {},
    onOpenCreatorCenter: () -> Unit = {},
    onOpenEditor: (String) -> Unit = {},
    onToggleCoreVisual: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    var showShizukuDialog by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val inputInteractionSource = remember { MutableInteractionSource() }

    LaunchedEffect(inputInteractionSource) {
        inputInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    // Offset for top hero items inside the unified LazyColumn
    val topHeroItemCount = if (!isImeVisible && state.messages.isEmpty()) 2 else 0
    LaunchedEffect(state.messages.size, isImeVisible) {
        if (state.messages.isNotEmpty()) {
            val targetIndex = topHeroItemCount + state.messages.lastIndex
            listState.animateScrollToItem(targetIndex)
        }
    }

    val hud = LocalJarvisHudStyle.current
    val liveClock = rememberLiveClockText("HH:mm:ss")
    val statusColor = when (state.status) {
        AssistantStatus.ONLINE, AssistantStatus.STANDBY -> JarvisEmerald
        AssistantStatus.LISTENING -> hud.primary
        AssistantStatus.PROCESSING -> JarvisAmber
        AssistantStatus.SPEAKING -> hud.primary
        AssistantStatus.OFFLINE, AssistantStatus.ERROR -> JarvisRose
    }

    HoloBackdrop(modifier = modifier) {
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
    ) {
        // Row 1: Pinned Horizontal Brand Header (never wraps letter-by-letter even on small 320-360dp phones)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "J.A.R.V.I.S",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = hud.primary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("jarvis_brand_title")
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
                        text = state.status.label + (if (state.continuousServiceRunning) " • AUTO" else "") + " • $liveClock",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        ShizukuBridge.refreshStatus()
                        showShizukuDialog = true
                    },
                    modifier = Modifier.testTag("shizuku_permission_button")
                ) {
                    Text(
                        text = when (shizukuStatus) {
                            ShizukuBridge.Status.CONNECTED_ADB -> "SHIZUKU ON"
                            ShizukuBridge.Status.PERMISSION_REQUIRED -> "SHIZUKU GRANT"
                            ShizukuBridge.Status.CONNECTED_ROOT -> "ROOT ON"
                            ShizukuBridge.Status.NOT_RUNNING -> "SHIZUKU OFF"
                            ShizukuBridge.Status.UNAVAILABLE -> "SECURITY N/A"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (shizukuStatus == ShizukuBridge.Status.CONNECTED_ADB || shizukuStatus == ShizukuBridge.Status.CONNECTED_ROOT) JarvisEmerald else hud.primary
                    )
                }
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

        // Row 2: Horizontally scrollable quick studio launcher strip (keeps header crisp & clean)
        AnimatedVisibility(visible = !isImeVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple("LIVE NAV", "open_live_nav_button", onOpenLiveNav),
                    Triple("LIVE CCTV / 3D WORLD CAMS", "open_live_cctv_button", onOpenLiveCctv)
                ).forEach { (label, tag, onOpen) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = JarvisCyan.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.72f)),
                        modifier = Modifier.clickable(onClick = onOpen).testTag(tag)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = JarvisCyan,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JarvisRose.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, JarvisRose.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .clickable(onClick = onOpenCreatorCenter)
                        .testTag("open_creator_center_button")
                ) {
                    Text(
                        text = "CREATOR HUB",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = JarvisRose,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = hud.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, hud.primary.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .clickable(onClick = onOpenFuturisticSuite)
                        .testTag("open_futuristic_suite_button")
                ) {
                    Text(
                        text = "SUITE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = hud.primary,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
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
                        text = "V3 STUDIO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = JarvisEmerald,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
                listOf(Triple("AI STUDIO", "ai", Color(0xFFE18BFF))).forEach { (label, route, tint) ->
                    Surface(shape = RoundedCornerShape(10.dp), color = tint.copy(alpha = 0.14f), border = BorderStroke(1.dp, tint.copy(alpha = 0.72f)), modifier = Modifier.clickable { onOpenEditor(route) }.testTag("open_" + route + "_editor")) {
                        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = tint, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp))
                    }
                }
                VoiceStyleBadge(
                    styleLabel = state.activeVoiceStyle.label,
                    autoEnabled = state.autoToneEnabled,
                    onClick = { onOpenCommandCenter(CommandCenterSection.MISSION) }
                )
            }
        }

        // Pinned AI Core: the face card stays outside the scrolling message history.
        
        val heroMaxHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.40f).coerceIn(220.dp, 320.dp)
        val avatarStageHeight = (heroMaxHeight - 142.dp).coerceIn(96.dp, 150.dp)
            Box(modifier = Modifier.fillMaxWidth().heightIn(max = heroMaxHeight)) {
                HoloCard(
                cornerLength = 18.dp,
                cornerRadius = 24.dp,
                contentPadding = 8.dp
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Immersive center stage: holographic face with live Compose effects.
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(avatarStageHeight)
                    ) {
                        val avatarSize = minOf(avatarStageHeight * 0.96f, if (maxWidth < 360.dp) 132.dp else 146.dp)
                        NeutralAiAvatar3D(
                            isListening = state.isListening,
                            isThinking = state.isProcessing,
                            isSpeaking = state.isSpeaking,
                            audioLevel = state.audioLevel,
                            onClick = onMicClick,
                            modifier = Modifier
                                .size(avatarSize)
                                .align(Alignment.Center)
                                .testTag("neutral_ai_avatar_3d")
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 2.dp)
                        ) {
                            Text("JARVIS", color = hud.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("AI CORE", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            Text("●  LIVE", color = JarvisEmerald, style = MaterialTheme.typography.labelSmall)
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 2.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text("SYSTEM", color = hud.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(if (state.isListening) "LISTENING" else if (state.isProcessing) "THINKING" else if (state.isSpeaking) "SPEAKING" else state.status.label.uppercase(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            Text(if (state.continuousServiceRunning) "WAKE: ON" else "WAKE: READY", color = JarvisEmerald, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(
                        text = when {
                            state.partialTranscript.isNotBlank() -> state.partialTranscript
                            state.isListening -> "Listening… speak naturally"
                            state.isProcessing -> "JARVIS is thinking…"
                            state.isSynthesizingVoice -> "Generating voice…"
                            state.isSpeaking -> "Speaking response…"
                            else -> "Hello! I am JARVIS. How can I help you today?"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    VoiceWaveformVisualizer(
                        isSpeaking = state.isSpeaking,
                        isListening = state.isListening,
                        isThinking = state.isProcessing,
                        audioLevel = if (state.isSpeaking) 0.72f else if (state.isProcessing) 0.45f else state.audioLevel,
                        height = 14.dp,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp)
                    ) {
                        listOf(VoiceLanguage.EN_US, VoiceLanguage.ROMAN_URDU).forEach { lang ->
                            val selected = state.settings.voiceLanguage == lang
                            FilterChip(
                                selected = selected,
                                onClick = { onLanguageSelected(lang) },
                                label = { Text(lang.shortLabel, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = hud.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = hud.primary
                                ),
                                modifier = Modifier.testTag("lang_chip_${lang.shortLabel.lowercase()}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                                selectedContainerColor = hud.primary.copy(alpha = 0.22f),
                                selectedLabelColor = hud.primary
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
                                tint = hud.primary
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
                                tint = if (state.hasReplayableAudio) hud.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                    }
                }
            }
            }


        // Single unified scrollable body: AI Core + Telemetry + Quick Prompts + FULL Chat History
        // Prevents nested scroll fights and guarantees messages are ALWAYS reachable even on small phones.
        val lastAssistantMessageId = remember(state.messages) {
            state.messages.lastOrNull { it.role == ChatRole.ASSISTANT }?.id
        }
        val showRetryChip = state.status == AssistantStatus.OFFLINE || state.status == AssistantStatus.ERROR

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("assistant_scroll_list")
        ) {
            if (!isImeVisible && state.messages.isEmpty()) {
                item(key = "telemetry_strip") {
                    HudTelemetryStrip(
                        state = state,
                        onOpenCommandCenter = onOpenCommandCenter,
                        onOpenFuturisticSuite = onOpenFuturisticSuite
                    )
                }

                item(key = "quick_prompts_row") {
                    val quickPrompts = remember {
                        listOf(
                            "Morning briefing",
                            "Mere YouTube channel ki growth report dikhao",
                            "vidIQ connect karo",
                            "Battery status",
                            "Flashlight on",
                            "Open camera settings",
                            "YouTube kholo"
                        )
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(quickPrompts) { prompt ->
                            AssistChip(
                                onClick = { onSendMessage(prompt) },
                                label = { Text(prompt, style = MaterialTheme.typography.bodySmall, maxLines = 1) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(1.dp, hud.border)
                            )
                        }
                    }
                }
            }

            if (state.messages.isEmpty()) {
                item(key = "empty_chat_hint") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, hud.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No messages yet. Tap the core, tap the mic, or type below in English, Urdu, Hindi, or Roman Urdu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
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
        }

        AnimatedVisibility(visible = state.ttsNote != null) {
            state.ttsNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisAmber,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }
        }

        // Pinned Text input bar + Mic + Send (accessible above keyboard & bottom navigation)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                    focusedBorderColor = hud.primary,
                    unfocusedBorderColor = hud.border,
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
                    .size(56.dp)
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
    }

    if (showShizukuDialog) {
        AlertDialog(
            onDismissRequest = { showShizukuDialog = false },
            title = { Text("Shizuku Engine") },
            text = {
                Text(
                    when (shizukuStatus) {
                        ShizukuBridge.Status.CONNECTED_ADB -> "Connected (ADB) — permission granted."
                        ShizukuBridge.Status.CONNECTED_ROOT -> "Connected (Root)."
                        ShizukuBridge.Status.PERMISSION_REQUIRED -> "Permission required. Start Shizuku using Wireless Debugging, then grant JARVIS access."
                        ShizukuBridge.Status.NOT_RUNNING -> "Shizuku service is not running. Open Shizuku and start its service."
                        ShizukuBridge.Status.UNAVAILABLE -> "Shizuku / Root is unavailable on this device."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    (context as? Activity)?.let { ShizukuBridge.requestPermission(it) }
                    ShizukuBridge.refreshStatus()
                }) { Text("Request Permission") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { ShizukuBridge.openShizukuApp(context) }) { Text("Open Shizuku") }
                    TextButton(onClick = { ShizukuBridge.refreshStatus() }) { Text("Refresh") }
                }
            }
        )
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
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }
    val hud = LocalJarvisHudStyle.current
    val bubbleColor = when {
        isUser -> hud.primary.copy(alpha = 0.16f)
        message.isError -> JarvisRose.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
    }
    val borderColor = when {
        isUser -> hud.primary.copy(alpha = 0.45f)
        message.isError -> JarvisRose.copy(alpha = 0.6f)
        else -> hud.border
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
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth(if (isUser) 0.88f else 0.96f)
                .testTag(if (isUser) "chat_bubble_user" else "chat_bubble_assistant")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUser) "YOU" else "J.A.R.V.I.S",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isUser) hud.primary else if (message.isError) JarvisRose else JarvisEmerald
                    )
                    Text(
                        text = buildString {
                            append(timeLabel)
                            if (isCurrentlyPlaying && activeVoiceSource != VoicePlaybackSource.NONE) {
                                append(" • ${activeVoiceSource.label}")
                            } else if (isCurrentlySynthesizing) {
                                append(" • VOICE…")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = if (message.content.any { it in '\u0600'..'\u06FF' }) TextAlign.End else TextAlign.Start,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!isUser) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isCurrentlyPlaying) {
                            IconButton(onClick = onStop) {
                                Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = JarvisRose)
                            }
                        } else {
                            IconButton(onClick = onPlay) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Play message", tint = hud.primary)
                            }
                        }
                        IconButton(onClick = onReplay) {
                            Icon(Icons.Filled.Replay, contentDescription = "Replay message", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onCopy) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy message", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Filled.Share, contentDescription = "Share message", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onSaveMemory) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = "Save to memory", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isLatestAssistant && showRetryChip) {
                            TextButton(onClick = onRetry) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = JarvisAmber)
                                Spacer(Modifier.width(4.dp))
                                Text("Retry", color = JarvisAmber, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (message.content.contains("reminder", ignoreCase = true) || message.content.contains("alarm", ignoreCase = true)) {
                            TextButton(onClick = { onOpenTab(JarvisTab.TASKS) }) {
                                Text("View Tasks", color = hud.primary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (isLatestAssistant && message.content.length > 80) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = { onFollowUpPrompt("Summarize that in 2 short bullets") },
                                label = { Text("Summarize", style = MaterialTheme.typography.labelSmall) }
                            )
                            AssistChip(
                                onClick = { onFollowUpPrompt("Give more detail on that") },
                                label = { Text("More detail", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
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
    val hud = LocalJarvisHudStyle.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Conversation History", style = MaterialTheme.typography.titleMedium, color = hud.primary)
            Button(onClick = onNewChat, modifier = Modifier.testTag("history_new_chat_button")) {
                Text("New Chat")
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (sessions.isEmpty()) {
            Text(
                "No saved conversations yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().height(360.dp)
            ) {
                items(sessions, key = { it.id }) { session ->
                    val isActive = session.id == activeSessionId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isActive) hud.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, if (isActive) hud.primary else hud.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(session.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.title.ifBlank { "New Conversation" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(session.updatedAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDelete(session.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete conversation", tint = JarvisRose)
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}
