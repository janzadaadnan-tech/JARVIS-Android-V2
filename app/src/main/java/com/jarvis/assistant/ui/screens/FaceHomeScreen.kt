package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.model.JarvisTab
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.CinematicAmbientField
import com.jarvis.assistant.ui.components.CinematicFaceImage
import com.jarvis.assistant.ui.components.FaceVisualState
import com.jarvis.assistant.ui.components.cinematicFaceHeightDp
import com.jarvis.assistant.ui.components.faceVisualStateFor
import com.jarvis.assistant.ui.components.rememberCinematicFaceMotion
import com.jarvis.assistant.voice.LipSyncTracker

/**
 * Full-screen cinematic AI face: the JARVIS home screen.
 * - The face is the approved image, animated by a mesh rig (see RiggedFace). It is not redrawn with Canvas.
 * - Tapping the face starts the existing voice flow (same handler as the chat mic).
 * - "Assistant" opens the chat in one tap.
 * - "Menu" opens Controls, Memory, Tasks and Settings.
 * Only layout and state are changed here. No voice, chat or phone-control logic is changed.
 */
@Composable
fun FaceHomeScreen(
    state: JarvisUiState,
    animated: Boolean,
    onFaceTap: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenTab: (JarvisTab) -> Unit,
    modifier: Modifier = Modifier,
    lipSync: LipSyncTracker? = null
) {
    val faceState = faceVisualStateFor(
        status = state.status,
        isListening = state.isListening,
        isThinking = state.isProcessing,
        isSpeaking = state.isSpeaking
    )
    var menuOpen by remember { mutableStateOf(false) }
    val motion = rememberCinematicFaceMotion(animated = animated)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("face_home_screen")
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0B2640), Color(0xFF02060D)),
                    radius = 1400f
                )
            )
    ) {
        val faceHeight = cinematicFaceHeightDp(maxWidth.value, maxHeight.value).dp

        CinematicAmbientField(motion = motion)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StatusRow(faceState = faceState, wakeWordAwake = state.wakeWordAwake)

            Spacer(modifier = Modifier.weight(1f))

            CinematicFaceImage(
                faceState = faceState,
                audioLevel = state.audioLevel,
                motion = motion,
                animated = animated,
                onClick = onFaceTap,
                faceHeight = faceHeight,
                modifier = Modifier.testTag("face_home_avatar"),
                lipSync = lipSync
            )

            Spacer(modifier = Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenAssistant,
                    modifier = Modifier.testTag("face_home_assistant_button")
                ) {
                    Text("Assistant", style = MaterialTheme.typography.labelLarge)
                }
                Box {
                    OutlinedButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.testTag("face_home_menu_button")
                    ) {
                        Text("Menu", style = MaterialTheme.typography.labelLarge)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        listOf(JarvisTab.CONTROLS, JarvisTab.MEMORY, JarvisTab.TASKS, JarvisTab.SETTINGS).forEach { tab ->
                            DropdownMenuItem(
                                text = { Text(tab.label) },
                                onClick = {
                                    menuOpen = false
                                    onOpenTab(tab)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(faceState: FaceVisualState, wakeWordAwake: Boolean) {
    val dotColor = when (faceState) {
        FaceVisualState.ERROR -> Color(0xFFFF5C7A)
        FaceVisualState.LISTENING -> Color(0xFF3DFFB0)
        FaceVisualState.THINKING -> Color(0xFFFFC857)
        FaceVisualState.SPEAKING -> Color(0xFFBDEBFF)
        FaceVisualState.IDLE -> Color(0xFF2EA8FF)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = faceState.label,
                color = dotColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("face_home_status")
            )
        }
        Text(
            text = if (wakeWordAwake) "AWAKE" else "SAY \"JARVIS\"",
            color = Color(0xFF7FB8E6),
            fontSize = 11.sp,
            modifier = Modifier.height(20.dp)
        )
    }
}
