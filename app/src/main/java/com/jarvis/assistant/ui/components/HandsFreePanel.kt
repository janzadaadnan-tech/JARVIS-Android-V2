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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import com.jarvis.assistant.control.ActionLog
import com.jarvis.assistant.notifications.JarvisNotificationListener
import com.jarvis.assistant.voice.ContinuousListeningService
import kotlinx.coroutines.delay

/**
 * Hands-free control panel: step counter, auto-tap count, voice state, a live log of every
 * action JARVIS performed, the screen-share privacy warning, and example commands.
 * All numbers are real counters. No touches are counted here, because Android does not
 * expose physical touches to apps.
 */
@Composable
fun HandsFreePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val entries by ActionLog.entries.collectAsState()
    val steps by ActionLog.steps.collectAsState()
    val autoTaps by ActionLog.autoTaps.collectAsState()
    val listening by ContinuousListeningService.isRunning.collectAsState()
    var privacyWarning by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            privacyWarning = JarvisNotificationListener.screenShareActive()
            delay(3_000L)
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(Color(0x66061226), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("STEP %02d".format(steps), color = Color(0xFF00E5FF), fontSize = 16.sp)
            Text("AUTO TAPS $autoTaps", color = Color(0xFFB0F4FF), fontSize = 13.sp)
            Text(if (listening) "VOICE ON" else "VOICE OFF", color = if (listening) Color(0xFF39FF14) else Color(0xFFFF6B6B), fontSize = 13.sp)
        }

        if (privacyWarning) {
            Text(
                "Privacy warning: screen share ya recording active hai. Bank aur private chats par dhyan rakhein.",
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
