package com.jarvis.assistant.control

import com.jarvis.assistant.domain.NavigationAction

/** One step the screen agent wants to take, as read from the AI's JSON reply. */
sealed class AgentAction {
    data class Tap(val label: String) : AgentAction()
    data class Type(val text: String) : AgentAction()
    data class Search(val query: String) : AgentAction()
    data class OpenApp(val name: String) : AgentAction()
    data class Navigate(val action: NavigationAction) : AgentAction()
    data class Done(val message: String) : AgentAction()
    /** The user is talking to JARVIS, not asking it to operate the phone. */
    data object Chat : AgentAction()
    data class Unknown(val raw: String) : AgentAction()
}

/**
 * Pure logic for the screen agent: builds the prompt, reads the AI's reply, and decides which steps
 * must stop for the user. No Android types here, so it can be unit tested.
 */
object ScreenAgentPlanner {
    const val MAX_STEPS = 8
    const val MAX_CONSECUTIVE_FAILURES = 2

    private val actionRegex = Regex("\"action\"\\s*:\\s*\"([a-z_]+)\"", RegexOption.IGNORE_CASE)
    private val argRegex = Regex("\"arg\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Steps that touch money, messages, calls, deletion, permissions or passwords are never done automatically. */
    private val sensitiveWords = listOf(
        "send", "pay", "payment", "buy", "purchase", "order", "checkout", "delete", "remove",
        "uninstall", "install", "transfer", "withdraw", "call", "confirm", "submit", "password",
        "otp", "pin", "login", "log in", "sign in", "logout", "factory reset", "reset", "format",
        "wipe", "allow", "deny", "accept", "bhejo", "bhejein", "kharido", "hatao", "mitao"
    )
    private val sensitiveRegex = Regex(
        "\\b(" + sensitiveWords.joinToString("|") { Regex.escape(it) } + ")\\b",
        RegexOption.IGNORE_CASE
    )

    fun prompt(goal: String, screen: List<String>, lastResult: String?, step: Int): String {
        val visible = screen.take(60).joinToString("\n") { "- $it" }.ifBlank { "- (no readable text)" }
        return buildString {
            appendLine("You control an Android phone for the user. Decide the single NEXT step.")
            appendLine("Reply with ONLY one JSON object, no other text:")
            appendLine("{\"action\":\"tap|type|search|open_app|back|home|scroll_down|scroll_up|done|chat\",\"arg\":\"...\"}")
            appendLine("Rules:")
            appendLine("- tap: arg must be text that is exactly visible on the screen below.")
            appendLine("- type: arg is the text to type into the focused or first editable field.")
            appendLine("- search: arg is what to search for; it opens the app's search box, types and submits.")
            appendLine("- open_app: arg is the app name. back/home/scroll_down/scroll_up need arg \"\".")
            appendLine("- done: arg is a short message for the user saying what was finished.")
            appendLine("- chat: use only if the user is just talking and not asking you to operate the phone.")
            appendLine("- Never tap buttons that send, pay, delete, confirm, allow or log in. Use done and say the user must press it.")
            appendLine()
            appendLine("User request: $goal")
            appendLine("Step: $step of ${MAX_STEPS}")
            if (!lastResult.isNullOrBlank()) appendLine("Result of last step: $lastResult")
            appendLine("Visible screen text:")
            append(visible)
        }
    }

    /** Reads the first action in the reply. Anything that does not parse becomes [AgentAction.Unknown]. */
    fun parse(reply: String): AgentAction {
        val action = actionRegex.find(reply)?.groupValues?.get(1)?.lowercase()
            ?: return AgentAction.Unknown(reply.take(160))
        val arg = argRegex.find(reply)?.groupValues?.get(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\\\", "\\")
            ?.trim()
            .orEmpty()
        return when (action) {
            "tap" -> if (arg.isEmpty()) AgentAction.Unknown(reply.take(160)) else AgentAction.Tap(arg)
            "type" -> if (arg.isEmpty()) AgentAction.Unknown(reply.take(160)) else AgentAction.Type(arg)
            "search" -> if (arg.isEmpty()) AgentAction.Unknown(reply.take(160)) else AgentAction.Search(arg)
            "open_app" -> if (arg.isEmpty()) AgentAction.Unknown(reply.take(160)) else AgentAction.OpenApp(arg)
            "back" -> AgentAction.Navigate(NavigationAction.BACK)
            "home" -> AgentAction.Navigate(NavigationAction.HOME)
            "scroll_down" -> AgentAction.Navigate(NavigationAction.SCROLL_DOWN)
            "scroll_up" -> AgentAction.Navigate(NavigationAction.SCROLL_UP)
            "done" -> AgentAction.Done(arg.ifEmpty { "Done." })
            "chat" -> AgentAction.Chat
            else -> AgentAction.Unknown(reply.take(160))
        }
    }

    /** Returns why an action must be stopped for the user, or null when it may run. */
    fun sensitiveReason(action: AgentAction): String? {
        val text = when (action) {
            is AgentAction.Tap -> action.label
            is AgentAction.Type -> action.text
            is AgentAction.OpenApp -> action.name
            else -> return null
        }
        val hit = sensitiveRegex.find(text)?.value ?: return null
        return "the step mentions \"$hit\""
    }
}
