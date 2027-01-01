package com.jarvis.assistant.v3

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure JVM-testable audio frame classifier for Module 8 (Environmental Audio Intelligence).
 * Classifies high-energy acoustic bursts & tonal periodicity strictly on-device (no audio uploaded/stored).
 */
object EnvironmentalAudioClassifier {
    fun approxDbFromPcm(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until count) {
            val norm = samples[i] / 32768.0
            sumSq += norm * norm
        }
        val rms = sqrt(sumSq / count).coerceAtLeast(1e-6)
        return (20.0 * log10(rms) + 90.0).toFloat().coerceIn(0f, 110f)
    }

    fun zeroCrossingRate(samples: ShortArray, count: Int): Float {
        if (count < 2) return 0f
        var crossings = 0
        for (i in 1 until count) {
            if ((samples[i - 1] >= 0 && samples[i] < 0) || (samples[i - 1] < 0 && samples[i] >= 0)) {
                crossings++
            }
        }
        return crossings.toFloat() / count
    }

    fun classifyEvent(db: Float, zcr: Float): String? = when {
        db >= 78f && zcr >= 0.14f -> "High-Pitch Alarm / Siren-Like Burst"
        db >= 72f && zcr in 0.06f..0.14f -> "Doorbell / Chime-Like Tone"
        db >= 82f && zcr < 0.06f -> "Loud Impact / Knock / Warning Sound"
        else -> null
    }
}

@SuppressLint("MissingPermission")
@Composable
fun EnvironmentalAudioScreen() {
    val context = LocalContext.current
    var hasMic by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMic = granted
    }
    var listening by remember { mutableStateOf(false) }
    var currentDb by remember { mutableFloatStateOf(0f) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val events = remember { mutableStateListOf<AudioEventAlert>() }

    DisposableEffect(listening, hasMic) {
        var active = listening && hasMic
        var worker: Thread? = null
        if (active) {
            worker = thread(name = "JarvisEnvAudio") {
                var record: AudioRecord? = null
                try {
                    val sampleRate = 16000
                    val bufSize = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
                    record = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
                    record.startRecording()
                    val buf = ShortArray(1024)
                    var lastAlertMs = 0L
                    while (active) {
                        val read = record.read(buf, 0, buf.size)
                        if (read > 0) {
                            val db = EnvironmentalAudioClassifier.approxDbFromPcm(buf, read)
                            val zcr = EnvironmentalAudioClassifier.zeroCrossingRate(buf, read)
                            currentDb = db
                            val now = System.currentTimeMillis()
                            val hit = EnvironmentalAudioClassifier.classifyEvent(db, zcr)
                            if (hit != null && now - lastAlertMs > 2500L) {
                                lastAlertMs = now
                                val alert = AudioEventAlert(label = hit, peakDbApprox = db, detail = String.format(Locale.US, "Approx %.0f dB • ZCR %.2f (on-device only)", db, zcr))
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    events.add(0, alert)
                                    if (events.size > 15) events.removeAt(events.lastIndex)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    errorMsg = e.localizedMessage ?: "AudioRecord unavailable on this device."
                } finally {
                    runCatching { record?.stop() }
                    runCatching { record?.release() }
                }
            }
        }
        onDispose {
            active = false
            worker?.interrupt()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("environmental_audio_screen")
    ) {
        Text("ENVIRONMENTAL AUDIO INTEL", style = MaterialTheme.typography.titleMedium, color = JarvisCyan, fontWeight = FontWeight.Bold)
        Text("Privacy-first on-device detection for loud alarms, chimes, doorbells & impact bursts. Zero audio is stored or uploaded.", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
        Spacer(Modifier.height(10.dp))

        Button(
            onClick = {
                if (!hasMic) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                else listening = !listening
            },
            colors = ButtonDefaults.buttonColors(containerColor = if (listening) JarvisRose else JarvisCyan, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(if (!hasMic) "Grant Microphone Permission" else if (listening) "Stop Monitoring" else "Start On-Device Audio Monitor", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Surface(color = JarvisSurfaceElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(14.dp))) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(String.format(Locale.US, "Approx Acoustic Level: %.0f dB (relative)", currentDb), style = MaterialTheme.typography.labelLarge, color = if (currentDb >= 75f) JarvisAmber else JarvisEmerald)
                LinearProgressIndicator(progress = { (currentDb / 100f).coerceIn(0f, 1f) }, color = if (currentDb >= 75f) JarvisRose else JarvisCyan, modifier = Modifier.fillMaxWidth().height(8.dp))
                errorMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = JarvisRose) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Detected Sound Events (${events.size})", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
        Spacer(Modifier.height(6.dp))
        if (events.isEmpty()) {
            Text("No alarm/chime/impact events detected yet.", style = MaterialTheme.typography.bodySmall, color = JarvisTextMuted)
        } else {
            events.forEach { ev ->
                val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ev.timestampMillis))
                Surface(color = JarvisAmber.copy(alpha = 0.1f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).border(1.dp, JarvisAmber, RoundedCornerShape(12.dp))) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(ev.label, style = MaterialTheme.typography.labelLarge, color = JarvisAmber, fontWeight = FontWeight.Bold)
                            Text(ts, style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
                        }
                        Text(ev.detail, style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Transparency note: uses local RMS/zero-crossing spectral heuristics (not a cloud YAMNet neural classifier). Respects Android background mic restrictions and stops when leaving this view.", style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
    }
}
