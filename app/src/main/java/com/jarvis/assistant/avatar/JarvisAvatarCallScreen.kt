package com.jarvis.assistant.avatar
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
enum class AvatarCallState { IDLE, LISTENING, THINKING, SPEAKING }
/** Lightweight in-app call surface; no overlay permission or background microphone is requested. */
@Composable
fun JarvisAvatarCallScreen(state: AvatarCallState, transcript: String, persona: String, muted: Boolean, onToggleMute: () -> Unit, onMinimize: () -> Unit, onEndCall: () -> Unit, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "jarvis_call_avatar")
    val rotation by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing)), label = "ring")
    val pulse by transition.animateFloat(.94f, 1.06f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val cyan = Color(0xFF00DFFF)
    Column(modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        Text("J.A.R.V.I.S  •  CALL MODE", color = cyan, style = MaterialTheme.typography.titleLarge)
        Text(persona, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * .39f * pulse
                drawCircle(cyan.copy(alpha = .18f), radius * 1.28f, c)
                drawCircle(cyan.copy(alpha = .75f), radius, c, style = Stroke(2.2.dp.toPx()))
                drawArc(cyan, rotation, 92f, false, Offset(c.x-radius*1.12f,c.y-radius*1.12f), Size(radius*2.24f,radius*2.24f), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                drawArc(Color(0xFF5577FF), -rotation * .7f, 68f, false, Offset(c.x-radius*.86f,c.y-radius*.86f), Size(radius*1.72f,radius*1.72f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                val face = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x, c.y-radius*.62f)
                    cubicTo(c.x-radius*.58f,c.y-radius*.55f,c.x-radius*.52f,c.y+radius*.36f,c.x,c.y+radius*.62f)
                    cubicTo(c.x+radius*.52f,c.y+radius*.36f,c.x+radius*.58f,c.y-radius*.55f,c.x,c.y-radius*.62f)
                }
                drawPath(face, cyan.copy(alpha = .82f), style = Stroke(2.5.dp.toPx()))
                drawLine(cyan, Offset(c.x-radius*.32f,c.y-radius*.05f), Offset(c.x-radius*.08f,c.y-radius*.05f), 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(cyan, Offset(c.x+radius*.08f,c.y-radius*.05f), Offset(c.x+radius*.32f,c.y-radius*.05f), 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(cyan.copy(alpha=.7f), Offset(c.x-radius*.2f,c.y+radius*.28f), Offset(c.x+radius*.2f,c.y+radius*.28f), 2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Text(state.name, color = cyan, style = MaterialTheme.typography.titleMedium)
        Text(transcript.ifBlank { "JARVIS is ready." }, color = MaterialTheme.colorScheme.onSurface, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onToggleMute) { Text(if (muted) "Unmute" else "Mute") }
            OutlinedButton(onClick = onMinimize) { Text("Minimize") }
            Button(onClick = onEndCall) { Text("End call") }
        }
    }
}
