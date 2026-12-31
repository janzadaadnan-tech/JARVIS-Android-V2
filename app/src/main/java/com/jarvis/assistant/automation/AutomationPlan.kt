package com.jarvis.assistant.automation

import org.json.JSONArray
import org.json.JSONObject

enum class StepAction {
    OPEN_APP, SEARCH, TYPE, CLICK, CLICK_RESULT, SCROLL_DOWN, SCROLL_UP,
    SEEK_FORWARD, SEEK_BACKWARD, PLAY_PAUSE, BACK, HOME, TIMER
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
