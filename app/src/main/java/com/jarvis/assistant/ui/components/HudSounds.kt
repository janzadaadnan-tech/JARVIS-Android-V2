package com.jarvis.assistant.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Short interface tones generated in code (no audio files). They never request audio focus,
 * so they cannot cut off JARVIS speech, and they stay quiet when the ringer is silent.
 */
object HudSounds {
    enum class Cue(val fromHz: Int, val toHz: Int, val millis: Int) {
        BOOT(180, 920, 900),
        TAP(900, 1100, 45),
        ACTIVATE(520, 1040, 140),
        SCAN(1400, 500, 320),
        ALERT(760, 760, 220)
    }

    private const val RATE = 22_050
    private const val PREFS = "hud_sound_prefs"
    private val handler = Handler(Looper.getMainLooper())

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    fun volume(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("volume", 0.35f)

    fun save(context: Context, enabled: Boolean, volume: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .putFloat("volume", volume.coerceIn(0f, 1f))
            .apply()
    }

    fun play(context: Context, cue: Cue) {
        if (!isEnabled(context)) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val level = volume(context)
        runCatching {
            val count = RATE * cue.millis / 1000
            var angle = 0.0
            val pcm = ShortArray(count) { i ->
                val progress = i.toDouble() / count
                angle += 2 * PI * (cue.fromHz + (cue.toHz - cue.fromHz) * progress) / RATE
                val envelope = min(1.0, min(progress * 12, (1 - progress) * 5))
                (sin(angle) * envelope * level * Short.MAX_VALUE * 0.6).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(count * 2)
                .build()
            track.write(pcm, 0, count)
            track.play()
            handler.postDelayed({ runCatching { track.release() } }, cue.millis + 200L)
        }
    }
}
