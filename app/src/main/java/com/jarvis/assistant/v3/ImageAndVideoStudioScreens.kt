package com.jarvis.assistant.v3

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ImageStudioScreen(
    generatedImage: GeneratedImageResult?,
    isBusy: Boolean,
    onGenerateImage: (prompt: String, style: String, aspectRatio: String, editSourceBase64: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("Futuristic glowing holographic robotics workshop, photorealistic lighting") }
    var style by remember { mutableStateOf("Photorealistic") }
    var ratio by remember { mutableStateOf("1:1") }
    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var shareNote by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        sourceUri = uri
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("IMAGE GENERATION & EDITING", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Text(
            "Calls /v3/image on your Cloudflare Worker so API keys stay off the device. Never fakes text as an image.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Image prompt / edit instruction") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("image_prompt_input")
        )

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Photorealistic", "Cyberpunk HUD", "3D Render", "Blueprint", "Minimal Logo").forEach { s ->
                val sel = style == s
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated)
                        .border(1.dp, if (sel) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { style = s }
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) { Text(s, color = if (sel) JarvisCyan else JarvisTextSecondary, fontSize = 12.sp) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("1:1", "16:9", "9:16", "4:3").forEach { r ->
                val sel = ratio == r
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated)
                        .border(1.dp, if (sel) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { ratio = r }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) { Text(r, color = if (sel) JarvisCyan else JarvisTextSecondary, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            }
        }

        OutlinedButton(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = JarvisCyan)
            Spacer(Modifier.width(8.dp))
            Text(if (sourceUri != null) "Source Photo Selected (Tap to Change)" else "Optional: Pick Photo to Edit", color = JarvisTextPrimary)
        }

        Button(
            enabled = prompt.isNotBlank() && !isBusy,
            onClick = {
                scope.launch {
                    val b64 = sourceUri?.let { uri ->
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.use { s ->
                                    val bytes = s.readBytes()
                                    if (bytes.size <= 4_000_000) Base64.encodeToString(bytes, Base64.NO_WRAP) else null
                                }
                            }.getOrNull()
                        }
                    }
                    onGenerateImage(prompt, style, ratio, b64)
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("image_generate_button")
        ) {
            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = JarvisDeepNavy, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Generate Image", fontWeight = FontWeight.Bold)
        }

        generatedImage?.let { result ->
            if (result.imageBytes != null) {
                val bitmap = remember(result.imageBytes) {
                    BitmapFactory.decodeByteArray(result.imageBytes, 0, result.imageBytes.size)?.asImageBitmap()
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = result.prompt,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, JarvisCyan.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    )
                    Button(
                        onClick = {
                            runCatching {
                                val dir = File(context.cacheDir, "v3_exports").apply { mkdirs() }
                                val ext = if (result.mimeType.contains("jpeg")) "jpg" else "png"
                                val file = File(dir, "jarvis_img_${System.currentTimeMillis()}.$ext")
                                file.writeBytes(result.imageBytes)
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = result.mimeType
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        },
                                        "Save / Share Image"
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                                shareNote = "Shared ${file.name} (${result.provider})"
                            }.onFailure { shareNote = "Share failed: ${it.localizedMessage}" }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = JarvisEmerald, contentColor = JarvisDeepNavy),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Save / Share Image", fontWeight = FontWeight.Bold)
                    }
                    shareNote?.let { Text(it, color = JarvisEmerald, fontSize = 11.sp) }
                }
            }
            result.error?.let { err ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(JarvisAmber.copy(alpha = 0.14f))
                        .border(1.dp, JarvisAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(err, color = JarvisAmber, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun VideoStudioScreen(
    project: VideoProjectResult?,
    isBusy: Boolean,
    error: String?,
    onCreateVideoProject: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("30-second futuristic intro explaining solar-powered autonomous delivery drones") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Movie, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("AI VIDEO PRODUCTION STUDIO", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Text(
            "Produces full scripts, storyboard scenes, SRT subtitles, voiceover pacing & edit notes. Attempts real MP4 rendering via /v3/video only when a VIDEO_API_KEY secret is configured on Cloudflare.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Video concept") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("video_prompt_input")
        )
        Button(
            enabled = prompt.isNotBlank() && !isBusy,
            onClick = { onCreateVideoProject(prompt) },
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("video_generate_button")
        ) {
            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = JarvisDeepNavy, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Movie, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Generate Production Package", fontWeight = FontWeight.Bold)
        }
        error?.let { Text(it, color = JarvisRose, fontSize = 12.sp) }

        project?.let { v ->
            if (v.videoUrl != null) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.videoUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisEmerald, contentColor = JarvisDeepNavy),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Open Rendered Video")
                }
            } else if (v.videoRenderNote.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(JarvisAmber.copy(alpha = 0.14f))
                        .border(1.dp, JarvisAmber.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Text(v.videoRenderNote, color = JarvisAmber, fontSize = 11.sp)
                }
            }

            StudioSectionCard("SCRIPT", v.script)
            StudioSectionCard("STORYBOARD SCENES", v.storyboard.joinToString("\n") { "• $it" })
            StudioSectionCard("SUBTITLES (SRT DRAFT)", v.subtitles)
            StudioSectionCard("VOICEOVER DIRECTION", v.voiceoverNotes)
            StudioSectionCard("EDITING INSTRUCTIONS", v.editingInstructions)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StudioSectionCard(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(JarvisSurfaceElevated)
            .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Text(body.ifBlank { "—" }, color = JarvisTextPrimary, fontSize = 12.sp)
    }
}
