package com.jarvis.assistant.futuristic

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.network.IntelSource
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun projectLatLon(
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
 * Global Intelligence Radar (Feature 2):
 * Interactive draggable 3D rotating Earth globe projecting real geographic continent outlines,
 * searchable country/city selector, and real live weather & news lookup via Worker /intel.
 */
@Composable
fun GlobalRadarScreen(
    isLoadingIntel: Boolean,
    lastIntelSummary: String?,
    lastIntelSources: List<IntelSource>,
    lastIntelQuery: String,
    lastIntelFetchedAtMillis: Long?,
    onFetchWeather: (String) -> Unit,
    onFetchIntel: (String) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedLocation by remember { mutableStateOf(WorldCityCatalog.locations.first()) }
    var manualLonOffset by remember { mutableFloatStateOf(selectedLocation.lon.toFloat()) }
    var manualLatOffset by remember { mutableFloatStateOf(selectedLocation.lat.toFloat().coerceIn(-45f, 45f)) }
    var autoSpin by remember { mutableStateOf(true) }

    val matchingLocations = remember(searchQuery) { WorldCityCatalog.search(searchQuery) }

    val infinite = rememberInfiniteTransition(label = "radar_globe")
    val spinLon by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_lon"
    )
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )

    val displayLon = if (autoSpin) (manualLonOffset + spinLon) % 360f else manualLonOffset

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("global_radar_screen")
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "GLOBAL INTELLIGENCE RADAR",
                    style = MaterialTheme.typography.titleMedium,
                    color = JarvisCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${selectedLocation.city}, ${selectedLocation.country} (${String.format(Locale.US, "%.2f°, %.2f°", selectedLocation.lat, selectedLocation.lon)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisTextSecondary
                )
            }
            Surface(
                color = if (autoSpin) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .border(1.dp, if (autoSpin) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                    .clickable { autoSpin = !autoSpin }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("radar_autospin_toggle")
            ) {
                Text(
                    text = if (autoSpin) "SPIN ON" else "PAUSED",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (autoSpin) JarvisCyan else JarvisTextSecondary
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Interactive 3D Rotating Earth Globe
        Surface(
            color = Color(0xFF020914),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(268.dp)
                .border(1.2.dp, JarvisCyan.copy(alpha = 0.48f), RoundedCornerShape(22.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        autoSpin = false
                        manualLonOffset -= dragAmount.x * 0.45f
                        manualLatOffset = (manualLatOffset + dragAmount.y * 0.35f).coerceIn(-65f, 65f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = size.minDimension * 0.42f

                // Outer atmosphere glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(JarvisElectricBlue.copy(alpha = 0.26f), JarvisCyan.copy(alpha = 0.08f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = r * 1.24f
                    ),
                    radius = r * 1.24f,
                    center = Offset(cx, cy)
                )

                // Ocean sphere fill
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF0A2444), Color(0xFF041022)),
                        center = Offset(cx - r * 0.22f, cy - r * 0.22f),
                        radius = r * 1.25f
                    ),
                    radius = r,
                    center = Offset(cx, cy)
                )

                // Latitude & longitude graticule
                for (lat in -60..60 step 30) {
                    val path = Path()
                    var drawing = false
                    for (lon in -180..180 step 10) {
                        val (x, y, z) = projectLatLon(lat.toDouble(), lon.toDouble(), displayLon, manualLatOffset, cx, cy, r)
                        if (z > 0.0) {
                            if (!drawing) {
                                path.moveTo(x, y)
                                drawing = true
                            } else {
                                path.lineTo(x, y)
                            }
                        } else {
                            drawing = false
                        }
                    }
                    drawPath(path, color = JarvisCyan.copy(alpha = 0.14f), style = Stroke(width = 0.8.dp.toPx()))
                }

                for (lon in -180 until 180 step 30) {
                    val path = Path()
                    var drawing = false
                    for (lat in -85..85 step 8) {
                        val (x, y, z) = projectLatLon(lat.toDouble(), lon.toDouble(), displayLon, manualLatOffset, cx, cy, r)
                        if (z > 0.0) {
                            if (!drawing) {
                                path.moveTo(x, y)
                                drawing = true
                            } else {
                                path.lineTo(x, y)
                            }
                        } else {
                            drawing = false
                        }
                    }
                    drawPath(path, color = JarvisCyan.copy(alpha = 0.14f), style = Stroke(width = 0.8.dp.toPx()))
                }

                // Real simplified continent polygons projected on the 3D sphere
                WorldCityCatalog.continentPolygons.forEach { poly ->
                    val path = Path()
                    var started = false
                    poly.forEach { (plat, plon) ->
                        val (x, y, z) = projectLatLon(plat, plon, displayLon, manualLatOffset, cx, cy, r)
                        if (z > -0.05) {
                            if (!started) {
                                path.moveTo(x, y)
                                started = true
                            } else {
                                path.lineTo(x, y)
                            }
                        } else {
                            started = false
                        }
                    }
                    drawPath(path, color = JarvisCyan.copy(alpha = 0.62f), style = Stroke(width = 1.5.dp.toPx()))
                }

                // City pins
                WorldCityCatalog.locations.forEach { loc ->
                    val (x, y, z) = projectLatLon(loc.lat, loc.lon, displayLon, manualLatOffset, cx, cy, r)
                    if (z > 0.05) {
                        val isSelected = loc.city == selectedLocation.city && loc.country == selectedLocation.country
                        drawCircle(
                            color = if (isSelected) JarvisAmber else JarvisEmerald.copy(alpha = 0.8f),
                            radius = if (isSelected) 5.dp.toPx() else 2.2.dp.toPx(),
                            center = Offset(x, y)
                        )
                        if (isSelected) {
                            val pulseFrac = (sweepAngle % 120f) / 120f
                            drawCircle(
                                color = JarvisAmber.copy(alpha = 1f - pulseFrac),
                                radius = (6f + pulseFrac * 18f).dp.toPx(),
                                center = Offset(x, y),
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }
                    }
                }

                // Globe rim & rotating radar sweep line
                drawCircle(color = JarvisCyan.copy(alpha = 0.72f), radius = r, center = Offset(cx, cy), style = Stroke(width = 1.6.dp.toPx()))
                val sweepRad = sweepAngle * PI.toFloat() / 180f
                drawLine(
                    color = JarvisCyan.copy(alpha = 0.45f),
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(sweepRad) * r, cy + sin(sweepRad) * r),
                    strokeWidth = 1.4.dp.toPx()
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search city, country, or region (e.g., Tokyo, Pakistan)") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = JarvisCyan) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = JarvisCyan,
                unfocusedBorderColor = JarvisSurfaceBorder,
                focusedTextColor = JarvisTextPrimary,
                unfocusedTextColor = JarvisTextPrimary
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("radar_search_input")
        )

        Spacer(Modifier.height(8.dp))

        // Matching location chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(matchingLocations, key = { "${it.city}_${it.country}" }) { loc ->
                val active = loc == selectedLocation
                Surface(
                    color = if (active) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .border(1.dp, if (active) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            selectedLocation = loc
                            manualLonOffset = loc.lon.toFloat()
                            manualLatOffset = loc.lat.toFloat().coerceIn(-55f, 55f)
                            autoSpin = false
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "${loc.city}, ${loc.country}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) JarvisCyan else JarvisTextSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Live Weather & News Actions
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onFetchWeather(selectedLocation.city) },
                enabled = !isLoadingIntel,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("radar_weather_button")
            ) {
                Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Live Weather", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onFetchIntel("latest news in ${selectedLocation.city} ${selectedLocation.country}") },
                enabled = !isLoadingIntel,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("radar_intel_button")
            ) {
                Icon(Icons.Filled.Public, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Regional News", color = JarvisCyan, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(12.dp))

        if (isLoadingIntel) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp)
            ) {
                CircularProgressIndicator(color = JarvisCyan, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Querying live intelligence feed…", color = JarvisTextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (!lastIntelSummary.isNullOrBlank()) {
            val timestamp = remember(lastIntelFetchedAtMillis) {
                if (lastIntelFetchedAtMillis != null && lastIntelFetchedAtMillis > 0L) {
                    SimpleDateFormat("HH:mm:ss z", Locale.US).format(Date(lastIntelFetchedAtMillis))
                } else "Live"
            }
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = lastIntelQuery.ifBlank { "${selectedLocation.city}, ${selectedLocation.country}" },
                            style = MaterialTheme.typography.labelMedium,
                            color = JarvisCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = timestamp,
                            style = MaterialTheme.typography.labelSmall,
                            color = JarvisTextMuted
                        )
                    }
                    Text(
                        text = lastIntelSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisTextPrimary
                    )
                    if (lastIntelSources.isNotEmpty()) {
                        Text("Verified Sources", style = MaterialTheme.typography.labelSmall, color = JarvisAmber)
                        lastIntelSources.take(5).forEach { src ->
                            Surface(
                                color = Color(0xFF06162A),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (src.url.startsWith("https://")) {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                                            }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                val datePart = src.publishedAt?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                                Text(
                                    text = "${src.title}$datePart",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = JarvisElectricBlue,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else if (!isLoadingIntel) {
            Text(
                text = "Drag the globe to inspect any region, pick a city above, and tap Live Weather or Regional News for real-time Worker /intel data.",
                style = MaterialTheme.typography.labelSmall,
                color = JarvisTextMuted
            )
        }
    }
}
