package com.jarvis.assistant.editor.video

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.effect.ScaleAndRotateTransformation
import java.io.File

@Composable
fun VideoEditorScreen(onBack: () -> Unit) {
    val context=LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    var muted by remember { mutableStateOf(false) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var resolution by remember { mutableStateOf("1080p") }
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Select a video to begin") }
    var duration by remember { mutableLongStateOf(0L) }
    var trimStart by remember { mutableFloatStateOf(0f) }
    var trimEnd by remember { mutableFloatStateOf(1f) }
    val player= remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    DisposableEffect(player) {\n        val listener = object : Player.Listener {\n            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {\n                if (player.duration > 0) duration = player.duration\n            }\n            override fun onPlaybackStateChanged(playbackState: Int) {\n                if (playbackState == Player.STATE_READY && player.duration > 0) duration = player.duration\n            }\n        }\n        player.addListener(listener)\n        onDispose { player.removeListener(listener) }\n    }\n    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { selected -> uri=selected; if(selected!=null){ duration=0L; trimStart=0f; trimEnd=1f; player.setMediaItem(MediaItem.fromUri(selected)); player.prepare(); player.playWhenReady=false; message="Video ready" } }
    fun export() {
        val source=uri ?: return
        exporting=true; message="Exporting MP4…"
        val output=File(context.cacheDir,"jarvis_export_" + System.currentTimeMillis()+".mp4")
        val media=MediaItem.Builder().setUri(source).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs((trimStart*duration).toLong()).setEndPositionMs((trimEnd*duration).toLong().coerceAtLeast((trimStart*duration).toLong()+500)).build()).build()
        val edited=EditedMediaItem.Builder(media).setRemoveAudio(muted).setEffects(androidx.media3.transformer.Effects(emptyList(),listOf(ScaleAndRotateTransformation.Builder().setRotationDegrees(rotation).build(), androidx.media3.effect.Presentation.createForHeight(when (resolution) { "720p" -> 720; "4K" -> 2160; else -> 1080 })))).build()
        val transformer=Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object:Transformer.Listener {
            override fun onCompleted(composition: androidx.media3.transformer.Composition, result: ExportResult) {
                exporting=false
                val values=ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME,"JARVIS_EDIT_"+System.currentTimeMillis()+".mp4"); put(MediaStore.Video.Media.MIME_TYPE,"video/mp4"); put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/JARVIS") }
                val dest=context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values)
                if(dest!=null) context.contentResolver.openOutputStream(dest)?.use { output.inputStream().use { input -> input.copyTo(it) } }
                message="Export complete • saved to Movies/JARVIS"
            }
            override fun onError(composition: androidx.media3.transformer.Composition, result: ExportResult, exception: ExportException) { exporting=false; message="Export failed: "+exception.errorCodeName }
        }).build()
        transformer.start(edited,output.absolutePath)
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF07111D)).padding(14.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically){ TextButton(onClick=onBack){Text("‹ BACK")}; Text("VIDEO EDITOR",color=Color(0xFF42E6A4)); Spacer(Modifier.weight(1f)); TextButton(onClick={picker.launch("video/*")}){Text("OPEN")} }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center) {
            if(uri!=null) AndroidView(factory={ PlayerView(it).apply { this.player=player; useController=true } },modifier=Modifier.fillMaxWidth().height(250.dp)) else Text("Choose a video",color=Color.White)
        }
        Text(message,color=Color.LightGray)
        Text("Trim start",color=Color.White); Slider(value=trimStart,onValueChange={trimStart=it.coerceAtMost(trimEnd-.01f)},valueRange=0f..1f)
        Text("Trim end",color=Color.White); Slider(value=trimEnd,onValueChange={trimEnd=it.coerceAtLeast(trimStart+.01f)},valueRange=0f..1f)
        Row(verticalAlignment=Alignment.CenterVertically){ FilterChip(selected=muted,onClick={muted=!muted},label={Text("MUTE AUDIO")}); Spacer(Modifier.width(8.dp)); OutlinedButton(onClick={rotation=(rotation+90f)%360f}){Text("ROTATE 90°")}; Spacer(Modifier.weight(1f)); var expanded by remember { mutableStateOf(false) }; Box { OutlinedButton(onClick={expanded=true}){Text(resolution)}; DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){ listOf("720p","1080p","4K").forEach { DropdownMenuItem(text={Text(it)},onClick={resolution=it;expanded=false}) } } } }
        Button(onClick={export()},enabled=uri!=null&&!exporting,modifier=Modifier.fillMaxWidth()){Text(if(exporting)"EXPORTING…" else "EXPORT MP4")}
    }
}
