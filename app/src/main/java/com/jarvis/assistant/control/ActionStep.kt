package com.jarvis.assistant.control

/**
 * One primitive step of a planned sequence. Produced either by the Groq JSON planner or by
 * the local compound-sentence segmenter, so both paths feed the same executor.
 */
sealed class ActionStep {
    data class OpenApp(val app: String) : ActionStep()
    data class WaitUi(val target: String, val timeoutMs: Long = 4_000L) : ActionStep()
    data object TapSearch : ActionStep()
    data class TypeText(val text: String) : ActionStep()
    data object SubmitSearch : ActionStep()
    data class ClickFirstResult(val resultType: String) : ActionStep()
    data class ClickByText(val text: String) : ActionStep()
    data class ClickButton(val target: String) : ActionStep()
    data class Comment(val text: String) : ActionStep()
    data class Scroll(val direction: String, val amount: String) : ActionStep()
    data object Stop : ActionStep()
    data class Camera(val op: String) : ActionStep()
    data class MediaControl(val op: String) : ActionStep()
    data class SeekMedia(val seconds: Int, val forward: Boolean) : ActionStep()
    data class SystemControl(val target: String, val value: String) : ActionStep()
    /** Alarm in 24-hour time, set through the clock app's AlarmClock intent. */
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "JARVIS alarm") : ActionStep()
    data class SetTimer(val seconds: Int, val label: String = "JARVIS timer") : ActionStep()
    data class SetReminder(val text: String) : ActionStep()

    /** Alarms, timers, reminders and phone toggles never touch the screen, so they run before UI steps. */
    fun isNonUi(): Boolean = this is SetAlarm || this is SetTimer || this is SetReminder ||
        this is MediaControl || this is SystemControl

    /** Short Hinglish label shown in the hands-free log. */
    fun describe(): String = when (this) {
        is OpenApp -> "app kholo: $app"
        is WaitUi -> "$target ka intezar"
        TapSearch -> "search box tap"
        is TypeText -> "likho: $text"
        SubmitSearch -> "search submit"
        is ClickFirstResult -> "pehla $resultType tap"
        is ClickByText -> "\"$text\" tap"
        is ClickButton -> "$target button"
        is Comment -> "comment: $text"
        is Scroll -> "scroll $direction ($amount)"
        Stop -> "stop"
        is Camera -> "camera $op"
        is MediaControl -> "media $op"
        is SeekMedia -> "seek ${if (forward) "forward" else "back"} $seconds seconds"
        is SystemControl -> "$target = $value"
        is SetAlarm -> "alarm %02d:%02d set".format(hour, minute)
        is SetTimer -> "timer ${seconds}s"
        is SetReminder -> "reminder: $text"
    }

    /** Steps that put text on screen; these are paused while screen sharing or recording is active. */
    fun isSensitiveEntry(): Boolean = this is TypeText || this is Comment || this == SubmitSearch
}
