package com.jarvis.assistant.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.v3.V3ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The assistant's photo: AI-generated through the app's own Worker, or chosen from the gallery. */
object AvatarPortraitStore {
    private const val FILE_NAME = "assistant_portrait.img"
    private const val PROMPT = "Photorealistic portrait of a fictional adult woman around thirty, friendly " +
        "confident AI assistant, looking straight into the camera, elegant high-collar dark suit, " +
        "soft blue holographic control room behind her, cinematic lighting, head and shoulders, centered"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _image = MutableStateFlow<ImageBitmap?>(null)
    val image: StateFlow<ImageBitmap?> = _image
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    private var autoTried = false
    private var busy = false

    /** Loads the saved photo, or creates one the first time. */
    fun prepare(context: Context, workerUrl: String) {
        if (_image.value != null || autoTried) return
        autoTried = true
        val file = File(context.filesDir, FILE_NAME)
        scope.launch {
            val saved = withContext(Dispatchers.IO) { if (file.exists()) decode(file.readBytes()) else null }
            if (saved != null) _image.value = saved else generate(context, workerUrl)
        }
    }

    fun generate(context: Context, workerUrl: String) {
        if (busy) return
        busy = true
        _status.value = "Avatar ban raha hai…"
        scope.launch {
            val result = V3ApiClient().generateImage(workerUrl, PROMPT, "Photorealistic", "3:4")
            val bytes = result.imageBytes
            if (bytes != null && save(context, bytes)) {
                _status.value = null
            } else {
                _status.value = "Avatar nahi ban saka: ${result.error ?: "tasveer kharab thi"}"
            }
            busy = false
        }
    }

    fun useGalleryImage(context: Context, uri: Uri) {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            _status.value = if (bytes != null && save(context, bytes)) null else "Ye tasveer nahi khul saki."
        }
    }

    private suspend fun save(context: Context, bytes: ByteArray): Boolean {
        val bitmap = withContext(Dispatchers.IO) {
            decode(bytes)?.also { File(context.filesDir, FILE_NAME).writeBytes(bytes) }
        } ?: return false
        _image.value = bitmap
        return true
    }

    private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?.asImageBitmap()
    }.getOrNull()
}

/**
 * Large front-facing assistant. The photo breathes, glows and pulses with the voice; a still
 * photo cannot move its lips. Falls back to the drawn hologram until a photo exists.
 */
@Composable
fun AvatarPortrait(
    workerUrl: String,
    status: AssistantStatus,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val image by AvatarPortraitStore.image.collectAsState()
    val note by AvatarPortraitStore.status.collectAsState()
    LaunchedEffect(Unit) { AvatarPortraitStore.prepare(context, workerUrl) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) AvatarPortraitStore.useGalleryImage(context, uri)
    }
    val motion = rememberInfiniteTransition(label = "portrait")
    val wave by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (isSpeaking) 420 else 2600, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "portrait_wave"
    )
    val glow = when {
        isSpeaking -> 0.45f + 0.55f * wave
        isListening -> 0.4f + 0.6f * audioLevel.coerceIn(0f, 1f)
        isThinking -> 0.3f + 0.5f * wave
        else -> 0.35f
    }
    val shape = RoundedCornerShape(26.dp)

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .border((1.5f + 2f * glow).dp, JarvisCyan.copy(alpha = glow), shape)
                .clickable(onClick = onClick)
                .testTag("female_avatar_main_visualizer")
        ) {
            val photo = image
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = "JARVIS assistant. Tap to speak",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val scale = 1.01f + 0.012f * wave
                        scaleX = scale
                        scaleY = scale
                    }
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, JarvisCyan.copy(alpha = 0.30f * glow)),
                            startY = size.height * 0.65f,
                            endY = size.height
                        )
                    )
                    if (isThinking || isListening) {
                        val y = size.height * wave
                        drawLine(JarvisCyan.copy(alpha = 0.55f), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                    }
                }
            } else {
                FemaleAvatarVisualizer(
                    status = status,
                    isListening = isListening,
                    isThinking = isThinking,
                    isSpeaking = isSpeaking,
                    audioLevel = audioLevel,
                    avatarSize = 220.dp,
                    onClick = onClick
                )
            }
        }
        note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { AvatarPortraitStore.generate(context, workerUrl) }) { Text("Nayi shakal") }
            TextButton(onClick = { picker.launch("image/*") }) { Text("Gallery se") }
        }
    }
}
