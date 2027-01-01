package com.jarvis.assistant.automation

import org.json.JSONArray
import org.json.JSONObject

enum class StepAction {
    OPEN_APP, SEARCH, TYPE, CLICK, CLICK_RESULT, SCROLL_DOWN, SCROLL_UP,
    SEEK_FORWARD, SEEK_BACKWARD, PLAY_PAUSE, BACK, HOME, TIMER,
    /** [AutomationStep.target] is a [ButtonIntent] name. */
    BUTTON, SWIPE_LEFT, SWIPE_RIGHT, LONG_PRESS,
    /** A settings switch: target "wifi", "bluetooth" or "dnd"; amount 1 turns it on, 0 off. */
    TOGGLE,
    /** A phone control the existing command parser runs; target is the spoken clause. */
    DEVICE
}

/**
 * One ordered step. [target] is an app name, search query, typed text or button label.
 * [amount] is seconds for seek/timer, or the 1-based position for CLICK_RESULT.
 */
data class AutomationStep(val action: StepAction, val target: String = "", val amount: Int = 0) {
    fun describe(): String = when (action) {
        StepAction.OPEN_APP -> "Open $target"
        StepAction.SEARCH -> "Search \"$target\""
        StepAction.TYPE -> "Type \"$target\""
        StepAction.CLICK -> "Tap \"$target\""
        StepAction.CLICK_RESULT -> "Open result $amount"
        StepAction.SCROLL_DOWN -> "Scroll down"
        StepAction.SCROLL_UP -> "Scroll up"
        StepAction.SEEK_FORWARD -> "Forward $amount seconds"
        StepAction.SEEK_BACKWARD -> "Back $amount seconds"
        StepAction.PLAY_PAUSE -> "Play/Pause"
        StepAction.BACK -> "Go back"
        StepAction.HOME -> "Go home"
        StepAction.TIMER -> "Timer for $amount seconds"
        StepAction.BUTTON -> "Tap ${target.lowercase()}"
        StepAction.SWIPE_LEFT -> "Swipe left"
        StepAction.SWIPE_RIGHT -> "Swipe right"
        StepAction.LONG_PRESS -> "Long press \"$target\""
        StepAction.TOGGLE -> "Turn $target ${if (amount == 1) "on" else "off"}"
        StepAction.DEVICE -> target
    }
}

data class AutomationPlan(val steps: List<AutomationStep>) {
    fun toJson(): String {
        val array = JSONArray()
        steps.forEach { step ->
            array.put(JSONObject().apply {
                put("action", step.action.name.lowercase())
                if (step.target.isNotEmpty()) put("target", step.target)
                if (step.amount != 0) put("amount", step.amount)
            })
        }
        return JSONObject().put("steps", array).toString()
    }

    companion object {
        /** Returns null unless every step is valid. */
        fun fromJson(json: String): AutomationPlan? = runCatching {
            val array = JSONObject(json).getJSONArray("steps")
            AutomationPlan((0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                AutomationStep(
                    StepAction.valueOf(item.getString("action").uppercase()),
                    item.optString("target"),
                    item.optInt("amount")
                )
            })
        }.getOrNull()?.takeIf { it.steps.isNotEmpty() }
    }
}
