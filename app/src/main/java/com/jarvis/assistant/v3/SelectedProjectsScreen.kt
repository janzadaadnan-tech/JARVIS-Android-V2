package com.jarvis.assistant.v3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class ProjectAction(val key: String, val title: String, val description: String)

@Composable
fun SelectedProjectsScreen(result: String?, isBusy: Boolean, onRunProject: (String, String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val projects = listOf(
        ProjectAction("INFINITY_MIND", "Project Infinity Mind", "Multi-agent reasoning and evidence comparison."),
        ProjectAction("PHOENIX_PROTOCOL", "Project Phoenix Protocol", "Diagnostics and human-approved repair proposals."),
        ProjectAction("MULTIVERSE", "Project Multiverse", "Compare scenarios, costs, risks and outcomes."),
        ProjectAction("INTENT_ZERO", "Project Intent Zero", "Interpret ambiguous commands and identify missing details."),
        ProjectAction("ATOMFORGE", "Project AtomForge", "Engineering concepts, components, feasibility and cost."),
        ProjectAction("WORLD_DECODER", "Project World Decoder", "Live research and source-backed intelligence."),
        ProjectAction("QUANTUM_LENS", "Project Quantum Lens", "Classical optimization and trade-offs."),
        ProjectAction("GODFORGE", "Project GodForge", "Software architecture and code proposals requiring approval."),
        ProjectAction("UNIVERSAL_PHONE_COMMAND", "Project Universal Phone Command", "Prioritized phone workflows and confirmation gates.")
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("NINE SELECTED AI PROJECTS")
        Text("Gemini-powered workflows and live research. Plans and proposals are not reported as executed actions.")
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Enter goal, problem or command") }, minLines = 2)
        projects.forEach { project ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(project.title)
                    Text(project.description)
                    Button({ onRunProject(project.key, query) }, enabled = !isBusy && query.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text("Run " + project.title.removePrefix("Project "))
                    }
                }
            }
        }
        if (isBusy) {
            CircularProgressIndicator()
            Text("JARVIS is running the selected workflow…")
        }
        if (!result.isNullOrBlank()) Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) { Text("PROJECT RESULT"); Text(result) }
        }
    }
}
