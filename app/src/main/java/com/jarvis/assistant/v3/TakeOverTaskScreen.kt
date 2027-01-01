package com.jarvis.assistant.v3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

@Composable
fun TakeOverTaskScreen(
    session: TakeOverSession?,
    onStartTask: (String) -> Unit,
    onApproveStep: (String) -> Unit,
    onSkipStep: (String) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    var goalInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("take_over_task_screen")
    ) {
        Text(
            text = "TAKE OVER THIS TASK",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "UNDERSTANDING → PLANNING → APPROVAL → EXECUTION → VERIFICATION → REPORT",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = goalInput,
            onValueChange = { goalInput = it },
            placeholder = { Text("e.g., Research solar inverters, build a website, or open YouTube...") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("take_over_goal_input")
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val g = goalInput.trim()
                if (g.isNotEmpty()) {
                    onStartTask(g)
                    goalInput = ""
                }
            },
            enabled = goalInput.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("take_over_start_button")
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Start Autonomous Task", fontWeight = FontWeight.Bold)
        }

        if (session != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, JarvisCyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.phase.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = JarvisAmber, fontWeight = FontWeight.Bold)
                            Text(session.goal, style = MaterialTheme.typography.titleSmall, color = JarvisTextPrimary)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (session.phase == TakeOverPhase.PAUSED) {
                            OutlinedButton(onClick = onResume, modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = JarvisEmerald)
                                Spacer(Modifier.width(4.dp))
                                Text("Resume", color = JarvisEmerald)
                            }
                        } else if (session.phase != TakeOverPhase.COMPLETED && session.phase != TakeOverPhase.CANCELLED) {
                            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Filled.Pause, contentDescription = null, tint = JarvisAmber)
                                Spacer(Modifier.width(4.dp))
                                Text("Pause", color = JarvisAmber)
                            }
                        }
                        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Filled.Stop, contentDescription = null, tint = JarvisRose)
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel", color = JarvisRose)
                        }
                    }

                    session.steps.forEachIndexed { idx, step ->
                        val color = when (step.status) {
                            TaskStepStatus.DONE -> JarvisEmerald
                            TaskStepStatus.WAITING_APPROVAL -> JarvisAmber
                            TaskStepStatus.FAILED -> JarvisRose
                            TaskStepStatus.RUNNING -> JarvisCyan
                            else -> JarvisTextMuted
                        }
                        Surface(
                            color = color.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (step.status == TaskStepStatus.DONE && step.verified) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = "Verified", tint = JarvisEmerald, modifier = Modifier.size(16.dp))
                                    } else {
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                                    }
                                    Text("${idx + 1}. ${step.title}", style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary, fontWeight = FontWeight.Medium)
                                }
                                Text("Tool: ${step.toolName} • ${step.status.name}${if (step.verified) " • VERIFIED" else ""}", style = MaterialTheme.typography.labelSmall, color = color)
                                if (step.output.isNotBlank()) {
                                    Text(step.output, style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                                }
                                if (step.status == TaskStepStatus.WAITING_APPROVAL) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onApproveStep(step.id) },
                                            colors = ButtonDefaults.buttonColors(containerColor = JarvisEmerald, contentColor = JarvisDeepNavy),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("Approve & Run", fontWeight = FontWeight.Bold) }
                                        OutlinedButton(
                                            onClick = { onSkipStep(step.id) },
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("Skip", color = JarvisTextSecondary) }
                                    }
                                }
                            }
                        }
                    }

                    if (session.report.isNotBlank()) {
                        Surface(
                            color = JarvisDeepNavy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("COMPLETION REPORT", style = MaterialTheme.typography.labelSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(session.report, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
