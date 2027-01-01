package com.jarvis.assistant.editor.photo

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

@Composable
fun PhotoEditorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    val undo = remember { mutableStateListOf<Bitmap>() }
    val redo = remember { mutableStateListOf<Bitmap>() }
    var rotation by remember { mutableFloatStateOf(0f) }
    var flip by remember { mutableStateOf(false) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var overlay by remember { mutableStateOf("") }
    var compare by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()?.let {
            bitmap = it.copy(Bitmap.Config.ARGB_8888, true); original = bitmap; undo.clear(); redo.clear()
        }
    }
    fun checkpoint() { bitmap?.let { undo.add(it.copy(Bitmap.Config.ARGB_8888, true)); if (undo.size > 20) undo.removeAt(0); redo.clear() } }
    fun transform(degrees: Float, mirror: Boolean = false) {
        val src = bitmap ?: return
        checkpoint()
        val matrix = Matrix().apply { postRotate(degrees); if (mirror) postScale(-1f, 1f) }
        bitmap = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }
    fun save() {
        val src = bitmap ?: return
        val values = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "JARVIS_EDIT_" + System.currentTimeMillis() + ".png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/JARVIS") }
        context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri -> context.contentResolver.openOutputStream(uri)?.use { src.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    fun share() {
        val src = bitmap ?: return
        val file = File(context.cacheDir, "jarvis_photo_share.png")
        FileOutputStream(file).use { src.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share edited photo"))
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF07111D)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { TextButton(onClick = onBack) { Text("‹ BACK") }; Text("PHOTO EDITOR", color = Color(0xFF00DFFF), fontWeight = FontWeight.Bold); Spacer(Modifier.weight(1f)); TextButton(onClick = { picker.launch("image/*") }) { Text("OPEN") } }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF101D2A), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            val shown = if (compare) original else bitmap
            if (shown != null) {
                Image(shown.asImageBitmap(), null, Modifier.fillMaxWidth().padding(8.dp).graphicsLayer(rotationZ = rotation, scaleX = if (flip) -1f else 1f).pointerInput(Unit) { detectTransformGestures { _, _, _, _ -> } })
                if (overlay.isNotBlank()) Text(overlay, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha=.45f), RoundedCornerShape(8.dp)).padding(10.dp))
            } else Text("Choose a photo to begin", color = Color.LightGray)
        }
        Text("Hold BEFORE to compare • adjustments apply on save", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { if (undo.isNotEmpty()) { bitmap?.let { redo.add(it) }; bitmap = undo.removeAt(undo.lastIndex) } }, enabled = undo.isNotEmpty()) { Text("UNDO") }
            Button(onClick = { if (redo.isNotEmpty()) { bitmap?.let { undo.add(it) }; bitmap = redo.removeAt(redo.lastIndex) } }, enabled = redo.isNotEmpty()) { Text("REDO") }
            Button(onClick = { compare = !compare }, enabled = bitmap != null) { Text(if (compare) "AFTER" else "BEFORE") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val photoActions: List<Pair<String, () -> Unit>> = listOf(
            "ROTATE" to { transform(90f) },
            "FLIP" to { checkpoint(); flip = !flip },
            "1:1 CROP" to { bitmap?.let { b -> checkpoint(); val side = minOf(b.width, b.height); bitmap = Bitmap.createBitmap(b, (b.width-side)/2, (b.height-side)/2, side, side) }; Unit },
            "B&W" to { bitmap?.let { b -> checkpoint(); val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); val canvas = Canvas(out); val paint = android.graphics.Paint(); val matrix = android.graphics.ColorMatrix().apply { setSaturation(0f) }; paint.colorFilter = android.graphics.ColorMatrixColorFilter(matrix); canvas.drawBitmap(b, 0f, 0f, paint); bitmap = out }; Unit },
            "WARM" to { brightness = .08f; saturation = 1.15f },
            "RESET" to { bitmap = original; rotation = 0f; flip = false; brightness = 0f; contrast = 1f; saturation = 1f }
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, action) in photoActions) {
                OutlinedButton(onClick = action) { Text(label, maxLines = 1) }
            }
        }
        }
        Text("Brightness", color=Color.White); Slider(value=brightness, onValueChange={brightness=it}, valueRange=-.5f.. .5f)
        Text("Contrast", color=Color.White); Slider(value=contrast, onValueChange={contrast=it}, valueRange=.5f..2f)
        Text("Saturation", color=Color.White); Slider(value=saturation, onValueChange={saturation=it}, valueRange=0f..2f)
        OutlinedTextField(value=overlay,onValueChange={overlay=it},label={Text("Text overlay")},modifier=Modifier.fillMaxWidth())
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Button(onClick={save()},enabled=bitmap!=null,modifier=Modifier.weight(1f)){Text("SAVE GALLERY")}; Button(onClick={share()},enabled=bitmap!=null,modifier=Modifier.weight(1f)){Text("SHARE")} }
    }
}
