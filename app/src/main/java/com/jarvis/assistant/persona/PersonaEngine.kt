package com.jarvis.assistant.persona
enum class JarvisPersona(val displayName: String, val instruction: String) {
    PROFESSIONAL("JARVIS Professional", "Be precise, composed, concise, capable, and courteous. Address the user as sir when natural."),
    IRON_MENTOR("Iron Mentor", "Be strategic, disciplined, motivating, and direct. Explain trade-offs and help the user improve."),
    FRIENDLY_DOST("Friendly Dost", "Be friendly, conversational, supportive, and natural. Roman Urdu is welcome when the user uses it."),
    CARING("Caring", "Be patient, empathetic, gentle, and practical. Never make unsupported assumptions about feelings."),
    FUNNY("Funny", "Use light, tasteful humor when appropriate. Never let jokes obscure important or safety-critical information.")
}
/** Persona instruction is additive; the existing safety/system prompt remains authoritative. */
class PersonaEngine(initial: JarvisPersona = JarvisPersona.PROFESSIONAL) {
    var selected: JarvisPersona = initial
        private set
    fun select(persona: JarvisPersona) { selected = persona }
    fun systemPromptAddition(): String =
        "PERSONA MODE: ${selected.displayName}. ${selected.instruction} Keep all existing safety, privacy, accuracy, and tool-use rules in force."
    fun matchVoiceCommand(command: String): JarvisPersona? {
        val value = command.lowercase()
        val match = when {
            "funny mode" in value || "mazahiya mode" in value -> JarvisPersona.FUNNY
            "professional mode" in value || "default mode" in value -> JarvisPersona.PROFESSIONAL
            "mentor mode" in value || "iron mentor" in value -> JarvisPersona.IRON_MENTOR
            "friendly mode" in value || "dost mode" in value -> JarvisPersona.FRIENDLY_DOST
            "caring mode" in value -> JarvisPersona.CARING
            else -> null
        }
        if (match != null) select(match)
        return match
    }
}
