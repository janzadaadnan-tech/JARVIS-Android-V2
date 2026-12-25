package com.jarvis.assistant.creator

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisPureBlack
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisSurfaceOled
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlin.math.cos
import kotlin.math.sin

/**
 * Mobile-first futuristic JARVIS YouTube Creator Command Center
 * backed by the genuine official vidIQ Remote MCP client (`https://mcp.vidiq.com/mcp`)
 * with explicit Demo/Public Mode disclosure until real OAuth or API-key authorization succeeds.
 */
@Composable
fun YouTubeCreatorScreen(
    session: VidIqSessionStatus,
    snapshot: YouTubeCreatorSnapshot,
    pendingMutation: PendingCreatorMutation?,
    isBusy: Boolean,
    isListening: Boolean,
    audioLevel: Float,
    onClose: () -> Unit,
    onMicClick: () -> Unit,
    onStartVidIqOAuth: () -> Unit,
    onConnectReadOnlyApiKey: (String) -> Unit,
    onToggleWorkerAdapter: (Boolean) -> Unit,
    onRefreshMcpTools: () -> Unit,
    onDisconnectVidIq: () -> Unit,
    onRunCategoryAction: (McpToolCategory, String) -> Unit,
    onRunDiscoveredTool: (McpToolInfo, String) -> Unit,
    onRequestMutation: (PendingCreatorMutation) -> Unit,
    onConfirmMutation: () -> Unit,
    onDismissMutation: () -> Unit,
    onRunSeoAiFallback: (String) -> Unit
) {
    BackHandler(onBack = onClose)

    var activeTab by remember { mutableStateOf(CreatorTab.OVERVIEW) }
    var showApiKeyPanel by remember { mutableStateOf(false) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var queryDraft by remember { mutableStateOf("") }
    var uploadTitle by remember { mutableStateOf("") }
    var uploadDescription by remember { mutableStateOf("") }
    var uploadTags by remember { mutableStateOf("") }
    var uploadSchedule by remember { mutableStateOf("Draft (Unlisted)") }
    var selectedThumbnailUri by remember { mutableStateOf<Uri?>(null) }
    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }

    val thumbPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        selectedThumbnailUri = uri
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        selectedVideoUri = uri
    }

    pendingMutation?.let { mut ->
        AlertDialog(
            onDismissRequest = onDismissMutation,
            title = { Text("Approve YouTube Action") },
            text = {
                Text("${mut.humanTitle}\n\nTool: ${mut.toolName}\n${mut.summary}\n\nConfirm before applying any change to your channel.")
            },
            confirmButton = {
                Button(
                    onClick = onConfirmMutation,
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisAmber, contentColor = JarvisDeepNavy),
                    modifier = Modifier.testTag("creator_confirm_mutation_button")
                ) { Text("APPROVE") }
            },
            dismissButton = {
                TextButton(onClick = onDismissMutation) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisPureBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .navigationBarsPadding()
            .imePadding()
            .testTag("youtube_creator_screen")
    ) {
        // Pinned top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisDeepNavy)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = JarvisRose, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "CREATOR COMMAND CENTER",
                    color = JarvisCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    session.connectionState.label,
                    color = when (session.connectionState) {
                        VidIqConnectionState.CONNECTED -> JarvisEmerald
                        VidIqConnectionState.READ_ONLY_CONNECTED -> JarvisAmber
                        VidIqConnectionState.ERROR -> JarvisRose
                        else -> JarvisTextSecondary
                    },
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onMicClick, modifier = Modifier.testTag("creator_mic_button")) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice command", tint = if (isListening) JarvisRose else JarvisCyan)
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("creator_close_button")) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Creator Hub", tint = JarvisCyan)
            }
        }

        // Scrollable tab strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisDeepNavy.copy(alpha = 0.85f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CreatorTab.entries.forEach { tab ->
                val active = tab == activeTab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) JarvisRose.copy(alpha = 0.22f) else JarvisSurfaceElevated)
                        .border(1.dp, if (active) JarvisRose else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { activeTab = tab }
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .testTag("creator_tab_${tab.name.lowercase()}")
                ) {
                    Text(
                        tab.label,
                        color = if (active) JarvisRose else JarvisTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        // Single smooth vertical LazyColumn (no nested vertical scroll!)
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("creator_scroll_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Honest connection mode banner
            item(key = "mode_banner") {
                val bannerColor = when {
                    session.canMutateVideos -> JarvisEmerald
                    session.isConnected -> JarvisAmber
                    else -> JarvisAmber
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bannerColor.copy(alpha = 0.14f))
                        .border(1.dp, bannerColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = if (session.isConnected) {
                            "${session.connectionState.label} • Endpoint: ${session.serverUrl}" +
                                (session.creditBalanceText?.let { " • Credits: $it" } ?: "") +
                                " • ${session.discoveredTools.size} MCP tool(s) discovered"
                        } else {
                            snapshot.dataSourceLabel
                        },
                        color = bannerColor,
                        fontSize = 11.sp
                    )
                }
            }

            // Animated circular holographic JARVIS intelligence core
            item(key = "holo_hud_core") {
                CreatorHolographicHudCard(
                    isConnected = session.isConnected,
                    isBusy = isBusy,
                    isListening = isListening,
                    audioLevel = audioLevel,
                    channelLabel = session.channelTitle ?: snapshot.channelTitle,
                    toolCount = session.discoveredTools.size,
                    onTapCore = onMicClick
                )
            }

            // Official vidIQ MCP Connection Card
            item(key = "vidiq_connect_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = JarvisSurfaceElevated,
                    border = BorderStroke(1.dp, if (session.isConnected) JarvisEmerald.copy(alpha = 0.6f) else JarvisCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (session.isConnected) Icons.Rounded.CloudDone else Icons.Rounded.OpenInBrowser,
                                contentDescription = null,
                                tint = if (session.isConnected) JarvisEmerald else JarvisCyan
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("CONNECT vidIQ (Official MCP)", color = JarvisCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(VidIqSessionStatus.OFFICIAL_VIDIQ_MCP_URL, color = JarvisTextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (!session.isConnected) {
                            Button(
                                enabled = !isBusy,
                                onClick = onStartVidIqOAuth,
                                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("creator_connect_vidiq_oauth")
                            ) {
                                if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = JarvisDeepNavy, strokeWidth = 2.dp)
                                else Icon(Icons.Rounded.OpenInBrowser, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("CONNECT vidIQ (OAuth Browser)", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showApiKeyPanel = !showApiKeyPanel },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("creator_toggle_apikey_mode")
                            ) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = JarvisAmber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (showApiKeyPanel) "Hide Read-Only API Key Mode" else "API Key Mode (Read-Only)", color = JarvisAmber)
                            }
                            if (showApiKeyPanel) {
                                Text(
                                    "Read-only mode can run analytics/research tools where supported. It CANNOT edit, schedule, or publish videos. Keys are stored encrypted on this device and never hardcoded.",
                                    color = JarvisTextSecondary,
                                    fontSize = 11.sp
                                )
                                OutlinedTextField(
                                    value = apiKeyDraft,
                                    onValueChange = { apiKeyDraft = it },
                                    label = { Text("vidIQ API Key (Read-Only)") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("creator_apikey_input")
                                )
                                Button(
                                    enabled = apiKeyDraft.isNotBlank() && !isBusy,
                                    onClick = {
                                        val key = apiKeyDraft.trim()
                                        apiKeyDraft = ""
                                        onConnectReadOnlyApiKey(key)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = JarvisAmber, contentColor = JarvisDeepNavy),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("creator_connect_apikey_submit")
                                ) {
                                    Text("Connect Read-Only", fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    enabled = !isBusy,
                                    onClick = onRefreshMcpTools,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sync Tools")
                                }
                                OutlinedButton(
                                    onClick = onDisconnectVidIq,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("creator_disconnect_vidiq")
                                ) {
                                    Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = JarvisRose, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Disconnect", color = JarvisRose)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Use Worker /creator/mcp Adapter", color = JarvisTextPrimary, fontSize = 12.sp)
                                Text("Routes MCP calls through your Cloudflare Worker HTTPS relay.", color = JarvisTextMuted, fontSize = 10.sp)
                            }
                            Switch(checked = session.useWorkerAdapter, onCheckedChange = onToggleWorkerAdapter)
                        }

                        session.lastError?.let { err ->
                            Text(err, color = JarvisRose, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Tab-specific panels
            when (activeTab) {
                CreatorTab.OVERVIEW -> {
                    item(key = "kpi_row") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CreatorKpiCard("Subscribers", snapshot.subscribers?.toString() ?: "—", JarvisCyan, Modifier.weight(1f))
                            CreatorKpiCard("Views", snapshot.totalViews?.toString() ?: "—", JarvisEmerald, Modifier.weight(1f))
                            CreatorKpiCard("Watch hrs", snapshot.watchTimeHours?.let { String.format("%.1f", it) } ?: "—", JarvisAmber, Modifier.weight(1f))
                        }
                    }
                    item(key = "growth_chart") {
                        CreatorTrendGraphCard(
                            title = if (snapshot.isDemoPreview) "Channel Growth Trend (Demo Preview — Not Private Data)" else "Channel Growth Trend (Live)",
                            series = snapshot.trendSeries.ifEmpty { listOf(12f, 18f, 16f, 24f, 29f, 27f, 38f) },
                            accent = if (snapshot.isDemoPreview) JarvisAmber else JarvisCyan
                        )
                    }
                    item(key = "quick_voice_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("QUICK CREATOR ACTIONS", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Button(
                                enabled = !isBusy,
                                onClick = {
                                    if (session.isConnected) onRunCategoryAction(McpToolCategory.ANALYTICS, "channel growth report")
                                    else onRunSeoAiFallback("Give me a structured checklist to analyze YouTube channel growth (clearly note private analytics require vidIQ OAuth).")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Analytics, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Channel Growth Report", fontWeight = FontWeight.Bold)
                            }
                            if (session.isConnected) {
                                OutlinedButton(
                                    enabled = !isBusy,
                                    onClick = { onRunCategoryAction(McpToolCategory.BALANCE, "balance") },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) { Text("Check vidIQ Credit Balance") }
                            }
                        }
                    }
                }

                CreatorTab.VIDEOS -> {
                    item(key = "videos_header") {
                        Text(
                            if (snapshot.isDemoPreview) "Videos & Shorts Library (Authorize vidIQ or YouTube OAuth to load your channel library)"
                            else "Your Videos & Shorts",
                            color = JarvisCyan,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                    if (snapshot.videos.isEmpty()) {
                        item(key = "no_videos") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = JarvisSurfaceElevated,
                                border = BorderStroke(1.dp, JarvisSurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "No private video metrics shown until authorized. Connect vidIQ above or use SEO & Keywords tab to analyze titles, tags, scripts & Shorts ideas right now.",
                                    color = JarvisTextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(snapshot.videos, key = { it.videoId }) { v ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = JarvisSurfaceElevated,
                                border = BorderStroke(1.dp, JarvisSurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(v.title, color = JarvisTextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${if (v.isShort) "SHORT" else "VIDEO"} • ${v.views} views • ${v.likes} likes • ${v.comments} comments",
                                        color = JarvisTextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                CreatorTab.SEO -> {
                    item(key = "seo_panel") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = queryDraft,
                                onValueChange = { queryDraft = it },
                                label = { Text("Topic, video title, or keyword") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth().testTag("creator_seo_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    enabled = queryDraft.isNotBlank() && !isBusy,
                                    onClick = {
                                        if (session.isConnected) onRunCategoryAction(McpToolCategory.KEYWORDS, queryDraft)
                                        else onRunSeoAiFallback("Provide YouTube keyword ideas, high-CTR title options, tags, and Shorts hook for: $queryDraft")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Keywords", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    enabled = queryDraft.isNotBlank() && !isBusy,
                                    onClick = {
                                        if (session.isConnected) onRunCategoryAction(McpToolCategory.SEO, queryDraft)
                                        else onRunSeoAiFallback("Audit this YouTube title/SEO concept, suggest description structure, thumbnail text & CTR improvements: $queryDraft")
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) { Text("SEO Audit") }
                            }
                        }
                    }
                }

                CreatorTab.COMPETITORS -> {
                    item(key = "comp_panel") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = queryDraft,
                                onValueChange = { queryDraft = it },
                                label = { Text("Niche or competitor channel") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    enabled = queryDraft.isNotBlank() && !isBusy,
                                    onClick = {
                                        if (session.isConnected) onRunCategoryAction(McpToolCategory.COMPETITORS, queryDraft)
                                        else onRunSeoAiFallback("Outline competitor research angles, outlier formats, and trending video hooks in the niche: $queryDraft")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) { Text("Outliers", fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    enabled = queryDraft.isNotBlank() && !isBusy,
                                    onClick = {
                                        if (session.isConnected) onRunCategoryAction(McpToolCategory.TRENDING, queryDraft)
                                        else onRunSeoAiFallback("List high-potential trending YouTube topics & Shorts concepts for: $queryDraft")
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) { Text("Trending") }
                            }
                        }
                    }
                }

                CreatorTab.PUBLISH -> {
                    item(key = "publish_panel") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!session.canMutateVideos) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(JarvisAmber.copy(alpha = 0.14f))
                                        .border(1.dp, JarvisAmber.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        "Publishing, editing, and scheduling require OAuth authorization with write-capable MCP tools. Read-only API-key mode never modifies your channel.",
                                        color = JarvisAmber,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            OutlinedTextField(value = uploadTitle, onValueChange = { uploadTitle = it }, label = { Text("Video Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = uploadDescription, onValueChange = { uploadDescription = it }, label = { Text("Description") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = uploadTags, onValueChange = { uploadTags = it }, label = { Text("Tags (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = uploadSchedule, onValueChange = { uploadSchedule = it }, label = { Text("Visibility / Schedule") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { thumbPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (selectedThumbnailUri != null) "Thumb Set" else "Thumbnail")
                                }
                                OutlinedButton(
                                    onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (selectedVideoUri != null) "Video Set" else "Pick Video")
                                }
                            }
                            val writeTool = session.discoveredTools.firstOrNull { it.isWriteOperation }
                            Button(
                                enabled = session.canMutateVideos && writeTool != null && uploadTitle.isNotBlank() && !isBusy,
                                onClick = {
                                    if (writeTool != null) {
                                        val args = org.json.JSONObject()
                                            .put("title", uploadTitle)
                                            .put("description", uploadDescription)
                                            .put("tags", uploadTags)
                                            .put("visibility", uploadSchedule)
                                            .toString()
                                        onRequestMutation(
                                            PendingCreatorMutation(
                                                toolName = writeTool.name,
                                                humanTitle = "Prepare / Apply Channel Update",
                                                summary = "Title: $uploadTitle • Visibility: $uploadSchedule",
                                                argumentsJson = args
                                            )
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = JarvisRose, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text(
                                    if (writeTool == null) "Requires Write-Capable OAuth Tool" else "Request Approval & Apply",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Live tool / AI response readout
            val reportText = session.lastToolOutput ?: snapshot.liveReportText
            if (!reportText.isNullOrBlank()) {
                item(key = "output_card") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = JarvisSurfaceOled,
                        border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                session.lastToolName?.let { "OUTPUT • $it" } ?: "CREATOR REPORT",
                                color = JarvisCyan,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            Text(reportText, color = JarvisTextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Dynamically discovered MCP tools list (zero hardcoded imaginary tools!)
            if (session.discoveredTools.isNotEmpty()) {
                item(key = "tools_header") {
                    Text(
                        "DISCOVERED vidIQ MCP TOOLS (${session.discoveredTools.size})",
                        color = JarvisEmerald,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
                items(session.discoveredTools.take(25), key = { it.name }) { tool ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = JarvisSurfaceElevated,
                        border = BorderStroke(1.dp, if (tool.isWriteOperation) JarvisAmber.copy(alpha = 0.5f) else JarvisSurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tool.name, color = JarvisCyan, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                if (tool.description.isNotBlank()) {
                                    Text(tool.description, color = JarvisTextSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            IconButton(
                                enabled = !isBusy && (!tool.isWriteOperation || session.canMutateVideos),
                                onClick = { onRunDiscoveredTool(tool, queryDraft) }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run ${tool.name}", tint = if (tool.isWriteOperation) JarvisAmber else JarvisEmerald)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatorHolographicHudCard(
    isConnected: Boolean,
    isBusy: Boolean,
    isListening: Boolean,
    audioLevel: Float,
    channelLabel: String,
    toolCount: Int,
    onTapCore: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "creator_hud")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "hud_angle"
    )
    val glowColor = when {
        isListening -> JarvisRose
        isConnected -> JarvisEmerald
        else -> JarvisCyan
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = JarvisSurfaceOled,
        border = BorderStroke(1.dp, glowColor.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTapCore)
    ) {
        Row(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(glowColor.copy(alpha = 0.14f), Color.Transparent)))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(modifier = Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.minDimension * 0.44f
                    drawCircle(glowColor.copy(alpha = 0.25f), radius = r, style = Stroke(width = 2.5f))
                    val rad = Math.toRadians(angle.toDouble())
                    drawCircle(
                        color = glowColor,
                        radius = 4f,
                        center = Offset(cx + (cos(rad) * r).toFloat(), cy + (sin(rad) * r).toFloat())
                    )
                    val innerR = r * (0.64f + audioLevel.coerceIn(0f, 1f) * 0.12f)
                    drawCircle(glowColor.copy(alpha = 0.72f), radius = innerR, style = Stroke(width = 2f, cap = StrokeCap.Round))
                    drawCircle(glowColor.copy(alpha = 0.22f), radius = innerR * 0.65f)
                }
                Text(
                    if (isBusy) "..." else if (isListening) "MIC" else "HUD",
                    color = glowColor,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(channelLabel, color = JarvisTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (isConnected) "$toolCount live MCP tools active • Tap core for voice"
                    else "Tap core: \"vidIQ connect karo\" or \"channel growth report\"",
                    color = JarvisTextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun CreatorKpiCard(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JarvisSurfaceElevated,
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
            Text(label, color = JarvisTextMuted, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun CreatorTrendGraphCard(title: String, series: List<Float>, accent: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = JarvisSurfaceElevated,
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
                if (series.size < 2) return@Canvas
                val maxV = (series.maxOrNull() ?: 1f).coerceAtLeast(1f)
                val minV = (series.minOrNull() ?: 0f)
                val range = (maxV - minV).coerceAtLeast(1f)
                val stepX = size.width / (series.size - 1)
                val line = Path()
                series.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - ((v - minV) / range) * (size.height * 0.8f) - size.height * 0.1f
                    if (idx == 0) line.moveTo(x, y) else line.lineTo(x, y)
                }
                drawPath(line, color = accent, style = Stroke(width = 3f, cap = StrokeCap.Round))
            }
        }
    }
}
