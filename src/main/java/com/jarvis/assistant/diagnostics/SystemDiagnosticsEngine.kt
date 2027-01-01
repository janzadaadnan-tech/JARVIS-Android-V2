package com.jarvis.assistant.diagnostics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.network.HealthStatus
import com.jarvis.assistant.reminder.ReminderScheduler

/**
 * Real device and backend diagnostics with actionable repair suggestions.
 */
class SystemDiagnosticsEngine(private val context: Context) {

    fun runChecks(
        health: HealthStatus,
        healthLatencyMs: Long,
        phoneControl: PhoneControlEngine,
        isHardwareEncrypted: Boolean,
        workerUrl: String
    ): DiagnosticReport {
        val checks = mutableListOf<DiagnosticCheck>()

        // 1. Network connectivity
        val (netLabel, isOnline) = phoneControl.getNetworkStatus()
        checks += if (isOnline) {
            DiagnosticCheck(
                id = "network",
                title = "Network Connectivity",
                status = "ONLINE ($netLabel)",
                severity = DiagnosticSeverity.OK,
                detail = "Active internet transport detected via Android ConnectivityManager."
            )
        } else {
            DiagnosticCheck(
                id = "network",
                title = "Network Connectivity",
                status = "OFFLINE",
                severity = DiagnosticSeverity.ERROR,
                detail = "No active Wi-Fi, Cellular, Ethernet, or VPN transport reported.",
                repairHint = "Enable Wi-Fi or mobile data in Phone Controls → Wi-Fi Settings."
            )
        }

        // 2. Cloudflare Worker + Gemini Backend
        checks += when {
            health.reachable && health.chatConfigured && !health.isLegacyHealthFormat ->
                DiagnosticCheck(
                    id = "backend",
                    title = "Cloudflare Worker & Gemini",
                    status = "HTTP ${health.httpCode} • ${health.provider.uppercase()} (${healthLatencyMs}ms)",
                    severity = DiagnosticSeverity.OK,
                    detail = "Endpoint $workerUrl responded cleanly (status=${health.statusLabel ?: "ok"})."
                )
            health.reachable && !health.chatConfigured ->
                DiagnosticCheck(
                    id = "backend",
                    title = "Cloudflare Worker & Gemini",
                    status = "UNCONFIGURED",
                    severity = DiagnosticSeverity.ERROR,
                    detail = "Worker is online but no GEMINI_API_KEY / GROQ_API_KEY is configured.",
                    repairHint = "Set GEMINI_API_KEY in Cloudflare Worker secrets and redeploy worker/index.js."
                )
            health.reachable && health.isLegacyHealthFormat ->
                DiagnosticCheck(
                    id = "backend",
                    title = "Cloudflare Worker & Gemini",
                    status = "LEGACY SCRIPT",
                    severity = DiagnosticSeverity.WARNING,
                    detail = "Worker responds on /health, but uses an older script lacking /tts, /vision, and /intel flags.",
                    repairHint = "Deploy the updated worker/index.js to Cloudflare to enable Vision, Search, and Weather."
                )
            else ->
                DiagnosticCheck(
                    id = "backend",
                    title = "Cloudflare Worker & Gemini",
                    status = "UNREACHABLE",
                    severity = DiagnosticSeverity.ERROR,
                    detail = health.errorMessage ?: "Could not reach /health at $workerUrl.",
                    repairHint = "Verify your HTTPS Worker URL in Settings, phone date/time, and internet access."
                )
        }

        // 3. Voice & TTS engine
        val hasLocalMp3 = runCatching {
            context.resources.openRawResource(R.raw.jarvis_voice).use { it.available() > 0 }
        }.getOrDefault(false)
        checks += when {
            health.reachable && health.ttsConfigured && hasLocalMp3 ->
                DiagnosticCheck(
                    id = "voice",
                    title = "Voice Engine (MP3 + Cloud TTS)",
                    status = "READY",
                    severity = DiagnosticSeverity.OK,
                    detail = "Bundled jarvis_voice.mp3 and Cloudflare Worker cloud TTS (ElevenLabs/Azure) are ready."
                )
            hasLocalMp3 ->
                DiagnosticCheck(
                    id = "voice",
                    title = "Voice Engine (Local Fallback)",
                    status = "ANDROID TTS FALLBACK",
                    severity = DiagnosticSeverity.WARNING,
                    detail = "Greeting MP3 is present, but dynamic cloud TTS is unconfigured or offline.",
                    repairHint = "Set ELEVENLABS_API_KEY + ELEVENLABS_VOICE_ID (or Azure Speech secrets) on the Worker."
                )
            else ->
                DiagnosticCheck(
                    id = "voice",
                    title = "Voice Engine",
                    status = "DEGRADED",
                    severity = DiagnosticSeverity.ERROR,
                    detail = "Bundled jarvis_voice.mp3 could not be loaded.",
                    repairHint = "Reinstall the APK to restore missing voice assets."
                )
        }

        // 4. Microphone & Speech Recognition
        val hasMic = isGranted(Manifest.permission.RECORD_AUDIO)
        val hasRecognizer = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        checks += when {
            hasMic && hasRecognizer ->
                DiagnosticCheck(
                    id = "mic",
                    title = "Microphone & Speech Recognizer",
                    status = "READY",
                    severity = DiagnosticSeverity.OK,
                    detail = "RECORD_AUDIO granted and Android SpeechRecognizer service is available."
                )
            !hasMic ->
                DiagnosticCheck(
                    id = "mic",
                    title = "Microphone & Speech Recognizer",
                    status = "PERMISSION DENIED",
                    severity = DiagnosticSeverity.ERROR,
                    detail = "Voice input and wake word listening require Microphone permission.",
                    repairHint = "Tap Settings → Grant Runtime Permissions and allow Microphone access."
                )
            else ->
                DiagnosticCheck(
                    id = "mic",
                    title = "Microphone & Speech Recognizer",
                    status = "NO RECOGNIZER",
                    severity = DiagnosticSeverity.WARNING,
                    detail = "No system SpeechRecognizer service found (Google app may be disabled).",
                    repairHint = "Install or enable Google Speech Services on this device."
                )
        }

        // 5. Key permissions summary
        val missingOptional = buildList {
            if (!isGranted(Manifest.permission.CAMERA)) add("Camera")
            if (!isGranted(Manifest.permission.READ_CONTACTS)) add("Contacts")
            if (!isGranted(Manifest.permission.CALL_PHONE)) add("Call Phone")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isGranted(Manifest.permission.POST_NOTIFICATIONS)) {
                add("Notifications")
            }
            if (!Settings.System.canWrite(context)) add("Write Settings")
            if (!ReminderScheduler.canScheduleExactAlarms(context)) add("Exact Alarms")
            if (!Settings.canDrawOverlays(context)) add("Overlay")
        }
        checks += if (missingOptional.isEmpty()) {
            DiagnosticCheck(
                id = "permissions",
                title = "System Permissions",
                status = "ALL GRANTED",
                severity = DiagnosticSeverity.OK,
                detail = "Core and optional Android permissions are enabled."
            )
        } else {
            DiagnosticCheck(
                id = "permissions",
                title = "System Permissions",
                status = "${missingOptional.size} MISSING",
                severity = if ("Notifications" in missingOptional || "Exact Alarms" in missingOptional) {
                    DiagnosticSeverity.WARNING
                } else {
                    DiagnosticSeverity.OK
                },
                detail = "Not granted: ${missingOptional.joinToString(", ")}.",
                repairHint = "Grant only the features you use in Settings → Permissions Status."
            )
        }

        // 6. Local Encryption & Battery Optimization
        val batteryIgnored = runCatching { phoneControl.isIgnoringBatteryOptimizations() }.getOrDefault(false)
        checks += if (isHardwareEncrypted) {
            DiagnosticCheck(
                id = "keystore",
                title = "Encrypted Local Vault",
                status = "AES-256-GCM ACTIVE",
                severity = DiagnosticSeverity.OK,
                detail = "Memories, sessions, trusted contacts, and smart home tokens are encrypted via Android Keystore."
            )
        } else {
            DiagnosticCheck(
                id = "keystore",
                title = "Encrypted Local Vault",
                status = "FALLBACK STORAGE",
                severity = DiagnosticSeverity.WARNING,
                detail = "Android Keystore encryption is not active on this device/runtime.",
                repairHint = "Ensure a device screen lock is configured and restart JARVIS."
            )
        }

        if (!batteryIgnored) {
            checks += DiagnosticCheck(
                id = "battery",
                title = "Background Wake-Word Battery",
                status = "OPTIMIZED",
                severity = DiagnosticSeverity.WARNING,
                detail = "Android may throttle hands-free wake-word detection when the screen is off.",
                repairHint = "Set JARVIS battery usage to Unrestricted in Settings."
            )
        }

        val score = computeHealthScore(checks)
        return DiagnosticReport(
            checks = checks,
            overallHealthScore = score,
            recentErrors = DiagnosticsLog.snapshot()
        )
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        fun computeHealthScore(checks: List<DiagnosticCheck>): Int {
            if (checks.isEmpty()) return 0
            var penalty = 0
            checks.forEach { check ->
                penalty += when (check.severity) {
                    DiagnosticSeverity.OK -> 0
                    DiagnosticSeverity.WARNING -> 10
                    DiagnosticSeverity.ERROR -> 25
                }
            }
            return (100 - penalty).coerceIn(0, 100)
        }
    }
}
