package com.jarvis.assistant.ui.components

import com.jarvis.assistant.data.model.AssistantStatus

/** Visual states of the cinematic AI face. Pure Kotlin so the mapping is covered by JVM tests. */
enum class FaceVisualState(val label: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    SPEAKING("SPEAKING"),
    ERROR("OFFLINE")
}

/**
 * Picks the face state. Live activity wins over background status:
 * listening, then speaking, then thinking, then error/offline, otherwise idle.
 */
fun faceVisualStateFor(
    status: AssistantStatus,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean
): FaceVisualState = when {
    isListening || status == AssistantStatus.LISTENING -> FaceVisualState.LISTENING
    isSpeaking || status == AssistantStatus.SPEAKING -> FaceVisualState.SPEAKING
    isThinking || status == AssistantStatus.PROCESSING -> FaceVisualState.THINKING
    status == AssistantStatus.ERROR || status == AssistantStatus.OFFLINE -> FaceVisualState.ERROR
    else -> FaceVisualState.IDLE
}
