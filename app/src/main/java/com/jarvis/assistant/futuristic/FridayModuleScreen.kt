package com.jarvis.assistant.futuristic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.agent.AgentMission
import com.jarvis.assistant.agent.MissionStepStatus
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

/**
 * FRIDAY Mission Control.
 *
 * Commands are sent through the existing JarvisViewModel.submitUserMessage path, which uses the
 * existing CommandPlanner, executePlan, confirmation dialogs and mission history. This screen only
 * shows real mission state and sends Continue / Skip / Cancel to the ViewModel.
 *
 * Planning is rule-based on the phone (CommandPlanner). AI-generated plans are not connected here.
 */
@Composable
fun FridayModuleScreen(
    activeMission: AgentMission?,
    missionHistory: List<AgentMission>,
    missionAwaitingApproval: Boolean,
    onSubmitCommand: (String) -> Unit,
    onContinueMission: () -> Unit,
    onSkipMissionStep: () -> Unit,
    onCancelMission: () -> Unit,
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    val running = activeMission != null && !activeMission.isFinished

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = "FRIDAY · MISSION CONTROL", color = JarvisCyan, fontSize = 18.sp)
        Text(
            text = "Say a mission in plain words, e.g. \"prepare my morning routine\" or \"torch on karo aur YouTube par song chalao\". Sensitive steps wait for your approval.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        // Active mission status
        Text(text = "Active mission", color = JarvisCyan, fontSize = 14.sp)
        when {
            running && missionAwaitingApproval -> Text(
                text = "Waiting for your approval: Continue, Skip this step, or Cancel mission.",
                color = JarvisRose,
                fontSize = 13.sp
            )
            running -> Text(text = "Running", color = JarvisTextPrimary, fontSize = 13.sp)
            activeMission != null -> Text(text = "Finished", color = JarvisTextSecondary, fontSize = 13.sp)
            else -> Text(text = "No active mission.", color = JarvisTextSecondary, fontSize = 13.sp)
        }

        if (activeMission != null) {
            MissionProgress(activeMission)
            MissionTimeline(activeMission)
        }

        // Mission controls (enabled only when they make sense)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onContinueMission, enabled = running && missionAwaitingApproval) {
                Text("Continue")
            }
            OutlinedButton(onClick = onSkipMissionStep, enabled = running) {
                Text("Skip this step")
            }
            OutlinedButton(onClick = onCancelMission, enabled = running) {
                Text("Cancel mission")
            }
        }

        // Intelligent conversation / command input
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Mission or command") },
            singleLine = true
        )
        Button(
            onClick = {
                val text = input.trim()
                if (text.isNotEmpty()) {
                    onSubmitCommand(text)
                    input = ""
                }
            },
            enabled = input.isNotBlank()
        ) {
            Text("Run")
        }

        // Session history (kept for this app session, up to 10 missions)
        if (missionHistory.isNotEmpty()) {
            Text(text = "Recent missions", color = JarvisCyan, fontSize = 14.sp)
            missionHistory.forEach { mission ->
                MissionSummary(mission)
            }
        }
    }
}

@Composable
private fun MissionProgress(mission: AgentMission) {
    val total = mission.totalCount.coerceAtLeast(1)
    val finished = mission.completedCount + mission.failedCount +
        mission.steps.count { it.status == MissionStepStatus.SKIPPED }
    val fraction = (finished.toFloat() / total).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${mission.rawCommand}",
            color = JarvisTextPrimary,
            fontSize = 13.sp
        )
        Text(
            text = "Progress: $finished of $total steps finished · ${mission.completedCount} done · ${mission.failedCount} failed",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(JarvisSurfaceBorder)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .background(JarvisCyan)
            )
        }
    }
}

@Composable
private fun MissionTimeline(mission: AgentMission) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        mission.steps.forEach { step ->
            Text(
                text = "${statusMarker(step.status)}  ${step.title} — ${step.status.label}",
                color = if (step.status == MissionStepStatus.FAILED) JarvisRose else JarvisTextSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun MissionSummary(mission: AgentMission) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = mission.rawCommand, color = JarvisTextPrimary, fontSize = 13.sp)
        Text(
            text = "${mission.completedCount} done · ${mission.failedCount} failed · " +
                "${mission.steps.count { it.status == MissionStepStatus.SKIPPED }} skipped",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )
    }
}

private fun statusMarker(status: MissionStepStatus): String = when (status) {
    MissionStepStatus.COMPLETED -> "✓"
    MissionStepStatus.FAILED -> "✗"
    MissionStepStatus.RUNNING -> "→"
    MissionStepStatus.AWAITING_CONFIRMATION -> "?"
    MissionStepStatus.SKIPPED -> "–"
    MissionStepStatus.PENDING -> "○"
}
