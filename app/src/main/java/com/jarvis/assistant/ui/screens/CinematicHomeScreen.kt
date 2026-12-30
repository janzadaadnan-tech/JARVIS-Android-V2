package com.jarvis.assistant.ui.screens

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.model.JarvisTab
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.NeutralAiAvatar3D

private val HudCyan = Color(0xFF16DFFF)
private val HudBlue = Color(0xFF087DFF)
private val HudNavy = Color(0xFF020B1C)
private val HudGlass = Color(0xB8072340)

@Composable
fun CinematicHomeScreen(
    state: JarvisUiState,
    onNavigate: (JarvisTab) -> Unit,
    onOpenChat: () -> Unit,
    onMicClick: () -> Unit,
    onOpenPhone: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenNotifications: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pulse = rememberInfiniteTransition(label = "home_hud")
    val wavePhase by pulse.animateFloat(0f, 6.28f, infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "wave")
    val ringRotation by pulse.animateFloat(0f, 360f, infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "rings")
    val status = when {
        state.isListening -> "Listening..."
        state.isProcessing -> "Thinking..."
        state.isSpeaking || state.isSynthesizingVoice -> "Speaking..."
        else -> "Ready to help"
    }
    val reply = state.messages.lastOrNull { it.role == com.jarvis.assistant.data.model.ChatRole.ASSISTANT }?.content
        ?.takeIf { it.isNotBlank() } ?: "Hello! I am JARVIS. How can I help you today?"

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF061A36), HudNavy, Color(0xFF010611)))
        ).navigationBarsPadding().padding(horizontal = 9.dp, vertical = 7.dp).testTag("cinematic_home_root")
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(Color(0x1425CFFF), Offset(x, 0f), Offset(x, size.height), 0.6.dp.toPx()); x += step }
            var y = 0f
            while (y < size.height) { drawLine(Color(0x1425CFFF), Offset(0f, y), Offset(size.width, y), 0.6.dp.toPx()); y += step }
            drawCircle(Brush.radialGradient(listOf(Color(0x5520AFFF), Color.Transparent), Offset(size.width * .5f, size.height * .43f), size.width * .72f), size.width * .72f, Offset(size.width * .5f, size.height * .43f))
            for (i in 0..5) {
                val yy = size.height * (.20f + i * .115f)
                drawLine(Color(0x2023CFFF), Offset(0f, yy), Offset(size.width, yy), 1.dp.toPx())
            }
        }
        val containerMaxWidth = this.maxWidth
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Header(state = state, onSettings = { onNavigate(JarvisTab.SETTINGS) }, onApps = onOpenApps)
            NavigationTabs(selected = state.selectedTab, onNavigate = onNavigate)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                NeutralAiAvatar3D(
                    isListening = state.isListening,
                    isThinking = state.isProcessing,
                    isSpeaking = state.isSpeaking || state.isSynthesizingVoice,
                    audioLevel = state.audioLevel,
                    onClick = onMicClick,
                    modifier = Modifier.fillMaxSize().padding(horizontal = containerMaxWidth * .13f, vertical = 2.dp)
                )
                Column(
                    Modifier.align(Alignment.CenterStart).fillMaxHeight(.55f).width(containerMaxWidth * .25f),
                    verticalArrangement = Arrangement.Center
                ) {
                    HudPanel(Modifier.fillMaxWidth(), "JARVIS", "AI v2.0") {
                        Equalizer(wavePhase, Modifier.fillMaxWidth().height(26.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    HudPanel(Modifier.fillMaxWidth(), "LIVE STATUS", status) {
                        listOf("Listening", "Thinking", "Speaking").forEachIndexed { index, label ->
                            val active = when(index) { 0 -> state.isListening; 1 -> state.isProcessing; else -> state.isSpeaking || state.isSynthesizingVoice }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if(active) HudCyan else Color(0xFF38617A)))
                                Text(label, color = if(active) Color.White else Color(0xFF9CC5DC), fontSize = 8.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Column(
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight(.55f).width(containerMaxWidth * .25f),
                    verticalArrangement = Arrangement.Center
                ) {
                    HudPanel(Modifier.fillMaxWidth(), "SYSTEM STATUS", if(state.backendReachable) "ONLINE" else "OFFLINE") {
                        listOf("Voice Active" to (state.isListening || state.isSpeaking || state.isSynthesizingVoice), "AI Connected" to state.backendReachable, "Systems OK" to state.backendReachable).forEach { (label, ok) ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if(ok) Color(0xFF35F58A) else Color(0xFFFFA34B)))
                                Text(label, color = Color(0xFFD8F3FF), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    EarthGlobe(ringRotation, Modifier.fillMaxWidth().height(76.dp))
                }
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xC9093155), Color(0xD8041A35))))
                    .border(1.dp, HudCyan.copy(alpha = .8f), RoundedCornerShape(15.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(reply, color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Waveform(wavePhase, Modifier.fillMaxWidth().height(32.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundAction("TYPE", Icons.Filled.Keyboard, onOpenChat, 66.dp)
                Box(
                    Modifier.size(112.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF0B8DFF), Color(0xFF031C46), Color(0xFF010A1B))))
                        .border(3.dp, HudCyan, CircleShape).clickable(onClick = onMicClick),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(HudCyan.copy(alpha = .35f), size.minDimension * .48f, style = Stroke(2.dp.toPx()))
                        drawCircle(Color.White.copy(alpha = .7f), size.minDimension * .39f, style = Stroke(1.dp.toPx()))
                    }
                    Icon(Icons.Filled.Mic, null, tint = Color.White, modifier = Modifier.size(48.dp))
                }
                RoundAction("SPEAK", Icons.Filled.Waves, onMicClick, 66.dp)
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                    .background(Color(0xD8072544)).border(1.dp, HudCyan.copy(alpha = .55f), RoundedCornerShape(13.dp)).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                DockItem("WhatsApp", "●", onOpenWhatsApp)
                DockItem("Phone", "☎", onOpenPhone)
                DockItem("Apps", "▦", onOpenApps)
                DockItem("Notifications", "♟", onOpenNotifications)
            }
        }
    }
}

@Composable
private fun Header(state: JarvisUiState, onSettings: () -> Unit, onApps: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xB8082C4E)).border(1.dp, HudCyan.copy(alpha = .65f), RoundedCornerShape(16.dp)).padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(35.dp).clip(CircleShape).border(2.dp, HudCyan, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Home, null, tint = HudCyan, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text("JARVIS", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("AI ASSISTANT V2.0", color = Color(0xFF7FEAFF), fontSize = 9.sp, letterSpacing = 1.2.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(if(state.backendReachable) "● Online" else "● Offline", color = if(state.backendReachable) Color(0xFF52F58D) else Color(0xFFFFA34B), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("CINEMATIC AI CORE", color = Color(0xFFD7ECFA), fontSize = 9.sp)
        }
        Icon(Icons.Filled.Settings, "Settings", tint = HudCyan, modifier = Modifier.padding(start = 10.dp).size(25.dp).clickable(onClick = onSettings))
        Icon(Icons.Filled.Apps, "Apps", tint = HudCyan, modifier = Modifier.padding(start = 10.dp).size(25.dp).clickable(onClick = onApps))
    }
}

@Composable
private fun NavigationTabs(selected: JarvisTab, onNavigate: (JarvisTab) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xB707203C)).border(1.dp, HudBlue.copy(alpha = .7f), RoundedCornerShape(13.dp)), horizontalArrangement = Arrangement.SpaceEvenly) {
        val tabs = listOf(
            Triple("Home", Icons.Filled.Home, JarvisTab.CHAT),
            Triple("Memory", Icons.Filled.Psychology, JarvisTab.MEMORY),
            Triple("Tasks", Icons.Filled.Schedule, JarvisTab.TASKS),
            Triple("Controls", Icons.Filled.Dashboard, JarvisTab.CONTROLS),
            Triple("Settings", Icons.Filled.Settings, JarvisTab.SETTINGS)
        )
        tabs.forEach { (label, icon, tab) ->
            Column(
                Modifier.weight(1f).clickable { onNavigate(tab) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, null, tint = if(selected == tab) Color.White else Color(0xFF8FC7E8), modifier = Modifier.size(18.dp))
                Text(label, color = if(selected == tab) HudCyan else Color(0xFFD4E8F8), fontSize = 9.sp, fontWeight = if(selected == tab) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun HudPanel(modifier: Modifier, title: String, subtitle: String, content: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(topStart = 12.dp, bottomEnd = 12.dp)).background(HudGlass).border(1.dp, HudCyan.copy(alpha = .65f), RoundedCornerShape(topStart = 12.dp, bottomEnd = 12.dp)).padding(7.dp)) {
        Text(title, color = HudCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(subtitle, color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
private fun Equalizer(phase: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val count = 13
        val gap = size.width / (count * 1.7f)
        repeat(count) { i ->
            val h = size.height * (.18f + .72f * (0.5f + 0.5f * kotlin.math.sin(phase + i * .7f)))
            val x = i * gap * 1.7f + gap * .5f
            drawLine(HudCyan, Offset(x, (size.height-h)/2), Offset(x, (size.height+h)/2), gap*.48f, StrokeCap.Round)
        }
    }
}

@Composable
private fun EarthGlobe(rotation: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension * .40f
        val c = Offset(size.width/2, size.height/2)
        drawCircle(Color(0x2230CFFF), r*1.3f, c)
        drawCircle(HudCyan.copy(alpha=.9f), r, c, style=Stroke(1.3.dp.toPx()))
        drawOval(HudCyan.copy(alpha=.65f), Offset(c.x-r*.42f,c.y-r), Size(r*.84f,r*2), style=Stroke(1.dp.toPx()))
        drawOval(HudCyan.copy(alpha=.55f), Offset(c.x-r*.78f,c.y-r*.48f), Size(r*1.56f,r*.96f), style=Stroke(1.dp.toPx()))
        drawOval(Color(0xFF3BB9FF).copy(alpha=.4f), Offset(c.x-r*.94f,c.y-r*.22f), Size(r*1.88f,r*.44f), style=Stroke(1.dp.toPx()))
        val angle = Math.toRadians(rotation.toDouble())
        drawLine(HudCyan, Offset(c.x, c.y), Offset(c.x + kotlin.math.cos(angle).toFloat()*r, c.y + kotlin.math.sin(angle).toFloat()*r), 1.dp.toPx())
    }
}

@Composable
private fun Waveform(phase: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val bars = 49
        val step = size.width / bars
        repeat(bars) { i ->
            val envelope = 1f - kotlin.math.abs(i - bars/2f)/(bars/2f)
            val h = size.height * (.10f + envelope * (.25f + .65f * (0.5f + 0.5f*kotlin.math.sin(phase*1.4f+i*.55f))))
            val x = i*step + step/2
            drawLine(HudCyan.copy(alpha=.9f), Offset(x,(size.height-h)/2), Offset(x,(size.height+h)/2), step*.42f, StrokeCap.Round)
        }
    }
}

@Composable
private fun RoundAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, size: androidx.compose.ui.unit.Dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(size).clickable(onClick=onClick)) {
        Box(Modifier.size(size).clip(CircleShape).background(Color(0xB8093155)).border(2.dp,HudCyan,CircleShape),contentAlignment=Alignment.Center) {
            Icon(icon,null,tint=Color(0xFF9BEFFF),modifier=Modifier.size(29.dp))
        }
        Text(label,color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Medium)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DockItem(label: String, glyph: String, onClick: () -> Unit) {
    Column(Modifier.weight(1f).clickable(onClick=onClick),horizontalAlignment=Alignment.CenterHorizontally) {
        Text(glyph,color=if(label=="WhatsApp") Color(0xFF45E68C) else Color.White,fontSize=23.sp,fontWeight=FontWeight.Bold)
        Text(label,color=Color.White,fontSize=9.sp,maxLines=1)
    }
}
