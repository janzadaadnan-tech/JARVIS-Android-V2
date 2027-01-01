package com.jarvis.assistant.editor.ai

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch

@Composable
fun AiStudioScreen(onBack:()->Unit,onOpenPhoto:()->Unit) {
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    val scope= rememberCoroutineScope()
    var extracted by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Free on-device utilities • no paid API") }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){ uri ->
        if(uri!=null) {
            val image=runCatching { context.contentResolver.openInputStream(uri)?.use { InputImage.fromBitmap(BitmapFactory.decodeStream(it),0) } }.getOrNull()
            if(image!=null) {
                status="Reading text on device…"
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image).addOnSuccessListener { extracted=it.text; status="OCR complete" }.addOnFailureListener { status="OCR failed: "+(it.localizedMessage ?: "unknown error") }
            }
        }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF10091D)).verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row { TextButton(onClick=onBack){Text("‹ BACK")}; Text("AI STUDIO",color=Color(0xFFE18BFF),style=MaterialTheme.typography.titleLarge) }
        Text(status,color=Color.LightGray,modifier=Modifier.padding(vertical=12.dp))
        Button(onClick=onOpenPhoto,modifier=Modifier.fillMaxWidth()){Text("PHOTO ENHANCE • OPEN PHOTO EDITOR")}
        OutlinedButton(onClick={picker.launch("image/*")},modifier=Modifier.fillMaxWidth()){Text("EXTRACT TEXT (OCR)")}
        if(extracted.isNotBlank()) {
            OutlinedTextField(value=extracted,onValueChange={extracted=it},label={Text("Recognized text")},modifier=Modifier.fillMaxWidth(),minLines=5)
            Button(onClick={clipboard.setText(androidx.compose.ui.text.AnnotatedString(extracted))}){Text("COPY TEXT")}
        }
        Text("Available now: photo editing, crop, filters, overlays and on-device Latin OCR.",color=Color.LightGray,modifier=Modifier.padding(top=16.dp))
        Text("Large generative models and AI inpainting are intentionally deferred; this screen does not claim cloud or model-based generation.",color=Color.Gray,modifier=Modifier.padding(top=8.dp))
    }
}
