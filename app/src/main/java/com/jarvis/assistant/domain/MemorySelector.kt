package com.jarvis.assistant.domain

import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem

/** Selects only memories with a meaningful lexical or multilingual match to the current prompt. */
object MemorySelector {
    private val wordBreak = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val stopWords = setOf(
        "what", "which", "where", "when", "why", "how", "who", "the", "and", "for", "with",
        "about", "tell", "please", "mera", "meri", "mere", "kya", "hai", "ka", "ki", "ke",
        "ko", "mein", "me", "mujhe", "batao", "bata", "do", "of", "in", "on", "is", "are",
        "کیا", "ہے", "ہیں", "کا", "کی", "کے", "میں", "کو", "اور", "یہ", "وہ", "میرا", "میری",
        "میرے", "مجھے", "آپ", "تم", "سے", "پر", "ایک", "کون", "کب", "کہاں", "کیوں", "کیسے",
        "क्या", "है", "हैं", "का", "की", "के", "में", "को", "और", "यह", "वह", "मेरा", "मेरी",
        "मुझे", "आप", "से", "पर", "एक", "कौन", "कब", "कहाँ", "क्यों", "कैसे"
    )
    private val aliases = mapOf(
        "gari" to "car", "gaari" to "car", "گاڑی" to "car",
        "rang" to "color", "رنگ" to "color", "colour" to "color",
        "shehar" to "city", "shahar" to "city", "شہر" to "city",
        "ghar" to "home", "گھر" to "home",
        "khana" to "food", "khaana" to "food", "کھانا" to "food",
        "pasand" to "favorite", "favourite" to "favorite"
    )

    private fun words(text: String): Set<String> =
        text.lowercase()
            .split(wordBreak)
            .filter { it.length > 2 && it !in stopWords }
            .map { aliases[it] ?: it }
            .toSet()

    fun select(memories: List<MemoryItem>, prompt: String, limit: Int = 8): List<MemoryItem> {
        if (limit <= 0) return emptyList()
        val wanted = words(prompt)
        if (wanted.isEmpty()) return emptyList()

        return memories.map { item ->
            val overlap = words(item.title + " " + item.content).intersect(wanted).size
            val score = overlap * 2 + if (overlap > 0 && item.category == MemoryCategory.PREFERENCE) 1 else 0
            item to score
        }
            .filter { (_, score) -> score > 0 }
            .sortedByDescending { (_, score) -> score }
            .take(limit)
            .map { (item, _) -> item }
    }
}
