package com.jarvis.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.ui.theme.JetBrainsMonoFamily
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import com.jarvis.assistant.ui.theme.OrbitronFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared deep-space holographic backdrop with subtle radial plasma glow,
 * fine calibration grid, and optional lifecycle-aware scanline sweep.
 */
@Composable
fun HoloBackdrop(
    modifier: Modifier = Modifier,
    showScanLine: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val hud = LocalJarvisHudStyle.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var scanProgress by remember { mutableFloatStateOf(0.25f) }
    LaunchedEffect(isResumed, hud.animatedEffects, showScanLine) {
        if (!isResumed || !hud.animatedEffects || !showScanLine) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    scanProgress = (scanProgress + dt * 0.14f) % 1f
                }
                lastNanos = now
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(hud.deepBackground)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft overhead & core radial vignette matching the cinematic HUD tone
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        hud.primary.copy(alpha = 0.12f),
                        hud.secondary.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.22f),
                    radius = size.maxDimension * 0.72f
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        hud.secondary.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.92f),
                    radius = size.maxDimension * 0.45f
                )
            )

            // Fine subtle holographic grid
            val step = 36.dp.toPx()
            val gridColor = hud.primary.copy(alpha = if (hud.lowPowerMode) 0.03f else 0.045f)
            var x = step
            while (x < w) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.6.dp.toPx())
                x += step
            }
            var y = step
            while (y < h) {
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 0.6.dp.toPx())
                y += step
            }

            // Subtle sweeping scanline when animations are active
            if (showScanLine && hud.animatedEffects) {
                val scanY = scanProgress * h
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            hud.primary.copy(alpha = 0.08f),
                            hud.glow.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        startY = (scanY - 40.dp.toPx()).coerceAtLeast(0f),
                        endY = (scanY + 8.dp.toPx()).coerceAtMost(h)
                    ),
                    topLeft = Offset(0f, (scanY - 40.dp.toPx()).coerceAtLeast(0f)),
                    size = Size(w, 48.dp.toPx())
                )
            }
        }
        content()
    }
}

/**
 * Translucent glassmorphic HUD card with luminous corner bracket accents.
 */
@Composable
fun HoloCard(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    cornerLength: Dp = 14.dp,
    cornerRadius: Dp = 16.dp,
    showCornerBrackets: Boolean = true,
    contentPadding: Dp = 14.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val hud = LocalJarvisHudStyle.current
    val accent = accentColor ?: hud.primary
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        hud.glassElevated.copy(alpha = 0.72f),
                        hud.glassSurface.copy(alpha = 0.84f)
                    )
                )
            )
            .border(1.dp, accent.copy(alpha = 0.28f), shape)
    ) {
        if (showCornerBrackets) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val len = cornerLength.toPx().coerceAtMost(size.minDimension * 0.35f)
                val sw = 1.8.dp.toPx()
                val pad = 1.dp.toPx()
                val c = accent.copy(alpha = 0.88f)
                val w = size.width
                val h = size.height

                // Top-left
                drawLine(c, Offset(pad, len), Offset(pad, pad), sw, StrokeCap.Round)
                drawLine(c, Offset(pad, pad), Offset(len, pad), sw, StrokeCap.Round)
                // Top-right
                drawLine(c, Offset(w - len, pad), Offset(w - pad, pad), sw, StrokeCap.Round)
                drawLine(c, Offset(w - pad, pad), Offset(w - pad, len), sw, StrokeCap.Round)
                // Bottom-left
                drawLine(c, Offset(pad, h - len), Offset(pad, h - pad), sw, StrokeCap.Round)
                drawLine(c, Offset(pad, h - pad), Offset(len, h - pad), sw, StrokeCap.Round)
                // Bottom-right
                drawLine(c, Offset(w - len, h - pad), Offset(w - pad, h - pad), sw, StrokeCap.Round)
                drawLine(c, Offset(w - pad, h - len), Offset(w - pad, h - pad), sw, StrokeCap.Round)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * Live digital HUD clock string updating once every second.
 */
@Composable
fun rememberLiveClockText(pattern: String = "HH:mm:ss"): String {
    var clockText by remember {
        mutableStateOf(SimpleDateFormat(pattern, Locale.getDefault()).format(Date()))
    }
    LaunchedEffect(pattern) {
        val formatter = SimpleDateFormat(pattern, Locale.getDefault())
        while (true) {
            clockText = formatter.format(Date())
            delay(1000L)
        }
    }
    return clockText
}

/**
 * Sci-fi Orbitron header bar with live clock, subtitle, scanline rule, and trailing action slot.
 */
@Composable
fun HoloHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showClock: Boolean = true,
    accentColor: Color? = null,
    trailing: @Composable () -> Unit = {}
) {
    val hud = LocalJarvisHudStyle.current
    val accent = accentColor ?: hud.primary
    val clock = if (showClock) rememberLiveClockText("HH:mm:ss") else ""

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title.uppercase(Locale.US),
                    fontFamily = OrbitronFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    letterSpacing = 1.4.sp,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (showClock && clock.isNotEmpty()) {
                        Text(
                            text = "• $clock",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = accent.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }
            }
            trailing()
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.72f),
                            accent.copy(alpha = 0.18f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/**
 * Glowing indicator pill used across dashboards and settings.
 */
@Composable
fun HoloStatusBadge(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = label.uppercase(Locale.US),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.8.sp,
            color = accentColor,
            maxLines = 1
        )
    }
}

/**
 * Circular holographic telemetry gauge matching the reference Phone Control & Diagnostics screens.
 */
@Composable
fun HoloCircularRingGauge(
    label: String,
    valueText: String,
    progress: Float,
    accentColor: Color? = null,
    secondaryColor: Color? = null,
    size: Dp = 84.dp,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    val primary = accentColor ?: hud.primary
    val secondary = secondaryColor ?: hud.goldAccent
    val clamped = progress.coerceIn(0f, 1f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 5.dp.toPx()
                val inset = strokeW * 1.4f
                val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
                val topLeft = Offset(inset, inset)

                // Subtle outer segmented ring
                drawCircle(
                    color = primary.copy(alpha = 0.18f),
                    radius = this.size.minDimension * 0.48f,
                    style = Stroke(width = 1.dp.toPx())
                )
                // Background track
                drawArc(
                    color = primary.copy(alpha = 0.14f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                // Active arc
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(primary, secondary, primary)
                    ),
                    startAngle = -90f,
                    sweepAngle = clamped * 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                // Inner accent hairline
                drawCircle(
                    color = secondary.copy(alpha = 0.3f),
                    radius = this.size.minDimension * 0.34f,
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
            Text(
                text = valueText,
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label.uppercase(Locale.US),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
