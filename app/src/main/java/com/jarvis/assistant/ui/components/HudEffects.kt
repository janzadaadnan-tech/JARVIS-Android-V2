package com.jarvis.assistant.ui.components

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** True on low-RAM phones, in battery saver, or when system animations are turned off. */
@Composable
fun rememberHudLite(): Boolean {
    val context = LocalContext.current
    return remember {
        val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        activity?.isLowRamDevice == true || power?.isPowerSaveMode == true ||
            (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
    }
}

/** Animation phase in seconds. Read it only inside a draw block so frames redraw without recomposing. */
@Composable
fun rememberHudPhase(speed: Float = 1f): FloatState {
    val lite = rememberHudLite()
    val phase = remember { mutableFloatStateOf(0f) }
    val currentSpeed = androidx.compose.runtime.rememberUpdatedState(speed)
    LaunchedEffect(lite) {
        if (lite) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                phase.floatValue += (now - last) / 1_000_000_000f * currentSpeed.value
                last = now
            }
        }
    }
    return phase
}

/** Dim grid, scanning line and drifting particles behind every tab. Decorative only. */
@Composable
fun HoloBackground(baseColor: Color, modifier: Modifier = Modifier) {
    val phase = rememberHudPhase()
    Canvas(modifier = modifier) {
        val t = phase.floatValue
        drawRect(Brush.verticalGradient(listOf(baseColor, Color(0xFF06142A), baseColor)))
        val step = 36.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            drawLine(JarvisElectricBlue.copy(alpha = 0.055f), Offset(x, 0f), Offset(x, size.height))
            x += step
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(JarvisElectricBlue.copy(alpha = 0.055f), Offset(0f, y), Offset(size.width, y))
            y += step
        }
        val scanY = (t * 0.09f % 1f) * size.height
        val band = 90.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, JarvisCyan.copy(alpha = 0.07f), Color.Transparent),
                startY = scanY - band,
                endY = scanY + band
            ),
            topLeft = Offset(0f, scanY - band),
            size = Size(size.width, band * 2)
        )
        for (i in 0 until 26) {
            val px = ((i * 0.381f) % 1f) * size.width
            val py = (((i * 0.617f) - t * (0.008f + (i % 5) * 0.003f)) % 1f + 1f) % 1f * size.height
            drawCircle(JarvisCyan.copy(alpha = 0.10f + (i % 4) * 0.05f), (1f + i % 3 * 0.5f).dp.toPx(), Offset(px, py))
        }
    }
}

private data class DeviceReadout(
    val time: String = "--:--",
    val date: String = "",
    val battery: Int? = null,
    val charging: Boolean = false,
    val storageUsed: Float? = null,
    val ramUsed: Float? = null,
    val network: String = "Unavailable"
)

private fun readDevice(context: Context): DeviceReadout {
    val now = Date()
    val battery = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val level = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
    val storage = runCatching {
        val fs = StatFs(Environment.getDataDirectory().path)
        1f - fs.availableBytes.toFloat() / fs.totalBytes.toFloat()
    }.getOrNull()
    val ram = runCatching {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        1f - info.availMem.toFloat() / info.totalMem.toFloat()
    }.getOrNull()
    val network = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            else -> "Connected"
        }
    }.getOrDefault("Unavailable")
    return DeviceReadout(
        time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now),
        date = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(now),
        battery = level,
        charging = android.os.Build.VERSION.SDK_INT >= 23 && battery?.isCharging == true,
        storageUsed = storage,
        ramUsed = ram,
        network = network
    )
}

/** Rotating wireframe globe (orthographic projection) inside a radar ring. No live map data. */
private fun DrawScope.drawGlobe(t: Float) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = size.minDimension * 0.38f
    drawCircle(Brush.radialGradient(listOf(JarvisElectricBlue.copy(alpha = 0.22f), Color.Transparent), c, r * 1.3f), r * 1.3f, c)
    drawCircle(JarvisCyan.copy(alpha = 0.7f), r, c, style = Stroke(1.2.dp.toPx()))
    for (i in 0 until 9) {
        val w = r * kotlin.math.abs(cos(t * 0.35f + i * PI.toFloat() / 9f))
        drawOval(JarvisCyan.copy(alpha = 0.28f), Offset(c.x - w, c.y - r), Size(w * 2, r * 2), style = Stroke(1.dp.toPx()))
    }
    for (lat in -60..60 step 30) {
        val a = lat * PI.toFloat() / 180f
        val w = r * cos(a)
        val cy = c.y + r * sin(a)
        drawOval(JarvisElectricBlue.copy(alpha = 0.3f), Offset(c.x - w, cy - w * 0.16f), Size(w * 2, w * 0.32f), style = Stroke(1.dp.toPx()))
    }
    val rr = r * 1.22f
    drawCircle(JarvisElectricBlue.copy(alpha = 0.25f), rr, c, style = Stroke(1.dp.toPx()))
    for (i in 0 until 14) {
        drawArc(
            color = JarvisCyan.copy(alpha = 0.30f * (1f - i / 14f)),
            startAngle = t * 80f - i * 4f,
            sweepAngle = 4f,
            useCenter = true,
            topLeft = Offset(c.x - rr, c.y - rr),
            size = Size(rr * 2, rr * 2)
        )
    }
}

/** Mission dashboard header: globe plus readings taken from this phone. */
@Composable
fun MissionHologram(backendOnline: Boolean?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var readout by remember { mutableStateOf(DeviceReadout()) }
    LaunchedEffect(Unit) {
        while (true) {
            readout = readDevice(context.applicationContext)
            delay(1_000)
        }
    }
    val phase = rememberHudPhase()
    Column(modifier = modifier.fillMaxWidth().holoPanel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(readout.time, style = MaterialTheme.typography.headlineSmall, color = JarvisCyan)
            Text(readout.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(190.dp)) { drawGlobe(phase.floatValue) }
        val backend = when (backendOnline) {
            true -> "Online"
            false -> "Unreachable"
            null -> "Not checked"
        }
        Text(
            "Network: ${readout.network}   •   AI backend: $backend",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Gauge("Battery" + if (readout.charging) " (charging)" else "", readout.battery?.let { it / 100f })
        Gauge("Storage used", readout.storageUsed)
        Gauge("RAM used", readout.ramUsed)
    }
}

@Composable
private fun Gauge(label: String, value: Float?) {
    Column {
        Text(
            "$label: " + (value?.let { "${(it * 100).toInt()}%" } ?: "Unavailable"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LinearProgressIndicator(progress = { value ?: 0f }, color = JarvisCyan, modifier = Modifier.fillMaxWidth())
    }
}
