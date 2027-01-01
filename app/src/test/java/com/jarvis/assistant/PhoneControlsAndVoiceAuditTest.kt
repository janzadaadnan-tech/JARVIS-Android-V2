package com.jarvis.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.voice.CustomVoiceCatalog
import com.jarvis.assistant.voice.VoiceSourcePlan
import com.jarvis.assistant.voice.VoiceSourceSelector
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneControlsAndVoiceAuditTest {

    @Test
    fun `routes WhatsApp and YouTube open commands locally across English Roman Urdu Hindi and Urdu`() {
        val openWhatsAppPhrases = listOf(
            "Open WhatsApp",
            "Can you open WhatsApp?",
            "JARVIS please open WhatsApp.",
            "WhatsApp kholo",
            "WhatsApp open karo",
            "व्हाट्सएप खोलो",
            "واٹس ایپ کھولو"
        )
        openWhatsAppPhrases.forEach { phrase ->
            val cmd = NaturalCommandParser.parse(phrase)
            assertTrue("Expected OpenApp for '$phrase' but got $cmd", cmd is ParsedCommand.OpenApp)
            assertEquals("WhatsApp", (cmd as ParsedCommand.OpenApp).appQuery)
        }

        val openYouTubePhrases = listOf(
            "Open YouTube",
            "JARVIS open YouTube please!",
            "YouTube kholo",
            "YouTube open karo",
            "यूट्यूब खोलो",
            "یوٹیوب کھولو"
        )
        openYouTubePhrases.forEach { phrase ->
            val cmd = NaturalCommandParser.parse(phrase)
            assertTrue("Expected OpenApp for '$phrase' but got $cmd", cmd is ParsedCommand.OpenApp)
            assertEquals("YouTube", (cmd as ParsedCommand.OpenApp).appQuery)
        }
    }

    @Test
    fun `routes Play on YouTube commands locally across languages`() {
        val aSong = NaturalCommandParser.parse("Play a song on YouTube")
        assertTrue(aSong is ParsedCommand.PlayOnYouTube)
        assertEquals("song", (aSong as ParsedCommand.PlayOnYouTube).query)

        val namedSong = NaturalCommandParser.parse("JARVIS play Kesariya on YouTube.")
        assertTrue(namedSong is ParsedCommand.PlayOnYouTube)
        assertEquals("Kesariya", (namedSong as ParsedCommand.PlayOnYouTube).query)

        val romanUrdu = NaturalCommandParser.parse("YouTube par Atif Aslam ka gana chalao")
        assertTrue(romanUrdu is ParsedCommand.PlayOnYouTube)
        assertEquals("Atif Aslam ka gana", (romanUrdu as ParsedCommand.PlayOnYouTube).query)

        val hindi = NaturalCommandParser.parse("जार्विस यूट्यूब पर गाना चलाओ")
        assertTrue(hindi is ParsedCommand.PlayOnYouTube)
        assertEquals("song", (hindi as ParsedCommand.PlayOnYouTube).query)

        val openAndPlay = NaturalCommandParser.parse("Open YouTube and play lofi beats")
        assertTrue(openAndPlay is ParsedCommand.PlayOnYouTube)
        assertEquals("lofi beats", (openAndPlay as ParsedCommand.PlayOnYouTube).query)
    }

    @Test
    fun `routes Hindi and reverse WhatsApp messaging phrases locally`() {
        val hindiMsg = NaturalCommandParser.parse("हुसैन को व्हाट्सएप पर मैसेज भेजो नमस्ते")
        assertTrue(hindiMsg is ParsedCommand.SendWhatsApp)
        assertEquals("हुसैन", (hindiMsg as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("नमस्ते", hindiMsg.message)

        val reverse = NaturalCommandParser.parse("WhatsApp par Ali ko message bhejo Salam")
        assertTrue(reverse is ParsedCommand.SendWhatsApp)
        assertEquals("Ali", (reverse as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Salam", reverse.message)

        val enSend = NaturalCommandParser.parse("Send a message to Sara on WhatsApp saying Call me")
        assertTrue(enSend is ParsedCommand.SendWhatsApp)
        assertEquals("Sara", (enSend as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Call me", enSend.message)

        // General chat still routes to AI backend (ParsedCommand.None)
        val generalChat = NaturalCommandParser.parse("Why is the sky blue?")
        assertEquals(ParsedCommand.None, generalChat)
    }

    @Test
    fun `matches installed apps with normalization and launches via PackageManager`() {
        val apps = listOf(
            InstalledAppInfo("WhatsApp", "com.whatsapp"),
            InstalledAppInfo("YouTube", "com.google.android.youtube"),
            InstalledAppInfo("Google Chrome", "com.android.chrome")
        )

        assertEquals("com.whatsapp", PhoneControlEngine.selectBestAppMatch(apps, "Whats App.")?.packageName)
        assertEquals("com.google.android.youtube", PhoneControlEngine.selectBestAppMatch(apps, "youtube")?.packageName)
        assertEquals("com.android.chrome", PhoneControlEngine.selectBestAppMatch(apps, "Chrome")?.packageName)
        assertNull(PhoneControlEngine.selectBestAppMatch(apps, "NonExistentApp"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(context.packageManager)

        // Register fake YouTube launcher activity
        val ytPkg = "com.google.android.youtube"
        val ytActivity = ComponentName(ytPkg, "$ytPkg.HomeActivity")
        shadowPm.installPackage(PackageInfo().apply { packageName = ytPkg })
        shadowPm.addActivityIfNotPresent(ytActivity)
        shadowPm.addIntentFilterForActivity(
            ytActivity,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )

        val engine = PhoneControlEngine(context)
        val launchRes = engine.launchAppByQuery("YouTube.")
        assertTrue("Expected Success launching YouTube but got $launchRes", launchRes is PhoneActionResult.Success)
        assertTrue((launchRes as PhoneActionResult.Success).message.contains("Opened", ignoreCase = true))
    }

    @Test
    fun `opens YouTube search honestly via Android intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(context.packageManager)

        val browserActivity = ComponentName("com.android.chrome", "com.android.chrome.Main")
        shadowPm.addActivityIfNotPresent(browserActivity)
        val viewFilter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https")
            addDataAuthority("www.youtube.com", null)
        }
        shadowPm.addIntentFilterForActivity(browserActivity, viewFilter)

        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = browserActivity.packageName
                name = browserActivity.className
            }
        }
        val expectedIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/results?search_query=song"))
        shadowPm.addResolveInfoForIntent(expectedIntent, resolveInfo)

        val engine = PhoneControlEngine(context)
        val result = engine.openYouTube("song")
        assertTrue("Expected Success for openYouTube but got $result", result is PhoneActionResult.Success)
        val message = (result as PhoneActionResult.Success).message
        assertTrue(message.contains("song", ignoreCase = true))
        assertTrue(message.contains("Tap a video", ignoreCase = true))
    }

    @Test
    fun `ranks contact matches accurately and skips invalid numbers`() {
        val candidates = listOf(
            "Hussain Work" to "   ",
            "Muhammad Hussain" to "+92 300 1111111",
            "Hussain Ali" to "+92 300 2222222",
            "Hussain" to "+92 300 3333333"
        )
        val exact = PhoneControlEngine.selectBestContactMatch(candidates, "hussain")
        assertNotNull(exact)
        assertEquals("Hussain", exact?.first)
        assertEquals("+92 300 3333333", exact?.second)

        val prefix = PhoneControlEngine.selectBestContactMatch(candidates, "Hussain A")
        assertEquals("Hussain Ali", prefix?.first)

        val contains = PhoneControlEngine.selectBestContactMatch(candidates, "Muhammad")
        assertEquals("Muhammad Hussain", contains?.first)

        assertNull(PhoneControlEngine.selectBestContactMatch(listOf("Hussain" to "12"), "Hussain"))
    }

    @Test
    fun `bundled jarvis_voice mp3 exists is non-empty and matches welcome size`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.resources.openRawResource(R.raw.jarvis_voice).use { it.readBytes() }
        // Confirm real 241 KB ElevenLabs MP3 asset is packaged
        assertTrue("Expected jarvis_voice.mp3 > 200KB, got ${bytes.size}", bytes.size > 200_000)
        // Confirm ID3 or MPEG sync frame header
        val hasId3 = bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        val hasMp3Sync = (bytes[0].toInt() and 0xFF) == 0xFF
        assertTrue("Expected valid MP3 header", hasId3 || hasMp3Sync)
    }

    @Test
    fun `persists custom voice toggle and selects voice source correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)

        repo.saveSettings(AppSettings(customVoiceEnabled = true))
        assertTrue(repo.loadSettings().customVoiceEnabled)

        repo.saveSettings(AppSettings(customVoiceEnabled = false))
        assertFalse(repo.loadSettings().customVoiceEnabled)

        // Greeting MP3 when enabled and clip matches
        assertEquals(
            VoiceSourcePlan.LOCAL_MP3,
            VoiceSourceSelector.select(customVoiceEnabled = true, hasMatchingLocalClip = true, canAttemptDynamicTts = true)
        )
        // Dynamic ElevenLabs TTS for normal AI replies when Worker /tts is configured
        assertEquals(
            VoiceSourcePlan.DYNAMIC_ELEVENLABS,
            VoiceSourceSelector.select(customVoiceEnabled = true, hasMatchingLocalClip = false, canAttemptDynamicTts = true)
        )
        // Honest Android TTS fallback when Worker /tts is not yet configured or unavailable
        assertEquals(
            VoiceSourcePlan.SYSTEM_TTS,
            VoiceSourceSelector.select(customVoiceEnabled = true, hasMatchingLocalClip = false, canAttemptDynamicTts = false)
        )
        // Toggle OFF forces Android TTS even for the welcome greeting
        assertEquals(
            VoiceSourcePlan.SYSTEM_TTS,
            VoiceSourceSelector.select(customVoiceEnabled = false, hasMatchingLocalClip = true, canAttemptDynamicTts = true)
        )

        // Normal AI reply does not falsely map to the fixed intro MP3
        assertNull(CustomVoiceCatalog.findClipForText("Here is the weather summary for Karachi."))
    }

    @Test
    fun `builds dynamic TTS payload and parses Worker health and error responses`() {
        val payload = JarvisApiClient.buildTtsPayload("Assalam-o-Alaikum, I am ready.", "ur-PK")
        assertNotNull(payload)
        val json = JSONObject(payload!!)
        assertEquals("Assalam-o-Alaikum, I am ready.", json.getString("text"))
        assertEquals("ur", json.getString("languageCode"))

        val healthReady = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"ok","configured":true,"ttsConfigured":true}"""
        )
        assertTrue(healthReady.reachable)
        assertTrue(healthReady.chatConfigured)
        assertTrue(healthReady.ttsConfigured)

        val healthLegacy = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"ok","configured":true}"""
        )
        assertTrue(healthLegacy.reachable)
        assertFalse(healthLegacy.ttsConfigured)

        val healthDeployedOld = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"JARVIS Gemini backend online."}"""
        )
        assertTrue(healthDeployedOld.reachable)
        assertTrue(healthDeployedOld.chatConfigured)
        assertFalse(healthDeployedOld.ttsConfigured)

        val err404 = JarvisApiClient.parseTtsError(404, """{"error":"Endpoint not found."}""")
        assertTrue(err404.notConfigured)
        assertTrue(err404.message.contains("fallback", ignoreCase = true))

        val err503 = JarvisApiClient.parseTtsError(503, """{"error":"Not configured"}""")
        assertTrue(err503.notConfigured)
    }
}
