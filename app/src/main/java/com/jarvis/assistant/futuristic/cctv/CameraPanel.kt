package com.jarvis.assistant.futuristic.cctv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import java.util.Locale
import java.util.UUID

/** Camera list for the selected point plus the "Add / Connect Private CCTV" manager. */
@Composable
fun CameraPanel(
    placeName: String,
    lat: Double,
    lon: Double,
    cameras: List<CameraFeed>,
    notes: List<String>,
    loading: Boolean,
    store: PrivateCameraStore,
    onOpen: (CameraFeed) -> Unit,
    onChanged: () -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }

    Surface(
        color = JarvisSurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("cctv_panel")
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CCTV • $placeName", color = JarvisCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2)
            Text(
                if (loading) "Cameras dhoondh raha hoon…"
                else "${cameras.size} camera(s) • ${CameraDirectory.RADIUS_M / 1000} km ke andar",
                color = JarvisTextSecondary, fontSize = 12.sp
            )
            notes.forEach { Text(it, color = JarvisAmber, fontSize = 11.sp) }

            Button(onClick = {
                val query = android.net.Uri.encode("$placeName live cam CCTV")
                onOpen(
                    CameraFeed(
                        id = "youtube-live-search",
                        name = "YouTube Live cams: $placeName",
                        type = CameraType.PUBLIC,
                        lat = lat,
                        lon = lon,
                        kind = FeedKind.WEB,
                        url = "https://m.youtube.com/results?search_query=$query&sp=EgJAAQ%253D%253D",
                        source = "YouTube search"
                    )
                )
            }) { Text("YouTube Live CCTV") }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showAdd = !showAdd }) {
                    Text("Add / Connect Private CCTV", color = JarvisCyan, fontSize = 12.sp)
                }
                OutlinedButton(onClick = { showKey = !showKey }) {
                    Text("API key", color = JarvisCyan, fontSize = 12.sp)
                }
            }
            if (showKey) WindyKeyForm(store) { showKey = false; onChanged() }
            if (showAdd) AddCameraForm(lat, lon) { camera -> store.add(camera); showAdd = false; onChanged() }

            cameras.forEach { camera ->
                Surface(
                    color = Color(0xFF06162A),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.8.dp, JarvisSurfaceBorder),
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(camera) }.testTag("cctv_camera_row")
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(camera.name, color = JarvisTextPrimary, fontSize = 13.sp, maxLines = 1)
                        Text(
                            String.format(Locale.US, "%s • %.2f km • %s", camera.type.label, camera.distanceKm(lat, lon), camera.source),
                            color = JarvisTextMuted, fontSize = 11.sp
                        )
                        Text(camera.listStatus(), color = JarvisAmber, fontSize = 11.sp)
                        if (camera.source == "Mera camera") {
                            OutlinedButton(onClick = { store.remove(camera.id); onChanged() }) {
                                Text("Remove", fontSize = 11.sp, color = JarvisAmber)
                            }
                        }
                    }
                }
            }
            val mine = store.load().filter { own -> cameras.none { it.id == own.id } }
            if (mine.isNotEmpty()) {
                Text("Mere doosre cameras", color = JarvisCyan, fontSize = 12.sp)
                mine.forEach { camera ->
                    OutlinedButton(onClick = { onOpen(camera) }, modifier = Modifier.fillMaxWidth()) {
                        Text(camera.name, color = JarvisTextPrimary, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun WindyKeyForm(store: PrivateCameraStore, onDone: () -> Unit) {
    var key by remember { mutableStateOf(store.windyKey) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Windy Webcams API key (optional, free: api.windy.com)", color = JarvisTextSecondary, fontSize = 11.sp)
        OutlinedTextField(value = key, onValueChange = { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = { store.windyKey = key; onDone() }) { Text("Save key") }
    }
}

@Composable
private fun AddCameraForm(lat: Double, lon: Double, onAdd: (CameraFeed) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var latText by remember(lat) { mutableStateOf(String.format(Locale.US, "%.6f", lat)) }
    var lonText by remember(lon) { mutableStateOf(String.format(Locale.US, "%.6f", lon)) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Sirf apna ya ijazat wala camera jorein.", color = JarvisTextSecondary, fontSize = 11.sp)
        OutlinedTextField(name, { name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            url, { url = it }, label = { Text("RTSP / HLS / MJPEG / YouTube URL") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(user, { user = it }, label = { Text("Username (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            pass, { pass = it }, label = { Text("Password / token (optional)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(latText, { latText = it }, label = { Text("Latitude") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(lonText, { lonText = it }, label = { Text("Longitude") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = JarvisAmber, fontSize = 11.sp) }
        Button(onClick = {
            val cameraLat = latText.trim().toDoubleOrNull()
            val cameraLon = lonText.trim().toDoubleOrNull()
            val kind = CameraParsers.kindForUrl(url)
            error = when {
                kind == FeedKind.NONE -> "URL rtsp:// ya https:// ho. http:// sirf ghar ke network (192.168.x.x) par."
                cameraLat == null || cameraLon == null || cameraLat !in -90.0..90.0 || cameraLon !in -180.0..180.0 ->
                    "Latitude/Longitude ghalat hai."
                else -> {
                    onAdd(
                        CameraFeed(
                            id = "my-" + UUID.randomUUID().toString().take(8),
                            name = name.trim().ifBlank { "Private camera" },
                            type = CameraType.PRIVATE,
                            lat = cameraLat,
                            lon = cameraLon,
                            kind = kind,
                            url = url.trim(),
                            source = "Mera camera",
                            username = user.trim(),
                            password = pass
                        )
                    )
                    null
                }
            }
        }) { Text("Connect camera") }
    }
}
