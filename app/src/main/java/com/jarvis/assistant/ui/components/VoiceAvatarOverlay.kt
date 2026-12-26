package com.jarvis.assistant.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisPureBlack
import kotlinx.coroutines.delay

/** Full-screen avatar while you talk to JARVIS or it answers. "Show chat" hides it for that turn. */
@Composable
fun VoiceAvatarOverlay(
    workerUrl: String,
    status: AssistantStatus,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    caption: String,
    onStop: () -> Unit
) {
    val talking = isListening || isSpeaking
    var turnActive by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(talking, isThinking) {
        if (talking) {
            turnActive = true
        } else if (!isThinking) {
            // Short gap so the avatar does not flicker between listening and the answer.
            delay(900)
            turnActive = false
            hidden = false
        }
    }
    AnimatedVisibility(visible = turnActive && !hidden, enter = fadeIn(), exit = fadeOut()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(JarvisPureBlack.copy(alpha = 0.95f))
                // Swallows touches so buttons underneath cannot be pressed by accident.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .testTag("voice_avatar_overlay")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text("J.A.R.V.I.S", style = MaterialTheme.typography.headlineSmall, color = JarvisCyan)
                AvatarPortrait(
                    workerUrl = workerUrl,
                    status = status,
                    isListening = isListening,
                    isThinking = isThinking,
                    isSpeaking = isSpeaking,
                    audioLevel = audioLevel,
                    height = 420.dp,
                    onClick = onStop
                )
                Text(
                    text = caption.ifBlank {
                        when {
                            isListening -> "Sun rahi hoon…"
                            isSpeaking -> "Jawab de rahi hoon…"
                            else -> "Soch rahi hoon…"
                        }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
                Button(onClick = onStop) { Text("Stop") }
                TextButton(onClick = { hidden = true }) { Text("Chat dikhao") }
            }
        }
    }
}
