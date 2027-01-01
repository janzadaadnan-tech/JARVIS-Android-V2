package com.jarvis.assistant.automation

/**
 * Common buttons found by meaning, in any app. [spoken] matches what the user says; [labels] matches
 * the button's visible text, content description or view id.
 */
enum class ButtonIntent(spoken: String, labels: String) {
    LIKE("like|لائک|लाइक", "like|heart|پسند|लाइक"),
    SUBSCRIBE("subscribe|سبسکرائب|सब्सक्राइब", "subscribe|سبسکرائب|सदस्यता"),
    FOLLOW("follow|فالو|फॉलो", "follow|فالو|फ़ॉलो|फॉलो"),
    SHARE("share|شیئر|शेयर", "share|شیئر|शेयर|साझा"),
    COMMENT("comment|کمنٹ|कमेंट", "comment|تبصرہ|कमेंट|टिप्पणी"),
    REPLY("reply|جواب|रिप्लाई", "reply|جواب|जवाब"),
    SEND("send|bhejo|bhej do|بھیجو|بھیج دو|भेजो|भेज दो", "send|بھیجیں|भेजें"),
    DOWNLOAD("download|ڈاؤنلوڈ|डाउनलोड", "download|save offline|ڈاؤن لوڈ|डाउनलोड");

    private val verbs = """(?:\s+(?:karo|karein|kardo|kar do|کرو|کر دو|करो|कर दो|button|بٹن|बटन|dabao|دباؤ|दबाओ|par click karo|pe click karo))"""
    private val objects = """(?:(?:is|iss|yeh|ye|this|the|اس|इस)\s+)?(?:(?:video|post|photo|reel|channel|song|message|ویڈیو|वीडियो)\s+(?:ko\s+)?)?"""
    private val command = Regex(
        if (name == "SEND") """^$objects(?:$spoken)$verbs*(?:\s+(?:it|message|button))?$"""
        else """^(?:$objects(?:$spoken)$verbs+|(?:$spoken)\s+(?:it|this|the)(?:\s+(?:video|post|photo|reel|channel|song|button))?|(?:click|tap|press|hit)\s+(?:on\s+)?(?:the\s+)?(?:$spoken)(?:\s+button)?)$""",
        RegexOption.IGNORE_CASE
    )
    private val label = Regex("""(?<![\p{L}])(?:$labels)(?![\p{L}])""", RegexOption.IGNORE_CASE)
    private val undo = Regex("""\b(?:unlike|dislike|unsubscribe|unfollow|liked|subscribed|following|followers|likes|comments|shares|downloads)\b""", RegexOption.IGNORE_CASE)

    fun isSpoken(clause: String): Boolean = command.matches(clause.trim())

    /** The best control for this intent: a clickable one with the shortest matching label. */
    fun find(nodes: List<ScreenNode>): ScreenNode? = nodes
        .filter { !it.editable && it.width > 0 && it.height > 0 }
        .filter {
            val id = it.viewId.substringAfterLast('/').replace('_', ' ')
            !undo.containsMatchIn(it.label) && (label.containsMatchIn(it.label) || label.containsMatchIn(id))
        }
        .minByOrNull { (if (it.clickable) 0 else 10_000) + it.label.length }
}
