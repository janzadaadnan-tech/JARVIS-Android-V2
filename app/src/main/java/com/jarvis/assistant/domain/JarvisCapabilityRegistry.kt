package com.jarvis.assistant.domain

/**
 * Single source of truth for features already built into JARVIS Android V2.
 * Injected into chat system context so the assistant never claims missing modules.
 */
object JarvisCapabilityRegistry {

    data class Capability(
        val id: String,
        val title: String,
        val howToUse: String,
        val voiceTriggers: List<String> = emptyList()
    )

    val capabilities: List<Capability> = listOf(
        Capability(
            id = "core_assistant",
            title = "Main Assistant / Chat",
            howToUse = "Voice or text chat on the Assistant tab. Hands-Free / FFL also routes conversation here.",
            voiceTriggers = listOf("jarvis", "baat karo", "chat", "sunao")
        ),
        Capability(
            id = "hands_free",
            title = "Hands-Free / FFL mode",
            howToUse = "Enable continuous listening from home or Controls. Wake word and continuous STT stay active.",
            voiceTriggers = listOf("hands free on", "ffl on", "listening mode")
        ),
        Capability(
            id = "language_modes",
            title = "Language modes",
            howToUse = "Only two modes: ENGLISH (pure English) and ROMAN ENGLISH (Latin-script Roman Urdu). Never answer in Urdu or Hindi script.",
            voiceTriggers = listOf("english mode", "roman english", "roman urdu")
        ),
        Capability(
            id = "memory_tasks",
            title = "Memory and Tasks",
            howToUse = "Memory and Tasks tabs store local encrypted notes, preferences, reminders and alarms.",
            voiceTriggers = listOf("yaad rakh", "remember", "reminder", "alarm")
        ),
        Capability(
            id = "radar",
            title = "RADAR / Global Map",
            howToUse = "Iron Man Suite RADAR: tactical, street, terrain, satellite, offline globe, HUD overlay, search, tap-to-inspect, weather card.",
            voiceTriggers = listOf("radar dikhao", "map kholo", "globe", "satellite")
        ),
        Capability(
            id = "nav",
            title = "Live Navigation",
            howToUse = "Internal OSRM routing with walking/cycle/bike/car/transit modes, cyan route line, two-line summary and Google Maps deep link. Origin is live GPS.",
            voiceTriggers = listOf("rasta batao", "navigate", "mujhe jana hai", "route")
        ),
        Capability(
            id = "cctv",
            title = "CCTV / Live Cams",
            howToUse = "Worldwide public road/surveillance camera discovery near map center or search, live viewer when a real feed URL exists, plus private RTSP/HLS/ONVIF cameras the user adds.",
            voiceTriggers = listOf("live cctv", "cameras dhoondo", "cctv dikhao")
        ),
        Capability(
            id = "gest",
            title = "GEST gesture control",
            howToUse = "Gesture control module in the Iron Man Suite hub.",
            voiceTriggers = listOf("gesture", "gest on")
        ),
        Capability(
            id = "avatar",
            title = "Avatar",
            howToUse = "Holographic blue JARVIS face with listening/thinking/speaking visual states.",
            voiceTriggers = listOf("avatar dikhao")
        ),
        Capability(
            id = "world_3d",
            title = "3D World",
            howToUse = "3D World camera/map surface with search, inspect, route and CCTV pins.",
            voiceTriggers = listOf("3d world", "3d world kholo")
        ),
        Capability(
            id = "iron_man_suite",
            title = "Iron Man Suite",
            howToUse = "Hub for CORE, RADAR, NAV, CCTV, GEST, AVATAR, 3D WORLD and related tools. Open from home / suite entry.",
            voiceTriggers = listOf("iron man mode", "suite kholo", "hud on")
        ),
        Capability(
            id = "phone_control",
            title = "Phone control and app automation",
            howToUse = "Open installed apps by name, volume/brightness/media/flashlight, accessibility-driven scroll/tap/type when AccessibilityService is enabled.",
            voiceTriggers = listOf("kholo", "open", "scroll", "volume", "flashlight")
        ),
        Capability(
            id = "vision_xray",
            title = "Vision / X-ray style camera",
            howToUse = "Camera vision with MediaPipe hand/face tracking and simulated X-ray-inspired overlays. Not a medical radiograph.",
            voiceTriggers = listOf("xray", "x-ray", "vision mode")
        ),
        Capability(
            id = "creator",
            title = "Creator tools",
            howToUse = "YouTube creator / VidIQ related studio screens when configured.",
            voiceTriggers = listOf("youtube studio", "creator")
        )
    )

    /** Compact manifest for system prompts and persistent memory context. */
    fun systemPromptManifest(): String = buildString {
        appendLine("INTERNAL CAPABILITY REGISTRY (always true for this app build):")
        appendLine("You already include these modules. Never say a listed feature is missing or tell the user to use only external Google Maps when internal NAV/RADAR exists.")
        capabilities.forEach { cap ->
            append("- ")
            append(cap.title)
            append(": ")
            append(cap.howToUse)
            if (cap.voiceTriggers.isNotEmpty()) {
                append(" Triggers: ")
                append(cap.voiceTriggers.joinToString(", "))
            }
            appendLine()
        }
        appendLine("When the user asks to open a module, confirm briefly and describe the in-app path. Prefer internal tools over external apps when both exist.")
    }

    fun matchFeatureQuery(query: String): Capability? {
        val q = query.lowercase()
        return capabilities.firstOrNull { cap ->
            cap.title.lowercase() in q ||
                cap.id.replace('_', ' ') in q ||
                cap.voiceTriggers.any { it in q }
        }
    }
}
