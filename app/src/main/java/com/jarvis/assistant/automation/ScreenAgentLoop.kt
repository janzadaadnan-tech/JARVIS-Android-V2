package com.jarvis.assistant.automation

import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.control.AgentAction
import com.jarvis.assistant.control.ScreenAgentPlanner
import com.jarvis.assistant.domain.NavigationAction

/** What the Observe -> Plan -> Act loop needs from the phone and the AI. */
interface AgentPhone {
    fun observe(): List<ScreenNode>
    fun foregroundPackage(): String?
    /** The AI's next-step reply, or null when the backend cannot be reached. */
    suspend fun ask(prompt: String): String?
    /** Screenshot fallback for screens with no readable elements. */
    suspend fun locate(description: String): Pair<Int, Int>?
    suspend fun tap(node: ScreenNode): ActionOutcome
    suspend fun tapText(label: String): ActionOutcome
    suspend fun tapPoint(x: Int, y: Int): ActionOutcome
    suspend fun type(text: String): ActionOutcome
    suspend fun navigate(action: NavigationAction): ActionOutcome
    suspend fun openApp(name: String): ActionOutcome
    suspend fun settle()
}

/** [chat] means the message was conversation, so the caller should answer it normally. */
data class AgentResult(val message: String, val success: Boolean, val chat: Boolean = false)

/** Observes the screen, asks for one step, runs it, checks it and repeats, with hard limits. */
class ScreenAgentLoop(private val phone: AgentPhone) {

    suspend fun run(goal: String, done: List<String> = emptyList()): AgentResult {
        val history = done.toMutableList()
        var failures = 0
        var visionUsed = 0
        for (step in 1..ScreenAgentPlanner.MAX_STEPS) {
            val nodes = phone.observe()
            val elements = ScreenAgentPlanner.describe(nodes)
            val reply = phone.ask(
                ScreenAgentPlanner.observationPrompt(goal, phone.foregroundPackage().orEmpty(), elements, history, step)
            ) ?: return AgentResult("I couldn't reach the AI, so I stopped.", false)
            val action = ScreenAgentPlanner.parse(reply)
            if (action is AgentAction.Chat) {
                return if (step == 1) AgentResult("", true, chat = true)
                else AgentResult("I stopped; I can't confirm the task is finished.", false)
            }
            val element = (action as? AgentAction.TapElement)?.let { nodes.getOrNull(it.index) }
            ScreenAgentPlanner.sensitiveReason(action, goal, element?.label.orEmpty())?.let {
                return AgentResult("I stopped before this step because $it. Please do that step yourself.", false)
            }
            val outcome: ActionOutcome = when (action) {
                is AgentAction.TapElement -> if (element == null || element.password) {
                    ActionOutcome.Failed("There is no element ${action.index}.")
                } else phone.tap(element)
                is AgentAction.Tap -> phone.tapText(action.label)
                is AgentAction.Type -> phone.type(action.text)
                is AgentAction.Navigate -> phone.navigate(action.action)
                is AgentAction.OpenApp -> phone.openApp(action.name)
                is AgentAction.Done -> return AgentResult(action.message, failures == 0)
                else -> {
                    // Custom-drawn screens give the AI nothing to choose from: look at a screenshot.
                    val point = if (elements.size < 3 && visionUsed++ < 2) {
                        phone.locate("what to tap next for this request: $goal")
                    } else null
                    if (point == null) return AgentResult("I couldn't work out the next step, so I stopped.", false)
                    phone.tapPoint(point.first, point.second)
                }
            }
            val label = element?.label?.take(40) ?: action.toString().take(60)
            when (outcome) {
                is ActionOutcome.Verified -> { history += "OK: $label"; failures = 0 }
                is ActionOutcome.Unverified -> { history += "UNCLEAR: $label"; failures++ }
                is ActionOutcome.Failed -> { history += "FAILED: $label ${outcome.message}"; failures++ }
            }
            if (failures >= ScreenAgentPlanner.MAX_CONSECUTIVE_FAILURES) {
                return AgentResult("I couldn't finish this. Last result: ${history.last()}", false)
            }
            phone.settle()
        }
        return AgentResult("I stopped after ${ScreenAgentPlanner.MAX_STEPS} steps without finishing.", false)
    }
}
