package com.jarvis.assistant.futuristic

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

/**
 * Gesture Control (Feature 3):
 * Real Camera2 luminance-motion gesture recognition mapped to HUD navigation, volume, and media controls,
 * with runtime CAMERA permission flow and optional confirmation before sensitive actions.
 */
@Composable
fun GestureControlScreen(
    hasCameraPermission: Boolean,
    config: GestureConfig,
    onRequestCameraPermission: () -> Unit,
    onUpdateConfig: (GestureConfig) -> Unit,
    onExecuteAction: (GestureActionType) -> Unit
) {
    val engine = remember { GestureControlEngine() }
    var lastGestureLabel by remember { mutableStateOf("Waiting for motion…") }
    var pendingConfirm by remember { mutableStateOf<Pair<DetectedGesture, GestureActionType>?>(null) }

    fun handleGesture(gesture: DetectedGesture) {
        val action = when (gesture) {
            DetectedGesture.SWIPE_LEFT -> config.swipeLeftAction
            DetectedGesture.SWIPE_RIGHT -> config.swipeRightAction
            DetectedGesture.SWIPE_UP -> config.swipeUpAction
            DetectedGesture.SWIPE_DOWN -> config.swipeDownAction
            DetectedGesture.HOLD -> config.holdAction
        }
        lastGestureLabel = "${gesture.label} → ${action.label}"
        if (action == GestureActionType.NONE) return
        val isSensitive = action == GestureActionType.VOLUME_UP || action == GestureActionType.VOLUME_DOWN || action == GestureActionType.MEDIA_PLAY_PAUSE
        if (config.requireConfirmForSensitive && isSensitive) {
            pendingConfirm = gesture to action
        } else {
            onExecuteAction(action)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("gesture_control_screen")
    ) {
        Text(
            text = "OPTICAL GESTURE CONTROL",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Wave left/right/up/down or hold palm in front of the camera to control JARVIS.",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(10.dp))

        if (!hasCameraPermission) {
            Button(
                onClick = onRequestCameraPermission,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("gesture_request_camera_button")
            ) {
                Text("Grant Camera Permission", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
        }

        // Live optical camera feed
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.2.dp, if (config.enabled) JarvisEmerald else JarvisSurfaceBorder, RoundedCornerShape(18.dp))
        ) {
            Camera2Preview(
                hasCameraPermission = hasCameraPermission && config.enabled,
                useFrontCamera = config.useFrontCamera,
                onLumaFrame = if (config.enabled) { bytes, w, h ->
                    val detected = engine.analyzeFrame(
                        luma = bytes,
                        width = w,
                        height = h,
                        sensitivity = config.sensitivity,
                        mirrorX = config.useFrontCamera
                    )
                    if (detected != null) {
                        handleGesture(detected)
                    }
                } else null,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                color = Color(0xBB040D1B),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp)
            ) {
                Text(
                    text = if (config.enabled) lastGestureLabel else "Tracking paused — enable switch below",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (config.enabled) JarvisCyan else JarvisTextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Enable Camera Gesture Tracking", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = {
                            if (it && !hasCameraPermission) {
                                onRequestCameraPermission()
                            } else {
                                engine.reset()
                                onUpdateConfig(config.copy(enabled = it))
                            }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisCyan),
                        modifier = Modifier.testTag("gesture_enable_switch")
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Use Front Camera", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                    Switch(
                        checked = config.useFrontCamera,
                        onCheckedChange = {
                            engine.reset()
                            onUpdateConfig(config.copy(useFrontCamera = it))
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisCyan)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Confirm Volume / Media Actions", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                    Switch(
                        checked = config.requireConfirmForSensitive,
                        onCheckedChange = { onUpdateConfig(config.copy(requireConfirmForSensitive = it)) },
                        colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisAmber)
                    )
                }

                Column {
                    Text(
                        text = "Sensitivity: ${(config.sensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisTextSecondary
                    )
                    Slider(
                        value = config.sensitivity,
                        onValueChange = { onUpdateConfig(config.copy(sensitivity = it)) },
                        valueRange = 0.2f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = JarvisCyan, activeTrackColor = JarvisCyan)
                    )
                }

                Text("Gesture Mapping (tap to cycle)", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                GestureMappingRow("Swipe Left", config.swipeLeftAction) { onUpdateConfig(config.copy(swipeLeftAction = it)) }
                GestureMappingRow("Swipe Right", config.swipeRightAction) { onUpdateConfig(config.copy(swipeRightAction = it)) }
                GestureMappingRow("Swipe Up", config.swipeUpAction) { onUpdateConfig(config.copy(swipeUpAction = it)) }
                GestureMappingRow("Swipe Down", config.swipeDownAction) { onUpdateConfig(config.copy(swipeDownAction = it)) }
                GestureMappingRow("Hold / Palm", config.holdAction) { onUpdateConfig(config.copy(holdAction = it)) }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Transparency note: uses real-time Camera2 luminance-centroid optical motion tracking on-device (not 21-point MediaPipe finger-skeleton tracking).",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }

    pendingConfirm?.let { (gesture, action) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("Confirm Gesture Action", color = JarvisTextPrimary) },
            text = { Text("Detected ${gesture.label}. Run \"${action.label}\"?", color = JarvisTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    onExecuteAction(action)
                }) { Text("Run", color = JarvisCyan, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("Cancel", color = JarvisTextMuted) }
            },
            containerColor = JarvisSurfaceElevated
        )
    }
}

@Composable
private fun GestureMappingRow(
    gestureLabel: String,
    current: GestureActionType,
    onSelect: (GestureActionType) -> Unit
) {
    val entries = GestureActionType.entries
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(10.dp))
            .clickable {
                val next = entries[(entries.indexOf(current) + 1) % entries.size]
                onSelect(next)
            }
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Text(gestureLabel, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
        Text(current.label, style = MaterialTheme.typography.labelMedium, color = JarvisCyan)
    }
}
