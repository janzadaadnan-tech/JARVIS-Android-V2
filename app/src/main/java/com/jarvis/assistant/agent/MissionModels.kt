package com.jarvis.assistant.agent

import com.jarvis.assistant.domain.PlannedStep
import java.util.UUID

enum class MissionStepStatus(val label: String) {
    PENDING("Pending"),
    RUNNING("Running"),
    AWAITING_CONFIRMATION("Confirm"),
    COMPLETED("Done"),
    FAILED("Failed"),
    SKIPPED("Skipped")
}

data class MissionStep(
    val id: String = UUID.randomUUID().toString(),
    val index: Int,
    val title: String,
    val status: MissionStepStatus = MissionStepStatus.PENDING,
    val detail: String = "",
    val dependsOnIndex: Int? = null
)

data class AgentMission(
    val id: String = UUID.randomUUID().toString(),
    val rawCommand: String,
    val steps: List<MissionStep>,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val completedAtMillis: Long? = null
) {
    val completedCount: Int get() = steps.count { it.status == MissionStepStatus.COMPLETED }
    val failedCount: Int get() = steps.count { it.status == MissionStepStatus.FAILED }
    val awaitingConfirmationCount: Int get() = steps.count { it.status == MissionStepStatus.AWAITING_CONFIRMATION }
    val totalCount: Int get() = steps.size
    val isFinished: Boolean
        get() = steps.isNotEmpty() && steps.all {
            it.status == MissionStepStatus.COMPLETED ||
                it.status == MissionStepStatus.FAILED ||
                it.status == MissionStepStatus.SKIPPED
        }
    val progressFraction: Float
        get() {
            if (steps.isEmpty()) return 0f
            val settled = steps.count {
                it.status == MissionStepStatus.COMPLETED ||
                    it.status == MissionStepStatus.FAILED ||
                    it.status == MissionStepStatus.SKIPPED
            }
            return (settled.toFloat() / steps.size.toFloat()).coerceIn(0f, 1f)
        }
}

object MissionControlEngine {

    fun createMission(rawCommand: String, plannedSteps: List<PlannedStep>): AgentMission {
        val missionSteps = plannedSteps.mapIndexed { idx, step ->
            MissionStep(
                index = idx,
                title = step.text.trim().ifEmpty { "Step ${idx + 1}" },
                status = MissionStepStatus.PENDING,
                dependsOnIndex = if (idx > 0) idx - 1 else null
            )
        }
        return AgentMission(
            rawCommand = rawCommand.trim(),
            steps = missionSteps
        )
    }

    fun updateStep(
        mission: AgentMission,
        index: Int,
        status: MissionStepStatus,
        detail: String = ""
    ): AgentMission {
        val updatedSteps = mission.steps.map { step ->
            if (step.index == index) {
                step.copy(status = status, detail = detail.ifBlank { step.detail })
            } else {
                step
            }
        }
        val intermediate = mission.copy(steps = updatedSteps)
        return if (intermediate.isFinished) {
            intermediate.copy(completedAtMillis = System.currentTimeMillis())
        } else {
            intermediate
        }
    }

    fun formatSummary(mission: AgentMission): String = buildString {
        append("Mission report (${mission.completedCount}/${mission.totalCount} done")
        if (mission.awaitingConfirmationCount > 0) {
            append(", ${mission.awaitingConfirmationCount} awaiting confirmation")
        }
        if (mission.failedCount > 0) {
            append(", ${mission.failedCount} failed")
        }
        append("):")
        mission.steps.forEach { step ->
            val icon = when (step.status) {
                MissionStepStatus.COMPLETED -> "✓"
                MissionStepStatus.FAILED -> "✕"
                MissionStepStatus.AWAITING_CONFIRMATION -> "?"
                MissionStepStatus.SKIPPED -> "—"
                MissionStepStatus.RUNNING -> "…"
                MissionStepStatus.PENDING -> "○"
            }
            append("\n$icon ${step.title}")
            if (step.detail.isNotBlank()) append(" — ${step.detail}")
        }
    }
}
