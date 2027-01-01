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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

/**
 * Module 13: Explicit-Consent Screen Intelligence.
 * Never monitors continuously or silently uploads screens. Users explicitly activate capture
 * per request and can open Android Accessibility settings if desired.
 */
@Composable
fun ScreenIntelligenceScreen(
    screenIntelEnabled: Boolean,
    isAnalyzing: Boolean,
    lastSummary: String?,
    onToggleEnabled: (Boolean) -> Unit,
    onAnalyzeCurrentScreen: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    var question by remember { mutableStateOf("Meri screen par kya likha hai aur mujhe next kya karna chahiye?") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("screen_intelligence_screen")
    ) {
        Text(
            text = "SCREEN INTELLIGENCE",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Explicit one-shot screen understanding with privacy indicator. Never bypasses protected screens or login fields.",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(10.dp))

        // Privacy indicator banner
        Surface(
            color = if (screenIntelEnabled) JarvisEmerald.copy(alpha = 0.14f) else JarvisSurfaceElevated,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.2.dp, if (screenIntelEnabled) JarvisEmerald else JarvisSurfaceBorder, RoundedCornerShape(14.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (screenIntelEnabled) JarvisEmerald else JarvisTextMuted)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (screenIntelEnabled) "ON-DEMAND ARMED" else "OFF (NO CAPTURE)",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (screenIntelEnabled) JarvisEmerald else JarvisTextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Single frame captured ONLY when you tap Analyze.",
                            style = MaterialTheme.typography.labelSmall,
                            color = JarvisTextMuted
                        )
                    }
                }
                Switch(
                    checked = screenIntelEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisEmerald),
                    modifier = Modifier.testTag("screen_intel_toggle")
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            label = { Text("Ask about your screen") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("screen_intel_question")
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onAnalyzeCurrentScreen(question) },
            enabled = screenIntelEnabled && !isAnalyzing,
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("screen_intel_capture_button")
        ) {
            Icon(Icons.Filled.Screenshot, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(if (isAnalyzing) "Analyzing Frame…" else "Capture & Explain Screen", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onOpenAccessibilitySettings,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = JarvisAmber)
            Spacer(Modifier.width(6.dp))
            Text("Open Android Accessibility Settings", color = JarvisAmber)
        }

        Spacer(Modifier.height(12.dp))
        if (!lastSummary.isNullOrBlank()) {
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("LAST SCREEN ANALYSIS", style = MaterialTheme.typography.labelSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
                    Text(lastSummary, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Privacy & Play compliance: JARVIS uses Android MediaProjection single-frame capture triggered explicitly by you. Protected windows (banking, passwords, FLAG_SECURE) are never bypassed.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }
}
