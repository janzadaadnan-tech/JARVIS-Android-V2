package com.jarvis.assistant.domain

import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem

/** Picks the saved memories most useful for this prompt, instead of only the newest ones. */
object MemorySelector {

    private val wordBreak = Regex("""[^\p{L}\p{M}\p{N}]+""")

    private fun words(text: String): Set<String> =
        text.lowercase().split(wordBreak).filter { it.length > 2 }.toSet()

    fun select(memories: List<MemoryItem>, prompt: String, limit: Int = 8): List<MemoryItem> {
        val wanted = words(prompt)
        // sortedByDescending is stable, so equally useful memories keep their newest-first order.
        return memories.sortedByDescending { item ->
            val overlap = words(item.title + " " + item.content).count { it in wanted }
            overlap * 2 + if (item.category == MemoryCategory.PREFERENCE) 1 else 0
        }.take(limit)
    }
}
