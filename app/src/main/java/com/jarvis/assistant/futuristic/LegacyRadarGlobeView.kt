package com.jarvis.assistant.futuristic

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun projectLatLonLegacy(
    latDeg: Double,
    lonDeg: Double,
    rotLonDeg: Float,
    rotLatDeg: Float,
    cx: Float,
    cy: Float,
    radius: Float
): Triple<Float, Float, Double> {
    val lat = Math.toRadians(latDeg)
    val lon = Math.toRadians(lonDeg - rotLonDeg)
    val phi0 = Math.toRadians(rotLatDeg.toDouble())
    val cosLat = cos(lat)
    val sinLat = sin(lat)
    val cosLon = cos(lon)
    val sinLon = sin(lon)
    val cosPhi0 = cos(phi0)
    val sinPhi0 = sin(phi0)
    val z = sinPhi0 * sinLat + cosPhi0 * cosLat * cosLon
    val x = cosLat * sinLon
    val y = cosPhi0 * sinLat - sinPhi0 * cosLat * cosLon
    return Triple(cx + (x * radius).toFloat(), cy - (y * radius).toFloat(), z)
}

/**
 * Preserved offline orthographic globe fallback (not the primary map).
 * Only shown when the user explicitly toggles Offline Globe or if the real MapLibre GL map fails to initialize.
 */
@Composable
fun LegacyRadarGlobeView(
    selectedLat: Double,
    selectedLon: Double,
    autoSpin: Boolean,
    onDragStoppedSpin: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualLon by remember(selectedLon) { mutableFloatStateOf(selectedLon.toFloat()) }
    var manualLat by remember(selectedLat) { mutableFloatStateOf(selectedLat.toFloat().coerceIn(-55f, 55f)) }

    val infinite = rememberInfiniteTransition(label = "legacy_radar_globe")
    val spinLon by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(28000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin_lon"
    )
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    val displayLon = if (autoSpin) (manualLon + spinLon) % 360f else manualLon

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragStoppedSpin()
                    manualLon -= dragAmount.x * 0.45f
                    manualLat = (manualLat + dragAmount.y * 0.35f).coerceIn(-65f, 65f)
                }
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.42f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(JarvisElectricBlue.copy(alpha = 0.26f), JarvisCyan.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r * 1.24f
            ),
            radius = r * 1.24f,
            center = Offset(cx, cy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF0A2444), Color(0xFF041022)),
                center = Offset(cx - r * 0.22f, cy - r * 0.22f),
                radius = r * 1.25f
            ),
            radius = r,
            center = Offset(cx, cy)
        )

        WorldCityCatalog.continentPolygons.forEach { poly ->
            val path = Path()
            var started = false
            poly.forEach { (plat, plon) ->
                val (x, y, z) = projectLatLonLegacy(plat, plon, displayLon, manualLat, cx, cy, r)
                if (z > -0.05) {
                    if (!started) {
                        path.moveTo(x, y)
                        started = true
                    } else path.lineTo(x, y)
                } else started = false
            }
            drawPath(path, color = JarvisCyan.copy(alpha = 0.58f), style = Stroke(width = 1.4.dp.toPx()))
        }

        WorldCityCatalog.locations.forEach { loc ->
            val (x, y, z) = projectLatLonLegacy(loc.lat, loc.lon, displayLon, manualLat, cx, cy, r)
            if (z > 0.05) {
                drawCircle(color = JarvisEmerald.copy(alpha = 0.7f), radius = 2.dp.toPx(), center = Offset(x, y))
            }
        }

        val (sx, sy, sz) = projectLatLonLegacy(selectedLat, selectedLon, displayLon, manualLat, cx, cy, r)
        if (sz > 0.0) {
            drawCircle(color = JarvisAmber, radius = 5.dp.toPx(), center = Offset(sx, sy))
            val pulse = (sweepAngle % 120f) / 120f
            drawCircle(
                color = JarvisAmber.copy(alpha = 1f - pulse),
                radius = (6f + pulse * 18f).dp.toPx(),
                center = Offset(sx, sy),
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        drawCircle(color = JarvisCyan.copy(alpha = 0.7f), radius = r, center = Offset(cx, cy), style = Stroke(width = 1.4.dp.toPx()))
        val sweepRad = sweepAngle * PI.toFloat() / 180f
        drawLine(
            color = JarvisCyan.copy(alpha = 0.4f),
            start = Offset(cx, cy),
            end = Offset(cx + cos(sweepRad) * r, cy + sin(sweepRad) * r),
            strokeWidth = 1.2.dp.toPx()
        )
    }
}
