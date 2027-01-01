package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.control.ActionLog
import com.jarvis.assistant.control.PhysicalTouchCounter
import com.jarvis.assistant.control.ScreenPrivacy
import com.jarvis.assistant.voice.ContinuousListeningService
import kotlinx.coroutines.delay

/**
 * Hands-free control panel. Every number is counted from an action that actually ran:
 *  - Physical touches come from `getevent -lt` through Shizuku. Without Shizuku the panel shows N/A,
 *    never a fake 0.
 *  - Success rate shows "--" until the first step has run.
 */
@Composable
fun HandsFreePanel(modifier: Modifier = Modifier) {
    val entries by ActionLog.entries.collectAsState()
    val steps by ActionLog.steps.collectAsState()
    val successes by ActionLog.successes.collectAsState()
    val voiceCommands by ActionLog.voiceCommands.collectAsState()
    val autoTaps by ActionLog.autoTaps.collectAsState()
    val sequence by ActionLog.sequence.collectAsState()
    val listening by ContinuousListeningService.isRunning.collectAsState()
    val sharing by ScreenPrivacy.sharing.collectAsState()
    val touches by PhysicalTouchCounter.touches.collectAsState()
    val touchStatus by PhysicalTouchCounter.status.collectAsState()

    DisposableEffect(Unit) {
        PhysicalTouchCounter.start()
        onDispose { PhysicalTouchCounter.stop() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            ScreenPrivacy.refresh()
            delay(3_000L)
        }
    }

    val rate = if (steps == 0) "--" else "${successes * 100 / steps}%"
    val status = if (steps == 0) "Ready" else "$successes/$steps ok"
    val stepLabel = if (sequence.second == 0) "Step --/--" else "Step ${sequence.first}/${sequence.second}"

    Column(
        modifier
            .fillMaxWidth()
            .background(Color(0x66061226), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stepLabel, color = Color(0xFF00E5FF), fontSize = 14.sp)
            Text(if (listening) "VOICE ON" else "VOICE OFF", color = if (listening) Color(0xFF39FF14) else Color(0xFFFF6B6B), fontSize = 12.sp)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val touchLabel = if (touchStatus == "Running") "Physical touches $touches (getevent)" else "Physical touches: $touchStatus"
            Text(touchLabel, color = Color(0xFF9CC9D6), fontSize = 11.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Auto taps $autoTaps", color = Color(0xFFB0F4FF), fontSize = 12.sp)
            Text("Voice commands $voiceCommands", color = Color(0xFFB0F4FF), fontSize = 12.sp)
            Text("Success $rate", color = Color(0xFFB0F4FF), fontSize = 12.sp)
            Text(status, color = Color(0xFF6B8A96), fontSize = 11.sp)
        }

        if (sharing) {
            Text(
                "Privacy warning: screen share ya recording active hai. Typing aur comment actions band hain jab tak sharing ruki na ho.",
                color = Color(0xFFFF6B6B),
                fontSize = 12.sp
            )
        }

        Text(
            "Bolein: \"Instagram kholo\" · \"scroll karo\" · \"stop karo\" · \"photo khincho\" · \"profile kholo\" · \"comment karo <text>\" · \"CarryMinati ki first video open karo\"",
            color = Color(0xFF9CC9D6),
            fontSize = 12.sp
        )

        if (entries.isEmpty()) {
            Text("Abhi tak koi action nahi hua.", color = Color(0xFF6B8A96), fontSize = 12.sp)
        } else {
            LazyColumn(Modifier.fillMaxWidth().height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(entries) { entry ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0x33000000), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(
                            "${entry.time}  ·  ${entry.source}",
                            color = if (entry.ok) Color(0xFF6B8A96) else Color(0xFFFF6B6B),
                            fontSize = 10.sp
                        )
                        Text(entry.text, color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
