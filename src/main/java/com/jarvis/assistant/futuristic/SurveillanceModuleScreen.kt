package com.jarvis.assistant.futuristic

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.security.surveillance.PhoneCameraState
import com.jarvis.assistant.security.surveillance.SecurityEvent
import com.jarvis.assistant.security.surveillance.SurveillanceSession
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Surveillance Center (phone camera motion detection only).
 *
 * - Runs only while this screen is open, and stops when it is left.
 * - No live video preview and no recording. Frames are analysed on-device and not saved or uploaded.
 * - RTSP / IP cameras are not available in this build (media library not added yet).
 */
@Composable
fun SurveillanceModuleScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val monitor = remember { SurveillanceSession.monitor(context) }
    val state by monitor.state.collectAsState()
    var events by remember { mutableStateOf<List<SecurityEvent>>(emptyList()) }
    var permissionDenied by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            permissionDenied = false
            monitor.start()
        } else {
            permissionDenied = true
        }
    }

    // Refresh the history list while the screen is visible.
    LaunchedEffect(Unit) {
        while (isActive) {
            events = SurveillanceSession.events()
            delay(1000L)
        }
    }

    // Leaving this module releases the camera.
    DisposableEffect(Unit) {
        onDispose { monitor.stop() }
    }

    val running = state is PhoneCameraState.Starting || state is PhoneCameraState.Running
    val statusLine = when (val s = state) {
        is PhoneCameraState.Idle -> "NO CAMERA CONNECTED"
        is PhoneCameraState.Starting -> "STARTING PHONE CAMERA"
        is PhoneCameraState.Running -> "PHONE CAMERA ACTIVE · motion detection only"
        is PhoneCameraState.Error -> "CAMERA ERROR: ${s.reason}"
    }
    val timeFormat = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = "SURVEILLANCE CENTER", color = JarvisCyan, fontSize = 18.sp)
        Text(text = statusLine, color = JarvisTextPrimary, fontSize = 14.sp)
        Text(
            text = "Phone camera motion detection. No live preview, no recording, no upload. Runs only while this screen is open.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !running,
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        monitor.start()
                    } else {
                        cameraLauncher.launch(Manifest.permission.CAMERA)
                    }
                }
            ) {
                Text("Start camera")
            }
            OutlinedButton(enabled = running, onClick = { monitor.stop() }) {
                Text("Stop")
            }
        }

        if (permissionDenied) {
            Text(text = "Camera permission denied. Motion detection stays off.", color = JarvisRose, fontSize = 12.sp)
        }

        Text(text = "RTSP / IP cameras: not available in this build.", color = JarvisTextSecondary, fontSize = 12.sp)

        Text(text = "Motion history", color = JarvisCyan, fontSize = 14.sp)
        if (events.isEmpty()) {
            Text(text = "No events yet.", color = JarvisTextSecondary, fontSize = 12.sp)
        } else {
            events.take(50).forEach { event ->
                Text(
                    text = "${timeFormat.format(Date(event.timestampMs))} · ${event.type.name} · ${event.detail}",
                    color = JarvisTextPrimary,
                    fontSize = 12.sp
                )
            }
        }
    }
}
