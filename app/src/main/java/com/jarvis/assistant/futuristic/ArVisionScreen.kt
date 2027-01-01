package com.jarvis.assistant.futuristic

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import kotlin.math.roundToInt

/**
 * Checks if Google Play Services for AR (ARCore) is installed on this device.
 */
fun isArCorePackageInstalled(context: Context): Boolean = runCatching {
    context.packageManager.getPackageInfo("com.google.ar.core", 0) != null
}.getOrDefault(false)

/**
 * Augmented Reality Vision Mode (Feature 11):
 * Real-time Camera2 preview + ARCore availability probe + gyroscope/rotation-vector horizon,
 * compass azimuth, reticle, and floating AI vision label overlays.
 */
@Composable
fun ArVisionScreen(
    hasCameraPermission: Boolean,
    isScanning: Boolean,
    lastScan: ObjectScanResult?,
    onRequestCameraPermission: () -> Unit,
    onAnalyzeFrame: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    val arCoreInstalled = remember { isArCorePackageInstalled(context) }
    val controller = remember { Camera2PreviewController() }

    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var pitchDeg by remember { mutableFloatStateOf(0f) }
    var rollDeg by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotSensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val rotMatrix = FloatArray(9)
        val orient = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    SensorManager.getOrientation(rotMatrix, orient)
                    azimuthDeg = ((Math.toDegrees(orient[0].toDouble()).toFloat()) + 360f) % 360f
                    pitchDeg = Math.toDegrees(orient[1].toDouble()).toFloat()
                    rollDeg = Math.toDegrees(orient[2].toDouble()).toFloat()
                } else if (event.sensor.type == Sensor.TYPE_ACCELEROMETER && event.values.size >= 3) {
                    pitchDeg = (event.values[1] * 9f).coerceIn(-90f, 90f)
                    rollDeg = (event.values[0] * 9f).coerceIn(-90f, 90f)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (rotSensor != null) {
            sm?.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    val infinite = rememberInfiniteTransition(label = "ar_scan")
    val sweepY by infinite.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sweep_y"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("ar_vision_screen")
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "AUGMENTED REALITY HUD",
                    style = MaterialTheme.typography.titleMedium,
                    color = JarvisCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (arCoreInstalled) "ARCore detected • Sensor HUD overlay active"
                    else "ARCore unavailable • Sensor-driven HUD fallback",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (arCoreInstalled) JarvisEmerald else JarvisAmber
                )
            }
            Text(
                text = "HDG ${azimuthDeg.roundToInt()}°",
                style = MaterialTheme.typography.labelLarge,
                color = JarvisCyan,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .border(1.4.dp, JarvisCyan.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
        ) {
            Camera2Preview(
                hasCameraPermission = hasCameraPermission,
                useFrontCamera = false,
                controller = controller,
                modifier = Modifier.fillMaxSize()
            )

            // Live Gyroscope / Horizon HUD Overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val pitchOffset = (pitchDeg / 90f) * (size.height * 0.25f)

                rotate(degrees = -rollDeg.coerceIn(-45f, 45f), pivot = Offset(cx, cy)) {
                    // Artificial horizon line
                    drawLine(
                        color = JarvisCyan.copy(alpha = 0.65f),
                        start = Offset(cx - 110.dp.toPx(), cy + pitchOffset),
                        end = Offset(cx - 32.dp.toPx(), cy + pitchOffset),
                        strokeWidth = 1.8.dp.toPx()
                    )
                    drawLine(
                        color = JarvisCyan.copy(alpha = 0.65f),
                        start = Offset(cx + 32.dp.toPx(), cy + pitchOffset),
                        end = Offset(cx + 110.dp.toPx(), cy + pitchOffset),
                        strokeWidth = 1.8.dp.toPx()
                    )
                }

                // Target reticle
                drawCircle(color = JarvisCyan.copy(alpha = 0.72f), radius = 44.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.4.dp.toPx()))
                drawCircle(color = JarvisAmber, radius = 3.dp.toPx(), center = Offset(cx, cy))

                // Scanning sweep line
                val sy = sweepY * size.height
                drawLine(
                    color = JarvisCyan.copy(alpha = 0.35f),
                    start = Offset(0f, sy),
                    end = Offset(size.width, sy),
                    strokeWidth = 1.4.dp.toPx()
                )
            }

            // Compass Telemetry Badge (Top)
            Surface(
                color = Color(0xAA040D1B),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(10.dp)
            ) {
                Text(
                    text = "PITCH ${pitchDeg.roundToInt()}°   ROLL ${rollDeg.roundToInt()}°   AZM ${azimuthDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisCyan,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // Floating AI Vision Object Label Overlay
            if (lastScan != null) {
                Surface(
                    color = Color(0xCC041427),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                        .border(1.dp, JarvisEmerald.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "${lastScan.objectName} (${lastScan.confidenceLabel})",
                            style = MaterialTheme.typography.labelLarge,
                            color = JarvisEmerald,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${lastScan.category} • ${lastScan.shape.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = JarvisTextPrimary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (!hasCameraPermission) {
                        onRequestCameraPermission()
                    } else {
                        controller.captureBitmap()?.let(onAnalyzeFrame)
                    }
                },
                enabled = !isScanning,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ar_identify_button")
            ) {
                Text(
                    text = if (!hasCameraPermission) "Grant Camera" else if (isScanning) "Identifying…" else "Identify Target",
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Transparency note: full 3D plane-anchored ARCore meshing is not bundled to preserve minSdk 23 and APK size; HUD uses real Camera2 + rotation sensors + Worker /vision.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }
}
