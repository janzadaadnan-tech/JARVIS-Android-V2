package com.jarvis.assistant.futuristic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

/**
 * FRIDAY command module.
 *
 * Commands are sent through the existing JarvisViewModel.submitUserMessage path, so the
 * existing CommandPlanner / executePlan / confirmation / mission history logic does the work.
 * Nothing here runs a separate executor. The progress shown is the real AgentMission state.
 */
@Composable
fun FridayModuleScreen(
    activeMission: AgentMission?,
    missionHistory: List<AgentMission>,
    onSubmitCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = "FRIDAY", color = JarvisCyan, fontSize = 18.sp)
        Text(
            text = "Commands run through the existing JARVIS planner. Sensitive steps still ask for confirmation.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Command") },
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

        if (activeMission != null) {
            MissionBlock(title = "Active mission", mission = activeMission)
        } else {
            Text(text = "No active mission.", color = JarvisTextSecondary, fontSize = 13.sp)
        }

        if (missionHistory.isNotEmpty()) {
            Text(text = "Recent missions", color = JarvisCyan, fontSize = 14.sp)
            missionHistory.forEach { mission ->
                MissionBlock(title = null, mission = mission)
            }
        }
    }
}

@Composable
private fun MissionBlock(title: String?, mission: AgentMission) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title != null) {
            Text(text = title, color = JarvisCyan, fontSize = 14.sp)
        }
        Text(text = mission.rawCommand, color = JarvisTextPrimary, fontSize = 13.sp)
        Text(
            text = "${mission.completedCount}/${mission.totalCount} done · ${mission.failedCount} failed",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )
        mission.steps.forEach { step ->
            Text(
                text = "• ${step.title} — ${step.status.label}",
                color = JarvisTextSecondary,
                fontSize = 12.sp
            )
        }
    }
}
