package com.jarvis.assistant.automation

/** Android-free copy of an accessibility node, so the layout rules can be unit tested. */
data class ScreenNode(
    val text: String = "",
    val description: String = "",
    val viewId: String = "",
    val hint: String = "",
    val editable: Boolean = false,
    val clickable: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val className: String = "",
    val scrollable: Boolean = false,
    val checkable: Boolean = false,
    val checked: Boolean = false,
    val password: Boolean = false
) {
    val label: String get() = listOf(text, description, hint).filter { it.isNotBlank() }.joinToString(" ")
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

object ScreenHeuristics {

    private val searchWords = Regex("""search|تلاش|खोज|सर्च""", RegexOption.IGNORE_CASE)
    private val videoMeta = Regex("""\bviews?\b|\bago\b|\bminutes?\b|\bseconds?\b|play video""", RegexOption.IGNORE_CASE)
    private val advert = Regex("""\bsponsored\b|\bad\b|\bshorts\b""", RegexOption.IGNORE_CASE)

    /** The search icon or box: match by label, hint or view id; prefer the highest on screen. */
    fun searchControl(nodes: List<ScreenNode>): ScreenNode? = nodes
        .filter { !it.editable && it.width > 0 && it.height > 0 }
        .filter {
            searchWords.containsMatchIn(it.label) ||
                it.viewId.substringAfterLast('/').contains("search", ignoreCase = true)
        }
        .filter { !it.label.contains("voice", ignoreCase = true) }
        .minByOrNull { it.top * 2 + if (it.clickable) 0 else 1 }

    /** Content rows or thumbnails below the toolbar, top to bottom, without adverts. */
    fun results(nodes: List<ScreenNode>, screenWidth: Int, screenHeight: Int): List<ScreenNode> {
        val content = nodes.filter {
            it.clickable && !it.editable &&
                it.top >= screenHeight * 0.10f && it.centerY <= screenHeight * 0.92f &&
                it.width >= screenWidth * 0.40f && it.height >= screenHeight * 0.06f &&
                !advert.containsMatchIn(it.label)
        }
        // Photo and product grids have narrow cells; use them only when there are no wide rows.
        val cells = content.ifEmpty {
            nodes.filter {
                it.clickable && !it.editable && it.top >= screenHeight * 0.10f && it.centerY <= screenHeight * 0.90f &&
                    it.width >= screenWidth * 0.22f && it.height >= screenHeight * 0.08f && !advert.containsMatchIn(it.label)
            }
        }
        if (content.isEmpty()) return cells.sortedWith(compareBy<ScreenNode> { it.top }.thenBy { it.left })
        val videos = content.filter { videoMeta.containsMatchIn(it.label) }
        val chosen = videos.ifEmpty { content }
        // A row and its thumbnail overlap; count them once.
        val rows = mutableListOf<ScreenNode>()
        chosen.sortedWith(compareBy<ScreenNode> { it.top }.thenBy { it.left }).forEach { node ->
            if (rows.none { node.centerY >= it.top && node.centerY <= it.bottom }) rows += node
        }
        return rows
    }

    /** Reads {"x":50,"y":20} (screen percentages) from a vision reply. */
    fun parseVisionPoint(reply: String): Pair<Int, Int>? {
        val x = Regex("\"x\"\\s*:\\s*(\\d{1,3})").find(reply)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val y = Regex("\"y\"\\s*:\\s*(\\d{1,3})").find(reply)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (x in 0..100 && y in 0..100) x to y else null
    }
}
