package com.jarvis.assistant.v3

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisSurfaceOled
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object WebAndCodeChecks {

    fun checkHtmlProject(project: GeneratedWebsiteProject): List<String> {
        val notes = mutableListOf<String>()
        val combined = project.combinedPreviewHtml()
        if (!combined.contains("<title", ignoreCase = true)) notes += "Missing <title> tag."
        if (!combined.contains("viewport", ignoreCase = true)) notes += "Missing mobile viewport meta tag."
        if (combined.contains("eval(", ignoreCase = true)) notes += "Security warning: contains eval()."
        if (combined.contains("innerHTML", ignoreCase = true)) notes += "Review innerHTML usage for XSS safety."
        if (notes.isEmpty()) notes += "Basic HTML/viewport/safety checks passed."
        return notes
    }

    fun checkCodeStatic(language: String, code: String): List<String> {
        val issues = mutableListOf<String>()
        val opens = code.count { it == '{' }
        val closes = code.count { it == '}' }
        if (opens != closes) issues += "Unbalanced braces: $opens '{' vs $closes '}'."
        val parensOpen = code.count { it == '(' }
        val parensClose = code.count { it == ')' }
        if (parensOpen != parensClose) issues += "Unbalanced parentheses: $parensOpen '(' vs $parensClose ')'."
        if (Regex("""(api[_-]?key|secret|password)\s*=\s*["'][A-Za-z0-9_\-]{12,}["']""", RegexOption.IGNORE_CASE).containsMatchIn(code)) {
            issues += "Security alert: possible hardcoded secret detected."
        }
        if (code.contains("Runtime.getRuntime().exec") || code.contains("eval(")) {
            issues += "Security alert: dynamic code/shell execution found."
        }
        if (language.equals("kotlin", true) && code.contains("!!")) {
            issues += "Kotlin style note: non-null assertion '!!' found; consider safe null handling."
        }
        if (code.isBlank()) issues += "No code generated yet."
        if (issues.isEmpty()) issues += "Static syntax & secret-scan checks passed (compile on target runtime to verify)."
        return issues
    }

    fun exportWebsiteZip(context: Context, project: GeneratedWebsiteProject): Result<File> = runCatching {
        val dir = File(context.cacheDir, "v3_exports").apply { mkdirs() }
        val slug = project.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "jarvis_site" }
        val file = File(dir, "$slug.zip")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("index.html"))
            zos.write(project.combinedPreviewHtml().toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            if (project.css.isNotBlank()) {
                zos.putNextEntry(ZipEntry("styles.css"))
                zos.write(project.css.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            if (project.js.isNotBlank()) {
                zos.putNextEntry(ZipEntry("app.js"))
                zos.write(project.js.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        file.writeBytes(baos.toByteArray())
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Export Website ZIP"
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        file
    }

    fun exportCodeText(context: Context, project: CodeLabProject): Result<File> = runCatching {
        val dir = File(context.cacheDir, "v3_exports").apply { mkdirs() }
        val ext = when (project.language.lowercase()) {
            "kotlin" -> "kt"
            "python" -> "py"
            "javascript", "js" -> "js"
            "html" -> "html"
            else -> "txt"
        }
        val slug = project.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "jarvis_code" }
        val file = File(dir, "$slug.$ext")
        file.writeText(project.code)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Export Source File"
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        file
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsiteCreatorScreen(
    project: GeneratedWebsiteProject?,
    isBusy: Boolean,
    error: String?,
    onGenerate: (String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("Modern landing page for an AI robotics startup with dark cyan theme and contact section") }
    var editPrompt by remember { mutableStateOf("") }
    var showPreview by remember { mutableStateOf(true) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Language, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("AI WEBSITE & APP CREATOR", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Describe website or web app") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("web_prompt_input")
        )
        Button(
            enabled = prompt.isNotBlank() && !isBusy,
            onClick = { onGenerate(prompt, null) },
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("web_generate_button")
        ) {
            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = JarvisDeepNavy, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Generate Website", fontWeight = FontWeight.Bold)
        }
        error?.let { Text(it, color = JarvisRose, fontSize = 12.sp) }

        project?.let { site ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { showPreview = !showPreview }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text(if (showPreview) "View Code" else "Live Preview")
                }
                Button(
                    onClick = {
                        exportStatus = WebAndCodeChecks.exportWebsiteZip(context, site).fold(
                            onSuccess = { "Exported ${it.name} (${it.length()} bytes)" },
                            onFailure = { "Export failed: ${it.localizedMessage}" }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export ZIP")
                }
            }
            exportStatus?.let { Text(it, color = JarvisEmerald, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }

            if (showPreview) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.blockNetworkLoads = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        }
                    },
                    update = { wv ->
                        wv.loadDataWithBaseURL(null, site.combinedPreviewHtml(), "text/html", "utf-8", null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(JarvisSurfaceOled)
                        .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(site.combinedPreviewHtml().take(4000), color = JarvisTextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }

            site.checkNotes.forEach { note ->
                Text("• $note", color = if (note.contains("warning", true) || note.contains("Missing", true)) JarvisAmber else JarvisEmerald, fontSize = 11.sp)
            }

            OutlinedTextField(
                value = editPrompt,
                onValueChange = { editPrompt = it },
                label = { Text("Request edit (e.g. add pricing table)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                enabled = editPrompt.isNotBlank() && !isBusy,
                onClick = {
                    val req = editPrompt
                    editPrompt = ""
                    onGenerate(req, site.combinedPreviewHtml())
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Apply Edit")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun CodeLabScreen(
    project: CodeLabProject?,
    isBusy: Boolean,
    error: String?,
    onGenerateCode: (String, String) -> Unit,
    onUpdateProject: (CodeLabProject) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("Write a Kotlin helper to validate email and phone numbers safely") }
    var language by remember { mutableStateOf("Kotlin") }
    var confirmExport by remember { mutableStateOf(false) }
    var exportNote by remember { mutableStateOf<String?>(null) }

    if (confirmExport && project != null) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text("Approve Code Export") },
            text = { Text("Export \"${project.title}\" (${project.language}) after review? Static checks found ${project.staticIssues.size} note(s).") },
            confirmButton = {
                Button(onClick = {
                    confirmExport = false
                    exportNote = WebAndCodeChecks.exportCodeText(context, project).fold(
                        onSuccess = { "Saved & shared ${it.name}" },
                        onFailure = { "Export error: ${it.localizedMessage}" }
                    )
                }) { Text("APPROVE & EXPORT") }
            },
            dismissButton = { TextButton(onClick = { confirmExport = false }) { Text("Cancel") } }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Code, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("SELF-TESTING CODE LAB", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("Kotlin", "Python", "JavaScript", "HTML").forEach { lang ->
                val sel = language == lang
                OutlinedButton(onClick = { language = lang }, modifier = Modifier.height(48.dp)) {
                    Text(lang, color = if (sel) JarvisCyan else JarvisTextSecondary)
                }
            }
        }
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Task / Code prompt") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("codelab_prompt_input")
        )
        Button(
            enabled = prompt.isNotBlank() && !isBusy,
            onClick = { onGenerateCode(language, prompt) },
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("codelab_generate_button")
        ) {
            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = JarvisDeepNavy, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Generate & Static-Test", fontWeight = FontWeight.Bold)
        }
        error?.let { Text(it, color = JarvisRose, fontSize = 12.sp) }

        project?.let { p ->
            OutlinedTextField(
                value = p.code,
                onValueChange = { newCode ->
                    onUpdateProject(p.copy(code = newCode, staticIssues = WebAndCodeChecks.checkCodeStatic(p.language, newCode)))
                },
                label = { Text("Editable Source (${p.language})") },
                minLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(JarvisSurfaceElevated)
                    .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = JarvisEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Static Check & Secret Scan", color = JarvisCyan, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
                p.staticIssues.forEach { issue ->
                    val warn = issue.contains("alert", true) || issue.contains("Unbalanced", true)
                    Text("• $issue", color = if (warn) JarvisRose else JarvisEmerald, fontSize = 11.sp)
                }
            }
            Button(
                onClick = { confirmExport = true },
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Review & Export File", fontWeight = FontWeight.Bold)
            }
            exportNote?.let { Text(it, color = JarvisEmerald, fontSize = 11.sp) }
        }
        Spacer(Modifier.height(24.dp))
    }
}
