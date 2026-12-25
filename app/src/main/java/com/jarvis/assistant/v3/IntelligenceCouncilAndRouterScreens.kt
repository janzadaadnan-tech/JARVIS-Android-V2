package com.jarvis.assistant.v3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
fun CouncilScreen(
    isRunning: Boolean,
    result: CouncilResult?,
    onRunCouncil: (String, List<CouncilRole>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selected by remember {
        mutableStateOf(setOf(CouncilRole.RESEARCH, CouncilRole.REASONING, CouncilRole.ENGINEERING, CouncilRole.VERIFICATION))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("ai_council_screen")
    ) {
        Text("MULTI-AGENT AI COUNCIL", style = MaterialTheme.typography.titleMedium, color = JarvisCyan, fontWeight = FontWeight.Bold)
        Text("Runs specialist AI agents in parallel, highlights disagreements, and delivers one verified synthesis.", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CouncilRole.entries) { role ->
                val active = role in selected
                Surface(
                    color = if (active) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .border(1.dp, if (active) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            selected = if (active && selected.size > 1) selected - role else selected + role
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Text(role.label, style = MaterialTheme.typography.labelMedium, color = if (active) JarvisCyan else JarvisTextSecondary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Ask a complex engineering, coding, or research question…") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("council_query_input")
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { if (query.isNotBlank()) onRunCouncil(query.trim(), selected.toList()) },
            enabled = !isRunning && query.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("council_run_button")
        ) {
            if (isRunning) {
                CircularProgressIndicator(color = JarvisDeepNavy, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Convening ${selected.size} Agents…", fontWeight = FontWeight.Bold)
            } else {
                Text("Convene Council (${selected.size} Agents)", fontWeight = FontWeight.Bold)
            }
        }

        if (result != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = JarvisEmerald.copy(alpha = 0.12f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.2.dp, JarvisEmerald, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("VERIFIED FINAL SYNTHESIS", style = MaterialTheme.typography.labelSmall, color = JarvisEmerald, fontWeight = FontWeight.Bold)
                    Text(result.finalAnswer, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                }
            }
            if (result.disagreements.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = JarvisAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, JarvisAmber, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("DISAGREEMENTS / UNCERTAINTIES", style = MaterialTheme.typography.labelSmall, color = JarvisAmber, fontWeight = FontWeight.Bold)
                        result.disagreements.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            result.opinions.forEach { op ->
                Surface(
                    color = JarvisSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(1.dp, if (op.ok) JarvisSurfaceBorder else JarvisRose, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(op.role.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = if (op.ok) JarvisCyan else JarvisRose, fontWeight = FontWeight.Bold)
                            Text("${op.latencyMs} ms", style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
                        }
                        Text(if (op.ok) op.summary else "Error: ${op.error}", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun ModelRouterScreen(
    providers: List<RouterProviderStatus>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("model_router_screen")
    ) {
        Text("INTELLIGENT AI MODEL ROUTER", style = MaterialTheme.typography.titleMedium, color = JarvisCyan, fontWeight = FontWeight.Bold)
        Text("Live provider readiness, fallback routing, latency & backend secrets audit (zero keys stored in APK).", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onRefresh,
            enabled = !isRefreshing,
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(if (isRefreshing) "Checking Backend…" else "Refresh Live Provider Status", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        providers.forEach { p ->
            val accent = if (p.configured) JarvisEmerald else JarvisAmber
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                            Text(p.domain.label, style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                        }
                        Text(if (p.configured) "ACTIVE" else "NEEDS KEY", style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                    }
                    Text("Primary: ${p.activeProvider} • Fallback: ${p.fallbackProvider} • ${p.averageLatencyMs} ms", style = MaterialTheme.typography.bodySmall, color = JarvisCyan)
                    if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
                }
            }
        }
    }
}

@Composable
fun ScienceEngineScreen(
    isLoading: Boolean,
    report: ScienceReport?,
    onAnalyze: (String) -> Unit
) {
    var topic by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("science_engine_screen")
    ) {
        Text("SCIENTIFIC DISCOVERY ENGINE", style = MaterialTheme.typography.titleMedium, color = JarvisCyan, fontWeight = FontWeight.Bold)
        Text("Distinguishes established evidence from testable hypotheses and outlines experiment protocols.", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it },
            placeholder = { Text("e.g., Solid-state battery dendrite suppression") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { if (topic.isNotBlank()) onAnalyze(topic.trim()) },
            enabled = !isLoading && topic.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(if (isLoading) "Analyzing Evidence…" else "Generate Research Brief", fontWeight = FontWeight.Bold)
        }
        if (report != null) {
            Spacer(Modifier.height(12.dp))
            Surface(color = JarvisSurfaceElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(14.dp))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ESTABLISHED EVIDENCE", style = MaterialTheme.typography.labelSmall, color = JarvisEmerald, fontWeight = FontWeight.Bold)
                    Text(report.evidenceSummary, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                    if (report.hypotheses.isNotEmpty()) {
                        Text("TESTABLE HYPOTHESES (NOT PROVEN FACT)", style = MaterialTheme.typography.labelSmall, color = JarvisAmber, fontWeight = FontWeight.Bold)
                        report.hypotheses.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary) }
                    }
                    if (report.experimentPlan.isNotBlank()) {
                        Text("EXPERIMENT PLAN", style = MaterialTheme.typography.labelSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
                        Text(report.experimentPlan, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                    }
                    if (report.sources.isNotEmpty()) {
                        Text("SOURCES / REFERENCES", style = MaterialTheme.typography.labelSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
                        report.sources.forEach { Text("• $it", style = MaterialTheme.typography.labelSmall, color = JarvisTextSecondary) }
                    }
                }
            }
        }
    }
}

@Composable
fun WhatIfEngineScreen(
    isLoading: Boolean,
    report: WhatIfReport?,
    onAnalyze: (String) -> Unit
) {
    var scenario by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("what_if_engine_screen")
    ) {
        Text("WHAT-IF INTELLIGENCE ENGINE", style = MaterialTheme.typography.titleMedium, color = JarvisCyan, fontWeight = FontWeight.Bold)
        Text("Compare scenarios, benefits, risks, and estimated costs with explicit assumptions & uncertainty.", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = scenario,
            onValueChange = { scenario = it },
            placeholder = { Text("e.g., 5kW solar vs diesel generator for a home workshop") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { if (scenario.isNotBlank()) onAnalyze(scenario.trim()) },
            enabled = !isLoading && scenario.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(if (isLoading) "Modeling Scenarios…" else "Compare Scenarios", fontWeight = FontWeight.Bold)
        }
        if (report != null) {
            Spacer(Modifier.height(12.dp))
            report.options.forEach { opt ->
                Surface(color = JarvisSurfaceElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(14.dp))) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(opt.name, style = MaterialTheme.typography.titleSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
                            Text(opt.estimatedCost, style = MaterialTheme.typography.labelSmall, color = JarvisAmber)
                        }
                        if (opt.outcome.isNotBlank()) Text("Outcome: ${opt.outcome}", style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                        if (opt.benefits.isNotBlank()) Text("Pros: ${opt.benefits}", style = MaterialTheme.typography.bodySmall, color = JarvisEmerald)
                        if (opt.risks.isNotBlank()) Text("Risks: ${opt.risks}", style = MaterialTheme.typography.bodySmall, color = JarvisRose)
                    }
                }
            }
            Text("Assumptions: ${report.assumptions}", style = MaterialTheme.typography.labelSmall, color = JarvisTextSecondary)
            Spacer(Modifier.height(4.dp))
            Text("Uncertainty: ${report.uncertaintyNote}", style = MaterialTheme.typography.labelSmall, color = JarvisAmber)
        }
    }
}
