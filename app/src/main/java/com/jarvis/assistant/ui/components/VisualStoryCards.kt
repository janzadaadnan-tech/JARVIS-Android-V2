package com.jarvis.assistant.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.visual.AssetStatus
import com.jarvis.assistant.visual.NarrationState
import com.jarvis.assistant.visual.StoryPhase
import com.jarvis.assistant.visual.StoryScene
import com.jarvis.assistant.visual.VisualAction
import com.jarvis.assistant.visual.VisualStory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Inline visual-story section for the chat: progress, the current scene card, and its controls. */
@Composable
fun VisualStorySection(story: VisualStory, onAction: (VisualAction) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Visual story: ${story.topic}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = phaseText(story),
            style = MaterialTheme.typography.bodySmall
        )

        val scene = story.currentScene
        if (scene == null) {
            if (story.phase == StoryPhase.WRITING || story.phase == StoryPhase.IMAGES) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp))
                    Text(text = "Writing the scene script…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            return@Column
        }

        Text(
            text = "Scene ${story.currentIndex + 1} of ${story.scenes.size} · ${scene.kind.label}",
            style = MaterialTheme.typography.labelMedium
        )
        SceneImage(scene)
        Text(text = scene.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(text = scene.explanation, style = MaterialTheme.typography.bodyMedium)
        if (scene.imageStatus == AssetStatus.FAILED) {
            Text(
                text = "Image failed: ${scene.imageError.orEmpty()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            OutlinedButton(onClick = { onAction(VisualAction.RetryImage(scene.id)) }) {
                Text("Retry image")
            }
        }
        Text(text = narrationText(story), style = MaterialTheme.typography.bodySmall)
        story.voiceNote?.let { note ->
            Text(text = note, style = MaterialTheme.typography.bodySmall)
        }
        story.currentScene?.let { scene ->
            if (!com.jarvis.assistant.visual.NarrationSupport.isRomanUrdu(scene.narrative)) {
                Text(
                    text = com.jarvis.assistant.visual.NarrationSupport.NOT_ROMAN_URDU_NOTE,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        story.narrationError?.let { message ->
            Text(text = message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(onClick = { onAction(VisualAction.PreviousScene) }) { Text("Previous") }
            OutlinedButton(onClick = { onAction(VisualAction.NextScene) }) { Text("Next") }
            when (story.narration) {
                NarrationState.PLAYING -> OutlinedButton(onClick = { onAction(VisualAction.PauseNarration) }) { Text("Pause") }
                NarrationState.PAUSED -> Button(onClick = { onAction(VisualAction.ResumeNarration) }) { Text("Resume") }
                else -> Button(onClick = { onAction(VisualAction.PlayScene) }) { Text("Play scene") }
            }
            OutlinedButton(onClick = { onAction(VisualAction.ReplayScene) }) { Text("Replay") }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(onClick = { onAction(VisualAction.RestartStory) }) { Text("Restart") }
            OutlinedButton(onClick = { onAction(VisualAction.StopStory) }) { Text("Stop story") }
        }
    }
}

@Composable
private fun SceneImage(scene: StoryScene) {
    val bytes = scene.imageBytes
    val bitmap: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, key1 = bytes) {
        value = if (bytes == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        when {
            loaded != null -> Image(
                bitmap = loaded,
                contentDescription = scene.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth()
            )
            scene.imageStatus == AssetStatus.LOADING || scene.imageStatus == AssetStatus.IDLE -> {
                CircularProgressIndicator()
            }
            else -> Text(text = "No image yet", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun phaseText(story: VisualStory): String {
    val ready = story.scenes.count { it.imageStatus == AssetStatus.READY }
    return when (story.phase) {
        StoryPhase.WRITING -> "Writing the story…"
        StoryPhase.IMAGES -> "Creating images: $ready of ${story.scenes.size} ready"
        StoryPhase.READY -> "Ready: $ready of ${story.scenes.size} images created"
        StoryPhase.FAILED -> story.error ?: "The story stopped."
    }
}

private fun narrationText(story: VisualStory): String = when (story.narration) {
    NarrationState.IDLE -> "Narration: not playing"
    NarrationState.LOADING -> "Narration: loading the voice…"
    NarrationState.PLAYING -> "Narration: playing"
    NarrationState.PAUSED -> "Narration: paused"
    NarrationState.FAILED -> "Narration: failed. Read the reason below, then press Play scene to try again."
}
