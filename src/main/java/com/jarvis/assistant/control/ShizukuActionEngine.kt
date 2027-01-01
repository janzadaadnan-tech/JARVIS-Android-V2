package com.jarvis.assistant.control

import com.jarvis.assistant.domain.NavigationAction
import kotlinx.coroutines.delay
import java.util.Locale

/** Safe, narrowly generated shell actions used when Shizuku/Root is available and Accessibility is not. */
object ShizukuActionEngine {
    private suspend fun run(command: String): Result<String> = ShizukuBridge.execute(command)

    suspend fun navigate(action: NavigationAction): String {
        val command = when (action) {
            NavigationAction.BACK -> "input keyevent 4"
            NavigationAction.HOME -> "input keyevent 3"
            NavigationAction.RECENTS -> "input keyevent 187"
            NavigationAction.NOTIFICATIONS -> "cmd statusbar expand-notifications"
            NavigationAction.SCROLL_DOWN, NavigationAction.SCROLL_UP,
            NavigationAction.SCROLL_DOWN_SMALL, NavigationAction.SCROLL_UP_SMALL -> {
                val down = action == NavigationAction.SCROLL_DOWN || action == NavigationAction.SCROLL_DOWN_SMALL
                val small = action == NavigationAction.SCROLL_DOWN_SMALL || action == NavigationAction.SCROLL_UP_SMALL
                val sizeText = run("wm size").getOrDefault("")
                val match = Regex("(\\d+)x(\\d+)").findAll(sizeText).lastOrNull()
                val width = match?.groupValues?.get(1)?.toIntOrNull() ?: 1080
                val height = match?.groupValues?.get(2)?.toIntOrNull() ?: 2400
                val x = width / 2
                // Full page: 3/4 to 1/4 of the height. Small: a 30% swipe, from 65% to 35%.
                val startY = if (small) {
                    if (down) height * 65 / 100 else height * 35 / 100
                } else {
                    if (down) height * 3 / 4 else height / 4
                }
                val endY = if (small) {
                    if (down) height * 35 / 100 else height * 65 / 100
                } else {
                    if (down) height / 4 else height * 3 / 4
                }
                "input swipe $x $startY $x $endY 380"
            }
        }
        return run(command).getOrThrow().ifBlank { "Action sent through Shizuku." }
    }

    suspend fun tapText(label: String): String {
        val target = findNode(label) ?: error("I couldn't find '$label' on the current screen.")
        val bounds = target.second
        val x = (bounds[0] + bounds[2]) / 2
        val y = (bounds[1] + bounds[3]) / 2
        run("input tap $x $y").getOrThrow()
        return "Tapped '$label' using Shizuku."
    }

    suspend fun tapResult(index: Int): String {
        require(index in 1..10) { "Result number must be between 1 and 10." }
        val xml = run("uiautomator dump /sdcard/window.xml >/dev/null 2>&1; cat /sdcard/window.xml").getOrThrow()
        val clickableBounds = Regex("<node\\b[^>]*>").findAll(xml).mapNotNull { match ->
            val tag = match.value
            if (!attribute(tag, "clickable").equals("true", ignoreCase = true)) return@mapNotNull null
            val values = Regex("\\d+").findAll(attribute(tag, "bounds")).mapNotNull { it.value.toIntOrNull() }.toList()
            if (values.size == 4) values.toIntArray() else null
        }.toList()
        val bounds = clickableBounds.getOrNull(index - 1)
            ?: error("I couldn't find clickable result $index on the current screen.")
        run("input tap ${(bounds[0] + bounds[2]) / 2} ${(bounds[1] + bounds[3]) / 2}").getOrThrow()
        return "Tapped result $index using Shizuku."
    }

    suspend fun toggle(target: String, enabled: Boolean): String {
        val state = if (enabled) "enable" else "disable"
        val command = when (target.trim().lowercase(Locale.ROOT)) {
            "wifi" -> "svc wifi $state"
            "bluetooth" -> "cmd bluetooth_manager $state"
            "dnd" -> "cmd notification set_dnd ${if (enabled) "on" else "off"}"
            else -> error("Shizuku toggle is not supported for '$target'.")
        }
        return run(command).getOrThrow().ifBlank { "${target.replaceFirstChar { it.uppercase() }} ${if (enabled) "enabled" else "disabled"} through Shizuku." }
    }

    suspend fun longPressText(label: String): String {
        val target = findNode(label) ?: error("I couldn't find '$label' on the current screen.")
        val b = target.second
        val x = (b[0] + b[2]) / 2
        val y = (b[1] + b[3]) / 2
        run("input swipe $x $y $x $y 850").getOrThrow()
        return "Long-pressed '$label' using Shizuku."
    }

    suspend fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int): String {
        require(listOf(fromX, fromY, toX, toY).all { it in 0..100 }) { "Swipe coordinates must be between 0 and 100 percent." }
        val sizeText = run("wm size").getOrDefault("")
        val match = Regex("(\\d+)x(\\d+)").findAll(sizeText).lastOrNull()
        val width = match?.groupValues?.get(1)?.toIntOrNull() ?: 1080
        val height = match?.groupValues?.get(2)?.toIntOrNull() ?: 2400
        val command = "input swipe ${width * fromX / 100} ${height * fromY / 100} ${width * toX / 100} ${height * toY / 100} 450"
        run(command).getOrThrow()
        return "Swiped the screen using Shizuku."
    }
    suspend fun typeText(text: String, submit: Boolean = false): String {
        require(text.isNotBlank()) { "Tell me what to type." }
        val escaped = text.replace("%", "%25").replace(" ", "%s")
        val quoted = "'" + escaped.replace("'", "'\\''") + "'"
        run("input text $quoted").getOrThrow()
        if (submit) run("input keyevent 66").getOrThrow()
        return if (submit) "Typed and submitted the text." else "Typed the text."
    }

    suspend fun searchCurrentApp(query: String): String {
        require(query.isNotBlank()) { "Tell me what to search for." }
        val search = findNode("search") ?: findNode("search box") ?: error("I couldn't find a search control on this screen.")
        val b = search.second
        run("input tap ${(b[0] + b[2]) / 2} ${(b[1] + b[3]) / 2}").getOrThrow()
        delay(350)
        typeText(query, submit = true)
        return "Searched for '$query' in the current app."
    }

    private suspend fun findNode(query: String): Pair<String, IntArray>? {
        val xml = run("uiautomator dump /sdcard/window.xml >/dev/null 2>&1; cat /sdcard/window.xml").getOrThrow()
        val needle = query.trim().lowercase(Locale.ROOT)
        val nodeRegex = Regex("<node\\b[^>]*>")
        for (node in nodeRegex.findAll(xml)) {
            val tag = node.value
            val text = attribute(tag, "text")
            val desc = attribute(tag, "content-desc")
            if (needle.isNotBlank() && !text.contains(needle, true) && !desc.contains(needle, true)) continue
            val boundsText = attribute(tag, "bounds")
            val values = Regex("\\d+").findAll(boundsText).mapNotNull { it.value.toIntOrNull() }.toList()
            if (values.size == 4) return (text.ifBlank { desc } to values.toIntArray())
        }
        return null
    }

    private fun attribute(tag: String, name: String): String {
        val pattern = Regex("""\b${Regex.escape(name)}="([^"]*)"""")
        val value = pattern.find(tag)?.groupValues?.get(1).orEmpty()
        return value.replace("&amp;", "&").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
    }
}
