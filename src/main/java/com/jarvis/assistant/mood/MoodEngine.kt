package com.jarvis.assistant.mood
enum class JarvisMood { HAPPY, SAD, ANGRY, TIRED, EXCITED, NOSTALGIC, ROMANTIC, NEUTRAL }
data class MoodResult(val mood: JarvisMood, val confidence: Float, val suggestedReplyStyle: String)
/** Local transcript heuristic only; it does not infer health conditions or record audio. */
class MoodEngine {
    fun analyze(transcript: String): MoodResult {
        val text = transcript.lowercase()
        val (mood, confidence) = when {
            listOf("bohat khush", "happy", "great", "awesome", "shukr", "mazay").any { text.contains(it) } -> JarvisMood.HAPPY to .72f
            listOf("excited", "can't wait", "zabardast", "lets go", "woohoo").any { text.contains(it) } -> JarvisMood.EXCITED to .76f
            listOf("ghussa", "angry", "furious", "gussa").any { text.contains(it) } -> JarvisMood.ANGRY to .70f
            listOf("thak", "tired", "exhausted", "neend", "sleepy").any { text.contains(it) } -> JarvisMood.TIRED to .68f
            listOf("udaas", "sad", "alone", "depressed", "dil nahi").any { text.contains(it) } -> JarvisMood.SAD to .68f
            listOf("yaad", "nostalgia", "bachpan", "miss those days").any { text.contains(it) } -> JarvisMood.NOSTALGIC to .62f
            listOf("mohabbat", "romantic", "love you", "ishq").any { text.contains(it) } -> JarvisMood.ROMANTIC to .62f
            else -> JarvisMood.NEUTRAL to .50f
        }
        val style = when (mood) {
            JarvisMood.SAD, JarvisMood.TIRED -> "Use a gentle, patient, reassuring tone. Do not over-assume."
            JarvisMood.ANGRY -> "Stay calm, concise, respectful, and solution-focused."
            JarvisMood.HAPPY, JarvisMood.EXCITED -> "Match positive energy while staying clear."
            JarvisMood.NOSTALGIC -> "Use a warm, reflective tone."
            JarvisMood.ROMANTIC -> "Be warm but maintain respectful boundaries."
            JarvisMood.NEUTRAL -> "Use the default professional JARVIS tone."
        }
        return MoodResult(mood, confidence, style)
    }
}
