package com.jarvis.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JetBrainsMonoFamily
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import com.jarvis.assistant.ui.theme.OrbitronFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private data class GraphHub(
    val category: MemoryCategory,
    val count: Int,
    val color: Color,
    val normX: Float,
    val normY: Float
)

/**
 * Interactive constellation node-graph displaying REAL saved memories grouped around
 * the central Memory Core node and category hubs. Tapping a hub filters the memory list.
 */
@Composable
fun MemoryNodeGraph(
    memories: List<MemoryItem>,
    selectedCategory: MemoryCategory?,
    onSelectCategory: (MemoryCategory?) -> Unit,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    val textMeasurer = rememberTextMeasurer()
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed, hud.animatedEffects) {
        if (!isResumed || !hud.animatedEffects) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    phase += ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f) * 0.35f
                }
                last = now
            }
        }
    }

    val counts = remember(memories) {
        MemoryCategory.entries.associateWith { cat -> memories.count { it.category == cat } }
    }

    val hubs = remember(counts, hud.primary, hud.goldAccent) {
        val angles = listOf(-140.0, -40.0, 40.0, 140.0)
        val colors = listOf(hud.primary, JarvisEmerald, JarvisAmber, JarvisRose)
        MemoryCategory.entries.mapIndexed { idx, cat ->
            val rad = Math.toRadians(angles[idx])
            GraphHub(
                category = cat,
                count = counts[cat] ?: 0,
                color = colors[idx % colors.size],
                normX = 0.5f + (cos(rad) * 0.30f).toFloat(),
                normY = 0.5f + (sin(rad) * 0.28f).toFloat()
            )
        }
    }

    val leafMemories = remember(memories) {
        MemoryCategory.entries.associateWith { cat ->
            memories.filter { it.category == cat }.take(6)
        }
    }

    HoloCard(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .testTag("memory_node_graph"),
        cornerLength = 12.dp,
        contentPadding = 6.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(hubs, selectedCategory) {
                        detectTapGestures { tap ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            if (hypot(tap.x - cx, tap.y - cy) <= 40.dp.toPx()) {
                                onSelectCategory(null)
                                return@detectTapGestures
                            }
                            val hitHub = hubs.minByOrNull { hub ->
                                hypot(tap.x - hub.normX * size.width, tap.y - hub.normY * size.height)
                            }
                            if (hitHub != null) {
                                val dist = hypot(tap.x - hitHub.normX * size.width, tap.y - hitHub.normY * size.height)
                                if (dist <= 44.dp.toPx()) {
                                    onSelectCategory(if (selectedCategory == hitHub.category) null else hitHub.category)
                                }
                            }
                        }
                    }
            ) {
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val maxR = size.minDimension * 0.44f

                // Subtle orbital radar rings
                drawCircle(hud.primary.copy(alpha = 0.14f), radius = maxR, center = center, style = Stroke(1.dp.toPx()))
                drawCircle(hud.primary.copy(alpha = 0.10f), radius = maxR * 0.62f, center = center, style = Stroke(0.8.dp.toPx()))

                // Links + leaf nodes for real saved memories
                hubs.forEachIndexed { hIdx, hub ->
                    val driftX = if (hud.animatedEffects) sin(phase * 1.8f + hIdx) * 3.dp.toPx() else 0f
                    val driftY = if (hud.animatedEffects) cos(phase * 1.4f + hIdx) * 2.dp.toPx() else 0f
                    val hubPt = Offset(hub.normX * size.width + driftX, hub.normY * size.height + driftY)
                    val isSelected = selectedCategory == null || selectedCategory == hub.category
                    val alpha = if (isSelected) 0.85f else 0.22f

                    // Central link beam
                    drawLine(
                        color = hub.color.copy(alpha = alpha * 0.55f),
                        start = center,
                        end = hubPt,
                        strokeWidth = if (selectedCategory == hub.category) 2.2.dp.toPx() else 1.2.dp.toPx()
                    )

                    // Real leaf memory dots orbiting each hub
                    val items = leafMemories[hub.category].orEmpty()
                    items.forEachIndexed { lIdx, _ ->
                        val spread = (lIdx - (items.size - 1) / 2f) * 0.58f
                        val baseAngle = kotlin.math.atan2(hubPt.y - center.y, hubPt.x - center.x)
                        val leafAngle = baseAngle + spread + (if (hud.animatedEffects) sin(phase + lIdx) * 0.06f else 0f)
                        val leafDist = 30.dp.toPx() + (lIdx % 2) * 12.dp.toPx()
                        val lx = (hubPt.x + cos(leafAngle) * leafDist).coerceIn(14.dp.toPx(), size.width - 14.dp.toPx())
                        val ly = (hubPt.y + sin(leafAngle) * leafDist).coerceIn(14.dp.toPx(), size.height - 14.dp.toPx())
                        val leafPt = Offset(lx, ly)
                        drawLine(
                            color = hub.color.copy(alpha = alpha * 0.42f),
                            start = hubPt,
                            end = leafPt,
                            strokeWidth = 0.9.dp.toPx()
                        )
                        drawCircle(
                            color = hub.color.copy(alpha = alpha),
                            radius = 3.2.dp.toPx(),
                            center = leafPt
                        )
                    }

                    // Hub glow + ring
                    val hubR = (13f + hub.count.coerceAtMost(8) * 1.1f).dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(hub.color.copy(alpha = alpha * 0.42f), Color.Transparent),
                            center = hubPt,
                            radius = hubR * 1.6f
                        ),
                        radius = hubR * 1.6f,
                        center = hubPt
                    )
                    drawCircle(
                        color = Color(0xCC06101E),
                        radius = hubR,
                        center = hubPt
                    )
                    drawCircle(
                        color = hub.color.copy(alpha = alpha),
                        radius = hubR,
                        center = hubPt,
                        style = Stroke(width = if (selectedCategory == hub.category) 2.4.dp.toPx() else 1.4.dp.toPx())
                    )

                    val hubText = textMeasurer.measure(
                        text = "${hub.count}",
                        style = TextStyle(
                            fontFamily = OrbitronFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = alpha)
                        )
                    )
                    drawText(
                        hubText,
                        topLeft = Offset(hubPt.x - hubText.size.width / 2f, hubPt.y - hubText.size.height / 2f)
                    )

                    val catText = textMeasurer.measure(
                        text = hub.category.label.uppercase(),
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Medium,
                            color = hub.color.copy(alpha = alpha)
                        )
                    )
                    drawText(
                        catText,
                        topLeft = Offset(
                            (hubPt.x - catText.size.width / 2f).coerceIn(4f, size.width - catText.size.width - 4f),
                            hubPt.y + hubR + 3.dp.toPx()
                        )
                    )
                }

                // Central Memory Core node
                val coreR = 24.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(hud.primary.copy(alpha = 0.55f), Color.Transparent),
                        center = center,
                        radius = coreR * 1.75f
                    ),
                    radius = coreR * 1.75f,
                    center = center
                )
                drawCircle(Color(0xDD041020), radius = coreR, center = center)
                drawCircle(hud.primary, radius = coreR, center = center, style = Stroke(width = 2.dp.toPx()))
                val coreText = textMeasurer.measure(
                    text = "${memories.size}",
                    style = TextStyle(
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                )
                drawText(
                    coreText,
                    topLeft = Offset(center.x - coreText.size.width / 2f, center.y - coreText.size.height / 2f)
                )
            }

            Text(
                text = if (memories.isEmpty()) "0 NODES • TAP + TO ADD" else "TAP A NODE TO FILTER • CENTER = ALL",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            // Keep unused PI import warning away cleanly via ring spacing
            @Suppress("UNUSED_EXPRESSION")
            PI
        }
    }
}
