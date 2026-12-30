package com.jarvis.assistant.futuristic

import androidx.compose.ui.graphics.Color
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import java.util.UUID

/**
 * Modules inside the full-screen Iron Man Futuristic Suite Hub.
 * Every module maps to a real, interactive implementation.
 */
enum class FuturisticModule(val label: String, val shortTitle: String, val featureNumber: Int) {
    CORE("3D Core", "CORE", 1),
    RADAR("Global Radar", "RADAR", 2),
    GESTURE("Gestures", "GEST", 3),
    AVATAR("3D Avatar", "AVATAR", 4),
    MISSION_ROOM("Mission Room", "CMD", 5),
    VISUALIZER("Visualizer", "WAVE", 6),
    SCANNER("3D Scanner", "SCAN", 7),
    DIAGNOSTICS("Diagnostics", "DIAG", 8),
    NEURAL("Neural Brain", "BRAIN", 9),
    INVENTION("Invention Lab", "LAB", 10),
    AR_VISION("AR Vision", "AR", 11),
    ALERTS("Alerts", "ALERT", 12),
    FRIDAY("FRIDAY", "FRIDAY", 13),
    SURVEILLANCE("Surveillance", "CAM", 14),
    PLACES("Places & Route", "PLACE", 15)
}

/**
 * Real-time AI processing pipeline stages tied directly to actual ViewModel / Worker calls.
 */
enum class NeuralStage(val label: String, val description: String) {
    IDLE("STANDBY", "Neural pipeline idle and ready."),
    LISTENING("LISTENING", "Capturing microphone audio stream."),
    PARSING("PARSING", "Running local command & language analysis."),
    RESEARCHING("SEARCHING", "Fetching live intelligence via Worker /intel."),
    CALCULATING("CALCULATING", "Running deterministic local mathematics."),
    REASONING("REASONING", "Processing via the selected AI provider /chat."),
    FALLBACK("FALLBACK", "Primary provider failed; alternate provider completed the request."),
    VISION("ANALYZING", "Inspecting real camera/screen frame via Worker /vision."),
    RESPONDING("RESPONDING", "Delivering the validated response to the UI and voice engine."),
    COMPLETED("COMPLETED", "Response text is available; optional speech may still be playing."),
    ERROR("FAULT", "Last pipeline operation encountered an error.")
}

enum class AvatarPalette(
    val label: String,
    val primary: Color,
    val secondary: Color
) {
    ARC_CYAN("Arc Cyan", JarvisCyan, JarvisElectricBlue),
    MARK_GOLD("Mark Gold", JarvisAmber, Color(0xFFFFD54F)),
    STEALTH_EMERALD("Emerald", JarvisEmerald, Color(0xFF6EE7B7)),
    CRIMSON_ALERT("Crimson", JarvisRose, Color(0xFFFF5252))
}

enum class AvatarDetail(val label: String, val ringCount: Int) {
    MINIMAL("Minimal", 2),
    STANDARD("Balanced", 4),
    HIGH_GLOW("Max HUD", 6)
}

enum class GestureActionType(val label: String) {
    NONE("No action"),
    NEXT_MODULE("Next Module"),
    PREV_MODULE("Previous Module"),
    VOLUME_UP("Volume Up"),
    VOLUME_DOWN("Volume Down"),
    MEDIA_PLAY_PAUSE("Play / Pause Media")
}

data class GestureConfig(
    val enabled: Boolean = false,
    val useFrontCamera: Boolean = true,
    val sensitivity: Float = 0.6f,
    val requireConfirmForSensitive: Boolean = true,
    val swipeLeftAction: GestureActionType = GestureActionType.NEXT_MODULE,
    val swipeRightAction: GestureActionType = GestureActionType.PREV_MODULE,
    val swipeUpAction: GestureActionType = GestureActionType.VOLUME_UP,
    val swipeDownAction: GestureActionType = GestureActionType.VOLUME_DOWN,
    val holdAction: GestureActionType = GestureActionType.MEDIA_PLAY_PAUSE
)

enum class ScannerShape(val label: String) {
    CUBE("Box / Chassis"),
    SPHERE("Sphere / Orb"),
    CYLINDER("Cylinder / Bottle"),
    CONE("Cone / Pyramid"),
    TORUS("Ring / Wheel"),
    OCTAHEDRON("Crystal / Tech Core");

    companion object {
        fun fromObjectName(name: String): ScannerShape {
            val n = name.lowercase()
            return when {
                anyOf(n, "ball", "globe", "apple", "orange", "bulb", "egg", "planet", "sphere", "marble") -> SPHERE
                anyOf(n, "bottle", "cup", "mug", "can", "tube", "glass", "jar", "pen", "cable", "flask", "cylinder", "battery") -> CYLINDER
                anyOf(n, "cone", "pyramid", "mountain", "lamp", "hat", "umbrella", "triangle", "tent") -> CONE
                anyOf(n, "wheel", "ring", "donut", "watch", "clock", "tire", "tape", "headphones", "coil", "arc") -> TORUS
                anyOf(n, "crystal", "gem", "diamond", "drone", "robot", "sensor", "core", "chip", "processor") -> OCTAHEDRON
                else -> CUBE
            }
        }

        private fun anyOf(text: String, vararg keys: String): Boolean = keys.any { text.contains(it) }
    }
}

data class ObjectScanResult(
    val objectName: String,
    val category: String,
    val confidenceLabel: String,
    val summary: String,
    val shape: ScannerShape,
    val timestampMillis: Long = System.currentTimeMillis(),
    val screenXFraction: Float = 0.5f,
    val screenYFraction: Float = 0.45f
)

data class BlueprintNode(
    val id: String,
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
    val kind: String = "MODULE"
)

data class BlueprintEdge(
    val fromId: String,
    val toId: String,
    val label: String = ""
)

data class InventionProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val summary: String,
    val technicalDescription: String,
    val buildPlan: String,
    val components: List<String> = emptyList(),
    val safetyNotes: String = "",
    val nodes: List<BlueprintNode> = emptyList(),
    val edges: List<BlueprintEdge> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

enum class TacticalAlertCategory(val label: String) {
    SECURITY("Security"),
    CONNECTIVITY("Connectivity"),
    BATTERY("Battery & Thermal"),
    SYSTEM("RAM & Storage"),
    REMINDERS("Tasks & Reminders")
}

enum class TacticalAlertSeverity(val label: String) {
    INFO("INFO"),
    WARNING("WARN"),
    CRITICAL("RED ALERT")
}

data class TacticalAlert(
    val id: String = UUID.randomUUID().toString(),
    val category: TacticalAlertCategory,
    val severity: TacticalAlertSeverity,
    val title: String,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val acknowledged: Boolean = false
)

data class AlertPreferences(
    val redAlertModeEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val enabledCategories: Set<TacticalAlertCategory> = TacticalAlertCategory.entries.toSet()
)
