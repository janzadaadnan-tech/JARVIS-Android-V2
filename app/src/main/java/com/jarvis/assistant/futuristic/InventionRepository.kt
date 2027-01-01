package com.jarvis.assistant.futuristic

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local persistence and structured parser for AI Invention Studio projects.
 */
object InventionRepository {
    private const val PREFS = "jarvis_inventions_prefs"
    private const val KEY_PROJECTS = "projects_json"

    fun loadAll(context: Context): List<InventionProject> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROJECTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> decodeProject(arr.optJSONObject(i)) }
                .sortedByDescending { it.updatedAtMillis }
        }.getOrDefault(emptyList())
    }

    fun saveAll(context: Context, projects: List<InventionProject>) {
        val arr = JSONArray()
        projects.forEach { arr.put(encodeProject(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PROJECTS, arr.toString())
            .apply()
    }

    fun encodeProject(p: InventionProject): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("title", p.title)
        put("prompt", p.prompt)
        put("summary", p.summary)
        put("technicalDescription", p.technicalDescription)
        put("buildPlan", p.buildPlan)
        put("safetyNotes", p.safetyNotes)
        put("updatedAtMillis", p.updatedAtMillis)
        put("components", JSONArray().apply { p.components.forEach { put(it) } })
        put("nodes", JSONArray().apply {
            p.nodes.forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id)
                    put("label", n.label)
                    put("x", n.xFraction.toDouble())
                    put("y", n.yFraction.toDouble())
                    put("kind", n.kind)
                })
            }
        })
        put("edges", JSONArray().apply {
            p.edges.forEach { e ->
                put(JSONObject().apply {
                    put("from", e.fromId)
                    put("to", e.toId)
                    put("label", e.label)
                })
            }
        })
    }

    fun decodeProject(obj: JSONObject?): InventionProject? {
        if (obj == null) return null
        val title = obj.optString("title").takeIf { it.isNotBlank() } ?: return null
        val comps = buildList {
            val arr = obj.optJSONArray("components")
            if (arr != null) for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
        }
        val nodes = buildList {
            val arr = obj.optJSONArray("nodes")
            if (arr != null) for (i in 0 until arr.length()) {
                val n = arr.optJSONObject(i) ?: continue
                add(
                    BlueprintNode(
                        id = n.optString("id", "n$i"),
                        label = n.optString("label", "Block"),
                        xFraction = n.optDouble("x", 0.5).toFloat().coerceIn(0.08f, 0.92f),
                        yFraction = n.optDouble("y", 0.5).toFloat().coerceIn(0.10f, 0.90f),
                        kind = n.optString("kind", "MODULE")
                    )
                )
            }
        }
        val edges = buildList {
            val arr = obj.optJSONArray("edges")
            if (arr != null) for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                add(
                    BlueprintEdge(
                        fromId = e.optString("from"),
                        toId = e.optString("to"),
                        label = e.optString("label")
                    )
                )
            }
        }
        return InventionProject(
            id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
            title = title,
            prompt = obj.optString("prompt"),
            summary = obj.optString("summary"),
            technicalDescription = obj.optString("technicalDescription"),
            buildPlan = obj.optString("buildPlan"),
            components = comps,
            safetyNotes = obj.optString("safetyNotes"),
            nodes = nodes,
            edges = edges,
            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
        )
    }

    /**
     * Parses a real Gemini/Worker response (prefers embedded JSON, gracefully degrades to structured text).
     */
    fun parseFromAiResponse(prompt: String, reply: String): InventionProject {
        val cleaned = reply.trim()
        val jsonText = extractJsonObject(cleaned)
        if (jsonText != null) {
            val parsed = runCatching { JSONObject(jsonText) }.getOrNull()
            if (parsed != null) {
                val title = parsed.optString("title").ifBlank { prompt.take(40) }
                val summary = parsed.optString("summary").ifBlank { "Engineering concept generated for: $prompt" }
                val tech = parsed.optString("technical_description").ifBlank { parsed.optString("technicalDescription") }
                val plan = parsed.optString("build_plan").ifBlank { parsed.optString("buildPlan") }
                val safety = parsed.optString("safety_notes").ifBlank { parsed.optString("safetyNotes") }
                val comps = buildList {
                    val arr = parsed.optJSONArray("components")
                    if (arr != null) for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
                val rawNodes = parsed.optJSONArray("blueprint_nodes") ?: parsed.optJSONArray("nodes")
                val nodes = if (rawNodes != null && rawNodes.length() >= 2) {
                    (0 until rawNodes.length()).mapNotNull { i ->
                        val n = rawNodes.optJSONObject(i) ?: return@mapNotNull null
                        BlueprintNode(
                            id = n.optString("id", "n$i"),
                            label = n.optString("label", "Module ${i + 1}").take(22),
                            xFraction = n.optDouble("x", 0.2 + (i % 3) * 0.3).toFloat().coerceIn(0.10f, 0.90f),
                            yFraction = n.optDouble("y", 0.25 + (i / 3) * 0.45).toFloat().coerceIn(0.14f, 0.86f),
                            kind = n.optString("kind", "MODULE")
                        )
                    }
                } else {
                    defaultBlueprintNodes(comps)
                }
                val rawEdges = parsed.optJSONArray("blueprint_edges") ?: parsed.optJSONArray("edges")
                val edges = if (rawEdges != null && rawEdges.length() >= 1) {
                    (0 until rawEdges.length()).mapNotNull { i ->
                        val e = rawEdges.optJSONObject(i) ?: return@mapNotNull null
                        BlueprintEdge(e.optString("from"), e.optString("to"), e.optString("label"))
                    }
                } else {
                    defaultBlueprintEdges(nodes)
                }
                return InventionProject(
                    title = title,
                    prompt = prompt,
                    summary = summary,
                    technicalDescription = tech.ifBlank { summary },
                    buildPlan = plan.ifBlank { "1. Gather listed components.\n2. Assemble schematic modules.\n3. Bench test power & telemetry." },
                    components = comps.ifEmpty { listOf("Power Unit", "Controller MCU", "Sensor Array", "Enclosure") },
                    safetyNotes = safety.ifBlank { "Verify voltage limits, thermal clearance, and electrical insulation before powering." },
                    nodes = nodes,
                    edges = edges
                )
            }
        }

        // Plain-text fallback preserving the full real AI answer
        val fallbackNodes = defaultBlueprintNodes(emptyList())
        return InventionProject(
            title = prompt.take(44).replaceFirstChar { it.uppercase() },
            prompt = prompt,
            summary = cleaned.take(220),
            technicalDescription = cleaned,
            buildPlan = "See technical breakdown above for staged assembly instructions.",
            components = listOf("Power Stage", "Control Core", "Sensor / Input", "Output Actuator"),
            safetyNotes = "Follow standard electrical, thermal, and mechanical safety procedures when prototyping.",
            nodes = fallbackNodes,
            edges = defaultBlueprintEdges(fallbackNodes)
        )
    }

    fun formatForExport(p: InventionProject): String = buildString {
        appendLine("JARVIS INVENTION BLUEPRINT: ${p.title}")
        appendLine("Prompt: ${p.prompt}")
        appendLine()
        appendLine("SUMMARY:\n${p.summary}")
        appendLine()
        appendLine("TECHNICAL DESIGN:\n${p.technicalDescription}")
        appendLine()
        appendLine("COMPONENTS:")
        p.components.forEach { appendLine("- $it") }
        appendLine()
        appendLine("BUILD PLAN:\n${p.buildPlan}")
        appendLine()
        appendLine("SAFETY NOTES:\n${p.safetyNotes}")
    }

    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) return text.substring(start, end + 1)
        return null
    }

    private fun defaultBlueprintNodes(components: List<String>): List<BlueprintNode> {
        val labels = if (components.size >= 4) components.take(4) else listOf("Power Supply", "Control Core", "Sensor Bus", "Output Unit")
        return listOf(
            BlueprintNode("n0", labels[0].take(18), 0.18f, 0.28f, "POWER"),
            BlueprintNode("n1", labels[1].take(18), 0.50f, 0.50f, "CORE"),
            BlueprintNode("n2", labels[2].take(18), 0.18f, 0.74f, "INPUT"),
            BlueprintNode("n3", labels[3].take(18), 0.82f, 0.50f, "OUTPUT")
        )
    }

    private fun defaultBlueprintEdges(nodes: List<BlueprintNode>): List<BlueprintEdge> {
        if (nodes.size < 4) return emptyList()
        return listOf(
            BlueprintEdge(nodes[0].id, nodes[1].id, "PWR"),
            BlueprintEdge(nodes[2].id, nodes[1].id, "DATA"),
            BlueprintEdge(nodes[1].id, nodes[3].id, "CTRL")
        )
    }
}
