package com.jarvis.assistant.futuristic

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class Vec3(val x: Float, val y: Float, val z: Float)

private fun rotY(v: Vec3, a: Float): Vec3 = Vec3(v.x * cos(a) + v.z * sin(a), v.y, -v.x * sin(a) + v.z * cos(a))
private fun rotX(v: Vec3, a: Float): Vec3 = Vec3(v.x, v.y * cos(a) - v.z * sin(a), v.y * sin(a) + v.z * cos(a))

private fun project(v: Vec3, cx: Float, cy: Float, scale: Float): Offset {
    val p = 3.0f / (3.0f - v.z).coerceAtLeast(0.5f)
    return Offset(cx + v.x * scale * p, cy + v.y * scale * p)
}

/**
 * 3D Object Scanner (Feature 7):
 * Live Camera2 input -> sends captured frame to Worker POST /vision -> identifies object & geometry
 * -> renders rotating 3D wireframe hologram model matching the detected object shape.
 */
@Composable
fun ObjectScannerScreen(
    hasCameraPermission: Boolean,
    isScanning: Boolean,
    lastScan: ObjectScanResult?,
    scanError: String?,
    onRequestCameraPermission: () -> Unit,
    onScanBitmap: (Bitmap) -> Unit,
    onOpenFallbackCameraPicker: () -> Unit
) {
    val controller = remember { Camera2PreviewController() }
    val infinite = rememberInfiniteTransition(label = "scanner_wire")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("object_scanner_screen")
    ) {
        Text(
            text = "3D OBJECT SCANNER",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Point rear camera at any object, scan via AI Vision, and inspect its holographic 3D wireframe.",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.2.dp, JarvisCyan.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
        ) {
            Camera2Preview(
                hasCameraPermission = hasCameraPermission,
                useFrontCamera = false,
                controller = controller,
                modifier = Modifier.fillMaxSize()
            )
            // Scanning reticle overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 34.dp.toPx()
                val arm = 22.dp.toPx()
                val c = if (isScanning) JarvisAmber else JarvisCyan
                val corners = listOf(
                    Offset(pad, pad) to (arm to arm),
                    Offset(size.width - pad, pad) to (-arm to arm),
                    Offset(pad, size.height - pad) to (arm to -arm),
                    Offset(size.width - pad, size.height - pad) to (-arm to -arm)
                )
                corners.forEach { (pt, delta) ->
                    drawLine(c, pt, Offset(pt.x + delta.first, pt.y), strokeWidth = 2.4.dp.toPx())
                    drawLine(c, pt, Offset(pt.x, pt.y + delta.second), strokeWidth = 2.4.dp.toPx())
                }
                if (isScanning) {
                    val sy = ((sin(angle * 2.5f) + 1f) * 0.5f) * size.height
                    drawLine(JarvisAmber.copy(alpha = 0.85f), Offset(pad, sy), Offset(size.width - pad, sy), strokeWidth = 2.dp.toPx())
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
                        val bmp = controller.captureBitmap()
                        if (bmp != null) onScanBitmap(bmp) else onOpenFallbackCameraPicker()
                    }
                },
                enabled = !isScanning,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("scanner_capture_button")
            ) {
                if (isScanning) {
                    CircularProgressIndicator(color = JarvisDeepNavy, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Scanning…", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.ViewInAr, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Object", fontWeight = FontWeight.Bold)
                }
            }
            OutlinedButton(
                onClick = onOpenFallbackCameraPicker,
                enabled = !isScanning,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("scanner_fallback_camera_button")
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = "Use system camera", tint = JarvisCyan)
            }
        }

        if (!scanError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(scanError, style = MaterialTheme.typography.bodySmall, color = JarvisAmber)
        }

        Spacer(Modifier.height(12.dp))
        // 3D Wireframe Hologram Viewport
        val activeShape = lastScan?.shape ?: ScannerShape.OCTAHEDRON
        Surface(
            color = Color(0xFF030B16),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .border(1.2.dp, JarvisElectricBlue.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val scale = size.minDimension * 0.34f
                    drawWireframeShape(activeShape, angle, cx, cy, scale, JarvisCyan)
                }
                Text(
                    text = "3D WIREFRAME: ${activeShape.label.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisCyan,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        if (lastScan != null) {
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(lastScan.objectName, style = MaterialTheme.typography.titleSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
                        Text(lastScan.confidenceLabel, style = MaterialTheme.typography.labelSmall, color = JarvisEmerald)
                    }
                    Text("Category: ${lastScan.category}", style = MaterialTheme.typography.labelMedium, color = JarvisAmber)
                    Text(lastScan.summary, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Transparency note: AI vision runs through your live Cloudflare Worker /vision endpoint. The 3D hologram renders a matched geometric wireframe proxy rather than cloud photogrammetry.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWireframeShape(
    shape: ScannerShape,
    angle: Float,
    cx: Float,
    cy: Float,
    scale: Float,
    color: Color
) {
    val stroke = Stroke(width = 1.6.dp.toPx())
    val ax = 0.45f
    fun xform(v: Vec3): Offset = project(rotX(rotY(v, angle), ax), cx, cy, scale)

    when (shape) {
        ScannerShape.CUBE -> {
            val pts = listOf(
                Vec3(-0.7f, -0.7f, -0.7f), Vec3(0.7f, -0.7f, -0.7f), Vec3(0.7f, 0.7f, -0.7f), Vec3(-0.7f, 0.7f, -0.7f),
                Vec3(-0.7f, -0.7f, 0.7f), Vec3(0.7f, -0.7f, 0.7f), Vec3(0.7f, 0.7f, 0.7f), Vec3(-0.7f, 0.7f, 0.7f)
            ).map(::xform)
            val edges = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4, 0 to 4, 1 to 5, 2 to 6, 3 to 7)
            edges.forEach { (a, b) -> drawLine(color, pts[a], pts[b], strokeWidth = stroke.width) }
        }
        ScannerShape.OCTAHEDRON -> {
            val pts = listOf(
                Vec3(0f, -0.95f, 0f), Vec3(0.85f, 0f, 0f), Vec3(0f, 0f, 0.85f),
                Vec3(-0.85f, 0f, 0f), Vec3(0f, 0f, -0.85f), Vec3(0f, 0.95f, 0f)
            ).map(::xform)
            val edges = listOf(0 to 1, 0 to 2, 0 to 3, 0 to 4, 5 to 1, 5 to 2, 5 to 3, 5 to 4, 1 to 2, 2 to 3, 3 to 4, 4 to 1)
            edges.forEach { (a, b) -> drawLine(color, pts[a], pts[b], strokeWidth = stroke.width) }
        }
        ScannerShape.CONE -> {
            val apex = xform(Vec3(0f, -0.9f, 0f))
            val base = (0 until 12).map { i ->
                val t = i * (2 * PI.toFloat() / 12f)
                xform(Vec3(cos(t) * 0.75f, 0.7f, sin(t) * 0.75f))
            }
            base.forEachIndexed { i, p ->
                drawLine(color, apex, p, strokeWidth = stroke.width)
                drawLine(color, p, base[(i + 1) % base.size], strokeWidth = stroke.width)
            }
        }
        ScannerShape.CYLINDER -> {
            val top = (0 until 14).map { i -> val t = i * (2 * PI.toFloat() / 14f); xform(Vec3(cos(t) * 0.58f, -0.8f, sin(t) * 0.58f)) }
            val bot = (0 until 14).map { i -> val t = i * (2 * PI.toFloat() / 14f); xform(Vec3(cos(t) * 0.58f, 0.8f, sin(t) * 0.58f)) }
            for (i in top.indices) {
                val n = (i + 1) % top.size
                drawLine(color, top[i], top[n], strokeWidth = stroke.width)
                drawLine(color, bot[i], bot[n], strokeWidth = stroke.width)
                if (i % 2 == 0) drawLine(color.copy(alpha = 0.7f), top[i], bot[i], strokeWidth = stroke.width)
            }
        }
        ScannerShape.SPHERE -> {
            for (lat in -60..60 step 30) {
                val phi = lat * PI.toFloat() / 180f
                val r = cos(phi) * 0.85f
                val y = sin(phi) * 0.85f
                val ring = (0 until 20).map { i -> val t = i * (2 * PI.toFloat() / 20f); xform(Vec3(cos(t) * r, y, sin(t) * r)) }
                ring.forEachIndexed { i, p -> drawLine(color.copy(alpha = 0.75f), p, ring[(i + 1) % ring.size], strokeWidth = stroke.width) }
            }
            for (m in 0 until 4) {
                val th = m * (PI.toFloat() / 4f)
                val mer = (0 until 20).map { i -> val phi = i * (2 * PI.toFloat() / 20f); xform(Vec3(cos(phi) * cos(th) * 0.85f, sin(phi) * 0.85f, cos(phi) * sin(th) * 0.85f)) }
                mer.forEachIndexed { i, p -> drawLine(color.copy(alpha = 0.5f), p, mer[(i + 1) % mer.size], strokeWidth = 1.dp.toPx()) }
            }
        }
        ScannerShape.TORUS -> {
            val major = 0.65f
            val minor = 0.25f
            val loops = 8
            val segs = 18
            for (i in 0 until loops) {
                val u = i * (2 * PI.toFloat() / loops)
                val ring = (0 until segs).map { j ->
                    val v = j * (2 * PI.toFloat() / segs)
                    val x = (major + minor * cos(v)) * cos(u)
                    val z = (major + minor * cos(v)) * sin(u)
                    val y = minor * sin(v)
                    xform(Vec3(x, y, z))
                }
                ring.forEachIndexed { j, p -> drawLine(color.copy(alpha = 0.78f), p, ring[(j + 1) % ring.size], strokeWidth = stroke.width) }
            }
            val outer = (0 until 24).map { i -> val u = i * (2 * PI.toFloat() / 24f); xform(Vec3((major + minor) * cos(u), 0f, (major + minor) * sin(u))) }
            outer.forEachIndexed { i, p -> drawLine(color, p, outer[(i + 1) % outer.size], strokeWidth = stroke.width) }
        }
    }
}
