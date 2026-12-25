package com.jarvis.assistant.v3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Deterministic physics/engineering estimator for Digital Twin simulations.
 * Results are always marked SIMULATED ESTIMATE so users never confuse them with live sensor telemetry.
 */
object DigitalTwinEngine {
    fun simulate(p: DigitalTwinParams): DigitalTwinResult {
        val powerW = p.inputVoltageV * p.loadCurrentA
        val surfaceAreaM2 = 2f * ((p.lengthMm * p.widthMm) + (p.lengthMm * p.heightMm) + (p.widthMm * p.heightMm)) / 1_000_000f
        val safeArea = surfaceAreaM2.coerceAtLeast(0.004f)
        val eff = when (p.template) {
            TwinTemplate.DC_MOTOR -> (0.86f - (p.loadCurrentA * 0.015f)).coerceIn(0.45f, 0.9f)
            TwinTemplate.BATTERY_PACK -> (0.94f - (p.loadCurrentA * 0.008f)).coerceIn(0.65f, 0.97f)
            TwinTemplate.SOLAR_MICROGRID -> 0.89f
            TwinTemplate.THERMAL_ENCLOSURE -> 0.80f
        }
        val lossW = powerW * (1f - eff)
        // Natural convection h ~ 10 W/(m²·K) estimate
        val tempRiseC = lossW / (10f * safeArea)
        val estTempC = p.ambientTempC + tempRiseC
        val risks = mutableListOf<String>()
        if (estTempC > 85f) risks += "High thermal risk: estimated ${fmt(estTempC)} °C exceeds safe plastic/Li-ion enclosure limit."
        else if (estTempC > 60f) risks += "Moderate heat buildup (${fmt(estTempC)} °C): consider vents or heatsink."
        if (p.inputVoltageV > 48f) risks += "High DC voltage (${fmt(p.inputVoltageV)} V): add insulation & fusing."
        if (p.loadCurrentA > 15f) risks += "High current draw (${fmt(p.loadCurrentA)} A): verify wire gauge & connectors."
        if (p.heightMm < 20f && p.template == TwinTemplate.BATTERY_PACK) risks += "Enclosure height may be too thin for standard 18650/21700 cells."

        val (metricLabel, metricValue) = when (p.template) {
            TwinTemplate.DC_MOTOR -> "Output Mechanical Power" to "${fmt(powerW * eff)} W"
            TwinTemplate.BATTERY_PACK -> "Est. 1-Hour Energy Capacity" to "${fmt(powerW)} Wh"
            TwinTemplate.SOLAR_MICROGRID -> "Net Delivered Power" to "${fmt(powerW * eff)} W"
            TwinTemplate.THERMAL_ENCLOSURE -> "Dissipated Heat Load" to "${fmt(lossW)} W"
        }
        return DigitalTwinResult(
            summary = "SIMULATED (${p.template.label}): Input ${fmt(powerW)} W • Loss ${fmt(lossW)} W • Area ${String.format(Locale.US, "%.4f", safeArea)} m².",
            primaryMetricLabel = metricLabel,
            primaryMetricValue = metricValue,
            estimatedTempC = estTempC,
            efficiencyPercent = eff * 100f,
            failureRisks = if (risks.isEmpty()) listOf("No critical limit breaches under simplified steady-state model.") else risks,
            isSimulatedEstimate = true
        )
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)
}

@Composable
fun DigitalTwinScreen(
    params: DigitalTwinParams,
    onParamsChange: (DigitalTwinParams) -> Unit,
    modifier: Modifier = Modifier
) {
    val result = remember(params) { DigitalTwinEngine.simulate(params) }
    val previewMesh = remember(params.template, params.lengthMm, params.widthMm, params.heightMm) {
        val part = when (params.template) {
            TwinTemplate.DC_MOTOR -> CadPartType.CYLINDER
            TwinTemplate.BATTERY_PACK -> CadPartType.ENCLOSURE
            TwinTemplate.SOLAR_MICROGRID -> CadPartType.BRACKET
            TwinTemplate.THERMAL_ENCLOSURE -> CadPartType.ENCLOSURE
        }
        Mesh3DEngine.generatePart(part, params.lengthMm, params.widthMm, params.heightMm, 3f, params.template.label)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Memory, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("DIGITAL TWIN SIMULATOR", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(JarvisAmber.copy(alpha = 0.2f))
                    .border(1.dp, JarvisAmber, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text("SIMULATED", color = JarvisAmber, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TwinTemplate.entries.forEach { t ->
                val selected = params.template == t
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated)
                        .border(1.dp, if (selected) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { onParamsChange(params.copy(template = t)) }
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    Text(t.label, color = if (selected) JarvisCyan else JarvisTextSecondary, fontSize = 12.sp)
                }
            }
        }

        Mesh3DPreviewCanvas(
            mesh = previewMesh,
            accentColor = if (result.estimatedTempC > 85f) JarvisRose else if (result.estimatedTempC > 60f) JarvisAmber else JarvisCyan,
            modifier = Modifier.fillMaxWidth().height(185.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(JarvisSurfaceElevated)
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(result.summary, color = JarvisTextSecondary, fontSize = 11.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TwinStat(result.primaryMetricLabel, result.primaryMetricValue, JarvisCyan)
                TwinStat("Est. Temp", String.format(Locale.US, "%.1f °C", result.estimatedTempC), if (result.estimatedTempC > 85f) JarvisRose else if (result.estimatedTempC > 60f) JarvisAmber else JarvisEmerald)
                TwinStat("Efficiency", String.format(Locale.US, "%.0f%%", result.efficiencyPercent), JarvisEmerald)
            }
            result.failureRisks.forEach { risk ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = if (risk.startsWith("No critical")) JarvisEmerald else JarvisAmber, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(risk, color = JarvisTextPrimary, fontSize = 11.sp)
                }
            }
        }

        ParamSlider("Length", params.lengthMm, 20f..350f, "mm") { onParamsChange(params.copy(lengthMm = it)) }
        ParamSlider("Width", params.widthMm, 20f..300f, "mm") { onParamsChange(params.copy(widthMm = it)) }
        ParamSlider("Height", params.heightMm, 10f..220f, "mm") { onParamsChange(params.copy(heightMm = it)) }
        ParamSlider("Supply Voltage", params.inputVoltageV, 3f..72f, "V") { onParamsChange(params.copy(inputVoltageV = it)) }
        ParamSlider("Load Current", params.loadCurrentA, 0.2f..25f, "A") { onParamsChange(params.copy(loadCurrentA = it)) }
        ParamSlider("Ambient Temp", params.ambientTempC, -10f..55f, "°C") { onParamsChange(params.copy(ambientTempC = it)) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun TwinStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, color = JarvisTextMuted, fontSize = 10.sp)
        Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun RoboticsControlScreen(
    devices: List<RobotDevice>,
    apiClient: V3ApiClient,
    onAddDevice: (RobotDevice) -> Unit,
    onUpdateDevice: (RobotDevice) -> Unit,
    onRemoveDevice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("https://") }
    var adapter by remember { mutableStateOf(RobotAdapterType.HTTP_WEBHOOK) }
    var commandText by remember { mutableStateOf("status") }
    var pendingConfirm by remember { mutableStateOf<Pair<RobotDevice, String>?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }

    val dangerousWords = remember { listOf("move", "drive", "arm", "launch", "motor", "actuate", "fire", "spray", "cut", "drill", "unlock", "open") }

    pendingConfirm?.let { (dev, cmd) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("Confirm Physical Robot Action") },
            text = { Text("Send \"$cmd\" to \"${dev.name}\" (${dev.endpointUrl})? Make sure the physical area is clear.") },
            confirmButton = {
                Button(onClick = {
                    pendingConfirm = null
                    scope.launch {
                        val res = apiClient.sendRoboticsCommand(dev.endpointUrl, cmd)
                        val msg = if (res.ok) "Command accepted (${res.httpCode}, ${res.latencyMs}ms): ${res.body.take(120)}" else "Failed: ${res.error}"
                        feedback = msg
                        onUpdateDevice(dev.copy(connected = res.ok, lastStatus = msg, lastLatencyMs = res.latencyMs))
                    }
                }) { Text("EXECUTE") }
            },
            dismissButton = { TextButton(onClick = { pendingConfirm = null }) { Text("Cancel") } }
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
            Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("ROBOTICS COMMAND SYSTEM", color = JarvisCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Text(
            "Real HTTPS adapter interface for ESP32/Raspberry Pi webhooks, MQTT-to-HTTPS gateways, and ROS2 REST bridges. Cleartext HTTP is disabled by app security policy; dangerous physical commands require explicit confirmation.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Robot Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("robot_name_input"))
        OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("HTTPS Endpoint URL") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("robot_endpoint_input"))

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RobotAdapterType.entries.forEach { a ->
                val sel = adapter == a
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated)
                        .border(1.dp, if (sel) JarvisCyan else JarvisSurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { adapter = a }
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                ) {
                    Text(a.label, color = if (sel) JarvisCyan else JarvisTextSecondary, fontSize = 11.sp)
                }
            }
        }

        Button(
            enabled = name.isNotBlank() && endpoint.startsWith("https://"),
            onClick = {
                onAddDevice(RobotDevice(name = name.trim(), adapter = adapter, endpointUrl = endpoint.trim()))
                name = ""
                endpoint = "https://"
            },
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("robot_add_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Register HTTPS Robot", fontWeight = FontWeight.Bold)
        }

        OutlinedTextField(
            value = commandText,
            onValueChange = { commandText = it },
            label = { Text("Command payload (e.g. status, stop, patrol)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("robot_cmd_input")
        )

        if (devices.isEmpty()) {
            Text("No robots configured yet. Add a real HTTPS robot/gateway endpoint above.", color = JarvisTextMuted, fontSize = 12.sp)
        } else {
            devices.forEach { dev ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(JarvisSurfaceElevated)
                        .border(1.dp, if (dev.connected) JarvisEmerald.copy(alpha = 0.5f) else JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, color = JarvisTextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("${dev.adapter.label} • ${dev.endpointUrl}", color = JarvisTextMuted, fontSize = 11.sp)
                            Text("Status: ${dev.lastStatus}", color = if (dev.connected) JarvisEmerald else JarvisAmber, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onRemoveDevice(dev.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove robot", tint = JarvisRose)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val res = apiClient.pingRoboticsEndpoint(dev.endpointUrl)
                                    val st = if (res.ok) "Online (HTTP ${res.httpCode}, ${res.latencyMs}ms)" else "Offline: ${res.error}"
                                    onUpdateDevice(dev.copy(connected = res.ok, lastStatus = st, lastLatencyMs = res.latencyMs))
                                    feedback = "${dev.name}: $st"
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ping")
                        }
                        Button(
                            onClick = {
                                val cmd = commandText.trim().ifBlank { "status" }
                                val isRisky = dangerousWords.any { cmd.lowercase().contains(it) }
                                if (isRisky) {
                                    pendingConfirm = dev to cmd
                                } else {
                                    scope.launch {
                                        val res = apiClient.sendRoboticsCommand(dev.endpointUrl, cmd)
                                        val st = if (res.ok) "OK (${res.httpCode}, ${res.latencyMs}ms)" else "Failed: ${res.error}"
                                        onUpdateDevice(dev.copy(connected = res.ok, lastStatus = st, lastLatencyMs = res.latencyMs))
                                        feedback = "${dev.name}: $st"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Send")
                        }
                    }
                }
            }
        }
        feedback?.let { Text(it, color = JarvisCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
        Spacer(Modifier.height(24.dp))
    }
}
