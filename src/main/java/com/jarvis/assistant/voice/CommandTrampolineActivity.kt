package com.jarvis.assistant.voice

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.YouTubeActionMode

/**
 * Invisible (translucent) activity started by the hands-free service. With the
 * "Display over other apps" permission, Android lets it open apps from the background,
 * so voice commands run directly instead of waiting for a notification tap.
 */
class CommandTrampolineActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val command = intent?.getStringExtra(ContinuousListeningService.EXTRA_RUN_COMMAND).orEmpty()
        val engine = PhoneControlEngine(applicationContext)

        // Multi-command sentences go to JARVIS itself, which runs the whole plan.
        val single = if (CommandPlanner.plan(command) == null) NaturalCommandParser.parse(command) else ParsedCommand.None
        when (val parsed = single) {
            is ParsedCommand.OpenSetting -> {
                report(engine.openSetting(parsed.type))
                finish()
            }
            is ParsedCommand.OpenApp -> {
                report(engine.launchAppByQuery(parsed.appQuery))
                finish()
            }
            is ParsedCommand.PlayOnYouTube -> {
                val needsLookup = parsed.videoId == null &&
                    parsed.mode == YouTubeActionMode.PLAY_VIDEO &&
                    parsed.query.isNotBlank()
                if (needsLookup) {
                    // The exact-video lookup is a network call, so keep it off the main thread.
                    Thread {
                        val foundId = engine.resolveFirstYouTubeVideoId(parsed.query)
                        runOnUiThread {
                            report(engine.openYouTube(parsed.query, parsed.mode, foundId))
                            finish()
                        }
                    }.start()
                } else {
                    report(engine.openYouTube(parsed.query, parsed.mode, parsed.videoId))
                    finish()
                }
            }
            else -> {
                // Not a phone action (AI question, etc.): open JARVIS and let the chat handle it.
                PendingVoiceCommand.set(command)
                startActivity(
                    Intent(this, MainActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                )
                finish()
            }
        }
    }

    private fun report(result: PhoneActionResult) {
        val message = when (result) {
            is PhoneActionResult.Failed -> result.message
            is PhoneActionResult.NeedsPermission -> result.message
            else -> null
        }
        if (!message.isNullOrBlank()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }
}
