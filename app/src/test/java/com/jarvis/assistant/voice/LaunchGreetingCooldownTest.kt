package com.jarvis.assistant.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LaunchGreetingCooldownTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun cloudIsAllowedBeforeAnyFailure() {
        context.getSharedPreferences("jarvis_voice_greeting", Context.MODE_PRIVATE).edit().clear().commit()
        assertTrue(LaunchGreetingGate.cloudRetryAllowed(context, nowMs = 1_000L))
    }

    @Test fun quotaFailureBlocksCloudForADay() {
        context.getSharedPreferences("jarvis_voice_greeting", Context.MODE_PRIVATE).edit().clear().commit()
        val now = 1_000_000L
        LaunchGreetingGate.markCloudFailed(context, quotaExceeded = true, nowMs = now)
        assertFalse(LaunchGreetingGate.cloudRetryAllowed(context, nowMs = now + 60_000L))
        assertFalse(LaunchGreetingGate.cloudRetryAllowed(context, nowMs = now + LaunchGreetingGate.QUOTA_RETRY_DELAY_MS - 1))
        assertTrue(LaunchGreetingGate.cloudRetryAllowed(context, nowMs = now + LaunchGreetingGate.QUOTA_RETRY_DELAY_MS))
    }

    @Test fun otherErrorsBlockCloudForAnHourOnly() {
        context.getSharedPreferences("jarvis_voice_greeting", Context.MODE_PRIVATE).edit().clear().commit()
        val now = 5_000_000L
        LaunchGreetingGate.markCloudFailed(context, quotaExceeded = false, nowMs = now)
        assertFalse(LaunchGreetingGate.cloudRetryAllowed(context, nowMs = now + 1_000L))
        assertTrue(LaunchGreetingGate.cloudRetryAllowed(context, nowMs = now + LaunchGreetingGate.ERROR_RETRY_DELAY_MS))
    }

    @Test fun quotaMessagesFromTheWorkerAreRecognised() {
        assertTrue(LaunchGreetingGate.isQuotaError("ElevenLabs character quota exceeded. Top up credits."))
        assertTrue(LaunchGreetingGate.isQuotaError("ElevenLabs quota exhausted or paid plan required (HTTP 402)."))
        assertFalse(LaunchGreetingGate.isQuotaError("Offline — cannot reach ElevenLabs voice endpoint."))
        assertEquals(false, LaunchGreetingGate.isQuotaError(""))
    }
}
