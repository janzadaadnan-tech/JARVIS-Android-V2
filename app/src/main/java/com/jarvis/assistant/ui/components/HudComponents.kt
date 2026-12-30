package com.jarvis.assistant.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.CommandCenterSection
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder

@Composable
fun HudTelemetryStrip(
    state: JarvisUiState,
    onOpenCommandCenter: (CommandCenterSection) -> Unit,
    onOpenFuturisticSuite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val healthScore = state.diagnosticReport?.overallHealthScore
    val healthColor = when {
        healthScore == null -> JarvisCyan
        healthScore >= 85 -> JarvisEmerald
        healthScore >= 60 -> JarvisAmber
        else -> JarvisRose
    }
    val battery = state.deviceInfo?.batteryPercent
    val activeMission = state.activeMission

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HudMetricPill(
            icon = Icons.Filled.Radar,
            label = if (activeMission != null && !activeMission.isFinished) {
                "M ${activeMission.completedCount}/${activeMission.totalCount}"
            } else {
                "HUD"
            },
            accent = JarvisCyan,
            onClick = onOpenFuturisticSuite,
            contentDesc = "Open Mission Control HUD",
            tag = "hud_mission_pill",
            modifier = Modifier.weight(1f)
        )
        HudMetricPill(
            icon = Icons.Filled.CameraAlt,
            label = "Vision",
            accent = JarvisCyan,
            onClick = { onOpenCommandCenter(CommandCenterSection.VISION) },
            contentDesc = "Open Camera and Screen Vision",
            tag = "hud_vision_pill",
            modifier = Modifier.weight(1f)
        )
        HudMetricPill(
            icon = Icons.Filled.Shield,
            label = state.securityReport?.let { if (it.highRiskCount > 0) "${it.highRiskCount} Risk" else "Safe" } ?: "Sec",
            accent = if ((state.securityReport?.highRiskCount ?: 0) > 0) JarvisRose else JarvisEmerald,
            onClick = { onOpenCommandCenter(CommandCenterSection.SECURITY) },
            contentDesc = "Open Security and Emergency",
            tag = "hud_security_pill",
            modifier = Modifier.weight(1f)
        )
        HudMetricPill(
            icon = if (healthScore != null) Icons.Filled.Speed else Icons.Filled.BatteryStd,
            label = when {
                healthScore != null -> "$healthScore%"
                battery != null && battery >= 0 -> "$battery%"
                else -> "Diag"
            },
            accent = healthColor,
            onClick = { onOpenCommandCenter(CommandCenterSection.DIAG) },
            contentDesc = "Open Self-Diagnostics",
            tag = "hud_diag_pill",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HudMetricPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    contentDesc: String,
    tag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun VoiceStyleBadge(
    styleLabel: String,
    autoEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("voice_style_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (autoEnabled) JarvisCyan else JarvisAmber)
            )
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = "Change voice speaking style",
                tint = JarvisCyan,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = styleLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
