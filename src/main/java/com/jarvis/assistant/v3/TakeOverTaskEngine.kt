package com.jarvis.assistant.v3

/**
 * Autonomous task decomposition and safety-gated planning engine for
 * Module 12 ("JARVIS, TAKE OVER THIS TASK").
 * Enforces explicit approval before sensitive actions (messaging, deleting, publishing, purchases).
 */
object TakeOverTaskEngine {

    private val SENSITIVE_KEYWORDS = listOf(
        "send", "bhejo", "message", "whatsapp", "sms", "call", "email",
        "delete", "remove", "clear", "wipe", "format",
        "buy", "purchase", "pay", "order", "transfer",
        "publish", "deploy", "push", "upload", "post"
    )

    fun requiresApproval(stepText: String): Boolean {
        val lower = stepText.lowercase()
        return SENSITIVE_KEYWORDS.any { lower.contains(it) }
    }

    fun buildExecutionPlan(goal: String): TakeOverSession {
        val g = goal.trim()
        val lower = g.lowercase()
        val steps = mutableListOf<TakeOverStep>()

        steps += TakeOverStep(
            title = "Analyze target outcome & constraints",
            toolName = "reasoning-planner",
            requiresApproval = false
        )

        when {
            lower.contains("website") || lower.contains("web site") || lower.contains("app") -> {
                steps += TakeOverStep(title = "Generate responsive HTML/CSS/JS project", toolName = "website-creator")
                steps += TakeOverStep(title = "Validate code structure & links", toolName = "code-lab-checker")
                steps += TakeOverStep(title = "Save & prepare project export (approval before publishing)", toolName = "project-export", requiresApproval = true)
            }
            lower.contains("research") || lower.contains("compare") || lower.contains("report") -> {
                steps += TakeOverStep(title = "Run live web & RSS intelligence gathering", toolName = "intel-search")
                steps += TakeOverStep(title = "Synthesize Multi-Agent Council verification", toolName = "ai-council")
                steps += TakeOverStep(title = "Compile verified brief with citations", toolName = "report-builder")
            }
            lower.contains("3d") || lower.contains("stl") || lower.contains("3mf") || lower.contains("cad") -> {
                steps += TakeOverStep(title = "Compute parametric dimensions & geometry", toolName = "cad-workshop")
                steps += TakeOverStep(title = "Generate manifold triangle mesh & check watertightness", toolName = "mesh-validator")
                steps += TakeOverStep(title = "Export STL / 3MF printable files", toolName = "file-export")
            }
            lower.contains("image") || lower.contains("photo") -> {
                steps += TakeOverStep(title = "Check backend image provider availability", toolName = "model-router")
                steps += TakeOverStep(title = "Generate or edit image via /v3/image", toolName = "image-studio")
                steps += TakeOverStep(title = "Verify output bytes before saving/sharing", toolName = "verifier")
            }
            lower.contains("video") -> {
                steps += TakeOverStep(title = "Draft script, storyboard & subtitles", toolName = "video-studio")
                steps += TakeOverStep(title = "Request real video render (if API configured)", toolName = "video-provider", requiresApproval = true)
                steps += TakeOverStep(title = "Verify media output or deliver storyboard", toolName = "verifier")
            }
            lower.contains("youtube") || lower.contains("settings") || lower.contains("whatsapp") || lower.contains("open") -> {
                steps += TakeOverStep(title = "Parse multilingual device intent", toolName = "universal-voice-parser")
                steps += TakeOverStep(
                    title = "Execute Android action: $g",
                    toolName = "phone-control",
                    requiresApproval = requiresApproval(g)
                )
                steps += TakeOverStep(title = "Confirm actual Android intent launch result", toolName = "verifier")
            }
            else -> {
                steps += TakeOverStep(title = "Select best available specialist agent", toolName = "model-router")
                steps += TakeOverStep(title = "Execute AI reasoning & task breakdown", toolName = "ai-council")
                steps += TakeOverStep(title = "Verify output accuracy & report gaps", toolName = "verifier")
            }
        }

        return TakeOverSession(
            goal = g,
            phase = TakeOverPhase.PLANNING,
            steps = steps
        )
    }

    fun completionPhase(session: TakeOverSession): TakeOverPhase {
        val hasFailureOrUnverifiedWork = session.steps.any { step ->
            step.status == TaskStepStatus.FAILED ||
                (step.status == TaskStepStatus.DONE && !step.verified)
        }
        return if (hasFailureOrUnverifiedWork) TakeOverPhase.PARTIAL else TakeOverPhase.COMPLETED
    }

    fun buildCompletionReport(session: TakeOverSession): String {
        val done = session.steps.count { it.status == TaskStepStatus.DONE && it.verified }
        val failed = session.steps.count { it.status == TaskStepStatus.FAILED }
        val skipped = session.steps.count { it.status == TaskStepStatus.SKIPPED }
        val pending = session.steps.count { it.status == TaskStepStatus.PENDING || it.status == TaskStepStatus.WAITING_APPROVAL }
        return buildString {
            appendLine("Goal: ${session.goal}")
            appendLine("Status: ${session.phase.label}")
            appendLine("Verified done: $done/${session.steps.size} • Failed: $failed • Skipped: $skipped • Remaining: $pending")
            session.steps.forEachIndexed { idx, s ->
                val mark = when (s.status) {
                    TaskStepStatus.DONE -> if (s.verified) "✓" else "!"
                    TaskStepStatus.FAILED -> "✕"
                    TaskStepStatus.SKIPPED -> "–"
                    TaskStepStatus.WAITING_APPROVAL -> "⏸"
                    TaskStepStatus.RUNNING -> "…"
                    TaskStepStatus.PENDING -> "○"
                }
                appendLine("$mark ${idx + 1}. ${s.title} (${s.toolName})${if (s.output.isNotBlank()) " — ${s.output}" else ""}")
            }
        }.trim()
    }
}
