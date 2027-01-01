package com.jarvis.assistant.futuristic

import android.content.Intent
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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

/**
 * AI Invention Studio (Feature 10):
 * Prompt-driven engineering blueprint generator powered by live Worker /chat,
 * interactive schematic diagram Canvas, and local project save / reopen / edit / delete / share.
 */
@Composable
fun InventionStudioScreen(
    projects: List<InventionProject>,
    isGenerating: Boolean,
    errorText: String?,
    onGenerate: (String) -> Unit,
    onUpdateProject: (InventionProject) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var selectedId by remember(projects) { mutableStateOf(projects.firstOrNull()?.id) }
    var editingProject by remember { mutableStateOf<InventionProject?>(null) }

    val activeProject = projects.firstOrNull { it.id == selectedId } ?: projects.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("invention_studio_screen")
    ) {
        Text(
            text = "AI INVENTION STUDIO",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Describe any device or prototype. JARVIS drafts specs, BOM, build plan, safety notes & blueprint schematic.",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            placeholder = { Text("e.g., Solar-powered smart greenhouse monitor with ESP32") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = JarvisCyan,
                unfocusedBorderColor = JarvisSurfaceBorder,
                focusedTextColor = JarvisTextPrimary,
                unfocusedTextColor = JarvisTextPrimary
            ),
            shape = RoundedCornerShape(14.dp),
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("invention_prompt_input")
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val trimmed = prompt.trim()
                if (trimmed.isNotEmpty()) {
                    onGenerate(trimmed)
                    prompt = ""
                }
            },
            enabled = !isGenerating && prompt.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("invention_generate_button")
        ) {
            if (isGenerating) {
                CircularProgressIndicator(color = JarvisDeepNavy, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Drafting Blueprint…", fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Generate Blueprint", fontWeight = FontWeight.Bold)
            }
        }

        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(errorText, style = MaterialTheme.typography.bodySmall, color = JarvisRose)
        }

        if (projects.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Saved Blueprints (${projects.size})", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(projects, key = { it.id }) { proj ->
                    val selected = proj.id == activeProject?.id
                    Surface(
                        color = if (selected) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .border(1.dp, if (selected) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedId = proj.id }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = proj.title.take(24),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) JarvisCyan else JarvisTextSecondary
                        )
                    }
                }
            }
        }

        if (activeProject != null) {
            Spacer(Modifier.height(12.dp))
            // Interactive Engineering Blueprint Schematic
            BlueprintSchematicCanvas(project = activeProject)

            Spacer(Modifier.height(12.dp))
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = activeProject.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = JarvisCyan,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { editingProject = activeProject }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit project", tint = JarvisCyan)
                        }
                        IconButton(onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, activeProject.title)
                                putExtra(Intent.EXTRA_TEXT, InventionRepository.formatForExport(activeProject))
                            }
                            runCatching { context.startActivity(Intent.createChooser(share, "Export Blueprint")) }
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Export blueprint", tint = JarvisEmerald)
                        }
                        IconButton(onClick = { onDeleteProject(activeProject.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete project", tint = JarvisRose)
                        }
                    }

                    Text("Summary", style = MaterialTheme.typography.labelMedium, color = JarvisAmber)
                    Text(activeProject.summary, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)

                    Text("Technical Description", style = MaterialTheme.typography.labelMedium, color = JarvisAmber)
                    Text(activeProject.technicalDescription, style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)

                    if (activeProject.components.isNotEmpty()) {
                        Text("Components / BOM", style = MaterialTheme.typography.labelMedium, color = JarvisAmber)
                        activeProject.components.forEach { c ->
                            Text("• $c", style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                        }
                    }

                    Text("Build Plan", style = MaterialTheme.typography.labelMedium, color = JarvisAmber)
                    Text(activeProject.buildPlan, style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)

                    if (activeProject.safetyNotes.isNotBlank()) {
                        Text("Safety Notes", style = MaterialTheme.typography.labelMedium, color = JarvisRose)
                        Text(activeProject.safetyNotes, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Transparency note: blueprints use live Gemini / Worker /chat engineering specs + vector CAD block diagrams. Photorealistic AI image rendering requires a separate image-generation backend endpoint.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }

    editingProject?.let { proj ->
        var editTitle by remember(proj.id) { mutableStateOf(proj.title) }
        var editSummary by remember(proj.id) { mutableStateOf(proj.summary) }
        var editPlan by remember(proj.id) { mutableStateOf(proj.buildPlan) }
        AlertDialog(
            onDismissRequest = { editingProject = null },
            title = { Text("Edit Blueprint", color = JarvisTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editTitle, onValueChange = { editTitle = it }, label = { Text("Title") })
                    OutlinedTextField(value = editSummary, onValueChange = { editSummary = it }, label = { Text("Summary") }, maxLines = 3)
                    OutlinedTextField(value = editPlan, onValueChange = { editPlan = it }, label = { Text("Build Plan") }, maxLines = 4)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateProject(
                        proj.copy(
                            title = editTitle.ifBlank { proj.title },
                            summary = editSummary,
                            buildPlan = editPlan,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                    editingProject = null
                }) { Text("Save", color = JarvisCyan, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { editingProject = null }) { Text("Cancel", color = JarvisTextMuted) }
            },
            containerColor = JarvisSurfaceElevated
        )
    }
}

@Composable
private fun BlueprintSchematicCanvas(project: InventionProject) {
    Surface(
        color = Color(0xFF041326),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .border(1.2.dp, JarvisCyan.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Engineering grid background
                val step = 20.dp.toPx()
                var x = 0f
                while (x <= size.width) {
                    drawLine(JarvisCyan.copy(alpha = 0.08f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(JarvisCyan.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }

                val nodeMap = project.nodes.associateBy { it.id }
                // Draw edges
                project.edges.forEach { edge ->
                    val a = nodeMap[edge.fromId] ?: return@forEach
                    val b = nodeMap[edge.toId] ?: return@forEach
                    val p1 = Offset(a.xFraction * size.width, a.yFraction * size.height)
                    val p2 = Offset(b.xFraction * size.width, b.yFraction * size.height)
                    val midX = (p1.x + p2.x) / 2f
                    drawLine(JarvisCyan.copy(alpha = 0.72f), p1, Offset(midX, p1.y), strokeWidth = 1.8.dp.toPx())
                    drawLine(JarvisCyan.copy(alpha = 0.72f), Offset(midX, p1.y), Offset(midX, p2.y), strokeWidth = 1.8.dp.toPx())
                    drawLine(JarvisCyan.copy(alpha = 0.72f), Offset(midX, p2.y), p2, strokeWidth = 1.8.dp.toPx())
                }

                // Draw node frames
                val bw = 88.dp.toPx()
                val bh = 38.dp.toPx()
                project.nodes.forEach { n ->
                    val cx = n.xFraction * size.width
                    val cy = n.yFraction * size.height
                    drawRoundRect(
                        color = Color(0xDD062040),
                        topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    drawRoundRect(
                        color = if (n.kind == "CORE") JarvisAmber else JarvisCyan,
                        topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            // Crisp Compose text overlays for blueprint labels
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxW = maxWidth
                val maxH = maxHeight
                project.nodes.forEach { n ->
                    val xDp = (maxW * n.xFraction) - 42.dp
                    val yDp = (maxH * n.yFraction) - 10.dp
                    Text(
                        text = n.label.take(12),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (n.kind == "CORE") JarvisAmber else Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(start = xDp.coerceAtLeast(4.dp), top = yDp.coerceAtLeast(4.dp))
                    )
                }
            }

            Text(
                text = "BLUEPRINT SCHEMATIC • REV 1.0",
                style = MaterialTheme.typography.labelSmall,
                color = JarvisCyan.copy(alpha = 0.7f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }
    }
}
