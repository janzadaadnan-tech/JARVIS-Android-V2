package com.jarvis.assistant.v3

import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.JarvisApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/**
 * Module 1: Multi-Agent Intelligence Council.
 * Dispatches real specialist prompts IN PARALLEL through the existing Worker /chat backend,
 * compares responses, surfaces disagreements honestly, and runs a final verification synthesis.
 */
object IntelligenceCouncilEngine {

    suspend fun runCouncil(
        apiClient: JarvisApiClient,
        workerBaseUrl: String,
        query: String,
        selectedRoles: List<CouncilRole>
    ): CouncilResult = coroutineScope {
        val roles = selectedRoles.ifEmpty { listOf(CouncilRole.RESEARCH, CouncilRole.REASONING, CouncilRole.ENGINEERING, CouncilRole.VERIFICATION) }

        val opinions = roles.map { role ->
            async {
                val start = System.currentTimeMillis()
                val prompt = "Act strictly as the ${role.label} specialist (${role.focus}) in a Multi-Agent Council. " +
                    "Analyze this user request concisely in 2-4 bullet points, stating assumptions and risks:\n\"$query\""
                val res = apiClient.sendChat(
                    workerBaseUrl = workerBaseUrl,
                    history = listOf(ChatMessage(role = ChatRole.USER, content = prompt)),
                    language = "auto"
                )
                val elapsed = System.currentTimeMillis() - start
                when (res) {
                    is ApiResult.Success -> AgentOpinion(
                        role = role,
                        summary = res.reply.trim(),
                        keyPoints = res.reply.lines().map { it.trim().trimStart('-', '*', '•', ' ') }.filter { it.length > 10 }.take(3),
                        provider = "worker-chat",
                        latencyMs = elapsed,
                        ok = true
                    )
                    is ApiResult.Error -> AgentOpinion(
                        role = role,
                        summary = "",
                        provider = "worker-chat",
                        latencyMs = elapsed,
                        ok = false,
                        error = res.message
                    )
                }
            }
        }.awaitAll()

        val successful = opinions.filter { it.ok }
        if (successful.isEmpty()) {
            return@coroutineScope CouncilResult(
                query = query,
                opinions = opinions,
                disagreements = listOf("No specialist agent succeeded. Check internet / Cloudflare Worker backend."),
                finalAnswer = "Council could not reach the AI backend: ${opinions.firstOrNull()?.error ?: "Unknown error"}"
            )
        }

        val combined = successful.joinToString("\n\n") { "[${it.role.label}]: ${it.summary}" }
        val synthesisPrompt = "You are the Verification Chair of an AI Council. Compare the specialist reports below for: \"$query\". " +
            "Return strictly JSON with keys: disagreements (array of short strings highlighting any conflicts or uncertainties), " +
            "final_answer (concise verified synthesis combining the best facts & flagging unknowns).\n\n$combined"

        val synthRes = apiClient.sendChat(
            workerBaseUrl = workerBaseUrl,
            history = listOf(ChatMessage(role = ChatRole.USER, content = synthesisPrompt)),
            language = "auto"
        )

        var disagreements = emptyList<String>()
        var finalText = successful.first().summary

        if (synthRes is ApiResult.Success) {
            val raw = synthRes.reply
            val s = raw.indexOf('{')
            val e = raw.lastIndexOf('}')
            val json = if (s >= 0 && e > s) runCatching { JSONObject(raw.substring(s, e + 1)) }.getOrNull() else null
            if (json != null) {
                val dArr = json.optJSONArray("disagreements")
                if (dArr != null) {
                    disagreements = (0 until dArr.length()).mapNotNull { dArr.optString(it).takeIf(String::isNotBlank) }
                }
                finalText = json.optString("final_answer").ifBlank { raw }
            } else {
                finalText = raw
            }
        }

        CouncilResult(
            query = query,
            opinions = opinions,
            disagreements = disagreements,
            finalAnswer = finalText
        )
    }

    fun parseScienceReport(query: String, raw: String): ScienceReport {
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        val json = if (s >= 0 && e > s) runCatching { JSONObject(raw.substring(s, e + 1)) }.getOrNull() else null
        if (json != null) {
            val hyps = buildList {
                val a = json.optJSONArray("hypotheses")
                if (a != null) for (i in 0 until a.length()) a.optString(i).takeIf(String::isNotBlank)?.let(::add)
            }
            val srcs = buildList {
                val a = json.optJSONArray("sources")
                if (a != null) for (i in 0 until a.length()) a.optString(i).takeIf(String::isNotBlank)?.let(::add)
            }
            return ScienceReport(
                query = query,
                evidenceSummary = json.optString("evidence").ifBlank { raw.take(300) },
                hypotheses = hyps,
                experimentPlan = json.optString("experiment_plan"),
                sources = srcs
            )
        }
        return ScienceReport(
            query = query,
            evidenceSummary = raw.trim(),
            hypotheses = emptyList(),
            experimentPlan = "",
            sources = emptyList()
        )
    }

    fun parseWhatIfReport(scenario: String, raw: String): WhatIfReport {
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        val json = if (s >= 0 && e > s) runCatching { JSONObject(raw.substring(s, e + 1)) }.getOrNull() else null
        if (json != null) {
            val options = buildList {
                val arr = json.optJSONArray("options")
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        WhatIfOption(
                            name = o.optString("name", "Option ${i + 1}"),
                            outcome = o.optString("outcome"),
                            benefits = o.optString("benefits"),
                            risks = o.optString("risks"),
                            estimatedCost = o.optString("estimated_cost", "Varies")
                        )
                    )
                }
            }
            return WhatIfReport(
                scenario = scenario,
                options = options,
                assumptions = json.optString("assumptions"),
                uncertaintyNote = json.optString("uncertainty", "Estimates are projections, not guaranteed facts.")
            )
        }
        return WhatIfReport(
            scenario = scenario,
            options = listOf(WhatIfOption("Analysis", raw.trim(), "", "", "Estimate")),
            assumptions = "See full model output above.",
            uncertaintyNote = "Predictions carry uncertainty and should not be treated as guaranteed outcomes."
        )
    }
}
