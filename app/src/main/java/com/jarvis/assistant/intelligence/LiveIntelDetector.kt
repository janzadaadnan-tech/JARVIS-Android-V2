package com.jarvis.assistant.intelligence

/**
 * Deterministic multilingual detector for queries that need live internet intelligence
 * (current news, prices, sports scores, weather, live updates, or "who is the current ...")
 * so JARVIS routes them to Worker POST /intel instead of /chat.
 */
object LiveIntelDetector {

    private val weatherKeywords = Regex(
        """(?i)\b(?:weather|forecast|temperature|temp|mausam|barish|rain\s+chance|humidity)\b|موسم|بارش|درجہ\s*حرارت|मौसम|बारिश|तापमान"""
    )

    private val weatherCityRegex = Regex(
        """(?i)(?:weather|forecast|temperature|temp|mausam)\s+(?:in|of|at|for|mein|ka|ki|ke)\s+([A-Za-z\u0600-\u06FF\u0900-\u097F][A-Za-z\u0600-\u06FF\u0900-\u097F\s\-]{1,40})"""
    )

    private val weatherCityBeforeRegex = Regex(
        """(?i)^([A-Za-z\u0600-\u06FF\u0900-\u097F][A-Za-z\u0600-\u06FF\u0900-\u097F\s\-]{1,40}?)\s+(?:ka|ki|ke|mein|me|का|की|के|में|کا|کی|کے|میں)\s+(?:weather|forecast|temperature|mausam|موسم|मौसम)"""
    )

    private val liveIntelKeywords = Regex(
        """(?i)\b(?:latest\s+news|today'?s?\s+news|breaking\s+news|top\s+headlines|headlines|current\s+news|news\s+today|news\s+update|what\s+happened\s+today|aaj\s+ki\s+news|aaj\s+ki\s+khabar|taza\s+khabar|taaza\s+khabar|current\s+events|live\s+score|match\s+score|cricket\s+score|football\s+score|who\s+won|match\s+result|stock\s+price|share\s+price|bitcoin\s+price|btc\s+price|crypto\s+price|gold\s+rate|gold\s+price|dollar\s+(?:ka\s+)?rate|usd\s*(?:to|\/|vs)?\s*pkr|pkr\s+(?:ka\s+)?rate|inr\s+rate|exchange\s+rate|currency\s+rate|fuel\s+price|petrol\s+price|aaj\s+ka\s+rate|aaj\s+(?:usd|dollar|gold|sona|petrol)|price\s+today|rate\s+today|who\s+is\s+the\s+current|current\s+president|current\s+prime\s+minister|current\s+pm|current\s+ceo|current\s+champion|latest\s+update|latest\s+version|right\s+now|today'?s?\s+match|live\s+news|latest\s+tech\s+news|latest\s+technology\s+news|search\s+the\s+web|google\s+pe|internet\s+se|live\s+search|latest\s+in)\b|آج\s+کی\s+خبریں|تازہ\s+خبر|لائیو\s+سکور|آج\s+کا\s+ریٹ|آج\s+ڈالر|ڈالر\s+کا\s+ریٹ|ڈالر\s+کی\s+قیمت|امریکی\s+ڈالر\s+کا\s+ریٹ|روپے\s+کے\s+مقابلے\s+میں\s+ڈالر|سونے\s+کا\s+ریٹ|آج\s+کی\s+قیمت|موجودہ\s+ریٹ|आज\s+की\s+खबर|ताजा\s+खबर|लाइव\s+स्कोर|आज\s+का\s+भाव|डॉलर\s+रेट|सोने\s+का\s+भाव"""
    )

    private val freshNewsPattern = Regex(
        """(?i)\b(?:news|headlines|khabar|khabrein|score|rate|price|today|latest|breaking|current)\b|خبر|سکور|ریٹ|खबर|स्कोर|रेट"""
    )

    fun isWeatherQuery(rawText: String): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false
        return weatherKeywords.containsMatchIn(text)
    }

    fun extractWeatherCity(rawText: String): String? {
        val text = rawText.trim().replace(Regex("""[?!.,،।]+$"""), "")
        val trailingNoise = Regex(
            """(?i)\s+(?:today|tonight|tomorrow|now|right\s+now|aaj|kal|kaisa\s+hai|kaise\s+hai|batao|bata\s+do|please|hai|is\s+it|weather|forecast|mausam).*$"""
        )
        weatherCityRegex.find(text)?.groupValues?.getOrNull(1)?.let { match ->
            val clean = match.replace(trailingNoise, "").trim()
            if (clean.length >= 2 && clean.lowercase() !in setOf("my", "here", "the", "today", "aaj", "tomorrow", "kal")) {
                return clean
            }
        }
        weatherCityBeforeRegex.find(text)?.groupValues?.getOrNull(1)?.let { match ->
            val clean = match
                .replace(Regex("""(?i)^(?:jarvis|hey|ok|what\s+is|aaj|kal|please|tell\s+me|check)\s+"""), "")
                .replace(trailingNoise, "")
                .trim()
            if (clean.length >= 2 && clean.lowercase() !in setOf("my", "here", "the", "today", "aaj", "tomorrow", "kal")) {
                return clean
            }
        }
        return null
    }

    fun isLiveIntelQuery(rawText: String): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false
        if (isWeatherQuery(text)) return true
        if (liveIntelKeywords.containsMatchIn(text)) return true
        // Catch natural questions combining a question cue + current/today/live/latest marker
        val lower = text.lowercase()
        val hasTodayMarker = lower.contains("today") || lower.contains("right now") || lower.contains("latest") || lower.contains("current")
        val hasTopicHint = freshNewsPattern.containsMatchIn(text) && (lower.startsWith("what") || lower.startsWith("who") || lower.startsWith("any") || lower.startsWith("tell me") || lower.startsWith("show me") || lower.startsWith("kya") || lower.startsWith("aaj"))
        return hasTodayMarker && hasTopicHint
    }
}
