package com.jarvis.assistant.v3

import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PrecisionManufacturing
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import java.util.Locale

@Composable
fun CadWorkshopScreen(
    activeMesh: Mesh3D?,
    onMeshUpdated: (Mesh3D) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedType by remember { mutableStateOf(CadPartType.ENCLOSURE) }
    var partName by remember { mutableStateOf("JARVIS Sensor Enclosure") }
    var widthMm by remember { mutableFloatStateOf(90f) }
    var depthMm by remember { mutableFloatStateOf(60f) }
    var heightMm by remember { mutableFloatStateOf(35f) }
    var wallMm by remember { mutableFloatStateOf(2.5f) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val mesh = remember(selectedType, widthMm, depthMm, heightMm, wallMm, partName, activeMesh) {
        activeMesh?.takeIf { it.sourceLabel.startsWith("Parametric") && it.name == partName }
            ?: Mesh3DEngine.generatePart(selectedType, widthMm, depthMm, heightMm, wallMm, partName)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PrecisionManufacturing, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("AI ENGINEERING WORKSHOP", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Text(
            "Parametric CAD-compatible generator with interactive 3D orbit preview and real Binary STL, ASCII STL & 3MF export.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        Mesh3DPreviewCanvas(
            mesh = mesh,
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
        )
        Text("Drag preview to rotate 3D mesh • ${mesh.triangles.size} triangles", color = JarvisTextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CadPartType.entries.forEach { type ->
                val selected = selectedType == type
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated)
                        .border(1.dp, if (selected) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            selectedType = type
                            onMeshUpdated(Mesh3DEngine.generatePart(type, widthMm, depthMm, heightMm, wallMm, partName))
                        }
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .testTag("cad_type_${type.name.lowercase()}")
                ) {
                    Text(type.label, color = if (selected) JarvisCyan else JarvisTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        OutlinedTextField(
            value = partName,
            onValueChange = { partName = it },
            label = { Text("Part Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("cad_part_name")
        )

        ParamSlider("Width", widthMm, 15f..250f, "mm") {
            widthMm = it
            onMeshUpdated(Mesh3DEngine.generatePart(selectedType, widthMm, depthMm, heightMm, wallMm, partName))
        }
        ParamSlider("Depth", depthMm, 15f..250f, "mm") {
            depthMm = it
            onMeshUpdated(Mesh3DEngine.generatePart(selectedType, widthMm, depthMm, heightMm, wallMm, partName))
        }
        ParamSlider("Height", heightMm, 8f..180f, "mm") {
            heightMm = it
            onMeshUpdated(Mesh3DEngine.generatePart(selectedType, widthMm, depthMm, heightMm, wallMm, partName))
        }
        ParamSlider("Wall Thickness", wallMm, 1f..10f, "mm") {
            wallMm = it
            onMeshUpdated(Mesh3DEngine.generatePart(selectedType, widthMm, depthMm, heightMm, wallMm, partName))
        }

        // Manifold & printability report card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(JarvisSurfaceElevated)
                .border(1.dp, if (mesh.isWatertight) JarvisEmerald.copy(alpha = 0.5f) else JarvisAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (mesh.isWatertight) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (mesh.isWatertight) JarvisEmerald else JarvisAmber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (mesh.isWatertight) "Closed Manifold Check: Passed" else "Manifold Warning: Check intersecting shells in slicer",
                    color = if (mesh.isWatertight) JarvisEmerald else JarvisAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(mesh.printNotes, color = JarvisTextSecondary, fontSize = 11.sp)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportMeshFormat.entries.forEach { format ->
                Button(
                    onClick = {
                        val res = Mesh3DEngine.exportAndShare(context, mesh, format)
                        exportStatus = res.fold(
                            onSuccess = { "Exported ${it.name} (${it.length()} bytes)" },
                            onFailure = { "Export failed: ${it.localizedMessage}" }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("cad_export_${format.name.lowercase()}")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(format.ext.uppercase(), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
        exportStatus?.let {
            Text(it, color = JarvisEmerald, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun PhotoTo3DScreen(
    workerBaseUrl: String,
    apiClient: V3ApiClient,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selectedUris = remember { mutableStateListOf<Uri>() }
    var objectName by remember { mutableStateOf("Scanned Object") }
    var isUploading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker (Google Play compliant)
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6)
    ) { uris ->
        selectedUris.clear()
        selectedUris.addAll(uris)
        errorText = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("PHOTO TO 3D PRINTABLE MODEL", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Text(
            "Select 1–6 multi-angle photos using Android Photo Picker (no broad storage permission). Sends real base64 payloads to /v3/model3d on your Cloudflare Worker.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(JarvisAmber.copy(alpha = 0.12f))
                .border(1.dp, JarvisAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Text(
                "Requires an external cloud 3D reconstruction secret (e.g. MESHY_API_KEY or TRIPO_API_KEY) on Cloudflare Worker v3.0. JARVIS will never fabricate a fake 3D mesh from photos.",
                color = JarvisAmber,
                fontSize = 11.sp
            )
        }

        OutlinedTextField(
            value = objectName,
            onValueChange = { objectName = it },
            label = { Text("Object Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("photo3d_name_input")
        )

        OutlinedButton(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("photo3d_pick_button")
        ) {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = JarvisCyan)
            Spacer(Modifier.width(8.dp))
            Text("Select Photos (${selectedUris.size}/6 selected)", color = JarvisTextPrimary)
        }

        Button(
            enabled = selectedUris.isNotEmpty() && !isUploading,
            onClick = {
                isUploading = true
                errorText = null
                statusText = "Encoding ${selectedUris.size} photo(s)…"
                scope.launch {
                    val encoded = withContext(Dispatchers.IO) {
                        selectedUris.mapNotNull { uri ->
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.use { stream ->
                                    val bytes = stream.readBytes()
                                    if (bytes.size <= 4_000_000) Base64.encodeToString(bytes, Base64.NO_WRAP) else null
                                }
                            }.getOrNull()
                        }
                    }
                    if (encoded.isEmpty()) {
                        isUploading = false
                        errorText = "Could not read selected images (ensure each photo is under 4 MB)."
                        return@launch
                    }
                    statusText = "Submitting ${encoded.size} angle(s) to /v3/model3d…"
                    val res = apiClient.requestPhotoTo3D(workerBaseUrl, encoded, objectName)
                    isUploading = false
                    res.fold(
                        onSuccess = { body -> statusText = "Backend response received: ${body.take(280)}" },
                        onFailure = { e ->
                            statusText = null
                            errorText = e.message ?: "3D reconstruction unavailable."
                        }
                    )
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("photo3d_submit_button")
        ) {
            if (isUploading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = JarvisDeepNavy, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text("Reconstruct 3D Mesh", fontWeight = FontWeight.Bold)
        }

        statusText?.let { Text(it, color = JarvisEmerald, fontSize = 12.sp) }
        errorText?.let {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(JarvisRose.copy(alpha = 0.14f))
                    .border(1.dp, JarvisRose.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(it, color = JarvisRose, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = JarvisTextSecondary, fontSize = 12.sp)
            Text(String.format(Locale.US, "%.1f %s", value, unit), color = JarvisCyan, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = JarvisCyan,
                activeTrackColor = JarvisCyan,
                inactiveTrackColor = JarvisSurfaceBorder
            )
        )
    }
}
