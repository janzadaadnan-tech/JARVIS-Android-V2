package com.jarvis.assistant.v3

import java.util.UUID

/**
 * All V3 Master AI Evolution modules exposed inside the unified V3 Studio Sheet
 * (without duplicating or removing existing tabs, Command Center, or Iron Man Suite).
 */
enum class V3Module(val label: String, val shortTitle: String, val number: Int) {
    TAKE_OVER("Take Over Task", "TASK", 12),
    SCREEN_INTEL("Screen Intel", "SCREEN", 13),
    COUNCIL("AI Council", "COUNCIL", 1),
    MODEL_ROUTER("Model Router", "ROUTER", 9),
    DIGITAL_TWIN("Digital Twin", "TWIN", 2),
    ROBOTICS("Robotics Control", "ROBOT", 3),
    WORKSHOP("CAD Workshop", "CAD", 4),
    PHOTO_TO_3D("Photo to 3D", "3D", 15),
    IMAGE_STUDIO("Image Studio", "IMG", 14),
    VIDEO_STUDIO("Video Studio", "VIDEO", 5),
    WEBSITE_CREATOR("Web Creator", "WEB", 16),
    CODE_LAB("Code Lab", "CODE", 6),
    SCIENCE("Science Engine", "SCI", 7),
    WHAT_IF("What-If Engine", "WHATIF", 10),
    AUDIO_INTEL("Audio Intel", "AUDIO", 8),
    FEMALE_AVATAR("Female Avatar", "AVA", 18),
    SELECTED_PROJECTS("Nine Project Intelligence Suite", "9 PROJECTS", 19)
}

// --- Module 1: Multi-Agent Intelligence Council ---
enum class CouncilRole(val label: String, val focus: String) {
    RESEARCH("Research", "Factual evidence, citations & current context"),
    REASONING("Reasoning", "Step-by-step logic, tradeoffs & edge cases"),
    CODING("Coding", "Implementation quality, APIs & maintainability"),
    ENGINEERING("Engineering", "Systems design, constraints & feasibility"),
    VISION("Vision", "Visual/UI structure & spatial cues"),
    VERIFICATION("Verification", "Fact-checking, risks & disagreement detection"),
    PLANNING("Planning", "Ordered action steps & dependencies")
}

data class AgentOpinion(
    val role: CouncilRole,
    val summary: String,
    val keyPoints: List<String> = emptyList(),
    val provider: String = "worker",
    val latencyMs: Long = 0L,
    val ok: Boolean = true,
    val error: String? = null
)

data class CouncilResult(
    val query: String,
    val opinions: List<AgentOpinion>,
    val disagreements: List<String>,
    val finalAnswer: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

// --- Module 9: Intelligent AI Model Router ---
enum class ModelTaskDomain(val label: String) {
    REASONING("Reasoning"),
    CODING("Coding"),
    VISION("Vision"),
    VOICE("Voice"),
    IMAGE_GEN("Image Generation"),
    VIDEO_GEN("Video Generation"),
    RESEARCH("Research")
}

data class RouterProviderStatus(
    val domain: ModelTaskDomain,
    val activeProvider: String,
    val fallbackProvider: String,
    val configured: Boolean,
    val averageLatencyMs: Long = 0L,
    val requestCount: Int = 0,
    val errorCount: Int = 0,
    val note: String = ""
)

// --- Module 12: Take Over This Task ---
enum class TakeOverPhase(val label: String) {
    IDLE("Ready"),
    UNDERSTANDING("Understanding"),
    PLANNING("Planning"),
    TOOL_SELECTION("Tool Selection"),
    APPROVAL("Awaiting Approval"),
    EXECUTION("Executing"),
    MONITORING("Monitoring"),
    VERIFICATION("Verifying"),
    COMPLETED("Completed"),
    PARTIAL("Partial / Needs Input"),
    PAUSED("Paused"),
    CANCELLED("Cancelled"),
    FAILED("Failed")
}

enum class TaskStepStatus {
    PENDING, WAITING_APPROVAL, RUNNING, DONE, SKIPPED, FAILED
}

data class TakeOverStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val toolName: String,
    val requiresApproval: Boolean = false,
    val status: TaskStepStatus = TaskStepStatus.PENDING,
    val output: String = "",
    val verified: Boolean = false
)

data class TakeOverSession(
    val id: String = UUID.randomUUID().toString(),
    val goal: String,
    val phase: TakeOverPhase = TakeOverPhase.IDLE,
    val steps: List<TakeOverStep> = emptyList(),
    val report: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

// --- Module 2: Digital Twin Simulator ---
enum class TwinTemplate(val label: String, val unit: String) {
    DC_MOTOR("DC Motor / Actuator", "W"),
    BATTERY_PACK("Li-Ion Battery Pack", "Wh"),
    SOLAR_MICROGRID("Solar Microgrid", "W"),
    THERMAL_ENCLOSURE("Thermal Enclosure", "°C")
}

data class DigitalTwinParams(
    val template: TwinTemplate = TwinTemplate.DC_MOTOR,
    val lengthMm: Float = 120f,
    val widthMm: Float = 80f,
    val heightMm: Float = 60f,
    val inputVoltageV: Float = 12f,
    val loadCurrentA: Float = 2.5f,
    val ambientTempC: Float = 25f
)

data class DigitalTwinResult(
    val summary: String,
    val primaryMetricLabel: String,
    val primaryMetricValue: String,
    val estimatedTempC: Float,
    val efficiencyPercent: Float,
    val failureRisks: List<String>,
    val isSimulatedEstimate: Boolean = true
)

// --- Module 3: Robotics Command System ---
enum class RobotAdapterType(val label: String) {
    HTTP_WEBHOOK("HTTPS Endpoint (ESP32 / Pi)"),
    MQTT_BRIDGE("MQTT Bridge (via HTTPS Gateway)"),
    ROS_REST("ROS2 REST Bridge")
}

data class RobotDevice(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val adapter: RobotAdapterType,
    val endpointUrl: String,
    val connected: Boolean = false,
    val lastStatus: String = "Not checked",
    val lastLatencyMs: Long = 0L
)

// --- Module 4 & 15: Real 3D Mesh / CAD / STL & 3MF ---
data class Vec3f(val x: Float, val y: Float, val z: Float)

data class Triangle3D(val a: Vec3f, val b: Vec3f, val c: Vec3f)

data class Mesh3D(
    val name: String,
    val triangles: List<Triangle3D>,
    val widthMm: Float,
    val depthMm: Float,
    val heightMm: Float,
    val estimatedWallMm: Float,
    val isWatertight: Boolean,
    val sourceLabel: String,
    val printNotes: String
)

// --- Module 14: Image Generation & Editing ---
data class GeneratedImageResult(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val style: String,
    val aspectRatio: String,
    val mimeType: String,
    val imageBytes: ByteArray?,
    val provider: String,
    val error: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

// --- Module 5: AI Video Production Studio ---
data class VideoProjectResult(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val script: String,
    val storyboard: List<String>,
    val subtitles: String,
    val voiceoverNotes: String,
    val editingInstructions: String,
    val videoUrl: String? = null,
    val provider: String = "gemini-storyboard",
    val videoRenderNote: String = ""
)

// --- Module 16: AI Website & App Creator ---
data class GeneratedWebsiteProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val html: String,
    val css: String,
    val js: String,
    val checkNotes: List<String> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun combinedPreviewHtml(): String = buildString {
        if (html.contains("<html", ignoreCase = true)) {
            append(html)
        } else {
            append("<!DOCTYPE html><html><head><meta charset='utf-8'>")
            append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
            append("<style>").append(css).append("</style></head><body>")
            append(html)
            append("<script>").append(js).append("</script></body></html>")
        }
    }
}

// --- Module 6: Self-Testing Code Lab ---
data class CodeLabProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val language: String,
    val code: String,
    val testReport: String = "",
    val staticIssues: List<String> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

// --- Module 7: Scientific Discovery Engine ---
data class ScienceReport(
    val query: String,
    val evidenceSummary: String,
    val hypotheses: List<String>,
    val experimentPlan: String,
    val sources: List<String>
)

// --- Module 10: What-If Intelligence Engine ---
data class WhatIfOption(
    val name: String,
    val outcome: String,
    val benefits: String,
    val risks: String,
    val estimatedCost: String
)

data class WhatIfReport(
    val scenario: String,
    val options: List<WhatIfOption>,
    val assumptions: String,
    val uncertaintyNote: String
)

// --- Module 8: Environmental Audio Intelligence ---
data class AudioEventAlert(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val peakDbApprox: Float,
    val detail: String,
    val timestampMillis: Long = System.currentTimeMillis()
)
