package com.jarvis.assistant.automation

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.Settings
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import kotlinx.coroutines.delay
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.control.ShizukuActionEngine
import com.jarvis.assistant.control.ShizukuBridge
import com.jarvis.assistant.control.MediaTransport
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.network.VisionResult

class AndroidAutomationDevice(private val context: Context) : AutomationDevice {
    private val engine = PhoneControlEngine(context)
    private val media = MediaTransport(context)
    @Volatile private var shizukuForegroundPackage: String? = null

    override val canControlScreen: Boolean get() = JarvisControlService.isEnabled || ShizukuBridge.isConnected

    override fun foregroundPackage(): String? =
        JarvisControlService.foregroundPackage() ?: if (ShizukuBridge.isConnected) shizukuForegroundPackage else null

    override fun launch(appName: String): LaunchResult {
        val app = engine.resolveInstalledApp(appName)
            ?: return LaunchResult(null, "I couldn't find one installed app matching \"$appName\".")
        // The accessibility service may start activities while JARVIS is in the background.
        val launched = JarvisControlService.launchPackage(app.packageName) ||
            engine.launchApp(app.packageName, app.label) is com.jarvis.assistant.data.model.PhoneActionResult.Success
        if (launched && !JarvisControlService.isEnabled && ShizukuBridge.isConnected) {
            shizukuForegroundPackage = app.packageName
        }
        return if (launched) LaunchResult(app.packageName, "Opened ${app.label}.")
        else LaunchResult(null, "${app.label} could not be opened.")
    }

    override suspend fun perform(step: AutomationStep): ActionOutcome {
        if (!JarvisControlService.isEnabled && ShizukuBridge.isConnected) {
            return performWithShizuku(step)
        }
        return when (step.action) {
        StepAction.OPEN_APP -> ActionOutcome.Failed("Handled by launch.")
        StepAction.SEARCH -> JarvisControlService.search(step.target, ::locate)
        StepAction.TYPE -> JarvisControlService.verifiedType(step.target)
        StepAction.CLICK -> JarvisControlService.click(step.target, ::locate)
        StepAction.CLICK_RESULT -> JarvisControlService.clickResult(step.amount, ::locate)
        StepAction.SCROLL_DOWN -> JarvisControlService.verifiedNavigate(NavigationAction.SCROLL_DOWN)
        StepAction.SCROLL_UP -> JarvisControlService.verifiedNavigate(NavigationAction.SCROLL_UP)
        StepAction.BACK -> JarvisControlService.verifiedNavigate(NavigationAction.BACK)
        StepAction.HOME -> JarvisControlService.verifiedNavigate(NavigationAction.HOME)
        StepAction.SEEK_FORWARD -> seek(step.amount, true)
        StepAction.SEEK_BACKWARD -> seek(step.amount, false)
        StepAction.PLAY_PAUSE -> {
            val result = media.control(MediaAction.PLAY_PAUSE)
            if (result.fallbackToKeys) {
                engine.dispatchMediaAction(MediaAction.PLAY_PAUSE)
                ActionOutcome.Unverified("sent the media key; I could not confirm it.")
            } else outcomeOf(result.succeeded, result.verified, result.message)
        }
        StepAction.TIMER -> timer(step.amount)
        StepAction.BUTTON -> JarvisControlService.button(ButtonIntent.valueOf(step.target), ::locate)
        StepAction.SWIPE_LEFT -> JarvisControlService.swipe(left = true)
        StepAction.SWIPE_RIGHT -> JarvisControlService.swipe(left = false)
        StepAction.LONG_PRESS -> JarvisControlService.verifiedLongPress(step.target)
        StepAction.TOGGLE -> toggle(step.target, step.amount == 1)
        StepAction.DEVICE -> phone(NaturalCommandParser.parse(step.target))
        }
    }

    private suspend fun performWithShizuku(step: AutomationStep): ActionOutcome {
        return try {
            val message = when (step.action) {
                StepAction.OPEN_APP -> error("App launch is handled before screen actions.")
                StepAction.SEARCH -> ShizukuActionEngine.searchCurrentApp(step.target)
                StepAction.TYPE -> ShizukuActionEngine.typeText(step.target)
                StepAction.CLICK -> ShizukuActionEngine.tapText(step.target)
                StepAction.CLICK_RESULT -> ShizukuActionEngine.tapResult(step.amount)
                StepAction.SCROLL_DOWN -> ShizukuActionEngine.navigate(NavigationAction.SCROLL_DOWN)
                StepAction.SCROLL_UP -> ShizukuActionEngine.navigate(NavigationAction.SCROLL_UP)
                StepAction.BACK -> ShizukuActionEngine.navigate(NavigationAction.BACK)
                StepAction.HOME -> ShizukuActionEngine.navigate(NavigationAction.HOME)
                StepAction.SEEK_FORWARD -> return seek(step.amount, true)
                StepAction.SEEK_BACKWARD -> return seek(step.amount, false)
                StepAction.PLAY_PAUSE -> {
                    when (val result = engine.dispatchMediaAction(MediaAction.PLAY_PAUSE)) {
                        is PhoneActionResult.Success -> result.message
                        is PhoneActionResult.Failed -> error(result.message)
                        is PhoneActionResult.NeedsPermission -> error(result.message)
                        is PhoneActionResult.RequiresConfirmation -> error("This action needs confirmation.")
                    }
                }
                StepAction.TIMER -> return timer(step.amount)
                StepAction.BUTTON -> ShizukuActionEngine.tapText(step.target.replace("_", " "))
                StepAction.SWIPE_LEFT -> ShizukuActionEngine.drag(80, 50, 20, 50)
                StepAction.SWIPE_RIGHT -> ShizukuActionEngine.drag(20, 50, 80, 50)
                StepAction.LONG_PRESS -> ShizukuActionEngine.longPressText(step.target)
                StepAction.TOGGLE -> ShizukuActionEngine.toggle(step.target, step.amount == 1)
                StepAction.DEVICE -> return phone(NaturalCommandParser.parse(step.target))
            }
            ActionOutcome.Verified(message)
        } catch (error: Exception) {
            ActionOutcome.Failed(error.message ?: "Shizuku could not complete this action.")
        }
    }

    fun isInstalledApp(name: String): Boolean = engine.resolveInstalledApp(name) != null

    private suspend fun toggle(target: String, on: Boolean): ActionOutcome {
        val action = when (target) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            else -> "android.settings.ZEN_MODE_SETTINGS"
        }
        val opened = runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) return ActionOutcome.Failed("This phone did not open the $target settings.")
        delay(1_500)
        return JarvisControlService.setSwitch(on)
    }

    private fun phone(command: ParsedCommand): ActionOutcome {
        val result = when (command) {
            is ParsedCommand.ToggleFlashlight -> engine.setFlashlight(command.enabled, command.brightnessPercent)
            is ParsedCommand.AdjustVolume -> when {
                command.mute -> engine.setMediaVolumePercent(0)
                command.absolutePercent != null -> engine.setMediaVolumePercent(command.absolutePercent)
                else -> engine.adjustMediaVolumeBy(command.delta ?: 1)
            }
            is ParsedCommand.SetBrightness -> engine.setScreenBrightness(command.percent)
            else -> return ActionOutcome.Failed("I can't run that as part of a sequence yet.")
        }
        return when (result) {
            is PhoneActionResult.Success -> ActionOutcome.Verified(result.message)
            is PhoneActionResult.Failed -> ActionOutcome.Failed(result.message)
            is PhoneActionResult.NeedsPermission -> {
                PermissionGuide.open(context, result.permission)
                ActionOutcome.Failed(result.message)
            }
            is PhoneActionResult.RequiresConfirmation -> ActionOutcome.Failed("Please open JARVIS to confirm.")
        }
    }

    private suspend fun seek(seconds: Int, forward: Boolean): ActionOutcome {
        val exact = media.seekRelative(seconds, forward)
        if (exact.succeeded) return outcomeOf(true, exact.verified, exact.message)
        return JarvisControlService.seekOnScreen(seconds, forward) ?: run {
            engine.seekMedia(seconds, forward)
            ActionOutcome.Unverified("sent the media seek key; the player decides how far it jumps.")
        }
    }

    private fun outcomeOf(succeeded: Boolean, verified: Boolean, message: String): ActionOutcome = when {
        !succeeded -> ActionOutcome.Failed(message)
        verified -> ActionOutcome.Verified(message)
        else -> ActionOutcome.Unverified(message)
    }

    private fun timer(seconds: Int): ActionOutcome {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceIn(1, 86_400))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { context.startActivity(intent) }.isSuccess) {
            ActionOutcome.Unverified("asked the Clock app to start it; please check it is running.")
        } else ActionOutcome.Failed("No Clock app accepted the timer.")
    }

    /**
     * Vision fallback for controls with no accessibility node: one screenshot goes to the existing
     * Worker /vision endpoint. Used only during a command the user spoke, never on password screens.
     */
    suspend fun locate(description: String): Pair<Int, Int>? {
        val image = JarvisControlService.screenshotBase64() ?: return null
        val url = JarvisRepository(context).loadSettings().workerUrl.ifBlank { JarvisConfig.DEFAULT_WORKER_URL }
        val reply = JarvisApiClient().analyzeVision(
            workerBaseUrl = url,
            imageBase64 = image,
            prompt = "This is a phone screenshot. Find: $description. Reply with ONLY JSON {\"x\":N,\"y\":N} " +
                "where N is the centre as a percentage 0-100 of width and height, or {\"found\":false}.",
            source = "screen"
        )
        return (reply as? VisionResult.Success)?.let { ScreenHeuristics.parseVisionPoint(it.analysis) }
    }
}
